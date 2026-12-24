package com.voltguard.app.ui.charger;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.PrefsStore;
import com.voltguard.app.data.db.ChargerProfileEntity;
import com.voltguard.app.hardware.BatterySampleReader;
import com.voltguard.app.hardware.OemCalibrationEngine;
import com.voltguard.app.hardware.RawBatterySnapshot;
import com.voltguard.app.physics.CalibratedSample;
import com.voltguard.app.physics.ChargerBenchmarkEngine;
import com.voltguard.app.physics.OemCalibrationRules;
import com.voltguard.app.physics.PowerAnalyzer;
import com.voltguard.app.physics.ThermalSlopeDetector;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Orchestrates a 60-second 1 Hz cable/charger benchmark and persists saved profiles in Room.
 * Uses pure-Java {@link PowerAnalyzer}, {@link ThermalSlopeDetector}, and {@link ChargerBenchmarkEngine}.
 */
public final class ChargerTestViewModel extends AndroidViewModel {
    public static final int TEST_DURATION_SECONDS = 60;

    public enum Status {
        IDLE,
        RUNNING,
        DONE,
        ERROR
    }

    public static final class BenchmarkUiState {
        public final Status status;
        public final int elapsedSec;
        public final float liveWatts;
        public final float peakWatts;
        public final float avgWatts;
        public final float avgVoltageMv;
        public final int voltageSagMv;
        public final float voltageStdDevMv;
        public final float maxTempC;
        public final float maxSlopeCPerMin;
        public final int startSocPct;
        public final boolean dualCell;
        public final float baselineBestWatts;
        public final ChargerBenchmarkEngine.Result result;
        public final String message;
        public final boolean saved;

        public BenchmarkUiState(
                Status status,
                int elapsedSec,
                float liveWatts,
                float peakWatts,
                float avgWatts,
                float avgVoltageMv,
                int voltageSagMv,
                float voltageStdDevMv,
                float maxTempC,
                float maxSlopeCPerMin,
                int startSocPct,
                boolean dualCell,
                float baselineBestWatts,
                ChargerBenchmarkEngine.Result result,
                String message,
                boolean saved) {
            this.status = status;
            this.elapsedSec = elapsedSec;
            this.liveWatts = liveWatts;
            this.peakWatts = peakWatts;
            this.avgWatts = avgWatts;
            this.avgVoltageMv = avgVoltageMv;
            this.voltageSagMv = voltageSagMv;
            this.voltageStdDevMv = voltageStdDevMv;
            this.maxTempC = maxTempC;
            this.maxSlopeCPerMin = maxSlopeCPerMin;
            this.startSocPct = startSocPct;
            this.dualCell = dualCell;
            this.baselineBestWatts = baselineBestWatts;
            this.result = result;
            this.message = message;
            this.saved = saved;
        }

        public static BenchmarkUiState idle() {
            return new BenchmarkUiState(
                    Status.IDLE, 0, 0f, 0f, 0f, 0f, 0, 0f, 0f, 0f, 0, false, 0f, null, null, false);
        }
    }

    private final BatteryRepository repository;
    private final PrefsStore prefsStore;
    private final BatterySampleReader sampleReader;
    private final OemCalibrationEngine calibrationEngine;
    private final MutableLiveData<BenchmarkUiState> uiState =
            new MutableLiveData<>(BenchmarkUiState.idle());
    private final LiveData<List<ChargerProfileEntity>> profiles;

    private ScheduledExecutorService executor;
    private ThermalSlopeDetector slopeDetector;
    private final int[] voltagesMv = new int[TEST_DURATION_SECONDS];
    private int sampleCount = 0;
    private double sumWatts = 0.0;
    private float peakWatts = 0f;
    private float maxTempC = -100f;
    private float maxSlopeCPerMin = 0f;
    private int startSocPct = 0;
    private boolean dualCell = false;
    private float baselineBestWatts = 0f;
    private volatile boolean runCancelled = false;

    public ChargerTestViewModel(@NonNull Application application) {
        super(application);
        this.repository = VoltGuardApp.getRepository(application);
        this.prefsStore = repository.getPrefsStore();
        this.sampleReader = new BatterySampleReader(application);
        this.calibrationEngine = new OemCalibrationEngine(prefsStore);
        this.profiles = repository.observeChargerProfiles();
    }

    public LiveData<BenchmarkUiState> getUiState() {
        return uiState;
    }

    public LiveData<List<ChargerProfileEntity>> getProfiles() {
        return profiles;
    }

    public synchronized void startBenchmark() {
        stopExecutor();

        RawBatterySnapshot initial = sampleReader.read();
        if (!initial.isPluggedIn() || !initial.isCharging()) {
            uiState.setValue(new BenchmarkUiState(
                    Status.ERROR, 0, 0f, 0f, 0f, 0f, 0, 0f, 0f, 0f,
                    initial.socPct, false, 0f, null,
                    "Plug in a charger before starting the 60-second test", false));
            return;
        }

        sampleCount = 0;
        sumWatts = 0.0;
        peakWatts = 0f;
        maxTempC = -100f;
        maxSlopeCPerMin = 0f;
        startSocPct = initial.socPct;
        dualCell = false;
        runCancelled = false;

        slopeDetector = new ThermalSlopeDetector(prefsStore.getThermalThresholds(), 120);

        uiState.setValue(new BenchmarkUiState(
                Status.RUNNING, 0, 0f, 0f, 0f, 0f, 0, 0f, 0f, 0f,
                startSocPct, false, 0f, null, null, false));

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "vg-charger-bench");
            t.setDaemon(true);
            return t;
        });

        executor.execute(() -> {
            baselineBestWatts = repository.getBestChargerAvgWattsSync();
            if (runCancelled) {
                return;
            }
            ScheduledExecutorService exec = getExecutorSafe();
            if (exec != null && !exec.isShutdown()) {
                exec.scheduleAtFixedRate(this::tickSafe, 0L, 1L, TimeUnit.SECONDS);
            }
        });
    }

    public synchronized void cancelBenchmark() {
        runCancelled = true;
        stopExecutor();
        uiState.setValue(BenchmarkUiState.idle());
    }

    public void saveProfile(String name, int ratedWatts, Runnable onSaved) {
        BenchmarkUiState current = uiState.getValue();
        if (current == null || current.status != Status.DONE || current.result == null || current.saved) {
            return;
        }

        ChargerProfileEntity entity = new ChargerProfileEntity();
        String safeName = (name == null || name.trim().isEmpty()) ? "Charger test" : name.trim();
        if (safeName.length() > 64) {
            safeName = safeName.substring(0, 64);
        }
        entity.name = safeName;
        entity.ratedWatts = Math.max(0, Math.min(1000, ratedWatts));
        entity.avgMeasuredWatts = current.avgWatts;
        entity.peakWatts = current.peakWatts;
        entity.avgVoltageMv = current.avgVoltageMv;
        entity.voltageSagMv = current.voltageSagMv;
        entity.avgTempSlopeCPerMin = current.maxSlopeCPerMin;
        entity.fittedKneeSoc = prefsStore.loadCcCvParams().kneeSoc;
        entity.fittedDecayK = prefsStore.loadCcCvParams().decayK;
        entity.sessionCount = 1;
        entity.verdict = current.result.verdict.name();
        entity.lastTestedMs = System.currentTimeMillis();

        final BenchmarkUiState updatedState = new BenchmarkUiState(
                current.status,
                current.elapsedSec,
                current.liveWatts,
                current.peakWatts,
                current.avgWatts,
                current.avgVoltageMv,
                current.voltageSagMv,
                current.voltageStdDevMv,
                current.maxTempC,
                current.maxSlopeCPerMin,
                current.startSocPct,
                current.dualCell,
                current.baselineBestWatts,
                current.result,
                current.message,
                true);

        repository.insertChargerProfileAsync(entity, () -> {
            uiState.postValue(updatedState);
            if (onSaved != null) {
                onSaved.run();
            }
        });
    }

    public void deleteProfile(long profileId) {
        repository.deleteChargerProfileAsync(profileId);
    }

    private synchronized ScheduledExecutorService getExecutorSafe() {
        return executor;
    }

    private void tickSafe() {
        if (runCancelled) {
            return;
        }
        RawBatterySnapshot raw = sampleReader.read();
        if (!raw.isPluggedIn()) {
            runCancelled = true;
            stopExecutorAsync();
            uiState.postValue(new BenchmarkUiState(
                    Status.ERROR, sampleCount, 0f, peakWatts,
                    sampleCount > 0 ? (float) (sumWatts / sampleCount) : 0f,
                    0f, 0, 0f, Math.max(0f, maxTempC), maxSlopeCPerMin,
                    startSocPct, dualCell, baselineBestWatts, null,
                    "Charger disconnected mid-test. Reconnect and run again", false));
            return;
        }

        CalibratedSample cal = calibrationEngine.calibrate(raw);
        OemCalibrationRules.Snapshot calSnap = calibrationEngine.getSnapshot();
        ThermalSlopeDetector.Reading therm = slopeDetector.addSample(cal.elapsedNanos, cal.tempTenthsC);

        float liveW = Math.max(0f, cal.getNetPowerW());
        float tempC = cal.getTempC();
        float slope = therm.slope60sCPerMin;
        dualCell = calSnap.dualCellSeries || PowerAnalyzer.isDualCellVoltage(cal.voltageMv);

        if (sampleCount < TEST_DURATION_SECONDS) {
            voltagesMv[sampleCount] = cal.voltageMv;
            sampleCount++;
        }
        sumWatts += liveW;
        if (liveW > peakWatts) {
            peakWatts = liveW;
        }
        if (tempC > maxTempC) {
            maxTempC = tempC;
        }
        if (slope > maxSlopeCPerMin) {
            maxSlopeCPerMin = slope;
        }

        PowerAnalyzer.VoltageStats vStats =
                PowerAnalyzer.calculateVoltageStats(voltagesMv, sampleCount);
        float avgW = sampleCount > 0 ? (float) (sumWatts / sampleCount) : 0f;

        if (sampleCount >= TEST_DURATION_SECONDS) {
            ChargerBenchmarkEngine.Input input = new ChargerBenchmarkEngine.Input(
                    peakWatts,
                    avgW,
                    vStats.avgMv,
                    vStats.sagMv,
                    vStats.stdDevMv,
                    maxSlopeCPerMin,
                    maxTempC,
                    startSocPct,
                    baselineBestWatts,
                    dualCell);
            ChargerBenchmarkEngine.Result result = ChargerBenchmarkEngine.evaluate(input);
            runCancelled = true;
            stopExecutorAsync();
            uiState.postValue(new BenchmarkUiState(
                    Status.DONE,
                    TEST_DURATION_SECONDS,
                    liveW,
                    peakWatts,
                    avgW,
                    vStats.avgMv,
                    vStats.sagMv,
                    vStats.stdDevMv,
                    maxTempC,
                    maxSlopeCPerMin,
                    startSocPct,
                    dualCell,
                    baselineBestWatts,
                    result,
                    null,
                    false));
        } else {
            uiState.postValue(new BenchmarkUiState(
                    Status.RUNNING,
                    sampleCount,
                    liveW,
                    peakWatts,
                    avgW,
                    vStats.avgMv,
                    vStats.sagMv,
                    vStats.stdDevMv,
                    maxTempC,
                    maxSlopeCPerMin,
                    startSocPct,
                    dualCell,
                    baselineBestWatts,
                    null,
                    null,
                    false));
        }
    }

    private synchronized void stopExecutor() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private void stopExecutorAsync() {
        final ScheduledExecutorService toStop;
        synchronized (this) {
            toStop = executor;
            executor = null;
        }
        if (toStop != null) {
            toStop.shutdownNow();
        }
    }

    @Override
    protected void onCleared() {
        runCancelled = true;
        stopExecutor();
        super.onCleared();
    }
}
