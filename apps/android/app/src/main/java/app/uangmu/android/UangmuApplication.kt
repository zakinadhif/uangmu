package app.uangmu.android

import android.app.Application
import app.uangmu.android.service.EmailSyncWorker

class UangmuApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        EmailSyncWorker.syncSchedule(this)
    }
}
