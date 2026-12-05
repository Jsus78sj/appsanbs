# PRD: RepostZap

## Goal
Enable TikTok users to scan all their profile reposts, choose what to keep, and safely bulk-remove the rest in a single confirmed pass using gentle, human-paced automation inside their own on-device session.

## Assumptions
- Platform: Android phone (`minSdk 24`, `targetSdk 35` — verify before release), Kotlin + Jetpack Compose + Material 3.
- Form factors: Phone primary + adaptive tablet/foldable support via `WindowSizeClass`.
- Localization / RTL: Arabic (RTL) primary + English (LTR), full Light and Dark themes.
- Offline behavior: Offline-first local storage (Room + DataStore) for demo mode, cleanup history, quota state, and CSV export; active network required only during live TikTok session scan/cleanup and optional remote selector refresh.
- Sync / conflict policy: Local-only Room for user history and quota ledger. Optional remote DOM selector JSON uses server-wins with bundled local JSON fallback. Referral verification uses local stub in MVP behind `ReferralRepository`.
- Execution mode: Mode B: Phone-First / CI (no local Android SDK; `V0` static checks locally, `V1`–`V3` delegated to GitHub Actions).
- Distribution: Direct APK via GitHub Releases / alternative Android stores.

## MVP Features (6)
1. **Built-in Demo Mode (Sandbox):** Interactive end-to-end walkthrough before linking any TikTok account.
2. **In-App Local Session & Live Profile Scanner:** Standard TikTok login inside an isolated retained `WebView` (`SessionWebViewHost`), never saving passwords or sending cookies off-device.
3. **Review, Keep-List & Explicit Confirmation:** Select all or mark reposts to keep, filter/search scanned items, and require an explicit confirmation sheet before any item is touched.
4. **Account-Gentle Paced Cleaner & Adaptive Daily Quota:** Modest 30/day starting limit, automatic midnight reset, healthy +10/day growth only while account stays `Healthy`, strict 150/day hard ceiling, 4–9s randomized human pacing + batch pause, immediate Captcha/rate-limit auto-pause.
5. **Cleanup History & CSV Export:** Local Room log, UTF-8 BOM CSV export via Storage Access Framework, and confirmed history deletion.
6. **Referral Rewards & Quota Breakdown:** Shareable referral code/link tracking verified invites within the strict 150/day ceiling.

## Screens
| Screen | Purpose | Primary Action |
| :--- | :--- | :--- |
| **Dashboard (`Home`)** | Session status, account health badge, daily quota ring, Demo Mode entry | Start Scan / Launch Demo |
| **Session Connect (`Connect`)** | Isolated retained `WebView` for TikTok login & readiness detection | Confirm Connected Session |
| **Scan & Review (`Scanner`)** | Live repost scan counter, searchable list, Keep/Remove toggles, Confirmation sheet | Confirm & Clean Selected |
| **Live Cleaner (`Cleaner`)** | Real-time removal progress, pacing countdown, safety recovery, Foreground Service | Pause / Resume Cleanup |
| **History & Export (`History`)** | Chronological log of past cleanup runs | Export CSV / Delete History |
| **Referrals & Quota (`Referrals`)** | Invite code copy/share, transparent daily cap formula | Share Invite Link |

## Permissions
- `android.permission.INTERNET`
- `android.permission.ACCESS_NETWORK_STATE`
- `android.permission.FOREGROUND_SERVICE` & `android.permission.FOREGROUND_SERVICE_DATA_SYNC`
- `android.permission.POST_NOTIFICATIONS` (Android 13+, requested at point of cleanup start; graceful denial fallback)
- No broad storage permissions (CSV uses SAF `ACTION_CREATE_DOCUMENT`).

## Non-Goals
- Storing TikTok passwords or sending session cookies to any server.
- Automated Captcha solving or anti-detection evasion hacks.
- Bulk deleting likes/favorites/comments or unfollowing accounts in MVP.
