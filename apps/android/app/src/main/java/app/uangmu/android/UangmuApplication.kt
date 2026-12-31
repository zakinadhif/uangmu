package app.uangmu.android

import android.app.Application
import app.uangmu.android.service.EmailSyncWorker
import app.uangmu.android.service.ListenerHealthWorker
import app.uangmu.android.service.NotificationListenerHealth

class UangmuApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        EmailSyncWorker.syncSchedule(this)
        ListenerHealthWorker.schedule(this)
        NotificationListenerHealth.onAppCreate(this)
    }
}
