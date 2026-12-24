package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OemCalibrationRulesTest {
    private static final long SEC = 1_000_000_000L;

    @Test
    public void detectsMicroAmpsAndPositiveCharging() {
        OemCalibrationRules rules = new OemCalibrationRules();
        CalibratedSample last = null;
        for (int i = 0; i < 10; i++) {
            last = rules.process(i * SEC, 40, 3_200_000L, true, 4100, 320, true, true, 2_000_000L);
        }
        OemCalibrationRules.Snapshot snap = rules.getSnapshot();
        assertEquals(OemCalibrationRules.UnitMode.MICRO_AMPS, snap.unitMode);
        assertEquals(OemCalibrationRules.SignMode.POSITIVE_WHEN_CHARGING, snap.signMode);
        assertEquals(OemCalibrationRules.Status.AUTO_LOCKED, snap.status);
        assertFalse(snap.dualCellSeries);
        assertEquals(3200.0f, last.currentMa, 0.5f);
    }

    @Test
    public void detectsMilliAmpsAndNegativeChargingPolarity() {
        OemCalibrationRules rules = new OemCalibrationRules();
        CalibratedSample last = null;
        for (int i = 0; i < 10; i++) {
            last = rules.process(i * SEC, 35, -2450L, true, 4050, 310, true, true, -1L);
        }
        OemCalibrationRules.Snapshot snap = rules.getSnapshot();
        assertEquals(OemCalibrationRules.UnitMode.MILLI_AMPS, snap.unitMode);
        assertEquals(OemCalibrationRules.SignMode.NEGATIVE_WHEN_CHARGING, snap.signMode);
        assertEquals(OemCalibrationRules.Status.AUTO_LOCKED, snap.status);
        // Internally normalized: charging is ALWAYS positive!
        assertEquals(2450.0f, last.currentMa, 0.5f);

        // Discharging raw positive must become negative after lock.
        CalibratedSample discharging = rules.process(11 * SEC, 35, 650L, true, 3900, 300, false, false, -1L);
        assertEquals(-650.0f, discharging.currentMa, 0.5f);
    }

    @Test
    public void protectsMicroAmpLockDuringHighSocTrickle() {
        OemCalibrationRules rules = new OemCalibrationRules();
        for (int i = 0; i < 10; i++) {
            rules.process(i * SEC, 50, 2_800_000L, true, 4200, 330, true, true, -1L);
        }
        // Simulate 40 trickle samples at 99% SoC where raw uA dips into 12,000 uA (12 mA).
        CalibratedSample last = null;
        for (int i = 10; i < 50; i++) {
            last = rules.process(i * SEC, 99, 12_000L, true, 4400, 310, true, true, -1L);
        }
        assertEquals(OemCalibrationRules.UnitMode.MICRO_AMPS, rules.getSnapshot().unitMode);
        assertEquals(12.0f, last.currentMa, 0.1f);
    }

    @Test
    public void detectsDualCellSeriesVoltage() {
        OemCalibrationRules rules = new OemCalibrationRules();
        CalibratedSample last = null;
        for (int i = 0; i < 6; i++) {
            last = rules.process(i * SEC, 40, 4_500_000L, true, 8450, 350, true, true, -1L);
        }
        assertTrue(rules.getSnapshot().dualCellSeries);
        assertTrue(last.dualCellSeries);
        assertEquals(38.025f, last.getNetPowerW(), 0.1f);
    }

    @Test
    public void respectsManualOverride() {
        OemCalibrationRules rules = new OemCalibrationRules();
        rules.restoreLocked(
                OemCalibrationRules.UnitMode.MILLI_AMPS,
                OemCalibrationRules.SignMode.POSITIVE_WHEN_CHARGING,
                false,
                true);
        CalibratedSample s = rules.process(SEC, 50, 1500L, true, 4000, 300, true, true, -1L);
        assertEquals(OemCalibrationRules.Status.MANUAL_OVERRIDE, rules.getSnapshot().status);
        assertEquals(1500.0f, s.currentMa, 0.1f);
    }
}
