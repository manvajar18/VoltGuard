package com.voltguard.app.hardware;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.SystemClock;

/**
 * Reads live hardware counters from Android BatteryManager and the sticky
 * ACTION_BATTERY_CHANGED intent with guards for common OEM HAL quirks.
 */
public final class BatterySampleReader {
    private static final IntentFilter BATTERY_CHANGED_FILTER =
            new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
    /** Voltage values above 100,000 indicate microvolts reported by a non-standard OEM kernel. */
    private static final int MICROVOLT_QUIRK_THRESHOLD = 100_000;

    private final Context appContext;
    private final BatteryManager batteryManager;

    public BatterySampleReader(Context context) {
        this.appContext = context.getApplicationContext();
        this.batteryManager =
                (BatteryManager) this.appContext.getSystemService(Context.BATTERY_SERVICE);
    }

    public RawBatterySnapshot read() {
        long elapsedNanos = SystemClock.elapsedRealtimeNanos();
        long wallTimeMs = System.currentTimeMillis();
        Intent sticky = appContext.registerReceiver(null, BATTERY_CHANGED_FILTER);

        int socPct = 0;
        int rawVoltage = 0;
        int tempTenthsC = 0;
        int status = BatteryManager.BATTERY_STATUS_UNKNOWN;
        int pluggedType = 0;
        int healthCode = BatteryManager.BATTERY_HEALTH_UNKNOWN;
        String technology = "Unknown";
        int cycleCount = RawBatterySnapshot.UNKNOWN_CYCLE_COUNT;

        if (sticky != null) {
            int level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
                socPct = Math.round((level * 100.0f) / scale);
            }
            rawVoltage = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            tempTenthsC = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            status = sticky.getIntExtra(
                    BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
            pluggedType = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            healthCode = sticky.getIntExtra(
                    BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
            String techExtra = sticky.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);
            if (techExtra != null && !techExtra.trim().isEmpty()) {
                technology = techExtra.trim();
            }
            if (Build.VERSION.SDK_INT >= 34) {
                int reportedCycles = sticky.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1);
                if (reportedCycles >= 0) {
                    cycleCount = reportedCycles;
                }
            }
        }

        int voltageMv = normalizeVoltageMv(rawVoltage);

        long rawCurrentNow = 0L;
        boolean currentSupported = false;
        long rawCurrentAvg = 0L;
        boolean currentAvgSupported = false;
        long chargeCounterUah = RawBatterySnapshot.UNKNOWN_CHARGE_COUNTER;

        if (batteryManager != null) {
            if (socPct == 0 && (sticky == null || sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) < 0)) {
                int cap = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (cap >= 0 && cap <= 100) {
                    socPct = cap;
                }
            }

            long nowProp = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (isValidLongProperty(nowProp)) {
                rawCurrentNow = nowProp;
                currentSupported = true;
            }

            long avgProp = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            if (isValidLongProperty(avgProp)) {
                rawCurrentAvg = avgProp;
                currentAvgSupported = true;
            }

            long counterProp = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            if (isValidLongProperty(counterProp) && counterProp >= 0L) {
                chargeCounterUah = counterProp;
            }
        }

        return new RawBatterySnapshot(
                elapsedNanos,
                wallTimeMs,
                socPct,
                rawCurrentNow,
                currentSupported,
                rawCurrentAvg,
                currentAvgSupported,
                rawVoltage,
                voltageMv,
                tempTenthsC,
                status,
                pluggedType,
                healthCode,
                technology,
                chargeCounterUah,
                cycleCount);
    }

    private static int normalizeVoltageMv(int rawVoltage) {
        if (rawVoltage <= 0) {
            return 0;
        }
        return rawVoltage > MICROVOLT_QUIRK_THRESHOLD ? Math.round(rawVoltage / 1000.0f) : rawVoltage;
    }

    private static boolean isValidLongProperty(long value) {
        // Guard against OEM HALs returning either Long.MIN_VALUE or (long) Integer.MIN_VALUE.
        return value != Long.MIN_VALUE && value != Integer.MIN_VALUE;
    }
}
