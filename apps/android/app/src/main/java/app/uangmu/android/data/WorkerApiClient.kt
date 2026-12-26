package app.uangmu.android.data

import android.content.Context
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.ParsedSignal
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class PairedInboxState(
    val workerBaseUrl: String,
    val inboxId: String?,
    val aliasEmail: String?,
    val lastSyncIso: String?,
    val gmailFilterQuery: String?,
    val lastVerificationCode: String?,
    val hasToken: Boolean
)

data class WorkerEmailItem(
    val id: String,
    val subject: String?,
    val fromAddress: String,
    val receivedAt: String,
    val isGmailVerification: Boolean,
    val verificationCode: String?,
    val parseStatus: String,
    val parseError: String?,
    val parsedSignal: ParsedSignal?
)

data class PullEmailsResult(
    val emails: List<WorkerEmailItem>,
    val latestVerificationCode: String?,
    val serverTime: String
)

class WorkerApiClient(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadState(): PairedInboxState {
        val baseUrl = prefs.getString(KEY_BASE_URL, DEFAULT_WORKER_URL) ?: DEFAULT_WORKER_URL
        val token = prefs.getString(KEY_TOKEN, null)
        return PairedInboxState(
            workerBaseUrl = baseUrl,
            inboxId = prefs.getString(KEY_INBOX_ID, null),
            aliasEmail = prefs.getString(KEY_ALIAS_EMAIL, null),
            lastSyncIso = prefs.getString(KEY_LAST_SYNC, null),
            gmailFilterQuery = prefs.getString(KEY_GMAIL_FILTER, null),
            lastVerificationCode = prefs.getString(KEY_VERIF_CODE, null),
            hasToken = !token.isNullOrBlank()
        )
    }

    fun setBaseUrl(rawUrl: String): String {
        val normalized = rawUrl.trim().trimEnd('/').ifBlank { DEFAULT_WORKER_URL }
        prefs.edit().putString(KEY_BASE_URL, normalized).apply()
        return normalized
    }

    fun pairNewInbox(baseUrlOverride: String? = null): PairedInboxState {
        val baseUrl = if (baseUrlOverride != null) setBaseUrl(baseUrlOverride) else loadState().workerBaseUrl
        val conn = (URL("$baseUrl/api/inboxes").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
        }
        try {
            conn.outputStream.use { it.write("{}".toByteArray()) }
            val code = conn.responseCode
            val body = readBody(conn)
            if (code !in 200..299) {
                throw IllegalStateException("Gagal menghubungkan worker (HTTP $code)")
            }
            val json = JSONObject(body)
            prefs.edit()
                .putString(KEY_TOKEN, json.getString("token"))
                .putString(KEY_INBOX_ID, json.getString("inboxId"))
                .putString(KEY_ALIAS_EMAIL, json.getString("aliasEmail"))
                .putString(KEY_GMAIL_FILTER, json.optString("gmailFilterQuery", "from:(noreply@jago.com)"))
                .remove(KEY_LAST_SYNC)
                .apply()
            return loadState()
        } finally {
            conn.disconnect()
        }
    }

    fun pullInboxEmails(): PullEmailsResult? {
        val token = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val baseUrl = loadState().workerBaseUrl
        val lastSync = prefs.getString(KEY_LAST_SYNC, null)
        val qs = if (!lastSync.isNullOrBlank()) {
            "?after=${URLEncoder.encode(lastSync, "UTF-8")}&limit=100"
        } else {
            "?limit=100"
        }
        val conn = (URL("$baseUrl/api/inboxes/me/emails$qs").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val code = conn.responseCode
            val body = readBody(conn)
            if (code !in 200..299) {
                throw IllegalStateException("Gagal sinkronisasi email (HTTP $code)")
            }
            val json = JSONObject(body)
            val emailsArr = json.optJSONArray("emails")
            val items = mutableListOf<WorkerEmailItem>()
            if (emailsArr != null) {
                for (i in 0 until emailsArr.length()) {
                    val obj = emailsArr.getJSONObject(i)
                    val sigObj = obj.optJSONObject("parsedSignal")
                    val signal = sigObj?.let { s ->
                        ParsedSignal(
                            handlerId = s.getString("handlerId"),
                            channel = EvidenceChannel.EMAIL,
                            amount = s.getLong("amount"),
                            direction = TransactionDirection.fromValue(s.getString("direction")),
                            kind = TransactionKind.fromValue(s.getString("kind")),
                            merchant = s.getString("merchant"),
                            occurredAt = s.getString("occurredAt"),
                            externalTxId = s.optString("externalTxId").takeIf { it.isNotBlank() && it != "null" },
                            sourcePocket = s.optString("sourcePocket").takeIf { it.isNotBlank() && it != "null" },
                            destinationPocket = s.optString("destinationPocket").takeIf { it.isNotBlank() && it != "null" },
                            rawSummary = s.optString("rawSummary", obj.optString("subject", "Email struk")),
                            rawPayload = s.optString("rawPayload", "{}")
                        )
                    }
                    items.add(
                        WorkerEmailItem(
                            id = obj.getString("id"),
                            subject = obj.optString("subject").takeIf { it.isNotBlank() && it != "null" },
                            fromAddress = obj.optString("fromAddress", ""),
                            receivedAt = obj.getString("receivedAt"),
                            isGmailVerification = obj.optBoolean("isGmailVerification", false),
                            verificationCode = obj.optString("verificationCode").takeIf { it.isNotBlank() && it != "null" },
                            parseStatus = obj.optString("parseStatus", "unparsed"),
                            parseError = obj.optString("parseError").takeIf { it.isNotBlank() && it != "null" },
                            parsedSignal = signal
                        )
                    )
                }
            }
            val latestVerif = json.optJSONObject("latestGmailVerification")
                ?.optString("confirmationCode")
                ?.takeIf { it.isNotBlank() && it != "null" }
            if (latestVerif != null) {
                prefs.edit().putString(KEY_VERIF_CODE, latestVerif).apply()
            }
            val serverTime = json.optString("serverTime", "")
            val cursor = items.lastOrNull()?.receivedAt ?: serverTime
            if (cursor.isNotBlank()) {
                prefs.edit().putString(KEY_LAST_SYNC, cursor).apply()
            }
            return PullEmailsResult(items, latestVerif, serverTime)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBody(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }

    companion object {
        const val DEFAULT_WORKER_URL = "https://finci.web.id"
        private const val PREFS_NAME = "uangmu_worker_prefs"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_TOKEN = "bearer_token"
        private const val KEY_INBOX_ID = "inbox_id"
        private const val KEY_ALIAS_EMAIL = "alias_email"
        private const val KEY_LAST_SYNC = "last_sync_iso"
        private const val KEY_GMAIL_FILTER = "gmail_filter_query"
        private const val KEY_VERIF_CODE = "gmail_verif_code"
    }
}
