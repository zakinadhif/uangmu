package app.uangmu.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.SpendingEntry
import app.uangmu.android.ui.theme.UangmuColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceivablesSheet(
    receivables: List<ReceivableRecord>,
    entriesById: Map<String, SpendingEntry>,
    onDismiss: () -> Unit,
    onRepay: (receivableId: String, amount: Long) -> Unit,
    onForgive: (receivableId: String) -> Unit,
    onDelete: (receivableId: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var partialTarget by remember { mutableStateOf<ReceivableRecord?>(null) }
    var partialDigits by remember { mutableStateOf("") }
    var forgiveTarget by remember { mutableStateOf<ReceivableRecord?>(null) }

    val active = receivables.filter { it.status == ReceivableStatus.ACTIVE }
    val closed = receivables.filter { it.status != ReceivableStatus.ACTIVE }
    val activeTotal = active.sumOf { it.remainingAmount }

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
                    text = "Piutang & Talangan",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = UangmuColors.Ink
                )
                TextButton(onClick = onDismiss) {
                    Text("Tutup", color = UangmuColors.InkMuted)
                }
            }

            Text(
                text = IdrAndWib.formatIdr(activeTotal),
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
                color = UangmuColors.Ink
            )
            Text(
                text = if (active.isEmpty()) "Tidak ada talangan aktif." else "${active.size} talangan belum lunas",
                style = MaterialTheme.typography.bodySmall,
                color = UangmuColors.InkMuted
            )

            if (active.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "AKTIF",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = UangmuColors.InkSubtle
                )
                Spacer(Modifier.height(8.dp))

                active.forEach { r ->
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

            if (closed.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = UangmuColors.Border)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "RIWAYAT (${closed.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = UangmuColors.InkSubtle
                )
                Spacer(Modifier.height(8.dp))

                closed.take(15).forEach { r ->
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
