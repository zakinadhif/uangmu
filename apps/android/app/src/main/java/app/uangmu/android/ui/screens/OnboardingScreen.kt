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
import app.uangmu.android.domain.InlineMathEvaluator
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.ui.theme.UangmuColors
import kotlin.math.max
import kotlin.math.roundToLong

private val DAY_PRESETS = listOf(7, 14, 21, 30)

private data class OnboardingWalletRow(val id: Int, val label: String, val expr: String)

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
    onComplete: (
        initialLiquidFunds: Long,
        dailyTarget: Long,
        targetDateKey: String?,
        walletLabels: List<String>
    ) -> Unit
) {
    val todayKey = remember { IdrAndWib.getWibDateKey() }
    var step by remember { mutableIntStateOf(1) }
    var useBreakdown by remember { mutableStateOf(false) }
    var totalFundsExpr by remember { mutableStateOf("1500000") }
    var nextWalletId by remember { mutableIntStateOf(4) }
    var walletRows by remember {
        mutableStateOf(
            listOf(
                OnboardingWalletRow(1, "Bank Utama", ""),
                OnboardingWalletRow(2, "E-Wallet", ""),
                OnboardingWalletRow(3, "Tunai", "")
            )
        )
    }
    var dailyTargetDigits by remember { mutableStateOf("40000") }
    var useTargetDate by remember { mutableStateOf(false) }
    var selectedPresetDays by remember { mutableIntStateOf(30) }
    var targetDateKey by remember { mutableStateOf(IdrAndWib.addWibDays(todayKey, 30)) }

    val directFunds = InlineMathEvaluator.evaluateIdr(totalFundsExpr)
    val directInvalid = totalFundsExpr.trim().isNotEmpty() && directFunds == null
    val walletParsedRows = walletRows.map { row ->
        val trimmed = row.expr.trim()
        val parsed = if (trimmed.isEmpty()) 0L else InlineMathEvaluator.evaluateIdr(trimmed)
        Triple(row, parsed, trimmed.isNotEmpty() && parsed == null)
    }
    val breakdownInvalid = walletParsedRows.any { it.third }
    val initialFunds = if (useBreakdown) {
        if (breakdownInvalid) 0L else walletParsedRows.sumOf { it.second ?: 0L }
    } else {
        directFunds ?: 0L
    }

    val dailyTarget = dailyTargetDigits.toLongOrNull() ?: 0L
    val isValidTargetDate = targetDateKey.trim().matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))
    val totalDays = if (isValidTargetDate) {
        max(1, IdrAndWib.diffWibDays(todayKey, targetDateKey.trim()))
    } else {
        max(1, selectedPresetDays)
    }
    val runwayDays = if (dailyTarget > 0L) (initialFunds / dailyTarget).toInt() else 0
    val estimatedRunout = if (runwayDays > 0) IdrAndWib.addWibDays(todayKey, runwayDays) else todayKey
    val derivedBuffer = RunwayEngine.computeHorizonBuffer(initialFunds, dailyTarget, totalDays)
    val maxSurvivalDaily = if (initialFunds > 0L) {
        (initialFunds.toDouble() / totalDays.toDouble()).roundToLong()
    } else 0L
    val isOverHorizon = useTargetDate && initialFunds > 0L && dailyTarget * totalDays > initialFunds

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
                    text = "Catat uang cair awalmu",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = UangmuColors.Ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Masukkan total uang cair saat ini (bank, e-wallet, tunai). Disetel sekali; penyesuaian selanjutnya lewat Cocokkan Saldo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = UangmuColors.InkMuted
                )

                Spacer(Modifier.height(16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useBreakdown,
                        onClick = { useBreakdown = false },
                        label = { Text("Total langsung") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = useBreakdown,
                        onClick = { useBreakdown = true },
                        label = { Text("Rinci per dompet") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                Spacer(Modifier.height(10.dp))
                if (!useBreakdown) {
                    OutlinedTextField(
                        value = totalFundsExpr,
                        onValueChange = { totalFundsExpr = it },
                        label = { Text("Total uang cair awal (boleh rumus)") },
                        placeholder = { Text("mis. 1200k+250k+50k") },
                        singleLine = true,
                        isError = directInvalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (directFunds != null && InlineMathEvaluator.isMathExpression(totalFundsExpr)) {
                        Text(
                            text = "= ${IdrAndWib.formatIdr(directFunds)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = UangmuColors.Healthy,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                } else {
                    walletParsedRows.forEach { (row, parsed, invalid) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = row.label,
                                onValueChange = { v ->
                                    walletRows = walletRows.map { if (it.id == row.id) it.copy(label = v) else it }
                                },
                                label = { Text("Label") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = row.expr,
                                onValueChange = { v ->
                                    walletRows = walletRows.map { if (it.id == row.id) it.copy(expr = v) else it }
                                },
                                label = { Text("Saldo") },
                                singleLine = true,
                                isError = invalid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        if (parsed != null && row.expr.trim().isNotEmpty() && InlineMathEvaluator.isMathExpression(row.expr)) {
                            Text(
                                text = "= ${IdrAndWib.formatIdr(parsed)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.Healthy,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            val id = nextWalletId++
                            walletRows = walletRows + OnboardingWalletRow(id, "", "")
                        }
                    ) {
                        Text("+ Tambah label")
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = dailyTargetDigits,
                    onValueChange = { dailyTargetDigits = it.filter(Char::isDigit) },
                    label = { Text("Target belanja harian (Rp/hari)") },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Atur tanggal target (opsional)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Biarkan nonaktif untuk mode daya bertahan bebas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                    }
                    Switch(checked = useTargetDate, onCheckedChange = { useTargetDate = it })
                }

                if (useTargetDate) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DAY_PRESETS.forEach { d ->
                            val selected = isValidTargetDate && IdrAndWib.diffWibDays(todayKey, targetDateKey.trim()) == d
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedPresetDays = d
                                    targetDateKey = IdrAndWib.addWibDays(todayKey, d)
                                },
                                label = { Text("$d hari") },
                                colors = FilterChipDefaults.filterChipColors(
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
                        label = { Text("Tanggal target (YYYY-MM-DD WIB)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isOverHorizon) UangmuColors.SmoothingBg else UangmuColors.Surface
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (!useTargetDate) {
                            Text(
                                text = "Estimasi daya bertahan",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.InkMuted
                            )
                            Text(
                                text = "~$runwayDays hari",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.6).sp,
                                color = UangmuColors.Ink
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "s/d ${IdrAndWib.formatWibDateLabel(estimatedRunout, todayKey)} dengan ${IdrAndWib.formatIdr(dailyTarget)}/hari",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Healthy
                            )
                        } else if (isOverHorizon) {
                            Text(
                                text = "Target harian melebihi uang tersedia",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.Smoothing
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Batas bertahan: ${IdrAndWib.formatIdr(maxSurvivalDaily)}/hari",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = UangmuColors.Ink
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { dailyTargetDigits = maxSurvivalDaily.toString() }) {
                                Text("Pakai batas maksimal", fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Text(
                                text = "Buffer di atas target harian",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.InkMuted
                            )
                            Text(
                                text = IdrAndWib.formatIdr(derivedBuffer),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = UangmuColors.Ink
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${IdrAndWib.formatIdr(dailyTarget)}/hari × $totalDays hari hingga ${targetDateKey.trim()}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Healthy
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { step = 2 },
                    enabled = initialFunds > 0L && dailyTarget > 0L && (!useTargetDate || isValidTargetDate),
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
                            text = "Menangkap notifikasi transaksi (Bank Jago, GoPay) langsung di latar belakang.",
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
                    onClick = {
                        val labels = if (useBreakdown) {
                            walletRows.map { it.label.trim() }.filter { it.isNotEmpty() }.distinct()
                        } else emptyList()
                        onComplete(
                            initialFunds,
                            dailyTarget,
                            if (useTargetDate) targetDateKey.trim() else null,
                            labels
                        )
                    },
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
                    Text("Kembali ubah saldo awal", color = UangmuColors.InkMuted)
                }
            }
        }
    }
}
