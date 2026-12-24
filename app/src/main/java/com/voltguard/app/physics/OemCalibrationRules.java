package com.voltguard.app.physics;

import java.util.Arrays;

/**
 * Pure-Java OEM calibration state machine for BatteryManager current units (uA vs mA),
 * polarity sign convention (+ charging, - discharging), and 2S dual-cell pack detection.
 *
 * <p>No Android imports so all calibration logic runs directly in JVM unit tests.
 */
public final class OemCalibrationRules {
    public enum UnitMode {
        UNKNOWN,
        MICRO_AMPS,
        MILLI_AMPS
    }

    public enum SignMode {
        UNKNOWN,
        POSITIVE_WHEN_CHARGING,
        NEGATIVE_WHEN_CHARGING
    }

    public enum Status {
        CALIBRATING,
        AUTO_LOCKED,
        MANUAL_OVERRIDE
    }

    public static final class Snapshot {
        public final UnitMode unitMode;
        public final SignMode signMode;
        public final boolean dualCellSeries;
        public final Status status;
        public final int sampleCount;

        public Snapshot(
                UnitMode unitMode,
                SignMode signMode,
                boolean dualCellSeries,
                Status status,
                int sampleCount) {
            this.unitMode = unitMode;
            this.signMode = signMode;
            this.dualCellSeries = dualCellSeries;
            this.status = status;
            this.sampleCount = sampleCount;
        }
    }

    private static final float MICRO_AMP_THRESHOLD = 20_000f;
    private static final float MILLI_AMP_MAX_PLAUSIBLE = 15_000f;
    private static final float MIN_SIGN_CHECK_MA = 50f;
    private static final int MIN_UNIT_SAMPLES = 8;
    private static final int MIN_SIGN_CONSECUTIVE = 5;
    private static final int MIN_DUAL_CELL_CONSECUTIVE = 5;
    private static final int CONTRADICTION_UNLOCK_COUNT = 30;
    private static final int MEDIAN_WINDOW_SIZE = 15;
    private static final int TRICKLE_SOC_GUARD = 95;

    private final float[] absCurrentWindow = new float[MEDIAN_WINDOW_SIZE];
    private final float[] sortScratch = new float[MEDIAN_WINDOW_SIZE];
    private int windowWriteIdx = 0;
    private int windowCount = 0;

    private UnitMode unitMode = UnitMode.UNKNOWN;
    private SignMode signMode = SignMode.UNKNOWN;
    private boolean dualCellSeries = false;
    private boolean manualOverride = false;

    private int signPositiveVotes = 0;
    private int signNegativeVotes = 0;
    private int dualCellConsecutive = 0;
    private int unitContradictionCount = 0;
    private int totalSamples = 0;

    /**
     * Loads a previously locked calibration profile (e.g., from SharedPreferences).
     */
    public void restoreLocked(
            UnitMode savedUnit,
            SignMode savedSign,
            boolean savedDualCell,
            boolean isManualOverride) {
        this.unitMode = savedUnit != null ? savedUnit : UnitMode.UNKNOWN;
        this.signMode = savedSign != null ? savedSign : SignMode.UNKNOWN;
        this.dualCellSeries = savedDualCell;
        this.manualOverride = isManualOverride;
        this.unitContradictionCount = 0;
        this.signPositiveVotes = 0;
        this.signNegativeVotes = 0;
        this.dualCellConsecutive = savedDualCell ? MIN_DUAL_CELL_CONSECUTIVE : 0;
    }

    /**
     * Resets learned state back to live auto-calibration.
     */
    public void resetAuto() {
        unitMode = UnitMode.UNKNOWN;
        signMode = SignMode.UNKNOWN;
        dualCellSeries = false;
        manualOverride = false;
        windowWriteIdx = 0;
        windowCount = 0;
        signPositiveVotes = 0;
        signNegativeVotes = 0;
        dualCellConsecutive = 0;
        unitContradictionCount = 0;
        totalSamples = 0;
    }

    /**
     * Feeds one raw OS reading and returns the normalized CalibratedSample.
     */
    public CalibratedSample process(
            long elapsedNanos,
            int socPct,
            long rawCurrentValue,
            boolean currentSupported,
            int voltageMv,
            int tempTenthsC,
            boolean charging,
            boolean pluggedIn,
            long chargeCounterUah) {
        totalSamples++;

        if (PowerAnalyzer.isDualCellVoltage(voltageMv)) {
            dualCellConsecutive++;
            if (dualCellConsecutive >= MIN_DUAL_CELL_CONSECUTIVE) {
                dualCellSeries = true;
            }
        } else if (voltageMv > 0) {
            dualCellConsecutive = 0;
        }

        float calibratedMa = 0f;
        if (currentSupported && rawCurrentValue != 0L) {
            float absRaw = Math.abs((float) rawCurrentValue);
            pushAbsCurrent(absRaw);

            if (!manualOverride) {
                updateUnitMode(absRaw, socPct);
            }

            float magnitudeMa = convertToMilliAmps(absRaw);

            if (!manualOverride && magnitudeMa >= MIN_SIGN_CHECK_MA) {
                updateSignMode(rawCurrentValue > 0L, charging, pluggedIn);
            }

            calibratedMa = applySign(rawCurrentValue, magnitudeMa, charging);
        }

        return new CalibratedSample(
                elapsedNanos,
                socPct,
                calibratedMa,
                voltageMv,
                tempTenthsC,
                charging,
                dualCellSeries,
                chargeCounterUah);
    }

    public Snapshot getSnapshot() {
        Status status;
        if (manualOverride) {
            status = Status.MANUAL_OVERRIDE;
        } else if (unitMode != UnitMode.UNKNOWN && signMode != SignMode.UNKNOWN) {
            status = Status.AUTO_LOCKED;
        } else {
            status = Status.CALIBRATING;
        }
        return new Snapshot(unitMode, signMode, dualCellSeries, status, totalSamples);
    }

    private void pushAbsCurrent(float absRaw) {
        absCurrentWindow[windowWriteIdx] = absRaw;
        windowWriteIdx = (windowWriteIdx + 1) % MEDIAN_WINDOW_SIZE;
        if (windowCount < MEDIAN_WINDOW_SIZE) {
            windowCount++;
        }
    }

    private void updateUnitMode(float absRaw, int socPct) {
        if (unitMode == UnitMode.UNKNOWN) {
            if (windowCount >= MIN_UNIT_SAMPLES) {
                float median = computeWindowMedian();
                if (median > MICRO_AMP_THRESHOLD) {
                    unitMode = UnitMode.MICRO_AMPS;
                } else if (median <= MILLI_AMP_MAX_PLAUSIBLE) {
                    unitMode = UnitMode.MILLI_AMPS;
                }
            }
            return;
        }

        // Hysteresis guard: protect locked uA devices from false flip during trickle charge.
        if (unitMode == UnitMode.MICRO_AMPS && socPct < TRICKLE_SOC_GUARD && absRaw <= MILLI_AMP_MAX_PLAUSIBLE) {
            unitContradictionCount++;
            if (unitContradictionCount >= CONTRADICTION_UNLOCK_COUNT) {
                unitMode = UnitMode.MILLI_AMPS;
                unitContradictionCount = 0;
            }
        } else if (unitMode == UnitMode.MILLI_AMPS && absRaw > MICRO_AMP_THRESHOLD) {
            unitContradictionCount++;
            if (unitContradictionCount >= CONTRADICTION_UNLOCK_COUNT) {
                unitMode = UnitMode.MICRO_AMPS;
                unitContradictionCount = 0;
            }
        } else {
            unitContradictionCount = 0;
        }
    }

    private void updateSignMode(boolean rawPositive, boolean charging, boolean pluggedIn) {
        if (signMode != SignMode.UNKNOWN) {
            return;
        }

        boolean matchesPositiveConvention;
        if (charging) {
            matchesPositiveConvention = rawPositive;
        } else if (!pluggedIn) {
            matchesPositiveConvention = !rawPositive;
        } else {
            // Plugged in but not actively charging (e.g., full/paused): do not vote.
            return;
        }

        if (matchesPositiveConvention) {
            signPositiveVotes++;
            signNegativeVotes = 0;
            if (signPositiveVotes >= MIN_SIGN_CONSECUTIVE) {
                signMode = SignMode.POSITIVE_WHEN_CHARGING;
            }
        } else {
            signNegativeVotes++;
            signPositiveVotes = 0;
            if (signNegativeVotes >= MIN_SIGN_CONSECUTIVE) {
                signMode = SignMode.NEGATIVE_WHEN_CHARGING;
            }
        }
    }

    private float convertToMilliAmps(float absRaw) {
        if (unitMode == UnitMode.MICRO_AMPS) {
            return absRaw / 1000.0f;
        }
        if (unitMode == UnitMode.MILLI_AMPS) {
            return absRaw;
        }
        // Best-effort provisional conversion while calibrating.
        return absRaw > MICRO_AMP_THRESHOLD ? absRaw / 1000.0f : absRaw;
    }

    private float applySign(long rawCurrentValue, float magnitudeMa, boolean charging) {
        if (signMode == SignMode.POSITIVE_WHEN_CHARGING) {
            return rawCurrentValue >= 0L ? magnitudeMa : -magnitudeMa;
        }
        if (signMode == SignMode.NEGATIVE_WHEN_CHARGING) {
            return rawCurrentValue >= 0L ? -magnitudeMa : magnitudeMa;
        }
        // Provisional sign while calibrating follows OS charging status.
        return charging ? magnitudeMa : -magnitudeMa;
    }

    private float computeWindowMedian() {
        System.arraycopy(absCurrentWindow, 0, sortScratch, 0, windowCount);
        Arrays.sort(sortScratch, 0, windowCount);
        int mid = windowCount / 2;
        if (windowCount % 2 == 1) {
            return sortScratch[mid];
        }
        return (sortScratch[mid - 1] + sortScratch[mid]) * 0.5f;
    }
}
