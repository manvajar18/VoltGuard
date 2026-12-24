package com.voltguard.app.physics;

/**
 * Numerical trapezoidal Coulomb counter for estimating real battery capacity (mAh)
 * across charging sessions using monotonic elapsedRealtimeNanos() deltas.
 */
public final class CoulombIntegrator {
    public enum Confidence {
        LOW,
        MEDIUM,
        HIGH
    }

    public static final class SessionResult {
        public final float integratedMah;
        public final float netSignedMah;
        public final int startSoc;
        public final int endSoc;
        public final int deltaSoc;
        public final float deltaChargeCounterMah;
        public final float counterDiscrepancyPct;
        public final boolean counterMismatch;
        public final float estimatedFullMah;
        public final float minTempC;
        public final float maxTempC;
        public final int gapCount;
        public final double totalIntegratedSeconds;
        public final Confidence confidence;
        public final boolean eligibleForHealth;

        public SessionResult(
                float integratedMah,
                float netSignedMah,
                int startSoc,
                int endSoc,
                int deltaSoc,
                float deltaChargeCounterMah,
                float counterDiscrepancyPct,
                boolean counterMismatch,
                float estimatedFullMah,
                float minTempC,
                float maxTempC,
                int gapCount,
                double totalIntegratedSeconds,
                Confidence confidence,
                boolean eligibleForHealth) {
            this.integratedMah = integratedMah;
            this.netSignedMah = netSignedMah;
            this.startSoc = startSoc;
            this.endSoc = endSoc;
            this.deltaSoc = deltaSoc;
            this.deltaChargeCounterMah = deltaChargeCounterMah;
            this.counterDiscrepancyPct = counterDiscrepancyPct;
            this.counterMismatch = counterMismatch;
            this.estimatedFullMah = estimatedFullMah;
            this.minTempC = minTempC;
            this.maxTempC = maxTempC;
            this.gapCount = gapCount;
            this.totalIntegratedSeconds = totalIntegratedSeconds;
            this.confidence = confidence;
            this.eligibleForHealth = eligibleForHealth;
        }
    }

    public static final double MAX_GAP_SECONDS = 30.0;
    public static final int MIN_SOC_SPAN_MEDIUM = 35;
    public static final int MIN_SOC_SPAN_HIGH = 50;
    public static final float MIN_HEALTH_TEMP_C = 15.0f;
    public static final float MAX_HEALTH_TEMP_C = 40.0f;
    public static final float COUNTER_MISMATCH_THRESHOLD_PCT = 12.0f;

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private CalibratedSample previous;
    private boolean hasStart = false;
    private int startSoc = 0;
    private int endSoc = 0;
    private long startChargeCounterUah = CalibratedSample.UNKNOWN_CHARGE_COUNTER;
    private long endChargeCounterUah = CalibratedSample.UNKNOWN_CHARGE_COUNTER;
    private double integratedChargeMah = 0.0;
    private double netSignedMah = 0.0;
    private double totalIntegratedSeconds = 0.0;
    private float minTempC = Float.MAX_VALUE;
    private float maxTempC = -Float.MAX_VALUE;
    private int gapCount = 0;

    public void reset() {
        previous = null;
        hasStart = false;
        startSoc = 0;
        endSoc = 0;
        startChargeCounterUah = CalibratedSample.UNKNOWN_CHARGE_COUNTER;
        endChargeCounterUah = CalibratedSample.UNKNOWN_CHARGE_COUNTER;
        integratedChargeMah = 0.0;
        netSignedMah = 0.0;
        totalIntegratedSeconds = 0.0;
        minTempC = Float.MAX_VALUE;
        maxTempC = -Float.MAX_VALUE;
        gapCount = 0;
    }

    public void addSample(CalibratedSample sample) {
        if (sample == null) {
            return;
        }

        float tempC = sample.getTempC();
        if (tempC < minTempC) {
            minTempC = tempC;
        }
        if (tempC > maxTempC) {
            maxTempC = tempC;
        }

        if (!hasStart) {
            hasStart = true;
            startSoc = sample.socPct;
            endSoc = sample.socPct;
            startChargeCounterUah = sample.chargeCounterUah;
            endChargeCounterUah = sample.chargeCounterUah;
            previous = sample;
            return;
        }

        double dtSeconds = (sample.elapsedNanos - previous.elapsedNanos) / NANOS_PER_SECOND;
        if (dtSeconds <= 0.0) {
            // Ignore duplicate or out-of-order monotonic timestamps.
            return;
        }

        endSoc = sample.socPct;
        if (sample.isValidChargeCounter()) {
            if (startChargeCounterUah < 0L) {
                startChargeCounterUah = sample.chargeCounterUah;
            }
            endChargeCounterUah = sample.chargeCounterUah;
        }

        if (dtSeconds > MAX_GAP_SECONDS) {
            gapCount++;
            previous = sample;
            return;
        }

        double iPrevPos = Math.max(0.0, previous.currentMa);
        double iCurrPos = Math.max(0.0, sample.currentMa);
        integratedChargeMah += ((iPrevPos + iCurrPos) * 0.5) * (dtSeconds / 3600.0);
        netSignedMah += ((previous.currentMa + sample.currentMa) * 0.5) * (dtSeconds / 3600.0);
        totalIntegratedSeconds += dtSeconds;
        previous = sample;
    }

    public double getIntegratedMah() {
        return integratedChargeMah;
    }

    public int getGapCount() {
        return gapCount;
    }

    public SessionResult buildResult() {
        if (!hasStart) {
            return new SessionResult(
                    0f, 0f, 0, 0, 0, -1f, -1f, false, 0f, 0f, 0f, 0, 0.0, Confidence.LOW, false);
        }

        int deltaSoc = endSoc - startSoc;
        float estimatedFullMah = (deltaSoc > 0 && integratedChargeMah > 0.0)
                ? (float) (integratedChargeMah / (deltaSoc / 100.0))
                : 0f;

        float deltaCounterMah = -1f;
        float discrepancyPct = -1f;
        boolean counterMismatch = false;

        if (startChargeCounterUah >= 0L && endChargeCounterUah >= startChargeCounterUah) {
            deltaCounterMah = (endChargeCounterUah - startChargeCounterUah) / 1000.0f;
            if (deltaCounterMah > 50f && integratedChargeMah > 50.0) {
                discrepancyPct = (float) (Math.abs(integratedChargeMah - deltaCounterMah)
                        / deltaCounterMah * 100.0);
                counterMismatch = discrepancyPct > COUNTER_MISMATCH_THRESHOLD_PCT;
            }
        }

        boolean tempOk = minTempC >= MIN_HEALTH_TEMP_C && maxTempC <= MAX_HEALTH_TEMP_C;
        boolean spanMedium = deltaSoc >= MIN_SOC_SPAN_MEDIUM;
        boolean spanHigh = deltaSoc >= MIN_SOC_SPAN_HIGH;

        Confidence confidence;
        boolean eligible;
        if (!spanMedium || !tempOk || integratedChargeMah <= 0.0 || gapCount > 3) {
            confidence = Confidence.LOW;
            eligible = false;
        } else if (spanHigh && gapCount <= 1 && !counterMismatch) {
            confidence = Confidence.HIGH;
            eligible = true;
        } else {
            confidence = Confidence.MEDIUM;
            eligible = true;
        }

        return new SessionResult(
                (float) integratedChargeMah,
                (float) netSignedMah,
                startSoc,
                endSoc,
                deltaSoc,
                deltaCounterMah,
                discrepancyPct,
                counterMismatch,
                estimatedFullMah,
                minTempC,
                maxTempC,
                gapCount,
                totalIntegratedSeconds,
                confidence,
                eligible);
    }
}
