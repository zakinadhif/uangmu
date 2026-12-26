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
import app.uangmu.android.domain.CycleConfig
import app.uangmu.android.domain.GmailForwardingHelper
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.InputChannel
import app.uangmu.android.domain.SpendHandler
import app.uangmu.android.ui.theme.UangmuColors
import java.io.File
import kotlin.math.min

private val CHIP_BG_HEALTHY = Color(0xFFE8F8F0)
private val CHIP_BG_WARNING = Color(0xFFFFF3E6)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    cycle: CycleConfig,
    handlers: List<SpendHandler>,
    enabledHandlers: Map<String, Boolean>,
    realityCheckEnabled: Boolean,
    notificationAccessEnabled: Boolean,
    pairedInbox: PairedInboxState,
    syncing: Boolean,
    onBack: () -> Unit,
    onOpenSignalLogs: () -> Unit,
    onSaveCycle: (totalFunds: Long, savingsTarget: Long, paydayDateKey: String) -> Unit,
    onStartFreshCycle: () -> Unit,
    onToggleHandler: (handlerId: String, enabled: Boolean) -> Unit,
    onToggleRealityCheck: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onToggleEmailRelay: (Boolean) -> Unit,
    onUnpairEmailRelay: () -> Unit,
    onAckGmailFilter: (signature: String) -> Unit,
    onPairWorker: (workerUrl: String) -> Unit,
    onSyncEmails: () -> Unit
) {
    val context = LocalContext.current
    var totalFundsDigits by remember(cycle.id) { mutableStateOf(cycle.totalFunds.toString()) }
    var savingsTargetDigits by remember(cycle.id) { mutableStateOf(cycle.savingsTarget.toString()) }
    var paydayDateKey by remember(cycle.id) { mutableStateOf(cycle.paydayDateKey) }
    var workerUrl by remember(pairedInbox.workerBaseUrl) { mutableStateOf(pairedInbox.workerBaseUrl) }
    var showUnpairConfirm by remember { mutableStateOf(false) }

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
            SectionLabel("SIKLUS & TARGET TABUNGAN")
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, UangmuColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = totalFundsDigits,
                        onValueChange = { totalFundsDigits = it.filter(Char::isDigit) },
                        label = { Text("Total Dana Siklus (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = savingsTargetDigits,
                        onValueChange = { savingsTargetDigits = it.filter(Char::isDigit) },
                        label = { Text("Target Tabungan (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = paydayDateKey,
                        onValueChange = { paydayDateKey = it },
                        label = { Text("Tanggal Gajian (YYYY-MM-DD WIB)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            val total = totalFundsDigits.toLongOrNull() ?: 0L
                            val target = savingsTargetDigits.toLongOrNull() ?: 0L
                            if (total > 0L && paydayDateKey.trim().matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
                                onSaveCycle(total, min(target, total), paydayDateKey.trim())
                                Toast.makeText(context, "Pengaturan siklus diperbarui", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Periksa nominal dana dan format YYYY-MM-DD", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = UangmuColors.Ink,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Simpan siklus", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onStartFreshCycle,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Mulai siklus baru hari ini")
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
                                        if (notificationAccessEnabled) {
                                            StatusChip("Notifikasi · Aktif", UangmuColors.Healthy, CHIP_BG_HEALTHY)
                                        } else {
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
                            text = if (notificationAccessEnabled) "Aktif" else "Nonaktif",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (notificationAccessEnabled) UangmuColors.Healthy else UangmuColors.Smoothing
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Menangkap notifikasi transaksi secara lokal di perangkat untuk handler yang mendukung notifikasi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = UangmuColors.InkMuted
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Buka akses notifikasi sistem")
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
                            text = "Log Sinyal & Transfer",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Lihat pindah kantong, uang masuk, hapus log uji, dan simulator.",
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
