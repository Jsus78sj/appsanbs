# AGENTS.md: RepostZap

## Overview
RepostZap is an Android app (Kotlin, Jetpack Compose, Material 3, Navigation3, Hilt, Room, DataStore) that scans and safely bulk-removes TikTok reposts inside the user's local on-device WebView session (`SessionWebViewHost`) with adaptive daily quotas, a full offline Demo Mode, UTF-8 BOM CSV history export, and referral quota boosts.

## Commands
- Debug APK: `./gradlew assembleDebug --console=plain -q`
- Unit tests: `./gradlew testDebugUnitTest --console=plain -q`
- Lint: `./gradlew lintDebug --console=plain -q`
- CI trigger (Mode B): `git push origin main` (runs `.github/workflows/android-ci.yml`)

## Structure
- `docs/`: Source of truth (`PRD.md`, `DESIGN.md`, `preview.html`, `TASKS.md`, `FINDINGS.md`, `PROGRESS.md`).
- `:app`: Application entry point, `MainActivity` (`installSplashScreen()`, `enableEdgeToEdge()`, cookie session restore), Hilt root, Navigation3 host, adaptive shell (`NavigationBar` / `NavigationRail`).
- `:core:model`: Pure Kotlin domain models (`RepostItem`, `CleanupRun`, `CleanupLogEntry`, `QuotaSnapshot`, `AccountHealth`, `CleanerProgress`).
- `:core:designsystem`: Locked Material 3 tokens (`Color.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`, `Theme.kt`) and styled primitives.
- `:core:ui`: Shared resilience components (`LoadingSkeleton`, `EmptyState`, `ErrorState`, `OfflineBanner`, `CooldownBanner`, `QuotaRing`).
- `:core:data`: Room DB, DAOs, DataStore preferences, `QuotaPolicyEngine`, `CsvExporter`, repositories, Hilt bindings.
- `:core:session`: `SessionWebViewHost`, `TikTokSessionPolicy`, `RepostSessionEngine`, `FakeDemoSessionEngine`, `TikTokWebViewSessionEngine`, `DomSelectorProvider`, `CaptchaDetector`, `HumanPacingPolicy`.
- `:feature:dashboard`, `:feature:connect`, `:feature:scanner`, `:feature:cleaner`, `:feature:history`, `:feature:referrals`: Self-contained Compose features. Feature modules never depend on each other; `:app` wires them.

## Non-Negotiable Rules
- Read `AGENTS.md`, `docs/PROGRESS.md`, `docs/DESIGN.md`, and `docs/TASKS.md` before modifying code.
- Zero hardcoded hex colors, magic `dp`, or user-facing strings in composables (`MaterialTheme` + `strings.xml` / `values-ar/strings.xml`).
- Full Arabic RTL (`start`/`end`, `Icons.AutoMirrored.*`, `android:supportsRtl="true"`) and `enableEdgeToEdge()` on every screen.
- Pin all dependency versions strictly in `gradle/libs.versions.toml`; mark unverified ones `# VERIFY` and log them in `docs/FINDINGS.md`.
- Never claim a local Gradle build passed under Mode B; mark `V1`–`V4` as `DELEGATED_TO_CI` until GitHub Actions exits 0.
