package app.uangmu.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.uangmu.android.domain.BalanceCheckpoint
import app.uangmu.android.domain.BalanceReconciliation
import app.uangmu.android.domain.BalanceResolutionKind
import app.uangmu.android.domain.ClaimsCodec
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
import app.uangmu.android.domain.LedgerConfig
import app.uangmu.android.domain.PaceSetting
import app.uangmu.android.domain.PayableOrigin
import app.uangmu.android.domain.PayableRecord
import app.uangmu.android.domain.PayableSettlement
import app.uangmu.android.domain.PayableStatus
import app.uangmu.android.domain.RECONCILIATION_ADJUSTMENT_ARCHETYPE_ID
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.Reconciler
import app.uangmu.android.domain.SignalReparser
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.domain.WalletBreakdownItem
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
                "cycle_id" TEXT NOT NULL DEFAULT 'continuous',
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
        createContinuousLedgerTables(db)
    }

    private fun createContinuousLedgerTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "ledger_config" (
                "id" INTEGER PRIMARY KEY CHECK ("id" = 1),
                "initial_liquid_funds" INTEGER NOT NULL,
                "initialized_at" TEXT NOT NULL,
                "initialized_date_key" TEXT NOT NULL,
                "wallet_labels_json" TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "pace_history" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "effective_date_key" TEXT NOT NULL,
                "daily_target" INTEGER NOT NULL,
                "target_date_key" TEXT,
                "protected_reserve" INTEGER NOT NULL DEFAULT 0,
                "created_at" TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_pace_history_effective"
            ON "pace_history" ("effective_date_key" DESC, "created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "balance_checkpoints" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "reconciled_at" TEXT NOT NULL,
                "reconciled_date_key" TEXT NOT NULL,
                "expected_owned_funds" INTEGER NOT NULL,
                "active_debt_at_time" INTEGER NOT NULL,
                "unassigned_income_at_time" INTEGER NOT NULL,
                "expected_physical_cash" INTEGER NOT NULL,
                "actual_physical_cash" INTEGER NOT NULL,
                "delta" INTEGER NOT NULL,
                "resolution_kind" TEXT NOT NULL,
                "adjustment_entry_id" TEXT,
                "breakdown_json" TEXT,
                "note" TEXT,
                FOREIGN KEY ("adjustment_entry_id") REFERENCES "spending_entries"("id") ON DELETE SET NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_balance_checkpoints_at"
            ON "balance_checkpoints" ("reconciled_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "reconciliation_exclusions" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "key_low" TEXT NOT NULL,
                "key_high" TEXT NOT NULL,
                "created_at" TEXT NOT NULL,
                UNIQUE("key_low", "key_high")
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_entries_global_date"
            ON "spending_entries" ("occurred_date_key" DESC, "occurred_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_entries_external_tx"
            ON "spending_entries" ("external_tx_id")
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_receivables_global_status"
            ON "receivables" ("status", "created_at" DESC)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS "idx_payables_global_status"
            ON "payables" ("status", "created_at" DESC)
            """.trimIndent()
        )
    }

    private fun tableExists(db: SQLiteDatabase, tableName: String): Boolean {
        db.rawQuery(
            """SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ? LIMIT 1""",
            arrayOf(tableName)
        ).use { c -> return c.moveToFirst() }
    }

    private fun migrateV8CyclesToContinuousLedger(db: SQLiteDatabase) {
        if (!tableExists(db, "cycles")) return
        var alreadyInitialized = false
        db.rawQuery("""SELECT COUNT(*) FROM "ledger_config"""", null).use { c ->
            if (c.moveToFirst()) alreadyInitialized = c.getLong(0) > 0L
        }
        if (alreadyInitialized) return

        var activeCycleId: String? = null
        var startDateKey = ""
        var targetDateKey = ""
        var totalFunds = 0L
        var savingsTarget = 0L
        var storedDailyTarget = 0L
        var createdAt = ""

        db.rawQuery(
            """SELECT * FROM "cycles" WHERE "is_active" = 1 ORDER BY "created_at" DESC LIMIT 1""",
            null
        ).use { c ->
            if (!c.moveToFirst()) return
            activeCycleId = c.getString(c.getColumnIndexOrThrow("id"))
            startDateKey = c.getString(c.getColumnIndexOrThrow("start_date_key"))
            targetDateKey = c.getString(c.getColumnIndexOrThrow("payday_date_key"))
            totalFunds = c.getLong(c.getColumnIndexOrThrow("total_funds"))
            savingsTarget = c.getLong(c.getColumnIndexOrThrow("savings_target"))
            val dailyIdx = c.getColumnIndex("daily_target")
            if (dailyIdx >= 0 && !c.isNull(dailyIdx)) storedDailyTarget = c.getLong(dailyIdx)
            createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
        }
        val activeId = activeCycleId ?: return

        val totalDays = max(1, IdrAndWib.diffWibDays(startDateKey, targetDateKey))
        val effectiveDailyTarget = if (storedDailyTarget > 0L) {
            storedDailyTarget
        } else {
            max(0L, ((totalFunds - savingsTarget).toDouble() / totalDays.toDouble()).roundToLong())
        }

        // Compute net impact of rows belonging to inactive legacy cycles so F_owned matches active cycle balance exactly
        val lentSettledByEntry = mutableMapOf<String, Long>()
        if (tableExists(db, "receivables")) {
            db.rawQuery(
                """SELECT "entry_id", SUM("amount_settled") FROM "receivables" WHERE "cycle_id" != ? GROUP BY "entry_id"""",
                arrayOf(activeId)
            ).use { c ->
                while (c.moveToNext()) {
                    lentSettledByEntry[c.getString(0)] = c.getLong(1)
                }
            }
        }
        val debtRepaidByEntry = mutableMapOf<String, Long>()
        if (tableExists(db, "payable_settlements")) {
            db.rawQuery(
                """SELECT "expense_entry_id", SUM("amount") FROM "payable_settlements" WHERE "expense_entry_id" IS NOT NULL GROUP BY "expense_entry_id"""",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    if (!id.isNullOrBlank()) debtRepaidByEntry[id] = c.getLong(1)
                }
            }
        }

        var inactiveInflows = 0L
        var inactiveOutflows = 0L
        db.rawQuery(
            """SELECT "id", "kind", "status", "amount", "income_disposition" FROM "spending_entries" WHERE "cycle_id" != ?""",
            arrayOf(activeId)
        ).use { c ->
            while (c.moveToNext()) {
                val eId = c.getString(0)
                val kind = c.getString(1)
                val status = c.getString(2)
                val amount = c.getLong(3)
                val disp = if (c.isNull(4)) IncomeDisposition.UNASSIGNED.value else c.getString(4)
                if (status != EntryStatus.ACTIVE.value) continue
                when (kind) {
                    TransactionKind.INCOME.value -> {
                        if (disp == IncomeDisposition.CYCLE_TOPUP.value) inactiveInflows += amount
                    }
                    TransactionKind.EXPENSE.value -> {
                        val lent = lentSettledByEntry[eId] ?: 0L
                        val debt = debtRepaidByEntry[eId] ?: 0L
                        inactiveOutflows += max(0L, amount - lent - debt)
                    }
                }
            }
        }
        if (tableExists(db, "payables")) {
            db.rawQuery(
                """SELECT SUM("amount_total") FROM "payables" WHERE "cycle_id" != ? AND "origin" = ?""",
                arrayOf(activeId, PayableOrigin.DITALANGIN.value)
            ).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) inactiveOutflows += c.getLong(0)
            }
        }

        val inactiveNetImpact = inactiveInflows - inactiveOutflows
        val seed = BalanceReconciliation.computeV8ToV9Seed(
            activeCycleTotalFunds = totalFunds,
            activeCycleCreatedAt = createdAt,
            activeCycleStartDateKey = startDateKey,
            inactiveCyclesNetImpact = inactiveNetImpact
        )

        val ledgerCv = ContentValues().apply {
            put("id", 1)
            put("initial_liquid_funds", seed.initialLiquidFunds)
            put("initialized_at", seed.initializedAt)
            put("initialized_date_key", seed.initializedDateKey)
            put("wallet_labels_json", "[]")
        }
        db.insertOrThrow("ledger_config", null, ledgerCv)

        val paceCv = ContentValues().apply {
            put("id", UUID.randomUUID().toString())
            put("effective_date_key", startDateKey)
            put("daily_target", effectiveDailyTarget)
            put("target_date_key", targetDateKey)
            put("protected_reserve", 0L)
            put("created_at", createdAt)
        }
        db.insertOrThrow("pace_history", null, paceCv)

        if (seed.scopeCorrectionDelta != 0L) {
            val cpCv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("reconciled_at", createdAt)
                put("reconciled_date_key", startDateKey)
                put("expected_owned_funds", totalFunds - seed.scopeCorrectionDelta)
                put("active_debt_at_time", 0L)
                put("unassigned_income_at_time", 0L)
                put("expected_physical_cash", totalFunds - seed.scopeCorrectionDelta)
                put("actual_physical_cash", totalFunds)
                put("delta", seed.scopeCorrectionDelta)
                put("resolution_kind", BalanceResolutionKind.SCOPE_CORRECTION.value)
                putNull("adjustment_entry_id")
                put("breakdown_json", "[]")
                put("note", "Migrasi saldo dari siklus sebelumnya")
            }
            db.insertOrThrow("balance_checkpoints", null, cpCv)
        }
    }

    private fun createPayablesTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS "payables" (
                "id" TEXT PRIMARY KEY NOT NULL,
                "cycle_id" TEXT NOT NULL DEFAULT 'continuous',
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
                "cycle_id" TEXT NOT NULL DEFAULT 'continuous',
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
        if (oldVersion < 9) {
            createContinuousLedgerTables(db)
            migrateV8CyclesToContinuousLedger(db)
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

    fun getLedgerConfig(): LedgerConfig? {
        readableDatabase.rawQuery(
            """SELECT * FROM "ledger_config" WHERE "id" = 1 LIMIT 1""",
            null
        ).use { c ->
            if (!c.moveToFirst()) return null
            val labelsIdx = c.getColumnIndex("wallet_labels_json")
            val labelsJson = if (labelsIdx >= 0 && !c.isNull(labelsIdx)) c.getString(labelsIdx) else null
            return LedgerConfig(
                initialLiquidFunds = c.getLong(c.getColumnIndexOrThrow("initial_liquid_funds")),
                initializedAt = c.getString(c.getColumnIndexOrThrow("initialized_at")),
                initializedDateKey = c.getString(c.getColumnIndexOrThrow("initialized_date_key")),
                walletLabels = BalanceReconciliation.decodeWalletLabels(labelsJson)
            )
        }
    }

    fun initializeLedger(
        initialLiquidFunds: Long,
        dailyTarget: Long,
        targetDateKey: String?,
        protectedReserve: Long = 0L,
        walletLabels: List<String> = emptyList(),
        todayDateKey: String = IdrAndWib.getWibDateKey()
    ): LedgerConfig {
        val now = IdrAndWib.nowIsoUtc()
        val cleanLabels = walletLabels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val ledgerCv = ContentValues().apply {
                put("id", 1)
                put("initial_liquid_funds", initialLiquidFunds)
                put("initialized_at", now)
                put("initialized_date_key", todayDateKey)
                put("wallet_labels_json", BalanceReconciliation.encodeWalletLabels(cleanLabels))
            }
            db.insertWithOnConflict("ledger_config", null, ledgerCv, SQLiteDatabase.CONFLICT_REPLACE)

            val paceCv = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("effective_date_key", todayDateKey)
                put("daily_target", dailyTarget)
                if (targetDateKey.isNullOrBlank()) putNull("target_date_key") else put("target_date_key", targetDateKey.trim())
                put("protected_reserve", max(0L, protectedReserve))
                put("created_at", now)
            }
            db.insertOrThrow("pace_history", null, paceCv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
        return LedgerConfig(initialLiquidFunds, now, todayDateKey, cleanLabels)
    }

    fun updateWalletLabels(labels: List<String>) {
        val cleanLabels = labels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cv = ContentValues().apply {
            put("wallet_labels_json", BalanceReconciliation.encodeWalletLabels(cleanLabels))
        }
        writableDatabase.update("ledger_config", cv, "id = 1", null)
        bumpVersion()
    }

    fun listPaceHistory(): List<PaceSetting> {
        val out = mutableListOf<PaceSetting>()
        readableDatabase.rawQuery(
            """SELECT * FROM "pace_history" ORDER BY "effective_date_key" ASC, "created_at" ASC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val targetIdx = c.getColumnIndexOrThrow("target_date_key")
                val reserveIdx = c.getColumnIndexOrThrow("protected_reserve")
                out.add(
                    PaceSetting(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        effectiveDateKey = c.getString(c.getColumnIndexOrThrow("effective_date_key")),
                        dailyTarget = c.getLong(c.getColumnIndexOrThrow("daily_target")),
                        targetDateKey = if (c.isNull(targetIdx)) null else c.getString(targetIdx),
                        protectedReserve = if (c.isNull(reserveIdx)) 0L else c.getLong(reserveIdx),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun appendPaceSetting(
        effectiveDateKey: String,
        dailyTarget: Long,
        targetDateKey: String?,
        protectedReserve: Long = 0L
    ): PaceSetting {
        val now = IdrAndWib.nowIsoUtc()
        val id = UUID.randomUUID().toString()
        val cleanTarget = targetDateKey?.trim()?.takeIf { it.isNotEmpty() }
        val safeReserve = max(0L, protectedReserve)
        val cv = ContentValues().apply {
            put("id", id)
            put("effective_date_key", effectiveDateKey)
            put("daily_target", max(0L, dailyTarget))
            if (cleanTarget == null) putNull("target_date_key") else put("target_date_key", cleanTarget)
            put("protected_reserve", safeReserve)
            put("created_at", now)
        }
        writableDatabase.insertOrThrow("pace_history", null, cv)
        bumpVersion()
        return PaceSetting(id, effectiveDateKey, max(0L, dailyTarget), cleanTarget, safeReserve, now)
    }

    private fun readCheckpointFromCursor(c: android.database.Cursor): BalanceCheckpoint {
        val adjIdx = c.getColumnIndexOrThrow("adjustment_entry_id")
        val brkIdx = c.getColumnIndexOrThrow("breakdown_json")
        val noteIdx = c.getColumnIndexOrThrow("note")
        return BalanceCheckpoint(
            id = c.getString(c.getColumnIndexOrThrow("id")),
            reconciledAt = c.getString(c.getColumnIndexOrThrow("reconciled_at")),
            reconciledDateKey = c.getString(c.getColumnIndexOrThrow("reconciled_date_key")),
            expectedOwnedFunds = c.getLong(c.getColumnIndexOrThrow("expected_owned_funds")),
            activeDebtAtTime = c.getLong(c.getColumnIndexOrThrow("active_debt_at_time")),
            unassignedIncomeAtTime = c.getLong(c.getColumnIndexOrThrow("unassigned_income_at_time")),
            expectedPhysicalCash = c.getLong(c.getColumnIndexOrThrow("expected_physical_cash")),
            actualPhysicalCash = c.getLong(c.getColumnIndexOrThrow("actual_physical_cash")),
            delta = c.getLong(c.getColumnIndexOrThrow("delta")),
            resolutionKind = BalanceResolutionKind.fromValue(c.getString(c.getColumnIndexOrThrow("resolution_kind"))),
            adjustmentEntryId = if (c.isNull(adjIdx)) null else c.getString(adjIdx),
            breakdown = if (c.isNull(brkIdx)) emptyList() else BalanceReconciliation.decodeBreakdown(c.getString(brkIdx)),
            note = if (c.isNull(noteIdx)) null else c.getString(noteIdx)
        )
    }

    fun listBalanceCheckpoints(limit: Int = 50): List<BalanceCheckpoint> {
        val out = mutableListOf<BalanceCheckpoint>()
        readableDatabase.rawQuery(
            """SELECT * FROM "balance_checkpoints" ORDER BY "reconciled_at" DESC LIMIT ?""",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(readCheckpointFromCursor(c))
        }
        return out
    }

    fun getLatestBalanceCheckpoint(): BalanceCheckpoint? {
        readableDatabase.rawQuery(
            """SELECT * FROM "balance_checkpoints" ORDER BY "reconciled_at" DESC LIMIT 1""",
            null
        ).use { c ->
            return if (c.moveToFirst()) readCheckpointFromCursor(c) else null
        }
    }

    fun recordBalanceCheckpoint(
        expected: BalanceReconciliation.ExpectedBalanceBreakdown,
        actualPhysicalCash: Long,
        resolutionKind: BalanceResolutionKind,
        breakdown: List<WalletBreakdownItem> = emptyList(),
        note: String? = null,
        todayDateKey: String = IdrAndWib.getWibDateKey()
    ): BalanceCheckpoint {
        val now = IdrAndWib.nowIsoUtc()
        val delta = actualPhysicalCash - expected.expectedPhysicalCash
        val effectiveKind = if (delta == 0L) BalanceResolutionKind.ZERO_DRIFT else resolutionKind
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val checkpointId = UUID.randomUUID().toString()
        var adjustmentEntryId: String? = null
        val nonEmptyLabels = breakdown.map { it.label.trim() }.filter { it.isNotEmpty() }.distinct()

        val db = writableDatabase
        db.beginTransaction()
        try {
            if (effectiveKind == BalanceResolutionKind.DRIFT_ADJUSTMENT && delta != 0L) {
                val entryId = UUID.randomUUID().toString()
                adjustmentEntryId = entryId
                val isExpense = delta < 0L
                val absAmount = kotlin.math.abs(delta)
                val direction = if (isExpense) TransactionDirection.OUT else TransactionDirection.IN
                val kind = if (isExpense) TransactionKind.EXPENSE else TransactionKind.INCOME
                val disposition = if (isExpense) IncomeDisposition.UNASSIGNED else IncomeDisposition.CYCLE_TOPUP
                val merchant = "Penyesuaian saldo"
                val entryNote = cleanNote ?: if (isExpense) {
                    "Selisih saldo fisik lebih kecil dari catatan"
                } else {
                    "Selisih saldo fisik lebih besar dari catatan"
                }
                val entryCv = ContentValues().apply {
                    put("id", entryId)
                    put("cycle_id", CONTINUOUS_CYCLE_ID)
                    put("handler_id", "manual")
                    put("direction", direction.value)
                    put("kind", kind.value)
                    put("status", EntryStatus.ACTIVE.value)
                    put("amount", absAmount)
                    put("merchant", merchant)
                    put("occurred_at", now)
                    put("occurred_date_key", todayDateKey)
                    putNull("external_tx_id")
                    put("user_edited", 1)
                    put("note", entryNote)
                    putNull("payment_rail")
                    putNull("source_pocket")
                    putNull("destination_pocket")
                    put("what_priority", FieldPriority.USER_EXPLICIT)
                    put("income_disposition", disposition.value)
                    put("created_at", now)
                    put("updated_at", now)
                }
                db.insertOrThrow("spending_entries", null, entryCv)

                val claims = EvidenceClaims(
                    amount = FieldClaim(absAmount, FieldPriority.USER_EXPLICIT),
                    occurredAt = FieldClaim(now, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(merchant, FieldPriority.USER_EXPLICIT),
                    note = FieldClaim(entryNote, FieldPriority.USER_EXPLICIT),
                    kind = FieldClaim(kind.value, FieldPriority.USER_EXPLICIT),
                    direction = FieldClaim(direction.value, FieldPriority.USER_EXPLICIT)
                )
                val ev = EntryEvidence(
                    id = UUID.randomUUID().toString(),
                    entryId = entryId,
                    handlerId = "manual",
                    channel = EvidenceChannel.MANUAL,
                    externalTxId = null,
                    amount = absAmount,
                    merchant = merchant,
                    occurredAt = now,
                    rawSummary = "Rekonsiliasi saldo · ${IdrAndWib.formatIdr(delta, signed = true)}",
                    rawPayload = ClaimsCodec.encode(claims),
                    createdAt = now,
                    archetypeId = RECONCILIATION_ADJUSTMENT_ARCHETYPE_ID,
                    claims = claims
                )
                db.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev))
            }

            val cpCv = ContentValues().apply {
                put("id", checkpointId)
                put("reconciled_at", now)
                put("reconciled_date_key", todayDateKey)
                put("expected_owned_funds", expected.ownedLiquidFunds)
                put("active_debt_at_time", expected.activeDebtTotal)
                put("unassigned_income_at_time", expected.unassignedIncomeTotal)
                put("expected_physical_cash", expected.expectedPhysicalCash)
                put("actual_physical_cash", actualPhysicalCash)
                put("delta", delta)
                put("resolution_kind", effectiveKind.value)
                if (adjustmentEntryId == null) putNull("adjustment_entry_id") else put("adjustment_entry_id", adjustmentEntryId)
                put("breakdown_json", BalanceReconciliation.encodeBreakdown(breakdown))
                if (cleanNote == null) putNull("note") else put("note", cleanNote)
            }
            db.insertOrThrow("balance_checkpoints", null, cpCv)

            if (nonEmptyLabels.isNotEmpty()) {
                val labelCv = ContentValues().apply {
                    put("wallet_labels_json", BalanceReconciliation.encodeWalletLabels(nonEmptyLabels))
                }
                db.update("ledger_config", labelCv, "id = 1", null)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
        return BalanceCheckpoint(
            id = checkpointId,
            reconciledAt = now,
            reconciledDateKey = todayDateKey,
            expectedOwnedFunds = expected.ownedLiquidFunds,
            activeDebtAtTime = expected.activeDebtTotal,
            unassignedIncomeAtTime = expected.unassignedIncomeTotal,
            expectedPhysicalCash = expected.expectedPhysicalCash,
            actualPhysicalCash = actualPhysicalCash,
            delta = delta,
            resolutionKind = effectiveKind,
            adjustmentEntryId = adjustmentEntryId,
            breakdown = breakdown,
            note = cleanNote
        )
    }

    fun reduceReconciliationAdjustment(
        adjustmentEntryId: String,
        reduceByAmount: Long,
        sourceEntryId: String
    ) {
        if (reduceByAmount <= 0L) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            var currentAmount = 0L
            var currentMerchant = "Penyesuaian saldo"
            var currentOccurredAt = IdrAndWib.nowIsoUtc()
            var found = false
            db.rawQuery(
                """SELECT "amount", "merchant", "occurred_at" FROM "spending_entries" WHERE "id" = ? LIMIT 1""",
                arrayOf(adjustmentEntryId)
            ).use { c ->
                if (c.moveToFirst()) {
                    currentAmount = c.getLong(0)
                    currentMerchant = c.getString(1)
                    currentOccurredAt = c.getString(2)
                    found = true
                }
            }
            if (!found) return

            val newAmount = currentAmount - reduceByAmount
            val now = IdrAndWib.nowIsoUtc()
            if (newAmount <= 0L) {
                val cv = ContentValues().apply {
                    put("status", EntryStatus.DISPUTED.value)
                    put("updated_at", now)
                }
                db.update("spending_entries", cv, "id = ?", arrayOf(adjustmentEntryId))
            } else {
                var maxCreatedAt: String? = null
                db.rawQuery(
                    """SELECT MAX("created_at") FROM "entry_evidences" WHERE "entry_id" = ?""",
                    arrayOf(adjustmentEntryId)
                ).use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) maxCreatedAt = c.getString(0)
                }
                val safeCreatedAt = if (maxCreatedAt != null && now <= maxCreatedAt!!) {
                    val prevMs = IdrAndWib.parseIsoToEpochMs(maxCreatedAt!!) ?: System.currentTimeMillis()
                    IdrAndWib.formatIsoUtc(prevMs + 1L)
                } else now

                val noteText = "Dikurangi ${IdrAndWib.formatIdr(reduceByAmount)} karena sinyal terlambat ($sourceEntryId)"
                val sparseClaims = EvidenceClaims(
                    amount = FieldClaim(newAmount, FieldPriority.USER_EXPLICIT),
                    note = FieldClaim(noteText, FieldPriority.USER_EXPLICIT)
                )
                val ev = EntryEvidence(
                    id = UUID.randomUUID().toString(),
                    entryId = adjustmentEntryId,
                    handlerId = "manual",
                    channel = EvidenceChannel.MANUAL,
                    externalTxId = null,
                    amount = newAmount,
                    merchant = currentMerchant,
                    occurredAt = currentOccurredAt,
                    rawSummary = "Penyesuaian dikurangi · ${IdrAndWib.formatIdr(newAmount)}",
                    rawPayload = ClaimsCodec.encode(sparseClaims),
                    createdAt = safeCreatedAt,
                    archetypeId = "manual.fortification",
                    claims = sparseClaims
                )
                db.insertOrThrow("entry_evidences", null, buildEvidenceCv(ev))
                reprojectEntryInTx(db, adjustmentEntryId)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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

    private fun loadEntryEnrichments(db: SQLiteDatabase): Triple<
        Map<String, Triple<Long, Long, Long>>,
        Map<String, Long>,
        Map<String, Long>
    > {
        val lentTotalsByEntry = mutableMapOf<String, Triple<Long, Long, Long>>()
        db.rawQuery(
            """SELECT "entry_id", "amount_total", "amount_settled", "status" FROM "receivables"""",
            null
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
        return Triple(lentTotalsByEntry, settledOutByIncomeEntry, debtRepaidByExpenseEntry)
    }

    fun listAllEntriesWithEvidences(): List<UangmuEntry> {
        val db = readableDatabase
        val evidencesByEntry = mutableMapOf<String, MutableList<EntryEvidence>>()
        db.rawQuery(
            """SELECT * FROM "entry_evidences" ORDER BY "created_at" ASC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val ev = readEvidenceFromCursor(c)
                evidencesByEntry.getOrPut(ev.entryId) { mutableListOf() }.add(ev)
            }
        }
        val (lentTotalsByEntry, settledOutByIncomeEntry, debtRepaidByExpenseEntry) = loadEntryEnrichments(db)
        val entries = mutableListOf<UangmuEntry>()
        db.rawQuery(
            """SELECT * FROM "spending_entries" ORDER BY "occurred_at" DESC""",
            null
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

    fun listReconciliationCandidateEntries(
        aroundIso: String,
        windowDays: Int = Reconciler.CONTINUOUS_WINDOW_DAYS,
        externalTxId: String? = null
    ): List<UangmuEntry> {
        val db = readableDatabase
        val centerKey = IdrAndWib.getWibDateKey(aroundIso)
        val startKey = IdrAndWib.addWibDays(centerKey, -windowDays)
        val endKey = IdrAndWib.addWibDays(centerKey, windowDays)
        val cleanRef = externalTxId?.trim()?.takeIf { it.isNotEmpty() }

        val entryIds = linkedSetOf<String>()
        if (cleanRef != null) {
            db.rawQuery(
                """
                SELECT "id" FROM "spending_entries"
                WHERE ("occurred_date_key" >= ? AND "occurred_date_key" <= ?)
                   OR LOWER("external_tx_id") = LOWER(?)
                UNION
                SELECT DISTINCT "entry_id" FROM "entry_evidences"
                WHERE LOWER("external_tx_id") = LOWER(?)
                """.trimIndent(),
                arrayOf(startKey, endKey, cleanRef, cleanRef)
            ).use { c ->
                while (c.moveToNext()) entryIds.add(c.getString(0))
            }
        } else {
            db.rawQuery(
                """
                SELECT "id" FROM "spending_entries"
                WHERE "occurred_date_key" >= ? AND "occurred_date_key" <= ?
                """.trimIndent(),
                arrayOf(startKey, endKey)
            ).use { c ->
                while (c.moveToNext()) entryIds.add(c.getString(0))
            }
        }
        if (entryIds.isEmpty()) return emptyList()

        val placeholders = entryIds.joinToString(",") { "?" }
        val args = entryIds.toTypedArray()
        val evidencesByEntry = mutableMapOf<String, MutableList<EntryEvidence>>()
        db.rawQuery(
            """SELECT * FROM "entry_evidences" WHERE "entry_id" IN ($placeholders) ORDER BY "created_at" ASC""",
            args
        ).use { c ->
            while (c.moveToNext()) {
                val ev = readEvidenceFromCursor(c)
                evidencesByEntry.getOrPut(ev.entryId) { mutableListOf() }.add(ev)
            }
        }
        val entries = mutableListOf<UangmuEntry>()
        db.rawQuery(
            """SELECT * FROM "spending_entries" WHERE "id" IN ($placeholders) ORDER BY "occurred_at" DESC""",
            args
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(c.getColumnIndexOrThrow("id"))
                entries.add(readEntryFromCursor(c, evidencesByEntry[id].orEmpty()))
            }
        }
        return entries
    }

    fun insertEntry(entry: UangmuEntry) {
        val cv = ContentValues().apply {
            put("id", entry.id)
            put("cycle_id", CONTINUOUS_CYCLE_ID)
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

    fun listReconciliationExclusions(): Set<Pair<String, String>> {
        val out = mutableSetOf<Pair<String, String>>()
        readableDatabase.rawQuery(
            """SELECT "key_low", "key_high" FROM "reconciliation_exclusions"""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(c.getString(0) to c.getString(1))
            }
        }
        return out
    }

    fun unmergeEvidenceIntoNewEntry(evidenceId: String, newEntryId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var originalEntryId: String? = null
            var evDirection = "out"
            var evKind = "expense"
            var splitEvidence: EntryEvidence? = null

            db.rawQuery(
                """
                SELECT ev.*, e."direction", e."kind"
                FROM "entry_evidences" ev
                INNER JOIN "spending_entries" e ON e."id" = ev."entry_id"
                WHERE ev."id" = ? LIMIT 1
                """.trimIndent(),
                arrayOf(evidenceId)
            ).use { c ->
                if (!c.moveToFirst()) return
                originalEntryId = c.getString(c.getColumnIndexOrThrow("entry_id"))
                evDirection = c.getString(c.getColumnIndexOrThrow("direction"))
                evKind = c.getString(c.getColumnIndexOrThrow("kind"))
                splitEvidence = readEvidenceFromCursor(c)
            }
            val splitEv = splitEvidence ?: return
            val origId = originalEntryId ?: return

            val remainingEvs = mutableListOf<EntryEvidence>()
            db.rawQuery(
                """SELECT * FROM "entry_evidences" WHERE "entry_id" = ? AND "id" != ?""",
                arrayOf(origId, evidenceId)
            ).use { c ->
                while (c.moveToNext()) remainingEvs.add(readEvidenceFromCursor(c))
            }

            val now = IdrAndWib.nowIsoUtc()
            val entryCv = ContentValues().apply {
                put("id", newEntryId)
                put("cycle_id", CONTINUOUS_CYCLE_ID)
                put("handler_id", splitEv.handlerId)
                put("direction", evDirection)
                put("kind", evKind)
                put("status", EntryStatus.ACTIVE.value)
                put("amount", splitEv.amount)
                put("merchant", splitEv.merchant)
                put("occurred_at", splitEv.occurredAt)
                put("occurred_date_key", IdrAndWib.getWibDateKey(splitEv.occurredAt))
                put("external_tx_id", splitEv.externalTxId)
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

            val splitKey = Reconciler.evidenceExclusionKey(splitEv)
            for (rem in remainingEvs) {
                val (low, high) = Reconciler.orderedExclusionPair(splitKey, Reconciler.evidenceExclusionKey(rem))
                val exCv = ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("key_low", low)
                    put("key_high", high)
                    put("created_at", now)
                }
                db.insertWithOnConflict(
                    "reconciliation_exclusions",
                    null,
                    exCv,
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }

            reprojectEntryInTx(db, newEntryId)
            reprojectEntryInTx(db, origId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bumpVersion()
    }

    fun mergeEntries(keepEntryId: String, absorbEntryId: String) {
        if (keepEntryId == absorbEntryId) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val keepEvs = mutableListOf<EntryEvidence>()
            db.rawQuery(
                """SELECT * FROM "entry_evidences" WHERE "entry_id" = ?""",
                arrayOf(keepEntryId)
            ).use { c ->
                while (c.moveToNext()) keepEvs.add(readEvidenceFromCursor(c))
            }
            val absorbEvs = mutableListOf<EntryEvidence>()
            db.rawQuery(
                """SELECT * FROM "entry_evidences" WHERE "entry_id" = ?""",
                arrayOf(absorbEntryId)
            ).use { c ->
                while (c.moveToNext()) absorbEvs.add(readEvidenceFromCursor(c))
            }

            // Remove any exclusion pairs that previously separated these two entries
            for (kEv in keepEvs) {
                val kKey = Reconciler.evidenceExclusionKey(kEv)
                for (aEv in absorbEvs) {
                    val (low, high) = Reconciler.orderedExclusionPair(kKey, Reconciler.evidenceExclusionKey(aEv))
                    db.delete(
                        "reconciliation_exclusions",
                        """"key_low" = ? AND "key_high" = ?""",
                        arrayOf(low, high)
                    )
                }
            }

            val reparentEntry = ContentValues().apply { put("entry_id", keepEntryId) }
            db.update("entry_evidences", reparentEntry, "entry_id = ?", arrayOf(absorbEntryId))
            db.update("receivables", reparentEntry, "entry_id = ?", arrayOf(absorbEntryId))
            db.update("payables", reparentEntry, "entry_id = ?", arrayOf(absorbEntryId))

            val reparentInc = ContentValues().apply { put("income_entry_id", keepEntryId) }
            db.update("receivable_settlements", reparentInc, "income_entry_id = ?", arrayOf(absorbEntryId))

            val reparentExp = ContentValues().apply { put("expense_entry_id", keepEntryId) }
            db.update("payable_settlements", reparentExp, "expense_entry_id = ?", arrayOf(absorbEntryId))

            val reparentLog = ContentValues().apply { put("linked_entry_id", keepEntryId) }
            db.update("handler_signal_logs", reparentLog, "linked_entry_id = ?", arrayOf(absorbEntryId))

            val reparentCp = ContentValues().apply { put("adjustment_entry_id", keepEntryId) }
            db.update("balance_checkpoints", reparentCp, "adjustment_entry_id = ?", arrayOf(absorbEntryId))

            db.delete("spending_entries", "id = ?", arrayOf(absorbEntryId))
            reprojectEntryInTx(db, keepEntryId)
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

    fun listAllReceivables(): List<ReceivableRecord> {
        val out = mutableListOf<ReceivableRecord>()
        readableDatabase.rawQuery(
            """SELECT * FROM "receivables" ORDER BY "status" ASC, "created_at" DESC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ReceivableRecord(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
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
                    put("cycle_id", CONTINUOUS_CYCLE_ID)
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

    fun listAllPayables(): List<PayableRecord> {
        val out = mutableListOf<PayableRecord>()
        readableDatabase.rawQuery(
            """SELECT * FROM "payables" ORDER BY "status" ASC, "created_at" DESC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val entryIdx = c.getColumnIndexOrThrow("entry_id")
                val noteIdx = c.getColumnIndexOrThrow("note")
                out.add(
                    PayableRecord(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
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

    fun listAllPayableSettlements(): List<PayableSettlement> {
        val out = mutableListOf<PayableSettlement>()
        readableDatabase.rawQuery(
            """SELECT * FROM "payable_settlements" ORDER BY "created_at" ASC""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val expIdx = c.getColumnIndexOrThrow("expense_entry_id")
                val noteIdx = c.getColumnIndexOrThrow("note")
                out.add(
                    PayableSettlement(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        payableId = c.getString(c.getColumnIndexOrThrow("payable_id")),
                        amount = c.getLong(c.getColumnIndexOrThrow("amount")),
                        expenseEntryId = if (c.isNull(expIdx)) null else c.getString(expIdx),
                        note = if (c.isNull(noteIdx)) null else c.getString(noteIdx),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun createPayable(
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
            if (origin == PayableOrigin.DITALANGIN) "Talangan" else "Pinjaman"
        }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val cv = ContentValues().apply {
            put("id", id)
            put("cycle_id", CONTINUOUS_CYCLE_ID)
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
                put("cycle_id", CONTINUOUS_CYCLE_ID)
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
        private const val DB_VERSION = 9
        private const val CONTINUOUS_CYCLE_ID = "continuous"

        @Volatile
        private var instance: UangmuDatabase? = null

        fun getInstance(context: Context): UangmuDatabase =
            instance ?: synchronized(this) {
                instance ?: UangmuDatabase(context).also { instance = it }
            }
    }
}
