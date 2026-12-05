# RepostZap (Android APK)

RepostZap scans your TikTok profile reposts, lets you pick what to keep, and safely removes the rest in a single confirmed pass at a gentle human pace inside your own on-device session.

## Highlights
- **Built-in Demo Mode (Offline Sandbox):** Test the entire flow (scan, review/keep, confirm, paced cleanup, history, CSV export) before linking any account.
- **Local On-Device Session:** Standard TikTok sign-in inside an isolated retained `WebView` (`SessionWebViewHost`). Passwords are never saved and cookies never leave your phone.
- **Account-Gentle Pacing & Adaptive Daily Quota:** Starts at 30/day, resets automatically at local midnight, grows only while account health is `Healthy`, and never exceeds the strict 150/day ceiling. Auto-pauses immediately on Captcha or rate-limit cues.
- **Cleanup History & UTF-8 CSV Export:** Stored locally in Room, exportable via Storage Access Framework without broad storage permissions, and deletable in one tap.
- **Arabic (RTL) & English (LTR) + Light/Dark Material 3.**

## Phone-First CI Build (No Laptop Required)
1. Push this repository to GitHub (`main` branch).
2. GitHub Actions automatically runs `.github/workflows/android-ci.yml`:
   - Generates Gradle wrapper if missing
   - Runs `./gradlew testDebugUnitTest`
   - Runs `./gradlew lintDebug`
   - Builds `./gradlew assembleDebug`
3. Download `repostzap-debug-apk` from the workflow **Artifacts** tab.

## Offline UI Preview
Open `docs/preview.html` directly in your phone browser to inspect all 6 screens across Light/Dark, Arabic RTL/English LTR, and Content/Loading/Empty/Error states.
