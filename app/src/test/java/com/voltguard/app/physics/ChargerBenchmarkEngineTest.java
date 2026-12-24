package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ChargerBenchmarkEngineTest {
    @Test
    public void ranksOriginalFastCableAsExcellentAndCheapCableAsSlow() {
        ChargerBenchmarkEngine.Result fast = ChargerBenchmarkEngine.evaluate(
                new ChargerBenchmarkEngine.Input(
                        38.0f, 34.0f, 4150f, 90, 22f, 0.6f, 36.5f, 40, 35.0f, false));
        assertEquals(ChargerBenchmarkEngine.Verdict.EXCELLENT, fast.verdict);
        assertTrue(fast.score >= 82);

        ChargerBenchmarkEngine.Result slow = ChargerBenchmarkEngine.evaluate(
                new ChargerBenchmarkEngine.Input(
                        12.0f, 10.5f, 4020f, 120, 30f, 0.4f, 33.0f, 40, 35.0f, false));
        assertEquals(ChargerBenchmarkEngine.Verdict.SLOW_OR_DEGRADED_CABLE, slow.verdict);
        assertTrue(slow.score < fast.score);
    }

    @Test
    public void flagsHeatRiskUnstableVoltageAndHighSoc() {
        ChargerBenchmarkEngine.Result hot = ChargerBenchmarkEngine.evaluate(
                new ChargerBenchmarkEngine.Input(
                        30.0f, 26.0f, 4150f, 100, 25f, 2.4f, 43.8f, 35, 30.0f, false));
        assertEquals(ChargerBenchmarkEngine.Verdict.HEAT_RISK, hot.verdict);

        ChargerBenchmarkEngine.Result unstable = ChargerBenchmarkEngine.evaluate(
                new ChargerBenchmarkEngine.Input(
                        24.0f, 20.0f, 4050f, 420, 110f, 0.5f, 35.0f, 35, 25.0f, false));
        assertEquals(ChargerBenchmarkEngine.Verdict.UNSTABLE_VOLTAGE, unstable.verdict);

        ChargerBenchmarkEngine.Result highSoc = ChargerBenchmarkEngine.evaluate(
                new ChargerBenchmarkEngine.Input(
                        8.0f, 6.0f, 4350f, 40, 10f, 0.2f, 33.0f, 91, 35.0f, false));
        assertEquals(ChargerBenchmarkEngine.Verdict.INCONCLUSIVE_HIGH_SOC, highSoc.verdict);
    }

    @Test
    public void allowsHigherAbsoluteSagThresholdOnDualCellPacks() {
        ChargerBenchmarkEngine.Result dualCell = ChargerBenchmarkEngine.evaluate(
                new ChargerBenchmarkEngine.Input(
                        55.0f, 48.0f, 8350f, 380, 110f, 0.7f, 37.0f, 35, 50.0f, true));
        assertEquals(ChargerBenchmarkEngine.Verdict.EXCELLENT, dualCell.verdict);
    }
}
