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
            val cycle = db.getActiveCycle()
            if (cycle == null) {
                views.setTextViewText(R.id.widget_state, "Siap diatur")
                views.setTextColor(R.id.widget_state, Color.parseColor("#737373"))
                views.setTextViewText(R.id.widget_caption, "Buka Uangmu")
                views.setTextViewText(R.id.widget_amount, "Atur siklus")
                views.setTextViewText(R.id.widget_pace, "Pantau belanja harianmu")
            } else {
                val entries = db.listCycleEntriesWithEvidences(cycle.id)
                val payables = db.listCyclePayables(cycle.id)
                val snap = RunwayEngine.computeRunwaySnapshot(cycle, entries, payables = payables)
                val (label, colorHex) = when (snap.health) {
                    RunwayHealthState.HEALTHY -> "Sesuai target" to "#00B86B"
                    RunwayHealthState.SMOOTHING ->
                        (if (snap.todayAbsorbedBySavings > 0L && snap.todayFutureAllowanceHit == 0L) "Pakai tabungan" else "Menyesuaikan") to "#FF7A00"
                    RunwayHealthState.EATING_SAVINGS -> "Dana menipis" to "#FF2D55"
                    RunwayHealthState.TARGET_REACHED -> "Periode selesai" to "#0066FF"
                }
                val color = Color.parseColor(colorHex)
                views.setTextViewText(R.id.widget_state, label)
                views.setTextColor(R.id.widget_state, color)
                views.setTextViewText(
                    R.id.widget_caption,
                    if (snap.isTargetDateReached) "Target tercapai"
                    else if (snap.safeToSpendToday >= 0L) "Aman hari ini"
                    else "Lewat batas hari ini"
                )
                views.setTextViewText(R.id.widget_amount, IdrAndWib.formatIdr(snap.safeToSpendToday))
                views.setTextColor(
                    R.id.widget_amount,
                    if (snap.safeToSpendToday < 0L) color else Color.parseColor("#0A0A0A")
                )
                val targetLabel = IdrAndWib.formatWibDateLabel(snap.targetDateKey, snap.todayDateKey)
                views.setTextViewText(
                    R.id.widget_pace,
                    if (snap.isTargetDateReached) "Siap mulai periode baru"
                    else "Besok → $targetLabel: ${IdrAndWib.formatIdr(snap.futureDailyPace)}/hari"
                )
            }
            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
