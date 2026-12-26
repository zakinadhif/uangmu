package app.uangmu.android.data

import android.content.Context
import app.uangmu.android.domain.GmailForwardingHelper
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.RawEmailInput
import org.json.JSONArray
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
    val gmailFilterSenders: List<String> = emptyList(),
    val ackedGmailFilterSignature: String? = null,
    val lastVerificationCode: String?,
    val hasToken: Boolean,
    val relayEnabled: Boolean
) {
    val isRelayActive: Boolean get() = relayEnabled && hasToken

    val currentGmailFilterSignature: String?
        get() = if (!aliasEmail.isNullOrBlank() && !gmailFilterQuery.isNullOrBlank()) {
            "$aliasEmail|$gmailFilterQuery"
        } else {
            null
        }

    val isGmailFilterOutdated: Boolean
        get() = isRelayActive &&
            currentGmailFilterSignature != null &&
            ackedGmailFilterSignature != null &&
            ackedGmailFilterSignature != currentGmailFilterSignature
}

data class PullEmailsResult(
    val emails: List<RawEmailInput>,
    val serverTime: String
)

class WorkerApiClient(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isRelayEnabled(): Boolean {
        return if (prefs.contains(KEY_RELAY_ENABLED)) {
            prefs.getBoolean(KEY_RELAY_ENABLED, false)
        } else {
            // Backward compatibility: keep already-paired installs ON; fresh installs start OFF.
            !prefs.getString(KEY_TOKEN, null).isNullOrBlank()
        }
    }

    fun setRelayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RELAY_ENABLED, enabled).apply()
    }

    fun unpairInbox() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_INBOX_ID)
            .remove(KEY_ALIAS_EMAIL)
            .remove(KEY_LAST_SYNC)
            .remove(KEY_VERIF_CODE)
            .remove(KEY_ACKED_GMAIL_FILTER)
            .putBoolean(KEY_RELAY_ENABLED, false)
            .apply()
    }

    fun markGmailFilterAcked(signature: String) {
        if (signature.isNotBlank()) {
            prefs.edit().putString(KEY_ACKED_GMAIL_FILTER, signature).apply()
        }
    }

    fun loadState(enabledEmailSenders: List<String> = HandlerRegistry.allEmailSenders()): PairedInboxState {
        val baseUrl = prefs.getString(KEY_BASE_URL, DEFAULT_WORKER_URL) ?: DEFAULT_WORKER_URL
        val token = prefs.getString(KEY_TOKEN, null)
        val normalizedSenders = GmailForwardingHelper.normalizeGmailFilterSenders(enabledEmailSenders)
        val filterQuery = GmailForwardingHelper
            .buildGmailFilterSearchQuery(normalizedSenders)
            .takeIf { it.isNotBlank() }
        return PairedInboxState(
            workerBaseUrl = baseUrl,
            inboxId = prefs.getString(KEY_INBOX_ID, null),
            aliasEmail = prefs.getString(KEY_ALIAS_EMAIL, null),
            lastSyncIso = prefs.getString(KEY_LAST_SYNC, null),
            gmailFilterQuery = filterQuery,
            gmailFilterSenders = normalizedSenders,
            ackedGmailFilterSignature = prefs.getString(KEY_ACKED_GMAIL_FILTER, null),
            lastVerificationCode = prefs.getString(KEY_VERIF_CODE, null),
            hasToken = !token.isNullOrBlank(),
            relayEnabled = isRelayEnabled()
        )
    }

    fun setBaseUrl(rawUrl: String): String {
        val normalized = rawUrl.trim().trimEnd('/').ifBlank { DEFAULT_WORKER_URL }
        prefs.edit().putString(KEY_BASE_URL, normalized).apply()
        return normalized
    }

    fun markSyncCursor(cursor: String) {
        if (cursor.isNotBlank()) {
            prefs.edit().putString(KEY_LAST_SYNC, cursor).apply()
        }
    }

    fun saveVerificationCode(code: String) {
        if (code.isNotBlank()) {
            prefs.edit().putString(KEY_VERIF_CODE, code).apply()
        }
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
                throw IllegalStateException("Gagal menghubungkan email relay (HTTP $code)")
            }
            val json = JSONObject(body)
            prefs.edit()
                .putString(KEY_TOKEN, json.getString("token"))
                .putString(KEY_INBOX_ID, json.getString("inboxId"))
                .putString(KEY_ALIAS_EMAIL, json.getString("aliasEmail"))
                .putBoolean(KEY_RELAY_ENABLED, true)
                .remove(KEY_LAST_SYNC)
                .remove(KEY_VERIF_CODE)
                .apply()
            return loadState()
        } finally {
            conn.disconnect()
        }
    }

    fun pullInboxEmails(): PullEmailsResult? {
        if (!isRelayEnabled()) return null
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
            val items = mutableListOf<RawEmailInput>()
            if (emailsArr != null) {
                for (i in 0 until emailsArr.length()) {
                    val obj = emailsArr.getJSONObject(i)
                    items.add(
                        RawEmailInput(
                            id = obj.getString("id"),
                            messageId = obj.optString("messageId", obj.getString("id")),
                            fromAddress = obj.optString("fromAddress", ""),
                            fromName = obj.optNullableString("fromName"),
                            toAddress = obj.optString("toAddress", ""),
                            subject = obj.optNullableString("subject"),
                            emailDate = obj.optNullableString("emailDate"),
                            textBody = obj.optNullableString("textBody"),
                            htmlBody = obj.optNullableString("htmlBody"),
                            receivedAt = obj.optString("receivedAt", "")
                        )
                    )
                }
            }
            val serverTime = json.optString("serverTime", "")
            return PullEmailsResult(items, serverTime)
        } finally {
            conn.disconnect()
        }
    }

    fun ackInboxEmails(ids: List<String>): Int {
        if (ids.isEmpty()) return 0
        val token = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return 0
        val baseUrl = loadState().workerBaseUrl
        val payload = JSONObject().put("ids", JSONArray(ids)).toString()
        val conn = (URL("$baseUrl/api/inboxes/me/emails").openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = readBody(conn)
            if (code !in 200..299) {
                return 0
            }
            return JSONObject(body).optInt("deleted", 0)
        } finally {
            conn.disconnect()
        }
    }

    private fun JSONObject.optNullableString(name: String): String? {
        if (isNull(name)) return null
        val value = optString(name)
        return value.takeIf { it.isNotBlank() }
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
        private const val KEY_VERIF_CODE = "gmail_verif_code"
        private const val KEY_RELAY_ENABLED = "email_relay_enabled"
        private const val KEY_ACKED_GMAIL_FILTER = "acked_gmail_filter_sig"
    }
}
