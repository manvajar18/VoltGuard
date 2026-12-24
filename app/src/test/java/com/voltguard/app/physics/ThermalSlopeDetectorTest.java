package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ThermalSlopeDetectorTest {
    private static final long SEC = 1_000_000_000L;

    @Test
    public void measuresQuantizedStaircaseSlopeAccurately() {
        ThermalSlopeDetector detector = new ThermalSlopeDetector();
        ThermalSlopeDetector.Reading last = null;
        // 1.2 C/min ramp (0.02 C/sec), quantized to integer tenths of C like Android EXTRA_TEMPERATURE.
        for (int t = 0; t <= 120; t++) {
            int tempTenths = (int) Math.round((30.0 + 0.02 * t) * 10.0);
            last = detector.addSample(t * SEC, tempTenths);
        }
        assertEquals(1.2f, last.slope60sCPerMin, 0.08f);
        assertEquals(1.2f, last.slope180sCPerMin, 0.08f);
    }

    @Test
    public void returnsZeroSlopeForFlatTemperature() {
        ThermalSlopeDetector detector = new ThermalSlopeDetector();
        ThermalSlopeDetector.Reading last = null;
        for (int t = 0; t <= 90; t++) {
            last = detector.addSample(t * SEC, 325);
        }
        assertEquals(0.0f, last.slope60sCPerMin, 0.001f);
        assertEquals(ThermalSlopeDetector.Level.NORMAL, last.level);
        assertFalse(last.criticalAlertDue);
    }

    @Test
    public void debouncesSingleSpikeAndFiresCriticalAfterHoldWithCooldown() {
        ThermalSlopeDetector detector = new ThermalSlopeDetector();
        // Single 46C bounce must NOT trigger CRITICAL immediately.
        detector.addSample(0L, 350);
        ThermalSlopeDetector.Reading bounce = detector.addSample(5 * SEC, 460);
        assertEquals(ThermalSlopeDetector.Level.NORMAL, bounce.level);
        assertFalse(bounce.criticalAlertDue);

        // Sustained 46C for > 45s triggers CRITICAL exactly once inside 5-min cooldown.
        int alertsFired = 0;
        for (int t = 6; t <= 120; t++) {
            ThermalSlopeDetector.Reading r = detector.addSample(t * SEC, 460);
            if (r.criticalAlertDue) {
                alertsFired++;
            }
        }
        assertEquals(ThermalSlopeDetector.Level.CRITICAL, detector.getCurrentLevel());
        assertEquals(1, alertsFired);

        // After cooling safely below watch - hysteresis (38.5C) for > 15s, recovers to NORMAL.
        for (int t = 121; t <= 180; t++) {
            detector.addSample(t * SEC, 370);
        }
        assertEquals(ThermalSlopeDetector.Level.NORMAL, detector.getCurrentLevel());
    }
}
