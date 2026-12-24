package com.voltguard.app.ui.common;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import com.voltguard.app.databinding.FragmentPlaceholderTabBinding;
import com.voltguard.app.ui.settings.RawDiagnosticsActivity;

/**
 * Calm placeholder view for bottom-navigation tabs landing in Phases 4, 5, and 7.
 */
public final class PlaceholderTabFragment extends Fragment {
    private static final String ARG_TITLE = "arg_title";
    private static final String ARG_DESC = "arg_desc";

    private FragmentPlaceholderTabBinding binding;

    public static PlaceholderTabFragment newInstance(@StringRes int titleRes, @StringRes int descRes) {
        PlaceholderTabFragment fragment = new PlaceholderTabFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_TITLE, titleRes);
        args.putInt(ARG_DESC, descRes);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentPlaceholderTabBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        if (args != null) {
            binding.tvPlaceholderTitle.setText(args.getInt(ARG_TITLE));
            binding.tvPlaceholderDesc.setText(args.getInt(ARG_DESC));
        }
        binding.btnPlaceholderDiagnostics.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), RawDiagnosticsActivity.class)));
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
