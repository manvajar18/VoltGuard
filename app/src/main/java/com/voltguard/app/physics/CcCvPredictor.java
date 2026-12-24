package com.voltguard.app.physics;

import java.util.Arrays;

/**
 * Piecewise CC->CV curve fitter and numerical ETA-to-target predictor.
 * Compares true tapered charging ETA against naive linear ETA for user clarity.
 */
public final class CcCvPredictor {
    public static final class EtaEstimate {
        public final int ccCvSeconds;
        public final int linearSeconds;
        public final boolean inCvTaper;
        public final boolean usedPriorOnly;
        public final boolean indeterminate;

        public EtaEstimate(
                int ccCvSeconds,
                int linearSeconds,
                boolean inCvTaper,
                boolean usedPriorOnly,
                boolean indeterminate) {
            this.ccCvSeconds = ccCvSeconds;
            this.linearSeconds = linearSeconds;
            this.inCvTaper = inCvTaper;
            this.usedPriorOnly = usedPriorOnly;
            this.indeterminate = indeterminate;
        }
    }

    private static final float MIN_ACTIVE_CURRENT_MA = 50.0f;
    private static final float MIN_TAPER_CURRENT_MA = 120.0f;
    private static final float SOC_STEP_PCT = 0.5f;
    private static final float KNEE_DROP_RATIO = 0.88f;

    private CcCvPredictor() {
    }

    /**
     * Predicts effective charging current (mA) at a given SoC using the CC->CV model.
     */
    public static float predictCurrentAtSoc(
            float socPct, float ccCurrentMa, CcCvModelParams params) {
        if (socPct < params.kneeSoc) {
            return Math.max(MIN_TAPER_CURRENT_MA, ccCurrentMa);
        }
        double decayed = ccCurrentMa * Math.exp(-params.decayK * (socPct - params.kneeSoc));
        return Math.max(MIN_TAPER_CURRENT_MA, (float) decayed);
    }

    /**
     * Numerically integrates time-to-target from {@code currentSocPct} to {@code targetSocPct}
     * in 0.5% SoC midpoint steps.
     *
     * @param recentCurrentMa EWMA of recent calibrated charging current (mA).
     */
    public static EtaEstimate estimateEta(
            float currentSocPct,
            float targetSocPct,
            float effectiveCapacityMah,
            float recentCurrentMa,
            CcCvModelParams params) {
        CcCvModelParams model = params != null ? params : CcCvModelParams.defaultPrior();
        boolean inCvTaper = currentSocPct >= model.kneeSoc;
        boolean usedPrior = model.sessionCount == 0;

        if (currentSocPct >= targetSocPct) {
            return new EtaEstimate(0, 0, inCvTaper, usedPrior, false);
        }
        if (effectiveCapacityMah <= 100f || recentCurrentMa < MIN_ACTIVE_CURRENT_MA) {
            return new EtaEstimate(-1, -1, inCvTaper, usedPrior, true);
        }

        // If already inside CV taper, infer the equivalent CC plateau current so continuity holds.
        float inferredCcMa;
        if (inCvTaper) {
            double scale = Math.exp(model.decayK * (currentSocPct - model.kneeSoc));
            inferredCcMa = (float) Math.min(recentCurrentMa * scale, recentCurrentMa * 6.0);
        } else {
            inferredCcMa = recentCurrentMa;
        }

        double totalSec = 0.0;
        float s = currentSocPct;
        while (s < targetSocPct) {
            float step = Math.min(SOC_STEP_PCT, targetSocPct - s);
            float midSoc = s + step * 0.5f;
            float predictedMa = predictCurrentAtSoc(midSoc, inferredCcMa, model);
            double sliceMah = effectiveCapacityMah * (step / 100.0);
            totalSec += (sliceMah / predictedMa) * 3600.0;
            s += step;
        }

        double remainingMah = effectiveCapacityMah * ((targetSocPct - currentSocPct) / 100.0);
        double linearSec = (remainingMah / recentCurrentMa) * 3600.0;

        return new EtaEstimate(
                (int) Math.round(totalSec),
                (int) Math.round(linearSec),
                inCvTaper,
                usedPrior,
                false);
    }

    /**
     * Fits CC->CV parameters from one completed charging session and blends with prior params.
     * Returns {@code previous} unchanged if the session lacks enough CV taper data.
     */
    public static CcCvModelParams fitFromSession(
            float[] socPoints,
            float[] currentMaPoints,
            int count,
            CcCvModelParams previous) {
        CcCvModelParams base = previous != null ? previous : CcCvModelParams.defaultPrior();
        if (socPoints == null || currentMaPoints == null || count < 10) {
            return base;
        }

        // 1. Estimate CC plateau current using the 85th percentile of points at SoC <= 65%.
        float[] plateauBuf = new float[count];
        int plateauCount = 0;
        for (int i = 0; i < count; i++) {
            if (socPoints[i] <= 65.0f && currentMaPoints[i] >= MIN_TAPER_CURRENT_MA) {
                plateauBuf[plateauCount++] = currentMaPoints[i];
            }
        }
        if (plateauCount < 3) {
            return base;
        }
        Arrays.sort(plateauBuf, 0, plateauCount);
        int p85Idx = Math.min(plateauCount - 1, (int) Math.floor(plateauCount * 0.85));
        float plateauMa = plateauBuf[p85Idx];
        float kneeThresholdMa = plateauMa * KNEE_DROP_RATIO;

        // 2. Find first sustained knee point where current drops below 88% of plateau (SoC >= 55%).
        float detectedKneeSoc = -1f;
        int consecutiveBelow = 0;
        for (int i = 0; i < count; i++) {
            if (socPoints[i] < 55.0f) {
                continue;
            }
            if (currentMaPoints[i] > 0f && currentMaPoints[i] <= kneeThresholdMa) {
                consecutiveBelow++;
                if (consecutiveBelow >= 2) {
                    detectedKneeSoc = socPoints[Math.max(0, i - 1)];
                    break;
                }
            } else {
                consecutiveBelow = 0;
            }
        }
        if (detectedKneeSoc < 0f) {
            return base;
        }

        // 3. OLS fit of ln(I / I_plateau) = -k * (s - detectedKneeSoc) for CV region.
        double sXX = 0.0;
        double sXY = 0.0;
        int cvPoints = 0;
        for (int i = 0; i < count; i++) {
            if (socPoints[i] >= detectedKneeSoc && currentMaPoints[i] >= MIN_TAPER_CURRENT_MA) {
                double x = socPoints[i] - detectedKneeSoc;
                double y = Math.log(currentMaPoints[i] / plateauMa);
                sXX += x * x;
                sXY += x * y;
                cvPoints++;
            }
        }
        if (cvPoints < 3 || sXX <= 1.0) {
            return base;
        }

        float fittedK = (float) (-sXY / sXX);
        if (Float.isNaN(fittedK) || Float.isInfinite(fittedK) || fittedK <= 0.005f) {
            return base;
        }

        // Faster learning weight on first few sessions, smoother stabilization afterward.
        float alpha = base.sessionCount == 0 ? 0.65f : 0.35f;
        float blendedKnee = base.kneeSoc + alpha * (detectedKneeSoc - base.kneeSoc);
        float blendedK = base.decayK + alpha * (fittedK - base.decayK);

        return new CcCvModelParams(blendedKnee, blendedK, base.sessionCount + 1);
    }
}
