package app.uangmu.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import app.uangmu.android.domain.SpendingEntry
import app.uangmu.android.ui.theme.UangmuColors

private fun channelLabel(channel: EvidenceChannel): String = when (channel) {
    EvidenceChannel.ANDROID_NOTIFICATION -> "Notifikasi Android"
    EvidenceChannel.EMAIL -> "Email Struk"
    EvidenceChannel.MANUAL -> "Input Manual"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailSheet(
    entry: SpendingEntry,
    impact: EntryOverspendImpact?,
    onDismiss: () -> Unit,
    onToggleDispute: (entryId: String, nextStatus: EntryStatus) -> Unit,
    onSaveEdit: (entryId: String, amount: Long, merchant: String, note: String?) -> Unit,
    onUnmergeEvidence: (evidence: EntryEvidence) -> Unit,
    onDeleteEntry: (entryId: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Key UI state strictly on entry.id so background syncs never collapse dropdowns or exit edit mode
    var editing by remember(entry.id) { mutableStateOf(false) }
    var merchantText by remember(entry.id) { mutableStateOf(entry.merchant) }
    var amountDigits by remember(entry.id) { mutableStateOf(entry.amount.toString()) }
    var noteText by remember(entry.id) { mutableStateOf(entry.note.orEmpty()) }
    var expandedEvidenceId by remember(entry.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(entry.id) { mutableStateOf(false) }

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
                text = IdrAndWib.formatIdr(entry.amount),
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
                color = if (isDisputed) UangmuColors.InkSubtle else UangmuColors.Ink,
                textDecoration = if (isDisputed) TextDecoration.LineThrough else TextDecoration.None
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.merchant,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = UangmuColors.Ink
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(IdrAndWib.formatWibDateLabel(entry.occurredDateKey))
                    append(" · ")
                    append(IdrAndWib.formatWibTime(entry.occurredAt))
                    append(" WIB")
                    if (isDisputed) append(" · Diabaikan")
                    else if (impact != null && impact.dailyAllowanceHit > 0L)
                        append(" · Lewat batas -${IdrAndWib.formatIdr(impact.dailyAllowanceHit)}/hari")
                    else if (impact != null && impact.futureAllowanceHit > 0L)
                        append(" · Defisit -${IdrAndWib.formatIdr(impact.futureAllowanceHit)}")
                    else if (impact != null && impact.absorbedBySavings > 0L)
                        append(" · Diserap tabungan -${IdrAndWib.formatIdr(impact.absorbedBySavings)}")
                    else append(" · Dalam jatah harian")
                },
                style = MaterialTheme.typography.bodySmall,
                color = UangmuColors.InkMuted
            )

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
                            text = if (isDisputed) "Pulihkan" else "Bukan pengeluaran",
                            fontWeight = FontWeight.Bold
                        )
                    }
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
                    text = "Hapus pengeluaran permanen",
                    color = UangmuColors.EatingSavings,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus pengeluaran?") },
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
