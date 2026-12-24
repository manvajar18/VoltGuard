package com.voltguard.app.physics;

/**
 * Immutable piecewise CC->CV charge curve parameters for a charger profile.
 * Below {@code kneeSoc}, current stays near constant CC plateau.
 * At/above {@code kneeSoc}, current decays exponentially: I(s) = I_knee * exp(-decayK * (s - kneeSoc)).
 */
public final class CcCvModelParams {
    public static final float DEFAULT_KNEE_SOC = 70.0f;
    /** Gives ~45% of peak current at 85% SoC: exp(-0.0532 * 15) ~= 0.45. */
    public static final float DEFAULT_DECAY_K = 0.0532f;

    public final float kneeSoc;
    public final float decayK;
    public final int sessionCount;

    public CcCvModelParams(float kneeSoc, float decayK, int sessionCount) {
        this.kneeSoc = clamp(kneeSoc, 55.0f, 85.0f);
        this.decayK = clamp(decayK, 0.015f, 0.14f);
        this.sessionCount = Math.max(0, sessionCount);
    }

    public static CcCvModelParams defaultPrior() {
        return new CcCvModelParams(DEFAULT_KNEE_SOC, DEFAULT_DECAY_K, 0);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
