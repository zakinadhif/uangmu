package app.uangmu.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwaySnapshot
import app.uangmu.android.domain.SpendingEntry
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.ui.theme.UangmuColors
import app.uangmu.android.ui.theme.getHealthAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    snapshot: RunwaySnapshot,
    entries: List<SpendingEntry>,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManualSpend: () -> Unit,
    onSelectEntry: (SpendingEntry) -> Unit,
    onStartNewCycle: () -> Unit
) {
    val accent = getHealthAccent(snapshot.health)
    val expenseEntries = entries.filter { it.kind == TransactionKind.EXPENSE }
    val grouped = expenseEntries
        .groupBy { it.occurredDateKey }
        .toSortedMap(compareByDescending { it })

    val drainRatio = if (snapshot.todayAllowance > 0L) {
        (snapshot.safeToSpendToday.toFloat() / snapshot.todayAllowance.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Scaffold(
        containerColor = UangmuColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "uangmu",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        color = UangmuColors.Ink
                    )
                },
                actions = {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.padding(end = 12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Pengaturan",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = UangmuColors.Background,
                    titleContentColor = UangmuColors.Ink
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenManualSpend,
                containerColor = UangmuColors.Ink,
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Text(text = "+", fontSize = 28.sp, fontWeight = FontWeight.Normal)
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 110.dp)
            ) {
                if (snapshot.isPaydayReached) {
                    item(key = "payday_card") {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, UangmuColors.Payday),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(UangmuColors.PaydayBg)
                                    .padding(16.dp)
                            ) {
                                Text(
                                    text = "Siklus baru dimulai",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = UangmuColors.Payday
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Kamu berhasil menyisakan ${IdrAndWib.formatIdr(snapshot.actualSaved)} dari target ${IdrAndWib.formatIdr(snapshot.savingsTarget)}." +
                                        if (snapshot.savingsShortfall > 0L) {
                                            " Selisih ${IdrAndWib.formatIdr(snapshot.savingsShortfall)} dari target."
                                        } else {
                                            " Target tabungan tercapai."
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UangmuColors.Ink
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = onStartNewCycle,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = UangmuColors.Ink,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Mulai siklus berikutnya", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }

                item(key = "gauge_card") {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, UangmuColors.Border),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(UangmuColors.Background)
                                .padding(22.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(accent.color)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = accent.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent.color,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (snapshot.isPaydayReached) {
                                        "Hari gajian"
                                    } else {
                                        "${snapshot.daysRemainingInclToday} hari ke gajian"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UangmuColors.InkMuted
                                )
                            }

                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = if (snapshot.safeToSpendToday >= 0L) {
                                    "Aman dibelanjakan hari ini"
                                } else {
                                    "Lewat batas hari ini"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = UangmuColors.InkMuted
                            )
                            Text(
                                text = IdrAndWib.formatIdr(snapshot.safeToSpendToday),
                                fontSize = 40.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-1.2).sp,
                                color = if (snapshot.safeToSpendToday < 0L) accent.color else UangmuColors.Ink
                            )

                            Spacer(Modifier.height(16.dp))
                            LinearProgressIndicator(
                                progress = { drainRatio },
                                color = accent.color,
                                trackColor = UangmuColors.Surface,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )

                            Spacer(Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Besok → gajian",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.InkSubtle
                                    )
                                    Text(
                                        text = "${IdrAndWib.formatIdr(snapshot.futureDailyPace)}/hari",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = UangmuColors.Ink
                                    )
                                    if (!snapshot.isPaydayReached && snapshot.daysAfterToday > 0) {
                                        Text(
                                            text = if (snapshot.futureDailyDelta == 0L) {
                                                "Sesuai baseline"
                                            } else {
                                                "${IdrAndWib.formatIdr(snapshot.futureDailyDelta, signed = true)}/hari"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                snapshot.futureDailyDelta < 0L -> UangmuColors.Smoothing
                                                snapshot.futureDailyDelta > 0L -> UangmuColors.Healthy
                                                else -> UangmuColors.InkSubtle
                                            }
                                        )
                                    }
                                }

                                Spacer(Modifier.width(12.dp))
                                VerticalDivider(
                                    color = UangmuColors.Border,
                                    modifier = Modifier.height(54.dp)
                                )
                                Spacer(Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (snapshot.eatingIntoSavings > 0L) {
                                            "Sisa target tabungan"
                                        } else {
                                            "Sisa dana belanja"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.InkSubtle
                                    )
                                    Text(
                                        text = IdrAndWib.formatIdr(
                                            if (snapshot.eatingIntoSavings > 0L) {
                                                snapshot.remainingSavingsTarget
                                            } else {
                                                snapshot.remainingSpendable
                                            }
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (snapshot.eatingIntoSavings > 0L) {
                                            UangmuColors.EatingSavings
                                        } else {
                                            UangmuColors.Ink
                                        }
                                    )
                                    Text(
                                        text = "Target: ${IdrAndWib.formatIdr(snapshot.savingsTarget)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = UangmuColors.InkSubtle
                                    )
                                }
                            }

                            if (snapshot.eatingIntoSavings > 0L) {
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(UangmuColors.EatingSavingsBg)
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = "Memakan target tabungan ${IdrAndWib.formatIdr(snapshot.eatingIntoSavings)}." +
                                            if (snapshot.deficitBeyondTotal > 0L) {
                                                " Defisit melebihi total dana sebesar ${IdrAndWib.formatIdr(snapshot.deficitBeyondTotal)}."
                                            } else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.EatingSavings
                                    )
                                }
                            } else if (!snapshot.isPaydayReached && snapshot.safeToSpendToday < 0L && snapshot.daysAfterToday > 0) {
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(UangmuColors.SmoothingBg)
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = "Kelebihan ${IdrAndWib.formatIdr(-snapshot.safeToSpendToday)} hari ini diratakan ke ${snapshot.daysAfterToday} hari berikutnya (${IdrAndWib.formatIdr(snapshot.futureDailyDelta, signed = true)}/hari dari baseline).",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.Smoothing
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = "PENGELUARAN",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = UangmuColors.InkSubtle
                    )
                }

                if (grouped.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Belum ada pengeluaran tercatat",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.Ink
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Transaksi Bank Jago akan muncul otomatis di sini, atau tekan + untuk mencatat manual.",
                                style = MaterialTheme.typography.bodySmall,
                                color = UangmuColors.InkMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    grouped.forEach { (dateKey, dayEntries) ->
                        item(key = "header_$dateKey") {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = IdrAndWib.formatWibDateLabel(dateKey, snapshot.todayDateKey),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.InkMuted
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        items(dayEntries, key = { it.id }) { item ->
                            val isDisputed = item.status == EntryStatus.DISPUTED
                            val dailyImpact = RunwayEngine.computeEntryDailyImpact(
                                item.amount,
                                item.occurredDateKey,
                                snapshot.paydayDateKey
                            )
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectEntry(item) }
                                        .padding(vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.merchant,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isDisputed) UangmuColors.InkSubtle else UangmuColors.Ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${IdrAndWib.formatWibTime(item.occurredAt)} WIB" +
                                                if (isDisputed) " · Diabaikan" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = IdrAndWib.formatIdr(item.amount),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDisputed) UangmuColors.InkSubtle else UangmuColors.Ink,
                                            textDecoration = if (isDisputed) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                        if (!isDisputed) {
                                            Text(
                                                text = "-${IdrAndWib.formatIdr(dailyImpact)}/hari",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = UangmuColors.InkSubtle
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = UangmuColors.Border)
                            }
                        }
                    }
                }
            }
        }
    }
}
