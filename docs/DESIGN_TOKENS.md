# VoltGuard — Frozen Design Tokens & UX Specification (Phase 0)

## 1. Visual Direction (Refined with `unslop` Bench-Meter Craft)
*UI design polish guided by **unslop** by Damir Sokolovsky (`@heydamir`, CC BY 4.0).*

- **Product:** Reads raw Android battery hardware counters and shows calibrated voltage, current, power, and pack status to verify any charger or cable.
- **Character:** `calm, exact, bench-grade`
- **World:** Matte graphite electronics bench meter — hairline dividers, neutral light/dark ramps, one restrained emerald signal accent.
- **Moments:** The calibrated power readout card (tabular figures) and side-by-side raw vs. calibrated hardware ledger; Phase 3 adds the 60fps 4-channel oscilloscope.
- **Signature:** Quiet `6dp` live status dot next to the calibration/monitoring state (never pulsing with fake animation), paired with `tnum` tabular numerals.

No purple gradients, no glassmorphism, no colored glows, no emoji labels, no uppercase tracked labels.

## 2. Color Tokens (Neutral Graphite Ramp)

### Light Theme (`values/colors.xml` — Daylight Bench)
| Token | Hex | Usage |
| :--- | :--- | :--- |
| `vg_bg` | `#FAFAFA` | Window background |
| `vg_surface` | `#FFFFFF` | Hairline-bordered cards |
| `vg_surface_raised` | `#F4F4F5` | Secondary buttons, status pill, inputs |
| `vg_hairline` | `#14171717` | 8% opacity hairline dividers & borders |
| `vg_text_primary` | `#171717` | Live numerals & headings |
| `vg_text_secondary` | `#525252` | Row labels, subtitles |
| `vg_text_muted` | `#737373` | Captions, honest disclosures |
| `vg_accent` | `#0B6E4F` | Single chrome accent |
| `vg_ch_current` | `#0077B6` | Oscilloscope channel: Current (`mA`) |
| `vg_ch_voltage` | `#7B4B94` | Oscilloscope channel: Voltage (`mV`/`V`) |
| `vg_ch_power` | `#0B6E4F` | Oscilloscope channel: Power (`W`) |
| `vg_ch_slope` | `#C8551E` | Oscilloscope channel: Heating Rate (`°C/min`) |
| `vg_positive` | `#16A34A` | Auto-locked / healthy |
| `vg_warn` | `#B45309` | Manual override / Watch / Warning |
| `vg_negative` | `#DC2626` | Critical heat / unstable voltage |

### Dark Theme (`values-night/colors.xml` — Night Bench)
| Token | Hex | Usage |
| :--- | :--- | :--- |
| `vg_bg` | `#141415` | Window background |
| `vg_surface` | `#19191B` | Hairline-bordered cards |
| `vg_surface_raised` | `#232325` | Secondary buttons, status pill, inputs |
| `vg_hairline` | `#14EDEDED` | 8% opacity hairline dividers & borders |
| `vg_text_primary` | `#EDEDED` | Live numerals & headings |
| `vg_text_secondary` | `#A1A1A6` | Row labels, subtitles |
| `vg_text_muted` | `#85858B` | Captions, honest disclosures |
| `vg_accent` | `#4CC38A` | Single chrome accent (dark text `#0F1713` on fill) |
| `vg_ch_current` | `#38BDF8` | Current (`mA`) trace |
| `vg_ch_voltage` | `#C084FC` | Voltage (`mV`/`V`) trace |
| `vg_ch_power` | `#4CC38A` | Power (`W`) trace |
| `vg_ch_slope` | `#FB923C` | Heating Rate (`°C/min`) trace |
| `vg_positive` | `#4CC38A` | Auto-locked / healthy |
| `vg_warn` | `#F59E0B` | Manual override / Watch / Warning |
| `vg_negative` | `#E5484D` | Critical heat / unstable voltage |

## 3. Typography & Layout Rhythm
- **System font (`sans-serif`)** — zero bundled font files, keeps APK lean.
- **Tabular numerals mandatory** (`android:fontFeatureSettings="tnum"`) on every live readout (`mA`, `mV`, `W`, `°C`, `°C/min`, `ETA`, `%`, `mAh`).
- **Spacing grid:** `4dp` base unit (`8dp` compact, `12dp` card inner gap, `16dp` screen margin, `20dp` card radius).
- **Primary KPI hierarchy:** Hero `W` readout (`36sp` bold) -> `OscilloscopeView` (`>= 240dp` height) -> 4-cell metric grid (`mA`, `V`, `°C`, `°C/min`) -> CC→CV vs. Linear ETA strip.

## 4. Navigation Structure (4 Bottom Tabs + Top Bar Actions)
1. **Live Scope** (`LiveScopeFragment`) — Start/Pause live monitor, 60fps 4-channel oscilloscope (`30s / 2m / 10m / Session`), scrub crosshair, wattage & ETA strip.
2. **Health Lab** (`HealthLabFragment`) — Estimated real capacity (`mAh`) vs. design capacity, Health `% ± uncertainty`, confidence grade, `ΔchargeCounter` cross-check, API 34+ cycle count (if reported).
3. **Charger Test** (`ChargerTestFragment`) — 60-second Quick Cable/Brick Test, saved profiles, side-by-side comparison, plain-English verdict.
4. **History** (`HistoryFragment`) — Completed charge sessions list, tap to replay full-session curve, 1-tap CSV/PNG export.
- **Top Bar Icons:** Raw Diagnostics (`RawDiagnosticsActivity`) and Settings (`SettingsFragment`).

## 5. Frozen Default Thresholds (User-Configurable in Phase 6)
| Setting | Default | Range | Notes |
| :--- | :--- | :--- | :--- |
| Unplug Alarm Target | `80%` | `70%–95%` | Chime + vibration when charging reaches target |
| Thermal Watch | `40.0°C` or `>= 0.8°C/min` | Configurable | Held 60s before state flip |
| Thermal Warning | `43.0°C` or `>= 1.5°C/min` | Configurable | Held 60s |
| Thermal Critical | `45.0°C` or `>= 2.5°C/min` | Configurable | Held 45s; `1.5°C` hysteresis + 5-min snooze |
| Coulomb Min Session Span | `35%` SoC | `35%` (Med) / `50%` (High) | Rejects tiny top-ups from Health % |
| Max Integration Gap | `30 s` | Fixed guard | Segments instead of blindly integrating across gaps |
| Raw Sample Retention | `30 days` | `7–90 days` | Summaries kept forever |
