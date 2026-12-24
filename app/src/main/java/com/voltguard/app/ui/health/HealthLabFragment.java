package com.voltguard.app.ui.health;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.voltguard.app.R;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.databinding.FragmentHealthLabBinding;
import com.voltguard.app.databinding.ItemSessionRowBinding;
import com.voltguard.app.hardware.DesignCapacityResolver;
import com.voltguard.app.physics.CoulombIntegrator;
import com.voltguard.app.physics.HealthEstimator;
import com.voltguard.app.ui.history.SessionDetailActivity;
import com.voltguard.app.util.FormatUtils;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Real Battery Health Lab computing remaining capacity (mAh) and health % with
 * trimmed rolling median, MAD uncertainty band, and ΔchargeCounter cross-check.
 */
public final class HealthLabFragment extends Fragment {
    private FragmentHealthLabBinding binding;
    private HealthLabViewModel viewModel;
    private final SimpleDateFormat dateFmt =
            new SimpleDateFormat("MMM d, HH:mm", Locale.US);

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentHealthLabBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(HealthLabViewModel.class);

        binding.btnHealthEditCap.setOnClickListener(v -> showEditCapacityDialog());
        viewModel.getUiState().observe(getViewLifecycleOwner(), this::render);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (viewModel != null) {
            viewModel.refreshHardwareMeta();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && viewModel != null) {
            viewModel.refreshHardwareMeta();
        }
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private void render(HealthLabViewModel.HealthUiState state) {
        if (binding == null || state == null) {
            return;
        }

        HealthEstimator.HealthEstimate est = state.estimate;
        DesignCapacityResolver.Result cap = state.designCapacity;

        if (est.hasData) {
            binding.tvHealthPct.setText(String.format(Locale.US, "%.0f%%", est.healthPct));
            binding.tvHealthUncertainty.setVisibility(View.VISIBLE);
            binding.tvHealthUncertainty.setText(
                    String.format(Locale.US, "±%.1f%%", est.uncertaintyPct));
            binding.healthProgressBar.setProgress(
                    Math.max(0, Math.min(100, Math.round(est.healthPct))));
            binding.tvHealthSub.setText(getString(
                    R.string.health_summary_fmt,
                    est.estimatedMah,
                    cap.capacityMah,
                    est.sessionCount));
            setConfidenceBadge(est.confidence);
        } else {
            binding.tvHealthPct.setText("—");
            binding.tvHealthUncertainty.setVisibility(View.GONE);
            binding.healthProgressBar.setProgress(0);
            if (!state.recentEligible.isEmpty() && !cap.isKnown()) {
                binding.tvHealthSub.setText(getString(
                        R.string.health_summary_no_design,
                        state.recentEligible.get(0).estimatedFullMah));
            } else {
                binding.tvHealthSub.setText(R.string.health_cold_start_hint);
            }
            binding.tvHealthConf.setText(R.string.health_conf_pending);
            binding.healthConfDot.setImageTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.vg_text_muted)));
        }

        // Honest warnings (calibration bounds or ΔchargeCounter mismatch)
        if (est.hasData && est.needsCalibration) {
            binding.tvHealthWarning.setVisibility(View.VISIBLE);
            binding.tvHealthWarning.setText(R.string.health_cal_warn);
        } else if (state.counterMismatchWarning) {
            binding.tvHealthWarning.setVisibility(View.VISIBLE);
            binding.tvHealthWarning.setText(getString(
                    R.string.health_counter_warn_fmt, state.lastCounterDiffPct));
        } else {
            binding.tvHealthWarning.setVisibility(View.GONE);
        }

        // Pack ledger
        binding.tvHealthDesignMah.setText(cap.isKnown()
                ? FormatUtils.formatMah(cap.capacityMah)
                : "—");
        binding.tvHealthCapSource.setText(cap.getSourceLabel());
        binding.tvHealthCycles.setText(state.cycleCount >= 0
                ? String.valueOf(state.cycleCount)
                : getString(R.string.diag_not_reported));
        binding.tvHealthEligibleCount.setText(String.format(
                Locale.US, "%d of %d logged", state.eligibleSessions, state.totalSessions));
        binding.tvHealthOsFlag.setText(state.osHealthLabel);

        // Recent eligible session rows
        binding.healthRecentContainer.removeAllViews();
        if (state.recentEligible.isEmpty()) {
            binding.tvHealthRecentTitle.setVisibility(View.GONE);
            binding.healthRecentContainer.setVisibility(View.GONE);
        } else {
            binding.tvHealthRecentTitle.setVisibility(View.VISIBLE);
            binding.healthRecentContainer.setVisibility(View.VISIBLE);
            LayoutInflater inflater = LayoutInflater.from(requireContext());
            for (ChargeSessionEntity s : state.recentEligible) {
                ItemSessionRowBinding row = ItemSessionRowBinding.inflate(
                        inflater, binding.healthRecentContainer, false);
                row.tvItemDate.setText(dateFmt.format(new Date(s.startTimeMs)));
                row.tvItemMeta.setText(String.format(
                        Locale.US,
                        "%d%% → %d%% · %s",
                        s.startSoc,
                        s.endSoc,
                        FormatUtils.formatConfidenceLabel(s.confidenceScore)));
                row.tvItemPower.setText(FormatUtils.formatMah(s.estimatedFullMah));
                row.tvItemMah.setText(String.format(Locale.US, "+%.0f mAh", s.integratedMah));
                row.getRoot().setOnClickListener(v ->
                        startActivity(SessionDetailActivity.createIntent(requireContext(), s.id)));
                binding.healthRecentContainer.addView(row.getRoot());
            }
        }
    }

    private void setConfidenceBadge(CoulombIntegrator.Confidence confidence) {
        int colorRes;
        String label;
        switch (confidence) {
            case HIGH:
                colorRes = R.color.vg_positive;
                label = "High";
                break;
            case MEDIUM:
                colorRes = R.color.vg_warn;
                label = "Medium";
                break;
            default:
                colorRes = R.color.vg_text_muted;
                label = "Low";
                break;
        }
        binding.tvHealthConf.setText(label);
        binding.healthConfDot.setImageTintList(ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), colorRes)));
    }

    private void showEditCapacityDialog() {
        HealthLabViewModel.HealthUiState state = viewModel.getUiState().getValue();
        EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.diag_edit_cap_hint);
        if (state != null && state.designCapacity.isKnown()) {
            input.setText(String.format(Locale.US, "%.0f", state.designCapacity.capacityMah));
            input.setSelection(input.getText().length());
        }

        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        FrameLayout wrapper = new FrameLayout(requireContext());
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.diag_edit_cap_title)
                .setView(wrapper)
                .setPositiveButton(R.string.diag_save, (d, w) -> {
                    try {
                        float value = Float.parseFloat(input.getText().toString().trim());
                        if (DesignCapacityResolver.isPlausible(value)) {
                            viewModel.saveUserDesignCapacity(value);
                        } else {
                            Toast.makeText(requireContext(), R.string.diag_invalid_cap, Toast.LENGTH_SHORT).show();
                        }
                    } catch (NumberFormatException ignored) {
                        Toast.makeText(requireContext(), R.string.diag_invalid_cap, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton(R.string.diag_reset, (d, w) -> viewModel.clearUserDesignCapacity())
                .setNegativeButton(R.string.diag_cancel, null)
                .show();
    }
}
