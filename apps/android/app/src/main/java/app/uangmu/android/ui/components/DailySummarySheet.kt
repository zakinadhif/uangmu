package app.uangmu.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.domain.DayRunwaySummary
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.RunwaySnapshot
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.ui.theme.UangmuColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailySummarySheet(
    summary: DayRunwaySummary,
    snapshot: RunwaySnapshot,
    dayEntries: List<UangmuEntry>,
    isAutoPopup: Boolean,
    onDismiss: () -> Unit,
    onOpenReconcileBalance: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeExpenses = dayEntries
        .filter { it.kind == TransactionKind.EXPENSE && it.status == EntryStatus.ACTIVE }
        .sortedByDescending { it.occurredAt }
    val dayTopUpTotal = dayEntries
        .filter {
            it.kind == TransactionKind.INCOME &&
                it.status == EntryStatus.ACTIVE &&
                it.incomeDisposition == IncomeDisposition.CYCLE_TOPUP
        }
        .sumOf { it.amount }

    val (chipLabel, chipColor, chipBg) = when {
        summary.isOpenRunwayMode && summary.overspendTotal > 0L ->
            Triple("Lewat target", UangmuColors.Smoothing, UangmuColors.SmoothingBg)
        summary.futureAllowanceHit > 0L ->
            Triple("Lewat batas", UangmuColors.EatingSavings, UangmuColors.EatingSavingsBg)
        summary.absorbedBySavings > 0L ->
            Triple("Pakai buffer", UangmuColors.Smoothing, UangmuColors.SmoothingBg)
        summary.underspendRollover > 0L ->
            Triple("Hemat", UangmuColors.Healthy, UangmuColors.HealthyBg)
        else -> Triple("Pas target", UangmuColors.InkMuted, UangmuColors.Surface)
    }

    val spendRatio = if (summary.startingAllowance > 0L) {
        (summary.spent.toFloat() / summary.startingAllowance.toFloat()).coerceIn(0f, 1f)
    } else if (summary.spent > 0L) {
        1f
    } else 0f

    val impactText = when {
        summary.isOpenRunwayMode && summary.underspendRollover > 0L ->
            "Kamu menghemat ${IdrAndWib.formatIdr(summary.underspendRollover)}. Sisa uang tetap utuh dan memperpanjang daya bertahan menjadi ${summary.runwayDaysAfter} hari."
        summary.isOpenRunwayMode && summary.overspendTotal > 0L ->
            "Pengeluaran melewati target harian sebesar ${IdrAndWib.formatIdr(summary.overspendTotal)}. Daya bertahan setelah hari ini: ${summary.runwayDaysAfter} hari."
        summary.isOpenRunwayMode ->
            "Pengeluaran tepat sesuai target harian. Daya bertahan: ${summary.runwayDaysAfter} hari."
        summary.underspendRollover > 0L ->
            "Kamu menghemat ${IdrAndWib.formatIdr(summary.underspendRollover)}. Sisa ini menambah buffer untuk hari-hari berikutnya."
        summary.futureAllowanceHit > 0L && summary.daysAfterDay > 0 ->
            buildString {
                if (summary.absorbedBySavings > 0L) {
                    append("Kelebihan ${IdrAndWib.formatIdr(summary.overspendTotal)} menghabiskan buffer (${IdrAndWib.formatIdr(summary.absorbedBySavings)}) ")
                    append("dan menurunkan jatah ${summary.daysAfterDay} hari berikutnya sebesar -${IdrAndWib.formatIdr(-summary.dailyPaceDelta)}/hari.")
                } else {
                    append("Kelebihan ${IdrAndWib.formatIdr(summary.futureAllowanceHit)} menurunkan jatah ${summary.daysAfterDay} hari berikutnya sebesar -${IdrAndWib.formatIdr(-summary.dailyPaceDelta)}/hari.")
                }
            }
        summary.absorbedBySavings > 0L ->
            "Kelebihan ${IdrAndWib.formatIdr(summary.absorbedBySavings)} diserap dari buffer (sisa ${IdrAndWib.formatIdr(summary.savingsBufferAfter)}). Jatah hari berikutnya tetap terjaga."
        else -> "Pengeluaran tepat sesuai jatah hari itu."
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
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAutoPopup) "Ringkasan Kemarin" else "Ringkasan Harian",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = UangmuColors.Ink
                    )
                    Text(
                        text = "${IdrAndWib.formatWibDateLabel(summary.dateKey, snapshot.todayDateKey)} · ${summary.dateKey}",
                        style = MaterialTheme.typography.bodySmall,
                        color = UangmuColors.InkMuted
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = chipLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = chipColor,
                    modifier = Modifier
                        .background(chipBg, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = IdrAndWib.formatIdr(summary.spent),
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.0).sp,
                color = UangmuColors.Ink
            )
            Text(
                text = "dari jatah ${IdrAndWib.formatIdr(summary.startingAllowance)} · " +
                    if (summary.transactionCount == 0) "Tidak ada pengeluaran"
                    else "${summary.transactionCount} transaksi",
                style = MaterialTheme.typography.bodySmall,
                color = UangmuColors.InkMuted
            )
            if (dayTopUpTotal > 0L) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "+${IdrAndWib.formatIdr(dayTopUpTotal)} tambahan dana hari ini",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = UangmuColors.Healthy
                )
            }

            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { spendRatio },
                color = chipColor,
                trackColor = UangmuColors.Surface,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(chipBg)
                    .padding(14.dp)
            ) {
                Text(
                    text = impactText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (chipColor == UangmuColors.InkMuted) UangmuColors.Ink else chipColor
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (summary.isOpenRunwayMode) "Daya bertahan setelahnya" else "Jatah hari berikutnya",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = UangmuColors.InkSubtle
                    )
                    Text(
                        text = if (summary.isOpenRunwayMode) {
                            "${summary.runwayDaysAfter} hari"
                        } else {
                            "${IdrAndWib.formatIdr(summary.nextDayAllowance)}/hari"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = UangmuColors.Ink
                    )
                }
                Spacer(Modifier.width(12.dp))
                VerticalDivider(
                    color = UangmuColors.Border,
                    modifier = Modifier.height(44.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (summary.isOpenRunwayMode) "Uang tercatat" else "Buffer tersisa",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = UangmuColors.InkSubtle
                    )
                    Text(
                        text = IdrAndWib.formatIdr(
                            if (summary.isOpenRunwayMode) summary.remainingFundsAfter else summary.savingsBufferAfter
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = UangmuColors.Ink
                    )
                    if (!summary.isOpenRunwayMode) {
                        Text(
                            text = "Uang tercatat: ${IdrAndWib.formatIdr(summary.remainingFundsAfter)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = UangmuColors.InkSubtle
                        )
                    }
                }
            }

            if (activeExpenses.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "RINCIAN PENGELUARAN",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = UangmuColors.InkSubtle
                )
                Spacer(Modifier.height(6.dp))
                activeExpenses.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider(color = UangmuColors.Border)
                    val impact = snapshot.entryImpacts[item.id]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.merchant,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = UangmuColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${IdrAndWib.formatWibTime(item.occurredAt)} WIB",
                                style = MaterialTheme.typography.labelSmall,
                                color = UangmuColors.InkSubtle
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = IdrAndWib.formatIdr(item.amount),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = UangmuColors.Ink
                            )
                            if (impact != null && impact.overspendPortion > 0L) {
                                when {
                                    summary.isOpenRunwayMode -> Text(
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
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = UangmuColors.Ink,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Tutup", fontWeight = FontWeight.Bold)
            }
            if (onOpenReconcileBalance != null) {
                androidx.compose.material3.TextButton(
                    onClick = {
                        onDismiss()
                        onOpenReconcileBalance()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cocokkan saldo", color = UangmuColors.InkMuted, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
