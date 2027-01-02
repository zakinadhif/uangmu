package app.uangmu.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.ui.theme.UangmuColors

private val QUICK_AMOUNTS = listOf(15_000L, 25_000L, 50_000L, 100_000L)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualEntrySheet(
    onDismiss: () -> Unit,
    onSave: (
        kind: TransactionKind,
        amount: Long,
        merchant: String,
        note: String?,
        incomeDisposition: IncomeDisposition
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var kind by remember { mutableStateOf(TransactionKind.EXPENSE) }
    var incomeDisposition by remember { mutableStateOf(IncomeDisposition.CYCLE_TOPUP) }
    var amountDigits by remember { mutableStateOf("") }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val amountValue = amountDigits.toLongOrNull() ?: 0L

    val titleText = when (kind) {
        TransactionKind.EXPENSE -> "Catat Pengeluaran Manual"
        TransactionKind.INCOME -> "Catat Uang Masuk"
        TransactionKind.TRANSFER -> "Catat Transfer"
    }
    val placeholderText = when (kind) {
        TransactionKind.EXPENSE -> "mis. Warteg, Parkir, Kopi"
        TransactionKind.INCOME -> "mis. Gaji, Bonus, Kiriman"
        TransactionKind.TRANSFER -> "mis. Kantong Utama → GoPay"
    }
    val fallbackLabel = when (kind) {
        TransactionKind.EXPENSE -> "Pengeluaran Tunai"
        TransactionKind.INCOME -> "Uang Masuk Manual"
        TransactionKind.TRANSFER -> "Transfer / Pindah Saldo"
    }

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
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = UangmuColors.Ink
                )
                TextButton(onClick = onDismiss) {
                    Text("Tutup", color = UangmuColors.InkMuted)
                }
            }

            Spacer(Modifier.height(10.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf(
                    TransactionKind.EXPENSE to "Pengeluaran",
                    TransactionKind.INCOME to "Masuk",
                    TransactionKind.TRANSFER to "Transfer"
                )
                options.forEach { (optionKind, label) ->
                    FilterChip(
                        selected = kind == optionKind,
                        onClick = { kind = optionKind },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.Ink,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (kind == TransactionKind.INCOME) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = incomeDisposition == IncomeDisposition.CYCLE_TOPUP,
                        onClick = { incomeDisposition = IncomeDisposition.CYCLE_TOPUP },
                        label = { Text("Tambah dana siklus") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.SurfaceHigh,
                            selectedLabelColor = UangmuColors.Ink
                        )
                    )
                    FilterChip(
                        selected = incomeDisposition == IncomeDisposition.UNASSIGNED,
                        onClick = { incomeDisposition = IncomeDisposition.UNASSIGNED },
                        label = { Text("Catat saja") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UangmuColors.SurfaceHigh,
                            selectedLabelColor = UangmuColors.Ink
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = amountDigits,
                onValueChange = { amountDigits = it.filter(Char::isDigit) },
                label = { Text("Nominal (Rp)") },
                prefix = { Text("Rp ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QUICK_AMOUNTS.forEach { preset ->
                    AssistChip(
                        onClick = { amountDigits = (amountValue + preset).toString() },
                        label = {
                            Text(
                                text = "+${IdrAndWib.formatIdr(preset, compact = true)}",
                                color = UangmuColors.Ink
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it },
                label = { Text("Keterangan / Sumber") },
                placeholder = { Text(placeholderText) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Catatan (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    if (amountValue > 0L) {
                        onSave(
                            kind,
                            amountValue,
                            merchant.trim().ifBlank { fallbackLabel },
                            note.trim().takeIf { it.isNotEmpty() },
                            if (kind == TransactionKind.INCOME) incomeDisposition else IncomeDisposition.UNASSIGNED
                        )
                        onDismiss()
                    }
                },
                enabled = amountValue > 0L,
                colors = ButtonDefaults.buttonColors(
                    containerColor = UangmuColors.Ink,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = if (amountValue > 0L) "Catat ${IdrAndWib.formatIdr(amountValue)}" else "Catat",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
