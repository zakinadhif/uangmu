package app.uangmu.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import app.uangmu.android.domain.PayableOrigin
import app.uangmu.android.domain.PayableRecord
import app.uangmu.android.domain.PayableStatus
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.ui.theme.UangmuColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReceivablesSheet(
    receivables: List<ReceivableRecord>,
    entriesById: Map<String, UangmuEntry>,
    onDismiss: () -> Unit,
    onRepay: (receivableId: String, amount: Long) -> Unit,
    onForgive: (receivableId: String) -> Unit,
    onDelete: (receivableId: String) -> Unit,
    payables: List<PayableRecord> = emptyList(),
    initialTab: Int = 0,
    onAddPayable: (counterparty: String, amount: Long, origin: PayableOrigin, note: String?) -> Unit = { _, _, _, _ -> },
    onRepayPayable: (payableId: String, amount: Long) -> Unit = { _, _ -> },
    onDeletePayable: (payableId: String) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableIntStateOf(initialTab) }

    // Receivable dialog state
    var partialTarget by remember { mutableStateOf<ReceivableRecord?>(null) }
    var partialDigits by remember { mutableStateOf("") }
    var forgiveTarget by remember { mutableStateOf<ReceivableRecord?>(null) }

    // Payable form & dialog state
    var addPayableOpen by remember { mutableStateOf(false) }
    var payableName by remember { mutableStateOf("") }
    var payableAmountExpr by remember { mutableStateOf("") }
    var payableOrigin by remember { mutableStateOf(PayableOrigin.DITALANGIN) }
    var payableNote by remember { mutableStateOf("") }
    var partialPayableTarget by remember { mutableStateOf<PayableRecord?>(null) }
    var partialPayableDigits by remember { mutableStateOf("") }

    val activeReceivables = receivables.filter { it.status == ReceivableStatus.ACTIVE }
    val closedReceivables = receivables.filter { it.status != ReceivableStatus.ACTIVE }
    val activeReceivablesTotal = activeReceivables.sumOf { it.remainingAmount }

    val activePayables = payables.filter { it.status == PayableStatus.ACTIVE }
    val closedPayables = payables.filter { it.status == PayableStatus.SETTLED }
    val activePayablesTotal = activePayables.sumOf { it.remainingAmount }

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
                    text = "Piutang & Utang",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = UangmuColors.Ink
                )
                TextButton(onClick = onDismiss) {
                    Text("Tutup", color = UangmuColors.InkMuted)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = {
                        Text(if (activeReceivables.isNotEmpty()) "Piutang (${activeReceivables.size})" else "Piutang")
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UangmuColors.Ink,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = {
                        Text(if (activePayables.isNotEmpty()) "Utang (${activePayables.size})" else "Utang")
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UangmuColors.Ink,
                        selectedLabelColor = Color.White
                    )
                )
            }

            if (activeTab == 0) {
                Text(
                    text = IdrAndWib.formatIdr(activeReceivablesTotal),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = UangmuColors.Ink
                )
                Text(
                    text = if (activeReceivables.isEmpty()) "Tidak ada talangan aktif." else "${activeReceivables.size} talangan belum lunas",
                    style = MaterialTheme.typography.bodySmall,
                    color = UangmuColors.InkMuted
                )

                if (activeReceivables.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "AKTIF",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = UangmuColors.InkSubtle
                    )
                    Spacer(Modifier.height(8.dp))

                    activeReceivables.forEach { r ->
                        val linkedEntry = entriesById[r.entryId]
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, UangmuColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = r.counterparty,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = UangmuColors.Ink
                                        )
                                        if (linkedEntry != null) {
                                            Text(
                                                text = "${linkedEntry.merchant} · ${IdrAndWib.formatWibDateLabel(linkedEntry.occurredDateKey)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = UangmuColors.InkSubtle
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = IdrAndWib.formatIdr(r.remainingAmount),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = UangmuColors.Ink
                                        )
                                        if (r.amountSettled > 0L) {
                                            Text(
                                                text = "dari ${IdrAndWib.formatIdr(r.amountTotal)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = UangmuColors.InkSubtle
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onRepay(r.id, r.remainingAmount) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = UangmuColors.Ink,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Lunas", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            partialTarget = r
                                            partialDigits = ""
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Sebagian")
                                    }
                                    TextButton(onClick = { forgiveTarget = r }) {
                                        Text(
                                            text = "Ikhlaskan",
                                            color = UangmuColors.InkMuted,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }

                if (closedReceivables.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = UangmuColors.Border)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "RIWAYAT (${closedReceivables.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = UangmuColors.InkSubtle
                    )
                    Spacer(Modifier.height(8.dp))

                    closedReceivables.take(15).forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(UangmuColors.Surface, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = r.counterparty,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UangmuColors.InkMuted
                                )
                                Text(
                                    text = if (r.status == ReceivableStatus.FORGIVEN) "Diikhlaskan (Berbagi)" else "Lunas",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (r.status == ReceivableStatus.SETTLED) UangmuColors.Healthy else UangmuColors.InkSubtle
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = IdrAndWib.formatIdr(r.amountTotal),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.InkMuted
                            )
                            TextButton(onClick = { onDelete(r.id) }) {
                                Text("Hapus", color = UangmuColors.EatingSavings, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            } else {
                Text(
                    text = IdrAndWib.formatIdr(activePayablesTotal),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = UangmuColors.Ink
                )
                Text(
                    text = if (activePayables.isEmpty()) "Tidak ada utang aktif." else "${activePayables.size} utang belum lunas",
                    style = MaterialTheme.typography.bodySmall,
                    color = UangmuColors.InkMuted
                )

                Spacer(Modifier.height(14.dp))

                if (addPayableOpen) {
                    val rawExpr = payableAmountExpr.trim()
                    val parsedAmt = if (rawExpr.isEmpty()) null else InlineMathEvaluator.evaluatePositiveIdr(rawExpr)
                    val invalidExpr = rawExpr.isNotEmpty() && parsedAmt == null
                    val isMathExpr = rawExpr.isNotEmpty() && InlineMathEvaluator.isMathExpression(rawExpr)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UangmuColors.Surface, RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    ) {
                        OutlinedTextField(
                            value = payableName,
                            onValueChange = { payableName = it },
                            label = { Text("Nama pemberi / PayLater") },
                            placeholder = { Text("mis. Budi, GoPay Later") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = payableAmountExpr,
                            onValueChange = { payableAmountExpr = it },
                            label = { Text("Nominal / rumus") },
                            placeholder = { Text("mis. 50000 atau 25k+15k") },
                            singleLine = true,
                            isError = invalidExpr,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (invalidExpr) {
                            Text(
                                text = "Rumus atau nominal tidak valid",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.EatingSavings,
                                modifier = Modifier.padding(top = 2.dp, start = 4.dp)
                            )
                        } else if (parsedAmt != null && isMathExpr) {
                            Text(
                                text = "= ${IdrAndWib.formatIdr(parsedAmt)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Healthy,
                                modifier = Modifier.padding(top = 2.dp, start = 4.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = payableOrigin == PayableOrigin.DITALANGIN,
                                onClick = { payableOrigin = PayableOrigin.DITALANGIN },
                                label = { Text("Ditalangin / PayLater", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = UangmuColors.Ink,
                                    selectedLabelColor = Color.White
                                )
                            )
                            FilterChip(
                                selected = payableOrigin == PayableOrigin.CASH_LOAN,
                                onClick = { payableOrigin = PayableOrigin.CASH_LOAN },
                                label = { Text("Pinjaman tunai", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = UangmuColors.Ink,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (payableOrigin == PayableOrigin.DITALANGIN) {
                                "Dihitung sebagai pengeluaran hari ini; saat dilunasi nanti tidak dihitung ganda."
                            } else {
                                "Uang pinjaman tidak menambah dana belanja atau kelebihan; pelunasan tidak dihitung pengeluaran."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = payableNote,
                            onValueChange = { payableNote = it },
                            label = { Text("Catatan (opsional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { addPayableOpen = false },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Batal")
                            }
                            Spacer(Modifier.width(10.dp))
                            Button(
                                enabled = parsedAmt != null && parsedAmt > 0L,
                                onClick = {
                                    val amt = parsedAmt ?: return@Button
                                    val fallback = if (payableOrigin == PayableOrigin.DITALANGIN) "Talangan / PayLater" else "Pinjaman"
                                    onAddPayable(
                                        payableName.trim().ifBlank { fallback },
                                        amt,
                                        payableOrigin,
                                        payableNote.trim().takeIf { it.isNotEmpty() }
                                    )
                                    payableName = ""
                                    payableAmountExpr = ""
                                    payableNote = ""
                                    payableOrigin = PayableOrigin.DITALANGIN
                                    addPayableOpen = false
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = UangmuColors.Ink,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Simpan utang", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { addPayableOpen = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Catat utang", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (activePayables.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "AKTIF",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = UangmuColors.InkSubtle
                    )
                    Spacer(Modifier.height(8.dp))

                    activePayables.forEach { p ->
                        val linkedEntry = p.entryId?.let { entriesById[it] }
                        val originLabel = if (p.origin == PayableOrigin.DITALANGIN) "Ditalangin" else "Pinjaman tunai"
                        val subtitle = buildString {
                            append(originLabel)
                            append(" · ")
                            append(IdrAndWib.formatWibDateLabel(p.occurredDateKey))
                            if (!p.note.isNullOrBlank()) {
                                append(" · ${p.note}")
                            } else if (linkedEntry != null) {
                                append(" · ${linkedEntry.merchant}")
                            }
                        }
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, UangmuColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = p.counterparty,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = UangmuColors.Ink
                                        )
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = IdrAndWib.formatIdr(p.remainingAmount),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = UangmuColors.Ink
                                        )
                                        if (p.amountSettled > 0L) {
                                            Text(
                                                text = "dari ${IdrAndWib.formatIdr(p.amountTotal)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = UangmuColors.InkSubtle
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onRepayPayable(p.id, p.remainingAmount) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = UangmuColors.Ink,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Lunas", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            partialPayableTarget = p
                                            partialPayableDigits = ""
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Sebagian")
                                    }
                                    TextButton(onClick = { onDeletePayable(p.id) }) {
                                        Text(
                                            text = "Hapus",
                                            color = UangmuColors.EatingSavings,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }

                if (closedPayables.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = UangmuColors.Border)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "RIWAYAT (${closedPayables.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = UangmuColors.InkSubtle
                    )
                    Spacer(Modifier.height(8.dp))

                    closedPayables.take(15).forEach { p ->
                        val originLabel = if (p.origin == PayableOrigin.DITALANGIN) "Ditalangin" else "Pinjaman tunai"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(UangmuColors.Surface, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = p.counterparty,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UangmuColors.InkMuted
                                )
                                Text(
                                    text = "Lunas · $originLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UangmuColors.Healthy
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = IdrAndWib.formatIdr(p.amountTotal),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.InkMuted
                            )
                            TextButton(onClick = { onDeletePayable(p.id) }) {
                                Text("Hapus", color = UangmuColors.EatingSavings, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }

    val pTarget = partialTarget
    if (pTarget != null) {
        AlertDialog(
            onDismissRequest = { partialTarget = null },
            title = { Text("Bayar sebagian · ${pTarget.counterparty}") },
            text = {
                Column {
                    Text(
                        text = "Sisa talangan: ${IdrAndWib.formatIdr(pTarget.remainingAmount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = UangmuColors.InkMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = partialDigits,
                        onValueChange = { partialDigits = it.filter(Char::isDigit) },
                        label = { Text("Nominal dibayar (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { partialTarget = null }) { Text("Batal") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val amt = partialDigits.toLongOrNull() ?: 0L
                        if (amt > 0L) {
                            onRepay(pTarget.id, amt)
                            partialTarget = null
                        }
                    }
                ) {
                    Text("Simpan", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val ppTarget = partialPayableTarget
    if (ppTarget != null) {
        AlertDialog(
            onDismissRequest = { partialPayableTarget = null },
            title = { Text("Bayar utang sebagian · ${ppTarget.counterparty}") },
            text = {
                Column {
                    Text(
                        text = "Sisa utang: ${IdrAndWib.formatIdr(ppTarget.remainingAmount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = UangmuColors.InkMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = partialPayableDigits,
                        onValueChange = { partialPayableDigits = it.filter(Char::isDigit) },
                        label = { Text("Nominal dibayar (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { partialPayableTarget = null }) { Text("Batal") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val amt = partialPayableDigits.toLongOrNull() ?: 0L
                        if (amt > 0L) {
                            onRepayPayable(ppTarget.id, amt)
                            partialPayableTarget = null
                        }
                    }
                ) {
                    Text("Simpan", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val fTarget = forgiveTarget
    if (fTarget != null) {
        AlertDialog(
            onDismissRequest = { forgiveTarget = null },
            title = { Text("Ikhlaskan talangan?") },
            text = {
                Text(
                    "Sisa ${IdrAndWib.formatIdr(fTarget.remainingAmount)} dari ${fTarget.counterparty} akan ditandai sebagai diikhlaskan (Berbagi / QS. Al-Baqarah 2:280) dan tidak lagi dihitung sebagai piutang."
                )
            },
            dismissButton = {
                TextButton(onClick = { forgiveTarget = null }) { Text("Batal") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onForgive(fTarget.id)
                        forgiveTarget = null
                    }
                ) {
                    Text("Ikhlaskan", color = UangmuColors.Ink, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
