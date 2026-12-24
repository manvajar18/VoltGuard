package com.voltguard.app.physics;

/**
 * Pure-Java power, dual-cell voltage detection, and voltage stability calculations.
 */
public final class PowerAnalyzer {
    public static final int DUAL_CELL_VOLTAGE_THRESHOLD_MV = 5800;
    public static final float DEFAULT_CONVERSION_EFFICIENCY = 0.88f;

    public static final class VoltageStats {
        public final float avgMv;
        public final int minMv;
        public final int maxMv;
        public final int sagMv;
        public final float stdDevMv;
        public final int sampleCount;

        public VoltageStats(
                float avgMv, int minMv, int maxMv, int sagMv, float stdDevMv, int sampleCount) {
            this.avgMv = avgMv;
            this.minMv = minMv;
            this.maxMv = maxMv;
            this.sagMv = sagMv;
            this.stdDevMv = stdDevMv;
            this.sampleCount = sampleCount;
        }
    }

    private PowerAnalyzer() {
    }

    /**
     * Computes real battery-side net power: P(W) = V(mV) * I(mA) / 1,000,000.
     */
    public static float netPowerWatts(float currentMa, int voltageMv) {
        if (voltageMv <= 0) {
            return 0f;
        }
        return (voltageMv * currentMa) / 1_000_000.0f;
    }

    /**
     * Estimates approximate wall-input wattage from net battery power.
     * Clearly labeled as an estimate in UI because conversion loss varies by charger & temp.
     */
    public static float estimatedWallWatts(float netPowerW, float conversionEfficiency) {
        if (netPowerW <= 0f) {
            return 0f;
        }
        float clampedEff = Math.max(0.70f, Math.min(0.98f, conversionEfficiency));
        return netPowerW / clampedEff;
    }

    /**
     * Sustained voltage above 5.8V indicates a 2S dual-cell series battery pack.
     */
    public static boolean isDualCellVoltage(int voltageMv) {
        return voltageMv > DUAL_CELL_VOLTAGE_THRESHOLD_MV;
    }

    /**
     * Computes mean, min, max, sag (max - min), and population standard deviation
     * using Welford's numerically stable one-pass algorithm.
     */
    public static VoltageStats calculateVoltageStats(int[] voltagesMv, int count) {
        int safeCount = Math.min(count, voltagesMv == null ? 0 : voltagesMv.length);
        if (safeCount <= 0) {
            return new VoltageStats(0f, 0, 0, 0, 0f, 0);
        }

        double mean = 0.0;
        double m2 = 0.0;
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        int valid = 0;

        for (int i = 0; i < safeCount; i++) {
            int v = voltagesMv[i];
            if (v <= 0) {
                continue;
            }
            valid++;
            if (v < min) {
                min = v;
            }
            if (v > max) {
                max = v;
            }
            double delta = v - mean;
            mean += delta / valid;
            double delta2 = v - mean;
            m2 += delta * delta2;
        }

        if (valid == 0) {
            return new VoltageStats(0f, 0, 0, 0, 0f, 0);
        }

        double variance = m2 / valid;
        return new VoltageStats(
                (float) mean,
                min,
                max,
                max - min,
                (float) Math.sqrt(Math.max(0.0, variance)),
                valid);
    }
}
