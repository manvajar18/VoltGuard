package com.voltguard.app.ui.scope;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.hardware.BatterySampleReader;
import com.voltguard.app.hardware.DesignCapacityResolver;
import com.voltguard.app.hardware.OemCalibrationEngine;
import com.voltguard.app.hardware.RawBatterySnapshot;
import com.voltguard.app.physics.CalibratedSample;
import com.voltguard.app.physics.CcCvModelParams;
import com.voltguard.app.physics.CcCvPredictor;
import com.voltguard.app.physics.OemCalibrationRules;
import com.voltguard.app.physics.PowerAnalyzer;
import com.voltguard.app.physics.ThermalSlopeDetector;
import com.voltguard.app.service.ChargingMonitorService;
import com.voltguard.app.service.LiveTelemetryHub;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Coordinates Live Scope UI with {@link LiveTelemetryHub}.
 *
 * <p>When {@link ChargingMonitorService} is running, sampling happens solely in the foreground
 * service (zero duplicate polling). Otherwise, a lightweight local 1 Hz sampler feeds the same
 * shared ring buffer while the UI is open.
 */
public final class LiveScopeViewModel extends AndroidViewModel {
    private static final float EWMA_ALPHA = 0.25f;

    private final LiveTelemetryHub hub = LiveTelemetryHub.getInstance();
    private final PrefsStore prefsStore;
    private final BatterySampleReader sampleReader;
    private final OemCalibrationEngine calibrationEngine;
    private final DesignCapacityResolver capacityResolver;
    private final ThermalSlopeDetector slopeDetector = new ThermalSlopeDetector();

    private final ScheduledExecutorService fallbackSampler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "vg-scope-preview");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean localPaused = false;
    private float ewmaChargeCurrentMa = 0f;

    public LiveScopeViewModel(@NonNull Application application) {
        super(application);
        prefsStore = VoltGuardApp.getRepository(application).getPrefsStore();
        sampleReader = new BatterySampleReader(application);
        calibrationEngine = new OemCalibrationEngine(prefsStore);
        capacityResolver = new DesignCapacityResolver(application, prefsStore);

        fallbackSampler.scheduleAtFixedRate(this::previewTick, 0L, 1000L, TimeUnit.MILLISECONDS);
    }

    public TelemetryRingBuffer getRingBuffer() {
        return hub.getRingBuffer();
    }

    public LiveData<LiveTelemetryHub.UiSnapshot> getUiSnapshot() {
        return hub.getSnapshot();
    }

    public LiveData<Boolean> getServiceRunning() {
        return hub.getServiceRunning();
    }

    public boolean isPaused() {
        LiveTelemetryHub.UiSnapshot latest = hub.getLatestSnapshot();
        return hub.isServiceRunning() && latest != null ? latest.paused : localPaused;
    }

    public boolean isServiceRunning() {
        return hub.isServiceRunning();
    }

    public void togglePause() {
        if (hub.isServiceRunning()) {
            ChargingMonitorService.togglePause(getApplication());
            return;
        }
        localPaused = !localPaused;
        LiveTelemetryHub.UiSnapshot prev = hub.getLatestSnapshot();
        if (prev != null) {
            hub.postSnapshot(new LiveTelemetryHub.UiSnapshot(
                    prev.netPowerW, prev.estWallW, prev.currentMa, prev.voltageMv,
                    prev.tempC, prev.slopeCPerMin, prev.socPct, prev.charging,
                    prev.dualCell, localPaused, false, -1L, 0,
                    prev.calStatus, prev.thermalLevel, prev.etaTo80,
                    prev.targetSoc, prev.ccCvLearned));
        }
    }

    public void resumeLive() {
        if (hub.isServiceRunning()) {
            LiveTelemetryHub.UiSnapshot latest = hub.getLatestSnapshot();
            if (latest != null && latest.paused) {
                ChargingMonitorService.togglePause(getApplication());
            }
            return;
        }
        localPaused = false;
    }

    public void startBackgroundLogging() {
        ChargingMonitorService.start(getApplication());
    }

    public void stopBackgroundLogging() {
        ChargingMonitorService.stop(getApplication());
    }

    private void previewTick() {
        // Yield immediately whenever the foreground service owns sampling & Room writes.
        if (hub.isServiceRunning() || localPaused) {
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

        int targetSoc = prefsStore.getUnplugTargetSoc();
        CcCvModelParams modelParams = prefsStore.loadCcCvParams();
        slopeDetector.setThresholds(prefsStore.getThermalThresholds());

        CcCvPredictor.EtaEstimate eta = null;
        if (cal.charging) {
            DesignCapacityResolver.Result cap = capacityResolver.resolve();
            float capMah = cap.isKnown() ? cap.capacityMah : 5000f;
            float effectiveMa = ewmaChargeCurrentMa > 50f ? ewmaChargeCurrentMa : cal.currentMa;
            eta = CcCvPredictor.estimateEta(
                    cal.socPct,
                    targetSoc,
                    capMah,
                    effectiveMa,
                    modelParams);
        }

        hub.postSnapshot(new LiveTelemetryHub.UiSnapshot(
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
                false,
                -1L,
                0,
                calSnap.status,
                therm.level,
                eta,
                targetSoc,
                modelParams.sessionCount > 0));
    }

    @Override
    protected void onCleared() {
        fallbackSampler.shutdownNow();
        super.onCleared();
    }
}
