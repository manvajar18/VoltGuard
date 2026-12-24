package com.voltguard.app.service;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import com.voltguard.app.R;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.data.db.TelemetrySampleEntity;
import com.voltguard.app.hardware.BatterySampleReader;
import com.voltguard.app.hardware.DesignCapacityResolver;
import com.voltguard.app.hardware.OemCalibrationEngine;
import com.voltguard.app.hardware.RawBatterySnapshot;
import com.voltguard.app.physics.CalibratedSample;
import com.voltguard.app.physics.CcCvModelParams;
import com.voltguard.app.physics.CcCvPredictor;
import com.voltguard.app.physics.CoulombIntegrator;
import com.voltguard.app.physics.OemCalibrationRules;
import com.voltguard.app.physics.PowerAnalyzer;
import com.voltguard.app.physics.ThermalSlopeDetector;
import com.voltguard.app.ui.MainActivity;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * User-initiated {@code specialUse} foreground service that logs calibrated 1 Hz charging
 * telemetry into Room SQLite and updates a quiet ongoing notification while screen is locked.
 */
public final class ChargingMonitorService extends Service {
    public static final String CHANNEL_LIVE_ID = "vg_monitor_live";
    public static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_START = "com.voltguard.app.action.START_MONITOR";
    public static final String ACTION_STOP = "com.voltguard.app.action.STOP_MONITOR";
    public static final String ACTION_TOGGLE_PAUSE = "com.voltguard.app.action.TOGGLE_PAUSE";

    private static final float TARGET_SOC_PREVIEW = 80.0f;
    private static final float EWMA_ALPHA = 0.25f;

    private BatteryRepository repository;
    private BatterySampleReader sampleReader;
    private OemCalibrationEngine calibrationEngine;
    private DesignCapacityResolver capacityResolver;
    private LiveTelemetryHub hub;

    private final ThermalSlopeDetector slopeDetector = new ThermalSlopeDetector();
    private final CoulombIntegrator coulombIntegrator = new CoulombIntegrator();

    private ScheduledExecutorService sampler;
    private NotificationManager notificationManager;

    private volatile boolean paused = false;
    private volatile boolean destroyed = false;

    // Session tracking (accessed strictly on the single sampler thread, flushed on shutdown).
    private long activeSessionId = -1L;
    private ChargeSessionEntity activeSessionEntity;
    private long sessionStartElapsedNanos = 0L;
    private int savedSamplesInSession = 0;
    private double sessionPowerSumW = 0.0;
    private int sessionSampleCount = 0;
    private float ewmaChargeCurrentMa = 0f;

    public static void start(Context context) {
        Intent intent = new Intent(context, ChargingMonitorService.class);
        intent.setAction(ACTION_START);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void stop(Context context) {
        Intent intent = new Intent(context, ChargingMonitorService.class);
        intent.setAction(ACTION_STOP);
        context.startService(intent);
    }

    public static void togglePause(Context context) {
        Intent intent = new Intent(context, ChargingMonitorService.class);
        intent.setAction(ACTION_TOGGLE_PAUSE);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        repository = VoltGuardApp.getRepository(this);
        sampleReader = new BatterySampleReader(this);
        calibrationEngine = new OemCalibrationEngine(repository.getPrefsStore());
        capacityResolver = new DesignCapacityResolver(this, repository.getPrefsStore());
        hub = LiveTelemetryHub.getInstance();
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

        promoteToForeground(buildNotification("Starting monitor…", "Tap to view live oscilloscope"));
        hub.setServiceRunning(true);

        sampler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "vg-fgs-sampler");
            t.setDaemon(true);
            return t;
        });
        sampler.scheduleAtFixedRate(this::tickSafe, 0L, 1000L, TimeUnit.MILLISECONDS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_TOGGLE_PAUSE.equals(action)) {
            paused = !paused;
            repository.flushPendingAsync();
            LiveTelemetryHub.UiSnapshot prev = hub.getLatestSnapshot();
            if (prev != null) {
                LiveTelemetryHub.UiSnapshot updated = new LiveTelemetryHub.UiSnapshot(
                        prev.netPowerW, prev.estWallW, prev.currentMa, prev.voltageMv,
                        prev.tempC, prev.slopeCPerMin, prev.socPct, prev.charging,
                        prev.dualCell, paused, true, activeSessionId,
                        savedSamplesInSession, prev.calStatus, prev.thermalLevel, prev.etaTo80);
                hub.postSnapshot(updated);
                updateNotification(updated);
            }
        }
        return START_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        hub.setServiceRunning(false);

        if (sampler != null) {
            sampler.shutdown();
            try {
                sampler.awaitTermination(1500L, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                sampler.shutdownNow();
            }
        }

        // Flush any remaining buffered samples & close active session cleanly on a short worker.
        final ChargeSessionEntity toClose = activeSessionEntity;
        final CoulombIntegrator.SessionResult finalResult =
                toClose != null ? coulombIntegrator.buildResult() : null;
        final double sumW = sessionPowerSumW;
        final int cnt = sessionSampleCount;
        new Thread(() -> {
            repository.flushPendingBlocking();
            if (toClose != null && finalResult != null) {
                applyResultToEntity(toClose, finalResult, sumW, cnt, false);
                repository.updateSessionBlocking(toClose);
            }
        }, "vg-fgs-flush").start();

        super.onDestroy();
    }

    private void tickSafe() {
        if (destroyed || paused) {
            return;
        }

        RawBatterySnapshot raw = sampleReader.read();
        CalibratedSample cal = calibrationEngine.calibrate(raw);
        OemCalibrationRules.Snapshot calSnap = calibrationEngine.getSnapshot();
        ThermalSlopeDetector.Reading therm = slopeDetector.addSample(cal.elapsedNanos, cal.tempTenthsC);

        float netW = cal.getNetPowerW();
        float estWallW = netW > 0.05f
                ? PowerAnalyzer.estimatedWallWatts(netW, PowerAnalyzer.DEFAULT_CONVERSION_EFFICIENCY)
                : 0f;

        if (cal.charging && cal.currentMa > 50f) {
            ewmaChargeCurrentMa = ewmaChargeCurrentMa <= 0f
                    ? cal.currentMa
                    : ewmaChargeCurrentMa + EWMA_ALPHA * (cal.currentMa - ewmaChargeCurrentMa);
        } else if (!cal.charging) {
            ewmaChargeCurrentMa = 0f;
        }

        hub.getRingBuffer().append(
                cal.elapsedNanos,
                cal.currentMa,
                cal.voltageMv,
                netW,
                therm.slope60sCPerMin,
                cal.getTempC(),
                cal.socPct);

        // Manage Room session lifecycle automatically based on charging state.
        if (raw.isPluggedIn() && raw.isCharging()) {
            ensureActiveSession(raw, cal, calSnap.dualCellSeries);
            recordSessionSample(raw, cal, netW, therm.slope60sCPerMin);
        } else if (activeSessionEntity != null) {
            closeActiveSession();
        }

        CcCvPredictor.EtaEstimate eta = null;
        if (cal.charging) {
            DesignCapacityResolver.Result cap = capacityResolver.resolve();
            float capMah = cap.isKnown() ? cap.capacityMah : 5000f;
            float effectiveMa = ewmaChargeCurrentMa > 50f ? ewmaChargeCurrentMa : cal.currentMa;
            eta = CcCvPredictor.estimateEta(
                    cal.socPct,
                    TARGET_SOC_PREVIEW,
                    capMah,
                    effectiveMa,
                    CcCvModelParams.defaultPrior());
        }

        LiveTelemetryHub.UiSnapshot snapshot = new LiveTelemetryHub.UiSnapshot(
                netW,
                estWallW,
                cal.currentMa,
                cal.voltageMv,
                cal.getTempC(),
                therm.slope60sCPerMin,
                cal.socPct,
                cal.charging,
                calSnap.dualCellSeries,
                false,
                true,
                activeSessionId,
                savedSamplesInSession,
                calSnap.status,
                therm.level,
                eta);
        hub.postSnapshot(snapshot);
        updateNotification(snapshot);
    }

    private void ensureActiveSession(RawBatterySnapshot raw, CalibratedSample cal, boolean isDualCell) {
        if (activeSessionEntity != null) {
            return;
        }
        coulombIntegrator.reset();
        ChargeSessionEntity entity = new ChargeSessionEntity();
        entity.startTimeMs = raw.wallTimeMs;
        entity.endTimeMs = raw.wallTimeMs;
        entity.startSoc = cal.socPct;
        entity.endSoc = cal.socPct;
        entity.startChargeCounterUah = cal.chargeCounterUah;
        entity.endChargeCounterUah = cal.chargeCounterUah;
        entity.maxTempC = cal.getTempC();
        entity.maxTempSlopeCPerMin = 0f;
        entity.isDualCell = isDualCell;
        entity.active = true;

        long id = repository.insertSessionBlocking(entity);
        entity.id = id;
        activeSessionId = id;
        activeSessionEntity = entity;
        sessionStartElapsedNanos = cal.elapsedNanos;
        savedSamplesInSession = 0;
        sessionPowerSumW = 0.0;
        sessionSampleCount = 0;
    }

    private void recordSessionSample(
            RawBatterySnapshot raw, CalibratedSample cal, float netW, float slopeCPerMin) {
        coulombIntegrator.addSample(cal);
        sessionPowerSumW += Math.max(0f, netW);
        sessionSampleCount++;

        if (netW > activeSessionEntity.peakWatts) {
            activeSessionEntity.peakWatts = netW;
        }
        float tempC = cal.getTempC();
        if (tempC > activeSessionEntity.maxTempC) {
            activeSessionEntity.maxTempC = tempC;
        }
        if (slopeCPerMin > activeSessionEntity.maxTempSlopeCPerMin) {
            activeSessionEntity.maxTempSlopeCPerMin = slopeCPerMin;
        }
        activeSessionEntity.endTimeMs = raw.wallTimeMs;
        activeSessionEntity.endSoc = cal.socPct;
        if (cal.isValidChargeCounter()) {
            activeSessionEntity.endChargeCounterUah = cal.chargeCounterUah;
        }

        TelemetrySampleEntity row = new TelemetrySampleEntity();
        row.sessionId = activeSessionId;
        row.recordedWallMs = raw.wallTimeMs;
        row.elapsedMs = Math.max(0L, (cal.elapsedNanos - sessionStartElapsedNanos) / 1_000_000L);
        row.socPct = cal.socPct;
        row.currentMa = cal.currentMa;
        row.voltageMv = cal.voltageMv;
        row.powerW = netW;
        row.tempTenthsC = cal.tempTenthsC;
        row.tempSlopeCPerMin = slopeCPerMin;
        row.status = raw.status;
        row.pluggedType = raw.pluggedType;

        repository.enqueueSample(row);
        savedSamplesInSession++;

        // Checkpoint session summary every 15 samples alongside batch flush.
        if (savedSamplesInSession % BatteryRepository.DEFAULT_BATCH_SIZE == 0) {
            CoulombIntegrator.SessionResult mid = coulombIntegrator.buildResult();
            applyResultToEntity(activeSessionEntity, mid, sessionPowerSumW, sessionSampleCount, true);
            repository.updateSessionAsync(copyEntity(activeSessionEntity));
        }
    }

    private void closeActiveSession() {
        repository.flushPendingAsync();
        CoulombIntegrator.SessionResult result = coulombIntegrator.buildResult();
        applyResultToEntity(activeSessionEntity, result, sessionPowerSumW, sessionSampleCount, false);
        repository.updateSessionAsync(copyEntity(activeSessionEntity));
        activeSessionEntity = null;
        activeSessionId = -1L;
        savedSamplesInSession = 0;
        sessionPowerSumW = 0.0;
        sessionSampleCount = 0;
    }

    private static void applyResultToEntity(
            ChargeSessionEntity target,
            CoulombIntegrator.SessionResult res,
            double sumW,
            int count,
            boolean stillActive) {
        target.integratedMah = res.integratedMah;
        target.estimatedFullMah = res.estimatedFullMah;
        target.gapCount = res.gapCount;
        target.confidenceScore = res.confidence.ordinal();
        target.eligibleForHealth = res.eligibleForHealth;
        target.avgWatts = count > 0 ? (float) (sumW / count) : 0f;
        target.active = stillActive;
    }

    private static ChargeSessionEntity copyEntity(ChargeSessionEntity src) {
        ChargeSessionEntity dst = new ChargeSessionEntity();
        dst.id = src.id;
        dst.chargerProfileId = src.chargerProfileId;
        dst.startTimeMs = src.startTimeMs;
        dst.endTimeMs = src.endTimeMs;
        dst.startSoc = src.startSoc;
        dst.endSoc = src.endSoc;
        dst.startChargeCounterUah = src.startChargeCounterUah;
        dst.endChargeCounterUah = src.endChargeCounterUah;
        dst.integratedMah = src.integratedMah;
        dst.estimatedFullMah = src.estimatedFullMah;
        dst.peakWatts = src.peakWatts;
        dst.avgWatts = src.avgWatts;
        dst.maxTempC = src.maxTempC;
        dst.maxTempSlopeCPerMin = src.maxTempSlopeCPerMin;
        dst.gapCount = src.gapCount;
        dst.confidenceScore = src.confidenceScore;
        dst.isDualCell = src.isDualCell;
        dst.eligibleForHealth = src.eligibleForHealth;
        dst.active = src.active;
        return dst;
    }

    private void promoteToForeground(Notification notification) {
        int type = Build.VERSION.SDK_INT >= 34
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                : 0;
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type);
    }

    private void updateNotification(LiveTelemetryHub.UiSnapshot snap) {
        if (notificationManager == null) {
            return;
        }
        String title;
        if (snap.paused) {
            title = String.format(Locale.US, "Paused · %d%% · %.1f °C", snap.socPct, snap.tempC);
        } else {
            title = String.format(
                    Locale.US, "%+.1f W · %d%% · %.1f °C", snap.netPowerW, snap.socPct, snap.tempC);
        }
        String text;
        if (snap.activeSessionId > 0L) {
            text = String.format(
                    Locale.US, "Logging session #%d · %d samples saved",
                    snap.activeSessionId, snap.savedSamples);
        } else {
            text = "Waiting for charger to start a saved session";
        }
        notificationManager.notify(NOTIFICATION_ID, buildNotification(title, text));
    }

    private Notification buildNotification(String title, String contentText) {
        Intent openApp = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 0, openApp, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent pauseIntent = new Intent(this, ChargingMonitorService.class)
                .setAction(ACTION_TOGGLE_PAUSE);
        PendingIntent pausePi = PendingIntent.getService(
                this, 1, pauseIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent stopIntent = new Intent(this, ChargingMonitorService.class)
                .setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        return new NotificationCompat.Builder(this, CHANNEL_LIVE_ID)
                .setSmallIcon(R.drawable.ic_tab_scope)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentPi)
                .addAction(0, paused ? getString(R.string.scope_resume) : getString(R.string.scope_pause), pausePi)
                .addAction(0, getString(R.string.notif_stop), stopPi)
                .build();
    }
}
