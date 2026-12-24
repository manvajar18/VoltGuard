package com.voltguard.app.ui.settings;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.voltguard.app.R;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.databinding.ActivitySettingsBinding;
import com.voltguard.app.physics.CcCvModelParams;
import com.voltguard.app.service.ChargingMonitorService;
import com.voltguard.app.util.OemBatteryGuide;
import java.util.Locale;

/**
 * Configures unplug alarms (70–95%), thermal alert thresholds, sound/vibration preferences,
 * learned CC->CV curve state, and vendor-specific background-survival guidance.
 */
public final class SettingsActivity extends AppCompatActivity {
    private static final String[] THERMAL_PRESETS = {
            "Cool (38 / 41 / 43 °C)",
            "Default (40 / 43 / 45 °C)",
            "Summer India (41 / 44 / 46 °C)"
    };
    private static final float[][] PRESET_VALUES = {
            {38.0f, 41.0f, 43.0f},
            {40.0f, 43.0f, 45.0f},
            {41.0f, 44.0f, 46.0f}
    };

    private ActivitySettingsBinding binding;
    private PrefsStore prefsStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applySystemBarInsets();
        prefsStore = VoltGuardApp.getRepository(this).getPrefsStore();

        bindInitialValues();
        wireListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshCcCvSummary();
    }

    private void applySystemBarInsets() {
        final int baseL = binding.settingsScroll.getPaddingLeft();
        final int baseT = binding.settingsScroll.getPaddingTop();
        final int baseR = binding.settingsScroll.getPaddingRight();
        final int baseB = binding.settingsScroll.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsScroll, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(baseL + bars.left, baseT + bars.top, baseR + bars.right, baseB + bars.bottom);
            return insets;
        });
    }

    private void bindInitialValues() {
        binding.swUnplugAlarm.setChecked(prefsStore.isUnplugAlarmEnabled());
        int target = prefsStore.getUnplugTargetSoc();
        // Snap cleanly to slider step of 5
        int snapped = Math.max(70, Math.min(95, Math.round(target / 5.0f) * 5));
        binding.sliderTargetSoc.setValue(snapped);
        binding.tvTargetSocValue.setText(String.format(Locale.US, "%d%%", snapped));
        binding.swSound.setChecked(prefsStore.isAlarmSoundEnabled());
        binding.swVibrate.setChecked(prefsStore.isAlarmVibrateEnabled());
        binding.swThermalAlarm.setChecked(prefsStore.isThermalAlarmEnabled());

        refreshThermalSummary();
        refreshCcCvSummary();

        OemBatteryGuide.Tip tip = OemBatteryGuide.forManufacturer(Build.MANUFACTURER);
        binding.tvOemTitle.setText(tip.vendorTitle);
        binding.tvOemSteps.setText(tip.steps);
    }

    private void wireListeners() {
        binding.btnSettingsBack.setOnClickListener(v -> finish());

        binding.swUnplugAlarm.setOnCheckedChangeListener((b, checked) -> {
            prefsStore.setUnplugAlarmEnabled(checked);
            ChargingMonitorService.notifySettingsChanged(this);
        });

        binding.sliderTargetSoc.addOnChangeListener((slider, value, fromUser) -> {
            int pct = Math.round(value);
            binding.tvTargetSocValue.setText(String.format(Locale.US, "%d%%", pct));
            if (fromUser) {
                prefsStore.setUnplugTargetSoc(pct);
                ChargingMonitorService.notifySettingsChanged(this);
            }
        });

        binding.swSound.setOnCheckedChangeListener((b, checked) ->
                prefsStore.setAlarmSoundEnabled(checked));

        binding.swVibrate.setOnCheckedChangeListener((b, checked) ->
                prefsStore.setAlarmVibrateEnabled(checked));

        binding.swThermalAlarm.setOnCheckedChangeListener((b, checked) -> {
            prefsStore.setThermalAlarmEnabled(checked);
            ChargingMonitorService.notifySettingsChanged(this);
        });

        binding.rowThermalTemps.setOnClickListener(v -> showThermalPresetDialog());

        binding.btnResetCcCv.setOnClickListener(v -> {
            prefsStore.resetCcCvParams();
            ChargingMonitorService.notifySettingsChanged(this);
            refreshCcCvSummary();
            Toast.makeText(this, R.string.settings_cccv_reset_done, Toast.LENGTH_SHORT).show();
        });

        binding.btnOpenAppBattery.setOnClickListener(v -> openAppSettings());
        binding.btnSettingsDiag.setOnClickListener(v ->
                startActivity(new Intent(this, RawDiagnosticsActivity.class)));
        binding.btnDeleteAllData.setOnClickListener(v -> confirmDeleteAllData());
    }

    private void confirmDeleteAllData() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_delete_all_title)
                .setMessage(R.string.settings_delete_all_desc)
                .setNegativeButton(R.string.diag_cancel, null)
                .setPositiveButton(R.string.history_delete_confirm, (d, w) -> {
                    ChargingMonitorService.stop(this);
                    VoltGuardApp.getRepository(this).clearAllLocalDataAsync(this, () ->
                            runOnUiThread(() -> {
                                bindInitialValues();
                                Toast.makeText(
                                        this,
                                        R.string.settings_delete_all_done,
                                        Toast.LENGTH_SHORT).show();
                            }));
                })
                .show();
    }

    private void refreshThermalSummary() {
        binding.tvThermalSummary.setText(String.format(
                Locale.US,
                "Watch %.0f °C · Warning %.0f °C · Critical %.0f °C",
                prefsStore.getWatchTempC(),
                prefsStore.getWarnTempC(),
                prefsStore.getCriticalTempC()));
    }

    private void refreshCcCvSummary() {
        CcCvModelParams params = prefsStore.loadCcCvParams();
        if (params.sessionCount == 0) {
            binding.tvCcCvStatus.setText(R.string.settings_cccv_prior);
        } else {
            binding.tvCcCvStatus.setText(getString(R.string.settings_cccv_learned_fmt, params.sessionCount));
        }
        binding.tvCcCvParams.setText(String.format(
                Locale.US, "knee %.1f%% · decay k %.4f", params.kneeSoc, params.decayK));
    }

    private void showThermalPresetDialog() {
        float currentCrit = prefsStore.getCriticalTempC();
        int checked = 1;
        if (Math.abs(currentCrit - 43.0f) < 0.5f) checked = 0;
        else if (Math.abs(currentCrit - 46.0f) < 0.5f) checked = 2;

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_thermal_thresholds)
                .setSingleChoiceItems(THERMAL_PRESETS, checked, (dialog, which) -> {
                    float[] v = PRESET_VALUES[which];
                    prefsStore.setThermalTemps(v[0], v[1], v[2]);
                    ChargingMonitorService.notifySettingsChanged(this);
                    refreshThermalSummary();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.diag_cancel, null)
                .show();
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }
}
