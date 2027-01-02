package app.uangmu.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import app.uangmu.android.MainActivity
import app.uangmu.android.R
import app.uangmu.android.data.UangmuDatabase
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwayHealthState

class UangmuRunwayWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, UangmuRunwayWidget::class.java)
            val ids = manager.getAppWidgetIds(component)
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_runway)
            val intent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            val db = UangmuDatabase.getInstance(context)
            val ledger = db.getLedgerConfig()
            val paceHistory = db.listPaceHistory()
            if (ledger == null || paceHistory.isEmpty()) {
                views.setTextViewText(R.id.widget_state, "Siap diatur")
                views.setTextColor(R.id.widget_state, Color.parseColor("#737373"))
                views.setTextViewText(R.id.widget_caption, "Buka Uangmu")
                views.setTextViewText(R.id.widget_amount, "Atur saldo awal")
                views.setTextViewText(R.id.widget_pace, "Pantau belanja harianmu")
            } else {
                val entries = db.listAllEntriesWithEvidences()
                val payables = db.listAllPayables()
                val payableSettlements = db.listAllPayableSettlements()
                val checkpoints = db.listBalanceCheckpoints()
                val snap = RunwayEngine.computeRunwaySnapshot(
                    ledger = ledger,
                    paceHistory = paceHistory,
                    entries = entries,
                    payables = payables,
                    checkpoints = checkpoints,
                    payableSettlements = payableSettlements
                )
                val (label, colorHex) = when (snap.health) {
                    RunwayHealthState.HEALTHY -> "Sesuai target" to "#00B86B"
                    RunwayHealthState.SMOOTHING ->
                        (if (snap.todayAbsorbedBySavings > 0L && snap.todayFutureAllowanceHit == 0L) "Pakai buffer" else "Menyesuaikan") to "#FF7A00"
                    RunwayHealthState.EATING_SAVINGS -> "Dana menipis" to "#FF2D55"
                    RunwayHealthState.TARGET_REACHED -> "Target tercapai" to "#0066FF"
                }
                val color = Color.parseColor(colorHex)
                views.setTextViewText(R.id.widget_state, label)
                views.setTextColor(R.id.widget_state, color)
                views.setTextViewText(
                    R.id.widget_caption,
                    if (snap.safeToSpendToday >= 0L) "Aman hari ini" else "Lewat batas hari ini"
                )
                views.setTextViewText(R.id.widget_amount, IdrAndWib.formatIdr(snap.safeToSpendToday))
                views.setTextColor(
                    R.id.widget_amount,
                    if (snap.safeToSpendToday < 0L) color else Color.parseColor("#0A0A0A")
                )
                val paceLine = if (snap.isOpenRunwayMode || snap.targetDateKey == null) {
                    "Daya bertahan: ${snap.runwayDays} hari"
                } else {
                    val targetLabel = IdrAndWib.formatWibDateLabel(snap.targetDateKey, snap.todayDateKey)
                    "Besok → $targetLabel: ${IdrAndWib.formatIdr(snap.futureDailyPace)}/hari"
                }
                views.setTextViewText(R.id.widget_pace, paceLine)
            }
            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
