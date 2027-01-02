package app.uangmu.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.uangmu.android.domain.ClaimsCodec
import app.uangmu.android.domain.CycleConfig
import app.uangmu.android.domain.DiagnosticLogEntry
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryProjector
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.EvidenceClaims
import app.uangmu.android.domain.FieldClaim
import app.uangmu.android.domain.FieldPriority
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.PayableOrigin
import app.uangmu.android.domain.PayableRecord
import app.uangmu.android.domain.PayableStatus
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.SignalReparser
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import java.util.UUID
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
                "payment_rail" TEXT,
                "source_pocket" TEXT,
                "destination_pocket" TEXT,
                "what_priority" INTEGER NOT NULL DEFAULT 70,
                "income_disposition" TEXT NOT NULL DEFAULT 'unassigned',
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
                "archetype_id" TEXT,
                "claims_json" TEXT,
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
        createReceivablesTables(db)
        createPayablesTables(db)
    }

    private fun createPayablesTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "payables" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "cycle_id" TEXT NOT NULL,
                "entry_id" TEXT,
                "counterparty" TEXT NOT NULL,
                "origin" TEXT NOT NULL DEFAULT 'ditalangin',
                "amount_total" INTEGER NOT NULL,
                "amount_settled" INTEGER NOT NULL DEFAULT 0,
                "status" TEXT NOT NULL DEFAULT 'active',
                "note" TEXT,
                "occurred_date_key" TEXT NOT NULL,
                "created_at" TEXT NOT NULL,
                "updated_at" TEXT NOT NULL,
                FOREIGN KEY ("entry_id") REFERENCES "spending_entries"("id") ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_payables_cycle_status"
            ON "payables" ("cycle_id", "status", "created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_payables_entry"
            ON "payables" ("entry_id")
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "payable_settlements" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "payable_id" TEXT NOT NULL,
                "amount" INTEGER NOT NULL,
                "expense_entry_id" TEXT,
                "note" TEXT,
                "created_at" TEXT NOT NULL,
                FOREIGN KEY ("payable_id") REFERENCES "payables"("id") ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_payable_settlements_payable"
            ON "payable_settlements" ("payable_id", "created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_payable_settlements_expense_entry"
            ON "payable_settlements" ("expense_entry_id")
            """.trimIndent()
        )
    }

    private fun createReceivablesTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "receivables" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "cycle_id" TEXT NOT NULL,
                "entry_id" TEXT NOT NULL,
                "counterparty" TEXT NOT NULL,
                "amount_total" INTEGER NOT NULL,
                "amount_settled" INTEGER NOT NULL DEFAULT 0,
                "status" TEXT NOT NULL DEFAULT 'active',
                "created_at" TEXT NOT NULL,
                "updated_at" TEXT NOT NULL,
                FOREIGN KEY ("entry_id") REFERENCES "spending_entries"("id") ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_receivables_cycle_status"
            ON "receivables" ("cycle_id", "status", "created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_receivables_entry"
            ON "receivables" ("entry_id")
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "receivable_settlements" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "receivable_id" TEXT NOT NULL,
                "amount" INTEGER NOT NULL,
                "signal_log_id" TEXT,
                "income_entry_id" TEXT,
                "note" TEXT,
                "created_at" TEXT NOT NULL,
                FOREIGN KEY ("receivable_id") REFERENCES "receivables"("id") ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_settlements_receivable"
            ON "receivable_settlements" ("receivable_id", "created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_settlements_income_entry"
            ON "receivable_settlements" ("income_entry_id")
            """.trimIndent()
        )
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, definition: String) {
        var exists = false
        db.rawQuery("""PRAGMA table_info("$table")""", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0 && c.getString(nameIdx) == column) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("""ALTER TABLE "$table" ADD COLUMN "$column" $definition""")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
        if (oldVersion < 3) {
            ensureColumn(db, "cycles", "daily_target", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 5) {
            ensureColumn(db, "entry_evidences", "archetype_id", "TEXT")
            ensureColumn(db, "entry_evidences", "claims_json", "TEXT")
            ensureColumn(db, "spending_entries", "payment_rail", "TEXT")
            ensureColumn(db, "spending_entries", "source_pocket", "TEXT")
            ensureColumn(db, "spending_entries", "what_priority", "INTEGER NOT NULL DEFAULT 70")
        }
        if (oldVersion < 6) {
            createReceivablesTables(db)
        }
        if (oldVersion < 7) {
            ensureColumn(db, "spending_entries", "destination_pocket", "TEXT")
            ensureColumn(db, "spending_entries", "income_disposition", "TEXT NOT NULL DEFAULT 'unassigned'")
            ensureColumn(db, "receivable_settlements", "income_entry_id", "TEXT")
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS "idx_settlements_income_entry"
                ON "receivable_settlements" ("income_entry_id")
                """.trimIndent()
            )
        }
        if (oldVersion < 8) {
            createPayablesTables(db)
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

    private fun readEvidenceFromCursor(c: android.database.Cursor): EntryEvidence {
        val extIdx = c.getColumnIndexOrThrow("external_tx_id")
        val archIdx = c.getColumnIndex("archetype_id")
        val claimsIdx = c.getColumnIndex("claims_json")
        return EntryEvidence(
            id = c.getString(c.getColumnIndexOrThrow("id")),
            entryId = c.getString(c.getColumnIndexOrThrow("entry_id")),
            handlerId = c.getString(c.getColumnIndexOrThrow("handler_id")),
            channel = EvidenceChannel.fromValue(c.getString(c.getColumnIndexOrThrow("channel"))),
            externalTxId = if (c.isNull(extIdx)) null else c.getString(extIdx),
            amount = c.getLong(c.getColumnIndexOrThrow("amount")),
            merchant = c.getString(c.getColumnIndexOrThrow("merchant")),
            occurredAt = c.getString(c.getColumnIndexOrThrow("occurred_at")),
            rawSummary = c.getString(c.getColumnIndexOrThrow("raw_summary")),
            rawPayload = c.getString(c.getColumnIndexOrThrow("raw_payload")),
            createdAt = c.getString(c.getColumnIndexOrThrow("created_at")),
            archetypeId = if (archIdx >= 0 && !c.isNull(archIdx)) c.getString(archIdx) else null,
            claims = if (claimsIdx >= 0 && !c.isNull(claimsIdx)) ClaimsCodec.decode(c.getString(claimsIdx)) else EvidenceClaims()
        )
    }

    private fun readEntryFromCursor(
        c: android.database.Cursor,
        evidences: List<EntryEvidence>
    ): UangmuEntry {
        val extIdx = c.getColumnIndexOrThrow("external_tx_id")
        val noteIdx = c.getColumnIndexOrThrow("note")
        val railIdx = c.getColumnIndex("payment_rail")
        val pocketIdx = c.getColumnIndex("source_pocket")
        val destPocketIdx = c.getColumnIndex("destination_pocket")
        val prioIdx = c.getColumnIndex("what_priority")
        val dispIdx = c.getColumnIndex("income_disposition")
        return UangmuEntry(
            id = c.getString(c.getColumnIndexOrThrow("id")),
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
            evidences = evidences,
            paymentRail = if (railIdx >= 0 && !c.isNull(railIdx)) c.getString(railIdx) else null,
            sourcePocket = if (pocketIdx >= 0 && !c.isNull(pocketIdx)) c.getString(pocketIdx) else null,
            destinationPocket = if (destPocketIdx >= 0 && !c.isNull(destPocketIdx)) c.getString(destPocketIdx) else null,
            whatPriority = if (prioIdx >= 0 && !c.isNull(prioIdx)) c.getInt(prioIdx) else FieldPriority.NOTIF_FACT,
            incomeDisposition = if (dispIdx >= 0 && !c.isNull(dispIdx)) {
                IncomeDisposition.fromValue(c.getString(dispIdx))
            } else IncomeDisposition.UNASSIGNED
        )
    }

    fun listCycleEntriesWithEvidences(cycleId: String): List<UangmuEntry> {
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
                val ev = readEvidenceFromCursor(c)
                evidencesByEntry.getOrPut(ev.entryId) { mutableListOf() }.add(ev)
            }
        }

        val lentTotalsByEntry = mutableMapOf<String, Triple<Long, Long, Long>>()
        db.rawQuery(
            """
            SELECT "entry_id", "amount_total", "amount_settled", "status"
            FROM "receivables"
            WHERE "cycle_id" = ?
            """.trimIndent(),
            arrayOf(cycleId)
        ).use { c ->
            while (c.moveToNext()) {
                val eId = c.getString(0)
                val total = c.getLong(1)
                val settled = c.getLong(2)
                val status = ReceivableStatus.fromValue(c.getString(3))
                val active = if (status == ReceivableStatus.ACTIVE) max(0L, total - settled) else 0L
                val prev = lentTotalsByEntry[eId] ?: Triple(0L, 0L, 0L)
                lentTotalsByEntry[eId] = Triple(prev.first + total, prev.second + settled, prev.third + active)
            }
        }

        val settledOutByIncomeEntry = mutableMapOf<String, Long>()
        db.rawQuery(
            """
            SELECT "income_entry_id", SUM("amount")
            FROM "receivable_settlements"
            WHERE "income_entry_id" IS NOT NULL
            GROUP BY "income_entry_id"
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val incId = c.getString(0)
                if (!incId.isNullOrBlank()) {
                    settledOutByIncomeEntry[incId] = c.getLong(1)
                }
            }
        }

        val debtRepaidByExpenseEntry = mutableMapOf<String, Long>()
        db.rawQuery(
            """
            SELECT "expense_entry_id", SUM("amount")
            FROM "payable_settlements"
            WHERE "expense_entry_id" IS NOT NULL
            GROUP BY "expense_entry_id"
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val expId = c.getString(0)
                if (!expId.isNullOrBlank()) {
                    debtRepaidByExpenseEntry[expId] = c.getLong(1)
                }
            }
        }

        val entries = mutableListOf<UangmuEntry>()
        db.rawQuery(
            """SELECT * FROM "spending_entries" WHERE "cycle_id" = ? ORDER BY "occurred_at" DESC""",
            arrayOf(cycleId)
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(c.getColumnIndexOrThrow("id"))
                val lent = lentTotalsByEntry[id] ?: Triple(0L, 0L, 0L)
                entries.add(
                    readEntryFromCursor(c, evidencesByEntry[id].orEmpty()).copy(
                        lentTotal = lent.first,
                        lentSettled = lent.second,
                        lentActive = lent.third,
                        settledOutTotal = settledOutByIncomeEntry[id] ?: 0L,
                        debtRepaidTotal = debtRepaidByExpenseEntry[id] ?: 0L
                    )
                )
            }
        }
        return entries
    }

    fun insertEntry(entry: UangmuEntry) {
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
            put("payment_rail", entry.paymentRail)
            put("source_pocket", entry.sourcePocket)
            put("destination_pocket", entry.destinationPocket)
            put("what_priority", entry.whatPriority)
            put("income_disposition", entry.incomeDisposition.value)
            put("created_at", entry.createdAt)
            put("updated_at", entry.updatedAt)
        }
        writableDatabase.insertOrThrow("spending_entries", null, cv)
        bumpVersion()
    }

    private fun buildEvidenceCv(ev: EntryEvidence): ContentValues = ContentValues().apply {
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
        put("archetype_id", ev.archetypeId)
        put("claims_json", if (ev.claims.isEmpty()) null else ClaimsCodec.encode(ev.claims))
        put("created_at", ev.createdAt)
    }

    fun insertEvidence(ev: EntryEvidence) {
        writableDatabase.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev))
        bumpVersion()
    }

    private fun reprojectEntryInTx(db: SQLiteDatabase, entryId: String) {
        val evidences = mutableListOf<EntryEvidence>()
        db.rawQuery(
            """SELECT * FROM "entry_evidences" WHERE "entry_id" = ? ORDER BY "created_at" ASC""",
            arrayOf(entryId)
        ).use { c ->
            while (c.moveToNext()) evidences.add(readEvidenceFromCursor(c))
        }
        var base: UangmuEntry? = null
        db.rawQuery(
            """SELECT * FROM "spending_entries" WHERE "id" = ? LIMIT 1""",
            arrayOf(entryId)
        ).use { c ->
            if (c.moveToFirst()) base = readEntryFromCursor(c, evidences)
        }
        val current = base ?: return
        val projected = EntryProjector.project(current, evidences)
        val cv = ContentValues().apply {
            put("direction", projected.direction.value)
            put("kind", projected.kind.value)
            put("amount", projected.amount)
            put("merchant", projected.merchant)
            put("occurred_at", projected.occurredAt)
            put("occurred_date_key", projected.occurredDateKey)
            put("external_tx_id", projected.externalTxId)
            put("note", projected.note)
            put("user_edited", if (projected.userEdited) 1 else 0)
            put("payment_rail", projected.paymentRail)
            put("source_pocket", projected.sourcePocket)
            put("destination_pocket", projected.destinationPocket)
            put("what_priority", projected.whatPriority)
            put("updated_at", IdrAndWib.nowIsoUtc())
        }
        db.update("spending_entries", cv, "id = ?", arrayOf(entryId))
    }

    private fun rollbackSettlementsForIncomeEntryInTx(db: SQLiteDatabase, incomeEntryId: String) {
        val settlements = mutableListOf<Pair<String, Long>>()
        db.rawQuery(
            """SELECT "receivable_id", "amount" FROM "receivable_settlements" WHERE "income_entry_id" = ?""",
            arrayOf(incomeEntryId)
        ).use { c ->
            while (c.moveToNext()) {
                settlements.add(c.getString(0) to c.getLong(1))
            }
        }
        if (settlements.isEmpty()) return
        val now = IdrAndWib.nowIsoUtc()
        for ((receivableId, amount) in settlements) {
            var total = 0L
            var settled = 0L
            var status = ReceivableStatus.ACTIVE.value
            var found = false
            db.rawQuery(
                """SELECT "amount_total", "amount_settled", "status" FROM "receivables" WHERE "id" = ? LIMIT 1""",
                arrayOf(receivableId)
            ).use { c ->
                if (c.moveToFirst()) {
                    total = c.getLong(0)
                    settled = c.getLong(1)
                    status = c.getString(2)
                    found = true
                }
            }
            if (!found) continue
            val newSettled = max(0L, settled - amount)
            val newStatus = if (status == ReceivableStatus.SETTLED.value && newSettled < total) {
                ReceivableStatus.ACTIVE.value
            } else status
            val rCv = ContentValues().apply {
                put("amount_settled", newSettled)
                put("status", newStatus)
                put("updated_at", now)
            }
            db.update("receivables", rCv, "id = ?", arrayOf(receivableId))
        }
        db.delete("receivable_settlements", "income_entry_id = ?", arrayOf(incomeEntryId))
    }

    private fun rollbackPayableSettlementsForExpenseEntryInTx(db: SQLiteDatabase, expenseEntryId: String) {
        val settlements = mutableListOf<Pair<String, Long>>()
        db.rawQuery(
            """SELECT "payable_id", "amount" FROM "payable_settlements" WHERE "expense_entry_id" = ?""",
            arrayOf(expenseEntryId)
        ).use { c ->
            while (c.moveToNext()) {
                settlements.add(c.getString(0) to c.getLong(1))
            }
        }
        if (settlements.isEmpty()) return
        val now = IdrAndWib.nowIsoUtc()
        for ((payableId, amount) in settlements) {
            var total = 0L
            var settled = 0L
            var status = PayableStatus.ACTIVE.value
            var found = false
            db.rawQuery(
                """SELECT "amount_total", "amount_settled", "status" FROM "payables" WHERE "id" = ? LIMIT 1""",
                arrayOf(payableId)
            ).use { c ->
                if (c.moveToFirst()) {
                    total = c.getLong(0)
                    settled = c.getLong(1)
                    status = c.getString(2)
                    found = true
                }
            }
            if (!found) continue
            val newSettled = max(0L, settled - amount)
            val newStatus = if (status == PayableStatus.SETTLED.value && newSettled < total) {
                PayableStatus.ACTIVE.value
            } else status
            val pCv = ContentValues().apply {
                put("amount_settled", newSettled)
                put("status", newStatus)
                put("updated_at", now)
            }
            db.update("payables", pCv, "id = ?", arrayOf(payableId))
        }
        db.delete("payable_settlements", "expense_entry_id = ?", arrayOf(expenseEntryId))
    }

    private fun deleteLinkedPayablesForIncomeEntryInTx(db: SQLiteDatabase, incomeEntryId: String) {
        db.delete("payables", "entry_id = ?", arrayOf(incomeEntryId))
    }

    fun attachEvidenceAndReproject(entryId: String, ev: EntryEvidence) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev.copy(entryId = entryId)))
            reprojectEntryInTx(db, entryId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun fortifyEntryManual(entryId: String, newAmount: Long, newMerchant: String, newNote: String?) {
        val db = writableDatabase
        val now = IdrAndWib.nowIsoUtc()
        db.beginTransaction()
        try {
            val evidences = mutableListOf<EntryEvidence>()
            db.rawQuery(
                """SELECT * FROM "entry_evidences" WHERE "entry_id" = ? ORDER BY "created_at" ASC""",
                arrayOf(entryId)
            ).use { c ->
                while (c.moveToNext()) evidences.add(readEvidenceFromCursor(c))
            }
            var current: UangmuEntry? = null
            db.rawQuery(
                """SELECT * FROM "spending_entries" WHERE "id" = ? LIMIT 1""",
                arrayOf(entryId)
            ).use { c ->
                if (c.moveToFirst()) current = readEntryFromCursor(c, evidences)
            }
            val entry = current ?: return
            val cleanMerchant = newMerchant.trim()
            val cleanNote = newNote?.trim()?.takeIf { it.isNotEmpty() }

            val amountClaim = if (newAmount > 0L && newAmount != entry.amount) {
                FieldClaim(newAmount, FieldPriority.USER_EXPLICIT)
            } else null
            val whatClaim = if (cleanMerchant.isNotEmpty() && (cleanMerchant != entry.merchant || entry.needsContext)) {
                FieldClaim(cleanMerchant, FieldPriority.USER_EXPLICIT)
            } else null
            val noteClaim = if (cleanNote != null && cleanNote != entry.note) {
                FieldClaim(cleanNote, FieldPriority.USER_EXPLICIT)
            } else null

            val sparseClaims = EvidenceClaims(
                amount = amountClaim,
                what = whatClaim,
                note = noteClaim
            )
            if (sparseClaims.isEmpty()) return

            val summaryParts = buildList {
                if (whatClaim != null) add("keterangan: ${whatClaim.value}")
                if (amountClaim != null) add("nominal: ${IdrAndWib.formatIdr(amountClaim.value)}")
                if (noteClaim != null) add("catatan: ${noteClaim.value}")
            }
            val ev = EntryEvidence(
                id = UUID.randomUUID().toString(),
                entryId = entryId,
                handlerId = "manual",
                channel = EvidenceChannel.MANUAL,
                externalTxId = null,
                amount = amountClaim?.value ?: entry.amount,
                merchant = whatClaim?.value ?: entry.merchant,
                occurredAt = entry.occurredAt,
                rawSummary = "Fortifikasi manual · ${summaryParts.joinToString(", ")}",
                rawPayload = ClaimsCodec.encode(sparseClaims),
                createdAt = now,
                archetypeId = "manual.fortification",
                claims = sparseClaims
            )
            db.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev))
            reprojectEntryInTx(db, entryId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (status == EntryStatus.DISPUTED) {
                rollbackSettlementsForIncomeEntryInTx(db, entryId)
                rollbackPayableSettlementsForExpenseEntryInTx(db, entryId)
                deleteLinkedPayablesForIncomeEntryInTx(db, entryId)
            }
            val cv = ContentValues().apply {
                put("status", status.value)
                put("updated_at", IdrAndWib.nowIsoUtc())
            }
            db.update("spending_entries", cv, "id = ?", arrayOf(entryId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun setEntryIncomeDisposition(entryId: String, disposition: IncomeDisposition) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (disposition != IncomeDisposition.RECEIVABLE_REPAYMENT) {
                rollbackSettlementsForIncomeEntryInTx(db, entryId)
            }
            if (disposition != IncomeDisposition.LOAN_BORROWED) {
                deleteLinkedPayablesForIncomeEntryInTx(db, entryId)
            }
            val cv = ContentValues().apply {
                put("income_disposition", disposition.value)
                put("updated_at", IdrAndWib.nowIsoUtc())
            }
            db.update("spending_entries", cv, "id = ?", arrayOf(entryId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun reclassifyEntryKind(entryId: String, newKind: TransactionKind) {
        val db = writableDatabase
        val now = IdrAndWib.nowIsoUtc()
        db.beginTransaction()
        try {
            var current: UangmuEntry? = null
            db.rawQuery(
                """SELECT * FROM "spending_entries" WHERE "id" = ? LIMIT 1""",
                arrayOf(entryId)
            ).use { c ->
                if (c.moveToFirst()) current = readEntryFromCursor(c, emptyList())
            }
            val entry = current ?: return
            if (newKind != TransactionKind.INCOME) {
                rollbackSettlementsForIncomeEntryInTx(db, entryId)
                deleteLinkedPayablesForIncomeEntryInTx(db, entryId)
            }
            if (newKind != TransactionKind.EXPENSE) {
                rollbackPayableSettlementsForExpenseEntryInTx(db, entryId)
            }
            val nextDirection = when (newKind) {
                TransactionKind.INCOME -> TransactionDirection.IN
                TransactionKind.EXPENSE -> TransactionDirection.OUT
                TransactionKind.TRANSFER -> entry.direction
            }
            val sparse = EvidenceClaims(
                kind = FieldClaim(newKind.value, FieldPriority.USER_EXPLICIT),
                direction = FieldClaim(nextDirection.value, FieldPriority.USER_EXPLICIT)
            )
            val label = when (newKind) {
                TransactionKind.EXPENSE -> "Pengeluaran"
                TransactionKind.INCOME -> "Uang Masuk"
                TransactionKind.TRANSFER -> "Transfer"
            }
            val ev = EntryEvidence(
                id = UUID.randomUUID().toString(),
                entryId = entryId,
                handlerId = "manual",
                channel = EvidenceChannel.MANUAL,
                externalTxId = null,
                amount = entry.amount,
                merchant = entry.merchant,
                occurredAt = entry.occurredAt,
                rawSummary = "Fortifikasi manual · jenis: $label",
                rawPayload = ClaimsCodec.encode(sparse),
                createdAt = now,
                archetypeId = "manual.fortification",
                claims = sparse
            )
            db.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev))
            reprojectEntryInTx(db, entryId)
            if (newKind != TransactionKind.INCOME) {
                val resetCv = ContentValues().apply {
                    put("income_disposition", IncomeDisposition.UNASSIGNED.value)
                    put("updated_at", now)
                }
                db.update("spending_entries", resetCv, "id = ?", arrayOf(entryId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun deleteEntry(entryId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            rollbackSettlementsForIncomeEntryInTx(db, entryId)
            rollbackPayableSettlementsForExpenseEntryInTx(db, entryId)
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
            var originalEntryId: String? = null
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
                originalEntryId = c.getString(c.getColumnIndexOrThrow("entry_id"))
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
                putNull("payment_rail")
                putNull("source_pocket")
                putNull("destination_pocket")
                put("what_priority", FieldPriority.NOTIF_FACT)
                put("income_disposition", IncomeDisposition.UNASSIGNED.value)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insertOrThrow("spending_entries", null, entryCv)

            val moveCv = ContentValues().apply { put("entry_id", newEntryId) }
            db.update("entry_evidences", moveCv, "id = ?", arrayOf(evidenceId))
            reprojectEntryInTx(db, newEntryId)
            originalEntryId?.let { reprojectEntryInTx(db, it) }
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
            deleteEntry(linkedId!!)
        } else {
            bumpVersion()
        }
    }

    fun clearAllSignalLogs() {
        writableDatabase.delete("handler_signal_logs", null, null)
        bumpVersion()
    }

    private fun readSignalLogFromCursor(c: android.database.Cursor): HandlerSignalLog {
        val amtIdx = c.getColumnIndexOrThrow("amount")
        val merIdx = c.getColumnIndexOrThrow("merchant")
        val rsnIdx = c.getColumnIndexOrThrow("reason")
        val lnkIdx = c.getColumnIndexOrThrow("linked_entry_id")
        return HandlerSignalLog(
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
    }

    fun getSignalLogById(logId: String): HandlerSignalLog? {
        readableDatabase.rawQuery(
            """SELECT * FROM "handler_signal_logs" WHERE "id" = ? LIMIT 1""",
            arrayOf(logId)
        ).use { c ->
            return if (c.moveToFirst()) readSignalLogFromCursor(c) else null
        }
    }

    fun listUnparsedSignalLogs(limit: Int = 200): List<HandlerSignalLog> {
        val out = mutableListOf<HandlerSignalLog>()
        readableDatabase.rawQuery(
            """SELECT * FROM "handler_signal_logs" WHERE "outcome" = 'unparsed' ORDER BY "created_at" ASC LIMIT ?""",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(readSignalLogFromCursor(c))
        }
        return out
    }

    fun updateSignalLogOutcome(logId: String, outcome: String, reason: String?) {
        val cv = ContentValues().apply {
            put("outcome", outcome)
            if (reason != null) put("reason", reason) else putNull("reason")
        }
        writableDatabase.update("handler_signal_logs", cv, "id = ?", arrayOf(logId))
        bumpVersion()
    }

    fun pruneOldNonNominalUnparsedLogs(
        maxAgeDays: Int = 7,
        maxCount: Int = 50,
        nowIso: String = IdrAndWib.nowIsoUtc()
    ): Int {
        val nowEpochMs = IdrAndWib.parseIsoToEpochMs(nowIso) ?: System.currentTimeMillis()
        val unparsedLogs = listUnparsedSignalLogs(limit = 500)
        val idsToDelete = SignalReparser.selectNonNominalUnparsedLogIdsToPrune(
            logs = unparsedLogs,
            nowEpochMs = nowEpochMs,
            maxAgeDays = maxAgeDays,
            maxCount = maxCount
        )
        if (idsToDelete.isEmpty()) return 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (id in idsToDelete) {
                db.delete("handler_signal_logs", "id = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
        return idsToDelete.size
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

    fun listCycleReceivables(cycleId: String): List<ReceivableRecord> {
        val out = mutableListOf<ReceivableRecord>()
        readableDatabase.rawQuery(
            """SELECT * FROM "receivables" WHERE "cycle_id" = ? ORDER BY "status" ASC, "created_at" DESC""",
            arrayOf(cycleId)
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ReceivableRecord(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        cycleId = c.getString(c.getColumnIndexOrThrow("cycle_id")),
                        entryId = c.getString(c.getColumnIndexOrThrow("entry_id")),
                        counterparty = c.getString(c.getColumnIndexOrThrow("counterparty")),
                        amountTotal = c.getLong(c.getColumnIndexOrThrow("amount_total")),
                        amountSettled = c.getLong(c.getColumnIndexOrThrow("amount_settled")),
                        status = ReceivableStatus.fromValue(c.getString(c.getColumnIndexOrThrow("status"))),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")),
                        updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return out
    }

    fun listSettledSignalLogIds(): Set<String> {
        val out = mutableSetOf<String>()
        readableDatabase.rawQuery(
            """SELECT DISTINCT "signal_log_id" FROM "receivable_settlements" WHERE "signal_log_id" IS NOT NULL""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                if (!id.isNullOrBlank()) out.add(id)
            }
        }
        return out
    }

    fun saveEntryTalanganSplit(
        entryId: String,
        cycleId: String,
        whatLabel: String?,
        items: List<Pair<String, Long>>
    ) {
        val validItems = items.map { it.first.trim().ifBlank { "Teman" } to it.second }.filter { it.second > 0L }
        if (validItems.isEmpty()) return
        val now = IdrAndWib.nowIsoUtc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("receivables", """"entry_id" = ? AND "status" = 'active'""", arrayOf(entryId))
            for ((name, amt) in validItems) {
                val cv = ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("cycle_id", cycleId)
                    put("entry_id", entryId)
                    put("counterparty", name)
                    put("amount_total", amt)
                    put("amount_settled", 0L)
                    put("status", ReceivableStatus.ACTIVE.value)
                    put("created_at", now)
                    put("updated_at", now)
                }
                db.insertOrThrow("receivables", null, cv)
            }
            val cleanWhat = whatLabel?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanWhat != null) {
                val sparse = EvidenceClaims(what = FieldClaim(cleanWhat, FieldPriority.USER_EXPLICIT))
                val ev = EntryEvidence(
                    id = UUID.randomUUID().toString(),
                    entryId = entryId,
                    handlerId = "manual",
                    channel = EvidenceChannel.MANUAL,
                    externalTxId = null,
                    amount = 0L,
                    merchant = cleanWhat,
                    occurredAt = now,
                    rawSummary = "Fortifikasi talangan · $cleanWhat",
                    rawPayload = ClaimsCodec.encode(sparse),
                    createdAt = now,
                    archetypeId = "manual.fortification",
                    claims = sparse
                )
                db.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev))
                reprojectEntryInTx(db, entryId)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun recordReceivableRepayment(
        receivableId: String,
        amount: Long,
        signalLogId: String? = null,
        incomeEntryId: String? = null,
        note: String? = null
    ) {
        if (amount <= 0L) return
        val now = IdrAndWib.nowIsoUtc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            var total = 0L
            var settled = 0L
            var found = false
            db.rawQuery(
                """SELECT "amount_total", "amount_settled" FROM "receivables" WHERE "id" = ? LIMIT 1""",
                arrayOf(receivableId)
            ).use { c ->
                if (c.moveToFirst()) {
                    total = c.getLong(0)
                    settled = c.getLong(1)
                    found = true
                }
            }
            if (!found) return
            val applied = minOf(amount, max(0L, total - settled))
            if (applied <= 0L) return
            val newSettled = settled + applied
            val newStatus = if (newSettled >= total) ReceivableStatus.SETTLED.value else ReceivableStatus.ACTIVE.value

            val sCv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("receivable_id", receivableId)
                put("amount", applied)
                put("signal_log_id", signalLogId)
                put("income_entry_id", incomeEntryId)
                put("note", note?.trim()?.takeIf { it.isNotEmpty() })
                put("created_at", now)
            }
            db.insertOrThrow("receivable_settlements", null, sCv)

            val rCv = ContentValues().apply {
                put("amount_settled", newSettled)
                put("status", newStatus)
                put("updated_at", now)
            }
            db.update("receivables", rCv, "id = ?", arrayOf(receivableId))

            if (incomeEntryId != null) {
                val incCv = ContentValues().apply {
                    put("income_disposition", IncomeDisposition.RECEIVABLE_REPAYMENT.value)
                    put("updated_at", now)
                }
                db.update("spending_entries", incCv, "id = ?", arrayOf(incomeEntryId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun forgiveReceivable(receivableId: String) {
        val cv = ContentValues().apply {
            put("status", ReceivableStatus.FORGIVEN.value)
            put("updated_at", IdrAndWib.nowIsoUtc())
        }
        writableDatabase.update("receivables", cv, "id = ?", arrayOf(receivableId))
        bumpVersion()
    }

    fun deleteReceivable(receivableId: String) {
        writableDatabase.delete("receivables", "id = ?", arrayOf(receivableId))
        bumpVersion()
    }

    fun listCyclePayables(cycleId: String): List<PayableRecord> {
        val out = mutableListOf<PayableRecord>()
        readableDatabase.rawQuery(
            """SELECT * FROM "payables" WHERE "cycle_id" = ? ORDER BY "status" ASC, "created_at" DESC""",
            arrayOf(cycleId)
        ).use { c ->
            while (c.moveToNext()) {
                val entryIdx = c.getColumnIndexOrThrow("entry_id")
                val noteIdx = c.getColumnIndexOrThrow("note")
                out.add(
                    PayableRecord(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        cycleId = c.getString(c.getColumnIndexOrThrow("cycle_id")),
                        entryId = if (c.isNull(entryIdx)) null else c.getString(entryIdx),
                        counterparty = c.getString(c.getColumnIndexOrThrow("counterparty")),
                        origin = PayableOrigin.fromValue(c.getString(c.getColumnIndexOrThrow("origin"))),
                        amountTotal = c.getLong(c.getColumnIndexOrThrow("amount_total")),
                        amountSettled = c.getLong(c.getColumnIndexOrThrow("amount_settled")),
                        status = PayableStatus.fromValue(c.getString(c.getColumnIndexOrThrow("status"))),
                        note = if (c.isNull(noteIdx)) null else c.getString(noteIdx),
                        occurredDateKey = c.getString(c.getColumnIndexOrThrow("occurred_date_key")),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")),
                        updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return out
    }

    fun createPayable(
        cycleId: String,
        counterparty: String,
        amountTotal: Long,
        origin: PayableOrigin,
        note: String? = null,
        entryId: String? = null,
        occurredDateKey: String = IdrAndWib.getWibDateKey()
    ): PayableRecord {
        val now = IdrAndWib.nowIsoUtc()
        val id = UUID.randomUUID().toString()
        val cleanName = counterparty.trim().ifBlank {
            if (origin == PayableOrigin.DITALANGIN) "Talangan / PayLater" else "Pinjaman"
        }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val cv = ContentValues().apply {
            put("id", id)
            put("cycle_id", cycleId)
            put("entry_id", entryId)
            put("counterparty", cleanName)
            put("origin", origin.value)
            put("amount_total", amountTotal)
            put("amount_settled", 0L)
            put("status", PayableStatus.ACTIVE.value)
            put("note", cleanNote)
            put("occurred_date_key", occurredDateKey)
            put("created_at", now)
            put("updated_at", now)
        }
        writableDatabase.insertOrThrow("payables", null, cv)
        bumpVersion()
        return PayableRecord(
            id = id,
            cycleId = cycleId,
            entryId = entryId,
            counterparty = cleanName,
            origin = origin,
            amountTotal = amountTotal,
            amountSettled = 0L,
            status = PayableStatus.ACTIVE,
            note = cleanNote,
            occurredDateKey = occurredDateKey,
            createdAt = now,
            updatedAt = now
        )
    }

    fun markIncomeEntryAsLoan(entryId: String) {
        val db = writableDatabase
        val now = IdrAndWib.nowIsoUtc()
        db.beginTransaction()
        try {
            var current: UangmuEntry? = null
            db.rawQuery(
                """SELECT * FROM "spending_entries" WHERE "id" = ? LIMIT 1""",
                arrayOf(entryId)
            ).use { c ->
                if (c.moveToFirst()) current = readEntryFromCursor(c, emptyList())
            }
            val entry = current ?: return
            rollbackSettlementsForIncomeEntryInTx(db, entryId)
            deleteLinkedPayablesForIncomeEntryInTx(db, entryId)

            val incCv = ContentValues().apply {
                put("income_disposition", IncomeDisposition.LOAN_BORROWED.value)
                put("updated_at", now)
            }
            db.update("spending_entries", incCv, "id = ?", arrayOf(entryId))

            val pCv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("cycle_id", entry.cycleId)
                put("entry_id", entry.id)
                put("counterparty", entry.merchant.trim().ifBlank { "Pinjaman" })
                put("origin", PayableOrigin.CASH_LOAN.value)
                put("amount_total", entry.amount)
                put("amount_settled", 0L)
                put("status", PayableStatus.ACTIVE.value)
                put("note", entry.note)
                put("occurred_date_key", entry.occurredDateKey)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insertOrThrow("payables", null, pCv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun recordPayableRepayment(
        payableId: String,
        amount: Long,
        expenseEntryId: String? = null,
        note: String? = null
    ) {
        if (amount <= 0L) return
        val now = IdrAndWib.nowIsoUtc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            var total = 0L
            var settled = 0L
            var found = false
            db.rawQuery(
                """SELECT "amount_total", "amount_settled" FROM "payables" WHERE "id" = ? LIMIT 1""",
                arrayOf(payableId)
            ).use { c ->
                if (c.moveToFirst()) {
                    total = c.getLong(0)
                    settled = c.getLong(1)
                    found = true
                }
            }
            if (!found) return
            val applied = minOf(amount, max(0L, total - settled))
            if (applied <= 0L) return
            val newSettled = settled + applied
            val newStatus = if (newSettled >= total) PayableStatus.SETTLED.value else PayableStatus.ACTIVE.value

            val sCv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("payable_id", payableId)
                put("amount", applied)
                put("expense_entry_id", expenseEntryId)
                put("note", note?.trim()?.takeIf { it.isNotEmpty() })
                put("created_at", now)
            }
            db.insertOrThrow("payable_settlements", null, sCv)

            val pCv = ContentValues().apply {
                put("amount_settled", newSettled)
                put("status", newStatus)
                put("updated_at", now)
            }
            db.update("payables", pCv, "id = ?", arrayOf(payableId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun deletePayable(payableId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var linkedEntryId: String? = null
            db.rawQuery(
                """SELECT "entry_id" FROM "payables" WHERE "id" = ? LIMIT 1""",
                arrayOf(payableId)
            ).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    linkedEntryId = c.getString(0)
                }
            }
            if (linkedEntryId != null) {
                val resetCv = ContentValues().apply {
                    put("income_disposition", IncomeDisposition.UNASSIGNED.value)
                    put("updated_at", IdrAndWib.nowIsoUtc())
                }
                db.update(
                    "spending_entries",
                    resetCv,
                    """"id" = ? AND "income_disposition" = ?""",
                    arrayOf(linkedEntryId, IncomeDisposition.LOAN_BORROWED.value)
                )
            }
            db.delete("payables", "id = ?", arrayOf(payableId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    companion object {
        private const val DB_NAME = "uangmu_native.db"
        private const val DB_VERSION = 8

        @Volatile
        private var instance: UangmuDatabase? = null

        fun getInstance(context: Context): UangmuDatabase =
            instance ?: synchronized(this) {
                instance ?: UangmuDatabase(context).also { instance = it }
            }
    }
}
