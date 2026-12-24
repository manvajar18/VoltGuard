package com.voltguard.app.ui;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import com.voltguard.app.R;
import com.voltguard.app.databinding.ActivityMainBinding;
import com.voltguard.app.ui.common.PlaceholderTabFragment;
import com.voltguard.app.ui.scope.LiveScopeFragment;

/**
 * Single-Activity host with 4 matte-graphite bottom navigation tabs.
 * Preserves fragment state with show/hide so the 60fps Live Scope buffer keeps running cleanly.
 */
public final class MainActivity extends AppCompatActivity {
    private static final String TAG_SCOPE = "tab_scope";
    private static final String TAG_HEALTH = "tab_health";
    private static final String TAG_CHARGER = "tab_charger";
    private static final String TAG_HISTORY = "tab_history";
    private static final String KEY_SELECTED_TAB = "selected_tab";

    private ActivityMainBinding binding;
    private String activeTag = TAG_SCOPE;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applySystemBarInsets();

        FragmentManager fm = getSupportFragmentManager();
        if (savedInstanceState == null) {
            Fragment scope = new LiveScopeFragment();
            fm.beginTransaction()
                    .add(R.id.fragmentContainer, scope, TAG_SCOPE)
                    .commit();
            activeTag = TAG_SCOPE;
        } else {
            activeTag = savedInstanceState.getString(KEY_SELECTED_TAB, TAG_SCOPE);
        }

        binding.bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_scope) {
                switchToTab(TAG_SCOPE);
                return true;
            } else if (id == R.id.nav_health) {
                switchToTab(TAG_HEALTH);
                return true;
            } else if (id == R.id.nav_charger) {
                switchToTab(TAG_CHARGER);
                return true;
            } else if (id == R.id.nav_history) {
                switchToTab(TAG_HISTORY);
                return true;
            }
            return false;
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString(KEY_SELECTED_TAB, activeTag);
        super.onSaveInstanceState(outState);
    }

    private void switchToTab(String tag) {
        if (tag.equals(activeTag)) {
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();

        Fragment current = fm.findFragmentByTag(activeTag);
        if (current != null) {
            tx.hide(current);
        }

        Fragment target = fm.findFragmentByTag(tag);
        if (target == null) {
            target = createTabFragment(tag);
            tx.add(R.id.fragmentContainer, target, tag);
        } else {
            tx.show(target);
        }

        tx.commit();
        activeTag = tag;
    }

    private Fragment createTabFragment(String tag) {
        switch (tag) {
            case TAG_HEALTH:
                return PlaceholderTabFragment.newInstance(
                        R.string.tab_health_title, R.string.tab_health_desc);
            case TAG_CHARGER:
                return PlaceholderTabFragment.newInstance(
                        R.string.tab_charger_title, R.string.tab_charger_desc);
            case TAG_HISTORY:
                return PlaceholderTabFragment.newInstance(
                        R.string.tab_history_title, R.string.tab_history_desc);
            default:
                return new LiveScopeFragment();
        }
    }

    private void applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.fragmentContainer.setPadding(bars.left, bars.top, bars.right, 0);
            binding.bottomNav.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });
    }
}
