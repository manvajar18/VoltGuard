package com.voltguard.app.util;

import java.util.List;
import java.util.Locale;

/**
 * Pure-Java CSV serializer for charge session telemetry exports.
 * Zero Android imports so formatting and escaping are unit-tested on the JVM.
 */
public final class CsvFormatter {
    public static final class SampleRow {
        public final long elapsedMs;
        public final int socPct;
        public final float currentMa;
        public final int voltageMv;
        public final float powerW;
        public final int tempTenthsC;
        public final float tempSlopeCPerMin;
        public final int status;
        public final int pluggedType;

        public SampleRow(
                long elapsedMs,
                int socPct,
                float currentMa,
                int voltageMv,
                float powerW,
                int tempTenthsC,
                float tempSlopeCPerMin,
                int status,
                int pluggedType) {
            this.elapsedMs = elapsedMs;
            this.socPct = socPct;
            this.currentMa = currentMa;
            this.voltageMv = voltageMv;
            this.powerW = powerW;
            this.tempTenthsC = tempTenthsC;
            this.tempSlopeCPerMin = tempSlopeCPerMin;
            this.status = status;
            this.pluggedType = pluggedType;
        }
    }

    private CsvFormatter() {
    }

    public static String buildSessionCsv(
            long sessionId,
            int startSoc,
            int endSoc,
            float integratedMah,
            float estimatedFullMah,
            float peakWatts,
            float avgWatts,
            float maxTempC,
            boolean dualCell,
            List<SampleRow> rows) {
        StringBuilder sb = new StringBuilder(Math.max(256, (rows == null ? 0 : rows.size()) * 64));
        sb.append(String.format(
                Locale.US,
                "# VoltSecurity session=%d start_soc=%d end_soc=%d integrated_mah=%.1f est_full_mah=%.1f peak_w=%.2f avg_w=%.2f max_temp_c=%.1f dual_cell=%b\n",
                sessionId,
                startSoc,
                endSoc,
                integratedMah,
                estimatedFullMah,
                peakWatts,
                avgWatts,
                maxTempC,
                dualCell));
        sb.append("elapsed_s,soc_pct,current_ma,voltage_mv,power_w,temp_c,slope_c_per_min,status,plugged_type\n");

        if (rows != null) {
            for (SampleRow r : rows) {
                sb.append(String.format(
                        Locale.US,
                        "%.1f,%d,%.1f,%d,%.3f,%.1f,%.3f,%d,%d\n",
                        r.elapsedMs / 1000.0,
                        r.socPct,
                        r.currentMa,
                        r.voltageMv,
                        r.powerW,
                        r.tempTenthsC / 10.0f,
                        r.tempSlopeCPerMin,
                        r.status,
                        r.pluggedType));
            }
        }
        return sb.toString();
    }

    public static String verdictToLabel(String verdictName) {
        if (verdictName == null) {
            return "Unknown";
        }
        switch (verdictName) {
            case "EXCELLENT":
                return "Excellent";
            case "GOOD":
                return "Good";
            case "SLOW_OR_DEGRADED_CABLE":
                return "Slow cable";
            case "UNSTABLE_VOLTAGE":
                return "Unstable voltage";
            case "HEAT_RISK":
                return "Heat risk";
            case "INCONCLUSIVE_HIGH_SOC":
                return "High SoC";
            default:
                return verdictName;
        }
    }
}
