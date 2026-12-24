package com.voltguard.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import com.voltguard.app.physics.CcCvModelParams;
import com.voltguard.app.physics.OemCalibrationRules;
import com.voltguard.app.physics.ThermalSlopeDetector;

/**
 * Synchronous SharedPreferences wrapper for device-scoped OEM calibration locks,
 * user-confirmed battery design capacity, alert settings, and learned CC->CV curve params.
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

    // Phase 6: Alarms, thermal thresholds, and online CC->CV model parameters
    private static final String KEY_UNPLUG_ENABLED = "alarm_unplug_enabled";
    private static final String KEY_UNPLUG_TARGET_SOC = "alarm_unplug_target_soc";
    private static final String KEY_THERMAL_ENABLED = "alarm_thermal_enabled";
    private static final String KEY_ALARM_SOUND = "alarm_sound";
    private static final String KEY_ALARM_VIBRATE = "alarm_vibrate";
    private static final String KEY_WATCH_TEMP_C = "thermal_watch_c";
    private static final String KEY_WARN_TEMP_C = "thermal_warn_c";
    private static final String KEY_CRIT_TEMP_C = "thermal_crit_c";

    private static final String KEY_CCCV_KNEE_SOC = "cccv_knee_soc";
    private static final String KEY_CCCV_DECAY_K = "cccv_decay_k";
    private static final String KEY_CCCV_SESSIONS = "cccv_sessions";

    public static final int DEFAULT_UNPLUG_TARGET = 80;
    public static final float DEFAULT_WATCH_TEMP_C = 40.0f;
    public static final float DEFAULT_WARN_TEMP_C = 43.0f;
    public static final float DEFAULT_CRIT_TEMP_C = 45.0f;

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

    // ---- Unplug & Thermal Alert Preferences ----

    public boolean isUnplugAlarmEnabled() {
        return prefs.getBoolean(KEY_UNPLUG_ENABLED, true);
    }

    public void setUnplugAlarmEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_UNPLUG_ENABLED, enabled).apply();
    }

    public int getUnplugTargetSoc() {
        return Math.max(70, Math.min(95, prefs.getInt(KEY_UNPLUG_TARGET_SOC, DEFAULT_UNPLUG_TARGET)));
    }

    public void setUnplugTargetSoc(int targetSoc) {
        int clamped = Math.max(70, Math.min(95, targetSoc));
        prefs.edit().putInt(KEY_UNPLUG_TARGET_SOC, clamped).apply();
    }

    public boolean isThermalAlarmEnabled() {
        return prefs.getBoolean(KEY_THERMAL_ENABLED, true);
    }

    public void setThermalAlarmEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_THERMAL_ENABLED, enabled).apply();
    }

    public boolean isAlarmSoundEnabled() {
        return prefs.getBoolean(KEY_ALARM_SOUND, true);
    }

    public void setAlarmSoundEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ALARM_SOUND, enabled).apply();
    }

    public boolean isAlarmVibrateEnabled() {
        return prefs.getBoolean(KEY_ALARM_VIBRATE, true);
    }

    public void setAlarmVibrateEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ALARM_VIBRATE, enabled).apply();
    }

    public float getWatchTempC() {
        return prefs.getFloat(KEY_WATCH_TEMP_C, DEFAULT_WATCH_TEMP_C);
    }

    public float getWarnTempC() {
        return prefs.getFloat(KEY_WARN_TEMP_C, DEFAULT_WARN_TEMP_C);
    }

    public float getCriticalTempC() {
        return prefs.getFloat(KEY_CRIT_TEMP_C, DEFAULT_CRIT_TEMP_C);
    }

    public void setThermalTemps(float watchC, float warnC, float criticalC) {
        prefs.edit()
                .putFloat(KEY_WATCH_TEMP_C, watchC)
                .putFloat(KEY_WARN_TEMP_C, warnC)
                .putFloat(KEY_CRIT_TEMP_C, criticalC)
                .apply();
    }

    public ThermalSlopeDetector.Thresholds getThermalThresholds() {
        ThermalSlopeDetector.Thresholds d = ThermalSlopeDetector.Thresholds.defaults();
        return new ThermalSlopeDetector.Thresholds(
                getWatchTempC(), d.watchSlopeCPerMin,
                getWarnTempC(), d.warnSlopeCPerMin,
                getCriticalTempC(), d.criticalSlopeCPerMin,
                d.watchWarnHoldSeconds, d.criticalHoldSeconds,
                d.hysteresisTempDropC, d.hysteresisSlopeDropCPerMin,
                d.criticalCooldownSeconds);
    }

    // ---- Learned CC->CV Curve Parameters ----

    public CcCvModelParams loadCcCvParams() {
        int sessions = prefs.getInt(KEY_CCCV_SESSIONS, 0);
        if (sessions <= 0) {
            return CcCvModelParams.defaultPrior();
        }
        float knee = prefs.getFloat(KEY_CCCV_KNEE_SOC, CcCvModelParams.DEFAULT_KNEE_SOC);
        float k = prefs.getFloat(KEY_CCCV_DECAY_K, CcCvModelParams.DEFAULT_DECAY_K);
        return new CcCvModelParams(knee, k, sessions);
    }

    public void saveCcCvParams(CcCvModelParams params) {
        if (params == null) {
            return;
        }
        prefs.edit()
                .putFloat(KEY_CCCV_KNEE_SOC, params.kneeSoc)
                .putFloat(KEY_CCCV_DECAY_K, params.decayK)
                .putInt(KEY_CCCV_SESSIONS, params.sessionCount)
                .apply();
    }

    public void resetCcCvParams() {
        prefs.edit()
                .remove(KEY_CCCV_KNEE_SOC)
                .remove(KEY_CCCV_DECAY_K)
                .remove(KEY_CCCV_SESSIONS)
                .apply();
    }

    public void clearAll() {
        prefs.edit().clear().apply();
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
