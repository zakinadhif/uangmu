package app.uangmu.android.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class ListenerHealthWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        NotificationListenerHealth.recordHealthCheckRun(applicationContext)
        if (NotificationListenerHealth.isNotificationAccessEnabled(applicationContext) &&
            !NotificationListenerHealth.isConnected.value
        ) {
            NotificationListenerHealth.requestRebindIfNeeded(
                context = applicationContext,
                source = "periodic_health_worker"
            )
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "uangmu_listener_health_periodic"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ListenerHealthWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
