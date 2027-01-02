package app.uangmu.android

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.uangmu.android.data.IngestionRepository
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.PayableStatus
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.SignalReparseOutcome
import app.uangmu.android.service.EmailSyncWorker
import app.uangmu.android.service.ListenerHealthWorker
import app.uangmu.android.service.NotificationListenerHealth
import app.uangmu.android.ui.components.DailySummarySheet
import app.uangmu.android.ui.components.EntryDetailSheet
import app.uangmu.android.ui.components.ManualEntrySheet
import app.uangmu.android.ui.components.ReceivablesSheet
import app.uangmu.android.ui.screens.HandlerDetailScreen
import app.uangmu.android.ui.screens.HomeScreen
import app.uangmu.android.ui.screens.OnboardingScreen
import app.uangmu.android.ui.screens.SettingsScreen
import app.uangmu.android.ui.screens.SignalLogsScreen
import app.uangmu.android.ui.theme.UangmuTheme
import app.uangmu.android.widget.UangmuRunwayWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UangmuTheme {
                UangmuApp()
            }
        }
    }
}

private enum class AppScreen { HOME, SETTINGS, HANDLER_DETAIL, LOGS }

@Composable
private fun UangmuApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { IngestionRepository(context.applicationContext) }
    val dbVersion by repo.db.changeVersion.collectAsState()

    var screen by remember { mutableStateOf(AppScreen.HOME) }
    var selectedHandlerId by remember { mutableStateOf<String?>(null) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var selectedSummaryDateKey by remember { mutableStateOf<String?>(null) }
    var summaryIsAutoPopup by remember { mutableStateOf(false) }
    var currentTodayKey by remember { mutableStateOf(IdrAndWib.getWibDateKey()) }
    var manualSheetOpen by remember { mutableStateOf(false) }
    var receivablesSheetOpen by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var pairError by remember { mutableStateOf<String?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var notifAccessEnabled by remember {
        mutableStateOf(NotificationListenerHealth.isNotificationAccessEnabled(context))
    }
    val listenerConnected by NotificationListenerHealth.isConnected.collectAsState()
    var batteryOptIgnored by remember {
        mutableStateOf(NotificationListenerHealth.isIgnoringBatteryOptimizations(context))
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(context, "Izin notifikasi ditolak", Toast.LENGTH_SHORT).show()
        }
    }

    // Read reactive DB snapshot whenever background NotificationListenerService or UI mutates SQLite
    val cycle = remember(dbVersion) { repo.db.getActiveCycle() }
    val entries = remember(dbVersion, cycle?.id) {
        if (cycle != null) repo.db.listCycleEntriesWithEvidences(cycle.id) else emptyList()
    }
    val receivables = remember(dbVersion, cycle?.id) {
        if (cycle != null) repo.db.listCycleReceivables(cycle.id) else emptyList()
    }
    val activeReceivables = remember(receivables) {
        receivables.filter { it.status == ReceivableStatus.ACTIVE }
    }
    val payables = remember(dbVersion, cycle?.id) {
        if (cycle != null) repo.db.listCyclePayables(cycle.id) else emptyList()
    }
    val activePayables = remember(payables) {
        payables.filter { it.status == PayableStatus.ACTIVE }
    }
    val settledSignalLogIds = remember(dbVersion) { repo.db.listSettledSignalLogIds() }
    val logs = remember(dbVersion) { repo.db.listSignalLogs(150) }
    val diagnosticLogs = remember(dbVersion) { repo.db.listDiagnosticLogs(150) }
    val listenerHealth = remember(dbVersion, notifAccessEnabled, listenerConnected, batteryOptIgnored) {
        NotificationListenerHealth.loadSnapshot(context, notifAccessEnabled, listenerConnected, batteryOptIgnored)
    }
    val enabledHandlers = remember(dbVersion) {
        HandlerRegistry.handlers.associate { it.id to repo.db.isHandlerEnabled(it.id) }
    }
    val enabledEmailSenders = remember(enabledHandlers) {
        HandlerRegistry.allEmailSendersFor(enabledHandlers.filterValues { it }.keys)
    }
    val realityCheckEnabled = remember(dbVersion) { repo.isRealityCheckEnabled() }
    val dailySummaryAutoPopupEnabled = remember(dbVersion) { repo.isDailySummaryAutoPopupEnabled() }
    var relayStateVersion by remember { mutableStateOf(0) }
    val pairedInbox = remember(enabledEmailSenders, relayStateVersion) {
        repo.workerClient.loadState(enabledEmailSenders)
    }

    val selectedEntry = remember(entries, selectedEntryId) {
        selectedEntryId?.let { id -> entries.firstOrNull { it.id == id } }
    }

    fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openBatterySettings() {
        NotificationListenerHealth.openBatteryOptimizationSettings(context)
    }

    fun requestListenerRebind() {
        if (!NotificationListenerHealth.isNotificationAccessEnabled(context)) {
            Toast.makeText(context, "Aktifkan akses notifikasi terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val requested = withContext(Dispatchers.IO) {
                NotificationListenerHealth.requestRebindIfNeeded(
                    context = context.applicationContext,
                    source = "manual_ui",
                    force = true
                )
            }
            Toast.makeText(
                context,
                if (requested) "Permintaan sambung ulang dikirim" else "Gagal meminta sambung ulang",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun syncEmails(showToast: Boolean) {
        if (!pairedInbox.isRelayActive) {
            refreshing = false
            return
        }
        scope.launch {
            syncing = true
            try {
                withContext(Dispatchers.IO) { repo.syncEmailsFromWorker() }
                relayStateVersion++
                if (showToast) {
                    Toast.makeText(context, "Sinkronisasi email selesai", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                if (showToast) {
                    Toast.makeText(context, e.message ?: "Gagal sinkron", Toast.LENGTH_SHORT).show()
                }
            } finally {
                syncing = false
                refreshing = false
            }
        }
    }

    fun pairInbox(urlOverride: String?) {
        scope.launch {
            pairing = true
            pairError = null
            try {
                val paired = withContext(Dispatchers.IO) { repo.workerClient.pairNewInbox(urlOverride) }
                EmailSyncWorker.syncSchedule(context)
                relayStateVersion++
                Toast.makeText(context, "Inbox terhubung: ${paired.aliasEmail}", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                pairError = e.message ?: "Gagal terhubung ke email relay"
                Toast.makeText(context, pairError, Toast.LENGTH_SHORT).show()
            } finally {
                pairing = false
            }
        }
    }

    fun toggleEmailRelay(enabled: Boolean) {
        repo.workerClient.setRelayEnabled(enabled)
        EmailSyncWorker.syncSchedule(context)
        relayStateVersion++
        if (enabled && repo.workerClient.loadState(enabledEmailSenders).isRelayActive) {
            syncEmails(showToast = false)
        }
    }

    fun unpairEmailRelay() {
        repo.workerClient.unpairInbox()
        EmailSyncWorker.cancel(context)
        relayStateVersion++
        Toast.makeText(context, "Email Relay diputuskan", Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentTodayKey = IdrAndWib.getWibDateKey()
                val accessNow = NotificationListenerHealth.isNotificationAccessEnabled(context)
                notifAccessEnabled = accessNow
                batteryOptIgnored = NotificationListenerHealth.isIgnoringBatteryOptimizations(context)
                if (accessNow) {
                    ListenerHealthWorker.schedule(context.applicationContext)
                    if (!NotificationListenerHealth.isConnected.value) {
                        scope.launch(Dispatchers.IO) {
                            NotificationListenerHealth.requestRebindIfNeeded(
                                context = context.applicationContext,
                                source = "activity_resume"
                            )
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (pairedInbox.isRelayActive) {
            syncEmails(showToast = false)
        }
    }

    if (cycle == null) {
        OnboardingScreen(
            notificationAccessEnabled = notifAccessEnabled,
            emailRelayEnabled = pairedInbox.relayEnabled,
            aliasEmail = pairedInbox.aliasEmail,
            pairing = pairing,
            pairError = pairError,
            onRequestNotificationAccess = ::openNotificationSettings,
            onToggleEmailRelay = ::toggleEmailRelay,
            onPairWorker = { pairInbox(null) },
            onComplete = { totalFunds, dailyTarget, savingsTarget, targetDateKey ->
                repo.db.createActiveCycle(
                    id = UUID.randomUUID().toString(),
                    startDateKey = currentTodayKey,
                    targetDateKey = targetDateKey,
                    totalFunds = totalFunds,
                    dailyTarget = dailyTarget,
                    savingsTarget = savingsTarget
                )
                UangmuRunwayWidget.refreshAll(context)
            }
        )
    } else {
        val snapshot = remember(cycle, entries, payables, currentTodayKey) {
            RunwayEngine.computeRunwaySnapshot(cycle, entries, currentTodayKey, payables)
        }

        LaunchedEffect(cycle.id, currentTodayKey, dailySummaryAutoPopupEnabled, screen) {
            if (screen == AppScreen.HOME && dailySummaryAutoPopupEnabled) {
                if (repo.getLastDailySummarySeenDate() != currentTodayKey) {
                    val candidateKey = if (currentTodayKey <= cycle.targetDateKey) {
                        IdrAndWib.addWibDays(currentTodayKey, -1)
                    } else {
                        IdrAndWib.addWibDays(cycle.targetDateKey, -1)
                    }
                    if (candidateKey >= cycle.startDateKey && snapshot.dailySummaries[candidateKey] != null) {
                        selectedSummaryDateKey = candidateKey
                        summaryIsAutoPopup = true
                        repo.setLastDailySummarySeenDate(currentTodayKey)
                    }
                }
            }
        }

        fun startFreshCycleFromCurrent() {
            val prevDuration = max(1, IdrAndWib.diffWibDays(cycle.startDateKey, cycle.targetDateKey))
            val nextTarget = IdrAndWib.addWibDays(currentTodayKey, prevDuration)
            val derivedSavings = RunwayEngine.computeDerivedSavingsTarget(
                totalFunds = cycle.totalFunds,
                dailyTarget = cycle.dailyTarget,
                totalDays = prevDuration
            )
            repo.db.createActiveCycle(
                id = UUID.randomUUID().toString(),
                startDateKey = currentTodayKey,
                targetDateKey = nextTarget,
                totalFunds = cycle.totalFunds,
                dailyTarget = cycle.dailyTarget,
                savingsTarget = derivedSavings
            )
            UangmuRunwayWidget.refreshAll(context)
        }

        when (screen) {
            AppScreen.HOME -> HomeScreen(
                snapshot = snapshot,
                entries = entries,
                refreshing = refreshing,
                onRefresh = {
                    if (pairedInbox.isRelayActive) {
                        refreshing = true
                        syncEmails(showToast = false)
                    } else {
                        refreshing = false
                    }
                },
                onOpenSettings = { screen = AppScreen.SETTINGS },
                onOpenManualSpend = { manualSheetOpen = true },
                onSelectEntry = { selectedEntryId = it.id },
                onSelectDateHeader = { dateKey ->
                    selectedSummaryDateKey = dateKey
                    summaryIsAutoPopup = false
                },
                onStartNewCycle = ::startFreshCycleFromCurrent,
                activeReceivables = activeReceivables,
                activeReceivablesTotal = activeReceivables.sumOf { it.remainingAmount },
                activeReceivablesCount = activeReceivables.size,
                activePayablesTotal = activePayables.sumOf { it.remainingAmount },
                activePayablesCount = activePayables.size,
                onOpenReceivables = { receivablesSheetOpen = true },
                onMarkIncomeTopUp = { id ->
                    repo.db.setEntryIncomeDisposition(id, IncomeDisposition.CYCLE_TOPUP)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onMarkIncomeLoan = { id ->
                    repo.db.markIncomeEntryAsLoan(id)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onReclassifyEntryKind = { id, kind ->
                    repo.db.reclassifyEntryKind(id, kind)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onLinkIncomeEntryToReceivable = { incomeEntryId, recId, amt ->
                    repo.db.recordReceivableRepayment(recId, amt, incomeEntryId = incomeEntryId)
                    UangmuRunwayWidget.refreshAll(context)
                }
            )
            AppScreen.SETTINGS -> SettingsScreen(
                cycle = cycle,
                handlers = HandlerRegistry.handlers,
                enabledHandlers = enabledHandlers,
                realityCheckEnabled = realityCheckEnabled,
                dailySummaryAutoPopupEnabled = dailySummaryAutoPopupEnabled,
                notificationAccessEnabled = notifAccessEnabled,
                listenerConnected = listenerConnected,
                batteryOptIgnored = batteryOptIgnored,
                pairedInbox = pairedInbox,
                syncing = syncing,
                onBack = { screen = AppScreen.HOME },
                onOpenSignalLogs = { screen = AppScreen.LOGS },
                onOpenHandlerDetail = { id ->
                    selectedHandlerId = id
                    screen = AppScreen.HANDLER_DETAIL
                },
                onSaveCycle = { total, daily, target, targetDate ->
                    repo.db.updateCycle(cycle.id, targetDate, total, daily, target)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onStartFreshCycle = {
                    startFreshCycleFromCurrent()
                    screen = AppScreen.HOME
                },
                onToggleHandler = { handlerId, enabled ->
                    repo.db.setHandlerEnabled(handlerId, enabled)
                },
                onToggleRealityCheck = { enabled ->
                    repo.setRealityCheckEnabled(enabled)
                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onToggleDailySummaryAutoPopup = { enabled ->
                    repo.setDailySummaryAutoPopupEnabled(enabled)
                },
                onOpenNotificationSettings = ::openNotificationSettings,
                onRequestListenerRebind = ::requestListenerRebind,
                onOpenBatterySettings = ::openBatterySettings,
                onToggleEmailRelay = ::toggleEmailRelay,
                onUnpairEmailRelay = ::unpairEmailRelay,
                onAckGmailFilter = { sig ->
                    repo.workerClient.markGmailFilterAcked(sig)
                    relayStateVersion++
                },
                onPairWorker = { url -> pairInbox(url) },
                onSyncEmails = { syncEmails(showToast = true) }
            )
            AppScreen.HANDLER_DETAIL -> {
                val handler = selectedHandlerId?.let { HandlerRegistry.findById(it) }
                if (handler == null) {
                    screen = AppScreen.SETTINGS
                } else {
                    HandlerDetailScreen(
                        handler = handler,
                        isEnabled = enabledHandlers[handler.id] ?: true,
                        notificationAccessEnabled = notifAccessEnabled,
                        listenerConnected = listenerConnected,
                        pairedInbox = pairedInbox,
                        onBack = { screen = AppScreen.SETTINGS },
                        onToggleEnabled = { enabled ->
                            repo.db.setHandlerEnabled(handler.id, enabled)
                        }
                    )
                }
            }
            AppScreen.LOGS -> SignalLogsScreen(
                logs = logs,
                diagnosticLogs = diagnosticLogs,
                listenerHealth = listenerHealth,
                onBack = { screen = AppScreen.SETTINGS },
                onDeleteLog = { logId, deleteLinked ->
                    repo.db.deleteSignalLog(logId, deleteLinked)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onClearAllLogs = {
                    repo.db.clearAllSignalLogs()
                },
                onClearDiagnosticLogs = {
                    repo.db.clearDiagnosticLogs()
                },
                onRequestListenerRebind = ::requestListenerRebind,
                onOpenBatterySettings = ::openBatterySettings,
                activeReceivables = activeReceivables,
                settledSignalLogIds = settledSignalLogIds,
                onLinkIncomeToReceivable = { logId, receivableId, amount ->
                    repo.db.recordReceivableRepayment(receivableId, amount, signalLogId = logId)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onLoadExportSnapshot = {
                    repo.db.listSignalLogs(500) to repo.db.listDiagnosticLogs(500)
                },
                onReparseLog = { logId ->
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) { repo.reparseSignalLog(logId) }
                        val msg = when (outcome) {
                            is SignalReparseOutcome.Parsed ->
                                "Berhasil di-parse: ${IdrAndWib.formatIdr(outcome.signal.amount)} · ${outcome.signal.merchant}"
                            is SignalReparseOutcome.Ignored ->
                                "Diabaikan: ${outcome.reason}"
                            is SignalReparseOutcome.StillUnparsed ->
                                "Masih belum cocok: ${outcome.reason}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                onReparseAllUnparsed = {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { repo.reparseAllUnparsedSignals() }
                        val msg = "Selesai: ${res.parsed} berhasil, ${res.ignored} diabaikan, ${res.stillUnparsed} masih belum cocok"
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            )
        }

        if (manualSheetOpen) {
            ManualEntrySheet(
                onDismiss = { manualSheetOpen = false },
                onSave = { kind, amount, merchant, note, incomeDisposition ->
                    repo.recordManualEntry(kind, amount, merchant, note, incomeDisposition)
                }
            )
        }

        if (selectedEntry != null) {
            EntryDetailSheet(
                entry = selectedEntry,
                impact = snapshot.entryImpacts[selectedEntry.id],
                receivables = receivables.filter { it.entryId == selectedEntry.id },
                activeReceivables = activeReceivables,
                activePayables = activePayables,
                onDismiss = { selectedEntryId = null },
                onToggleDispute = { id, status ->
                    repo.db.setEntryStatus(id, status)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onSaveEdit = { id, amount, merchant, note ->
                    repo.fortifyEntry(id, amount, merchant, note)
                },
                onUnmergeEvidence = { ev ->
                    repo.db.unmergeEvidenceIntoNewEntry(ev.id, UUID.randomUUID().toString())
                    UangmuRunwayWidget.refreshAll(context)
                },
                onDeleteEntry = { id ->
                    repo.db.deleteEntry(id)
                    selectedEntryId = null
                    UangmuRunwayWidget.refreshAll(context)
                },
                onSaveTalangan = { entryId, cycleId, whatLabel, items ->
                    repo.db.saveEntryTalanganSplit(entryId, cycleId, whatLabel, items)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onRepayReceivable = { recId, amt ->
                    repo.db.recordReceivableRepayment(recId, amt)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onForgiveReceivable = { recId ->
                    repo.db.forgiveReceivable(recId)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onReclassifyKind = { id, kind ->
                    repo.db.reclassifyEntryKind(id, kind)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onSetIncomeDisposition = { id, disposition ->
                    repo.db.setEntryIncomeDisposition(id, disposition)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onLinkIncomeToReceivable = { incomeEntryId, recId, amt ->
                    repo.db.recordReceivableRepayment(recId, amt, incomeEntryId = incomeEntryId)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onMarkIncomeAsLoan = { id ->
                    repo.db.markIncomeEntryAsLoan(id)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onLinkExpenseToPayable = { expenseEntryId, payableId, amt ->
                    repo.db.recordPayableRepayment(payableId, amt, expenseEntryId = expenseEntryId)
                    UangmuRunwayWidget.refreshAll(context)
                }
            )
        }

        if (receivablesSheetOpen) {
            ReceivablesSheet(
                receivables = receivables,
                entriesById = entries.associateBy { it.id },
                onDismiss = { receivablesSheetOpen = false },
                onRepay = { recId, amt ->
                    repo.db.recordReceivableRepayment(recId, amt)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onForgive = { recId ->
                    repo.db.forgiveReceivable(recId)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onDelete = { recId ->
                    repo.db.deleteReceivable(recId)
                    UangmuRunwayWidget.refreshAll(context)
                },
                payables = payables,
                initialTab = if (activeReceivables.isEmpty() && activePayables.isNotEmpty()) 1 else 0,
                onAddPayable = { counterparty, amount, origin, note ->
                    repo.db.createPayable(cycle.id, counterparty, amount, origin, note)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onRepayPayable = { payableId, amt ->
                    repo.db.recordPayableRepayment(payableId, amt)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onDeletePayable = { payableId ->
                    repo.db.deletePayable(payableId)
                    UangmuRunwayWidget.refreshAll(context)
                }
            )
        }

        val selectedSummary = selectedSummaryDateKey?.let { snapshot.dailySummaries[it] }
        if (selectedSummary != null) {
            DailySummarySheet(
                summary = selectedSummary,
                snapshot = snapshot,
                dayEntries = entries.filter { it.occurredDateKey == selectedSummary.dateKey },
                isAutoPopup = summaryIsAutoPopup,
                onDismiss = { selectedSummaryDateKey = null }
            )
        }
    }
}
