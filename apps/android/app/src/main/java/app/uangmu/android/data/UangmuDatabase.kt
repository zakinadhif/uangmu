package app.uangmu.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.uangmu.android.domain.CycleConfig
import app.uangmu.android.domain.DiagnosticLogEntry
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.SpendingEntry
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

import kotlin.math.max
import kotlin.math.roundToLong

class UangmuDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val _changeVersion = MutableStateFlow(0L)
    val changeVersion: StateFlow<Long> = _changeVersion.asStateFlow()

    private fun bumpVersion() {
        _changeVersion.update { it + 1L }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "kv_settings" (
                "key" TEXT PRIMARY KEY NOT NULL,
                "value" TEXT NOT NULL,
                "updated_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "cycles" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "start_date_key" TEXT NOT NULL,
                "payday_date_key" TEXT NOT NULL,
                "total_funds" INTEGER NOT NULL,
                "daily_target" INTEGER NOT NULL DEFAULT 0,
                "savings_target" INTEGER NOT NULL,
                "is_active" INTEGER NOT NULL DEFAULT 1,
                "created_at" TEXT NOT NULL,
                "updated_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "handlers" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "enabled" INTEGER NOT NULL DEFAULT 1,
                "updated_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "spending_entries" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "cycle_id" TEXT NOT NULL,
                "handler_id" TEXT NOT NULL,
                "direction" TEXT NOT NULL,
                "kind" TEXT NOT NULL,
                "status" TEXT NOT NULL DEFAULT 'active',
                "amount" INTEGER NOT NULL,
                "merchant" TEXT NOT NULL,
                "occurred_at" TEXT NOT NULL,
                "occurred_date_key" TEXT NOT NULL,
                "external_tx_id" TEXT,
                "user_edited" INTEGER NOT NULL DEFAULT 0,
                "note" TEXT,
                "created_at" TEXT NOT NULL,
                "updated_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_entries_cycle_date"
            ON "spending_entries" ("cycle_id", "occurred_date_key" DESC, "occurred_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "entry_evidences" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "entry_id" TEXT NOT NULL,
                "handler_id" TEXT NOT NULL,
                "channel" TEXT NOT NULL,
                "external_tx_id" TEXT,
                "amount" INTEGER NOT NULL,
                "merchant" TEXT NOT NULL,
                "occurred_at" TEXT NOT NULL,
                "raw_summary" TEXT NOT NULL,
                "raw_payload" TEXT NOT NULL,
                "created_at" TEXT NOT NULL,
                FOREIGN KEY ("entry_id") REFERENCES "spending_entries"("id") ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_evidences_entry"
            ON "entry_evidences" ("entry_id")
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "handler_signal_logs" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "handler_id" TEXT NOT NULL,
                "channel" TEXT NOT NULL,
                "outcome" TEXT NOT NULL,
                "amount" INTEGER,
                "merchant" TEXT,
                "reason" TEXT,
                "raw_summary" TEXT NOT NULL,
                "raw_payload" TEXT NOT NULL,
                "linked_entry_id" TEXT,
                "occurred_at" TEXT NOT NULL,
                "created_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_signal_logs_created"
            ON "handler_signal_logs" ("created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "processed_email_ids" (
                "message_id" TEXT PRIMARY KEY NOT NULL,
                "processed_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "listener_diagnostic_logs" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "event_type" TEXT NOT NULL,
                "level" TEXT NOT NULL,
                "message" TEXT NOT NULL,
                "details" TEXT,
                "created_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_diag_logs_created"
            ON "listener_diagnostic_logs" ("created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "processed_notification_ids" (
                "notification_id" TEXT PRIMARY KEY NOT NULL,
                "processed_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_processed_notifs_at"
            ON "processed_notification_ids" ("processed_at" DESC)
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
        if (oldVersion < 3) {
            var hasDailyTarget = false
            db.rawQuery("""PRAGMA table_info("cycles")""", null).use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (nameIdx >= 0 && c.getString(nameIdx) == "daily_target") {
                        hasDailyTarget = true
                        break
                    }
                }
            }
            if (!hasDailyTarget) {
                db.execSQL("""ALTER TABLE "cycles" ADD COLUMN "daily_target" INTEGER NOT NULL DEFAULT 0""")
            }
        }
    }

    fun hasProcessedEmail(messageId: String): Boolean {
        readableDatabase.rawQuery(
            """SELECT 1 FROM "processed_email_ids" WHERE "message_id" = ? LIMIT 1""",
            arrayOf(messageId)
        ).use { c ->
            return c.moveToFirst()
        }
    }

    fun markEmailProcessed(messageId: String, processedAt: String = IdrAndWib.nowIsoUtc()) {
        val cv = ContentValues().apply {
            put("message_id", messageId)
            put("processed_at", processedAt)
        }
        writableDatabase.insertWithOnConflict(
            "processed_email_ids",
            null,
            cv,
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun getSetting(key: String): String? {
        readableDatabase.rawQuery(
            """SELECT "value" FROM "kv_settings" WHERE "key" = ? LIMIT 1""",
            arrayOf(key)
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun setSetting(key: String, value: String?) {
        val db = writableDatabase
        if (value == null) {
            db.delete("kv_settings", "key = ?", arrayOf(key))
        } else {
            val cv = ContentValues().apply {
                put("key", key)
                put("value", value)
                put("updated_at", IdrAndWib.nowIsoUtc())
            }
            db.insertWithOnConflict("kv_settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
        bumpVersion()
    }

    fun isHandlerEnabled(handlerId: String): Boolean {
        readableDatabase.rawQuery(
            """SELECT "enabled" FROM "handlers" WHERE "id" = ? LIMIT 1""",
            arrayOf(handlerId)
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) == 1 else true
        }
    }

    fun setHandlerEnabled(handlerId: String, enabled: Boolean) {
        val cv = ContentValues().apply {
            put("id", handlerId)
            put("enabled", if (enabled) 1 else 0)
            put("updated_at", IdrAndWib.nowIsoUtc())
        }
        writableDatabase.insertWithOnConflict("handlers", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        bumpVersion()
    }

    fun getActiveCycle(): CycleConfig? {
        readableDatabase.rawQuery(
            """SELECT * FROM "cycles" WHERE "is_active" = 1 ORDER BY "created_at" DESC LIMIT 1""",
            null
        ).use { c ->
            if (!c.moveToFirst()) return null
            val startDateKey = c.getString(c.getColumnIndexOrThrow("start_date_key"))
            val targetDateKey = c.getString(c.getColumnIndexOrThrow("payday_date_key"))
            val totalFunds = c.getLong(c.getColumnIndexOrThrow("total_funds"))
            val savingsTarget = c.getLong(c.getColumnIndexOrThrow("savings_target"))
            val dailyTargetIdx = c.getColumnIndex("daily_target")
            val storedDailyTarget = if (dailyTargetIdx >= 0 && !c.isNull(dailyTargetIdx)) {
                c.getLong(dailyTargetIdx)
            } else 0L
            val totalDays = max(1, IdrAndWib.diffWibDays(startDateKey, targetDateKey))
            val effectiveDailyTarget = if (storedDailyTarget > 0L) {
                storedDailyTarget
            } else {
                max(0L, ((totalFunds - savingsTarget).toDouble() / totalDays.toDouble()).roundToLong())
            }
            return CycleConfig(
                id = c.getString(c.getColumnIndexOrThrow("id")),
                startDateKey = startDateKey,
                targetDateKey = targetDateKey,
                totalFunds = totalFunds,
                dailyTarget = effectiveDailyTarget,
                savingsTarget = savingsTarget,
                isActive = c.getInt(c.getColumnIndexOrThrow("is_active")) == 1,
                createdAt = c.getString(c.getColumnIndexOrThrow("created_at")),
                updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at"))
            )
        }
    }

    fun createActiveCycle(
        id: String,
        startDateKey: String,
        targetDateKey: String,
        totalFunds: Long,
        dailyTarget: Long,
        savingsTarget: Long
    ): CycleConfig {
        val now = IdrAndWib.nowIsoUtc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val deactivate = ContentValues().apply {
                put("is_active", 0)
                put("updated_at", now)
            }
            db.update("cycles", deactivate, null, null)
            val cv = ContentValues().apply {
                put("id", id)
                put("start_date_key", startDateKey)
                put("payday_date_key", targetDateKey)
                put("total_funds", totalFunds)
                put("daily_target", dailyTarget)
                put("savings_target", savingsTarget)
                put("is_active", 1)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insertOrThrow("cycles", null, cv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
        return CycleConfig(id, startDateKey, targetDateKey, totalFunds, dailyTarget, savingsTarget, true, now, now)
    }

    fun updateCycle(
        cycleId: String,
        targetDateKey: String,
        totalFunds: Long,
        dailyTarget: Long,
        savingsTarget: Long
    ) {
        val cv = ContentValues().apply {
            put("payday_date_key", targetDateKey)
            put("total_funds", totalFunds)
            put("daily_target", dailyTarget)
            put("savings_target", savingsTarget)
            put("updated_at", IdrAndWib.nowIsoUtc())
        }
        writableDatabase.update("cycles", cv, "id = ?", arrayOf(cycleId))
        bumpVersion()
    }

    fun listCycleEntriesWithEvidences(cycleId: String): List<SpendingEntry> {
        val db = readableDatabase
        val evidencesByEntry = mutableMapOf<String, MutableList<EntryEvidence>>()

        db.rawQuery(
            """
            SELECT ev.* FROM "entry_evidences" ev
            INNER JOIN "spending_entries" e ON e."id" = ev."entry_id"
            WHERE e."cycle_id" = ?
            ORDER BY ev."created_at" ASC
            """.trimIndent(),
            arrayOf(cycleId)
        ).use { c ->
            while (c.moveToNext()) {
                val entryId = c.getString(c.getColumnIndexOrThrow("entry_id"))
                val extIdx = c.getColumnIndexOrThrow("external_tx_id")
                val ev = EntryEvidence(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    entryId = entryId,
                    handlerId = c.getString(c.getColumnIndexOrThrow("handler_id")),
                    channel = EvidenceChannel.fromValue(c.getString(c.getColumnIndexOrThrow("channel"))),
                    externalTxId = if (c.isNull(extIdx)) null else c.getString(extIdx),
                    amount = c.getLong(c.getColumnIndexOrThrow("amount")),
                    merchant = c.getString(c.getColumnIndexOrThrow("merchant")),
                    occurredAt = c.getString(c.getColumnIndexOrThrow("occurred_at")),
                    rawSummary = c.getString(c.getColumnIndexOrThrow("raw_summary")),
                    rawPayload = c.getString(c.getColumnIndexOrThrow("raw_payload")),
                    createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                )
                evidencesByEntry.getOrPut(entryId) { mutableListOf() }.add(ev)
            }
        }

        val entries = mutableListOf<SpendingEntry>()
        db.rawQuery(
            """SELECT * FROM "spending_entries" WHERE "cycle_id" = ? ORDER BY "occurred_at" DESC""",
            arrayOf(cycleId)
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(c.getColumnIndexOrThrow("id"))
                val extIdx = c.getColumnIndexOrThrow("external_tx_id")
                val noteIdx = c.getColumnIndexOrThrow("note")
                entries.add(
                    SpendingEntry(
                        id = id,
                        cycleId = c.getString(c.getColumnIndexOrThrow("cycle_id")),
                        handlerId = c.getString(c.getColumnIndexOrThrow("handler_id")),
                        direction = TransactionDirection.fromValue(c.getString(c.getColumnIndexOrThrow("direction"))),
                        kind = TransactionKind.fromValue(c.getString(c.getColumnIndexOrThrow("kind"))),
                        status = EntryStatus.fromValue(c.getString(c.getColumnIndexOrThrow("status"))),
                        amount = c.getLong(c.getColumnIndexOrThrow("amount")),
                        merchant = c.getString(c.getColumnIndexOrThrow("merchant")),
                        occurredAt = c.getString(c.getColumnIndexOrThrow("occurred_at")),
                        occurredDateKey = c.getString(c.getColumnIndexOrThrow("occurred_date_key")),
                        externalTxId = if (c.isNull(extIdx)) null else c.getString(extIdx),
                        userEdited = c.getInt(c.getColumnIndexOrThrow("user_edited")) == 1,
                        note = if (c.isNull(noteIdx)) null else c.getString(noteIdx),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")),
                        updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                        evidences = evidencesByEntry[id].orEmpty()
                    )
                )
            }
        }
        return entries
    }

    fun insertSpendingEntry(entry: SpendingEntry) {
        val cv = ContentValues().apply {
            put("id", entry.id)
            put("cycle_id", entry.cycleId)
            put("handler_id", entry.handlerId)
            put("direction", entry.direction.value)
            put("kind", entry.kind.value)
            put("status", entry.status.value)
            put("amount", entry.amount)
            put("merchant", entry.merchant)
            put("occurred_at", entry.occurredAt)
            put("occurred_date_key", entry.occurredDateKey)
            put("external_tx_id", entry.externalTxId)
            put("user_edited", if (entry.userEdited) 1 else 0)
            put("note", entry.note)
            put("created_at", entry.createdAt)
            put("updated_at", entry.updatedAt)
        }
        writableDatabase.insertOrThrow("spending_entries", null, cv)
        bumpVersion()
    }

    fun insertEvidence(ev: EntryEvidence) {
        val cv = ContentValues().apply {
            put("id", ev.id)
            put("entry_id", ev.entryId)
            put("handler_id", ev.handlerId)
            put("channel", ev.channel.value)
            put("external_tx_id", ev.externalTxId)
            put("amount", ev.amount)
            put("merchant", ev.merchant)
            put("occurred_at", ev.occurredAt)
            put("raw_summary", ev.rawSummary)
            put("raw_payload", ev.rawPayload)
            put("created_at", ev.createdAt)
        }
        writableDatabase.insertOrThrow("entry_evidences", null, cv)
        bumpVersion()
    }

    fun updateEntryOnMerge(entryId: String, merchant: String, externalTxId: String?) {
        val now = IdrAndWib.nowIsoUtc()
        if (externalTxId != null) {
            writableDatabase.execSQL(
                """UPDATE "spending_entries" SET "merchant" = ?, "external_tx_id" = COALESCE("external_tx_id", ?), "updated_at" = ? WHERE "id" = ?""",
                arrayOf<Any>(merchant, externalTxId, now, entryId)
            )
        } else {
            val cv = ContentValues().apply {
                put("merchant", merchant)
                put("updated_at", now)
            }
            writableDatabase.update("spending_entries", cv, "id = ?", arrayOf(entryId))
        }
        bumpVersion()
    }

    fun updateEntryDetails(entryId: String, amount: Long, merchant: String, note: String?) {
        val cv = ContentValues().apply {
            put("amount", amount)
            put("merchant", merchant.trim())
            put("note", note?.trim()?.takeIf { it.isNotEmpty() })
            put("user_edited", 1)
            put("updated_at", IdrAndWib.nowIsoUtc())
        }
        writableDatabase.update("spending_entries", cv, "id = ?", arrayOf(entryId))
        bumpVersion()
    }

    fun setEntryStatus(entryId: String, status: EntryStatus) {
        val cv = ContentValues().apply {
            put("status", status.value)
            put("updated_at", IdrAndWib.nowIsoUtc())
        }
        writableDatabase.update("spending_entries", cv, "id = ?", arrayOf(entryId))
        bumpVersion()
    }

    fun deleteSpendingEntry(entryId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val clearRef = ContentValues().apply { putNull("linked_entry_id") }
            db.update("handler_signal_logs", clearRef, "linked_entry_id = ?", arrayOf(entryId))
            db.delete("spending_entries", "id = ?", arrayOf(entryId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun unmergeEvidenceIntoNewEntry(evidenceId: String, newEntryId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var evCycleId: String? = null
            var evHandlerId = ""
            var evDirection = "out"
            var evKind = "expense"
            var evAmount = 0L
            var evMerchant = ""
            var evOccurredAt = ""
            var evExtId: String? = null

            db.rawQuery(
                """
                SELECT ev.*, e."cycle_id", e."direction", e."kind"
                FROM "entry_evidences" ev
                INNER JOIN "spending_entries" e ON e."id" = ev."entry_id"
                WHERE ev."id" = ? LIMIT 1
                """.trimIndent(),
                arrayOf(evidenceId)
            ).use { c ->
                if (!c.moveToFirst()) return
                evCycleId = c.getString(c.getColumnIndexOrThrow("cycle_id"))
                evHandlerId = c.getString(c.getColumnIndexOrThrow("handler_id"))
                evDirection = c.getString(c.getColumnIndexOrThrow("direction"))
                evKind = c.getString(c.getColumnIndexOrThrow("kind"))
                evAmount = c.getLong(c.getColumnIndexOrThrow("amount"))
                evMerchant = c.getString(c.getColumnIndexOrThrow("merchant"))
                evOccurredAt = c.getString(c.getColumnIndexOrThrow("occurred_at"))
                val extIdx = c.getColumnIndexOrThrow("external_tx_id")
                evExtId = if (c.isNull(extIdx)) null else c.getString(extIdx)
            }

            val now = IdrAndWib.nowIsoUtc()
            val entryCv = ContentValues().apply {
                put("id", newEntryId)
                put("cycle_id", evCycleId)
                put("handler_id", evHandlerId)
                put("direction", evDirection)
                put("kind", evKind)
                put("status", EntryStatus.ACTIVE.value)
                put("amount", evAmount)
                put("merchant", evMerchant)
                put("occurred_at", evOccurredAt)
                put("occurred_date_key", IdrAndWib.getWibDateKey(evOccurredAt))
                put("external_tx_id", evExtId)
                put("user_edited", 0)
                putNull("note")
                put("created_at", now)
                put("updated_at", now)
            }
            db.insertOrThrow("spending_entries", null, entryCv)

            val moveCv = ContentValues().apply { put("entry_id", newEntryId) }
            db.update("entry_evidences", moveCv, "id = ?", arrayOf(evidenceId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun insertSignalLog(log: HandlerSignalLog) {
        val cv = ContentValues().apply {
            put("id", log.id)
            put("handler_id", log.handlerId)
            put("channel", log.channel.value)
            put("outcome", log.outcome)
            if (log.amount != null) put("amount", log.amount) else putNull("amount")
            put("merchant", log.merchant)
            put("reason", log.reason)
            put("raw_summary", log.rawSummary)
            put("raw_payload", log.rawPayload)
            put("linked_entry_id", log.linkedEntryId)
            put("occurred_at", log.occurredAt)
            put("created_at", log.createdAt)
        }
        writableDatabase.insertOrThrow("handler_signal_logs", null, cv)
        bumpVersion()
    }

    fun listSignalLogs(limit: Int = 150): List<HandlerSignalLog> {
        val out = mutableListOf<HandlerSignalLog>()
        readableDatabase.rawQuery(
            """SELECT * FROM "handler_signal_logs" ORDER BY "created_at" DESC LIMIT ?""",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val amtIdx = c.getColumnIndexOrThrow("amount")
                val merIdx = c.getColumnIndexOrThrow("merchant")
                val rsnIdx = c.getColumnIndexOrThrow("reason")
                val lnkIdx = c.getColumnIndexOrThrow("linked_entry_id")
                out.add(
                    HandlerSignalLog(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        handlerId = c.getString(c.getColumnIndexOrThrow("handler_id")),
                        channel = EvidenceChannel.fromValue(c.getString(c.getColumnIndexOrThrow("channel"))),
                        outcome = c.getString(c.getColumnIndexOrThrow("outcome")),
                        amount = if (c.isNull(amtIdx)) null else c.getLong(amtIdx),
                        merchant = if (c.isNull(merIdx)) null else c.getString(merIdx),
                        reason = if (c.isNull(rsnIdx)) null else c.getString(rsnIdx),
                        rawSummary = c.getString(c.getColumnIndexOrThrow("raw_summary")),
                        rawPayload = c.getString(c.getColumnIndexOrThrow("raw_payload")),
                        linkedEntryId = if (c.isNull(lnkIdx)) null else c.getString(lnkIdx),
                        occurredAt = c.getString(c.getColumnIndexOrThrow("occurred_at")),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun deleteSignalLog(logId: String, deleteLinkedEntry: Boolean = true) {
        var linkedId: String? = null
        readableDatabase.rawQuery(
            """SELECT "linked_entry_id" FROM "handler_signal_logs" WHERE "id" = ? LIMIT 1""",
            arrayOf(logId)
        ).use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndexOrThrow("linked_entry_id")
                if (!c.isNull(idx)) linkedId = c.getString(idx)
            }
        }
        writableDatabase.delete("handler_signal_logs", "id = ?", arrayOf(logId))
        if (deleteLinkedEntry && linkedId != null) {
            deleteSpendingEntry(linkedId!!)
        } else {
            bumpVersion()
        }
    }

    fun clearAllSignalLogs() {
        writableDatabase.delete("handler_signal_logs", null, null)
        bumpVersion()
    }

    fun hasProcessedNotification(notificationId: String): Boolean {
        readableDatabase.rawQuery(
            """SELECT 1 FROM "processed_notification_ids" WHERE "notification_id" = ? LIMIT 1""",
            arrayOf(notificationId)
        ).use { c ->
            return c.moveToFirst()
        }
    }

    fun markNotificationProcessed(
        notificationId: String,
        processedAt: String = IdrAndWib.nowIsoUtc(),
        maxRows: Int = 500
    ) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("notification_id", notificationId)
            put("processed_at", processedAt)
        }
        db.insertWithOnConflict(
            "processed_notification_ids",
            null,
            cv,
            SQLiteDatabase.CONFLICT_IGNORE
        )
        db.execSQL(
            """
            DELETE FROM "processed_notification_ids"
            WHERE "notification_id" NOT IN (
                SELECT "notification_id" FROM "processed_notification_ids"
                ORDER BY "processed_at" DESC
                LIMIT ?
            )
            """.trimIndent(),
            arrayOf<Any>(maxRows)
        )
    }

    fun insertDiagnosticLog(entry: DiagnosticLogEntry, maxRows: Int = 300) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("id", entry.id)
            put("event_type", entry.eventType)
            put("level", entry.level)
            put("message", entry.message)
            put("details", entry.details)
            put("created_at", entry.createdAt)
        }
        db.insertOrThrow("listener_diagnostic_logs", null, cv)
        db.execSQL(
            """
            DELETE FROM "listener_diagnostic_logs"
            WHERE "id" NOT IN (
                SELECT "id" FROM "listener_diagnostic_logs"
                ORDER BY "created_at" DESC
                LIMIT ?
            )
            """.trimIndent(),
            arrayOf<Any>(maxRows)
        )
        bumpVersion()
    }

    fun listDiagnosticLogs(limit: Int = 150): List<DiagnosticLogEntry> {
        val out = mutableListOf<DiagnosticLogEntry>()
        readableDatabase.rawQuery(
            """SELECT * FROM "listener_diagnostic_logs" ORDER BY "created_at" DESC LIMIT ?""",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val detIdx = c.getColumnIndexOrThrow("details")
                out.add(
                    DiagnosticLogEntry(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        eventType = c.getString(c.getColumnIndexOrThrow("event_type")),
                        level = c.getString(c.getColumnIndexOrThrow("level")),
                        message = c.getString(c.getColumnIndexOrThrow("message")),
                        details = if (c.isNull(detIdx)) null else c.getString(detIdx),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun clearDiagnosticLogs() {
        writableDatabase.delete("listener_diagnostic_logs", null, null)
        bumpVersion()
    }

    companion object {
        private const val DB_NAME = "uangmu_native.db"
        private const val DB_VERSION = 4

        @Volatile
        private var instance: UangmuDatabase? = null

        fun getInstance(context: Context): UangmuDatabase =
            instance ?: synchronized(this) {
                instance ?: UangmuDatabase(context).also { instance = it }
            }
    }
}
