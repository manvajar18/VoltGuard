package com.voltguard.app.ui.scope;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Owns the 1 Hz hardware telemetry sampler, ring buffer, thermal slope detector,
 * and live readouts for {@link LiveScopeFragment}. Survives configuration changes cleanly.
 */
public final class LiveScopeViewModel extends AndroidViewModel {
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
        public final OemCalibrationRules.Status calStatus;
        public final ThermalSlopeDetector.Level thermalLevel;
        public final CcCvPredictor.EtaEstimate etaTo80;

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
                OemCalibrationRules.Status calStatus,
                ThermalSlopeDetector.Level thermalLevel,
                CcCvPredictor.EtaEstimate etaTo80) {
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
            this.calStatus = calStatus;
            this.thermalLevel = thermalLevel;
            this.etaTo80 = etaTo80;
        }
    }

    private static final float TARGET_SOC_PREVIEW = 80.0f;
    private static final float EWMA_ALPHA = 0.25f;

    private final BatterySampleReader sampleReader;
    private final OemCalibrationEngine calibrationEngine;
    private final DesignCapacityResolver capacityResolver;
    private final ThermalSlopeDetector slopeDetector = new ThermalSlopeDetector();
    private final TelemetryRingBuffer ringBuffer = new TelemetryRingBuffer();
    private final MutableLiveData<UiSnapshot> liveUi = new MutableLiveData<>();

    private final ScheduledExecutorService sampler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "vg-scope-sampler");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean paused = false;
    private float ewmaChargeCurrentMa = 0f;
    private UiSnapshot lastSnapshot;

    public LiveScopeViewModel(@NonNull Application application) {
        super(application);
        PrefsStore prefs = new PrefsStore(application);
        sampleReader = new BatterySampleReader(application);
        calibrationEngine = new OemCalibrationEngine(prefs);
        capacityResolver = new DesignCapacityResolver(application, prefs);

        sampler.scheduleAtFixedRate(this::sampleTick, 0L, 1000L, TimeUnit.MILLISECONDS);
    }

    public TelemetryRingBuffer getRingBuffer() {
        return ringBuffer;
    }

    public LiveData<UiSnapshot> getUiSnapshot() {
        return liveUi;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean shouldPause) {
        this.paused = shouldPause;
        UiSnapshot prev = lastSnapshot;
        if (prev != null) {
            UiSnapshot updated = new UiSnapshot(
                    prev.netPowerW,
                    prev.estWallW,
                    prev.currentMa,
                    prev.voltageMv,
                    prev.tempC,
                    prev.slopeCPerMin,
                    prev.socPct,
                    prev.charging,
                    prev.dualCell,
                    shouldPause,
                    prev.calStatus,
                    prev.thermalLevel,
                    prev.etaTo80);
            lastSnapshot = updated;
            liveUi.postValue(updated);
        }
    }

    private void sampleTick() {
        if (paused) {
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

        ringBuffer.append(
                cal.elapsedNanos,
                cal.currentMa,
                cal.voltageMv,
                netW,
                therm.slope60sCPerMin,
                cal.getTempC(),
                cal.socPct);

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

        UiSnapshot next = new UiSnapshot(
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
                calSnap.status,
                therm.level,
                eta);
        lastSnapshot = next;
        liveUi.postValue(next);
    }

    @Override
    protected void onCleared() {
        sampler.shutdownNow();
        super.onCleared();
    }
}
