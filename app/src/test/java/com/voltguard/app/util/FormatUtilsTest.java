package com.voltguard.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FormatUtilsTest {
    @Test
    public void formatsDurationsClearly() {
        assertEquals("< 1m", FormatUtils.formatDurationMinutes(0L));
        assertEquals("45s", FormatUtils.formatDurationMinutes(45_000L));
        assertEquals("28m", FormatUtils.formatDurationMinutes(28 * 60_000L));
        assertEquals("1h 15m", FormatUtils.formatDurationMinutes(75 * 60_000L));
        assertEquals("2h", FormatUtils.formatDurationMinutes(120 * 60_000L));
    }

    @Test
    public void formatsConfidenceLevels() {
        assertEquals("Low", FormatUtils.formatConfidenceLabel(0));
        assertEquals("Medium", FormatUtils.formatConfidenceLabel(1));
        assertEquals("High", FormatUtils.formatConfidenceLabel(2));
    }

    @Test
    public void formatsChargeCounterCrossCheck() {
        assertEquals("Not reported", FormatUtils.formatCounterDiscrepancy(-1L, 100_000L, 500f));
        String match = FormatUtils.formatCounterDiscrepancy(1_000_000L, 2_000_000L, 1050f);
        assertTrue(match.contains("+1000 mAh"));
        assertTrue(match.contains("5.0% diff"));
    }
}
