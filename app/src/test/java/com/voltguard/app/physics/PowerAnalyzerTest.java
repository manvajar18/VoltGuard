package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PowerAnalyzerTest {
    @Test
    public void computesSingleAndDualCellPower() {
        assertEquals(12.6f, PowerAnalyzer.netPowerWatts(3000f, 4200), 0.001f);
        assertEquals(50.4f, PowerAnalyzer.netPowerWatts(6000f, 8400), 0.001f);
        assertFalse(PowerAnalyzer.isDualCellVoltage(4350));
        assertTrue(PowerAnalyzer.isDualCellVoltage(8400));
    }

    @Test
    public void clampsEfficiencyForEstimatedWallPower() {
        assertEquals(20.0f, PowerAnalyzer.estimatedWallWatts(17.6f, 0.88f), 0.01f);
        assertEquals(0.0f, PowerAnalyzer.estimatedWallWatts(-5.0f, 0.88f), 0.001f);
        assertEquals(10.0f / 0.70f, PowerAnalyzer.estimatedWallWatts(10.0f, 0.2f), 0.01f);
    }

    @Test
    public void computesVoltageStatsAndSagAccurately() {
        int[] samples = {4000, 4100, 4200, 4300, 4400};
        PowerAnalyzer.VoltageStats stats = PowerAnalyzer.calculateVoltageStats(samples, samples.length);
        assertEquals(4200.0f, stats.avgMv, 0.01f);
        assertEquals(4000, stats.minMv);
        assertEquals(4400, stats.maxMv);
        assertEquals(400, stats.sagMv);
        assertEquals(141.421f, stats.stdDevMv, 0.1f);
        assertEquals(5, stats.sampleCount);
    }

    @Test
    public void handlesEmptyVoltageArray() {
        PowerAnalyzer.VoltageStats stats = PowerAnalyzer.calculateVoltageStats(new int[0], 0);
        assertEquals(0, stats.sampleCount);
        assertEquals(0, stats.sagMv);
    }
}
