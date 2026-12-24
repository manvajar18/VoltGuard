# VoltGuard ProGuard / R8 Rules
# Room, reflection fallback, and custom keep rules will be hardened further in Phase 7.

-keep class androidx.room.** { *; }
-dontwarn com.android.internal.os.PowerProfile
