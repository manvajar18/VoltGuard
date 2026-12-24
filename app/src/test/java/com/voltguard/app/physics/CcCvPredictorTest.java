package com.voltguard.app.physics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CcCvPredictorTest {
    @Test
    public void ccCvEtaExceedsNaiveLinearTimerAcrossTaper() {
        CcCvModelParams prior = CcCvModelParams.defaultPrior();
        CcCvPredictor.EtaEstimate eta = CcCvPredictor.estimateEta(
                50.0f, 80.0f, 5000.0f, 4000.0f, prior);
        assertFalse(eta.indeterminate);
        assertFalse(eta.inCvTaper);
        assertTrue(eta.usedPriorOnly);
        // Naive linear: 1500mAh / 4000mA = 22.5 min (1350s). True CC->CV must be slower!
        assertEquals(1350, eta.linearSeconds);
        assertTrue("CC->CV ETA must exceed linear ETA", eta.ccCvSeconds > eta.linearSeconds);
    }

    @Test
    public void fitsSyntheticFastChargeCurveAccurately() {
        float trueKnee = 68.0f;
        float trueK = 0.06f;
        float plateauMa = 5000.0f;

        int n = 45;
        float[] soc = new float[n];
        float[] current = new float[n];
        for (int i = 0; i < n; i++) {
            soc[i] = 40.0f + i; // 40% .. 84%
            if (soc[i] < trueKnee) {
                current[i] = plateauMa;
            } else {
                current[i] = (float) (plateauMa * Math.exp(-trueK * (soc[i] - trueKnee)));
            }
        }

        CcCvModelParams fitted = CcCvPredictor.fitFromSession(
                soc, current, n, CcCvModelParams.defaultPrior());
        assertEquals(1, fitted.sessionCount);
        assertEquals(trueKnee, fitted.kneeSoc, 3.0f);
        assertEquals(trueK, fitted.decayK, 0.015f);
    }

    @Test
    public void handlesTargetReachedAndLowCurrentEdgeCases() {
        CcCvModelParams prior = CcCvModelParams.defaultPrior();
        CcCvPredictor.EtaEstimate done = CcCvPredictor.estimateEta(80f, 80f, 5000f, 2000f, prior);
        assertEquals(0, done.ccCvSeconds);
        assertFalse(done.indeterminate);

        CcCvPredictor.EtaEstimate tiny = CcCvPredictor.estimateEta(50f, 80f, 5000f, 20f, prior);
        assertTrue(tiny.indeterminate);
        assertEquals(-1, tiny.ccCvSeconds);
    }
}
