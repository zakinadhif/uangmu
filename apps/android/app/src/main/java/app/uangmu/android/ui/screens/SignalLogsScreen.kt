package app.uangmu.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.ui.theme.UangmuColors

private fun outcomeColor(outcome: String): Color = when (outcome) {
    "expense" -> UangmuColors.Ink
    "transfer" -> UangmuColors.Payday
    "income" -> UangmuColors.Healthy
    "ignored" -> UangmuColors.InkSubtle
    else -> UangmuColors.Smoothing
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SignalLogsScreen(
    logs: List<HandlerSignalLog>,
    onBack: () -> Unit,
    onSimulate: (kind: String) -> Unit,
    onDeleteLog: (logId: String, deleteLinkedEntry: Boolean) -> Unit,
    onClearAllLogs: () -> Unit
) {
    var pendingDelete by remember { mutableStateOf<HandlerSignalLog?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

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
                        text = "Log Sinyal & Transfer",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    TextButton(
                        onClick = { confirmClearAll = true },
                        enabled = logs.isNotEmpty()
                    ) {
                        Text(
                            text = "Bersihkan",
                            color = if (logs.isNotEmpty()) UangmuColors.EatingSavings else UangmuColors.InkSubtle,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = UangmuColors.Background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
        ) {
            item(key = "simulator") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = UangmuColors.Surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Simulator Bank Jago (Uji Lokal)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Uji parser notifikasi, penggabungan email non-timing, dan klasifikasi pindah kantong.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = { onSimulate("qris_notif") }) {
                                Text("QRIS Notif (25rb)")
                            }
                            OutlinedButton(onClick = { onSimulate("qris_email") }) {
                                Text("QRIS Email (25rb)")
                            }
                            OutlinedButton(onClick = { onSimulate("pocket_move") }) {
                                Text("Pindah Kantong")
                            }
                            OutlinedButton(onClick = { onSimulate("incoming") }) {
                                Text("Uang Masuk")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (logs.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "Belum ada sinyal yang masuk.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = UangmuColors.InkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp)
                    )
                }
            } else {
                items(logs, key = { it.id }) { item ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.outcome.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.4.sp,
                                        color = outcomeColor(item.outcome)
                                    )
                                    Text(
                                        text = "${if (item.channel == EvidenceChannel.ANDROID_NOTIFICATION) "notif" else item.channel.value} · ${
                                            IdrAndWib.formatWibDateLabel(IdrAndWib.getWibDateKey(item.occurredAt))
                                        } ${IdrAndWib.formatWibTime(item.occurredAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = UangmuColors.InkSubtle
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = item.rawSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UangmuColors.Ink
                                )
                                if (item.amount != null) {
                                    Text(
                                        text = IdrAndWib.formatIdr(item.amount) +
                                            (item.merchant?.let { " · $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UangmuColors.InkMuted
                                    )
                                }
                                if (item.reason != null) {
                                    Text(
                                        text = item.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = UangmuColors.InkSubtle
                                    )
                                }
                            }
                            TextButton(onClick = { pendingDelete = item }) {
                                Text(
                                    text = "Hapus",
                                    color = UangmuColors.EatingSavings,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        HorizontalDivider(color = UangmuColors.Border)
                    }
                }
            }
        }
    }

    val target = pendingDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Hapus log sinyal?") },
            text = {
                Text(
                    if (target.linkedEntryId != null) {
                        "Log ini terhubung ke sebuah pengeluaran. Pengeluaran terkait juga akan dihapus dari daftar belanja dan hitungan harian."
                    } else {
                        "Log \"${target.rawSummary}\" akan dihapus dari riwayat handler."
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Batal")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteLog(target.id, target.linkedEntryId != null)
                    }
                ) {
                    Text("Hapus", color = UangmuColors.EatingSavings, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Bersihkan semua log?") },
            text = {
                Text("Semua riwayat log sinyal akan dihapus. Entri pengeluaran aktif di halaman utama tidak akan terhapus.")
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Batal")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        onClearAllLogs()
                    }
                ) {
                    Text("Bersihkan", color = UangmuColors.EatingSavings, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
