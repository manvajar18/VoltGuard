package com.voltguard.app.hardware;

import android.os.BatteryManager;

/**
 * Immutable raw battery snapshot read directly from Android BatteryManager
 * and the sticky ACTION_BATTERY_CHANGED broadcast before VoltGuard calibration.
 */
public final class RawBatterySnapshot {
    public static final int UNKNOWN_CYCLE_COUNT = -1;
    public static final long UNKNOWN_CHARGE_COUNTER = -1L;

    public final long elapsedNanos;
    public final long wallTimeMs;
    public final int socPct;
    public final long rawCurrentNow;
    public final boolean currentSupported;
    public final long rawCurrentAvg;
    public final boolean currentAvgSupported;
    public final int rawVoltageExtra;
    public final int voltageMv;
    public final int tempTenthsC;
    public final int status;
    public final int pluggedType;
    public final int healthCode;
    public final String technology;
    public final long chargeCounterUah;
    public final int cycleCount;

    public RawBatterySnapshot(
            long elapsedNanos,
            long wallTimeMs,
            int socPct,
            long rawCurrentNow,
            boolean currentSupported,
            long rawCurrentAvg,
            boolean currentAvgSupported,
            int rawVoltageExtra,
            int voltageMv,
            int tempTenthsC,
            int status,
            int pluggedType,
            int healthCode,
            String technology,
            long chargeCounterUah,
            int cycleCount) {
        this.elapsedNanos = elapsedNanos;
        this.wallTimeMs = wallTimeMs;
        this.socPct = Math.max(0, Math.min(100, socPct));
        this.rawCurrentNow = rawCurrentNow;
        this.currentSupported = currentSupported;
        this.rawCurrentAvg = rawCurrentAvg;
        this.currentAvgSupported = currentAvgSupported;
        this.rawVoltageExtra = rawVoltageExtra;
        this.voltageMv = Math.max(0, voltageMv);
        this.tempTenthsC = tempTenthsC;
        this.status = status;
        this.pluggedType = pluggedType;
        this.healthCode = healthCode;
        this.technology = technology != null ? technology : "Unknown";
        this.chargeCounterUah = chargeCounterUah;
        this.cycleCount = cycleCount;
    }

    public boolean isCharging() {
        return status == BatteryManager.BATTERY_STATUS_CHARGING;
    }

    public boolean isPluggedIn() {
        return pluggedType != 0;
    }

    public String getStatusLabel() {
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING:
                return "Charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING:
                return "Discharging";
            case BatteryManager.BATTERY_STATUS_FULL:
                return "Full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING:
                return "Not charging";
            default:
                return "Unknown";
        }
    }

    public String getPluggedLabel() {
        switch (pluggedType) {
            case BatteryManager.BATTERY_PLUGGED_AC:
                return "AC wall";
            case BatteryManager.BATTERY_PLUGGED_USB:
                return "USB";
            case BatteryManager.BATTERY_PLUGGED_WIRELESS:
                return "Wireless";
            case BatteryManager.BATTERY_PLUGGED_DOCK:
                return "Dock";
            default:
                return "Unplugged";
        }
    }

    public String getHealthLabel() {
        switch (healthCode) {
            case BatteryManager.BATTERY_HEALTH_GOOD:
                return "Good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT:
                return "Overheat";
            case BatteryManager.BATTERY_HEALTH_DEAD:
                return "Dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE:
                return "Over-voltage";
            case BatteryManager.BATTERY_HEALTH_COLD:
                return "Cold";
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE:
                return "Failure";
            default:
                return "Unknown";
        }
    }
}
