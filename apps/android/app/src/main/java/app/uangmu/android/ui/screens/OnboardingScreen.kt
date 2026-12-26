package app.uangmu.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.ui.theme.UangmuColors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

private val DAY_PRESETS = listOf(7, 14, 21, 30)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    notificationAccessEnabled: Boolean,
    emailRelayEnabled: Boolean,
    aliasEmail: String?,
    pairing: Boolean,
    pairError: String?,
    onRequestNotificationAccess: () -> Unit,
    onToggleEmailRelay: (Boolean) -> Unit,
    onPairWorker: () -> Unit,
    onComplete: (totalFunds: Long, savingsTarget: Long, paydayDateKey: String) -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    var totalFundsDigits by remember { mutableStateOf("2000000") }
    var savingsTargetDigits by remember { mutableStateOf("500000") }
    var daysUntilPayday by remember { mutableIntStateOf(30) }

    val totalFunds = totalFundsDigits.toLongOrNull() ?: 0L
    val savingsTarget = savingsTargetDigits.toLongOrNull() ?: 0L
    val spendablePool = max(0L, totalFunds - savingsTarget)
    val baselineDaily = (spendablePool.toDouble() / max(1, daysUntilPayday).toDouble()).roundToLong()
    val paydayDateKey = IdrAndWib.addWibDays(IdrAndWib.getWibDateKey(), daysUntilPayday)

    Scaffold(containerColor = UangmuColors.Background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp)
        ) {
            Text(
                text = "uangmu",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                color = UangmuColors.Ink
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = "Langkah $step dari 2",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = UangmuColors.InkSubtle
            )
            Spacer(Modifier.height(6.dp))

            if (step == 1) {
                Text(
                    text = "Atur siklus keuanganmu",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = UangmuColors.Ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Pisahkan dana yang boleh dibelanjakan dan target tabungan yang ingin kamu jaga sampai gajian.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = UangmuColors.InkMuted
                )

                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = totalFundsDigits,
                    onValueChange = { totalFundsDigits = it.filter(Char::isDigit) },
                    label = { Text("Total dana siklus ini (Rp)") },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = savingsTargetDigits,
                    onValueChange = { savingsTargetDigits = it.filter(Char::isDigit) },
                    label = { Text("Target tabungan yang dijaga (Rp)") },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Berapa hari lagi menuju gajian?",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = UangmuColors.InkMuted
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAY_PRESETS.forEach { d ->
                        val selected = daysUntilPayday == d
                        FilterChip(
                            selected = selected,
                            onClick = { daysUntilPayday = d },
                            label = { Text("$d hari") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UangmuColors.Ink,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = UangmuColors.Surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Dana belanja",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = UangmuColors.InkMuted
                        )
                        Text(
                            text = IdrAndWib.formatIdr(spendablePool),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.6).sp,
                            color = UangmuColors.Ink
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Ritme awal: ${IdrAndWib.formatIdr(baselineDaily)}/hari hingga $paydayDateKey",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = UangmuColors.Healthy
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { step = 2 },
                    enabled = totalFunds > 0L,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UangmuColors.Ink,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text("Lanjut", fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    text = "Pilih saluran masukan",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = UangmuColors.Ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Opsional & bisa diubah kapan saja. Notifikasi Android sudah cukup untuk mulai offline — Email Relay bersifat opsional.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = UangmuColors.InkMuted
                )

                Spacer(Modifier.height(20.dp))
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, UangmuColors.Border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UangmuColors.Background)
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Akses Notifikasi Android",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (notificationAccessEnabled) "Aktif" else "Belum aktif",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (notificationAccessEnabled) UangmuColors.Healthy else UangmuColors.InkSubtle
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Menangkap notifikasi transaksi Bank Jago langsung di latar belakang.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onRequestNotificationAccess,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (notificationAccessEnabled) "Buka Pengaturan Akses" else "Aktifkan Akses Notifikasi"
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, UangmuColors.Border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UangmuColors.Background)
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Email Relay (Opsional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!emailRelayEnabled) {
                                    Text(
                                        text = "Tambahkan untuk menangkap struk email lewat penerusan Gmail, atau aktifkan nanti di Pengaturan.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UangmuColors.InkMuted
                                    )
                                }
                            }
                            Switch(
                                checked = emailRelayEnabled,
                                onCheckedChange = onToggleEmailRelay
                            )
                        }
                        if (emailRelayEnabled) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (aliasEmail != null) {
                                    "Teruskan email struk ke:\n$aliasEmail"
                                } else {
                                    "Buat alamat penerusan unik dari finci.web.id tanpa membuat akun."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = UangmuColors.InkMuted
                            )
                            if (pairError != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = pairError,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UangmuColors.EatingSavings
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = onPairWorker,
                                enabled = !pairing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    when {
                                        pairing -> "Menghubungkan..."
                                        aliasEmail != null -> "Buat Alamat Baru"
                                        else -> "Pasangkan Email Relay"
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { onComplete(totalFunds, min(savingsTarget, totalFunds), paydayDateKey) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UangmuColors.Ink,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text("Mulai Gunakan Uangmu", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { step = 1 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kembali ubah siklus", color = UangmuColors.InkMuted)
                }
            }
        }
    }
}
