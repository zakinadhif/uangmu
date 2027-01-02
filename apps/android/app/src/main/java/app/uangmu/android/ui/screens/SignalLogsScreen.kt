package app.uangmu.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.DiagnosticLogEntry
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.ListenerDiagnostics
import app.uangmu.android.domain.ListenerHealthSnapshot
import app.uangmu.android.domain.LogExporter
import app.uangmu.android.domain.ReceivableMatch
import app.uangmu.android.domain.ReceivableMatcher
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.SignalReparser
import app.uangmu.android.ui.theme.UangmuColors

private enum class LogsTab { SIGNALS, DIAGNOSTICS }
private enum class SignalsFilter { PRIMARY, OTHER }

private fun outcomeColor(outcome: String): Color = when (outcome) {
    "expense" -> UangmuColors.Ink
    "transfer" -> UangmuColors.Payday
    "income" -> UangmuColors.Healthy
    "ignored" -> UangmuColors.InkSubtle
    else -> UangmuColors.Smoothing
}

private fun diagLevelColor(level: String): Color = when (level) {
    "error" -> UangmuColors.EatingSavings
    "warn" -> UangmuColors.Smoothing
    else -> UangmuColors.Payday
}

private fun formatIsoWibOrDash(iso: String?): String {
    if (iso.isNullOrBlank()) return "Belum ada"
    return "${IdrAndWib.formatWibDateLabel(IdrAndWib.getWibDateKey(iso))} ${IdrAndWib.formatWibTime(iso)}"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SignalLogsScreen(
    logs: List<HandlerSignalLog>,
    diagnosticLogs: List<DiagnosticLogEntry>,
    listenerHealth: ListenerHealthSnapshot,
    onBack: () -> Unit,
    onDeleteLog: (logId: String, deleteLinkedEntry: Boolean) -> Unit,
    onClearAllLogs: () -> Unit,
    onClearDiagnosticLogs: () -> Unit,
    onRequestListenerRebind: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    activeReceivables: List<ReceivableRecord> = emptyList(),
    settledSignalLogIds: Set<String> = emptySet(),
    onLinkIncomeToReceivable: (logId: String, receivableId: String, amount: Long) -> Unit = { _, _, _ -> },
    onLoadExportSnapshot: () -> Pair<List<HandlerSignalLog>, List<DiagnosticLogEntry>> = { logs to diagnosticLogs },
    onReparseLog: (logId: String) -> Unit = {},
    onReparseAllUnparsed: () -> Unit = {}
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(LogsTab.SIGNALS) }
    var signalsFilter by remember { mutableStateOf(SignalsFilter.PRIMARY) }
    var pendingDelete by remember { mutableStateOf<HandlerSignalLog?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingLink by remember { mutableStateOf<Pair<HandlerSignalLog, List<ReceivableMatch>>?>(null) }

    val hasExactAmountById = remember(logs) {
        logs.associate { it.id to SignalReparser.hasExactIdrAmount(it) }
    }
    val unparsedWithAmount = remember(logs, hasExactAmountById) {
        logs.filter { it.outcome == "unparsed" && hasExactAmountById[it.id] == true }
    }
    val primaryLogs = remember(logs, hasExactAmountById) {
        logs.filter {
            it.outcome != "ignored" &&
                (it.outcome != "unparsed" || hasExactAmountById[it.id] == true)
        }
    }
    val otherLogs = remember(logs, hasExactAmountById) {
        logs.filter {
            it.outcome == "ignored" ||
                (it.outcome == "unparsed" && hasExactAmountById[it.id] != true)
        }
    }

    val canClearCurrent = when (activeTab) {
        LogsTab.SIGNALS -> logs.isNotEmpty()
        LogsTab.DIAGNOSTICS -> diagnosticLogs.isNotEmpty()
    }

    fun copySignalSpecimen(log: HandlerSignalLog) {
        val specimen = LogExporter.buildSingleSignalSpecimenJson(log)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Uangmu Signal Specimen", specimen))
        Toast.makeText(context, "Spesimen sinyal disalin", Toast.LENGTH_SHORT).show()
    }

    fun copyDiagnosticsReport() {
        val report = ListenerDiagnostics.formatDiagnosticsReport(listenerHealth, diagnosticLogs)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Uangmu Diagnostics", report))
        Toast.makeText(context, "Laporan diagnostik disalin", Toast.LENGTH_SHORT).show()
    }

    fun exportDebugJsonFile() {
        try {
            val (allSignals, allDiag) = onLoadExportSnapshot()
            val json = LogExporter.buildDebugExportJson(listenerHealth, allSignals, allDiag)
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "uangmu-debug-logs.json")
            file.writeText(json, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Uangmu Debug Logs")
                clipData = ClipData.newRawUri("uangmu-debug-logs.json", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Ekspor Log Debug (.json)"))
        } catch (e: Exception) {
            Toast.makeText(context, e.message ?: "Gagal mengekspor log", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyFullDebugText() {
        val (allSignals, allDiag) = onLoadExportSnapshot()
        val text = LogExporter.buildDebugExportText(listenerHealth, allSignals, allDiag)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Uangmu Debug Logs", text))
        Toast.makeText(context, "Log lengkap disalin", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        containerColor = UangmuColors.Background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("← Kembali", fontWeight = FontWeight.SemiBold, color = UangmuColors.Ink)
                    }
                },
                title = {
                    Text(
                        text = "Log & Diagnostik",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    TextButton(onClick = { showExportDialog = true }) {
                        Text(
                            text = "Ekspor",
                            color = UangmuColors.Ink,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        onClick = { confirmClearAll = true },
                        enabled = canClearCurrent
                    ) {
                        Text(
                            text = "Bersihkan",
                            color = if (canClearCurrent) UangmuColors.EatingSavings else UangmuColors.InkSubtle,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = UangmuColors.Background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
        ) {
            item(key = "tab_bar") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = activeTab == LogsTab.SIGNALS,
                        onClick = { activeTab = LogsTab.SIGNALS },
                        label = { Text("Sinyal (${logs.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = activeTab == LogsTab.DIAGNOSTICS,
                        onClick = { activeTab = LogsTab.DIAGNOSTICS },
                        label = { Text("Diagnostik (${diagnosticLogs.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            if (activeTab == LogsTab.SIGNALS) {
                val visibleLogs = if (signalsFilter == SignalsFilter.PRIMARY) primaryLogs else otherLogs

                item(key = "signals_filter_bar") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = signalsFilter == SignalsFilter.PRIMARY,
                            onClick = { signalsFilter = SignalsFilter.PRIMARY },
                            label = { Text("Utama (${primaryLogs.size})", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UangmuColors.Surface,
                                selectedLabelColor = UangmuColors.Ink
                            )
                        )
                        FilterChip(
                            selected = signalsFilter == SignalsFilter.OTHER,
                            onClick = { signalsFilter = SignalsFilter.OTHER },
                            label = { Text("Lainnya (${otherLogs.size})", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UangmuColors.Surface,
                                selectedLabelColor = UangmuColors.Ink
                            )
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (signalsFilter == SignalsFilter.PRIMARY && unparsedWithAmount.isNotEmpty()) {
                    item(key = "reparse_banner") {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${unparsedWithAmount.size} sinyal belum terbaca",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UangmuColors.Ink
                                )
                                OutlinedButton(
                                    onClick = onReparseAllUnparsed,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("Parse ulang semua", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                if (signalsFilter == SignalsFilter.OTHER && otherLogs.isNotEmpty()) {
                    item(key = "other_hint") {
                        Text(
                            text = "Notifikasi tanpa nominal rupiah disimpan di sini & tetap masuk ekspor debug. Otomatis dibersihkan setelah 7 hari (maks. 50).",
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkSubtle,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
                if (visibleLogs.isNotEmpty()) {
                    item(key = "tap_copy_hint") {
                        Text(
                            text = "Ketuk sinyal untuk menyalin spesimen (JSON).",
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkSubtle,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
                if (visibleLogs.isEmpty()) {
                    item(key = "empty_signals") {
                        Text(
                            text = if (signalsFilter == SignalsFilter.PRIMARY) {
                                "Belum ada sinyal transaksi yang masuk."
                            } else {
                                "Tidak ada notifikasi tanpa nominal rupiah."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = UangmuColors.InkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp)
                        )
                    }
                } else {
                    items(visibleLogs, key = { it.id }) { item ->
                        val isNonNominalUnparsed = item.outcome == "unparsed" && hasExactAmountById[item.id] != true
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { copySignalSpecimen(item) }
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isNonNominalUnparsed) {
                                                "UNPARSED · TANPA NOMINAL"
                                            } else {
                                                item.outcome.uppercase()
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.4.sp,
                                            color = if (isNonNominalUnparsed) UangmuColors.InkSubtle else outcomeColor(item.outcome)
                                        )
                                        Text(
                                            text = "${if (item.channel == EvidenceChannel.ANDROID_NOTIFICATION) "notif" else item.channel.value} · ${
                                                IdrAndWib.formatWibDateLabel(IdrAndWib.getWibDateKey(item.occurredAt))
                                            } ${IdrAndWib.formatWibTime(item.occurredAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = item.rawSummary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.Ink
                                    )
                                    if (item.amount != null) {
                                        Text(
                                            text = IdrAndWib.formatIdr(item.amount) +
                                                (item.merchant?.let { " · $it" } ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = UangmuColors.InkMuted
                                        )
                                    }
                                    if (item.reason != null) {
                                        Text(
                                            text = item.reason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    }
                                    if (item.outcome == "unparsed") {
                                        Spacer(Modifier.height(6.dp))
                                        OutlinedButton(
                                            onClick = { onReparseLog(item.id) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Text("Parse ulang", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (item.outcome == "income" && item.linkedEntryId == null && item.amount != null && item.id !in settledSignalLogIds) {
                                        val candidates = ReceivableMatcher.findCandidates(item.amount, activeReceivables)
                                        if (candidates.isNotEmpty()) {
                                            val top = candidates.first()
                                            val hintLabel = if (candidates.size == 1) {
                                                val div = top.divisorHint?.let { " (1/$it)" } ?: ""
                                                "Pelunasan ${top.receivable.counterparty}$div?"
                                            } else {
                                                "Cocokkan pelunasan (${candidates.size})?"
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    if (candidates.size == 1) {
                                                        onLinkIncomeToReceivable(item.id, top.receivable.id, item.amount)
                                                    } else {
                                                        pendingLink = item to candidates
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) {
                                                Text(hintLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                                TextButton(onClick = { pendingDelete = item }) {
                                    Text(
                                        text = "Hapus",
                                        color = UangmuColors.EatingSavings,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            HorizontalDivider(color = UangmuColors.Border)
                        }
                    }
                }
            } else {
                item(key = "health_summary") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = UangmuColors.Surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Status Pendengar Notifikasi",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            DiagnosticStatusRow(
                                label = "Izin notifikasi",
                                value = if (listenerHealth.notificationAccessEnabled) "Aktif" else "Nonaktif",
                                valueColor = if (listenerHealth.notificationAccessEnabled) UangmuColors.Healthy else UangmuColors.Smoothing
                            )
                            DiagnosticStatusRow(
                                label = "Koneksi layanan",
                                value = if (listenerHealth.listenerConnected) "Terhubung" else "Terputus",
                                valueColor = if (listenerHealth.listenerConnected) UangmuColors.Healthy else UangmuColors.EatingSavings
                            )
                            DiagnosticStatusRow(
                                label = "Pengecualian baterai",
                                value = if (listenerHealth.batteryOptimizationIgnored) "Aktif" else "Tidak",
                                valueColor = if (listenerHealth.batteryOptimizationIgnored) UangmuColors.Healthy else UangmuColors.Smoothing
                            )
                            DiagnosticStatusRow(
                                label = "Standby bucket",
                                value = listenerHealth.standbyBucket,
                                valueColor = UangmuColors.InkMuted
                            )
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = UangmuColors.Border)
                            Spacer(Modifier.height(6.dp))
                            DiagnosticStatusRow(
                                label = "Terakhir terhubung",
                                value = formatIsoWibOrDash(listenerHealth.lastConnectedAt),
                                valueColor = UangmuColors.InkMuted
                            )
                            DiagnosticStatusRow(
                                label = "Terakhir terputus",
                                value = formatIsoWibOrDash(listenerHealth.lastDisconnectedAt),
                                valueColor = UangmuColors.InkMuted
                            )
                            DiagnosticStatusRow(
                                label = "Notif terakhir masuk",
                                value = formatIsoWibOrDash(listenerHealth.lastNotifReceivedAt),
                                valueColor = UangmuColors.InkMuted
                            )
                            DiagnosticStatusRow(
                                label = "Cek kesehatan terakhir",
                                value = formatIsoWibOrDash(listenerHealth.lastHealthCheckAt),
                                valueColor = UangmuColors.InkMuted
                            )
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = onRequestListenerRebind) {
                                    Text("Hubungkan ulang")
                                }
                                OutlinedButton(onClick = ::copyDiagnosticsReport) {
                                    Text("Salin laporan")
                                }
                                if (!listenerHealth.batteryOptimizationIgnored) {
                                    OutlinedButton(onClick = onOpenBatterySettings) {
                                        Text("Atur baterai")
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                if (diagnosticLogs.isEmpty()) {
                    item(key = "empty_diag") {
                        Text(
                            text = "Belum ada log diagnostik.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = UangmuColors.InkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp)
                        )
                    }
                } else {
                    items(diagnosticLogs, key = { it.id }) { entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${entry.eventType} · ${entry.level.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.4.sp,
                                    color = diagLevelColor(entry.level)
                                )
                                Text(
                                    text = "${
                                        IdrAndWib.formatWibDateLabel(IdrAndWib.getWibDateKey(entry.createdAt))
                                    } ${IdrAndWib.formatWibTime(entry.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UangmuColors.InkSubtle
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Ink
                            )
                            if (!entry.details.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = entry.details,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = UangmuColors.InkMuted
                                )
                            }
                        }
                        HorizontalDivider(color = UangmuColors.Border)
                    }
                }
            }
        }
    }

    val target = pendingDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Hapus log sinyal?") },
            text = {
                Text(
                    if (target.linkedEntryId != null) {
                        "Log ini terhubung ke sebuah transaksi. Transaksi terkait juga akan dihapus dari daftar dan hitungan harian."
                    } else {
                        "Log \"${target.rawSummary}\" akan dihapus dari riwayat handler."
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Batal")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteLog(target.id, target.linkedEntryId != null)
                    }
                ) {
                    Text("Hapus", color = UangmuColors.EatingSavings, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val linkPair = pendingLink
    if (linkPair != null) {
        val (logItem, matches) = linkPair
        AlertDialog(
            onDismissRequest = { pendingLink = null },
            title = { Text("Tautkan pelunasan talangan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { m ->
                        val div = m.divisorHint?.let { " · 1/$it" } ?: ""
                        OutlinedButton(
                            onClick = {
                                logItem.amount?.let { amt ->
                                    onLinkIncomeToReceivable(logItem.id, m.receivable.id, amt)
                                }
                                pendingLink = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${m.receivable.counterparty} (${IdrAndWib.formatIdr(m.receivable.remainingAmount)}$div)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingLink = null }) { Text("Batal") }
            }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Ekspor log untuk debugging") },
            text = {
                Text("Bagikan seluruh log sinyal (termasuk payload mentah) dan log diagnostik pendengar notifikasi.")
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showExportDialog = false
                        copyFullDebugText()
                    }
                ) {
                    Text("Salin teks lengkap", color = UangmuColors.Ink, fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportDialog = false
                        exportDebugJsonFile()
                    }
                ) {
                    Text("Ekspor JSON (.json)", color = UangmuColors.Ink, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = {
                Text(
                    if (activeTab == LogsTab.SIGNALS) "Bersihkan semua log?" else "Bersihkan log diagnostik?"
                )
            },
            text = {
                Text(
                    if (activeTab == LogsTab.SIGNALS) {
                        "Semua riwayat log sinyal akan dihapus. Entri pengeluaran aktif di halaman utama tidak akan terhapus."
                    } else {
                        "Semua riwayat diagnostik pendengar notifikasi akan dihapus dari perangkat ini."
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Batal")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        if (activeTab == LogsTab.SIGNALS) {
                            onClearAllLogs()
                        } else {
                            onClearDiagnosticLogs()
                        }
                    }
                ) {
                    Text("Bersihkan", color = UangmuColors.EatingSavings, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun DiagnosticStatusRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = UangmuColors.InkMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}
