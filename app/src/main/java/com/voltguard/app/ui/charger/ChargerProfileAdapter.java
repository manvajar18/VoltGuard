package com.voltguard.app.ui.charger;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.voltguard.app.R;
import com.voltguard.app.data.db.ChargerProfileEntity;
import com.voltguard.app.databinding.ItemChargerProfileBinding;
import com.voltguard.app.util.CsvFormatter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Displays saved charger/cable benchmark profiles with automatic delta-vs-best comparison.
 */
public final class ChargerProfileAdapter
        extends RecyclerView.Adapter<ChargerProfileAdapter.ProfileViewHolder> {
    public interface Listener {
        void onProfileClick(ChargerProfileEntity profile, float bestAvgWatts);
        void onProfileLongClick(ChargerProfileEntity profile);
    }

    private final List<ChargerProfileEntity> items = new ArrayList<>();
    private final Listener listener;
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("MMM d", Locale.US);
    private float bestAvgWatts = 0f;

    public ChargerProfileAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<ChargerProfileEntity> profiles) {
        items.clear();
        bestAvgWatts = 0f;
        if (profiles != null) {
            items.addAll(profiles);
            for (ChargerProfileEntity p : profiles) {
                if (p.avgMeasuredWatts > bestAvgWatts) {
                    bestAvgWatts = p.avgMeasuredWatts;
                }
            }
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ProfileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemChargerProfileBinding binding = ItemChargerProfileBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ProfileViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ProfileViewHolder holder, int position) {
        ChargerProfileEntity profile = items.get(position);
        holder.bind(profile, bestAvgWatts, items.size() > 1, dateFmt, listener);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ProfileViewHolder extends RecyclerView.ViewHolder {
        private final ItemChargerProfileBinding binding;

        ProfileViewHolder(ItemChargerProfileBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(
                ChargerProfileEntity p,
                float bestAvgW,
                boolean showComparison,
                SimpleDateFormat dateFmt,
                Listener listener) {
            binding.tvProfileName.setText(p.name != null ? p.name : "Charger");
            String verdictLabel = CsvFormatter.verdictToLabel(p.verdict);
            String rated = p.ratedWatts > 0 ? p.ratedWatts + "W rated · " : "";
            binding.tvProfileMeta.setText(String.format(
                    Locale.US,
                    "%s%s · %.0f mV sag · %s",
                    rated,
                    verdictLabel,
                    p.voltageSagMv,
                    dateFmt.format(new Date(p.lastTestedMs))));

            binding.tvProfileAvgW.setText(String.format(Locale.US, "%.1f W", p.avgMeasuredWatts));

            if (showComparison && bestAvgW > 1.0f) {
                float delta = p.avgMeasuredWatts - bestAvgW;
                if (Math.abs(delta) < 0.15f) {
                    binding.tvProfileDelta.setText("Best baseline");
                } else {
                    float pct = (delta / bestAvgW) * 100.0f;
                    binding.tvProfileDelta.setText(
                            String.format(Locale.US, "%.1f W (%.0f%%) vs best", delta, pct));
                }
            } else {
                binding.tvProfileDelta.setText(
                        String.format(Locale.US, "Peak %.1f W", p.peakWatts));
            }

            int dotColor = verdictColorRes(p.verdict);
            binding.profileVerdictDot.setImageTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(binding.getRoot().getContext(), dotColor)));

            binding.getRoot().setOnClickListener(v -> listener.onProfileClick(p, bestAvgW));
            binding.getRoot().setOnLongClickListener(v -> {
                listener.onProfileLongClick(p);
                return true;
            });
        }

        private static int verdictColorRes(String verdict) {
            if ("EXCELLENT".equals(verdict) || "GOOD".equals(verdict)) {
                return R.color.vg_positive;
            }
            if ("HEAT_RISK".equals(verdict) || "UNSTABLE_VOLTAGE".equals(verdict)) {
                return R.color.vg_negative;
            }
            if ("SLOW_OR_DEGRADED_CABLE".equals(verdict)) {
                return R.color.vg_warn;
            }
            return R.color.vg_text_muted;
        }
    }
}
