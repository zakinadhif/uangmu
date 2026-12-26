package app.uangmu.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import app.uangmu.android.ui.theme.UangmuColors
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    cycle: CycleConfig,
    jagoEnabled: Boolean,
    realityCheckEnabled: Boolean,
    notificationAccessEnabled: Boolean,
    pairedInbox: PairedInboxState,
    syncing: Boolean,
    onBack: () -> Unit,
    onOpenSignalLogs: () -> Unit,
    onSaveCycle: (totalFunds: Long, savingsTarget: Long, paydayDateKey: String) -> Unit,
    onStartFreshCycle: () -> Unit,
    onToggleJago: (Boolean) -> Unit,
    onToggleRealityCheck: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onPairWorker: (workerUrl: String) -> Unit,
    onSyncEmails: () -> Unit
) {
    val context = LocalContext.current
    var totalFundsDigits by remember(cycle.id) { mutableStateOf(cycle.totalFunds.toString()) }
    var savingsTargetDigits by remember(cycle.id) { mutableStateOf(cycle.savingsTarget.toString()) }
    var paydayDateKey by remember(cycle.id) { mutableStateOf(cycle.paydayDateKey) }
    var workerUrl by remember(pairedInbox.workerBaseUrl) { mutableStateOf(pairedInbox.workerBaseUrl) }

    fun copyText(label: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "$label disalin", Toast.LENGTH_SHORT).show()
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

            Spacer(Modifier.height(20.dp))
            SectionLabel("HANDLER TERPASANG")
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bank Jago",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Notifikasi Android latar belakang & email struk",
                                style = MaterialTheme.typography.bodySmall,
                                color = UangmuColors.InkMuted
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = jagoEnabled, onCheckedChange = onToggleJago)
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = UangmuColors.Border)
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Akses Notifikasi Android",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                        Text(
                            text = if (notificationAccessEnabled) "Aktif" else "Nonaktif",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (notificationAccessEnabled) UangmuColors.Healthy else UangmuColors.Smoothing
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Buka akses notifikasi sistem")
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = UangmuColors.Border)
                    Spacer(Modifier.height(14.dp))

                    OutlinedTextField(
                        value = workerUrl,
                        onValueChange = { workerUrl = it },
                        label = { Text("URL Cloudflare Worker") },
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
                            if (!pairedInbox.gmailFilterQuery.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Filter Gmail: ${pairedInbox.gmailFilterQuery}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = UangmuColors.InkMuted,
                                    modifier = Modifier.clickable {
                                        copyText("Filter Gmail", pairedInbox.gmailFilterQuery)
                                    }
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
                }
            }

            Spacer(Modifier.height(20.dp))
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
