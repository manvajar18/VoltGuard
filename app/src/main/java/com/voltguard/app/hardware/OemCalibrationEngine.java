package com.voltguard.app.hardware;

import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.physics.CalibratedSample;
import com.voltguard.app.physics.OemCalibrationRules;

/**
 * Android bridge wrapping pure-Java {@link OemCalibrationRules} with device-scoped
 * persistence in {@link PrefsStore}.
 */
public final class OemCalibrationEngine {
    private final PrefsStore prefsStore;
    private final OemCalibrationRules rules = new OemCalibrationRules();

    private OemCalibrationRules.Status lastPersistedStatus = OemCalibrationRules.Status.CALIBRATING;
    private boolean lastPersistedDualCell = false;

    public OemCalibrationEngine(PrefsStore prefsStore) {
        this.prefsStore = prefsStore;
        PrefsStore.SavedCalibration saved = prefsStore.loadCalibrationForCurrentDevice();
        if (saved != null) {
            rules.restoreLocked(
                    saved.unitMode, saved.signMode, saved.dualCellSeries, saved.manualOverride);
            OemCalibrationRules.Snapshot snap = rules.getSnapshot();
            lastPersistedStatus = snap.status;
            lastPersistedDualCell = snap.dualCellSeries;
        }
    }

    public CalibratedSample calibrate(RawBatterySnapshot raw) {
        CalibratedSample sample = rules.process(
                raw.elapsedNanos,
                raw.socPct,
                raw.rawCurrentNow,
                raw.currentSupported,
                raw.voltageMv,
                raw.tempTenthsC,
                raw.isCharging(),
                raw.isPluggedIn(),
                raw.chargeCounterUah);

        OemCalibrationRules.Snapshot snap = rules.getSnapshot();
        boolean lockedNow = snap.status == OemCalibrationRules.Status.AUTO_LOCKED;
        boolean newlyLocked = lockedNow && lastPersistedStatus != OemCalibrationRules.Status.AUTO_LOCKED;
        boolean dualCellDiscovered = snap.dualCellSeries && !lastPersistedDualCell
                && snap.status != OemCalibrationRules.Status.CALIBRATING;

        if (newlyLocked || dualCellDiscovered) {
            prefsStore.saveCalibration(
                    snap.unitMode,
                    snap.signMode,
                    snap.dualCellSeries,
                    snap.status == OemCalibrationRules.Status.MANUAL_OVERRIDE);
            lastPersistedStatus = snap.status;
            lastPersistedDualCell = snap.dualCellSeries;
        }
        return sample;
    }

    public OemCalibrationRules.Snapshot getSnapshot() {
        return rules.getSnapshot();
    }

    public void applyManualOverride(
            OemCalibrationRules.UnitMode unitMode,
            OemCalibrationRules.SignMode signMode,
            boolean dualCellSeries) {
        rules.restoreLocked(unitMode, signMode, dualCellSeries, true);
        prefsStore.saveCalibration(unitMode, signMode, dualCellSeries, true);
        lastPersistedStatus = OemCalibrationRules.Status.MANUAL_OVERRIDE;
        lastPersistedDualCell = dualCellSeries;
    }

    public void resetToAutoCalibration() {
        rules.resetAuto();
        prefsStore.clearCalibration();
        lastPersistedStatus = OemCalibrationRules.Status.CALIBRATING;
        lastPersistedDualCell = false;
    }
}
