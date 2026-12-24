package com.voltguard.app.ui.history;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.databinding.ItemSessionRowBinding;
import com.voltguard.app.util.FormatUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Clean tabular session list adapter for {@link HistoryFragment}.
 */
public final class SessionAdapter extends RecyclerView.Adapter<SessionAdapter.ViewHolder> {
    public interface Listener {
        void onSessionClick(ChargeSessionEntity session);
        void onSessionLongClick(ChargeSessionEntity session);
    }

    private final List<ChargeSessionEntity> items = new ArrayList<>();
    private final Listener listener;
    private final SimpleDateFormat dateFmt =
            new SimpleDateFormat("MMM d, HH:mm", Locale.US);

    public SessionAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<ChargeSessionEntity> next) {
        items.clear();
        if (next != null) {
            items.addAll(next);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSessionRowBinding binding = ItemSessionRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ChargeSessionEntity s = items.get(position);
        long durMs = Math.max(0L, s.endTimeMs - s.startTimeMs);

        holder.binding.tvItemDate.setText(dateFmt.format(new Date(s.startTimeMs)));

        String statusTag;
        if (s.active) {
            statusTag = "Active";
        } else if (s.eligibleForHealth) {
            statusTag = FormatUtils.formatConfidenceLabel(s.confidenceScore);
        } else {
            statusTag = "Short span";
        }

        String packTag = s.isDualCell ? " · 2S" : "";
        holder.binding.tvItemMeta.setText(String.format(
                Locale.US,
                "%d%% → %d%% · %s · %s%s",
                s.startSoc,
                s.endSoc,
                FormatUtils.formatDurationMinutes(durMs),
                statusTag,
                packTag));

        holder.binding.tvItemPower.setText(String.format(Locale.US, "%.1f W avg", s.avgWatts));
        holder.binding.tvItemMah.setText(String.format(Locale.US, "+%.0f mAh", s.integratedMah));

        holder.binding.getRoot().setOnClickListener(v -> listener.onSessionClick(s));
        holder.binding.getRoot().setOnLongClickListener(v -> {
            listener.onSessionLongClick(s);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemSessionRowBinding binding;

        ViewHolder(ItemSessionRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
