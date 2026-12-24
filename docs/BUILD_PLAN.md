# VoltGuard — Frozen Day-1 Architecture & Phase-Wise Build Plan

> **Distribution target:** GitHub Releases (direct APK, ₹0 forever). Google Play submission is intentionally deferred.
> **Package / Application ID:** `com.voltguard.app` · **`minSdk`:** `26` (Android 8.0+) · **100% Pure Java** (zero Kotlin, zero Compose, zero KSP/KAPT, zero `INTERNET` permission).

---

## 1. Local Environment Snapshot (Audited in Phase 0)

| Component | Detected Path / Version | Notes |
| :--- | :--- | :--- |
| Git | `2.56.1.windows.1` (`manvajar18 <manvajar@gmail.com>`) | Ready |
| Android Studio | `M:\Android Studio` (`AndroidStudio2026.2.2`, bundled JBR 25.0.4.1) | Ready |
| Standalone JDK | `C:\Users\manva\.jdks\jbr-21.0.11\bin\java.exe` (OpenJDK 21.0.11) | Use as `JAVA_HOME` for CLI Gradle builds (exceeds JDK 17 requirement) |
| Android SDK | `C:\Users\manva\AppData\Local\Android\Sdk` | `platform-tools` (`adb` 37.0.3), `emulator`, `system-images`, `build-tools` `34.0.0` & `36.0.0` |
| Installed Platforms | `android-34`, `android-37.0` (`sources/android-37.0`) | Note: `android-36` is not installed yet; in Phase 1 we will either use `compileSdk 37` (if AGP 9.x supports it cleanly) or install `android-36` via SDK Manager |
| Cached Gradle | `gradle-9.6.0-bin` (and `gradle-8.7-bin`) | Ready for fast wrapper setup in Phase 1 |
| GitHub CLI (`gh`) | Connected via GitHub plugin (`manvajar18`) | Remote: `https://github.com/manvajar18/VoltGuard` (public, ready for Phase commits & Releases) |

---

## 2. System Architecture

```mermaid
flowchart TD
    subgraph HW["Hardware & OS Layer"]
        BM["BatteryManager (raw properties)"]
        BC["ACTION_BATTERY_CHANGED sticky broadcast"]
        CLK["SystemClock.elapsedRealtimeNanos()"]
    end

    subgraph CAL["Calibration & Buffering"]
        RAW["BatterySampleReader"]
        OEM["OemCalibrationEngine (uA/mA, sign, 2S dual-cell)"]
        BUF["TelemetryRingBuffer (primitive float[]/long[])"]
    end

    subgraph PHY["Pure-Java Physics Engine (Zero Android Imports)"]
        WATT["PowerAnalyzer (net W, est. wall W, sag)"]
        COUL["CoulombIntegrator (trapezoidal mAh)"]
        THERM["ThermalSlopeDetector (OLS dT/dt)"]
        CCCV["CcCvPredictor (piecewise CC -> CV ETA)"]
        BENCH["ChargerBenchmarkEngine (verdict & score)"]
    end

    subgraph DATA["Persistence & Service"]
        SVC["ChargingMonitorService (FGS specialUse)"]
        ALRT["AlertController (80% unplug & thermal alarms)"]
        DB["Room SQLite (charge_sessions, telemetry_samples, charger_profiles)"]
        PREF["PrefsStore (SharedPreferences calibration & settings)"]
    end

    subgraph UI["UI Layer (Material 3 XML + Custom Canvas)"]
        VM["ViewModels (LiveData snapshots)"]
        SCOPE["OscilloscopeView (60fps Choreographer Canvas)"]
        SCREENS["4 Tabs: Live Scope, Health Lab, Charger Test, History"]
    end

    BM --> RAW
    BC --> RAW
    CLK --> RAW
    RAW --> OEM
    OEM --> BUF
    OEM --> WATT
    OEM --> COUL
    OEM --> THERM
    WATT --> CCCV
    THERM --> ALRT
    CCCV --> ALRT
    WATT --> BENCH
    THERM --> BENCH
    COUL --> DB
    OEM --> PREF
    SVC --> RAW
    SVC --> DB
    SVC --> ALRT
    DB --> VM
    BUF --> SCOPE
    VM --> SCREENS
```

### Threading Model
- **Sampler (`ScheduledExecutorService`):** 1 Hz steady telemetry in background; optional 2–4 Hz while Live Scope is visible. Always uses `SystemClock.elapsedRealtimeNanos()` for `dt` (immune to wall-clock adjustments).
- **Render (`Choreographer` / `postInvalidateOnAnimation`):** 60fps smooth scrolling over primitive `float[]` ring buffers with **zero allocations inside `onDraw()`**.
- **DB Writer (`SingleThreadExecutor`):** Batched every 10–30 samples + immediate flush on unplug/stop.
- **Main Thread:** UI inflation, `LiveData` observers, touch scrub/pinch only.

---

## 3. Physics, Calibration & Hardware Honesty

- **OEM Auto-Calibration (`OemCalibrationEngine`):**
  - Sliding median unit detection (`μA` vs `mA`) with hysteresis during 99–100% trickle charge.
  - Sign polarity check against `EXTRA_STATUS == BATTERY_STATUS_CHARGING` and `EXTRA_PLUGGED != 0` across 5 consecutive non-zero samples (`+mA` = charging, `-mA` = discharging).
  - Dual-cell series (`2S`) detection when sustained `voltageMv > 5800` (common on 65W–120W OnePlus/Oppo/Realme/Vivo/Xiaomi devices); computes real pack wattage `P = (V_mV * I_mA) / 1e6`.
  - Locked per `Build.FINGERPRINT` in `SharedPreferences` with manual override in Settings + side-by-side Raw Diagnostics screen.
- **Design Capacity (`DesignCapacityResolver`):**
  1. User-confirmed mAh (always wins).
  2. Guarded `PowerProfile.getBatteryCapacity()` reflection fallback (`1000..12000 mAh` sanity bounds, 2S single-cell-equivalent note).
  3. Optional `EXTRA_CYCLE_COUNT` readout (API 34+; gracefully hidden when `-1`).
- **Coulomb Counting (`CoulombIntegrator`):**
  - Trapezoidal rule `Q_mAh = sum(((I_k + I_{k-1}) / 2) * (dt_k / 3600))`.
  - Rejects/segments gaps `dt > 30 s`; requires `ΔSoC >= 35%` (`>= 50%` for High confidence) and `15°C–40°C` session temp.
  - Cross-checks against `BATTERY_PROPERTY_CHARGE_COUNTER` (`μAh`) delta when reported.
  - Trimmed rolling median across last 5–10 qualifying sessions, shown with `±%` uncertainty band.
- **Thermal Slope (`ThermalSlopeDetector`):**
  - Ordinary least-squares linear regression over 60s and 180s sliding windows (robust against `0.1°C` / `1.0°C` thermistor quantization).
  - Hysteretic thresholds frozen in [DESIGN_TOKENS.md](DESIGN_TOKENS.md).
- **Piecewise CC→CV ETA (`CcCvPredictor`):**
  - CC/plateau EWMA current below `S_knee` (~70% prior) + exponential taper `I(s) = I_knee * exp(-k * (s - S_knee))` fitted per charger profile.
  - Numerically integrated in `0.5%` SoC steps and displayed alongside linear ETA so real users see the difference.
- **Honest Hardware Notes (Shown In-App):**
  - `BatteryManager` reports *battery-side* net current (after cable/charger loss and minus active screen/CPU load).
  - Software cannot read USB-PD E-Marker chips directly; VoltGuard flags fake/degraded cables via voltage sag, sustained wattage, and heating slope.

---

## 4. Target Pure-Java Package Structure

```text
VoltGuard/
├── docs/                                   # BUILD_PLAN.md, DESIGN_TOKENS.md, PHASE_LOG.md
├── gradle/libs.versions.toml               # Free AndroidX + Room + Work + JUnit versions
├── build.gradle                            # Root Groovy build (AGP 9.x, zero Kotlin)
├── settings.gradle
├── gradle.properties
└── app/
    ├── build.gradle                        # com.voltguard.app, Java 17, minSdk 26
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml         # Zero INTERNET; specialUse FGS; FileProvider
        │   ├── java/com/voltguard/app/
        │   │   ├── VoltGuardApp.java
        │   │   ├── hardware/               # RawBatterySnapshot, BatterySampleReader, OemCalibrationEngine, DesignCapacityResolver
        │   │   ├── physics/                # ZERO android.* imports!
        │   │   ├── data/                   # db/ (Room v1 entities/DAOs), PrefsStore, BatteryRepository
        │   │   ├── service/                # ChargingMonitorService, AlertController, PowerEventReceiver, MaintenanceWorker
        │   │   ├── ui/                     # MainActivity, scope/, health/, charger/, history/, settings/
        │   │   └── util/                   # FormatUtils, CsvExporter, OemBatteryGuide
        │   └── res/                        # Material 3 daylight & night layouts, values, xml/file_paths.xml
        └── test/java/com/voltguard/app/physics/
```

---

## 5. Free Gradle Blueprint (Phase 1 Target)

- AGP `9.x` (Gradle `9.x`, JDK 17+ / using local JDK 21)
- `androidx.appcompat:appcompat:1.8.0`
- `com.google.android.material:material:1.14.0`
- `androidx.constraintlayout:constraintlayout:2.2.0`
- `androidx.lifecycle:lifecycle-viewmodel:2.11.1` & `lifecycle-livedata:2.11.1`
- `androidx.room:room-runtime:2.8.5` + `annotationProcessor` `androidx.room:room-compiler:2.8.5`
- `androidx.work:work-runtime:2.12.0`
- `junit:junit:4.13.2` + `androidx.room:room-testing:2.8.5`
- Exact `compileSdk` (`36` or `37`) and latest patch of AGP `9.x` verified during Phase 1 Gradle sync.

---

## 6. Room SQLite Schema Summary

- **`charger_profiles`**: `id`, `name`, `ratedWatts`, `avgMeasuredWatts`, `peakWatts`, `avgVoltageMv`, `voltageSagMv`, `avgTempSlopeCPerMin`, `fittedKneeSoc`, `fittedDecayK`, `sessionCount`, `verdict`, `lastTestedMs`.
- **`charge_sessions`**: `id`, `chargerProfileId (FK)`, `startTimeMs`, `endTimeMs`, `startSoc`, `endSoc`, `startChargeCounterUah`, `endChargeCounterUah`, `integratedMah`, `estimatedFullMah`, `peakWatts`, `avgWatts`, `maxTempC`, `maxTempSlopeCPerMin`, `gapCount`, `confidenceScore`, `isDualCell`, `eligibleForHealth`.
- **`telemetry_samples`**: `id`, `sessionId (FK CASCADE)`, `elapsedMs`, `socPct`, `currentMa`, `voltageMv`, `powerW`, `tempTenthsC`, `tempSlopeCPerMin`, `status`, `pluggedType`.
- **Retention:** Keep `charger_profiles` and `charge_sessions` indefinitely; auto-prune raw `telemetry_samples` older than 30 days (< 5 MB total DB size).

---

## 7. Phase-Wise Verification Gates (Git Commit After Every Phase)

| Phase | Deliverables | Verification Gate | Git Commit Convention |
| :--- | :--- | :--- | :--- |
| **Phase 0** | Toolchain audit, `.gitignore`, `README.md`, `docs/*` | JDK 17+ verified, Git repo initialized, decisions frozen | `chore(phase-0): ...` |
| **Phase 1** | Gradle skeleton + pure-Java `physics/` + JUnit 4 suite | `./gradlew testDebugUnitTest` 100% pass; `./gradlew assembleDebug` green | `feat(phase-1): ...` |
| **Phase 2** | `hardware/`, `PrefsStore`, `RawDiagnosticsActivity` | Verified live raw vs calibrated readings on real device | `feat(phase-2): ...` |
| **Phase 3** | `OscilloscopeView`, `TelemetryRingBuffer`, `LiveScopeFragment` | Zero-alloc `onDraw()`, 60fps scrolling, daylight/dark themes | `feat(phase-3): ...` |
| **Phase 4** | `ChargingMonitorService` (`specialUse`), Room DB, `MaintenanceWorker` | 15-min locked charging log persisted gap-free in Room | `feat(phase-4): ...` |
| **Phase 5** | `HealthLabFragment`, `HistoryFragment`, `SessionDetailActivity` | Real charge session yields realistic `mAh` + confidence band | `feat(phase-5): ...` |
| **Phase 6** | Online `CcCvPredictor`, `AlertController`, `SettingsFragment`, guide | `adb shell dumpsys battery` triggers 80% & 45°C alerts cleanly | `feat(phase-6): ...` |
| **Phase 7** | `ChargerTestFragment`, `CsvExporter`, R8 rules, GitHub Release APK | 2-cable comparison passes; release APK `< 4 MB`; zero `INTERNET` permission | `release(v1.0.0): ...` |
