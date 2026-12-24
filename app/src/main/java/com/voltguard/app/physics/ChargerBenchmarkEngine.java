package com.voltguard.app.physics;

import java.util.Locale;

/**
 * Scores a 60-second cable/charger benchmark run and returns a plain-English verdict
 * comparing power delivery, voltage stability, and thermal slope against a saved baseline.
 */
public final class ChargerBenchmarkEngine {
    public enum Verdict {
        EXCELLENT,
        GOOD,
        SLOW_OR_DEGRADED_CABLE,
        UNSTABLE_VOLTAGE,
        HEAT_RISK,
        INCONCLUSIVE_HIGH_SOC
    }

    public static final class Input {
        public final float peakWatts;
        public final float sustainedAvgWatts;
        public final float avgVoltageMv;
        public final int voltageSagMv;
        public final float voltageStdDevMv;
        public final float maxTempSlopeCPerMin;
        public final float maxTempC;
        public final int startSocPct;
        /** Pass <= 0 when no baseline profile exists yet. */
        public final float baselineBestAvgWatts;
        public final boolean dualCellSeries;

        public Input(
                float peakWatts,
                float sustainedAvgWatts,
                float avgVoltageMv,
                int voltageSagMv,
                float voltageStdDevMv,
                float maxTempSlopeCPerMin,
                float maxTempC,
                int startSocPct,
                float baselineBestAvgWatts,
                boolean dualCellSeries) {
            this.peakWatts = peakWatts;
            this.sustainedAvgWatts = sustainedAvgWatts;
            this.avgVoltageMv = avgVoltageMv;
            this.voltageSagMv = voltageSagMv;
            this.voltageStdDevMv = voltageStdDevMv;
            this.maxTempSlopeCPerMin = maxTempSlopeCPerMin;
            this.maxTempC = maxTempC;
            this.startSocPct = startSocPct;
            this.baselineBestAvgWatts = baselineBestAvgWatts;
            this.dualCellSeries = dualCellSeries;
        }
    }

    public static final class Result {
        public final int score;
        public final Verdict verdict;
        public final String summary;

        public Result(int score, Verdict verdict, String summary) {
            this.score = Math.max(0, Math.min(100, score));
            this.verdict = verdict;
            this.summary = summary;
        }
    }

    private static final int HIGH_SOC_CUTOFF = 85;
    private static final float HEAT_RISK_SLOPE = 2.0f;
    private static final float HEAT_RISK_TEMP_C = 43.0f;

    private ChargerBenchmarkEngine() {
    }

    public static Result evaluate(Input input) {
        if (input == null) {
            return new Result(0, Verdict.SLOW_OR_DEGRADED_CABLE, "No benchmark data recorded.");
        }

        if (input.startSocPct > HIGH_SOC_CUTOFF) {
            return new Result(
                    0,
                    Verdict.INCONCLUSIVE_HIGH_SOC,
                    "Battery was above 85% where fast charging slows down. Re-test below 75%.");
        }

        float sagLimitMv = input.dualCellSeries ? 600f : 320f;
        float stdDevLimitMv = input.dualCellSeries ? 180f : 95f;

        boolean heatRisk = input.maxTempSlopeCPerMin >= HEAT_RISK_SLOPE
                || input.maxTempC >= HEAT_RISK_TEMP_C;
        boolean unstableVoltage = input.voltageSagMv > sagLimitMv
                || input.voltageStdDevMv > stdDevLimitMv;

        // Power score (0..70)
        float powerRatio;
        if (input.baselineBestAvgWatts > 1.0f) {
            powerRatio = Math.min(1.0f, input.sustainedAvgWatts / input.baselineBestAvgWatts);
        } else {
            // Without a baseline, scale sensibly up to 35W battery-side sustained power.
            powerRatio = Math.min(1.0f, Math.max(0f, input.sustainedAvgWatts) / 35.0f);
        }
        int powerScore = Math.round(powerRatio * 70.0f);

        // Stability score (0..20)
        float sagPenalty = Math.min(1.0f, input.voltageSagMv / (sagLimitMv * 1.5f));
        float stdPenalty = Math.min(1.0f, input.voltageStdDevMv / (stdDevLimitMv * 1.5f));
        int stabilityScore = Math.round((1.0f - Math.max(sagPenalty, stdPenalty)) * 20.0f);

        // Thermal score (0..10)
        float thermalPenalty = Math.min(1.0f, Math.max(0f, input.maxTempSlopeCPerMin) / 2.5f);
        int thermalScore = Math.round((1.0f - thermalPenalty) * 10.0f);

        int totalScore = Math.max(0, Math.min(100, powerScore + stabilityScore + thermalScore));

        if (heatRisk) {
            return new Result(
                    Math.min(totalScore, 55),
                    Verdict.HEAT_RISK,
                    String.format(
                            Locale.US,
                            "Heat risk detected (%.1f°C, +%.2f°C/min). Check cable fit and cooling.",
                            input.maxTempC, input.maxTempSlopeCPerMin));
        }
        if (unstableVoltage) {
            return new Result(
                    Math.min(totalScore, 59),
                    Verdict.UNSTABLE_VOLTAGE,
                    String.format(
                            Locale.US,
                            "Unstable voltage sag (%d mV). Weak adapter or loose cable suspected.",
                            input.voltageSagMv));
        }
        if (input.baselineBestAvgWatts > 1.0f && powerRatio < 0.65f) {
            return new Result(
                    totalScore,
                    Verdict.SLOW_OR_DEGRADED_CABLE,
                    String.format(
                            Locale.US,
                            "Slow/degraded cable suspected (%.1fW avg vs %.1fW baseline).",
                            input.sustainedAvgWatts, input.baselineBestAvgWatts));
        }
        if (input.sustainedAvgWatts < 9.0f) {
            return new Result(
                    totalScore,
                    Verdict.SLOW_OR_DEGRADED_CABLE,
                    String.format(
                            Locale.US,
                            "Very low sustained power (%.1fW). Standard 5V/fake cable likely.",
                            input.sustainedAvgWatts));
        }
        if (totalScore >= 82) {
            return new Result(
                    totalScore,
                    Verdict.EXCELLENT,
                    String.format(
                            Locale.US,
                            "Strong, stable charging (%.1fW avg, %.1fW peak).",
                            input.sustainedAvgWatts, input.peakWatts));
        }
        return new Result(
                totalScore,
                Verdict.GOOD,
                String.format(
                        Locale.US,
                        "Healthy charging speed (%.1fW avg) with normal heat & voltage.",
                        input.sustainedAvgWatts));
    }
}
