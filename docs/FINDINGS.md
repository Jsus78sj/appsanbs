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
- `gradle/libs.versions.toml`: `agp=8.7.3`, `kotlin=2.1.0`, `ksp=2.1.0-1.0.29`, `coreKtx=1.15.0`, `coreSplashscreen=1.0.1`, `lifecycle=2.8.7`, `activityCompose=1.9.3`, `composeBom=2024.12.01`, `hilt=2.54`, `hiltNavigationCompose=1.2.0`, `room=2.6.1`, `datastore=1.1.1`, `coroutines=1.9.0`, `workManager=2.10.0`, `navigation3=1.0.0-alpha01`, `serialization=1.7.3`, `coil=3.0.4`, `junit=4.13.2`, `truth=1.4.4`, `turbine=1.2.0` (`# VERIFY`).
- `.github/workflows/android-ci.yml`: `gradle=8.10.2`, `actions/checkout@v4`, `actions/setup-java@v4`, `gradle/actions/setup-gradle@v4`, `actions/upload-artifact@v4` (`# VERIFY`).
- `compileSdk=35`, `targetSdk=35` (`// VERIFY`).

## Resolved Issues & Gotchas
- [2026-12-05] Fixed `kotlinx.serialization.builtins.serializer` import in `TikTokWebViewSessionEngine.kt` to use `String.serializer()` and `ListSerializer(String.serializer())` during pre-packaging V0 audit.
- [2026-12-05] Added explicit `libs.androidx.activity.compose` dependency to `:feature:cleaner` and `:feature:history` for `BackHandler` and `rememberLauncherForActivityResult`.
- [2026-12-05] Aligned `RepostZapNavigator` back-stack type to `MutableList<NavKey>` to match Navigation3 `rememberNavBackStack` directly.
