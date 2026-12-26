# Keep Uangmu entrypoints, notification listener, worker, and widget classes
-keep class app.uangmu.android.UangmuApplication { *; }
-keep class app.uangmu.android.MainActivity { *; }
-keep class app.uangmu.android.service.** { *; }
-keep class app.uangmu.android.widget.** { *; }

# Keep WorkManager / Room / Startup reflection-instantiated classes & constructors under R8 full mode
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.InputMerger {
    public <init>();
}
-keep class * implements androidx.startup.Initializer {
    <init>();
}
