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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryOverspendImpact
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.InlineMathEvaluator
import app.uangmu.android.domain.PayableRecord
import app.uangmu.android.domain.ReceivableMatcher
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.ui.theme.UangmuColors

private fun channelLabel(channel: EvidenceChannel): String = when (channel) {
    EvidenceChannel.ANDROID_NOTIFICATION -> "Notifikasi Android"
    EvidenceChannel.EMAIL -> "Email Struk"
    EvidenceChannel.MANUAL -> "Input Manual"
}

private data class TalanganDraftRow(
    val id: Int,
    val name: String,
    val amountExpr: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryDetailSheet(
    entry: UangmuEntry,
    impact: EntryOverspendImpact?,
    isOpenRunwayMode: Boolean = false,
    receivables: List<ReceivableRecord> = emptyList(),
    activeReceivables: List<ReceivableRecord> = emptyList(),
    activePayables: List<PayableRecord> = emptyList(),
    mergeCandidates: List<UangmuEntry> = emptyList(),
    lateSignalAdjustmentEntry: UangmuEntry? = null,
    onDismiss: () -> Unit,
    onToggleDispute: (entryId: String, nextStatus: EntryStatus) -> Unit,
    onSaveEdit: (entryId: String, amount: Long, merchant: String, note: String?) -> Unit,
    onUnmergeEvidence: (evidence: EntryEvidence) -> Unit,
    onMergeEntries: (keepEntryId: String, absorbEntryId: String) -> Unit = { _, _ -> },
    onReduceReconciliationAdjustment: (adjustmentEntryId: String, amount: Long, sourceEntryId: String) -> Unit = { _, _, _ -> },
    onDeleteEntry: (entryId: String) -> Unit,
    onSaveTalangan: (entryId: String, whatLabel: String?, items: List<Pair<String, Long>>) -> Unit = { _, _, _ -> },
    onRepayReceivable: (receivableId: String, amount: Long) -> Unit = { _, _ -> },
    onForgiveReceivable: (receivableId: String) -> Unit = {},
    onReclassifyKind: (entryId: String, kind: TransactionKind) -> Unit = { _, _ -> },
    onSetIncomeDisposition: (entryId: String, disposition: IncomeDisposition) -> Unit = { _, _ -> },
    onLinkIncomeToReceivable: (incomeEntryId: String, receivableId: String, amount: Long) -> Unit = { _, _, _ -> },
    onMarkIncomeAsLoan: (entryId: String) -> Unit = {},
    onLinkExpenseToPayable: (expenseEntryId: String, payableId: String, amount: Long) -> Unit = { _, _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Key UI state strictly on entry.id so background syncs never collapse dropdowns or exit edit mode
    var editing by remember(entry.id) { mutableStateOf(false) }
    var merchantText by remember(entry.id) { mutableStateOf(entry.merchant) }
    var amountDigits by remember(entry.id) { mutableStateOf(entry.amount.toString()) }
    var noteText by remember(entry.id) { mutableStateOf(entry.note.orEmpty()) }
    var expandedEvidenceId by remember(entry.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(entry.id) { mutableStateOf(false) }
    var confirmMergeTarget by remember(entry.id) { mutableStateOf<UangmuEntry?>(null) }
    var splitOpen by remember(entry.id) { mutableStateOf(false) }
    var splitWhatText by remember(entry.id) { mutableStateOf(if (entry.needsContext) "" else entry.merchant) }
    var nextDraftRowId by remember(entry.id) { mutableStateOf(2) }
    var draftRows by remember(entry.id) {
        mutableStateOf(listOf(TalanganDraftRow(id = 1, name = "Teman 1", amountExpr = "")))
    }

    val isDisputed = entry.status == EntryStatus.DISPUTED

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
                Text(
                    text = "Detail & Bukti Sumber",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = UangmuColors.Ink
                )
                TextButton(onClick = onDismiss) {
                    Text("Tutup", color = UangmuColors.InkMuted)
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = if (entry.kind == TransactionKind.INCOME) "+${IdrAndWib.formatIdr(entry.amount)}" else IdrAndWib.formatIdr(entry.amount),
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
                color = when {
                    isDisputed -> UangmuColors.InkSubtle
                    entry.kind == TransactionKind.INCOME -> UangmuColors.Healthy
                    entry.kind == TransactionKind.TRANSFER -> UangmuColors.Payday
                    else -> UangmuColors.Ink
                },
                textDecoration = if (isDisputed) TextDecoration.LineThrough else TextDecoration.None
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.merchant,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = UangmuColors.Ink
            )
            if (!entry.sourcePocket.isNullOrBlank() || !entry.destinationPocket.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        val src = entry.sourcePocket
                        val dst = entry.destinationPocket
                        when {
                            !src.isNullOrBlank() && !dst.isNullOrBlank() -> append("$src → $dst")
                            !src.isNullOrBlank() -> append("Dari: $src")
                            !dst.isNullOrBlank() -> append("Ke: $dst")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = UangmuColors.InkMuted
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(IdrAndWib.formatWibDateLabel(entry.occurredDateKey))
                    append(" · ")
                    append(IdrAndWib.formatWibTime(entry.occurredAt))
                    append(" WIB")
                    if (isDisputed) append(" · Diabaikan")
                    else when (entry.kind) {
                        TransactionKind.EXPENSE -> {
                            when {
                                isOpenRunwayMode && impact != null && impact.overspendPortion > 0L ->
                                    append(" · Lewat target -${IdrAndWib.formatIdr(impact.overspendPortion)}")
                                impact != null && impact.dailyAllowanceHit > 0L ->
                                    append(" · Lewat batas -${IdrAndWib.formatIdr(impact.dailyAllowanceHit)}/hari")
                                impact != null && impact.futureAllowanceHit > 0L ->
                                    append(" · Defisit -${IdrAndWib.formatIdr(impact.futureAllowanceHit)}")
                                impact != null && impact.absorbedBySavings > 0L ->
                                    append(" · Diserap buffer -${IdrAndWib.formatIdr(impact.absorbedBySavings)}")
                                else -> append(" · Dalam jatah harian")
                            }
                            if (entry.debtRepaidTotal > 0L)
                                append(" · Bayar utang ${IdrAndWib.formatIdr(entry.debtRepaidTotal)}")
                        }
                        TransactionKind.INCOME -> {
                            when (entry.incomeDisposition) {
                                IncomeDisposition.CYCLE_TOPUP -> append(" · Tambah dana")
                                IncomeDisposition.RECEIVABLE_REPAYMENT -> append(" · Pelunasan talangan")
                                IncomeDisposition.LOAN_BORROWED -> append(" · Utang (pinjaman)")
                                IncomeDisposition.UNASSIGNED -> append(" · Perlu ditandai")
                            }
                        }
                        TransactionKind.TRANSFER -> append(" · Transfer (tidak dihitung pengeluaran)")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = UangmuColors.InkMuted
            )

            Spacer(Modifier.height(14.dp))
            Text(
                text = "JENIS TRANSAKSI",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = UangmuColors.InkMuted
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TransactionKind.EXPENSE to "Pengeluaran",
                    TransactionKind.INCOME to "Masuk",
                    TransactionKind.TRANSFER to "Transfer"
                ).forEach { (k, label) ->
                    FilterChip(
                        selected = entry.kind == k,
                        onClick = { if (entry.kind != k) onReclassifyKind(entry.id, k) },
                        label = { Text(label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (lateSignalAdjustmentEntry != null) {
                Spacer(Modifier.height(12.dp))
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, UangmuColors.Smoothing)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UangmuColors.SmoothingBg)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Sudah masuk penyesuaian saldo?",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = UangmuColors.Smoothing
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Transaksi ini terjadi sebelum rekonsiliasi terakhir (penyesuaian ${IdrAndWib.formatIdr(lateSignalAdjustmentEntry.amount)}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.Ink
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                onReduceReconciliationAdjustment(
                                    lateSignalAdjustmentEntry.id,
                                    entry.amount,
                                    entry.id
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Kurangi penyesuaian saldo", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (entry.needsContext && !editing) {
                Spacer(Modifier.height(10.dp))
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            merchantText = ""
                            amountDigits = entry.amount.toString()
                            noteText = entry.note.orEmpty()
                            editing = true
                        },
                    border = BorderStroke(1.dp, UangmuColors.BorderStrong)
                ) {
                    Text(
                        text = "Via ${entry.paymentRail ?: entry.merchant} · tambah keterangan?",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = UangmuColors.InkMuted,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = UangmuColors.Border)
            Spacer(Modifier.height(14.dp))

            if (editing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(UangmuColors.Surface, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    OutlinedTextField(
                        value = amountDigits,
                        onValueChange = { amountDigits = it.filter(Char::isDigit) },
                        label = { Text("Nominal (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = merchantText,
                        onValueChange = { merchantText = it },
                        label = { Text("Keterangan / Merchant") },
                        placeholder = { Text("Untuk apa? (mis. GoFood, parkir)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Catatan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { editing = false },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Batal")
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = {
                                val parsed = amountDigits.toLongOrNull() ?: 0L
                                if (parsed > 0L && merchantText.isNotBlank()) {
                                    onSaveEdit(
                                        entry.id,
                                        parsed,
                                        merchantText.trim(),
                                        noteText.trim().takeIf { it.isNotEmpty() }
                                    )
                                    editing = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UangmuColors.Ink,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Simpan")
                        }
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            merchantText = entry.merchant
                            amountDigits = entry.amount.toString()
                            noteText = entry.note.orEmpty()
                            editing = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit")
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = {
                            onToggleDispute(
                                entry.id,
                                if (isDisputed) EntryStatus.ACTIVE else EntryStatus.DISPUTED
                            )
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDisputed) UangmuColors.HealthyBg else UangmuColors.EatingSavingsBg,
                            contentColor = if (isDisputed) UangmuColors.Healthy else UangmuColors.EatingSavings
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isDisputed) "Pulihkan" else "Abaikan",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (entry.kind == TransactionKind.INCOME) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "PENGARUH UANG MASUK",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = UangmuColors.InkMuted
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = entry.incomeDisposition == IncomeDisposition.CYCLE_TOPUP,
                        onClick = { onSetIncomeDisposition(entry.id, IncomeDisposition.CYCLE_TOPUP) },
                        label = { Text("Tambah dana", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = entry.incomeDisposition == IncomeDisposition.LOAN_BORROWED,
                        onClick = { onMarkIncomeAsLoan(entry.id) },
                        label = { Text("Utang (pinjaman)", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = entry.incomeDisposition == IncomeDisposition.UNASSIGNED,
                        onClick = { onSetIncomeDisposition(entry.id, IncomeDisposition.UNASSIGNED) },
                        label = { Text("Belum ditandai", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.SurfaceHigh,
                            selectedLabelColor = UangmuColors.Ink
                        )
                    )
                }
                if (entry.settledOutTotal > 0L) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Ditautkan ke pelunasan: ${IdrAndWib.formatIdr(entry.settledOutTotal)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = UangmuColors.Healthy
                    )
                }
                val remUnlinked = entry.remainingUnlinkedIncome
                if (remUnlinked > 0L && activeReceivables.isNotEmpty() && !isDisputed) {
                    val matchedCandidates = ReceivableMatcher.findCandidates(remUnlinked, activeReceivables)
                    val orderedReceivables = if (matchedCandidates.isNotEmpty()) {
                        matchedCandidates.map { it.receivable to it.divisorHint } +
                            activeReceivables.filter { r -> matchedCandidates.none { it.receivable.id == r.id } }.map { it to null }
                    } else {
                        activeReceivables.map { it to null }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Tautkan ke talangan aktif:",
                        style = MaterialTheme.typography.labelSmall,
                        color = UangmuColors.InkMuted
                    )
                    Spacer(Modifier.height(6.dp))
                    orderedReceivables.forEach { (r, divisorHint) ->
                        val applyAmount = minOf(remUnlinked, r.remainingAmount)
                        val divSuffix = divisorHint?.let { " · 1/$it" } ?: ""
                        OutlinedButton(
                            onClick = { onLinkIncomeToReceivable(entry.id, r.id, applyAmount) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${r.counterparty} (${IdrAndWib.formatIdr(r.remainingAmount)}$divSuffix)")
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            if (entry.kind == TransactionKind.EXPENSE) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = "BAGI TAGIHAN / TALANGAN",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = UangmuColors.InkMuted
            )
            Spacer(Modifier.height(8.dp))

            val linkedActive = receivables.filter { it.status == ReceivableStatus.ACTIVE }
            if (linkedActive.isNotEmpty() && !splitOpen) {
                linkedActive.forEach { r ->
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, UangmuColors.Border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = r.counterparty,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UangmuColors.Ink
                                )
                                Text(
                                    text = "Sisa ${IdrAndWib.formatIdr(r.remainingAmount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UangmuColors.InkMuted
                                )
                            }
                            TextButton(onClick = { onRepayReceivable(r.id, r.remainingAmount) }) {
                                Text("Lunas", fontWeight = FontWeight.Bold, color = UangmuColors.Healthy)
                            }
                            TextButton(onClick = { onForgiveReceivable(r.id) }) {
                                Text("Ikhlaskan", color = UangmuColors.InkMuted)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }

            if (splitOpen) {
                val evaluatedRows = draftRows.map { row ->
                    val raw = row.amountExpr.trim()
                    val parsed = if (raw.isEmpty()) null else InlineMathEvaluator.evaluatePositiveIdr(raw)
                    val invalid = raw.isNotEmpty() && parsed == null
                    val isExpr = raw.isNotEmpty() && InlineMathEvaluator.isMathExpression(raw)
                    Triple(row, parsed, invalid to isExpr)
                }
                val hasInvalidRow = evaluatedRows.any { it.third.first }
                val validItems = evaluatedRows.mapNotNull { (row, parsed, _) ->
                    parsed?.let { row.name.trim().ifBlank { "Teman" } to it }
                }
                val talanganTotal = validItems.sumOf { it.second }
                val myShare = entry.amount - talanganTotal
                val canSave = validItems.isNotEmpty() && !hasInvalidRow && myShare >= 0L

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(UangmuColors.Surface, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    if (entry.needsContext) {
                        OutlinedTextField(
                            value = splitWhatText,
                            onValueChange = { splitWhatText = it },
                            label = { Text("Untuk apa? (opsional)") },
                            placeholder = { Text("mis. GoFood bareng") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(
                        text = "Isi nominal tiap teman. Bisa langsung hitung rumus, mis. 22000+2500, 18k+8k/4, atau (15000+2000)*2.",
                        style = MaterialTheme.typography.labelSmall,
                        color = UangmuColors.InkMuted
                    )
                    Spacer(Modifier.height(10.dp))

                    evaluatedRows.forEachIndexed { idx, (row, parsed, flags) ->
                        val (invalid, isExpr) = flags
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = row.name,
                                onValueChange = { updated ->
                                    draftRows = draftRows.map {
                                        if (it.id == row.id) it.copy(name = updated) else it
                                    }
                                },
                                label = { Text("Nama") },
                                placeholder = { Text("Teman ${idx + 1}") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = row.amountExpr,
                                onValueChange = { updated ->
                                    draftRows = draftRows.map {
                                        if (it.id == row.id) it.copy(amountExpr = updated) else it
                                    }
                                },
                                label = { Text("Nominal / rumus") },
                                placeholder = { Text("22000+2500") },
                                singleLine = true,
                                isError = invalid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                modifier = Modifier.weight(1.35f)
                            )
                            if (draftRows.size > 1) {
                                TextButton(
                                    onClick = {
                                        draftRows = draftRows.filterNot { it.id == row.id }
                                    }
                                ) {
                                    Text("×", fontSize = 18.sp, color = UangmuColors.InkMuted)
                                }
                            }
                        }
                        if (invalid) {
                            Text(
                                text = "Rumus atau nominal tidak valid",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.EatingSavings,
                                modifier = Modifier.padding(top = 2.dp, start = 4.dp)
                            )
                        } else if (parsed != null && isExpr) {
                            Text(
                                text = "= ${IdrAndWib.formatIdr(parsed)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Healthy,
                                modifier = Modifier.padding(top = 2.dp, start = 4.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val id = nextDraftRowId
                                nextDraftRowId = id + 1
                                draftRows = draftRows + TalanganDraftRow(
                                    id = id,
                                    name = "Teman ${draftRows.size + 1}",
                                    amountExpr = ""
                                )
                            }
                        ) {
                            Text("+ Tambah teman")
                        }
                        TextButton(
                            onClick = {
                                val (_, friendShares) = ReceivableMatcher.computeEqualSplit(
                                    entry.amount,
                                    draftRows.size + 1
                                )
                                draftRows = draftRows.mapIndexed { idx, row ->
                                    row.copy(amountExpr = friendShares[idx].toString())
                                }
                            }
                        ) {
                            Text("Bagi rata", fontWeight = FontWeight.SemiBold, color = UangmuColors.Ink)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (myShare >= 0L) {
                            "Bagian saya: ${IdrAndWib.formatIdr(myShare)} · Talangan: ${IdrAndWib.formatIdr(talanganTotal)}"
                        } else {
                            "Total talangan melebihi transaksi sebesar ${IdrAndWib.formatIdr(-myShare)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (myShare >= 0L) UangmuColors.InkMuted else UangmuColors.EatingSavings
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { splitOpen = false }, modifier = Modifier.weight(1f)) {
                            Text("Batal")
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            enabled = canSave,
                            onClick = {
                                val whatPatch = splitWhatText.trim().takeIf {
                                    it.isNotEmpty() && (entry.needsContext || it != entry.merchant)
                                }
                                onSaveTalangan(entry.id, whatPatch, validItems)
                                splitOpen = false
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UangmuColors.Ink,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Simpan talangan")
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        if (linkedActive.isNotEmpty()) {
                            draftRows = linkedActive.mapIndexed { idx, r ->
                                TalanganDraftRow(
                                    id = idx + 1,
                                    name = r.counterparty,
                                    amountExpr = r.amountTotal.toString()
                                )
                            }
                            nextDraftRowId = linkedActive.size + 1
                        } else {
                            draftRows = listOf(TalanganDraftRow(id = 1, name = "Teman 1", amountExpr = ""))
                            nextDraftRowId = 2
                        }
                        splitWhatText = if (entry.needsContext) "" else entry.merchant
                        splitOpen = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (linkedActive.isEmpty()) "Nalangin / bagi tagihan?" else "Atur ulang talangan")
                }
            }

            if (entry.debtRepaidTotal > 0L) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Ditautkan bayar utang: ${IdrAndWib.formatIdr(entry.debtRepaidTotal)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = UangmuColors.Healthy
                )
            }
            val remDebtPay = entry.remainingUnlinkedDebtPayment
            if (!isDisputed && remDebtPay > 0L && activePayables.isNotEmpty()) {
                val orderedPayables = activePayables.sortedWith(
                    compareByDescending<PayableRecord> { it.remainingAmount == remDebtPay }
                        .thenBy { it.createdAt }
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "BAYAR UTANG",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = UangmuColors.InkMuted
                )
                Spacer(Modifier.height(8.dp))
                orderedPayables.forEach { p ->
                    val applyAmount = minOf(remDebtPay, p.remainingAmount)
                    OutlinedButton(
                        onClick = { onLinkExpenseToPayable(entry.id, p.id, applyAmount) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Bayar utang ${p.counterparty} (${IdrAndWib.formatIdr(p.remainingAmount)})")
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            }

            if (mergeCandidates.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "GABUNGKAN DUPLIKAT?",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = UangmuColors.InkMuted
                )
                Spacer(Modifier.height(8.dp))
                mergeCandidates.forEach { candidate ->
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, UangmuColors.Border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.merchant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${IdrAndWib.formatIdr(candidate.amount)} · ${IdrAndWib.formatWibTime(candidate.occurredAt)} WIB · ${candidate.handlerId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UangmuColors.InkSubtle
                                )
                            }
                            TextButton(onClick = { confirmMergeTarget = candidate }) {
                                Text("Gabungkan", fontWeight = FontWeight.Bold, color = UangmuColors.Ink)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "BUKTI TERLAMPIR (${entry.evidences.size})",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = UangmuColors.InkMuted
            )
            Spacer(Modifier.height(8.dp))

            entry.evidences.forEach { ev ->
                val expanded = expandedEvidenceId == ev.id
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, UangmuColors.Border)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedEvidenceId = if (expanded) null else ev.id
                                }
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = channelLabel(ev.channel),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.Ink
                                )
                                if (!ev.archetypeId.isNullOrBlank()) {
                                    Text(
                                        text = ev.archetypeId,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = UangmuColors.InkSubtle
                                    )
                                }
                                Text(
                                    text = ev.rawSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UangmuColors.InkMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (expanded) "−" else "+",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.InkMuted
                            )
                        }

                        if (expanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(UangmuColors.Surface)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = ev.rawPayload,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = UangmuColors.InkMuted
                                )
                                if (entry.evidences.size > 1) {
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { onUnmergeEvidence(ev) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Pisahkan menjadi entri tersendiri")
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Hapus transaksi permanen",
                    color = UangmuColors.EatingSavings,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    val mergeTarget = confirmMergeTarget
    if (mergeTarget != null) {
        AlertDialog(
            onDismissRequest = { confirmMergeTarget = null },
            title = { Text("Gabungkan transaksi?") },
            text = {
                Text("Semua bukti dari \"${mergeTarget.merchant}\" (${IdrAndWib.formatIdr(mergeTarget.amount)}) akan digabungkan ke \"${entry.merchant}\".")
            },
            dismissButton = {
                TextButton(onClick = { confirmMergeTarget = null }) { Text("Batal") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmMergeTarget = null
                        onMergeEntries(entry.id, mergeTarget.id)
                    }
                ) {
                    Text("Gabungkan", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus transaksi?") },
            text = {
                Text("${entry.merchant} (${IdrAndWib.formatIdr(entry.amount)}) akan dihapus permanen beserta bukti terlampirnya.")
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Batal")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteEntry(entry.id)
                        onDismiss()
                    }
                ) {
                    Text("Hapus", color = UangmuColors.EatingSavings, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
