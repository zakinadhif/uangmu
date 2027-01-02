package app.uangmu.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.data.PairedInboxState
import app.uangmu.android.domain.BalanceCheckpoint
import app.uangmu.android.domain.GmailForwardingHelper
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.InputChannel
import app.uangmu.android.domain.LedgerConfig
import app.uangmu.android.domain.PaceSetting
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwaySnapshot
import app.uangmu.android.domain.SpendHandler
import app.uangmu.android.ui.theme.UangmuColors
import java.io.File
import kotlin.math.max
import kotlin.math.roundToLong

private val CHIP_BG_HEALTHY = Color(0xFFE8F8F0)
private val CHIP_BG_WARNING = Color(0xFFFFF3E6)
private val HORIZON_PRESETS = listOf(7, 14, 21, 30)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    ledger: LedgerConfig,
    currentPace: PaceSetting,
    snapshot: RunwaySnapshot,
    latestCheckpoint: BalanceCheckpoint?,
    handlers: List<SpendHandler>,
    enabledHandlers: Map<String, Boolean>,
    realityCheckEnabled: Boolean,
    dailySummaryAutoPopupEnabled: Boolean,
    notificationAccessEnabled: Boolean,
    listenerConnected: Boolean,
    batteryOptIgnored: Boolean,
    pairedInbox: PairedInboxState,
    syncing: Boolean,
    onBack: () -> Unit,
    onOpenSignalLogs: () -> Unit,
    onOpenReconcileBalance: () -> Unit,
    onOpenHandlerDetail: (handlerId: String) -> Unit = {},
    onSavePace: (dailyTarget: Long, targetDateKey: String?, protectedReserve: Long) -> Unit,
    onToggleHandler: (handlerId: String, enabled: Boolean) -> Unit,
    onToggleRealityCheck: (Boolean) -> Unit,
    onToggleDailySummaryAutoPopup: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestListenerRebind: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onToggleEmailRelay: (Boolean) -> Unit,
    onUnpairEmailRelay: () -> Unit,
    onAckGmailFilter: (signature: String) -> Unit,
    onPairWorker: (workerUrl: String) -> Unit,
    onSyncEmails: () -> Unit
) {
    val context = LocalContext.current
    val todayKey = snapshot.todayDateKey
    var dailyTargetDigits by remember(currentPace.id) { mutableStateOf(currentPace.dailyTarget.toString()) }
    var useTargetDate by remember(currentPace.id) { mutableStateOf(currentPace.targetDateKey != null) }
    var targetDateKey by remember(currentPace.id) {
        mutableStateOf(currentPace.targetDateKey ?: IdrAndWib.addWibDays(todayKey, 30))
    }
    var reserveDigits by remember(currentPace.id) {
        mutableStateOf(if (currentPace.protectedReserve > 0L) currentPace.protectedReserve.toString() else "")
    }
    var workerUrl by remember(pairedInbox.workerBaseUrl) { mutableStateOf(pairedInbox.workerBaseUrl) }
    var showUnpairConfirm by remember { mutableStateOf(false) }

    val draftDaily = dailyTargetDigits.toLongOrNull() ?: 0L
    val draftReserve = reserveDigits.toLongOrNull() ?: 0L
    val draftDateValid = targetDateKey.trim().matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))
    val draftDays = if (draftDateValid) max(1, IdrAndWib.diffWibDays(todayKey, targetDateKey.trim())) else 30
    val draftBuffer = RunwayEngine.computeHorizonBuffer(
        totalFunds = snapshot.trackedLiquidFunds,
        dailyTarget = draftDaily,
        totalDays = draftDays,
        protectedReserve = draftReserve
    )
    val draftRunwayDays = if (draftDaily > 0L) {
        (max(0L, snapshot.trackedLiquidFunds - draftReserve) / draftDaily).toInt()
    } else 0
    val draftMaxDaily = if (snapshot.trackedLiquidFunds > draftReserve) {
        ((snapshot.trackedLiquidFunds - draftReserve).toDouble() / draftDays.toDouble()).roundToLong()
    } else 0L
    val draftOverBudget = useTargetDate && draftDaily * draftDays > max(0L, snapshot.trackedLiquidFunds - draftReserve)

    val activeChannels = remember(notificationAccessEnabled, pairedInbox.isRelayActive) {
        buildSet {
            if (notificationAccessEnabled) add(InputChannel.ANDROID_NOTIFICATION)
            if (pairedInbox.isRelayActive) add(InputChannel.EMAIL)
        }
    }

    fun copyText(label: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "$label disalin", Toast.LENGTH_SHORT).show()
    }

    fun exportGmailFilterXml(senders: List<String>, forwardTo: String): Boolean {
        return try {
            val xml = GmailForwardingHelper.buildGmailFilterXml(
                senderAddresses = senders,
                forwardTo = forwardTo
            )
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "uangmu-gmail-filter.xml")
            file.writeText(xml, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/xml"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Uangmu Gmail Filter XML")
                clipData = ClipData.newRawUri("uangmu-gmail-filter.xml", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Ekspor XML Filter Gmail"))
            true
        } catch (e: Exception) {
            Toast.makeText(context, e.message ?: "Gagal mengekspor XML", Toast.LENGTH_SHORT).show()
            false
        }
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
                        text = "Pengaturan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = UangmuColors.Background)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            SectionLabel("SALDO UANG CAIR")
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Uang tercatat saat ini",
                        style = MaterialTheme.typography.labelSmall,
                        color = UangmuColors.InkSubtle
                    )
                    Text(
                        text = IdrAndWib.formatIdr(snapshot.trackedLiquidFunds),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        color = if (snapshot.trackedLiquidFunds < 0L) UangmuColors.EatingSavings else UangmuColors.Ink
                    )
                    if (snapshot.activeDebtTotal > 0L) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Termasuk utang aktif ${IdrAndWib.formatIdr(snapshot.activeDebtTotal)} · dana bersih ${IdrAndWib.formatIdr(snapshot.ownedLiquidFunds)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkSubtle
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Saldo awal ${IdrAndWib.formatIdr(ledger.initialLiquidFunds)} · ${IdrAndWib.formatWibDateLabel(ledger.initializedDateKey, todayKey)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = UangmuColors.InkMuted
                    )
                    if (latestCheckpoint != null) {
                        Spacer(Modifier.height(4.dp))
                        val deltaTxt = if (latestCheckpoint.delta == 0L) "cocok" else IdrAndWib.formatIdr(latestCheckpoint.delta, signed = true)
                        Text(
                            text = "Terakhir dicocokkan: ${IdrAndWib.formatWibDateLabel(latestCheckpoint.reconciledDateKey, todayKey)} ($deltaTxt)",
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkSubtle
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onOpenReconcileBalance,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = UangmuColors.Ink,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cocokkan saldo", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionLabel("TARGET HARIAN & JANGKA WAKTU")
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = dailyTargetDigits,
                        onValueChange = { dailyTargetDigits = it.filter(Char::isDigit) },
                        label = { Text("Target Belanja Harian (Rp/hari)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Atur tanggal target",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Switch(checked = useTargetDate, onCheckedChange = { useTargetDate = it })
                    }
                    if (useTargetDate) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HORIZON_PRESETS.forEach { d ->
                                val selected = draftDateValid && IdrAndWib.diffWibDays(todayKey, targetDateKey.trim()) == d
                                androidx.compose.material3.FilterChip(
                                    selected = selected,
                                    onClick = { targetDateKey = IdrAndWib.addWibDays(todayKey, d) },
                                    label = { Text("$d hari") },
                                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = UangmuColors.Ink,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = targetDateKey,
                            onValueChange = { targetDateKey = it },
                            label = { Text("Tanggal Target (YYYY-MM-DD WIB)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = reserveDigits,
                        onValueChange = { reserveDigits = it.filter(Char::isDigit) },
                        label = { Text("Dana Cadangan Terkunci (Rp, opsional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when {
                            !useTargetDate -> "Estimasi daya bertahan: ~$draftRunwayDays hari. Riwayat hari lalu tidak berubah."
                            draftOverBudget -> "Melebihi dana tersedia · batas bertahan: ${IdrAndWib.formatIdr(draftMaxDaily)}/hari ($draftDays hari)"
                            else -> "Buffer di atas target: ${IdrAndWib.formatIdr(draftBuffer)} ($draftDays hari). Riwayat hari lalu tidak berubah."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (draftOverBudget) UangmuColors.Smoothing else UangmuColors.Healthy
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            if (draftDaily > 0L && (!useTargetDate || draftDateValid)) {
                                onSavePace(
                                    draftDaily,
                                    if (useTargetDate) targetDateKey.trim() else null,
                                    draftReserve
                                )
                                Toast.makeText(context, "Target harian diperbarui", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Periksa target harian dan format YYYY-MM-DD", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = UangmuColors.Ink,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Simpan target", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionLabel("HANDLER TERPASANG")
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    handlers.forEachIndexed { index, handler ->
                        if (index > 0) {
                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = UangmuColors.Border)
                            Spacer(Modifier.height(14.dp))
                        }
                        val isEnabled = enabledHandlers[handler.id] ?: true
                        val isOperational = HandlerRegistry.isOperational(handler, activeChannels)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenHandlerDetail(handler.id) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = handler.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = handler.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UangmuColors.InkMuted
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(
                                    checked = isEnabled,
                                    onCheckedChange = { onToggleHandler(handler.id, it) }
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                handler.supportedChannels.forEach { channel ->
                                    when (channel) {
                                        InputChannel.ANDROID_NOTIFICATION -> {
                                            when {
                                                notificationAccessEnabled && listenerConnected ->
                                                    StatusChip("Notifikasi · Terhubung", UangmuColors.Healthy, CHIP_BG_HEALTHY)
                                                notificationAccessEnabled ->
                                                    StatusChip("Notifikasi · Terputus", UangmuColors.Smoothing, CHIP_BG_WARNING)
                                                else ->
                                                    StatusChip("Notifikasi · Nonaktif", UangmuColors.InkSubtle, UangmuColors.Surface)
                                            }
                                        }
                                        InputChannel.EMAIL -> {
                                            when {
                                                pairedInbox.isRelayActive ->
                                                    StatusChip("Email · Aktif", UangmuColors.Healthy, CHIP_BG_HEALTHY)
                                                pairedInbox.relayEnabled && !pairedInbox.hasToken ->
                                                    StatusChip("Email · Perlu dipasangkan", UangmuColors.Smoothing, CHIP_BG_WARNING)
                                                else ->
                                                    StatusChip("Email · Nonaktif", UangmuColors.InkSubtle, UangmuColors.Surface)
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Lihat ${handler.archetypes.size} arketipe & detail →",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.InkMuted
                            )
                        }

                        if (isEnabled && !isOperational) {
                            val channelNames = handler.supportedChannels.joinToString(" atau ") {
                                when (it) {
                                    InputChannel.ANDROID_NOTIFICATION -> "Notifikasi Android"
                                    InputChannel.EMAIL -> "Email Relay"
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Aktifkan $channelNames di Saluran Masukan di bawah agar ${handler.name} dapat mencatat transaksi.",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.Smoothing
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionLabel("SALURAN MASUKAN")

            // Card 1: Notifikasi Android
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Notifikasi Android",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                notificationAccessEnabled && listenerConnected -> "Terhubung"
                                notificationAccessEnabled -> "Terputus"
                                else -> "Nonaktif"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                notificationAccessEnabled && listenerConnected -> UangmuColors.Healthy
                                notificationAccessEnabled -> UangmuColors.EatingSavings
                                else -> UangmuColors.Smoothing
                            }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (notificationAccessEnabled && !listenerConnected) {
                            "Izin aktif, tetapi sistem melepas sambungan pendengar notifikasi. Coba sambungkan ulang atau periksa pengaturan baterai."
                        } else {
                            "Menangkap notifikasi transaksi secara lokal di perangkat untuk handler yang mendukung notifikasi."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (notificationAccessEnabled && !listenerConnected) UangmuColors.EatingSavings else UangmuColors.InkMuted
                    )
                    if (notificationAccessEnabled) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (batteryOptIgnored) {
                                "Pengecualian baterai aktif"
                            } else {
                                "Optimasi baterai masih aktif — dapat mematikan pendengar notifikasi di latar belakang."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (batteryOptIgnored) UangmuColors.Healthy else UangmuColors.Smoothing
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Buka akses notifikasi sistem")
                    }
                    if (notificationAccessEnabled && !listenerConnected) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onRequestListenerRebind,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UangmuColors.Ink,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Hubungkan ulang layanan", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (notificationAccessEnabled && !batteryOptIgnored) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenBatterySettings,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Atur pengecualian baterai")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Card 2: Email Relay (Opsional)
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Email Relay",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(8.dp))
                            StatusChip("Opsional", UangmuColors.InkSubtle, UangmuColors.Surface)
                        }
                        Switch(
                            checked = pairedInbox.relayEnabled,
                            onCheckedChange = onToggleEmailRelay
                        )
                    }

                    if (!pairedInbox.relayEnabled) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (pairedInbox.aliasEmail != null) {
                                "Dijeda · Alamat ${pairedInbox.aliasEmail} tetap tersimpan. Aktifkan lagi kapan saja."
                            } else {
                                "Opsional — hanya dibutuhkan jika ingin menangkap struk lewat penerusan email."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Status relay",
                                style = MaterialTheme.typography.bodySmall,
                                color = UangmuColors.InkMuted
                            )
                            Text(
                                text = if (pairedInbox.hasToken) "Terhubung" else "Belum dipasangkan",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (pairedInbox.hasToken) UangmuColors.Healthy else UangmuColors.InkSubtle
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = workerUrl,
                            onValueChange = { workerUrl = it },
                            label = { Text("URL Email Relay") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (pairedInbox.aliasEmail != null) {
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(UangmuColors.Surface, RoundedCornerShape(8.dp))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "Alamat penerusan email (ketuk untuk salin)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UangmuColors.InkSubtle
                                )
                                Text(
                                    text = pairedInbox.aliasEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.Ink,
                                    modifier = Modifier
                                        .clickable { copyText("Alamat email", pairedInbox.aliasEmail) }
                                        .padding(vertical = 2.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                if (!pairedInbox.gmailFilterQuery.isNullOrBlank()) {
                                    if (pairedInbox.isGmailFilterOutdated) {
                                        Spacer(Modifier.height(2.dp))
                                        StatusChip(
                                            text = "Filter Gmail berubah — salin ulang",
                                            textColor = UangmuColors.Smoothing,
                                            bgColor = CHIP_BG_WARNING
                                        )
                                        Spacer(Modifier.height(6.dp))
                                    }
                                    Text(
                                        text = "Filter Gmail: ${pairedInbox.gmailFilterQuery}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = UangmuColors.InkMuted,
                                        modifier = Modifier.clickable {
                                            copyText("Filter Gmail", pairedInbox.gmailFilterQuery)
                                            pairedInbox.currentGmailFilterSignature?.let(onAckGmailFilter)
                                        }
                                    )
                                } else {
                                    Text(
                                        text = "Aktifkan minimal satu handler yang mendukung email untuk membuat filter Gmail.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = UangmuColors.InkSubtle
                                    )
                                }
                                if (!pairedInbox.lastVerificationCode.isNullOrBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Kode verifikasi Gmail: ${pairedInbox.lastVerificationCode}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = UangmuColors.Payday,
                                        modifier = Modifier.clickable {
                                            copyText("Kode verifikasi", pairedInbox.lastVerificationCode)
                                        }
                                    )
                                }
                                if (!pairedInbox.gmailFilterQuery.isNullOrBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = {
                                            val exported = exportGmailFilterXml(
                                                senders = pairedInbox.gmailFilterSenders,
                                                forwardTo = pairedInbox.aliasEmail
                                            )
                                            if (exported) {
                                                pairedInbox.currentGmailFilterSignature?.let(onAckGmailFilter)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Ekspor XML Filter Gmail (.xml)")
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onPairWorker(workerUrl) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (pairedInbox.aliasEmail != null) "Pair ulang" else "Pasangkan")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onSyncEmails,
                                enabled = pairedInbox.hasToken && !syncing,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = UangmuColors.Ink,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (syncing) "Sinkron..." else "Sinkron email", fontWeight = FontWeight.Bold)
                            }
                        }

                        if (pairedInbox.hasToken) {
                            Spacer(Modifier.height(4.dp))
                            TextButton(
                                onClick = { showUnpairConfirm = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Putuskan Email Relay",
                                    color = UangmuColors.EatingSavings,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionLabel("PERILAKU")
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Notifikasi realita (opsional)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Kirim pengingat dampak harian seketika saat transaksi tercatat, bahkan saat aplikasi ditutup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = realityCheckEnabled, onCheckedChange = onToggleRealityCheck)
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ringkasan harian otomatis",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tampilkan ringkasan kemarin saat aplikasi pertama kali dibuka di hari baru. Bisa dibuka lagi lewat tanggal di daftar pengeluaran.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = dailySummaryAutoPopupEnabled,
                        onCheckedChange = onToggleDailySummaryAutoPopup
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSignalLogs),
                border = BorderStroke(1.dp, UangmuColors.BorderStrong)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Log Sinyal & Diagnostik",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Lihat pindah kantong, uang masuk, dan log diagnostik pendengar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("→", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showUnpairConfirm) {
        AlertDialog(
            onDismissRequest = { showUnpairConfirm = false },
            title = { Text("Putuskan Email Relay?") },
            text = {
                Text("Alamat penerusan dan token relay di perangkat ini akan dihapus. Kamu perlu memasangkan ulang dan memverifikasi ulang Gmail jika mengaktifkannya lagi nanti.")
            },
            dismissButton = {
                TextButton(onClick = { showUnpairConfirm = false }) {
                    Text("Batal")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnpairConfirm = false
                        onUnpairEmailRelay()
                    }
                ) {
                    Text("Putuskan", color = UangmuColors.EatingSavings, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun StatusChip(text: String, textColor: Color, bgColor: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = textColor,
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.7.sp,
        color = UangmuColors.InkSubtle
    )
    Spacer(Modifier.height(8.dp))
}
