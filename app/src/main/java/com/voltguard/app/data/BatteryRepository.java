package com.voltguard.app.data;

import android.content.Context;
import androidx.lifecycle.LiveData;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.data.db.ChargerProfileEntity;
import com.voltguard.app.data.db.TelemetrySampleEntity;
import com.voltguard.app.data.db.VoltGuardDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Single source of truth over Room SQLite with a dedicated single-thread batched writer
 * so flash I/O stays lightweight during continuous 1 Hz charging telemetry.
 */
public final class BatteryRepository {
    public static final int DEFAULT_BATCH_SIZE = 15;
    public static final int DEFAULT_RETENTION_DAYS = 30;

    private final VoltGuardDatabase db;
    private final PrefsStore prefsStore;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vg-db-writer");
        t.setDaemon(true);
        return t;
    });

    private final Object batchLock = new Object();
    private final List<TelemetrySampleEntity> pendingSamples = new ArrayList<>(DEFAULT_BATCH_SIZE + 2);

    public BatteryRepository(Context context, PrefsStore prefsStore) {
        this.db = VoltGuardDatabase.getInstance(context);
        this.prefsStore = prefsStore;
    }

    public PrefsStore getPrefsStore() {
        return prefsStore;
    }

    public LiveData<List<ChargeSessionEntity>> observeRecentSessions(int limit) {
        return db.chargeSessionDao().observeRecent(limit);
    }

    public LiveData<List<ChargeSessionEntity>> observeEligibleHealthSessions() {
        return db.chargeSessionDao().observeEligibleForHealth();
    }

    public LiveData<List<ChargerProfileEntity>> observeChargerProfiles() {
        return db.chargerProfileDao().observeAll();
    }

    public void closeStaleActiveSessionsAsync() {
        dbExecutor.execute(() -> db.chargeSessionDao().closeStaleActiveSessionsSync());
    }

    /** Inserts a new session synchronously on the DB thread (call only from background threads). */
    public long insertSessionBlocking(ChargeSessionEntity session) {
        return db.chargeSessionDao().insertSync(session);
    }

    public void updateSessionAsync(ChargeSessionEntity session) {
        dbExecutor.execute(() -> db.chargeSessionDao().updateSync(session));
    }

    public void updateSessionBlocking(ChargeSessionEntity session) {
        db.chargeSessionDao().updateSync(session);
    }

    public void enqueueSample(TelemetrySampleEntity sample) {
        List<TelemetrySampleEntity> toFlush = null;
        synchronized (batchLock) {
            pendingSamples.add(sample);
            if (pendingSamples.size() >= DEFAULT_BATCH_SIZE) {
                toFlush = new ArrayList<>(pendingSamples);
                pendingSamples.clear();
            }
        }
        if (toFlush != null) {
            final List<TelemetrySampleEntity> batch = toFlush;
            dbExecutor.execute(() -> writeBatchAndMaybeCheckpoint(batch));
        }
    }

    public void flushPendingAsync() {
        final List<TelemetrySampleEntity> batch = drainPending();
        if (!batch.isEmpty()) {
            dbExecutor.execute(() -> writeBatchAndMaybeCheckpoint(batch));
        }
    }

    public void flushPendingBlocking() {
        final List<TelemetrySampleEntity> batch = drainPending();
        if (!batch.isEmpty()) {
            db.runInTransaction(() -> db.telemetrySampleDao().insertAllSync(batch));
        }
    }

    /** Runs synchronously on WorkManager's background thread. Returns deleted sample count. */
    public int pruneOldSamplesSync(int retentionDays) {
        long cutoffMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(Math.max(1, retentionDays));
        return db.telemetrySampleDao().deleteOlderThanSync(cutoffMs);
    }

    public List<TelemetrySampleEntity> getSamplesForSessionSync(long sessionId) {
        return db.telemetrySampleDao().getForSessionSync(sessionId);
    }

    public ChargeSessionEntity getSessionByIdSync(long sessionId) {
        return db.chargeSessionDao().getByIdSync(sessionId);
    }

    public void deleteSessionAsync(long sessionId) {
        dbExecutor.execute(() -> db.chargeSessionDao().deleteByIdSync(sessionId));
    }

    public void insertChargerProfileAsync(ChargerProfileEntity profile, Runnable onComplete) {
        dbExecutor.execute(() -> {
            db.chargerProfileDao().insert(profile);
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    public void deleteChargerProfileAsync(long profileId) {
        dbExecutor.execute(() -> db.chargerProfileDao().deleteByIdSync(profileId));
    }

    public float getBestChargerAvgWattsSync() {
        Float max = db.chargerProfileDao().getMaxAvgWattsSync();
        return max != null ? max : 0f;
    }

    public int countSessionsSync() {
        return db.chargeSessionDao().countSync();
    }

    public int countAllSamplesSync() {
        return db.telemetrySampleDao().countAllSync();
    }

    /** Permanently erases all local Room records, pending buffer, preferences, and cached exports. */
    public void clearAllLocalDataAsync(Context context, Runnable onComplete) {
        synchronized (batchLock) {
            pendingSamples.clear();
        }
        final Context appCtx = context.getApplicationContext();
        dbExecutor.execute(() -> {
            db.runInTransaction(() -> {
                db.telemetrySampleDao().deleteAllSync();
                db.chargeSessionDao().deleteAllSync();
                db.chargerProfileDao().deleteAllSync();
            });
            prefsStore.clearAll();
            com.voltguard.app.util.ShareExportHelper.clearAllExports(appCtx);
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    private List<TelemetrySampleEntity> drainPending() {
        synchronized (batchLock) {
            if (pendingSamples.isEmpty()) {
                return new ArrayList<>(0);
            }
            List<TelemetrySampleEntity> copy = new ArrayList<>(pendingSamples);
            pendingSamples.clear();
            return copy;
        }
    }

    private void writeBatchAndMaybeCheckpoint(List<TelemetrySampleEntity> batch) {
        db.runInTransaction(() -> db.telemetrySampleDao().insertAllSync(batch));
    }
}
