package com.voltguard.app.ui.history;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.voltguard.app.R;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.databinding.FragmentHistoryBinding;
import java.util.List;
import java.util.Locale;

/**
 * Displays saved charging sessions from Room SQLite. Tap opens zoomable replay;
 * long-press offers delete confirmation (cascades to raw 1 Hz samples).
 */
public final class HistoryFragment extends Fragment {
    private FragmentHistoryBinding binding;
    private HistoryViewModel viewModel;
    private SessionAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentHistoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(HistoryViewModel.class);

        adapter = new SessionAdapter(new SessionAdapter.Listener() {
            @Override
            public void onSessionClick(ChargeSessionEntity session) {
                startActivity(SessionDetailActivity.createIntent(requireContext(), session.id));
            }

            @Override
            public void onSessionLongClick(ChargeSessionEntity session) {
                confirmDelete(session);
            }
        });

        binding.rvSessions.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvSessions.setAdapter(adapter);

        viewModel.getRecentSessions().observe(getViewLifecycleOwner(), this::renderSessions);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private void renderSessions(List<ChargeSessionEntity> sessions) {
        if (binding == null) {
            return;
        }
        int count = sessions != null ? sessions.size() : 0;
        binding.tvHistoryCount.setText(String.format(
                Locale.US, "%d %s", count, count == 1 ? "session" : "sessions"));

        if (count == 0) {
            binding.historyEmptyCard.setVisibility(View.VISIBLE);
            binding.rvSessions.setVisibility(View.GONE);
        } else {
            binding.historyEmptyCard.setVisibility(View.GONE);
            binding.rvSessions.setVisibility(View.VISIBLE);
            adapter.submitList(sessions);
        }
    }

    private void confirmDelete(ChargeSessionEntity session) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.history_delete_title)
                .setMessage(R.string.history_delete_desc)
                .setPositiveButton(R.string.history_delete_confirm, (d, w) ->
                        viewModel.deleteSession(session.id))
                .setNegativeButton(R.string.diag_cancel, null)
                .show();
    }
}
