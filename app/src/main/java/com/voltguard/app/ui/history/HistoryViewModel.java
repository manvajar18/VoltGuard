package com.voltguard.app.ui.history;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.db.ChargeSessionEntity;
import java.util.List;

/**
 * Exposes persisted charging sessions ordered newest-first for {@link HistoryFragment}.
 */
public final class HistoryViewModel extends AndroidViewModel {
    private final BatteryRepository repository;
    private final LiveData<List<ChargeSessionEntity>> recentSessions;

    public HistoryViewModel(@NonNull Application application) {
        super(application);
        repository = VoltGuardApp.getRepository(application);
        recentSessions = repository.observeRecentSessions(100);
    }

    public LiveData<List<ChargeSessionEntity>> getRecentSessions() {
        return recentSessions;
    }

    public void deleteSession(long sessionId) {
        repository.deleteSessionAsync(sessionId);
    }
}
