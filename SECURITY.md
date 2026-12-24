# Security Policy — VoltSecurity

## Supported Versions
| Version | Supported |
| :--- | :--- |
| `1.0.x` | ✅ Active security fixes |

## Reporting a Vulnerability
If you discover a security flaw, manifest/permission issue, crash vector, or unexpected behavior in VoltSecurity:

1. **Do not** open a public GitHub issue with exploit details.
2. Report privately via **GitHub Security Advisories** ("Report a vulnerability") on [github.com/manvajar18/VoltGuard/security](https://github.com/manvajar18/VoltGuard/security), or contact the maintainer through [github.com/manvajar18](https://github.com/manvajar18).
3. Include the app version (`versionName` / `versionCode`), Android version, device model, and steps to reproduce.

We aim to acknowledge reports promptly and release patched builds on [GitHub Releases](https://github.com/manvajar18/VoltGuard/releases).

## Security Design Guarantees
- **100% offline:** Zero `android.permission.INTERNET` permission in release builds.
- **Minimal attack surface:** Only the launcher `MainActivity` is exported; all internal screens, foreground services, and `FileProvider` are `exported="false"`.
- **Immutable intents:** All `PendingIntent`s use `FLAG_IMMUTABLE`.
- **Zero SQL injection:** Room compiled queries with bound parameters only.
- **Zero storage permissions:** Exports use cache-only `FileProvider` URIs with path-traversal guards and 24-hour auto-cleanup.
- **Verify APK authenticity:** Official releases are published exclusively on [github.com/manvajar18/VoltGuard/releases](https://github.com/manvajar18/VoltGuard/releases) and display their SHA-256 asset digest on GitHub.
