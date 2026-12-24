package com.voltguard.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import com.voltguard.app.physics.OemCalibrationRules;

/**
 * Synchronous SharedPreferences wrapper for device-scoped OEM calibration locks
 * and user-confirmed battery design capacity.
 */
public final class PrefsStore {
    private static final String PREF_NAME = "voltguard_prefs";

    private static final String KEY_CAL_FINGERPRINT = "cal_fingerprint";
    private static final String KEY_CAL_UNIT = "cal_unit";
    private static final String KEY_CAL_SIGN = "cal_sign";
    private static final String KEY_CAL_DUAL_CELL = "cal_dual_cell";
    private static final String KEY_CAL_MANUAL = "cal_manual";
    private static final String KEY_CAL_LOCKED = "cal_locked";
    private static final String KEY_USER_DESIGN_MAH = "user_design_capacity_mah";

    public static final class SavedCalibration {
        public final OemCalibrationRules.UnitMode unitMode;
        public final OemCalibrationRules.SignMode signMode;
        public final boolean dualCellSeries;
        public final boolean manualOverride;

        public SavedCalibration(
                OemCalibrationRules.UnitMode unitMode,
                OemCalibrationRules.SignMode signMode,
                boolean dualCellSeries,
                boolean manualOverride) {
            this.unitMode = unitMode;
            this.signMode = signMode;
            this.dualCellSeries = dualCellSeries;
            this.manualOverride = manualOverride;
        }
    }

    private final SharedPreferences prefs;

    public PrefsStore(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public SavedCalibration loadCalibrationForCurrentDevice() {
        boolean locked = prefs.getBoolean(KEY_CAL_LOCKED, false);
        String savedFp = prefs.getString(KEY_CAL_FINGERPRINT, null);
        if (!locked || savedFp == null || !savedFp.equals(Build.FINGERPRINT)) {
            return null;
        }
        OemCalibrationRules.UnitMode unit = parseUnit(prefs.getString(KEY_CAL_UNIT, null));
        OemCalibrationRules.SignMode sign = parseSign(prefs.getString(KEY_CAL_SIGN, null));
        boolean dualCell = prefs.getBoolean(KEY_CAL_DUAL_CELL, false);
        boolean manual = prefs.getBoolean(KEY_CAL_MANUAL, false);
        return new SavedCalibration(unit, sign, dualCell, manual);
    }

    public void saveCalibration(
            OemCalibrationRules.UnitMode unitMode,
            OemCalibrationRules.SignMode signMode,
            boolean dualCellSeries,
            boolean manualOverride) {
        prefs.edit()
                .putString(KEY_CAL_FINGERPRINT, Build.FINGERPRINT)
                .putString(KEY_CAL_UNIT, unitMode.name())
                .putString(KEY_CAL_SIGN, signMode.name())
                .putBoolean(KEY_CAL_DUAL_CELL, dualCellSeries)
                .putBoolean(KEY_CAL_MANUAL, manualOverride)
                .putBoolean(KEY_CAL_LOCKED, true)
                .apply();
    }

    public void clearCalibration() {
        prefs.edit()
                .remove(KEY_CAL_FINGERPRINT)
                .remove(KEY_CAL_UNIT)
                .remove(KEY_CAL_SIGN)
                .remove(KEY_CAL_DUAL_CELL)
                .remove(KEY_CAL_MANUAL)
                .remove(KEY_CAL_LOCKED)
                .apply();
    }

    public float getUserDesignCapacityMah() {
        return prefs.getFloat(KEY_USER_DESIGN_MAH, -1f);
    }

    public void setUserDesignCapacityMah(float capacityMah) {
        if (capacityMah <= 0f) {
            prefs.edit().remove(KEY_USER_DESIGN_MAH).apply();
        } else {
            prefs.edit().putFloat(KEY_USER_DESIGN_MAH, capacityMah).apply();
        }
    }

    private static OemCalibrationRules.UnitMode parseUnit(String value) {
        if (value == null) {
            return OemCalibrationRules.UnitMode.UNKNOWN;
        }
        try {
            return OemCalibrationRules.UnitMode.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return OemCalibrationRules.UnitMode.UNKNOWN;
        }
    }

    private static OemCalibrationRules.SignMode parseSign(String value) {
        if (value == null) {
            return OemCalibrationRules.SignMode.UNKNOWN;
        }
        try {
            return OemCalibrationRules.SignMode.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return OemCalibrationRules.SignMode.UNKNOWN;
        }
    }
}
