# FINDINGS: RepostZap

## Architecture & Library Decisions
- [2026-12-04] Decision: Multi-module architecture (12 modules: `:app`, 5 `:core:*`, 6 `:feature:*`) | Reason: Isolates TikTok DOM volatility in `:core:session` and prevents cross-feature coupling.
- [2026-12-04] Decision: Dual engine (`FakeDemoSessionEngine` + `TikTokWebViewSessionEngine`) behind `RepostSessionEngine` | Reason: Full offline Demo Mode parity and 100% JVM unit testability.
- [2026-12-04] Decision: Externalized `assets/tiktok_selectors.json` with optional HTTPS remote refresh | Reason: Decouples TikTok DOM updates from APK rebuilds.
- [2026-12-04] Decision: UTF-8 BOM CSV export via SAF (`ACTION_CREATE_DOCUMENT`) | Reason: No storage permissions needed; Arabic captions open cleanly in spreadsheet apps.
- [2026-12-04] Decision: `TimeProvider` implemented with `Calendar` + `TimeZone` instead of `java.time` | Reason: Clean `minSdk 24` compatibility without desugaring overhead.
- [2026-12-04] Decision: `CleanerRunCoordinator` singleton shared between `CleanerForegroundService` and `CleanerViewModel` | Reason: Keeps typed `FOREGROUND_SERVICE_DATA_SYNC` alive while keeping transitions JVM-testable.
- [2026-12-05] Decision: Retained `SessionWebViewHost` using `MutableContextWrapper(applicationContext)` + `1080x1920` offscreen layout bounds | Reason: Eliminates `WEBVIEW_NOT_ATTACHED` in live mode without leaking `Activity` references.
- [2026-12-05] Decision: `RepostZapNavigator` accepts `MutableList<NavKey>` and added `androidx.activity.compose` explicitly to `:feature:cleaner` and `:feature:history` | Reason: Resolved V0 static hygiene checks before packaging ZIP.

## Version Pins Needing Verification
- `gradle/libs.versions.toml`: `agp=8.9.1`, `kotlin=2.1.0`, `ksp=2.1.0-1.0.29`, `coreKtx=1.16.0`, `coreSplashscreen=1.0.1`, `lifecycle=2.9.0`, `activityCompose=1.10.1`, `composeBom=2025.12.00`, `hilt=2.54`, `hiltNavigationCompose=1.2.0`, `room=2.6.1`, `datastore=1.1.1`, `coroutines=1.9.0`, `navigation3=1.0.1`, `serialization=1.7.3`, `coil=3.0.4`, `junit=4.13.2`, `truth=1.4.4`, `turbine=1.2.0` (all `# VERIFY` until first green CI run; unused `workManager` removed).
- `.github/workflows/android-ci.yml` & `gradle-wrapper.properties`: `gradle=8.11.1`, `actions/checkout@v4`, `actions/setup-java@v5`, `gradle/actions/setup-gradle@v4`, `actions/upload-artifact@v4` (`# VERIFY`).
- `compileSdk=36`, `targetSdk=35` (`// VERIFY`).
- Compatibility note: if CI reports a Kotlin metadata mismatch from `navigation3=1.0.1` or `composeBom=2025.12.00` against `kotlin=2.1.0`, bump `kotlin` + `ksp` together in `gradle/libs.versions.toml`.

## Resolved Issues & Gotchas
- [2026-12-05] Fixed `kotlinx.serialization.builtins.serializer` import in `TikTokWebViewSessionEngine.kt` to use `String.serializer()` and `ListSerializer(String.serializer())` during pre-packaging V0 audit.
- [2026-12-05] Added explicit `libs.androidx.activity.compose` dependency to `:feature:cleaner` and `:feature:history` for `BackHandler` and `rememberLauncherForActivityResult`.
- [2026-12-05] Aligned `RepostZapNavigator` back-stack type to `MutableList<NavKey>` to match Navigation3 `rememberNavBackStack` directly.
- [2026-12-06] Fix 2.9: Added `onReceivedHttpError` handling in `SessionWebViewHost` + `TikTokSessionPolicy.isRateLimitHttpError` (flags main-frame 403 and TikTok 429 while ignoring routine CDN subresource errors), exposed `httpRateLimitCount` via `WebViewScriptBridge`, wired into `TikTokWebViewSessionEngine` (`checkSession`, `scanReposts`, `removeRepost`) and `ScannerViewModel` safety incident recording.
- [2026-12-06] Fix 2.3: Added bounded retry (`MAX_RETRIES_PER_ITEM = 1`) in `CleanerRunCoordinator` for `RemovalOutcome.Failed(retryable = true)`, re-checking pause/stop/network/quota before retrying and recording failure only after retries are exhausted.
- [2026-12-06] Fix 2.5: Added Pause/Resume/Stop notification action `PendingIntent`s (with `FLAG_IMMUTABLE`) and `contentIntent` in `CleanerForegroundService`, localized action labels in `strings.xml` / `values-ar/strings.xml`, set `android:launchMode="singleTop"` on `MainActivity`, and wired `navigateToActiveCleaner` in `RepostZapNavigator` + `RepostZapAppShell`.
- [2026-12-06] Fix 2.8: Changed default `keepSelected` to `true` (safe opt-in removal) in `RepostItem`, `TikTokWebViewSessionEngine`, and `FakeDemoSessionEngine`, and updated unit tests to verify zero items are marked for removal until selected.
- [2026-12-06] Fix 2.1: Updated `tiktok_selectors.json` signature from `data-e2e="top-login-button"` to `top-login-button` and updated `PAGE_SNAPSHOT_SCRIPT` in `TikTokWebViewSessionEngine` to emit both the raw `data-e2e` value and `data-e2e="<val>"` for remote-config resilience.
- [2026-12-06] Fix 1.1: Added `UnsupportedSocialLoginProvider` + `TikTokSessionPolicy.detectUnsupportedSocialLogin` (Google, Facebook, Apple, X/LINE/Kakao), intercepted blocked OAuth redirects in `SessionWebViewHost` (`shouldOverrideUrlLoading`, with explicit `setSupportMultipleWindows(false)` so `window.open` popups route through the interceptor), and added proactive guidance plus an interactive warning banner with a one-tap "Use Phone / Email" action in `ConnectScreen` / `ConnectViewModel` / `ConnectRoute`.
- [2026-12-06] Fix 2.12: Upgraded `composeBom` (`2024.12.01` -> `2025.12.00`), `coreKtx` (`1.15.0` -> `1.16.0`), `lifecycle` (`2.8.7` -> `2.9.0`), and `activityCompose` (`1.9.3` -> `1.10.1`) to align with `navigation3=1.0.1`, `agp=8.9.1`, and `compileSdk=36`; removed unused `workManager` entry; normalized `# VERIFY` tags in `gradle/libs.versions.toml`; synced `docs/FINDINGS.md` with actual pins (final resolution delegated to CI).
