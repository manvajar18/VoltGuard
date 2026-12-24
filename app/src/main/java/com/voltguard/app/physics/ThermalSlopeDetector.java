package com.voltguard.app.physics;

/**
 * Ordinary Least-Squares (OLS) sliding-window thermal slope (dT/dt in C/min) detector
 * with hold-time debouncing, hysteresis recovery, and alert snooze cooldown.
 *
 * <p>Uses fixed primitive circular arrays for zero GC allocations per telemetry tick.
 */
public final class ThermalSlopeDetector {
    public enum Level {
        NORMAL,
        WATCH,
        WARNING,
        CRITICAL
    }

    public static final class Thresholds {
        public final float watchTempC;
        public final float watchSlopeCPerMin;
        public final float warnTempC;
        public final float warnSlopeCPerMin;
        public final float criticalTempC;
        public final float criticalSlopeCPerMin;
        public final double watchWarnHoldSeconds;
        public final double criticalHoldSeconds;
        public final float hysteresisTempDropC;
        public final float hysteresisSlopeDropCPerMin;
        public final double criticalCooldownSeconds;

        public Thresholds(
                float watchTempC,
                float watchSlopeCPerMin,
                float warnTempC,
                float warnSlopeCPerMin,
                float criticalTempC,
                float criticalSlopeCPerMin,
                double watchWarnHoldSeconds,
                double criticalHoldSeconds,
                float hysteresisTempDropC,
                float hysteresisSlopeDropCPerMin,
                double criticalCooldownSeconds) {
            this.watchTempC = watchTempC;
            this.watchSlopeCPerMin = watchSlopeCPerMin;
            this.warnTempC = warnTempC;
            this.warnSlopeCPerMin = warnSlopeCPerMin;
            this.criticalTempC = criticalTempC;
            this.criticalSlopeCPerMin = criticalSlopeCPerMin;
            this.watchWarnHoldSeconds = watchWarnHoldSeconds;
            this.criticalHoldSeconds = criticalHoldSeconds;
            this.hysteresisTempDropC = hysteresisTempDropC;
            this.hysteresisSlopeDropCPerMin = hysteresisSlopeDropCPerMin;
            this.criticalCooldownSeconds = criticalCooldownSeconds;
        }

        public static Thresholds defaults() {
            return new Thresholds(
                    40.0f, 0.8f,
                    43.0f, 1.5f,
                    45.0f, 2.5f,
                    60.0, 45.0,
                    1.5f, 0.3f,
                    300.0);
        }
    }

    public static final class Reading {
        public final float tempC;
        public final float slope60sCPerMin;
        public final float slope180sCPerMin;
        public final Level level;
        public final boolean criticalAlertDue;

        public Reading(
                float tempC,
                float slope60sCPerMin,
                float slope180sCPerMin,
                Level level,
                boolean criticalAlertDue) {
            this.tempC = tempC;
            this.slope60sCPerMin = slope60sCPerMin;
            this.slope180sCPerMin = slope180sCPerMin;
            this.level = level;
            this.criticalAlertDue = criticalAlertDue;
        }
    }

    private static final double FAST_WINDOW_SEC = 60.0;
    private static final double SLOW_WINDOW_SEC = 180.0;
    private static final double MIN_SPAN_SEC = 15.0;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private final int capacity;
    private final double[] timesSec;
    private final double[] tempsC;
    private int writeIdx = 0;
    private int count = 0;

    private boolean hasOrigin = false;
    private long originNanos = 0L;

    private Thresholds thresholds;
    private Level currentLevel = Level.NORMAL;
    private Level pendingLevel = Level.NORMAL;
    private double pendingStartSec = 0.0;
    private double lastCriticalAlertSec = Double.NEGATIVE_INFINITY;

    public ThermalSlopeDetector() {
        this(Thresholds.defaults(), 360);
    }

    public ThermalSlopeDetector(Thresholds thresholds, int bufferCapacity) {
        this.thresholds = thresholds != null ? thresholds : Thresholds.defaults();
        this.capacity = Math.max(32, bufferCapacity);
        this.timesSec = new double[this.capacity];
        this.tempsC = new double[this.capacity];
    }

    public void setThresholds(Thresholds thresholds) {
        this.thresholds = thresholds != null ? thresholds : Thresholds.defaults();
    }

    public void reset() {
        writeIdx = 0;
        count = 0;
        hasOrigin = false;
        originNanos = 0L;
        currentLevel = Level.NORMAL;
        pendingLevel = Level.NORMAL;
        pendingStartSec = 0.0;
        lastCriticalAlertSec = Double.NEGATIVE_INFINITY;
    }

    public void snoozeCritical(long elapsedNanos) {
        if (!hasOrigin) {
            return;
        }
        lastCriticalAlertSec = (elapsedNanos - originNanos) / NANOS_PER_SECOND;
    }

    public Reading addSample(long elapsedNanos, int tempTenthsC) {
        if (!hasOrigin) {
            hasOrigin = true;
            originNanos = elapsedNanos;
        }
        double tSec = (elapsedNanos - originNanos) / NANOS_PER_SECOND;
        if (count > 0) {
            int lastIdx = (writeIdx - 1 + capacity) % capacity;
            if (tSec <= timesSec[lastIdx]) {
                // Ignore duplicate or out-of-order timestamps.
                return new Reading(
                        (float) tempsC[lastIdx],
                        computeSlope(timesSec[lastIdx], FAST_WINDOW_SEC),
                        computeSlope(timesSec[lastIdx], SLOW_WINDOW_SEC),
                        currentLevel,
                        false);
            }
        }

        double tempC = tempTenthsC / 10.0;
        timesSec[writeIdx] = tSec;
        tempsC[writeIdx] = tempC;
        writeIdx = (writeIdx + 1) % capacity;
        if (count < capacity) {
            count++;
        }

        float slope60 = computeSlope(tSec, FAST_WINDOW_SEC);
        float slope180 = computeSlope(tSec, SLOW_WINDOW_SEC);
        float controlSlope = Math.max(slope60, slope180);

        Level candidate = evaluateCandidate((float) tempC, controlSlope);
        updateLevelWithHold(candidate, tSec);

        boolean alertDue = false;
        if (currentLevel == Level.CRITICAL
                && (tSec - lastCriticalAlertSec) >= thresholds.criticalCooldownSeconds) {
            lastCriticalAlertSec = tSec;
            alertDue = true;
        }

        return new Reading((float) tempC, slope60, slope180, currentLevel, alertDue);
    }

    private float computeSlope(double nowSec, double windowSec) {
        if (count < 3) {
            return 0f;
        }
        double cutoff = nowSec - windowSec;
        int n = 0;
        double minT = Double.MAX_VALUE;
        double maxT = -Double.MAX_VALUE;
        double sumT = 0.0;
        double sumY = 0.0;

        // First pass over window to subtract mean time for numerical stability.
        for (int i = 0; i < count; i++) {
            int idx = (writeIdx - 1 - i + capacity) % capacity;
            double t = timesSec[idx];
            if (t < cutoff) {
                break;
            }
            n++;
            if (t < minT) {
                minT = t;
            }
            if (t > maxT) {
                maxT = t;
            }
            sumT += t;
            sumY += tempsC[idx];
        }

        if (n < 3 || (maxT - minT) < MIN_SPAN_SEC) {
            return 0f;
        }

        double meanT = sumT / n;
        double meanY = sumY / n;
        double sXX = 0.0;
        double sXY = 0.0;

        for (int i = 0; i < n; i++) {
            int idx = (writeIdx - 1 - i + capacity) % capacity;
            double dt = timesSec[idx] - meanT;
            double dy = tempsC[idx] - meanY;
            sXX += dt * dt;
            sXY += dt * dy;
        }

        if (sXX <= 1e-9) {
            return 0f;
        }
        return (float) ((sXY / sXX) * 60.0);
    }

    private Level evaluateCandidate(float tempC, float slopeCPerMin) {
        if (tempC >= thresholds.criticalTempC || slopeCPerMin >= thresholds.criticalSlopeCPerMin) {
            return Level.CRITICAL;
        }
        if (tempC >= thresholds.warnTempC || slopeCPerMin >= thresholds.warnSlopeCPerMin) {
            return Level.WARNING;
        }
        if (tempC >= thresholds.watchTempC || slopeCPerMin >= thresholds.watchSlopeCPerMin) {
            return Level.WATCH;
        }

        // Hysteresis check before dropping back down from an active elevated state.
        if (currentLevel != Level.NORMAL) {
            if (tempC > (thresholds.watchTempC - thresholds.hysteresisTempDropC)
                    || slopeCPerMin > (thresholds.watchSlopeCPerMin - thresholds.hysteresisSlopeDropCPerMin)) {
                return Level.WATCH;
            }
        }
        return Level.NORMAL;
    }

    private void updateLevelWithHold(Level candidate, double nowSec) {
        if (candidate == currentLevel) {
            pendingLevel = currentLevel;
            return;
        }

        if (candidate != pendingLevel) {
            pendingLevel = candidate;
            pendingStartSec = nowSec;
            return;
        }

        double elapsedHold = nowSec - pendingStartSec;
        double requiredHold;
        if (candidate.ordinal() > currentLevel.ordinal()) {
            requiredHold = (candidate == Level.CRITICAL)
                    ? thresholds.criticalHoldSeconds
                    : thresholds.watchWarnHoldSeconds;
        } else {
            // Faster calm recovery once hysteresis condition is met.
            requiredHold = 15.0;
        }

        if (elapsedHold >= requiredHold) {
            currentLevel = candidate;
        }
    }

    public Level getCurrentLevel() {
        return currentLevel;
    }
}
