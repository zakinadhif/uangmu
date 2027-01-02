package app.uangmu.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.uangmu.android.domain.BalanceCheckpoint
import app.uangmu.android.domain.BalanceReconciliation
import app.uangmu.android.domain.BalanceResolutionKind
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.InlineMathEvaluator
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.domain.WalletBreakdownItem
import app.uangmu.android.ui.theme.UangmuColors

private data class WalletRowDraft(
    val id: Int,
    val label: String,
    val expr: String
)

private enum class InputMode { TOTAL, BREAKDOWN }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReconcileBalanceSheet(
    expected: BalanceReconciliation.ExpectedBalanceBreakdown,
    activeReceivablesTotal: Long,
    walletLabels: List<String>,
    checkpoints: List<BalanceCheckpoint>,
    pendingIncomes: List<UangmuEntry>,
    unparsedNominalLogs: List<HandlerSignalLog>,
    nearDuplicatePairs: List<Pair<UangmuEntry, UangmuEntry>>,
    syncing: Boolean,
    relayActive: Boolean,
    onDismiss: () -> Unit,
    onTriggerSync: () -> Unit,
    onOpenSignalLogs: () -> Unit,
    onReparseAllUnparsed: () -> Unit,
    onSelectPendingIncome: (UangmuEntry) -> Unit,
    onMergePair: (keepEntryId: String, absorbEntryId: String) -> Unit,
    onSaveCheckpoint: (
        actualPhysicalCash: Long,
        resolutionKind: BalanceResolutionKind,
        breakdown: List<WalletBreakdownItem>,
        note: String?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasTriageItems = pendingIncomes.isNotEmpty() || unparsedNominalLogs.isNotEmpty() || nearDuplicatePairs.isNotEmpty()
    var step by remember { mutableIntStateOf(if (hasTriageItems || syncing) 1 else 2) }
    var inputMode by remember { mutableStateOf(if (walletLabels.isNotEmpty()) InputMode.BREAKDOWN else InputMode.TOTAL) }
    var totalExpr by remember { mutableStateOf("") }
    var nextRowId by remember { mutableIntStateOf(maxOf(1, walletLabels.size) + 1) }
    var walletRows by remember {
        mutableStateOf(
            if (walletLabels.isNotEmpty()) {
                walletLabels.mapIndexed { idx, label -> WalletRowDraft(idx + 1, label, "") }
            } else {
                listOf(
                    WalletRowDraft(1, "Bank Utama", ""),
                    WalletRowDraft(2, "E-Wallet", ""),
                    WalletRowDraft(3, "Tunai", "")
                )
            }
        )
    }
    var resolutionKind by remember { mutableStateOf(BalanceResolutionKind.DRIFT_ADJUSTMENT) }
    var noteText by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (relayActive) onTriggerSync()
    }

    val totalParsed = if (totalExpr.trim().isEmpty()) null else InlineMathEvaluator.evaluateIdr(totalExpr)
    val totalInvalid = totalExpr.trim().isNotEmpty() && totalParsed == null

    val evaluatedRows = walletRows.map { row ->
        val trimmed = row.expr.trim()
        val parsed = if (trimmed.isEmpty()) 0L else InlineMathEvaluator.evaluateIdr(trimmed)
        Triple(row, parsed, trimmed.isNotEmpty() && parsed == null)
    }
    val breakdownInvalid = evaluatedRows.any { it.third }
    val hasAnyBreakdownValue = evaluatedRows.any { it.first.expr.trim().isNotEmpty() }
    val breakdownSum = evaluatedRows.sumOf { it.second ?: 0L }

    val actualCash: Long? = when (inputMode) {
        InputMode.TOTAL -> totalParsed
        InputMode.BREAKDOWN -> if (hasAnyBreakdownValue && !breakdownInvalid) breakdownSum else null
    }
    val delta = actualCash?.let { it - expected.expectedPhysicalCash }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = UangmuColors.Background,
        contentColor = UangmuColors.Ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cocokkan Saldo",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = UangmuColors.Ink
                    )
                    Text(
                        text = "Langkah $step dari 3",
                        style = MaterialTheme.typography.labelSmall,
                        color = UangmuColors.InkSubtle
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Tutup", color = UangmuColors.InkMuted)
                }
            }

            Spacer(Modifier.height(14.dp))

            when (step) {
                1 -> {
                    if (syncing) {
                        Text(
                            text = "Menyinkronkan email struk...",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = UangmuColors.Payday
                        )
                        Spacer(Modifier.height(12.dp))
                    }

                    Text(
                        text = "Periksa sinyal sebelum mencocokkan saldo agar selisih tidak berasal dari catatan yang tertunda.",
                        style = MaterialTheme.typography.bodySmall,
                        color = UangmuColors.InkMuted
                    )
                    Spacer(Modifier.height(14.dp))

                    if (pendingIncomes.isNotEmpty()) {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, UangmuColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Uang masuk belum ditandai (${pendingIncomes.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(6.dp))
                                pendingIncomes.take(3).forEach { inc ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onDismiss()
                                                onSelectPendingIncome(inc)
                                            }
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(inc.merchant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        Text(
                                            "+${IdrAndWib.formatIdr(inc.amount)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = UangmuColors.Healthy
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (unparsedNominalLogs.isNotEmpty()) {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, UangmuColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Sinyal bernominal belum terparse (${unparsedNominalLogs.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Ditemukan sejak pemeriksaan saldo terakhir.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UangmuColors.InkMuted
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onReparseAllUnparsed, modifier = Modifier.weight(1f)) {
                                        Text("Parse ulang")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenSignalLogs()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Buka Log")
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (nearDuplicatePairs.isNotEmpty()) {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, UangmuColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Dugaan duplikat (${nearDuplicatePairs.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(6.dp))
                                nearDuplicatePairs.take(3).forEach { (a, b) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${a.merchant} ↔ ${b.merchant}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = IdrAndWib.formatIdr(a.amount),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = UangmuColors.InkMuted
                                            )
                                        }
                                        TextButton(onClick = { onMergePair(a.id, b.id) }) {
                                            Text("Gabungkan", fontWeight = FontWeight.Bold, color = UangmuColors.Ink)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (!hasTriageItems && !syncing) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(UangmuColors.HealthyBg, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Text(
                                text = "Semua sinyal terlihat bersih.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Healthy
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { step = 2 },
                        colors = ButtonDefaults.buttonColors(containerColor = UangmuColors.Ink, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Lanjut hitung saldo", fontWeight = FontWeight.Bold)
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UangmuColors.Surface, RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        FormulaRow("Uang tercatat", expected.trackedLiquidFunds)
                        FormulaRow("+ Uang masuk belum ditandai", expected.unassignedIncomeTotal)
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = UangmuColors.Border)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Ekspektasi saldo fisik",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = IdrAndWib.formatIdr(expected.expectedPhysicalCash),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (expected.activeDebtTotal > 0L) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Catatan: Uang tercatat sudah termasuk utang aktif (${IdrAndWib.formatIdr(expected.activeDebtTotal)}); dana bersih ${IdrAndWib.formatIdr(expected.ownedLiquidFunds)}.",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.InkSubtle
                            )
                        }
                        if (activeReceivablesTotal > 0L) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Catatan: Piutang aktif (${IdrAndWib.formatIdr(activeReceivablesTotal)}) sudah dikurangi dari uang tercatat.",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.InkSubtle
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = inputMode == InputMode.TOTAL,
                            onClick = { inputMode = InputMode.TOTAL },
                            label = { Text("Total langsung") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UangmuColors.Ink,
                                selectedLabelColor = Color.White
                            )
                        )
                        FilterChip(
                            selected = inputMode == InputMode.BREAKDOWN,
                            onClick = { inputMode = InputMode.BREAKDOWN },
                            label = { Text("Rinci per dompet") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UangmuColors.Ink,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    if (inputMode == InputMode.TOTAL) {
                        OutlinedTextField(
                            value = totalExpr,
                            onValueChange = { totalExpr = it },
                            label = { Text("Saldo fisik sebenarnya (boleh rumus)") },
                            placeholder = { Text("mis. 1120k+85k+65k") },
                            singleLine = true,
                            isError = totalInvalid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (totalInvalid) {
                            Text(
                                text = "Rumus atau nominal tidak valid",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.EatingSavings,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        } else if (totalParsed != null && InlineMathEvaluator.isMathExpression(totalExpr)) {
                            Text(
                                text = "= ${IdrAndWib.formatIdr(totalParsed)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Healthy,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "Hanya alat bantu penjumlahan (bukan buku besar per rekening).",
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkSubtle
                        )
                        Spacer(Modifier.height(8.dp))
                        evaluatedRows.forEach { (row, parsed, invalid) ->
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
                                    placeholder = { Text("500k") },
                                    singleLine = true,
                                    isError = invalid,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                    modifier = Modifier.weight(1.2f)
                                )
                                if (walletRows.size > 1) {
                                    TextButton(onClick = { walletRows = walletRows.filterNot { it.id == row.id } }) {
                                        Text("×", fontSize = 18.sp, color = UangmuColors.InkMuted)
                                    }
                                }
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val id = nextRowId++
                                    walletRows = walletRows + WalletRowDraft(id, "", "")
                                }
                            ) {
                                Text("+ Tambah label")
                            }
                            if (hasAnyBreakdownValue && !breakdownInvalid) {
                                Text(
                                    text = "Total: ${IdrAndWib.formatIdr(breakdownSum)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (delta != null) {
                        Spacer(Modifier.height(14.dp))
                        val bg = when {
                            delta == 0L -> UangmuColors.HealthyBg
                            delta > 0L -> UangmuColors.PaydayBg
                            else -> UangmuColors.SmoothingBg
                        }
                        val fg = when {
                            delta == 0L -> UangmuColors.Healthy
                            delta > 0L -> UangmuColors.Payday
                            else -> UangmuColors.Smoothing
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(bg, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Text(
                                text = if (delta == 0L) "Saldo cocok sempurna" else "Selisih terdeteksi",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = fg
                            )
                            Text(
                                text = if (delta == 0L) "Rp 0" else IdrAndWib.formatIdr(delta, signed = true),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = fg
                            )
                        }
                    }

                    if (checkpoints.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        TextButton(onClick = { showHistory = !showHistory }) {
                            Text(
                                text = if (showHistory) "Sembunyikan riwayat rekonsiliasi" else "Lihat ${minOf(5, checkpoints.size)} riwayat terakhir",
                                color = UangmuColors.InkMuted,
                                fontSize = 12.sp
                            )
                        }
                        if (showHistory) {
                            checkpoints.take(5).forEach { cp ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${IdrAndWib.formatWibDateLabel(cp.reconciledDateKey)} · ${cp.resolutionKind.value}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = UangmuColors.InkMuted
                                    )
                                    Text(
                                        text = if (cp.delta == 0L) "Pas" else IdrAndWib.formatIdr(cp.delta, signed = true),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (cp.delta == 0L) UangmuColors.Healthy else UangmuColors.Ink
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = {
                            if (delta == 0L) {
                                resolutionKind = BalanceResolutionKind.ZERO_DRIFT
                            } else if (resolutionKind == BalanceResolutionKind.ZERO_DRIFT) {
                                resolutionKind = BalanceResolutionKind.DRIFT_ADJUSTMENT
                            }
                            step = 3
                        },
                        enabled = actualCash != null,
                        colors = ButtonDefaults.buttonColors(containerColor = UangmuColors.Ink, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Lanjut konfirmasi", fontWeight = FontWeight.Bold)
                    }
                    if (hasTriageItems) {
                        TextButton(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) {
                            Text("Kembali ke pemeriksaan sinyal", color = UangmuColors.InkMuted)
                        }
                    }
                }

                3 -> {
                    val safeActual = actualCash ?: expected.expectedPhysicalCash
                    val safeDelta = safeActual - expected.expectedPhysicalCash
                    Text(
                        text = if (safeDelta == 0L) {
                            "Saldo fisik cocok (${IdrAndWib.formatIdr(safeActual)}). Simpan penanda verifikasi?"
                        } else {
                            "Selisih ${IdrAndWib.formatIdr(safeDelta, signed = true)} (aktual ${IdrAndWib.formatIdr(safeActual)} vs ekspektasi ${IdrAndWib.formatIdr(expected.expectedPhysicalCash)})."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = UangmuColors.Ink
                    )

                    if (safeDelta != 0L) {
                        Spacer(Modifier.height(14.dp))
                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { resolutionKind = BalanceResolutionKind.DRIFT_ADJUSTMENT },
                            border = BorderStroke(
                                1.dp,
                                if (resolutionKind == BalanceResolutionKind.DRIFT_ADJUSTMENT) UangmuColors.Ink else UangmuColors.Border
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = resolutionKind == BalanceResolutionKind.DRIFT_ADJUSTMENT,
                                    onClick = { resolutionKind = BalanceResolutionKind.DRIFT_ADJUSTMENT }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Catat penyesuaian saldo hari ini",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Menambahkan entri forward-only hari ini tanpa mengubah riwayat masa lalu.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UangmuColors.InkMuted
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { resolutionKind = BalanceResolutionKind.SCOPE_CORRECTION },
                            border = BorderStroke(
                                1.dp,
                                if (resolutionKind == BalanceResolutionKind.SCOPE_CORRECTION) UangmuColors.Ink else UangmuColors.Border
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = resolutionKind == BalanceResolutionKind.SCOPE_CORRECTION,
                                    onClick = { resolutionKind = BalanceResolutionKind.SCOPE_CORRECTION }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Koreksi saldo awal / tambah akun",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Mengoreksi saldo dasar tanpa masuk total pengeluaran atau pemasukan.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UangmuColors.InkMuted
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Catatan (opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = {
                            val finalBreakdown = if (inputMode == InputMode.BREAKDOWN) {
                                evaluatedRows.mapNotNull { (row, parsed, _) ->
                                    val amt = parsed ?: 0L
                                    if (row.label.isNotBlank() || amt > 0L) {
                                        WalletBreakdownItem(row.label.trim().ifBlank { "Dompet" }, amt)
                                    } else null
                                }
                            } else emptyList()
                            val finalKind = if (safeDelta == 0L) BalanceResolutionKind.ZERO_DRIFT else resolutionKind
                            onSaveCheckpoint(
                                safeActual,
                                finalKind,
                                finalBreakdown,
                                noteText.trim().takeIf { it.isNotEmpty() }
                            )
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = UangmuColors.Ink, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Text(
                            text = if (safeDelta == 0L) "Simpan verifikasi" else "Simpan rekonsiliasi",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    TextButton(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth()) {
                        Text("Kembali ubah angka", color = UangmuColors.InkMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun FormulaRow(label: String, amount: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = UangmuColors.InkMuted)
        Text(text = IdrAndWib.formatIdr(amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}
