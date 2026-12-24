package com.voltguard.app.ui.settings;

import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.voltguard.app.R;
import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.databinding.ActivityRawDiagnosticsBinding;
import com.voltguard.app.hardware.BatterySampleReader;
import com.voltguard.app.hardware.DesignCapacityResolver;
import com.voltguard.app.hardware.OemCalibrationEngine;
import com.voltguard.app.hardware.RawBatterySnapshot;
import com.voltguard.app.physics.CalibratedSample;
import com.voltguard.app.physics.OemCalibrationRules;
import com.voltguard.app.physics.PowerAnalyzer;
import java.util.Locale;

/**
 * Live hardware inspector comparing raw OS BatteryManager counters side-by-side
 * with VoltGuard calibrated values. Acts as the temporary launcher in Phase 2 until
 * MainActivity with the 60fps Oscilloscope arrives in Phase 3.
 */
public final class RawDiagnosticsActivity extends AppCompatActivity {
    private static final long POLL_INTERVAL_MS = 1000L;

    private ActivityRawDiagnosticsBinding binding;
    private BatterySampleReader sampleReader;
    private OemCalibrationEngine calibrationEngine;
    private DesignCapacityResolver capacityResolver;
    private final Handler pollHandler = new Handler(Looper.getMainLooper());

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            refreshOnce();
            pollHandler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        binding = ActivityRawDiagnosticsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applySystemBarInsets();

        PrefsStore prefsStore = new PrefsStore(this);
        sampleReader = new BatterySampleReader(this);
        calibrationEngine = new OemCalibrationEngine(prefsStore);
        capacityResolver = new DesignCapacityResolver(this, prefsStore);

        wireControls();
        refreshDesignCapacityCard();
    }

    @Override
    protected void onResume() {
        super.onResume();
        pollHandler.removeCallbacks(pollTask);
        pollTask.run();
    }

    @Override
    protected void onPause() {
        pollHandler.removeCallbacks(pollTask);
        super.onPause();
    }

    private void applySystemBarInsets() {
        final int baseLeft = binding.rootScroll.getPaddingLeft();
        final int baseTop = binding.rootScroll.getPaddingTop();
        final int baseRight = binding.rootScroll.getPaddingRight();
        final int baseBottom = binding.rootScroll.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootScroll, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom);
            return insets;
        });
    }

    private void wireControls() {
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnEditCapacity.setOnClickListener(v -> showEditCapacityDialog());
        binding.btnAutoDetect.setOnClickListener(v -> {
            calibrationEngine.resetToAutoCalibration();
            refreshOnce();
        });
        binding.btnForceUa.setOnClickListener(v -> applyUnitOverride(OemCalibrationRules.UnitMode.MICRO_AMPS));
        binding.btnForceMa.setOnClickListener(v -> applyUnitOverride(OemCalibrationRules.UnitMode.MILLI_AMPS));
        binding.btnFlipSign.setOnClickListener(v -> flipSignOverride());
        binding.btnToggle2s.setOnClickListener(v -> toggleDualCellOverride());
    }

    private void applyUnitOverride(OemCalibrationRules.UnitMode targetUnit) {
        OemCalibrationRules.Snapshot snap = calibrationEngine.getSnapshot();
        OemCalibrationRules.SignMode sign = snap.signMode == OemCalibrationRules.SignMode.UNKNOWN
                ? OemCalibrationRules.SignMode.POSITIVE_WHEN_CHARGING
                : snap.signMode;
        calibrationEngine.applyManualOverride(targetUnit, sign, snap.dualCellSeries);
        refreshOnce();
    }

    private void flipSignOverride() {
        OemCalibrationRules.Snapshot snap = calibrationEngine.getSnapshot();
        OemCalibrationRules.UnitMode unit = snap.unitMode == OemCalibrationRules.UnitMode.UNKNOWN
                ? OemCalibrationRules.UnitMode.MICRO_AMPS
                : snap.unitMode;
        OemCalibrationRules.SignMode flipped =
                snap.signMode == OemCalibrationRules.SignMode.NEGATIVE_WHEN_CHARGING
                        ? OemCalibrationRules.SignMode.POSITIVE_WHEN_CHARGING
                        : OemCalibrationRules.SignMode.NEGATIVE_WHEN_CHARGING;
        calibrationEngine.applyManualOverride(unit, flipped, snap.dualCellSeries);
        refreshOnce();
    }

    private void toggleDualCellOverride() {
        OemCalibrationRules.Snapshot snap = calibrationEngine.getSnapshot();
        OemCalibrationRules.UnitMode unit = snap.unitMode == OemCalibrationRules.UnitMode.UNKNOWN
                ? OemCalibrationRules.UnitMode.MICRO_AMPS
                : snap.unitMode;
        OemCalibrationRules.SignMode sign = snap.signMode == OemCalibrationRules.SignMode.UNKNOWN
                ? OemCalibrationRules.SignMode.POSITIVE_WHEN_CHARGING
                : snap.signMode;
        calibrationEngine.applyManualOverride(unit, sign, !snap.dualCellSeries);
        refreshOnce();
    }

    private void refreshOnce() {
        RawBatterySnapshot raw = sampleReader.read();
        CalibratedSample cal = calibrationEngine.calibrate(raw);
        OemCalibrationRules.Snapshot snap = calibrationEngine.getSnapshot();

        // Status chip
        int dotColorRes;
        int statusTextRes;
        switch (snap.status) {
            case AUTO_LOCKED:
                dotColorRes = R.color.vg_positive;
                statusTextRes = R.string.diag_status_locked;
                break;
            case MANUAL_OVERRIDE:
                dotColorRes = R.color.vg_warn;
                statusTextRes = R.string.diag_status_manual;
                break;
            default:
                dotColorRes = R.color.vg_text_muted;
                statusTextRes = R.string.diag_status_calibrating;
                break;
        }
        binding.tvCalStatus.setText(statusTextRes);
        binding.statusDot.setImageTintList(
                ColorStateList.valueOf(ContextCompat.getColor(this, dotColorRes)));

        // Hero power readout
        float netW = cal.getNetPowerW();
        binding.tvHeroPower.setText(String.format(Locale.US, "%+.1f W", netW));
        if (netW > 0.05f) {
            float wallW = PowerAnalyzer.estimatedWallWatts(
                    netW, PowerAnalyzer.DEFAULT_CONVERSION_EFFICIENCY);
            binding.tvHeroMeta.setText(getString(R.string.diag_est_wall_fmt, wallW));
        } else {
            binding.tvHeroMeta.setText(raw.isPluggedIn()
                    ? raw.getStatusLabel()
                    : getString(R.string.diag_unplugged_power));
        }

        // 2x2 calibrated figures (one consistent decimal format per unit)
        binding.tvCurrentMa.setText(String.format(Locale.US, "%+.0f mA", cal.currentMa));
        binding.tvVoltageMv.setText(String.format(Locale.US, "%d mV", cal.voltageMv));
        binding.tvTempC.setText(String.format(Locale.US, "%.1f °C", cal.getTempC()));
        binding.tvSocPct.setText(String.format(Locale.US, "%d%%", cal.socPct));

        // Pack & calibration summary
        binding.tvPackTopology.setText(snap.dualCellSeries
                ? R.string.diag_dual_cell
                : R.string.diag_single_cell);
        binding.tvCalUnit.setText(snap.unitMode.name());
        binding.tvCalSign.setText(snap.signMode.name());
        binding.tvCalSamples.setText(String.valueOf(snap.sampleCount));

        // Raw OS hardware ledger
        binding.tvRawCurrentNow.setText(raw.currentSupported
                ? String.valueOf(raw.rawCurrentNow)
                : getString(R.string.diag_not_reported));
        binding.tvRawCurrentAvg.setText(raw.currentAvgSupported
                ? String.valueOf(raw.rawCurrentAvg)
                : getString(R.string.diag_not_reported));
        binding.tvRawVoltage.setText(String.valueOf(raw.rawVoltageExtra));
        binding.tvRawTemp.setText(String.valueOf(raw.tempTenthsC));
        binding.tvRawCounter.setText(raw.chargeCounterUah >= 0L
                ? String.format(Locale.US, "%d μAh", raw.chargeCounterUah)
                : getString(R.string.diag_not_reported));
        binding.tvRawCycles.setText(raw.cycleCount >= 0
                ? String.valueOf(raw.cycleCount)
                : getString(R.string.diag_not_reported));
        binding.tvRawStatus.setText(raw.getStatusLabel());
        binding.tvRawSource.setText(raw.getPluggedLabel());
        binding.tvRawHealth.setText(raw.getHealthLabel());
        binding.tvRawTech.setText(raw.technology);
        binding.tvRawDevice.setText(Build.MANUFACTURER + " " + Build.MODEL);
    }

    private void refreshDesignCapacityCard() {
        DesignCapacityResolver.Result result = capacityResolver.resolve();
        if (result.isKnown()) {
            binding.tvDesignCapMah.setText(String.format(Locale.US, "%.0f mAh", result.capacityMah));
        } else {
            binding.tvDesignCapMah.setText("—");
        }
        binding.tvDesignCapSource.setText(result.getSourceLabel());
    }

    private void showEditCapacityDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.diag_edit_cap_hint);
        DesignCapacityResolver.Result current = capacityResolver.resolve();
        if (current.isKnown()) {
            input.setText(String.format(Locale.US, "%.0f", current.capacityMah));
            input.setSelection(input.getText().length());
        }

        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.diag_edit_cap_title)
                .setView(wrapper)
                .setPositiveButton(R.string.diag_save, (d, w) -> {
                    try {
                        float value = Float.parseFloat(input.getText().toString().trim());
                        if (DesignCapacityResolver.isPlausible(value)) {
                            capacityResolver.saveUserCapacity(value);
                            refreshDesignCapacityCard();
                        } else {
                            Toast.makeText(this, R.string.diag_invalid_cap, Toast.LENGTH_SHORT).show();
                        }
                    } catch (NumberFormatException ignored) {
                        Toast.makeText(this, R.string.diag_invalid_cap, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton(R.string.diag_reset, (d, w) -> {
                    capacityResolver.clearUserCapacity();
                    refreshDesignCapacityCard();
                })
                .setNegativeButton(R.string.diag_cancel, null)
                .show();
    }
}
