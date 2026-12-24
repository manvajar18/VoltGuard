# Privacy Policy — VoltSecurity

**Effective Date:** December 25, 2026  
**App Name:** VoltSecurity (`com.manvajar.voltsecurity`)  
**Developer / Data Controller:** Man Vajar (via [github.com/manvajar18/VoltGuard](https://github.com/manvajar18/VoltGuard))

## 1. Zero Data Collection (100% Offline)
VoltSecurity does **not** collect, transmit, sell, rent, or share any personal data, analytics, crash logs, advertising identifiers, or device telemetry with the developer or any third party.

- The app declares **no `android.permission.INTERNET` permission** — Android itself blocks all outbound and inbound network sockets.
- There are **no accounts, no cloud servers, no cookies, no ads, and no tracking SDKs**.

## 2. What Data Is Stored Locally on Your Device
All data stays exclusively inside private app storage on your phone:
- **Battery telemetry & charge sessions** (`voltguard.db` — Room SQLite): current, voltage, power, temperature, SoC %, and session summaries. Raw 1 Hz samples older than 30 days are automatically pruned.
- **Saved charger/cable benchmark profiles** (`charger_profiles` table) with user-entered labels (capped at 64 characters).
- **App preferences** (`voltguard_prefs` — `SharedPreferences`): calibration mode, alarm target %, thermal presets, sound/vibrate switches, and locally learned CC→CV parameters.
- **Temporary exports** (`cacheDir/exports/`): CSV or PNG files generated only when you tap **Export CSV** or **Export PNG**. They are shared solely with the app you pick via Android's share sheet and automatically pruned after 24 hours.

Android cloud backups and device-to-device cable transfers are explicitly disabled (`android:allowBackup="false"` and `res/xml/data_extraction_rules.xml`).

## 3. Permissions Used & Why
| Permission | Purpose |
| :--- | :--- |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps live battery monitoring active while your screen is locked (only when you tap **Log bg**). |
| `POST_NOTIFICATIONS` | Displays the live monitor bar, unplug target alarm, and thermal alert (Android 13+). |
| `VIBRATE` | Provides optional vibration feedback for unplug and thermal alerts. |
| `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `ACCESS_NETWORK_STATE` | Merged automatically by AndroidX `WorkManager` for scheduling the daily 24-hour local cleanup job. Without `INTERNET`, no network requests can occur. |

Zero storage, camera, microphone, contacts, SMS, call log, or location permissions are requested.

## 4. Your Rights & Data Erasure (India DPDP Act 2023, GDPR, CCPA)
You remain in full control of all locally stored data at all times:
- **Delete everything in 1 tap:** Open **Scope → Settings (gear icon) → Privacy & safety → Delete all local data**. This stops monitoring and permanently deletes all Room rows, preferences, and cached exports.
- **Delete individual items:** Long-press any session in **History** or any profile in **Charger**.
- **Uninstall:** Removes all app data immediately from your device.

## 5. Safety Disclaimer
VoltSecurity provides best-effort software estimates derived from Android hardware sensors (`BatteryManager`). It is **not** a certified electrical tester, medical device, or fire-safety instrument. Immediately unplug and stop using any swollen, damaged, or abnormally hot battery, cable, or charger.

## 6. Grievance / Privacy Contact
For privacy questions, compliance notices, or support requests, contact the repository owner via [GitHub Issues](https://github.com/manvajar18/VoltGuard/issues) or the contact profile linked at [github.com/manvajar18](https://github.com/manvajar18).
