package com.voltguard.app.ui.health;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.hardware.BatterySampleReader;
import com.voltguard.app.hardware.DesignCapacityResolver;
import com.voltguard.app.hardware.RawBatterySnapshot;
import com.voltguard.app.physics.CoulombIntegrator;
import com.voltguard.app.physics.HealthEstimator;
import java.util.ArrayList;
import java.util.List;

/**
 * Combines eligible Room charge sessions with {@link HealthEstimator} and live OS pack metadata
 * to produce real battery health % with honest uncertainty bands.
 */
public final class HealthLabViewModel extends AndroidViewModel {
    public static final class HealthUiState {
        public final HealthEstimator.HealthEstimate estimate;
        public final DesignCapacityResolver.Result designCapacity;
        public final int totalSessions;
        public final int eligibleSessions;
        public final int cycleCount;
        public final String osHealthLabel;
        public final boolean counterMismatchWarning;
        public final float lastCounterDiffPct;
        public final List<ChargeSessionEntity> recentEligible;

        public HealthUiState(
                HealthEstimator.HealthEstimate estimate,
                DesignCapacityResolver.Result designCapacity,
                int totalSessions,
                int eligibleSessions,
                int cycleCount,
                String osHealthLabel,
                boolean counterMismatchWarning,
                float lastCounterDiffPct,
                List<ChargeSessionEntity> recentEligible) {
            this.estimate = estimate;
            this.designCapacity = designCapacity;
            this.totalSessions = totalSessions;
            this.eligibleSessions = eligibleSessions;
            this.cycleCount = cycleCount;
            this.osHealthLabel = osHealthLabel;
            this.counterMismatchWarning = counterMismatchWarning;
            this.lastCounterDiffPct = lastCounterDiffPct;
            this.recentEligible = recentEligible;
        }
    }

    private final BatteryRepository repository;
    private final DesignCapacityResolver capacityResolver;
    private final BatterySampleReader sampleReader;
    private final MediatorLiveData<HealthUiState> uiState = new MediatorLiveData<>();

    private List<ChargeSessionEntity> latestEligible = new ArrayList<>();
    private int totalSessionCount = 0;

    public HealthLabViewModel(@NonNull Application application) {
        super(application);
        repository = VoltGuardApp.getRepository(application);
        capacityResolver = new DesignCapacityResolver(application, repository.getPrefsStore());
        sampleReader = new BatterySampleReader(application);

        uiState.addSource(repository.observeEligibleHealthSessions(), list -> {
            latestEligible = list != null ? list : new ArrayList<>();
            recompute();
        });
        uiState.addSource(repository.observeRecentSessions(100), list -> {
            totalSessionCount = list != null ? list.size() : 0;
            recompute();
        });
    }

    public LiveData<HealthUiState> getUiState() {
        return uiState;
    }

    public void saveUserDesignCapacity(float mah) {
        capacityResolver.saveUserCapacity(mah);
        recompute();
    }

    public void clearUserDesignCapacity() {
        capacityResolver.clearUserCapacity();
        recompute();
    }

    public void refreshHardwareMeta() {
        recompute();
    }

    private void recompute() {
        DesignCapacityResolver.Result cap = capacityResolver.resolve();
        float designMah = cap.isKnown() ? cap.capacityMah : 0f;

        List<Float> capacities = new ArrayList<>(latestEligible.size());
        boolean mismatch = false;
        float lastDiffPct = 0f;

        for (ChargeSessionEntity s : latestEligible) {
            capacities.add(s.estimatedFullMah);
        }
        if (!latestEligible.isEmpty()) {
            ChargeSessionEntity newest = latestEligible.get(latestEligible.size() - 1);
            if (newest.startChargeCounterUah >= 0L
                    && newest.endChargeCounterUah > newest.startChargeCounterUah
                    && newest.integratedMah > 50f) {
                float counterMah = (newest.endChargeCounterUah - newest.startChargeCounterUah) / 1000f;
                if (counterMah > 50f) {
                    lastDiffPct = Math.abs(newest.integratedMah - counterMah) / counterMah * 100f;
                    mismatch = lastDiffPct > CoulombIntegrator.COUNTER_MISMATCH_THRESHOLD_PCT;
                }
            }
        }

        HealthEstimator.HealthEstimate est = HealthEstimator.estimate(capacities, designMah);
        RawBatterySnapshot raw = sampleReader.read();

        // Keep up to 5 newest eligible sessions for compact lab preview (newest first).
        List<ChargeSessionEntity> preview = new ArrayList<>();
        for (int i = latestEligible.size() - 1; i >= 0 && preview.size() < 5; i--) {
            preview.add(latestEligible.get(i));
        }

        uiState.setValue(new HealthUiState(
                est,
                cap,
                totalSessionCount,
                latestEligible.size(),
                raw.cycleCount,
                raw.getHealthLabel(),
                mismatch,
                lastDiffPct,
                preview));
    }
}
