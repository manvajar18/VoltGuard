package com.voltguard.app.service;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.voltguard.app.physics.CcCvPredictor;
import com.voltguard.app.physics.OemCalibrationRules;
import com.voltguard.app.physics.ThermalSlopeDetector;
import com.voltguard.app.ui.scope.TelemetryRingBuffer;

/**
 * Process-wide live telemetry hub shared between {@link ChargingMonitorService}
 * and UI ViewModels. Eliminates duplicate hardware polling and Binder boilerplate.
 */
public final class LiveTelemetryHub {
    public static final class UiSnapshot {
        public final float netPowerW;
        public final float estWallW;
        public final float currentMa;
        public final int voltageMv;
        public final float tempC;
        public final float slopeCPerMin;
        public final int socPct;
        public final boolean charging;
        public final boolean dualCell;
        public final boolean paused;
        public final boolean backgroundLogging;
        public final long activeSessionId;
        public final int savedSamples;
        public final OemCalibrationRules.Status calStatus;
        public final ThermalSlopeDetector.Level thermalLevel;
        public final CcCvPredictor.EtaEstimate etaTo80;
        public final int targetSoc;
        public final boolean ccCvLearned;

        public UiSnapshot(
                float netPowerW,
                float estWallW,
                float currentMa,
                int voltageMv,
                float tempC,
                float slopeCPerMin,
                int socPct,
                boolean charging,
                boolean dualCell,
                boolean paused,
                boolean backgroundLogging,
                long activeSessionId,
                int savedSamples,
                OemCalibrationRules.Status calStatus,
                ThermalSlopeDetector.Level thermalLevel,
                CcCvPredictor.EtaEstimate etaTo80,
                int targetSoc,
                boolean ccCvLearned) {
            this.netPowerW = netPowerW;
            this.estWallW = estWallW;
            this.currentMa = currentMa;
            this.voltageMv = voltageMv;
            this.tempC = tempC;
            this.slopeCPerMin = slopeCPerMin;
            this.socPct = socPct;
            this.charging = charging;
            this.dualCell = dualCell;
            this.paused = paused;
            this.backgroundLogging = backgroundLogging;
            this.activeSessionId = activeSessionId;
            this.savedSamples = savedSamples;
            this.calStatus = calStatus;
            this.thermalLevel = thermalLevel;
            this.etaTo80 = etaTo80;
            this.targetSoc = targetSoc;
            this.ccCvLearned = ccCvLearned;
        }
    }

    private static volatile LiveTelemetryHub instance;

    private final TelemetryRingBuffer ringBuffer = new TelemetryRingBuffer();
    private final MutableLiveData<UiSnapshot> snapshotLiveData = new MutableLiveData<>();
    private final MutableLiveData<Boolean> serviceRunning = new MutableLiveData<>(false);
    private volatile boolean serviceRunningFlag = false;
    private volatile UiSnapshot latestSnapshot;

    private LiveTelemetryHub() {
    }

    public static LiveTelemetryHub getInstance() {
        if (instance == null) {
            synchronized (LiveTelemetryHub.class) {
                if (instance == null) {
                    instance = new LiveTelemetryHub();
                }
            }
        }
        return instance;
    }

    public TelemetryRingBuffer getRingBuffer() {
        return ringBuffer;
    }

    public LiveData<UiSnapshot> getSnapshot() {
        return snapshotLiveData;
    }

    public UiSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    public LiveData<Boolean> getServiceRunning() {
        return serviceRunning;
    }

    public boolean isServiceRunning() {
        return serviceRunningFlag;
    }

    public void setServiceRunning(boolean running) {
        serviceRunningFlag = running;
        serviceRunning.postValue(running);
    }

    public void postSnapshot(UiSnapshot snapshot) {
        latestSnapshot = snapshot;
        snapshotLiveData.postValue(snapshot);
    }
}
