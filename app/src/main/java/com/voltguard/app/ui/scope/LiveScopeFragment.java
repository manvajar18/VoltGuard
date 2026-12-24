package com.voltguard.app.ui.scope;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.voltguard.app.R;
import com.voltguard.app.databinding.FragmentLiveScopeBinding;
import com.voltguard.app.physics.CcCvPredictor;
import com.voltguard.app.physics.ThermalSlopeDetector;
import com.voltguard.app.service.LiveTelemetryHub;
import com.voltguard.app.ui.settings.RawDiagnosticsActivity;
import com.voltguard.app.ui.settings.SettingsActivity;
import java.util.Locale;

/**
 * Primary Live Scope tab showing hero wattage, background session toggle, CC->CV ETA preview,
 * the 60fps 4-channel OscilloscopeView, and equal tabular metric cards.
 */
public final class LiveScopeFragment extends Fragment {
    private FragmentLiveScopeBinding binding;
    private LiveScopeViewModel viewModel;

    private final ActivityResultLauncher<String> notifPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                // Start foreground logging regardless; if denied, Room logging still runs silently.
                if (viewModel != null) {
                    viewModel.startBackgroundLogging();
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentLiveScopeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(LiveScopeViewModel.class);

        binding.oscilloscope.attachBuffer(viewModel.getRingBuffer());
        binding.oscilloscope.setScrubListener(scrubbing -> {
            if (binding == null) return;
            binding.btnResumeLive.setText(scrubbing ? R.string.scope_scrubbing : R.string.scope_live);
        });

        wireHeaderAndActions();
        wireChannelToggles();
        wireWindowChips();

        viewModel.getUiSnapshot().observe(getViewLifecycleOwner(), this::render);
        viewModel.getServiceRunning().observe(getViewLifecycleOwner(), this::renderServiceToggle);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            binding.oscilloscope.resumeRendering();
        }
    }

    @Override
    public void onPause() {
        if (binding != null) {
            binding.oscilloscope.pauseRendering();
        }
        super.onPause();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (binding == null) {
            return;
        }
        if (hidden) {
            binding.oscilloscope.pauseRendering();
        } else {
            binding.oscilloscope.resumeRendering();
        }
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private void wireHeaderAndActions() {
        binding.btnOpenDiagnostics.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), RawDiagnosticsActivity.class)));

        binding.btnOpenSettings.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SettingsActivity.class)));

        binding.btnBgLog.setOnClickListener(v -> {
            if (viewModel.isServiceRunning()) {
                viewModel.stopBackgroundLogging();
            } else {
                requestNotifAndStartLogging();
            }
        });

        binding.btnPauseResume.setOnClickListener(v -> {
            boolean willPause = !viewModel.isPaused();
            viewModel.togglePause();
            binding.oscilloscope.setLiveMode(!willPause);
        });

        binding.btnResumeLive.setOnClickListener(v -> {
            viewModel.resumeLive();
            binding.oscilloscope.setLiveMode(true);
            binding.btnResumeLive.setText(R.string.scope_live);
        });
    }

    private void requestNotifAndStartLogging() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(
                        requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        viewModel.startBackgroundLogging();
    }

    private void renderServiceToggle(Boolean running) {
        if (binding == null) {
            return;
        }
        boolean active = Boolean.TRUE.equals(running);
        binding.btnBgLog.setText(active ? R.string.scope_stop_log : R.string.scope_log_bg);
        binding.btnBgLog.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(
                requireContext(),
                active ? R.color.vg_accent : R.color.vg_btn_primary_bg)));
        binding.btnBgLog.setTextColor(ContextCompat.getColor(
                requireContext(),
                active ? R.color.vg_on_accent : R.color.vg_btn_primary_fg));
    }

    private void wireChannelToggles() {
        binding.chipChPower.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_POWER));
        binding.chipChCurrent.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_CURRENT));
        binding.chipChVoltage.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_VOLTAGE));
        binding.chipChSlope.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_SLOPE));
        syncChannelChipVisuals();
    }

    private void toggleChannel(int flag) {
        int current = binding.oscilloscope.getActiveChannels();
        int next = current ^ flag;
        if (next == 0) {
            return;
        }
        binding.oscilloscope.setActiveChannels(next);
        syncChannelChipVisuals();
    }

    private void syncChannelChipVisuals() {
        int mask = binding.oscilloscope.getActiveChannels();
        styleChannelChip(binding.chipChPower, (mask & OscilloscopeView.CHANNEL_POWER) != 0);
        styleChannelChip(binding.chipChCurrent, (mask & OscilloscopeView.CHANNEL_CURRENT) != 0);
        styleChannelChip(binding.chipChVoltage, (mask & OscilloscopeView.CHANNEL_VOLTAGE) != 0);
        styleChannelChip(binding.chipChSlope, (mask & OscilloscopeView.CHANNEL_SLOPE) != 0);
    }

    private void styleChannelChip(View chip, boolean active) {
        chip.setBackgroundResource(active ? R.drawable.bg_chip_active : R.drawable.bg_chip_idle);
        if (chip instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) chip;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child instanceof TextView) {
                    ((TextView) child).setTextColor(ContextCompat.getColor(
                            requireContext(),
                            active ? R.color.vg_text_primary : R.color.vg_text_secondary));
                } else if (child instanceof ImageView) {
                    child.setAlpha(active ? 1.0f : 0.4f);
                }
            }
        }
    }

    private void wireWindowChips() {
        binding.chipWin30s.setOnClickListener(v -> selectWindow(30f, binding.chipWin30s));
        binding.chipWin2m.setOnClickListener(v -> selectWindow(120f, binding.chipWin2m));
        binding.chipWin10m.setOnClickListener(v -> selectWindow(600f, binding.chipWin10m));
        binding.chipWinAll.setOnClickListener(v -> selectWindow(0f, binding.chipWinAll));
    }

    private void selectWindow(float seconds, TextView activeChip) {
        binding.oscilloscope.setWindowSeconds(seconds);
        TextView[] all = {
                binding.chipWin30s,
                binding.chipWin2m,
                binding.chipWin10m,
                binding.chipWinAll
        };
        int primary = ContextCompat.getColor(requireContext(), R.color.vg_text_primary);
        int secondary = ContextCompat.getColor(requireContext(), R.color.vg_text_secondary);
        for (TextView tv : all) {
            boolean selected = tv == activeChip;
            tv.setBackgroundResource(selected ? R.drawable.bg_chip_active : R.drawable.bg_chip_idle);
            tv.setTextColor(selected ? primary : secondary);
        }
    }

    private void render(LiveTelemetryHub.UiSnapshot snap) {
        if (binding == null || snap == null) {
            return;
        }

        int dotColorRes;
        int statusTextRes;
        if (snap.paused) {
            dotColorRes = R.color.vg_text_muted;
            statusTextRes = R.string.scope_paused;
        } else {
            switch (snap.calStatus) {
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
        }
        binding.tvScopeStatus.setText(statusTextRes);
        binding.scopeStatusDot.setImageTintList(
                ColorStateList.valueOf(ContextCompat.getColor(requireContext(), dotColorRes)));
        binding.btnPauseResume.setText(snap.paused ? R.string.scope_resume : R.string.scope_pause);

        binding.tvScopeSubtitle.setText(snap.dualCell
                ? getString(R.string.scope_subtitle) + " · " + getString(R.string.scope_dual_cell_tag)
                : getString(R.string.scope_subtitle));

        binding.tvScopePower.setText(String.format(Locale.US, "%+.1f W", snap.netPowerW));
        if (snap.backgroundLogging && snap.activeSessionId > 0L) {
            binding.tvScopeMeta.setText(getString(
                    R.string.scope_session_saved_fmt, snap.activeSessionId, snap.savedSamples));
        } else if (snap.backgroundLogging) {
            binding.tvScopeMeta.setText(R.string.scope_waiting_charger_log);
        } else if (snap.charging && snap.estWallW > 0.1f) {
            binding.tvScopeMeta.setText(getString(R.string.scope_wall_fmt, snap.estWallW));
        } else {
            binding.tvScopeMeta.setText(R.string.scope_plug_in_hint);
        }

        CcCvPredictor.EtaEstimate eta = snap.etaTo80;
        if (snap.charging && eta != null && !eta.indeterminate) {
            binding.tvScopeEta.setVisibility(View.VISIBLE);
            if (eta.ccCvSeconds == 0) {
                binding.tvScopeEta.setText(getString(R.string.scope_eta_reached_fmt, snap.targetSoc));
            } else {
                binding.tvScopeEta.setText(getString(
                        R.string.scope_eta_dynamic_fmt,
                        snap.targetSoc,
                        formatMinutes(eta.ccCvSeconds),
                        formatMinutes(eta.linearSeconds),
                        snap.ccCvLearned ? "learned" : "est."));
            }
        } else {
            binding.tvScopeEta.setVisibility(View.GONE);
        }

        binding.tvMetricCurrent.setText(String.format(Locale.US, "%+.0f mA", snap.currentMa));
        binding.tvMetricVoltage.setText(String.format(Locale.US, "%d mV", snap.voltageMv));
        binding.tvMetricTemp.setText(String.format(Locale.US, "%.1f °C", snap.tempC));
        binding.tvMetricSlope.setText(String.format(Locale.US, "%+.2f °C/m", snap.slopeCPerMin));

        if (snap.thermalLevel == ThermalSlopeDetector.Level.CRITICAL) {
            binding.tvMetricSlopeLabel.setText(R.string.scope_thermal_critical);
            binding.tvMetricSlopeLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.vg_negative));
        } else if (snap.thermalLevel == ThermalSlopeDetector.Level.WARNING) {
            binding.tvMetricSlopeLabel.setText(R.string.scope_thermal_warning);
            binding.tvMetricSlopeLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.vg_warn));
        } else if (snap.thermalLevel == ThermalSlopeDetector.Level.WATCH) {
            binding.tvMetricSlopeLabel.setText(R.string.scope_thermal_watch);
            binding.tvMetricSlopeLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.vg_warn));
        } else {
            binding.tvMetricSlopeLabel.setText(R.string.scope_slope_label);
            binding.tvMetricSlopeLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.vg_text_muted));
        }
    }

    private static String formatMinutes(int seconds) {
        int mins = Math.max(1, Math.round(seconds / 60f));
        if (mins >= 60) {
            int h = mins / 60;
            int m = mins % 60;
            return m > 0 ? (h + "h " + m + "m") : (h + "h");
        }
        return mins + "m";
    }
}
