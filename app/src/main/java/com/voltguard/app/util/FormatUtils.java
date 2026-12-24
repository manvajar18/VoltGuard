package com.voltguard.app.util;

import java.util.Locale;

/**
 * Shared pure-Java display formatters keeping units and decimal precision consistent across tabs.
 */
public final class FormatUtils {
    private FormatUtils() {
    }

    public static String formatDurationMinutes(long durationMs) {
        if (durationMs <= 0L) {
            return "< 1m";
        }
        long totalSeconds = durationMs / 1000L;
        if (totalSeconds < 60L) {
            return totalSeconds + "s";
        }
        long minutes = Math.round(totalSeconds / 60.0);
        if (minutes < 60L) {
            return minutes + "m";
        }
        long hours = minutes / 60L;
        long remMin = minutes % 60L;
        return remMin > 0L ? (hours + "h " + remMin + "m") : (hours + "h");
    }

    public static String formatConfidenceLabel(int confidenceScore) {
        switch (confidenceScore) {
            case 2:
                return "High";
            case 1:
                return "Medium";
            default:
                return "Low";
        }
    }

    public static String formatWatts(float watts) {
        return String.format(Locale.US, "%.1f W", watts);
    }

    public static String formatMah(float mah) {
        return String.format(Locale.US, "%.0f mAh", mah);
    }

    public static String formatCounterDiscrepancy(
            long startUah, long endUah, float integratedMah) {
        if (startUah < 0L || endUah < startUah) {
            return "Not reported";
        }
        float counterMah = (endUah - startUah) / 1000.0f;
        if (counterMah <= 10f || integratedMah <= 10f) {
            return String.format(Locale.US, "+%.0f mAh (too short)", counterMah);
        }
        float pctDiff = Math.abs(integratedMah - counterMah) / counterMah * 100.0f;
        return String.format(Locale.US, "+%.0f mAh (%.1f%% diff)", counterMah, pctDiff);
    }
}
