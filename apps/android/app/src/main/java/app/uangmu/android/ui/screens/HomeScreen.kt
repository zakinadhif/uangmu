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
import app.uangmu.android.domain.RunwayHealthState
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
    onSelectDateHeader: (dateKey: String) -> Unit,
    onStartNewCycle: () -> Unit,
    activeReceivablesTotal: Long = 0L,
    activeReceivablesCount: Int = 0,
    onOpenReceivables: () -> Unit = {}
) {
    val accent = getHealthAccent(snapshot.health)
    val statusLabel = if (
        snapshot.health == RunwayHealthState.SMOOTHING &&
        snapshot.todayAbsorbedBySavings > 0L &&
        snapshot.todayFutureAllowanceHit == 0L
    ) {
        "Pakai tabungan"
    } else {
        accent.label
    }

    val expenseEntries = entries.filter { it.kind == TransactionKind.EXPENSE }
    val grouped = expenseEntries
        .groupBy { it.occurredDateKey }
        .toSortedMap(compareByDescending { it })

    val targetLabel = IdrAndWib.formatWibDateLabel(snapshot.targetDateKey, snapshot.todayDateKey)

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
                if (snapshot.isTargetDateReached) {
                    item(key = "target_reached_card") {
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
                                    text = "Periode selesai",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = UangmuColors.Payday
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Kamu berhasil menyisakan ${IdrAndWib.formatIdr(snapshot.actualSaved)} dari target tabungan ${IdrAndWib.formatIdr(snapshot.savingsTarget)}." +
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
                                    Text("Mulai periode berikutnya", fontWeight = FontWeight.Bold)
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
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent.color,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (snapshot.isTargetDateReached) {
                                        "Target tercapai"
                                    } else {
                                        "${snapshot.daysRemainingInclToday} hari · s/d $targetLabel"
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
                                drawStopIndicator = {},
                                gapSize = 0.dp,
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
                                        text = if (snapshot.isTargetDateReached) {
                                            "Target harian"
                                        } else {
                                            "Besok → $targetLabel"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.InkSubtle
                                    )
                                    Text(
                                        text = "${IdrAndWib.formatIdr(if (snapshot.isTargetDateReached) snapshot.dailyTarget else snapshot.futureDailyPace)}/hari",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = UangmuColors.Ink
                                    )
                                    if (!snapshot.isTargetDateReached && snapshot.daysAfterToday > 0) {
                                        Text(
                                            text = if (snapshot.futureDailyDelta == 0L) {
                                                "Sesuai target"
                                            } else {
                                                "${IdrAndWib.formatIdr(snapshot.futureDailyDelta, signed = true)}/hari"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                snapshot.futureDailyDelta < 0L -> UangmuColors.EatingSavings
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
                                    if (snapshot.savingsTarget > 0L) {
                                        Text(
                                            text = "Tabungan cadangan",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.InkSubtle
                                        )
                                        Text(
                                            text = IdrAndWib.formatIdr(snapshot.remainingSavingsTarget),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = when {
                                                snapshot.remainingSavingsTarget <= 0L -> UangmuColors.EatingSavings
                                                snapshot.remainingSavingsTarget < snapshot.savingsTarget -> UangmuColors.Smoothing
                                                else -> UangmuColors.Ink
                                            }
                                        )
                                        Text(
                                            text = "Sisa dana: ${IdrAndWib.formatIdr(snapshot.remainingFunds)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    } else {
                                        Text(
                                            text = "Sisa dana",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.InkSubtle
                                        )
                                        Text(
                                            text = IdrAndWib.formatIdr(snapshot.remainingFunds),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (snapshot.remainingFunds < 0L) UangmuColors.EatingSavings else UangmuColors.Ink
                                        )
                                        Text(
                                            text = "Target: ${IdrAndWib.formatIdr(snapshot.dailyTarget)}/hari",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    }
                                }
                            }

                            if (!snapshot.isTargetDateReached) {
                                when {
                                    snapshot.deficitBeyondTotal > 0L -> {
                                        Spacer(Modifier.height(16.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(UangmuColors.EatingSavingsBg)
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                text = "Defisit melebihi total dana sebesar ${IdrAndWib.formatIdr(snapshot.deficitBeyondTotal)}.",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = UangmuColors.EatingSavings
                                            )
                                        }
                                    }
                                    snapshot.todayFutureAllowanceHit > 0L && snapshot.daysAfterToday > 0 -> {
                                        Spacer(Modifier.height(16.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(UangmuColors.EatingSavingsBg)
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                text = buildString {
                                                    if (snapshot.todayAbsorbedBySavings > 0L) {
                                                        append("Sisa tabungan (${IdrAndWib.formatIdr(snapshot.todayAbsorbedBySavings)}) habis terserap. ")
                                                    }
                                                    append("Kelebihan ${IdrAndWib.formatIdr(snapshot.todayFutureAllowanceHit)} hari ini menurunkan jatah ${snapshot.daysAfterToday} hari ke depan.")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = UangmuColors.EatingSavings
                                            )
                                        }
                                    }
                                    snapshot.todayAbsorbedBySavings > 0L -> {
                                        Spacer(Modifier.height(16.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(UangmuColors.SmoothingBg)
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                text = "Kelebihan ${IdrAndWib.formatIdr(snapshot.todayAbsorbedBySavings)} hari ini diserap tabungan cadangan. Jatah besok tetap terjaga.",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = UangmuColors.Smoothing
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    val hasActiveReceivables = activeReceivablesTotal > 0L
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenReceivables),
                        border = BorderStroke(
                            1.dp,
                            if (hasActiveReceivables) UangmuColors.BorderStrong else UangmuColors.Border
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (hasActiveReceivables) {
                                    "Piutang aktif · ${IdrAndWib.formatIdr(activeReceivablesTotal)} ($activeReceivablesCount)"
                                } else {
                                    "Piutang & Talangan · Rp 0"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasActiveReceivables) UangmuColors.Ink else UangmuColors.InkMuted
                            )
                            Text("›", fontSize = 18.sp, color = UangmuColors.InkMuted)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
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
                            val daySummary = snapshot.dailySummaries[dateKey]
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = daySummary != null) { onSelectDateHeader(dateKey) }
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = IdrAndWib.formatWibDateLabel(dateKey, snapshot.todayDateKey) +
                                        if (daySummary != null) " ›" else "",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.InkMuted
                                )
                                if (daySummary != null) {
                                    val (deltaText, deltaColor) = when {
                                        daySummary.dailyPaceDelta > 0L ->
                                            "${IdrAndWib.formatIdr(daySummary.dailyPaceDelta, signed = true)}/hari" to UangmuColors.Healthy
                                        daySummary.dailyPaceDelta < 0L ->
                                            "${IdrAndWib.formatIdr(daySummary.dailyPaceDelta)}/hari" to UangmuColors.EatingSavings
                                        daySummary.absorbedBySavings > 0L ->
                                            "-${IdrAndWib.formatIdr(daySummary.absorbedBySavings)} tabungan" to UangmuColors.Smoothing
                                        daySummary.daysAfterDay == 0 && daySummary.underspendRollover > 0L ->
                                            "+${IdrAndWib.formatIdr(daySummary.underspendRollover)} sisa" to UangmuColors.Healthy
                                        daySummary.daysAfterDay == 0 && daySummary.futureAllowanceHit > 0L ->
                                            "-${IdrAndWib.formatIdr(daySummary.futureAllowanceHit)} defisit" to UangmuColors.EatingSavings
                                        else -> "Pas target" to UangmuColors.InkSubtle
                                    }
                                    Text(
                                        text = deltaText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = deltaColor
                                    )
                                }
                            }
                        }
                        items(dayEntries, key = { it.id }) { item ->
                            val isDisputed = item.status == EntryStatus.DISPUTED
                            val impact = snapshot.entryImpacts[item.id]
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
                                                (if (isDisputed) " · Diabaikan" else "") +
                                                (if (!isDisputed && item.needsContext) " · tambah keterangan?" else "") +
                                                (if (!isDisputed && item.lentActive > 0L) " · Talangan ${IdrAndWib.formatIdr(item.lentActive)}" else ""),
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
                                        if (!isDisputed && impact != null && impact.overspendPortion > 0L) {
                                            when {
                                                impact.dailyAllowanceHit > 0L -> Text(
                                                    text = "-${IdrAndWib.formatIdr(impact.dailyAllowanceHit)}/hari",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = UangmuColors.EatingSavings
                                                )
                                                impact.futureAllowanceHit > 0L -> Text(
                                                    text = "-${IdrAndWib.formatIdr(impact.futureAllowanceHit)} defisit",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = UangmuColors.EatingSavings
                                                )
                                                impact.absorbedBySavings > 0L -> Text(
                                                    text = "-${IdrAndWib.formatIdr(impact.absorbedBySavings)} tabungan",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = UangmuColors.Smoothing
                                                )
                                            }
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
