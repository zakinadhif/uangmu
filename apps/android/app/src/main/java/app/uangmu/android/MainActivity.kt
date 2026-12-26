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
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.service.EmailSyncWorker
import app.uangmu.android.ui.components.EntryDetailSheet
import app.uangmu.android.ui.components.ManualSpendSheet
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

private enum class AppScreen { HOME, SETTINGS, LOGS }

@Composable
private fun UangmuApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { IngestionRepository(context.applicationContext) }
    val dbVersion by repo.db.changeVersion.collectAsState()

    var screen by remember { mutableStateOf(AppScreen.HOME) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var manualSheetOpen by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var pairError by remember { mutableStateOf<String?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var notifAccessEnabled by remember {
        mutableStateOf(
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        )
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
    val logs = remember(dbVersion) { repo.db.listSignalLogs(150) }
    val enabledHandlers = remember(dbVersion) {
        HandlerRegistry.handlers.associate { it.id to repo.db.isHandlerEnabled(it.id) }
    }
    val enabledEmailSenders = remember(enabledHandlers) {
        HandlerRegistry.allEmailSendersFor(enabledHandlers.filterValues { it }.keys)
    }
    val realityCheckEnabled = remember(dbVersion) { repo.isRealityCheckEnabled() }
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
                notifAccessEnabled = NotificationManagerCompat
                    .getEnabledListenerPackages(context)
                    .contains(context.packageName)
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
            onComplete = { totalFunds, savingsTarget, paydayDateKey ->
                repo.db.createActiveCycle(
                    id = UUID.randomUUID().toString(),
                    startDateKey = IdrAndWib.getWibDateKey(),
                    paydayDateKey = paydayDateKey,
                    totalFunds = totalFunds,
                    savingsTarget = savingsTarget
                )
                UangmuRunwayWidget.refreshAll(context)
            }
        )
    } else {
        when (screen) {
            AppScreen.HOME -> HomeScreen(
                snapshot = RunwayEngine.computeRunwaySnapshot(cycle, entries),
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
                onStartNewCycle = {
                    repo.db.createActiveCycle(
                        id = UUID.randomUUID().toString(),
                        startDateKey = IdrAndWib.getWibDateKey(),
                        paydayDateKey = IdrAndWib.addWibDays(IdrAndWib.getWibDateKey(), 30),
                        totalFunds = cycle.totalFunds,
                        savingsTarget = cycle.savingsTarget
                    )
                    UangmuRunwayWidget.refreshAll(context)
                }
            )
            AppScreen.SETTINGS -> SettingsScreen(
                cycle = cycle,
                handlers = HandlerRegistry.handlers,
                enabledHandlers = enabledHandlers,
                realityCheckEnabled = realityCheckEnabled,
                notificationAccessEnabled = notifAccessEnabled,
                pairedInbox = pairedInbox,
                syncing = syncing,
                onBack = { screen = AppScreen.HOME },
                onOpenSignalLogs = { screen = AppScreen.LOGS },
                onSaveCycle = { total, target, payday ->
                    repo.db.updateCycle(cycle.id, payday, total, target)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onStartFreshCycle = {
                    repo.db.createActiveCycle(
                        id = UUID.randomUUID().toString(),
                        startDateKey = IdrAndWib.getWibDateKey(),
                        paydayDateKey = IdrAndWib.addWibDays(IdrAndWib.getWibDateKey(), 30),
                        totalFunds = cycle.totalFunds,
                        savingsTarget = cycle.savingsTarget
                    )
                    UangmuRunwayWidget.refreshAll(context)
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
                onOpenNotificationSettings = ::openNotificationSettings,
                onToggleEmailRelay = ::toggleEmailRelay,
                onUnpairEmailRelay = ::unpairEmailRelay,
                onAckGmailFilter = { sig ->
                    repo.workerClient.markGmailFilterAcked(sig)
                    relayStateVersion++
                },
                onPairWorker = { url -> pairInbox(url) },
                onSyncEmails = { syncEmails(showToast = true) }
            )
            AppScreen.LOGS -> SignalLogsScreen(
                logs = logs,
                onBack = { screen = AppScreen.SETTINGS },
                onSimulate = { kind ->
                    scope.launch(Dispatchers.IO) { repo.simulateJagoSignal(kind) }
                },
                onDeleteLog = { logId, deleteLinked ->
                    repo.db.deleteSignalLog(logId, deleteLinked)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onClearAllLogs = {
                    repo.db.clearAllSignalLogs()
                }
            )
        }

        if (manualSheetOpen) {
            ManualSpendSheet(
                onDismiss = { manualSheetOpen = false },
                onSave = { amount, merchant, note ->
                    repo.recordManualSpend(amount, merchant, note)
                }
            )
        }

        if (selectedEntry != null) {
            EntryDetailSheet(
                entry = selectedEntry,
                paydayDateKey = cycle.paydayDateKey,
                onDismiss = { selectedEntryId = null },
                onToggleDispute = { id, status ->
                    repo.db.setEntryStatus(id, status)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onSaveEdit = { id, amount, merchant, note ->
                    repo.db.updateEntryDetails(id, amount, merchant, note)
                    UangmuRunwayWidget.refreshAll(context)
                },
                onUnmergeEvidence = { ev ->
                    repo.db.unmergeEvidenceIntoNewEntry(ev.id, UUID.randomUUID().toString())
                    UangmuRunwayWidget.refreshAll(context)
                },
                onDeleteEntry = { id ->
                    repo.db.deleteSpendingEntry(id)
                    selectedEntryId = null
                    UangmuRunwayWidget.refreshAll(context)
                }
            )
        }
    }
}
