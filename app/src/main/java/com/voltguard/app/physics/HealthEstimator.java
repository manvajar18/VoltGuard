package com.voltguard.app.physics;

import java.util.Arrays;
import java.util.List;

/**
 * Estimates real remaining battery health % from multiple qualifying charge sessions
 * using a trimmed rolling median and MAD-based uncertainty band.
 */
public final class HealthEstimator {
    public static final class HealthEstimate {
        public final float estimatedMah;
        public final float healthPct;
        public final float uncertaintyPct;
        public final int sessionCount;
        public final CoulombIntegrator.Confidence confidence;
        public final boolean needsCalibration;
        public final boolean hasData;

        public HealthEstimate(
                float estimatedMah,
                float healthPct,
                float uncertaintyPct,
                int sessionCount,
                CoulombIntegrator.Confidence confidence,
                boolean needsCalibration,
                boolean hasData) {
            this.estimatedMah = estimatedMah;
            this.healthPct = healthPct;
            this.uncertaintyPct = uncertaintyPct;
            this.sessionCount = sessionCount;
            this.confidence = confidence;
            this.needsCalibration = needsCalibration;
            this.hasData = hasData;
        }
    }

    private static final int MAX_ROLLING_SESSIONS = 10;
    private static final int MIN_TRIM_SESSIONS = 5;
    private static final float MIN_HONEST_UNCERTAINTY_PCT = 2.0f;
    private static final float OVER_CAPACITY_WARN_PCT = 104.0f;
    private static final float UNDER_CAPACITY_WARN_PCT = 40.0f;

    private HealthEstimator() {
    }

    /**
     * @param sessionFullCapacitiesMah Chronological list (oldest -> newest) of eligible session estimates.
     * @param designCapacityMah        Factory rated battery capacity in mAh.
     */
    public static HealthEstimate estimate(
            List<Float> sessionFullCapacitiesMah, float designCapacityMah) {
        if (designCapacityMah <= 100f
                || sessionFullCapacitiesMah == null
                || sessionFullCapacitiesMah.isEmpty()) {
            return new HealthEstimate(
                    0f, 0f, 0f, 0, CoulombIntegrator.Confidence.LOW, false, false);
        }

        int total = sessionFullCapacitiesMah.size();
        int startIdx = Math.max(0, total - MAX_ROLLING_SESSIONS);
        float[] valid = new float[total - startIdx];
        int validCount = 0;

        for (int i = startIdx; i < total; i++) {
            Float v = sessionFullCapacitiesMah.get(i);
            if (v != null && !v.isNaN() && !v.isInfinite() && v > 200f) {
                valid[validCount++] = v;
            }
        }

        if (validCount == 0) {
            return new HealthEstimate(
                    0f, 0f, 0f, 0, CoulombIntegrator.Confidence.LOW, false, false);
        }

        Arrays.sort(valid, 0, validCount);

        int trimStart = 0;
        int trimEnd = validCount;
        if (validCount >= MIN_TRIM_SESSIONS) {
            // Trim single lowest and single highest outlier session.
            trimStart = 1;
            trimEnd = validCount - 1;
        }

        float medianMah = computeMedian(valid, trimStart, trimEnd);
        float healthPct = (medianMah / designCapacityMah) * 100.0f;

        // Median Absolute Deviation (MAD) scaled for honest ±% uncertainty.
        int trimmedLen = trimEnd - trimStart;
        float[] absDevs = new float[trimmedLen];
        for (int i = 0; i < trimmedLen; i++) {
            absDevs[i] = Math.abs(valid[trimStart + i] - medianMah);
        }
        Arrays.sort(absDevs, 0, trimmedLen);
        float madMah = computeMedian(absDevs, 0, trimmedLen);
        float madPct = (madMah / designCapacityMah) * 100.0f;
        float uncertaintyPct = Math.max(MIN_HONEST_UNCERTAINTY_PCT, madPct * 1.4826f);

        CoulombIntegrator.Confidence confidence;
        if (validCount >= 5 && uncertaintyPct <= 4.0f) {
            confidence = CoulombIntegrator.Confidence.HIGH;
        } else if (validCount >= 2) {
            confidence = CoulombIntegrator.Confidence.MEDIUM;
        } else {
            confidence = CoulombIntegrator.Confidence.LOW;
        }

        boolean needsCalibration =
                healthPct > OVER_CAPACITY_WARN_PCT || healthPct < UNDER_CAPACITY_WARN_PCT;

        return new HealthEstimate(
                medianMah,
                healthPct,
                uncertaintyPct,
                validCount,
                confidence,
                needsCalibration,
                true);
    }

    private static float computeMedian(float[] sorted, int startInclusive, int endExclusive) {
        int len = endExclusive - startInclusive;
        int mid = startInclusive + len / 2;
        if (len % 2 == 1) {
            return sorted[mid];
        }
        return (sorted[mid - 1] + sorted[mid]) * 0.5f;
    }
}
