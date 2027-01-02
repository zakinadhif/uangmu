package app.uangmu.android.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.uangmu.android.domain.BalanceCheckpoint
import app.uangmu.android.domain.BalanceReconciliation
import app.uangmu.android.domain.BalanceResolutionKind
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryProjector
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.EvidenceClaims
import app.uangmu.android.domain.FieldClaim
import app.uangmu.android.domain.FieldPriority
import app.uangmu.android.domain.GmailForwardingHelper
import app.uangmu.android.domain.HandlerParseResult
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.ParsedSignal
import app.uangmu.android.domain.RawNotificationInput
import app.uangmu.android.domain.ReconcileDecision
import app.uangmu.android.domain.Reconciler
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.SignalReparseOutcome
import app.uangmu.android.domain.SignalReparser
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.domain.WalletBreakdownItem
import app.uangmu.android.service.NotificationListenerHealth
import app.uangmu.android.widget.UangmuRunwayWidget
import java.util.UUID

class IngestionRepository(private val context: Context) {
    val db: UangmuDatabase = UangmuDatabase.getInstance(context)
    val workerClient: WorkerApiClient = WorkerApiClient(context)

    fun isRealityCheckEnabled(): Boolean = db.getSetting(KEY_REALITY_CHECK) == "1"

    fun setRealityCheckEnabled(enabled: Boolean) {
        db.setSetting(KEY_REALITY_CHECK, if (enabled) "1" else "0")
    }

    fun isDailySummaryAutoPopupEnabled(): Boolean =
        db.getSetting(KEY_DAILY_SUMMARY_AUTO_POPUP) != "0"

    fun setDailySummaryAutoPopupEnabled(enabled: Boolean) {
        db.setSetting(KEY_DAILY_SUMMARY_AUTO_POPUP, if (enabled) "1" else "0")
    }

    fun getLastDailySummarySeenDate(): String? =
        db.getSetting(KEY_LAST_SUMMARY_SEEN_DATE)

    fun setLastDailySummarySeenDate(dateKey: String) {
        db.setSetting(KEY_LAST_SUMMARY_SEEN_DATE, dateKey)
    }

    fun ingestNotification(notif: RawNotificationInput, fromCatchup: Boolean = false) = synchronized(INGEST_LOCK) {
        val handler = HandlerRegistry.findForNotification(notif) ?: return
        if (db.hasProcessedNotification(notif.id)) return

        val now = IdrAndWib.nowIsoUtc()
        db.markNotificationProcessed(notif.id, now)

        if (!db.isHandlerEnabled(handler.id)) {
            NotificationListenerHealth.logEvent(
                context = context,
                eventType = "NOTIF_DROPPED",
                level = "info",
                message = "Notifikasi dilewati karena handler ${handler.name} nonaktif",
                details = "handlerId=${handler.id}, pkg=${notif.packageName}"
            )
            return
        }

        if (fromCatchup) {
            NotificationListenerHealth.logEvent(
                context = context,
                eventType = "ACTIVE_NOTIF_CATCHUP",
                level = "info",
                message = "Menangkap notifikasi tertinggal dari ${handler.name}",
                details = "pkg=${notif.packageName}, postedAt=${notif.postedAt}"
            )
        }

        val result = handler.parseNotification(notif)
        when (result) {
            is HandlerParseResult.Ignored -> {
                db.insertSignalLog(
                    HandlerSignalLog(
                        id = UUID.randomUUID().toString(),
                        handlerId = handler.id,
                        channel = EvidenceChannel.ANDROID_NOTIFICATION,
                        outcome = "ignored",
                        amount = null,
                        merchant = null,
                        reason = result.reason,
                        rawSummary = "${notif.title}${if (notif.text.isNotBlank()) " — ${notif.text}" else ""}".take(140),
                        rawPayload = SignalReparser.encodeNotificationPayload(notif),
                        linkedEntryId = null,
                        occurredAt = notif.postedAt,
                        createdAt = now
                    )
                )
            }
            is HandlerParseResult.Unparsed -> {
                val log = HandlerSignalLog(
                    id = UUID.randomUUID().toString(),
                    handlerId = handler.id,
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    outcome = "unparsed",
                    amount = null,
                    merchant = null,
                    reason = result.reason,
                    rawSummary = "${notif.title}${if (notif.text.isNotBlank()) " — ${notif.text}" else ""}".take(140),
                    rawPayload = SignalReparser.encodeNotificationPayload(notif),
                    linkedEntryId = null,
                    occurredAt = notif.postedAt,
                    createdAt = now
                )
                db.insertSignalLog(log)
                if (!SignalReparser.hasExactIdrAmount(log)) {
                    db.pruneOldNonNominalUnparsedLogs(nowIso = now)
                }
            }
            is HandlerParseResult.Parsed -> {
                persistParsedSignal(result.signal)
            }
        }
        safeRefreshWidget()
    }

    fun syncEmailsFromWorker(): Int = synchronized(INGEST_LOCK) {
        if (!workerClient.loadState().isRelayActive) return 0
        val pulled = workerClient.pullInboxEmails() ?: return 0
        val now = IdrAndWib.nowIsoUtc()
        var processed = 0
        val ackIds = mutableListOf<String>()

        for (email in pulled.emails) {
            ackIds.add(email.id)
            if (db.hasProcessedEmail(email.messageId)) {
                continue
            }
            processed++

            val verification = GmailForwardingHelper.extractGmailForwardingVerification(email)
            if (verification != null) {
                verification.confirmationCode?.let { workerClient.saveVerificationCode(it) }
                db.insertSignalLog(
                    HandlerSignalLog(
                        id = UUID.randomUUID().toString(),
                        handlerId = "gmail_forwarding",
                        channel = EvidenceChannel.EMAIL,
                        outcome = "ignored",
                        amount = null,
                        merchant = null,
                        reason = GmailForwardingHelper.formatGmailForwardingStatusMessage(verification),
                        rawSummary = email.subject ?: "Gmail Forwarding Verification",
                        rawPayload = """{"verificationCode":"${verification.confirmationCode.orEmpty()}"}""",
                        linkedEntryId = null,
                        occurredAt = email.receivedAt.ifBlank { now },
                        createdAt = now
                    )
                )
            } else {
                val handler = HandlerRegistry.findForEmail(email)
                if (handler == null) {
                    db.insertSignalLog(
                        HandlerSignalLog(
                            id = UUID.randomUUID().toString(),
                            handlerId = "unknown",
                            channel = EvidenceChannel.EMAIL,
                            outcome = "unparsed",
                            amount = null,
                            merchant = null,
                            reason = """Belum ada handler untuk pengirim "${email.fromAddress.ifBlank { "unknown" }}"""",
                            rawSummary = email.subject ?: email.fromAddress,
                            rawPayload = SignalReparser.encodeEmailPayload(email),
                            linkedEntryId = null,
                            occurredAt = email.receivedAt.ifBlank { now },
                            createdAt = now
                        )
                    )
                } else if (!db.isHandlerEnabled(handler.id)) {
                    db.insertSignalLog(
                        HandlerSignalLog(
                            id = UUID.randomUUID().toString(),
                            handlerId = handler.id,
                            channel = EvidenceChannel.EMAIL,
                            outcome = "ignored",
                            amount = null,
                            merchant = null,
                            reason = "Handler ${handler.name} sedang nonaktif",
                            rawSummary = email.subject ?: email.fromAddress,
                            rawPayload = SignalReparser.encodeEmailPayload(email),
                            linkedEntryId = null,
                            occurredAt = email.receivedAt.ifBlank { now },
                            createdAt = now
                        )
                    )
                } else {
                    when (val result = handler.parseEmail(email)) {
                        is HandlerParseResult.Parsed -> persistParsedSignal(result.signal)
                        is HandlerParseResult.Ignored -> db.insertSignalLog(
                            HandlerSignalLog(
                                id = UUID.randomUUID().toString(),
                                handlerId = handler.id,
                                channel = EvidenceChannel.EMAIL,
                                outcome = "ignored",
                                amount = null,
                                merchant = null,
                                reason = result.reason,
                                rawSummary = email.subject ?: email.fromAddress,
                                rawPayload = SignalReparser.encodeEmailPayload(email),
                                linkedEntryId = null,
                                occurredAt = email.receivedAt.ifBlank { now },
                                createdAt = now
                            )
                        )
                        is HandlerParseResult.Unparsed -> db.insertSignalLog(
                            HandlerSignalLog(
                                id = UUID.randomUUID().toString(),
                                handlerId = handler.id,
                                channel = EvidenceChannel.EMAIL,
                                outcome = "unparsed",
                                amount = null,
                                merchant = null,
                                reason = result.reason,
                                rawSummary = email.subject ?: email.fromAddress,
                                rawPayload = SignalReparser.encodeEmailPayload(email),
                                linkedEntryId = null,
                                occurredAt = email.receivedAt.ifBlank { now },
                                createdAt = now
                            )
                        )
                    }
                }
            }
            db.markEmailProcessed(email.messageId, now)
        }

        val cursor = pulled.emails.lastOrNull()?.receivedAt?.takeIf { it.isNotBlank() } ?: pulled.serverTime
        workerClient.markSyncCursor(cursor)

        if (ackIds.isNotEmpty()) {
            runCatching { workerClient.ackInboxEmails(ackIds) }
        }

        safeRefreshWidget()
        return processed
    }

    private fun safeRefreshWidget() {
        try {
            UangmuRunwayWidget.refreshAll(context)
        } catch (t: Throwable) {
            NotificationListenerHealth.logEvent(
                context = context,
                eventType = "WIDGET_REFRESH_ERROR",
                level = "error",
                message = "Gagal memperbarui widget: ${t.javaClass.simpleName}",
                details = t.message?.take(240)
            )
        }
    }

    private fun persistParsedSignal(signal: ParsedSignal) {
        val now = IdrAndWib.nowIsoUtc()
        val ledger = db.getLedgerConfig()

        if (ledger == null) {
            db.insertSignalLog(
                HandlerSignalLog(
                    id = UUID.randomUUID().toString(),
                    handlerId = signal.handlerId,
                    channel = signal.channel,
                    outcome = signal.kind.value,
                    amount = signal.amount,
                    merchant = signal.merchant,
                    reason = "Ledger belum diinisialisasi",
                    rawSummary = signal.rawSummary,
                    rawPayload = signal.rawPayload,
                    linkedEntryId = null,
                    occurredAt = signal.occurredAt,
                    createdAt = now
                )
            )
            return
        }

        val handler = HandlerRegistry.findById(signal.handlerId)
        val incomingRole = handler?.role ?: app.uangmu.android.domain.HandlerRole.PRIMARY_ACCOUNT
        val incomingAliases = handler?.partnerRailAliases.orEmpty()
        val existing = db.listReconciliationCandidateEntries(
            aroundIso = signal.occurredAt,
            windowDays = Reconciler.CONTINUOUS_WINDOW_DAYS,
            externalTxId = signal.externalTxId
        )
        val exclusions = db.listReconciliationExclusions()
        val decision = Reconciler.findMatchingEntry(
            signal = signal,
            existingEntries = existing,
            incomingRole = incomingRole,
            incomingPartnerAliases = incomingAliases,
            exclusions = exclusions
        )

        if (decision is ReconcileDecision.AutoMerge) {
            val evidence = EntryEvidence(
                id = UUID.randomUUID().toString(),
                entryId = decision.entry.id,
                handlerId = signal.handlerId,
                channel = signal.channel,
                externalTxId = signal.externalTxId,
                amount = signal.amount,
                merchant = signal.merchant,
                occurredAt = signal.occurredAt,
                rawSummary = signal.rawSummary,
                rawPayload = signal.rawPayload,
                createdAt = now,
                archetypeId = signal.archetypeId.takeIf { it.isNotBlank() },
                claims = signal.claims
            )
            db.attachEvidenceAndReproject(decision.entry.id, evidence)
            db.insertSignalLog(
                HandlerSignalLog(
                    id = UUID.randomUUID().toString(),
                    handlerId = signal.handlerId,
                    channel = signal.channel,
                    outcome = signal.kind.value,
                    amount = signal.amount,
                    merchant = signal.merchant,
                    reason = "Digabungkan ke entri yang ada (${decision.reason})",
                    rawSummary = signal.rawSummary,
                    rawPayload = signal.rawPayload,
                    linkedEntryId = decision.entry.id,
                    occurredAt = signal.occurredAt,
                    createdAt = now
                )
            )
            return
        }

        if (incomingRole == app.uangmu.android.domain.HandlerRole.ENRICHMENT_ONLY) {
            val reasonText = if (decision is ReconcileDecision.SuggestMerge) {
                "Beberapa kandidat cocok (${decision.candidates.size}, ${decision.reason})"
            } else {
                "Struk pengaya belum cocok dengan transaksi aktif"
            }
            db.insertSignalLog(
                HandlerSignalLog(
                    id = UUID.randomUUID().toString(),
                    handlerId = signal.handlerId,
                    channel = signal.channel,
                    outcome = "unmatched_enrichment",
                    amount = signal.amount,
                    merchant = signal.merchant,
                    reason = reasonText,
                    rawSummary = signal.rawSummary,
                    rawPayload = signal.rawPayload,
                    linkedEntryId = null,
                    occurredAt = signal.occurredAt,
                    createdAt = now
                )
            )
            return
        }

        val entryId = UUID.randomUUID().toString()
        val evidence = EntryEvidence(
            id = UUID.randomUUID().toString(),
            entryId = entryId,
            handlerId = signal.handlerId,
            channel = signal.channel,
            externalTxId = signal.externalTxId,
            amount = signal.amount,
            merchant = signal.merchant,
            occurredAt = signal.occurredAt,
            rawSummary = signal.rawSummary,
            rawPayload = signal.rawPayload,
            createdAt = now,
            archetypeId = signal.archetypeId.takeIf { it.isNotBlank() },
            claims = signal.claims
        )
        val baseEntry = UangmuEntry(
            id = entryId,
            handlerId = signal.handlerId,
            direction = signal.direction,
            kind = signal.kind,
            status = EntryStatus.ACTIVE,
            amount = signal.amount,
            merchant = signal.merchant,
            occurredAt = signal.occurredAt,
            occurredDateKey = IdrAndWib.getWibDateKey(signal.occurredAt),
            externalTxId = signal.externalTxId,
            userEdited = false,
            note = null,
            createdAt = now,
            updatedAt = now,
            sourcePocket = signal.sourcePocket,
            destinationPocket = signal.destinationPocket,
            incomeDisposition = IncomeDisposition.UNASSIGNED
        )
        val projectedEntry = EntryProjector.project(baseEntry, listOf(evidence))
        db.insertEntry(projectedEntry)
        db.insertEvidence(evidence)
        val suggestNote = if (decision is ReconcileDecision.SuggestMerge) {
            "Perlu ditinjau gabung manual (${decision.candidates.size} kandidat, ${decision.reason})"
        } else null
        db.insertSignalLog(
            HandlerSignalLog(
                id = UUID.randomUUID().toString(),
                handlerId = signal.handlerId,
                channel = signal.channel,
                outcome = signal.kind.value,
                amount = signal.amount,
                merchant = signal.merchant,
                reason = suggestNote,
                rawSummary = signal.rawSummary,
                rawPayload = signal.rawPayload,
                linkedEntryId = entryId,
                occurredAt = signal.occurredAt,
                createdAt = now
            )
        )
        if (projectedEntry.kind == TransactionKind.EXPENSE) {
            maybePostRealityCheck(signal)
        }
    }

    fun recordBalanceCheckpoint(
        expected: BalanceReconciliation.ExpectedBalanceBreakdown,
        actualPhysicalCash: Long,
        resolutionKind: BalanceResolutionKind,
        breakdown: List<WalletBreakdownItem> = emptyList(),
        note: String? = null
    ): BalanceCheckpoint {
        val cp = db.recordBalanceCheckpoint(
            expected = expected,
            actualPhysicalCash = actualPhysicalCash,
            resolutionKind = resolutionKind,
            breakdown = breakdown,
            note = note
        )
        safeRefreshWidget()
        return cp
    }

    fun recordManualEntry(
        kind: TransactionKind,
        amount: Long,
        merchant: String,
        note: String?,
        incomeDisposition: IncomeDisposition = IncomeDisposition.CYCLE_TOPUP
    ) {
        if (db.getLedgerConfig() == null) return
        val now = IdrAndWib.nowIsoUtc()
        val entryId = UUID.randomUUID().toString()
        val (direction, defaultLabel, archetypeId, effectiveDisposition) = when (kind) {
            TransactionKind.EXPENSE -> ManualEntrySpec(
                TransactionDirection.OUT,
                "Pengeluaran Tunai",
                "manual.spend",
                IncomeDisposition.UNASSIGNED
            )
            TransactionKind.INCOME -> ManualEntrySpec(
                TransactionDirection.IN,
                "Uang Masuk Manual",
                "manual.income",
                incomeDisposition
            )
            TransactionKind.TRANSFER -> ManualEntrySpec(
                TransactionDirection.OUT,
                "Transfer / Pindah Saldo",
                "manual.transfer",
                IncomeDisposition.UNASSIGNED
            )
        }
        val cleanMerchant = merchant.trim().ifBlank { defaultLabel }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val claims = EvidenceClaims(
            amount = FieldClaim(amount, FieldPriority.USER_EXPLICIT),
            occurredAt = FieldClaim(now, FieldPriority.NOTIF_TIMESTAMP),
            what = FieldClaim(cleanMerchant, FieldPriority.USER_EXPLICIT),
            note = cleanNote?.let { FieldClaim(it, FieldPriority.USER_EXPLICIT) },
            kind = FieldClaim(kind.value, FieldPriority.USER_EXPLICIT),
            direction = FieldClaim(direction.value, FieldPriority.USER_EXPLICIT)
        )
        val evidence = EntryEvidence(
            id = UUID.randomUUID().toString(),
            entryId = entryId,
            handlerId = "manual",
            channel = EvidenceChannel.MANUAL,
            externalTxId = null,
            amount = amount,
            merchant = cleanMerchant,
            occurredAt = now,
            rawSummary = "Input manual · ${IdrAndWib.formatIdr(amount)}",
            rawPayload = """{"source":"manual","kind":"${kind.value}","amount":$amount,"merchant":"$cleanMerchant"}""",
            createdAt = now,
            archetypeId = archetypeId,
            claims = claims
        )
        val entry = UangmuEntry(
            id = entryId,
            handlerId = "manual",
            direction = direction,
            kind = kind,
            status = EntryStatus.ACTIVE,
            amount = amount,
            merchant = cleanMerchant,
            occurredAt = now,
            occurredDateKey = IdrAndWib.getWibDateKey(now),
            externalTxId = null,
            userEdited = true,
            note = cleanNote,
            createdAt = now,
            updatedAt = now,
            whatPriority = FieldPriority.USER_EXPLICIT,
            incomeDisposition = effectiveDisposition
        )
        db.insertEntry(entry)
        db.insertEvidence(evidence)
        UangmuRunwayWidget.refreshAll(context)
    }

    private data class ManualEntrySpec(
        val direction: TransactionDirection,
        val defaultLabel: String,
        val archetypeId: String,
        val incomeDisposition: IncomeDisposition
    )

    fun fortifyEntry(entryId: String, amount: Long, merchant: String, note: String?) {
        db.fortifyEntryManual(entryId, amount, merchant, note)
        UangmuRunwayWidget.refreshAll(context)
    }

    data class BatchReparseResult(
        val total: Int,
        val parsed: Int,
        val ignored: Int,
        val stillUnparsed: Int
    )

    fun reparseSignalLog(logId: String): SignalReparseOutcome = synchronized(INGEST_LOCK) {
        val log = db.getSignalLogById(logId)
            ?: return SignalReparseOutcome.StillUnparsed("Log tidak ditemukan")
        val outcome = SignalReparser.reparse(log)
        when (outcome) {
            is SignalReparseOutcome.Parsed -> {
                persistParsedSignal(outcome.signal)
                db.deleteSignalLog(log.id, deleteLinkedEntry = false)
                safeRefreshWidget()
            }
            is SignalReparseOutcome.Ignored -> {
                db.updateSignalLogOutcome(log.id, "ignored", outcome.reason)
            }
            is SignalReparseOutcome.StillUnparsed -> {
                db.updateSignalLogOutcome(log.id, "unparsed", outcome.reason)
            }
        }
        outcome
    }

    fun reparseAllUnparsedSignals(): BatchReparseResult = synchronized(INGEST_LOCK) {
        val unparsedLogs = db.listUnparsedSignalLogs().filter { SignalReparser.hasExactIdrAmount(it) }
        var parsed = 0
        var ignored = 0
        var stillUnparsed = 0
        for (log in unparsedLogs) {
            when (reparseSignalLog(log.id)) {
                is SignalReparseOutcome.Parsed -> parsed++
                is SignalReparseOutcome.Ignored -> ignored++
                is SignalReparseOutcome.StillUnparsed -> stillUnparsed++
            }
        }
        safeRefreshWidget()
        BatchReparseResult(
            total = unparsedLogs.size,
            parsed = parsed,
            ignored = ignored,
            stillUnparsed = stillUnparsed
        )
    }

    private fun maybePostRealityCheck(signal: ParsedSignal) {
        if (!isRealityCheckEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val ledger = db.getLedgerConfig() ?: return
        val paceHistory = db.listPaceHistory()
        if (paceHistory.isEmpty()) return
        val entries = db.listAllEntriesWithEvidences()
        val payables = db.listAllPayables()
        val payableSettlements = db.listAllPayableSettlements()
        val checkpoints = db.listBalanceCheckpoints()
        val snap = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = paceHistory,
            entries = entries,
            payables = payables,
            checkpoints = checkpoints,
            payableSettlements = payableSettlements
        )

        ensureNotificationChannel()
        val title = "${IdrAndWib.formatIdr(signal.amount)} tercatat · ${signal.merchant}"
        val body = when {
            snap.deficitBeyondTotal > 0L ->
                "Saldo tercatat minus ${IdrAndWib.formatIdr(snap.deficitBeyondTotal)}."
            snap.isOpenRunwayMode ->
                "Sisa hari ini ${IdrAndWib.formatIdr(snap.safeToSpendToday)}. Daya bertahan: ${snap.runwayDays} hari."
            snap.todayFutureAllowanceHit > 0L ->
                "Lewat batas hari ini — jatah besok turun jadi ${IdrAndWib.formatIdr(snap.futureDailyPace)}/hari."
            snap.todayAbsorbedBySavings > 0L ->
                "Lewat ${IdrAndWib.formatIdr(snap.todayAbsorbedBySavings)} hari ini, diserap buffer (sisa ${IdrAndWib.formatIdr(snap.surplusBuffer)}). Jatah besok tetap ${IdrAndWib.formatIdr(snap.futureDailyPace)}/hari."
            else ->
                "Sisa hari ini ${IdrAndWib.formatIdr(snap.safeToSpendToday)}. Besok → ${IdrAndWib.formatWibDateLabel(snap.targetDateKey!!, snap.todayDateKey)}: ${IdrAndWib.formatIdr(snap.futureDailyPace)}/hari."
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context)
            .notify((System.currentTimeMillis() and 0x7FFFFFFF).toInt(), notification)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Pengingat Realita Pengeluaran",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notifikasi opsional setelah pengeluaran tercatat."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private val INGEST_LOCK = Any()
        const val KEY_REALITY_CHECK = "reality_check_notif_enabled"
        const val KEY_DAILY_SUMMARY_AUTO_POPUP = "daily_summary_auto_popup_enabled"
        const val KEY_LAST_SUMMARY_SEEN_DATE = "daily_summary_last_seen_date_key"
        private const val CHANNEL_ID = "uangmu_reality_check"
    }
}
