# VoltGuard — Frozen Design Tokens & UX Specification (Phase 0)

## 1. Visual Direction
**Precision Instrument Lab** — calm, legible, zero bloat. High-contrast **Daylight Summer** light theme for bright outdoor use, plus **True Dark Oscilloscope** night theme for bench/bedside testing. No purple gradients, no glassmorphism, no emoji-heavy labels.

## 2. Color Tokens

### Light Theme (`values/colors.xml` — Daylight Summer)
| Token | Hex | Usage |
| :--- | :--- | :--- |
| `vg_bg` | `#F4F6F8` | Window background |
| `vg_surface` | `#FFFFFF` | Cards, bottom nav bar |
| `vg_surface_muted` | `#E9EEF2` | Scope grid backdrop, input chips |
| `vg_outline` | `#CFD8E0` | Hairline dividers & scope axes |
| `vg_text_primary` | `#101820` | Live numerals & headings |
| `vg_text_secondary` | `#4E5D6C` | Units, captions, hints |
| `vg_primary` | `#0B6E4F` | Primary actions, active tab, healthy state |
| `vg_ch_current` | `#0077B6` | Oscilloscope channel: Current (`mA`) |
| `vg_ch_voltage` | `#7B4B94` | Oscilloscope channel: Voltage (`mV`/`V`) |
| `vg_ch_power` | `#0B6E4F` | Oscilloscope channel: Power (`W`) |
| `vg_ch_slope` | `#C8551E` | Oscilloscope channel: Heating Rate (`°C/min`) |
| `vg_warn` | `#B45309` | Watch / Warning badge |
| `vg_critical` | `#B91C1C` | Critical heat / unstable voltage alert |

### Dark Theme (`values-night/colors.xml` — Dark Oscilloscope)
| Token | Hex | Usage |
| :--- | :--- | :--- |
| `vg_bg` | `#0B1116` | Window background |
| `vg_surface` | `#121B22` | Cards, bottom nav bar |
| `vg_surface_muted` | `#0D151B` | Oscilloscope canvas backdrop |
| `vg_outline` | `#243442` | Gridlines & hairline dividers |
| `vg_text_primary` | `#EEF3F7` | Live numerals & headings |
| `vg_text_secondary` | `#91A4B5` | Units, captions, hints |
| `vg_primary` | `#2EC492` | Primary actions, active tab, healthy state |
| `vg_ch_current` | `#38BDF8` | Current (`mA`) trace |
| `vg_ch_voltage` | `#C084FC` | Voltage (`mV`/`V`) trace |
| `vg_ch_power` | `#34D399` | Power (`W`) trace |
| `vg_ch_slope` | `#FB923C` | Heating Rate (`°C/min`) trace |
| `vg_warn` | `#F59E0B` | Watch / Warning badge |
| `vg_critical` | `#EF4444` | Critical heat / unstable voltage alert |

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
