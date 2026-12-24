package com.voltguard.app.ui.charger;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.voltguard.app.R;
import com.voltguard.app.data.db.ChargerProfileEntity;
import com.voltguard.app.databinding.FragmentChargerTestBinding;
import com.voltguard.app.physics.ChargerBenchmarkEngine;
import com.voltguard.app.util.CsvFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 60-second cable and charger benchmark screen with saved profiles and vs-best delta comparison.
 */
public final class ChargerTestFragment extends Fragment implements ChargerProfileAdapter.Listener {
    private FragmentChargerTestBinding binding;
    private ChargerTestViewModel viewModel;
    private ChargerProfileAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentChargerTestBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(ChargerTestViewModel.class);

        adapter = new ChargerProfileAdapter(this);
        binding.rvChargerProfiles.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvChargerProfiles.setAdapter(adapter);
        binding.rvChargerProfiles.setNestedScrollingEnabled(false);

        binding.btnChargerAction.setOnClickListener(v -> {
            ChargerTestViewModel.BenchmarkUiState s = viewModel.getUiState().getValue();
            if (s != null && s.status == ChargerTestViewModel.Status.RUNNING) {
                viewModel.cancelBenchmark();
            } else {
                viewModel.startBenchmark();
            }
        });

        binding.btnChargerSave.setOnClickListener(v -> showSaveProfileDialog());

        viewModel.getUiState().observe(getViewLifecycleOwner(), this::renderState);
        viewModel.getProfiles().observe(getViewLifecycleOwner(), this::renderProfiles);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private void renderState(ChargerTestViewModel.BenchmarkUiState s) {
        if (binding == null || s == null) {
            return;
        }

        switch (s.status) {
            case IDLE:
                setStatus(R.string.charger_state_ready, R.color.vg_text_muted);
                binding.tvChargerHero.setText("—");
                binding.tvChargerHeroUnit.setText(R.string.charger_unit_watts);
                binding.chargerProgressBar.setProgress(0);
                binding.tvChargerPeak.setText("—");
                binding.tvChargerAvg.setText("—");
                binding.tvChargerSag.setText("—");
                binding.tvChargerHeat.setText("—");
                binding.tvChargerSummary.setText(R.string.charger_idle_hint);
                binding.btnChargerAction.setText(R.string.charger_btn_start);
                binding.btnChargerSave.setVisibility(View.GONE);
                break;

            case RUNNING:
                setStatus(
                        getString(R.string.charger_state_sampling_fmt,
                                s.elapsedSec, ChargerTestViewModel.TEST_DURATION_SECONDS),
                        R.color.vg_accent);
                binding.tvChargerHero.setText(String.format(Locale.US, "%.1f", s.liveWatts));
                binding.tvChargerHeroUnit.setText(
                        s.dualCell ? R.string.charger_unit_watts_2s : R.string.charger_unit_watts);
                int pct = Math.round((s.elapsedSec * 100f) / ChargerTestViewModel.TEST_DURATION_SECONDS);
                binding.chargerProgressBar.setProgress(Math.max(0, Math.min(100, pct)));
                binding.tvChargerPeak.setText(String.format(Locale.US, "%.1f W", s.peakWatts));
                binding.tvChargerAvg.setText(String.format(Locale.US, "%.1f W", s.avgWatts));
                binding.tvChargerSag.setText(String.format(Locale.US, "%d mV", s.voltageSagMv));
                binding.tvChargerHeat.setText(String.format(Locale.US, "%+.2f °C/m", s.maxSlopeCPerMin));
                binding.tvChargerSummary.setText(R.string.charger_running_hint);
                binding.btnChargerAction.setText(R.string.charger_btn_cancel);
                binding.btnChargerSave.setVisibility(View.GONE);
                break;

            case DONE:
                ChargerBenchmarkEngine.Result r = s.result;
                if (r != null) {
                    setStatus(CsvFormatter.verdictToLabel(r.verdict.name()), verdictColor(r.verdict));
                    binding.tvChargerHero.setText(String.valueOf(r.score));
                    binding.tvChargerHeroUnit.setText(R.string.charger_unit_score);
                    binding.chargerProgressBar.setProgress(r.score);
                    binding.tvChargerSummary.setText(r.summary);
                }
                binding.tvChargerPeak.setText(String.format(Locale.US, "%.1f W", s.peakWatts));
                binding.tvChargerAvg.setText(String.format(Locale.US, "%.1f W", s.avgWatts));
                binding.tvChargerSag.setText(String.format(Locale.US, "%d mV", s.voltageSagMv));
                binding.tvChargerHeat.setText(String.format(Locale.US, "%+.2f °C/m", s.maxSlopeCPerMin));
                binding.btnChargerAction.setText(R.string.charger_btn_retest);
                boolean canSave = r != null
                        && r.verdict != ChargerBenchmarkEngine.Verdict.INCONCLUSIVE_HIGH_SOC
                        && !s.saved;
                binding.btnChargerSave.setVisibility(canSave ? View.VISIBLE : View.GONE);
                break;

            case ERROR:
                setStatus(R.string.charger_state_stopped, R.color.vg_warn);
                binding.tvChargerHero.setText("—");
                binding.tvChargerHeroUnit.setText(R.string.charger_unit_watts);
                binding.chargerProgressBar.setProgress(0);
                binding.tvChargerSummary.setText(
                        s.message != null ? s.message : getString(R.string.charger_idle_hint));
                binding.btnChargerAction.setText(R.string.charger_btn_start);
                binding.btnChargerSave.setVisibility(View.GONE);
                break;
        }
    }

    private void renderProfiles(List<ChargerProfileEntity> profiles) {
        if (binding == null) {
            return;
        }
        int count = profiles == null ? 0 : profiles.size();
        binding.tvProfileCount.setText(
                count == 1 ? "1 saved" : String.format(Locale.US, "%d saved", count));
        binding.cardProfilesEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        binding.rvChargerProfiles.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        adapter.submitList(profiles);
    }

    private void showSaveProfileDialog() {
        int padH = dp(20);
        int padV = dp(8);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padV, padH, 0);

        final EditText etName = new EditText(requireContext());
        etName.setHint(R.string.charger_save_name_hint);
        etName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        etName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        container.addView(etName);

        final EditText etWatts = new EditText(requireContext());
        etWatts.setHint(R.string.charger_save_watts_hint);
        etWatts.setInputType(InputType.TYPE_CLASS_NUMBER);
        etWatts.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        container.addView(etWatts);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.charger_save_title)
                .setView(container)
                .setNegativeButton(R.string.diag_cancel, null)
                .setPositiveButton(R.string.diag_save, (d, w) -> {
                    String name = etName.getText().toString().trim();
                    int ratedW = 0;
                    String wattsText = etWatts.getText().toString().trim();
                    if (!wattsText.isEmpty()) {
                        try {
                            ratedW = Integer.parseInt(wattsText);
                        } catch (NumberFormatException ignored) {
                            ratedW = 0;
                        }
                    }
                    viewModel.saveProfile(name, ratedW, () -> {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> Toast.makeText(
                                    requireContext(),
                                    R.string.charger_save_done,
                                    Toast.LENGTH_SHORT).show());
                        }
                    });
                })
                .show();
    }

    @Override
    public void onProfileClick(ChargerProfileEntity profile, float bestAvgWatts) {
        String verdict = CsvFormatter.verdictToLabel(profile.verdict);
        String comparison = "";
        if (bestAvgWatts > 1.0f && Math.abs(profile.avgMeasuredWatts - bestAvgWatts) >= 0.15f) {
            float diff = profile.avgMeasuredWatts - bestAvgWatts;
            float pct = (diff / bestAvgWatts) * 100.0f;
            comparison = String.format(Locale.US, "\nVs best: %.1f W (%.0f%%)", diff, pct);
        }
        String body = String.format(
                Locale.US,
                "Verdict: %s\nAvg power: %.1f W\nPeak power: %.1f W\nVoltage sag: %.0f mV\nAvg voltage: %.0f mV\nMax heat rate: %+.2f °C/min%s",
                verdict,
                profile.avgMeasuredWatts,
                profile.peakWatts,
                profile.voltageSagMv,
                profile.avgVoltageMv,
                profile.avgTempSlopeCPerMin,
                comparison);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(profile.name != null ? profile.name : "Charger")
                .setMessage(body)
                .setNegativeButton(R.string.history_delete_confirm,
                        (d, w) -> viewModel.deleteProfile(profile.id))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    @Override
    public void onProfileLongClick(ChargerProfileEntity profile) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.charger_delete_title)
                .setMessage(R.string.charger_delete_desc)
                .setNegativeButton(R.string.diag_cancel, null)
                .setPositiveButton(R.string.history_delete_confirm,
                        (d, w) -> viewModel.deleteProfile(profile.id))
                .show();
    }

    private void setStatus(int textRes, int colorRes) {
        binding.tvChargerStatus.setText(textRes);
        binding.chargerStatusDot.setImageTintList(ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), colorRes)));
    }

    private void setStatus(String text, int colorRes) {
        binding.tvChargerStatus.setText(text);
        binding.chargerStatusDot.setImageTintList(ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), colorRes)));
    }

    private static int verdictColor(ChargerBenchmarkEngine.Verdict v) {
        switch (v) {
            case EXCELLENT:
            case GOOD:
                return R.color.vg_positive;
            case HEAT_RISK:
            case UNSTABLE_VOLTAGE:
                return R.color.vg_negative;
            case SLOW_OR_DEGRADED_CABLE:
                return R.color.vg_warn;
            default:
                return R.color.vg_text_muted;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
