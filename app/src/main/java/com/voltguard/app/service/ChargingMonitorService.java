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
import android.os.SystemClock;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import com.voltguard.app.R;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.PrefsStore;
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
 * User-initiated {@code specialUse} foreground service logging 1 Hz charging telemetry into
 * Room SQLite, running online CC->CV curve fitting, and firing unplug/thermal safety alarms.
 */
public final class ChargingMonitorService extends Service {
    public static final String CHANNEL_LIVE_ID = "vg_monitor_live";
    public static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_START = "com.voltguard.app.action.START_MONITOR";
    public static final String ACTION_STOP = "com.voltguard.app.action.STOP_MONITOR";
    public static final String ACTION_TOGGLE_PAUSE = "com.voltguard.app.action.TOGGLE_PAUSE";
    public static final String ACTION_SNOOZE_THERMAL = "com.voltguard.app.action.SNOOZE_THERMAL";
    public static final String ACTION_REFRESH_SETTINGS = "com.voltguard.app.action.REFRESH_SETTINGS";

    private static final float EWMA_ALPHA = 0.25f;
    private static final int MAX_FIT_POINTS = 512;

    private BatteryRepository repository;
    private PrefsStore prefsStore;
    private BatterySampleReader sampleReader;
    private OemCalibrationEngine calibrationEngine;
    private DesignCapacityResolver capacityResolver;
    private AlertController alertController;
    private LiveTelemetryHub hub;

    private final ThermalSlopeDetector slopeDetector = new ThermalSlopeDetector();
    private final CoulombIntegrator coulombIntegrator = new CoulombIntegrator();

    // Compact primitive buffers for online CC->CV curve fitting at session close.
    private final float[] fitSocPoints = new float[MAX_FIT_POINTS];
    private final float[] fitCurrentPoints = new float[MAX_FIT_POINTS];
    private int fitCount = 0;
    private int lastFitSoc = -1;

    private ScheduledExecutorService sampler;
    private NotificationManager notificationManager;

    private volatile boolean paused = false;
    private volatile boolean destroyed = false;

    private long activeSessionId = -1L;
    private ChargeSessionEntity activeSessionEntity;
    private long sessionStartElapsedNanos = 0L;
    private int savedSamplesInSession = 0;
    private double sessionPowerSumW = 0.0;
    private int sessionSampleCount = 0;
    private float ewmaChargeCurrentMa = 0f;
    private int cachedTargetSoc = PrefsStore.DEFAULT_UNPLUG_TARGET;
    private CcCvModelParams cachedCcCvParams = CcCvModelParams.defaultPrior();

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

    public static void notifySettingsChanged(Context context) {
        if (!LiveTelemetryHub.getInstance().isServiceRunning()) {
            return;
        }
        Intent intent = new Intent(context, ChargingMonitorService.class);
        intent.setAction(ACTION_REFRESH_SETTINGS);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        repository = VoltGuardApp.getRepository(this);
        prefsStore = repository.getPrefsStore();
        sampleReader = new BatterySampleReader(this);
        calibrationEngine = new OemCalibrationEngine(prefsStore);
        capacityResolver = new DesignCapacityResolver(this, prefsStore);
        alertController = new AlertController(this, prefsStore);
        hub = LiveTelemetryHub.getInstance();
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

        refreshCachedPrefs();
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
        } else if (ACTION_SNOOZE_THERMAL.equals(action)) {
            slopeDetector.snoozeCritical(SystemClock.elapsedRealtimeNanos());
            alertController.cancelThermalNotification();
        } else if (ACTION_REFRESH_SETTINGS.equals(action)) {
            refreshCachedPrefs();
        } else if (ACTION_TOGGLE_PAUSE.equals(action)) {
            paused = !paused;
            repository.flushPendingAsync();
            LiveTelemetryHub.UiSnapshot prev = hub.getLatestSnapshot();
            if (prev != null) {
                LiveTelemetryHub.UiSnapshot updated = new LiveTelemetryHub.UiSnapshot(
                        prev.netPowerW, prev.estWallW, prev.currentMa, prev.voltageMv,
                        prev.tempC, prev.slopeCPerMin, prev.socPct, prev.charging,
                        prev.dualCell, paused, true, activeSessionId,
                        savedSamplesInSession, prev.calStatus, prev.thermalLevel,
                        prev.etaTo80, cachedTargetSoc, cachedCcCvParams.sessionCount > 0);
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

        final ChargeSessionEntity toClose = activeSessionEntity;
        final CoulombIntegrator.SessionResult finalResult =
                toClose != null ? coulombIntegrator.buildResult() : null;
        final double sumW = sessionPowerSumW;
        final int cnt = sessionSampleCount;
        fitAndPersistCcCvModel();

        new Thread(() -> {
            repository.flushPendingBlocking();
            if (toClose != null && finalResult != null) {
                applyResultToEntity(toClose, finalResult, sumW, cnt, false);
                repository.updateSessionBlocking(toClose);
            }
        }, "vg-fgs-flush").start();

        super.onDestroy();
    }

    private void refreshCachedPrefs() {
        cachedTargetSoc = prefsStore.getUnplugTargetSoc();
        cachedCcCvParams = prefsStore.loadCcCvParams();
        slopeDetector.setThresholds(prefsStore.getThermalThresholds());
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

        if (raw.isPluggedIn() && raw.isCharging()) {
            ensureActiveSession(raw, cal, calSnap.dualCellSeries);
            recordSessionSample(raw, cal, netW, therm.slope60sCPerMin);
        } else if (activeSessionEntity != null) {
            closeActiveSession();
        }

        // Check unplug target & critical thermal alerts
        alertController.checkUnplugTarget(cal.socPct, cal.charging, raw.isPluggedIn());
        alertController.checkThermal(therm);

        CcCvPredictor.EtaEstimate eta = null;
        if (cal.charging) {
            DesignCapacityResolver.Result cap = capacityResolver.resolve();
            float capMah = cap.isKnown() ? cap.capacityMah : 5000f;
            float effectiveMa = ewmaChargeCurrentMa > 50f ? ewmaChargeCurrentMa : cal.currentMa;
            eta = CcCvPredictor.estimateEta(
                    cal.socPct,
                    cachedTargetSoc,
                    capMah,
                    effectiveMa,
                    cachedCcCvParams);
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
                eta,
                cachedTargetSoc,
                cachedCcCvParams.sessionCount > 0);
        hub.postSnapshot(snapshot);
        updateNotification(snapshot);
    }

    private void ensureActiveSession(RawBatterySnapshot raw, CalibratedSample cal, boolean isDualCell) {
        if (activeSessionEntity != null) {
            return;
        }
        coulombIntegrator.reset();
        fitCount = 0;
        lastFitSoc = -1;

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

        // Collect 1 curve-fitting point per SoC% change (or every 15s) while charging.
        if (fitCount < MAX_FIT_POINTS
                && cal.currentMa > 100f
                && (cal.socPct != lastFitSoc || savedSamplesInSession % 15 == 0)) {
            fitSocPoints[fitCount] = cal.socPct;
            fitCurrentPoints[fitCount] = cal.currentMa;
            fitCount++;
            lastFitSoc = cal.socPct;
        }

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

        if (savedSamplesInSession % BatteryRepository.DEFAULT_BATCH_SIZE == 0) {
            CoulombIntegrator.SessionResult mid = coulombIntegrator.buildResult();
            applyResultToEntity(activeSessionEntity, mid, sessionPowerSumW, sessionSampleCount, true);
            repository.updateSessionAsync(copyEntity(activeSessionEntity));
        }
    }

    private void closeActiveSession() {
        fitAndPersistCcCvModel();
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

    private void fitAndPersistCcCvModel() {
        if (fitCount < 10) {
            return;
        }
        CcCvModelParams previous = prefsStore.loadCcCvParams();
        CcCvModelParams updated = CcCvPredictor.fitFromSession(
                fitSocPoints, fitCurrentPoints, fitCount, previous);
        if (updated.sessionCount > previous.sessionCount) {
            prefsStore.saveCcCvParams(updated);
            cachedCcCvParams = updated;
        }
        fitCount = 0;
        lastFitSoc = -1;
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
