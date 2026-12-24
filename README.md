# VoltGuard

**Charger, Cable Tester & Real Battery Physics Lab for Android** — 100% pure Java, ₹0 to build and run forever, zero cloud, zero `INTERNET` permission.

> **Current Status:** Phase 6 Complete (online CC→CV curve fitting, 80% unplug alarm chime/vibration, thermal slope critical alerts with hysteresis & 5-min snooze, `SettingsActivity`, and OEM survival guide; **32/32 tests green**, zero warnings, zero `INTERNET`). Next up: Phase 7 (60s Cable/Charger Benchmark, Offline CSV/PNG Export, R8 Shrinking & GitHub Release v1.0.0!).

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
| Package / App ID | `com.voltguard.app` |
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
| **Phase 7** | 60s Cable/Charger Benchmark, CSV/PNG export, R8 hardening & GitHub Release v1.0 | ⏳ Next |

## Documentation
- [docs/BUILD_PLAN.md](docs/BUILD_PLAN.md) — Complete Day-1 architecture, package structure, Gradle blueprint, Room schema, and phase verification gates.
- [docs/DESIGN_TOKENS.md](docs/DESIGN_TOKENS.md) — Daylight Summer & Dark Oscilloscope palette, typography, thresholds, and 4-tab layout spec.
- [docs/PHASE_LOG.md](docs/PHASE_LOG.md) — Commit-by-commit phase audit trail and local environment findings.
