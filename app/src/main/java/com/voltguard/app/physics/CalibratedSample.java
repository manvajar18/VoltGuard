package com.voltguard.app.physics;

/**
 * Immutable normalized battery sample consumed by the pure-Java physics engine.
 * Convention: charging current is always positive (+mA), discharging is negative (-mA).
 */
public final class CalibratedSample {
    public static final long UNKNOWN_CHARGE_COUNTER = -1L;

    public final long elapsedNanos;
    public final int socPct;
    public final float currentMa;
    public final int voltageMv;
    public final int tempTenthsC;
    public final boolean charging;
    public final boolean dualCellSeries;
    public final long chargeCounterUah;

    public CalibratedSample(
            long elapsedNanos,
            int socPct,
            float currentMa,
            int voltageMv,
            int tempTenthsC,
            boolean charging,
            boolean dualCellSeries,
            long chargeCounterUah) {
        this.elapsedNanos = elapsedNanos;
        this.socPct = Math.max(0, Math.min(100, socPct));
        this.currentMa = currentMa;
        this.voltageMv = Math.max(0, voltageMv);
        this.tempTenthsC = tempTenthsC;
        this.charging = charging;
        this.dualCellSeries = dualCellSeries;
        this.chargeCounterUah = chargeCounterUah;
    }

    public float getTempC() {
        return tempTenthsC / 10.0f;
    }

    public float getNetPowerW() {
        return PowerAnalyzer.netPowerWatts(currentMa, voltageMv);
    }

    public boolean isValidChargeCounter() {
        return chargeCounterUah >= 0L;
    }
}
