package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class HealthEstimatorTest {
    @Test
    public void handlesColdStartWithoutData() {
        HealthEstimator.HealthEstimate est = HealthEstimator.estimate(Collections.emptyList(), 5000f);
        assertFalse(est.hasData);
        assertEquals(0, est.sessionCount);
    }

    @Test
    public void trimsOutliersAndEstimatesRealHealthWithUncertaintyFloor() {
        // 7 sessions around ~4550 mAh (91%) with two extreme outliers (3100 and 5800).
        HealthEstimator.HealthEstimate est = HealthEstimator.estimate(
                Arrays.asList(3100f, 4520f, 4550f, 4560f, 4540f, 4580f, 5800f),
                5000f);
        assertTrue(est.hasData);
        assertEquals(7, est.sessionCount);
        assertEquals(4550f, est.estimatedMah, 10f);
        assertEquals(91.0f, est.healthPct, 0.3f);
        assertTrue(est.uncertaintyPct >= 2.0f);
        assertEquals(CoulombIntegrator.Confidence.HIGH, est.confidence);
        assertFalse(est.needsCalibration);
    }

    @Test
    public void flagsImplausibleOverCapacityForCalibration() {
        HealthEstimator.HealthEstimate est = HealthEstimator.estimate(
                Arrays.asList(5550f, 5600f), 5000f);
        assertTrue(est.needsCalibration);
    }
}
