package app.uangmu.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.ReceivableMatch
import app.uangmu.android.domain.ReceivableMatcher
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.RunwayHealthState
import app.uangmu.android.domain.RunwaySnapshot
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.ui.theme.UangmuColors
import app.uangmu.android.ui.theme.getHealthAccent

private enum class HomeLedgerFilter {
    EXPENSE_AND_INCOME,
    EXPENSE_ONLY,
    INCOME_ONLY,
    TRANSFER_ONLY
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    snapshot: RunwaySnapshot,
    entries: List<UangmuEntry>,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManualSpend: () -> Unit,
    onSelectEntry: (UangmuEntry) -> Unit,
    onSelectDateHeader: (dateKey: String) -> Unit,
    visibleDays: Int = 30,
    onLoadMoreDays: () -> Unit = {},
    onSwitchToOpenRunwayMode: () -> Unit = {},
    activeReceivables: List<ReceivableRecord> = emptyList(),
    activeReceivablesTotal: Long = 0L,
    activeReceivablesCount: Int = 0,
    activePayablesTotal: Long = 0L,
    activePayablesCount: Int = 0,
    onOpenReceivables: () -> Unit = {},
    onMarkIncomeTopUp: (entryId: String) -> Unit = {},
    onMarkIncomeLoan: (entryId: String) -> Unit = {},
    onReclassifyEntryKind: (entryId: String, kind: TransactionKind) -> Unit = { _, _ -> },
    onLinkIncomeEntryToReceivable: (incomeEntryId: String, receivableId: String, amount: Long) -> Unit = { _, _, _ -> }
) {
    var ledgerFilter by remember { mutableStateOf(HomeLedgerFilter.EXPENSE_AND_INCOME) }
    var pendingLink by remember { mutableStateOf<Pair<UangmuEntry, List<ReceivableMatch>>?>(null) }
    var dismissedTargetDate by remember { mutableStateOf<String?>(null) }

    val accent = getHealthAccent(snapshot.health)
    val statusLabel = if (
        snapshot.health == RunwayHealthState.SMOOTHING &&
        snapshot.todayAbsorbedBySavings > 0L &&
        snapshot.todayFutureAllowanceHit == 0L
    ) {
        "Pakai buffer"
    } else {
        accent.label
    }

    val pendingIncomes = remember(entries) { entries.filter { it.isPendingIncome } }
    val transferCount = remember(entries) { entries.count { it.kind == TransactionKind.TRANSFER } }
    val cutoffDateKey = remember(snapshot.todayDateKey, visibleDays) {
        IdrAndWib.addWibDays(snapshot.todayDateKey, -(visibleDays - 1))
    }
    val filteredEntries = remember(entries, ledgerFilter) {
        when (ledgerFilter) {
            HomeLedgerFilter.EXPENSE_AND_INCOME -> entries.filter {
                it.kind == TransactionKind.EXPENSE || it.kind == TransactionKind.INCOME
            }
            HomeLedgerFilter.EXPENSE_ONLY -> entries.filter { it.kind == TransactionKind.EXPENSE }
            HomeLedgerFilter.INCOME_ONLY -> entries.filter { it.kind == TransactionKind.INCOME }
            HomeLedgerFilter.TRANSFER_ONLY -> entries.filter { it.kind == TransactionKind.TRANSFER }
        }
    }
    val pagedEntries = remember(filteredEntries, cutoffDateKey) {
        filteredEntries.filter { it.occurredDateKey >= cutoffDateKey }
    }
    val hasOlderEntries = remember(filteredEntries, cutoffDateKey) {
        filteredEntries.any { it.occurredDateKey < cutoffDateKey }
    }
    val grouped = pagedEntries
        .groupBy { it.occurredDateKey }
        .toSortedMap(compareByDescending { it })

    val targetLabel = snapshot.targetDateKey?.let { IdrAndWib.formatWibDateLabel(it, snapshot.todayDateKey) }
    val runoutLabel = IdrAndWib.formatWibDateLabel(snapshot.estimatedRunoutDateKey, snapshot.todayDateKey)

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
                if (snapshot.isTargetDateReached && snapshot.targetDateKey != null && dismissedTargetDate != snapshot.targetDateKey) {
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Target $targetLabel tercapai",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = UangmuColors.Payday
                                    )
                                    TextButton(onClick = { dismissedTargetDate = snapshot.targetDateKey }) {
                                        Text("Tutup", color = UangmuColors.InkMuted, fontSize = 12.sp)
                                    }
                                }
                                Text(
                                    text = "Sisa uang tercatat ${IdrAndWib.formatIdr(snapshot.trackedLiquidFunds)}. Pelacakan tetap berjalan normal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UangmuColors.Ink
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onOpenSettings,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = UangmuColors.Ink,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Atur tanggal baru", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            dismissedTargetDate = snapshot.targetDateKey
                                            onSwitchToOpenRunwayMode()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Lanjut mode bebas", fontSize = 12.sp)
                                    }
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
                                    text = if (snapshot.isOpenRunwayMode || targetLabel == null) {
                                        "${snapshot.runwayDays} hari · s/d $runoutLabel"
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
                                    if (snapshot.isOpenRunwayMode || targetLabel == null) {
                                        Text(
                                            text = "Daya bertahan",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.InkSubtle
                                        )
                                        Text(
                                            text = "${snapshot.runwayDays} hari",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = UangmuColors.Ink
                                        )
                                        Text(
                                            text = "Target: ${IdrAndWib.formatIdr(snapshot.dailyTarget)}/hari",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    } else {
                                        Text(
                                            text = "Besok → $targetLabel",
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
                                        if (snapshot.daysAfterToday > 0) {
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
                                }

                                Spacer(Modifier.width(12.dp))
                                VerticalDivider(
                                    color = UangmuColors.Border,
                                    modifier = Modifier.height(54.dp)
                                )
                                Spacer(Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Uang tercatat",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UangmuColors.InkSubtle
                                    )
                                    Text(
                                        text = IdrAndWib.formatIdr(snapshot.trackedLiquidFunds),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (snapshot.trackedLiquidFunds < 0L) UangmuColors.EatingSavings else UangmuColors.Ink
                                    )
                                    Text(
                                        text = when {
                                            snapshot.protectedReserve > 0L ->
                                                "Cadangan: ${IdrAndWib.formatIdr(snapshot.protectedReserve, compact = true)}"
                                            !snapshot.isOpenRunwayMode && snapshot.surplusBuffer > 0L ->
                                                "Buffer: ${IdrAndWib.formatIdr(snapshot.surplusBuffer, compact = true)}"
                                            else -> "Estimasi s/d $runoutLabel"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (snapshot.eatingIntoReserve > 0L) UangmuColors.EatingSavings else UangmuColors.InkSubtle
                                    )
                                }
                            }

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
                                            text = "Uang tercatat minus ${IdrAndWib.formatIdr(snapshot.deficitBeyondTotal)}. Cocokkan saldo di Pengaturan bila perlu.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.EatingSavings
                                        )
                                    }
                                }
                                snapshot.eatingIntoReserve > 0L -> {
                                    Spacer(Modifier.height(16.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(UangmuColors.EatingSavingsBg)
                                            .padding(12.dp)
                                    ) {
                                        Text(
                                            text = "Dana cadangan terkunci terpakai ${IdrAndWib.formatIdr(snapshot.eatingIntoReserve)}.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.EatingSavings
                                        )
                                    }
                                }
                                !snapshot.isOpenRunwayMode && snapshot.todayFutureAllowanceHit > 0L && snapshot.daysAfterToday > 0 -> {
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
                                                    append("Buffer (${IdrAndWib.formatIdr(snapshot.todayAbsorbedBySavings)}) habis terserap. ")
                                                }
                                                append("Kelebihan ${IdrAndWib.formatIdr(snapshot.todayFutureAllowanceHit)} hari ini menurunkan jatah ${snapshot.daysAfterToday} hari ke depan.")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.EatingSavings
                                        )
                                    }
                                }
                                !snapshot.isOpenRunwayMode && snapshot.todayAbsorbedBySavings > 0L -> {
                                    Spacer(Modifier.height(16.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(UangmuColors.SmoothingBg)
                                            .padding(12.dp)
                                    ) {
                                        Text(
                                            text = "Kelebihan ${IdrAndWib.formatIdr(snapshot.todayAbsorbedBySavings)} hari ini diserap buffer. Jatah besok tetap terjaga.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.Smoothing
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    val hasActiveReceivables = activeReceivablesTotal > 0L
                    val hasActivePayables = activePayablesTotal > 0L
                    val hasAnyObligation = hasActiveReceivables || hasActivePayables
                    val obligationLabel = when {
                        hasActiveReceivables && hasActivePayables ->
                            "Piutang ${IdrAndWib.formatIdr(activeReceivablesTotal, compact = true)} · Utang ${IdrAndWib.formatIdr(activePayablesTotal, compact = true)}"
                        hasActiveReceivables ->
                            "Piutang aktif · ${IdrAndWib.formatIdr(activeReceivablesTotal)} ($activeReceivablesCount)"
                        hasActivePayables ->
                            "Utang aktif · ${IdrAndWib.formatIdr(activePayablesTotal)} ($activePayablesCount)"
                        else -> "Piutang & Utang · Rp 0"
                    }
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenReceivables),
                        border = BorderStroke(
                            1.dp,
                            if (hasAnyObligation) UangmuColors.BorderStrong else UangmuColors.Border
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
                                text = obligationLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasAnyObligation) UangmuColors.Ink else UangmuColors.InkMuted
                            )
                            Text("›", fontSize = 18.sp, color = UangmuColors.InkMuted)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (pendingIncomes.isNotEmpty()) {
                        Text(
                            text = "UANG MASUK PERLU DITANDAI (${pendingIncomes.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            color = UangmuColors.InkSubtle
                        )
                        Spacer(Modifier.height(8.dp))
                        pendingIncomes.forEach { inc ->
                            val candidates = ReceivableMatcher.findCandidates(inc.amount, activeReceivables)
                            OutlinedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectEntry(inc) },
                                border = BorderStroke(1.dp, UangmuColors.BorderStrong),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = inc.merchant,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UangmuColors.Ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "+${IdrAndWib.formatIdr(inc.amount)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = UangmuColors.Healthy
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (candidates.isNotEmpty()) {
                                            val top = candidates.first()
                                            val hintLabel = if (candidates.size == 1) {
                                                val div = top.divisorHint?.let { " (1/$it)" } ?: ""
                                                "Pelunasan ${top.receivable.counterparty}$div?"
                                            } else {
                                                "Pelunasan (${candidates.size})?"
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    if (candidates.size == 1) {
                                                        onLinkIncomeEntryToReceivable(inc.id, top.receivable.id, inc.amount)
                                                    } else {
                                                        pendingLink = inc to candidates
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(hintLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { onMarkIncomeTopUp(inc.id) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Tambah dana", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        OutlinedButton(
                                            onClick = { onMarkIncomeLoan(inc.id) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Utang", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        TextButton(
                                            onClick = { onReclassifyEntryKind(inc.id, TransactionKind.TRANSFER) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Transfer", fontSize = 12.sp, color = UangmuColors.InkMuted)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val chips = listOf(
                            HomeLedgerFilter.EXPENSE_AND_INCOME to "Keluar & Masuk",
                            HomeLedgerFilter.EXPENSE_ONLY to "Keluar",
                            HomeLedgerFilter.INCOME_ONLY to "Masuk",
                            HomeLedgerFilter.TRANSFER_ONLY to (if (transferCount > 0) "Transfer ($transferCount)" else "Transfer")
                        )
                        chips.forEach { (filter, label) ->
                            FilterChip(
                                selected = ledgerFilter == filter,
                                onClick = { ledgerFilter = filter },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = UangmuColors.Ink,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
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
                                text = when (ledgerFilter) {
                                    HomeLedgerFilter.EXPENSE_AND_INCOME -> "Belum ada transaksi keluar atau masuk"
                                    HomeLedgerFilter.EXPENSE_ONLY -> "Belum ada pengeluaran tercatat"
                                    HomeLedgerFilter.INCOME_ONLY -> "Belum ada uang masuk tercatat"
                                    HomeLedgerFilter.TRANSFER_ONLY -> "Belum ada transfer tercatat"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.Ink
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Transaksi otomatis akan muncul di sini, atau tekan + untuk mencatat manual.",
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
                                    .clickable { onSelectDateHeader(dateKey) }
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = IdrAndWib.formatWibDateLabel(dateKey, snapshot.todayDateKey) + " ›",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.InkMuted
                                )
                                if (daySummary != null && ledgerFilter != HomeLedgerFilter.TRANSFER_ONLY) {
                                    val (deltaText, deltaColor) = if (daySummary.isOpenRunwayMode) {
                                        when {
                                            daySummary.overspendTotal > 0L ->
                                                "Lewat ${IdrAndWib.formatIdr(daySummary.overspendTotal)}" to UangmuColors.Smoothing
                                            daySummary.underspendRollover > 0L ->
                                                "+${IdrAndWib.formatIdr(daySummary.underspendRollover)} hemat" to UangmuColors.Healthy
                                            else -> "Pas target" to UangmuColors.InkSubtle
                                        }
                                    } else {
                                        when {
                                            daySummary.dailyPaceDelta > 0L ->
                                                "${IdrAndWib.formatIdr(daySummary.dailyPaceDelta, signed = true)}/hari" to UangmuColors.Healthy
                                            daySummary.dailyPaceDelta < 0L ->
                                                "${IdrAndWib.formatIdr(daySummary.dailyPaceDelta)}/hari" to UangmuColors.EatingSavings
                                            daySummary.absorbedBySavings > 0L ->
                                                "-${IdrAndWib.formatIdr(daySummary.absorbedBySavings)} buffer" to UangmuColors.Smoothing
                                            daySummary.futureAllowanceHit > 0L ->
                                                "-${IdrAndWib.formatIdr(daySummary.futureAllowanceHit)} defisit" to UangmuColors.EatingSavings
                                            daySummary.underspendRollover > 0L ->
                                                "+${IdrAndWib.formatIdr(daySummary.underspendRollover)} hemat" to UangmuColors.Healthy
                                            else -> "Pas target" to UangmuColors.InkSubtle
                                        }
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
                            val amountText = when (item.kind) {
                                TransactionKind.INCOME -> "+${IdrAndWib.formatIdr(item.amount)}"
                                TransactionKind.EXPENSE, TransactionKind.TRANSFER -> IdrAndWib.formatIdr(item.amount)
                            }
                            val amountColor = when {
                                isDisputed -> UangmuColors.InkSubtle
                                item.kind == TransactionKind.INCOME -> UangmuColors.Healthy
                                item.kind == TransactionKind.TRANSFER -> UangmuColors.Payday
                                else -> UangmuColors.Ink
                            }
                            val subtitleText = buildString {
                                append(IdrAndWib.formatWibTime(item.occurredAt))
                                append(" WIB")
                                if (isDisputed) {
                                    append(" · Diabaikan")
                                } else if (item.isReconciliationAdjustment) {
                                    append(" · Penyesuaian saldo")
                                } else when (item.kind) {
                                    TransactionKind.EXPENSE -> {
                                        if (item.needsContext) append(" · tambah keterangan?")
                                        if (item.lentActive > 0L) append(" · Talangan ${IdrAndWib.formatIdr(item.lentActive)}")
                                        if (item.debtRepaidTotal > 0L) append(" · Bayar utang ${IdrAndWib.formatIdr(item.debtRepaidTotal)}")
                                    }
                                    TransactionKind.INCOME -> {
                                        when (item.incomeDisposition) {
                                            IncomeDisposition.CYCLE_TOPUP -> append(" · Tambah dana")
                                            IncomeDisposition.RECEIVABLE_REPAYMENT -> append(" · Pelunasan")
                                            IncomeDisposition.LOAN_BORROWED -> append(" · Utang (pinjaman)")
                                            IncomeDisposition.UNASSIGNED -> append(" · Perlu ditandai")
                                        }
                                    }
                                    TransactionKind.TRANSFER -> {
                                        append(" · Transfer")
                                        val src = item.sourcePocket
                                        val dst = item.destinationPocket
                                        if (!src.isNullOrBlank() && !dst.isNullOrBlank()) {
                                            append(" · $src → $dst")
                                        }
                                    }
                                }
                            }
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
                                            text = subtitleText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = UangmuColors.InkSubtle
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = amountText,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = amountColor,
                                            textDecoration = if (isDisputed) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                        if (item.kind == TransactionKind.EXPENSE && !isDisputed && impact != null && impact.overspendPortion > 0L) {
                                            val isOpenMode = snapshot.dailySummaries[item.occurredDateKey]?.isOpenRunwayMode
                                                ?: snapshot.isOpenRunwayMode
                                            when {
                                                isOpenMode -> Text(
                                                    text = "Lewat ${IdrAndWib.formatIdr(impact.overspendPortion)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = UangmuColors.Smoothing
                                                )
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
                                                    text = "-${IdrAndWib.formatIdr(impact.absorbedBySavings)} buffer",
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
                    if (hasOlderEntries) {
                        item(key = "load_older") {
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = onLoadMoreDays,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Muat 30 hari lebih lama")
                            }
                        }
                    }
                }
            }
        }
    }

    val linkPair = pendingLink
    if (linkPair != null) {
        val (incomeEntry, matches) = linkPair
        AlertDialog(
            onDismissRequest = { pendingLink = null },
            title = { Text("Tautkan pelunasan talangan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { m ->
                        val div = m.divisorHint?.let { " · 1/$it" } ?: ""
                        OutlinedButton(
                            onClick = {
                                onLinkIncomeEntryToReceivable(incomeEntry.id, m.receivable.id, incomeEntry.amount)
                                pendingLink = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${m.receivable.counterparty} (${IdrAndWib.formatIdr(m.receivable.remainingAmount)}$div)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingLink = null }) { Text("Batal") }
            }
        )
    }
}
