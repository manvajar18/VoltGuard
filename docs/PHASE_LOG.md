# VoltGuard — Phase Log & Verification Record

Every completed phase appends its audit notes, verification gate results, and Git commit reference here.

---

## Phase 0 — Environment Audit, Repo Init & Spec Freeze
- **Date:** 2026-12-24
- **Status:** ✅ Complete (pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Decisions Locked:**
  - Package / Application ID: `com.voltguard.app`
  - `minSdk`: `26` (Android 8.0+)
  - Language: 100% pure Java (zero Kotlin, zero Compose, zero KSP/KAPT)
  - Privacy/Cost: ₹0 forever, zero `INTERNET` permission
  - Distribution: **GitHub Releases** (direct APK; Play Store deferred)
- **Local Toolchain Audit:**
  - `git version 2.56.1.windows.1` (`manvajar18 <manvajar@gmail.com>`)
  - Android Studio at `M:\Android Studio` (`AndroidStudio2026.2.2`, bundled JBR OpenJDK `25.0.4.1`)
  - Standalone JDK at `C:\Users\manva\.jdks\jbr-21.0.11\bin\java.exe` (OpenJDK `21.0.11` — satisfies JDK 17+ requirement for AGP 9.x)
  - Android SDK at `C:\Users\manva\AppData\Local\Android\Sdk` (`adb` `37.0.3`, `build-tools` `34.0.0` & `36.0.0`, `platforms` `android-34` & `android-37.0`, `sources/android-37.0`)
  - Cached Gradle distributions: `gradle-9.6.0-bin`, `gradle-8.7-bin`
  - GitHub plugin (`gh` CLI): Connected as `manvajar18`; public repo created at `https://github.com/manvajar18/VoltGuard`
- **Artifacts Created:**
  - `.gitignore`
  - `README.md`
  - `docs/BUILD_PLAN.md`
  - `docs/DESIGN_TOKENS.md`
  - `docs/PHASE_LOG.md`
- **Action Carried Into Phase 1:**
  - Decide `compileSdk` (`37` against installed `android-37.0` with compatible AGP `9.x`, or install `android-36` in SDK Manager) during Gradle sync.
  - Note: Java is not on global `PATH`; set `JAVA_HOME=C:\Users\manva\.jdks\jbr-21.0.11` (or configure per-session in CLI scripts) during Phase 1 builds.

---

## Phase 1 — Gradle Skeleton & Pure-Java Physics Core
- **Date:** 2026-12-24
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Build Configuration Locked:**
  - AGP `9.5.3` · Gradle Wrapper `9.6.0` · `compileSdk 37` · `targetSdk 37` · `minSdk 26` · Java `17` target (built with OpenJDK `21.0.11`)
  - Dependencies: `appcompat:1.8.0`, `material:1.14.0`, `constraintlayout:2.2.0`, `lifecycle-viewmodel:2.11.1`, `lifecycle-livedata:2.11.1`, `room-runtime:2.8.5` (+ `annotationProcessor room-compiler:2.8.5`), `work-runtime:2.12.0`, `junit:4.13.2`
  - Zero Kotlin files, zero KSP/KAPT, zero `INTERNET` permission
- **Physics Engine (`com.voltguard.app.physics`, zero `android.*` imports):**
  - `CalibratedSample.java`, `OemCalibrationRules.java`, `PowerAnalyzer.java`, `CoulombIntegrator.java`, `ThermalSlopeDetector.java`, `CcCvModelParams.java`, `CcCvPredictor.java`, `HealthEstimator.java`, `ChargerBenchmarkEngine.java`
- **Verification Gate Results:**
  - `zero android.* imports` in `physics/`: **PASS**
  - `zero .kt files` in `app/`: **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (25/25 tests, 0 failures, 0 errors)**
  - `gradlew.bat assembleDebug`: **PASS** (unminified debug APK `7.32 MB`; R8 release shrinking happens in Phase 7)

---

## Phase 2 — Hardware Layer, OEM Auto-Calibration & Raw Diagnostics
- **Date:** 2026-12-24
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Deliverables Added:**
  - `hardware/RawBatterySnapshot.java`, `hardware/BatterySampleReader.java` (handles `Long.MIN_VALUE` / `(long) Integer.MIN_VALUE` HAL bugs, `>100,000` μV quirk, and API 34+ `EXTRA_CYCLE_COUNT`)
  - `data/PrefsStore.java` (device-fingerprint-scoped calibration persistence & user design capacity)
  - `hardware/OemCalibrationEngine.java` (Android bridge over pure-Java `OemCalibrationRules`)
  - `hardware/DesignCapacityResolver.java` (3-tier: user confirmed → guarded `PowerProfile` reflection → unset prompt)
  - `res/values/colors.xml`, `res/values-night/colors.xml`, `res/values/themes.xml`, `res/values/strings.xml`, hairline drawables, `ic_status_dot.xml` (`unslop` graphite bench-meter ramp)
  - `ui/settings/RawDiagnosticsActivity.java` + `res/layout/activity_raw_diagnostics.xml` (edge-to-edge, 1 Hz live raw vs. calibrated ledger, manual override controls, Edit Design Capacity dialog; temporary Phase 2 launcher)
- **Verification Gate Results:**
  - Pure Java (`0` `.kt` files), isolated `physics/` (`0` `android.*` imports), merged manifest `0` `android.permission.INTERNET`: **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (25/25 tests, 0 failures, 0 errors)**
  - `gradlew.bat assembleDebug`: **PASS** (`8.59 MB` unminified debug APK)
  - **Real-device test PASSED on `vivo V2339` (Android 16 / API 36):** COLD launch `1243 ms`, `0` logcat errors, `● Auto-locked` (`MICRO_AMPS`, `POSITIVE_WHEN_CHARGING`, `Single cell (1S)`), `+1313 mA` / `3960 mV` / `+5.2 W` (est. wall `5.9 W`), `31.0 °C`, `46%`, `PowerProfile` auto-resolved `5500 mAh`, `Current avg` safely masked as `Not reported`, `Charge counter` live-verified (`2,156,367 → 2,171,154 μAh`), `Cycle count (API 34+)` = `736`, Night Bench edge-to-edge UI verified via screenshots!
  - Local guide PDF rule: `docs/guides/` added to `.gitignore` (`d73ea1a`) — phase guide PDFs stay local only and are never pushed to GitHub.

---

## Phase 3 — 60fps Oscilloscope & Live Dashboard UI
- **Date:** 2026-12-24
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Deliverables Added:**
  - `ui/scope/TelemetryRingBuffer.java` (pure Java, zero `android.*` imports, fixed 7200-sample primitive circular buffer with zero-alloc `copyWindowInto()` + stride downsampling) + `TelemetryRingBufferTest.java` (3 new tests)
  - `ui/scope/OscilloscopeView.java` (hardware-accelerated 60fps `Choreographer` Canvas plotter, 4 toggleable channels `Power W / Current mA / Voltage V / Heat °C/min`, auto-ranging Y-axis, dashed `+0.8 °C/min` watch line, pinch-zoom, touch scrub crosshair tooltip, zero allocations inside `onDraw()`, replaced deprecated `scaledDensity` with `TypedValue.applyDimension`)
  - `ui/scope/LiveScopeViewModel.java` (1 Hz daemon sampler, thermal slope detector, cold-start CC→CV preview ETA to 80%, Pause/Resume)
  - `ui/scope/LiveScopeFragment.java` + `res/layout/fragment_live_scope.xml` (`unslop` matte-graphite bench layout, channel & window chips, `onHiddenChanged` stops 60fps loop when tab hidden)
  - `ui/MainActivity.java` + `activity_main.xml` + `menu_bottom_nav.xml` + `PlaceholderTabFragment.java` (4-tab host promoting `MainActivity` to launcher; `RawDiagnosticsActivity` moved to top-bar icon with back arrow)
  - 6 crisp 1-color vector icons (`ic_tab_scope`, `ic_tab_health`, `ic_tab_charger`, `ic_tab_history`, `ic_diagnostics`, `ic_arrow_back`)
- **Verification Gate Results:**
  - Pure Java (`0` `.kt`), isolated `physics/` + `TelemetryRingBuffer` (`0` `android.*`), merged manifest `0` `android.permission.INTERNET`: **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (28/28 tests, 0 failures, 0 errors)**
  - `gradlew.bat assembleDebug`: **PASS** (`7.42 MB` unminified debug APK, deprecation warning fixed)
  - Real `vivo V2339` (Android 16 / API 36) install + launch: COLD `1278 ms`, `0` crashes / `0` logcat errors, `dumpsys gfxinfo`: `479` frames rendered, `4` janky (`0.84%`).

---

## Phase 4 — Foreground Service (`specialUse`), Notifications & Room SQLite
- **Date:** 2026-12-25
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Deliverables Added:**
  - Room v1 schema (`app/schemas/com.voltguard.app.data.db.VoltGuardDatabase/1.json`, `12,193 B`): `ChargerProfileEntity`, `ChargeSessionEntity`, `TelemetrySampleEntity`, 3 DAOs, `VoltGuardDatabase` (zero main-thread queries)
  - `data/BatteryRepository.java` (dedicated `vg-db-writer` thread, 15-sample batched Room transactions, stale active-session cleanup, 30-day sample pruning)
  - `service/MaintenanceWorker.java` (daily `WorkManager` retention job keeping `charge_sessions` / `charger_profiles` forever and raw 1 Hz samples <= 30 days)
  - `service/LiveTelemetryHub.java` (process-wide shared ring buffer & `LiveData` hub eliminating duplicate polling)
  - `service/ChargingMonitorService.java` (user-initiated `specialUse` foreground service, silent ongoing notification `W · % · °C` with `Pause/Resume` and `Stop`, automatic `CoulombIntegrator` session open/checkpoint/close, safe flush on `onDestroy`)
  - Updated `VoltGuardApp.java` (notification channel + daily WorkManager), `LiveScopeViewModel.java` (yields to FGS cleanly), `LiveScopeFragment.java` + `fragment_live_scope.xml` (`Log bg` / `Stop log` + `POST_NOTIFICATIONS` prompt + saved sample count), `AndroidManifest.xml` (`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`), `strings.xml`
- **Verification Gate Results:**
  - Pure Java (`0` `.kt`), isolated `physics/` + `TelemetryRingBuffer` (`0` `android.*`), zero `INTERNET` in merged manifest: **PASS**
  - Merged manifest verified `FOREGROUND_SERVICE_SPECIAL_USE` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`: **PASS**
  - Room schema JSON exported (`1.json`): **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (28/28 tests, 0 failures, 0 errors)**
  - `gradlew.bat assembleDebug`: **PASS** (`8.71 MB` unminified debug APK, 0 javac warnings)

---

## Phase 5 — Battery Health Lab & Session History Replay
- **Date:** 2026-12-25
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Deliverables Added:**
  - `util/FormatUtils.java` (pure Java, zero `android.*`: duration, confidence, wattage, mAh, `ΔchargeCounter` discrepancy formatter) + `FormatUtilsTest.java` (3 new tests)
  - `data/db/ChargeSessionDao.java` (`deleteByIdSync`) + `data/BatteryRepository.java` (`getSessionByIdSync`, `deleteSessionAsync`; Room v1 schema unchanged)
  - `ui/health/HealthLabViewModel.java` + `HealthLabFragment.java` + `res/layout/fragment_health_lab.xml` + `bg_health_progress.xml` (trimmed-median health `% ± %`, confidence dot, calibration & `>12%` counter mismatch warnings, Edit design mAh dialog, API 34+ cycles, 5 newest qualifying sessions)
  - `ui/history/HistoryViewModel.java` + `SessionAdapter.java` + `HistoryFragment.java` + `res/layout/fragment_history.xml` + `item_session_row.xml` (empty state, long-press delete confirmation cascading raw rows)
  - `ui/history/SessionDetailActivity.java` + `res/layout/activity_session_detail.xml` (static replay re-using `OscilloscopeView` + `TelemetryRingBuffer` with pinch-zoom, scrub crosshair, 4-channel toggles, and full summary ledger)
  - Wired `Health` and `History` tabs in `MainActivity.java`; registered `SessionDetailActivity` (`exported="false"`); added `formatted="false"` on literal-`%` strings
- **Verification Gate Results:**
  - Pure Java (`0` `.kt`), isolated `physics/` + `TelemetryRingBuffer` + `FormatUtils` (`0` `android.*`), zero `INTERNET` in merged manifest: **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (31/31 tests, 0 failures, 0 errors)**
  - `gradlew.bat assembleDebug`: **PASS** (`8.73 MB` unminified debug APK, 0 warnings)
  - **Real-device test PASSED on `vivo V2339` (Android 16 / API 36):** `0` crashes / `0` logcat errors across `Scope`, `Health` (`736` cycles, `5500 mAh`), `History`, and live touch-scrub tooltip (`-5s 1.0W 243mA 4.04V`). Tightened channel pill labels (`Power`, `Current`, `Voltage`, `Heat`) so all 4 fit cleanly on one row with zero clipping.

---

## Phase 6 — CC→CV Curve Fitting, Unplug & Thermal Alarms, Settings & OEM Guide
- **Date:** 2026-12-25
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Deliverables Added:**
  - `data/PrefsStore.java` (extended: unplug alarm toggle, `70–95%` target SoC, sound/vibrate toggles, thermal Watch/Warning/Critical presets, learned `CcCvModelParams` persistence)
  - `service/AlertController.java` (one-shot target-SoC alarm with `3%` hysteresis reset, critical thermal alert with `Snooze 5m` action, API 31+ `VibratorManager` + legacy fallback, silent channels in `VoltGuardApp` so toggles never double-chime)
  - `service/ChargingMonitorService.java` (wired `AlertController`, `ACTION_SNOOZE_THERMAL`, `ACTION_REFRESH_SETTINGS`, and compact `float[512]` online `CcCvPredictor.fitFromSession()` persistence on session close)
  - `util/OemBatteryGuide.java` (pure Java, zero `android.*`: Vivo/iQOO, Xiaomi/Redmi/Poco, OnePlus/Oppo/Realme, Samsung, generic Android) + `OemBatteryGuideTest.java` (1 new test)
  - `ui/settings/SettingsActivity.java` + `res/layout/activity_settings.xml` + `ic_settings.xml` (unplug slider, sound/vibrate switches, thermal preset dialog, CC→CV model readout & reset, tailored OEM guide, App info & Diagnostics shortcuts)
  - Updated `LiveScopeViewModel.java`, `LiveScopeFragment.java`, `fragment_live_scope.xml` (top-bar Settings icon + dynamic `targetSoc` ETA label showing `learned` vs. `est.`), `LiveTelemetryHub.java`, `VoltGuardApp.java`, `AndroidManifest.xml`, `strings.xml`
- **Verification Gate Results:**
  - Pure Java (`0` `.kt`), isolated pure packages (`0` `android.*`), zero `INTERNET` in merged manifest: **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (32/32 tests, 0 failures, 0 errors)**
  - `gradlew.bat assembleDebug`: **PASS** (`8.74 MB` unminified debug APK, 0 warnings)

---

## Phase 7 — 60s Charger Benchmark, Offline Export, R8 Shrinking & v1.0.0 Prep
- **Date:** 2026-12-25
- **Status:** ✅ Complete (committed & pushed to [manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))
- **Deliverables Added:**
  - `data/db/ChargerProfileDao.java` (`getMaxAvgWattsSync`) + `data/BatteryRepository.java` (`insertChargerProfileAsync`, `deleteChargerProfileAsync`, `getBestChargerAvgWattsSync`; Room v1 schema unchanged)
  - `util/CsvFormatter.java` (pure Java, zero `android.*`: metadata header + CSV telemetry rows + plain-English verdict labels) + `CsvFormatterTest.java` (2 new tests)
  - `ui/charger/ChargerTestViewModel.java`, `ChargerProfileAdapter.java`, `ChargerTestFragment.java`, `res/layout/fragment_charger_test.xml`, `res/layout/item_charger_profile.xml` (60s 1 Hz benchmark using `PowerAnalyzer.calculateVoltageStats` + `ThermalSlopeDetector` + `ChargerBenchmarkEngine`, saved profiles in `charger_profiles`, automatic `vs best` delta comparison, delete/detail dialog)
  - Removed obsolete `PlaceholderTabFragment.java` and `fragment_placeholder_tab.xml` (all 4 tabs now live!)
  - `util/ShareExportHelper.java` + `res/xml/file_paths.xml` + `FileProvider` in `AndroidManifest.xml` (cache-only offline CSV + oscilloscope PNG export from `SessionDetailActivity`, zero storage permissions)
  - Hardened `app/proguard-rules.pro` (Room `_Impl`, `data.db.**`, `MaintenanceWorker` ctor, `FileProvider`, `PowerProfile` reflection, stack line numbers)
  - Bumped `app/build.gradle`: `versionCode 2`, `versionName "1.0.0"`
- **Verification Gate Results:**
  - Pure Java (`0` `.kt`), isolated `physics/` + `TelemetryRingBuffer` + `FormatUtils` + `OemBatteryGuide` + `CsvFormatter` (`13` files, `0` `android.*` imports): **PASS**
  - `gradlew.bat testDebugUnitTest`: **PASS (34/34 tests, 0 failures, 0 errors across 11 suites)**
  - `gradlew.bat assembleDebug`: **PASS (`7.57 MB` debug APK, 0 warnings)**
  - `gradlew.bat assembleRelease` (including `lintVitalRelease` + `minifyReleaseWithR8` + `optimizeReleaseResources`): **PASS (`1.87 MB` / `1,964,680` B unsigned APK — well under `< 4 MB` target!)**
  - `aapt2 dump badging` & merged release manifest audit: `versionCode=2`, `versionName=1.0.0`, `minSdk=26`, `targetSdk=37`, **`0` `android.permission.INTERNET`**, **`0` `EXTERNAL_STORAGE`**, `FileProvider` + `FOREGROUND_SERVICE_SPECIAL_USE` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` confirmed.
  - Note: `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, and `RECEIVE_BOOT_COMPLETED` are standard transitive `work-runtime` permissions (no network socket access).

---

## Release Status
- All planned Phases 0–7 complete (`v1.0.0` ready to sign locally and attach to a GitHub Release).
