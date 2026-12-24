# VoltGuard

**Charger, Cable Tester & Real Battery Physics Lab for Android** — 100% pure Java, ₹0 to build and run forever, zero cloud, zero `INTERNET` permission.

> **Current Status:** **v1.0.0 Complete (Phases 0–7 shipped!)** — 60s Cable/Charger Benchmark, offline CSV/PNG export (`FileProvider`), R8-shrunk release APK **`1.87 MB`** (target `< 4 MB`), **34/34 unit tests green**, zero warnings, zero `INTERNET` permission. Ready to tag and publish on GitHub Releases!

## Why VoltGuard
Modern 65W–120W fast chargers, fake cables, cheap power banks, and hot summers degrade phone batteries quietly. Most "battery apps" show meaningless `%` bars. VoltGuard replaces a ₹1,200 USB power meter on-device with real hardware telemetry:

- **Live Power Oscilloscope (60fps Canvas):** Current (`mA`), voltage (`mV`), net wattage (`W`), and thermal slope (`°C/min`).
- **Real Battery Health % Estimator:** Trapezoidal Coulomb counting (`∫ I(t) dt`) across full charge sessions vs. factory capacity, with confidence bands and dual-cell (`2S`) detection.
- **True CC→CV Time-to-80% Alarm:** Piecewise constant-current → constant-voltage taper model (beats naive linear timers past 70%) plus unplug chime and summer thermal safety alerts.
- **60s Cable & Charger Benchmark:** Plain-English verdicts (`Excellent`, `Good`, `Slow / Degraded Cable`, `Unstable Voltage`, `Heat Risk`) comparing cables against your best saved baseline.

## Locked Day-1 Decisions
| Decision | Value |
| :--- | :--- |
| Language & UI | 100% Pure Java 17 + Material 3 XML + custom 60fps `Canvas` |
| Package / App ID | `com.manvajar.voltsecurity` (display name: **VoltSecurity**) |
| `minSdk` | `26` (Android 8.0+) |
| Runtime Cost & Privacy | ₹0 forever · offline-only · zero `INTERNET` permission |
| Distribution Target | **GitHub Releases** (direct APK, ₹0; Play Store deferred) |

## Phase-Wise Build Progress

| Phase | Scope | Status |
| :--- | :--- | :--- |
| **Phase 0** | Toolchain audit, Git repo, frozen architecture & design tokens | ✅ Complete |
| **Phase 1** | Pure-Java Gradle skeleton (AGP `9.5.3`), `physics/` engine & JUnit 4 suite (25/25) | ✅ Complete |
| **Phase 2** | `BatteryManager` reader, OEM `μA`/`mA` + sign + `2S` auto-calibration & Raw Diagnostics | ✅ Complete |
| **Phase 3** | 60fps zero-alloc `OscilloscopeView` & Live Dashboard UI (28/28 tests) | ✅ Complete |
| **Phase 4** | Foreground monitoring service (`specialUse`), notifications & Room SQLite | ✅ Complete |
| **Phase 5** | Battery Health Lab (Coulomb counting) & Session History replay (31/31) | ✅ Complete |
| **Phase 6** | Piecewise CC→CV ETA predictor, 80% unplug alarm & thermal slope alerts (32/32) | ✅ Complete |
| **Phase 7** | 60s Cable/Charger Benchmark, CSV/PNG export, R8 hardening & release APK (`1.87 MB`, 34/34) | ✅ Complete |

## Building & Signing Your Release APK
`app-release-unsigned.apk` (`1.87 MB`) builds out of the box with zero paid services or secrets in Git:

```powershell
$env:JAVA_HOME = "C:\Users\manva\.jdks\jbr-21.0.11"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

To install a signed release APK on your phone, generate a **personal keystore outside this repository** with `keytool`, then sign with `apksigner` from Android SDK `build-tools`:

```powershell
# Run once (keep release.jks and password strictly private — never commit to Git!)
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore "$HOME\voltguard-release.jks" `
  -alias voltguard -keyalg RSA -keysize 2048 -validity 10000

# Sign the R8-shrunk APK
$bt = "$env:ANDROID_HOME\build-tools\36.0.0"
& "$bt\apksigner.bat" sign --ks "$HOME\voltguard-release.jks" --ks-key-alias voltguard `
  --out "VoltGuard-v1.0.0.apk" "app\build\outputs\apk\release\app-release-unsigned.apk"
```

> **Note:** For GitHub Releases, attach the signed `VoltGuard-v1.0.0.apk` (or debug APK for quick sideload testing). Never commit `.jks` keystores or local `docs/guides/` PDFs to the repo.

## Documentation
- **[docs/VoltSecurity_User_Guide.pdf](docs/VoltSecurity_User_Guide.pdf)** — Simple 6-page plain-English user handbook (what VoltSecurity does, real phone screenshots, how-to guides, FAQ & privacy).
- [PRIVACY_POLICY.md](PRIVACY_POLICY.md) — Local-only privacy policy, DPDP Act 2023 / GDPR alignment, permission table & safety disclaimer.
- [SECURITY.md](SECURITY.md) — Security guarantees and private vulnerability reporting instructions.
- [LICENSE](LICENSE) — Source-available copyright notice (all rights reserved).
- [docs/BUILD_PLAN.md](docs/BUILD_PLAN.md) — Complete Day-1 architecture, package structure, Gradle blueprint, Room schema, and phase verification gates.
- [docs/DESIGN_TOKENS.md](docs/DESIGN_TOKENS.md) — Daylight Summer & Dark Oscilloscope palette, typography, thresholds, and 4-tab layout spec.
- [docs/PHASE_LOG.md](docs/PHASE_LOG.md) — Commit-by-commit phase audit trail and local environment findings.

## License
Copyright (c) 2026 Man Vajar. **All Rights Reserved (source-available).**

The source code is publicly viewable for inspection, security verification, and portfolio review only. Copying, modifying, redistributing, or republishing the code or APK without written permission is not permitted. See [LICENSE](LICENSE) for full terms.

