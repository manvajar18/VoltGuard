package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CoulombIntegratorTest {
    private static final long SEC = 1_000_000_000L;

    @Test
    public void trapezoidalIntegrationMatchesAnalyticLinearRamp() {
        CoulombIntegrator integrator = new CoulombIntegrator();
        // 3600s ramp linearly from 1000 mA to 3000 mA -> exact area = 2000 mAh!
        int totalSec = 3600;
        for (int t = 0; t <= totalSec; t += 10) {
            float currentMa = 1000f + (2000f * t / totalSec);
            int soc = 20 + (int) Math.round(50.0 * t / totalSec); // 20% -> 70%
            long counterUah = 1_000_000L + (long) Math.round(2_000_000.0 * t / totalSec);
            integrator.addSample(new CalibratedSample(t * SEC, soc, currentMa, 4100, 320, true, false, counterUah));
        }

        CoulombIntegrator.SessionResult res = integrator.buildResult();
        assertEquals(2000.0f, res.integratedMah, 2.0f); // < 0.1% error
        assertEquals(50, res.deltaSoc);
        assertEquals(4000.0f, res.estimatedFullMah, 5.0f);
        assertEquals(0, res.gapCount);
        assertFalse(res.counterMismatch);
        assertTrue(res.eligibleForHealth);
        assertEquals(CoulombIntegrator.Confidence.HIGH, res.confidence);
    }

    @Test
    public void skipsLargeTimestampGapsWithoutInflatingCapacity() {
        CoulombIntegrator integrator = new CoulombIntegrator();
        integrator.addSample(new CalibratedSample(0L, 20, 2000f, 4000, 300, true, false, -1L));
        integrator.addSample(new CalibratedSample(10 * SEC, 21, 2000f, 4000, 300, true, false, -1L));
        // 120-second gap MUST be rejected!
        integrator.addSample(new CalibratedSample(130 * SEC, 25, 2000f, 4050, 310, true, false, -1L));
        integrator.addSample(new CalibratedSample(140 * SEC, 26, 2000f, 4050, 310, true, false, -1L));

        CoulombIntegrator.SessionResult res = integrator.buildResult();
        assertEquals(1, res.gapCount);
        // Only two 10s slices at 2000mA => 20s / 3600 * 2000 = 11.11 mAh
        assertEquals(11.11f, res.integratedMah, 0.1f);
        assertFalse(res.eligibleForHealth); // deltaSoc only 6%
    }

    @Test
    public void rejectsHighTemperatureAndShortSpanSessions() {
        CoulombIntegrator hot = new CoulombIntegrator();
        for (int t = 0; t <= 1800; t += 10) {
            int soc = 20 + (int) Math.round(50.0 * t / 1800.0);
            hot.addSample(new CalibratedSample(t * SEC, soc, 3000f, 4150, 420, true, false, -1L));
        }
        assertFalse(hot.buildResult().eligibleForHealth);
        assertEquals(CoulombIntegrator.Confidence.LOW, hot.buildResult().confidence);

        CoulombIntegrator shortSpan = new CoulombIntegrator();
        for (int t = 0; t <= 600; t += 10) {
            int soc = 60 + (int) Math.round(20.0 * t / 600.0);
            shortSpan.addSample(new CalibratedSample(t * SEC, soc, 2000f, 4200, 300, true, false, -1L));
        }
        assertFalse(shortSpan.buildResult().eligibleForHealth);
    }

    @Test
    public void capsConfidenceAtMediumOnChargeCounterMismatch() {
        CoulombIntegrator integrator = new CoulombIntegrator();
        for (int t = 0; t <= 3600; t += 10) {
            int soc = 20 + (int) Math.round(55.0 * t / 3600.0);
            // Integrated = 2000 mAh, but counter only reports 1400 mAh (> 12% mismatch).
            long counterUah = 1_000_000L + (long) Math.round(1_400_000.0 * t / 3600.0);
            integrator.addSample(new CalibratedSample(t * SEC, soc, 2000f, 4100, 310, true, false, counterUah));
        }
        CoulombIntegrator.SessionResult res = integrator.buildResult();
        assertTrue(res.counterMismatch);
        assertTrue(res.eligibleForHealth);
        assertEquals(CoulombIntegrator.Confidence.MEDIUM, res.confidence);
    }
}
