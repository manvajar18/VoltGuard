# VoltGuard ProGuard / R8 Rules (v1.0.0)

# Room SQLite database & generated *_Impl classes
-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.voltguard.app.data.db.** { *; }

# WorkManager instantiates Worker subclasses via reflection
-keep class com.voltguard.app.service.MaintenanceWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# FileProvider (XML-referenced class)
-keep class androidx.core.content.FileProvider { *; }

# Hidden PowerProfile reflection fallback (guarded gracefully at runtime)
-dontwarn com.android.internal.os.PowerProfile
-keepclassmembers class com.android.internal.os.PowerProfile {
    public <init>(android.content.Context);
    public double getBatteryCapacity();
}

# Preserve useful stack trace line numbers in offline bug reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
