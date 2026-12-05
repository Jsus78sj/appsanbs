# DESIGN: RepostZap

## Style Direction
Surgical, calm, and reassuring utility: crisp deep-teal precision (`#0B6B5A` / `#4FD8BC`) paired with warm amber pacing cues (`#9A5800` / `#F7BA63`) and flat neutral tonal surfaces that communicate safety and control.

## Anti-Slop Commitments
- Flat tonal hierarchy (`surface` -> `surfaceContainerLow` -> `surfaceContainer` -> `surfaceContainerHigh`); zero generic purple gradients or nested cards.
- Strictly one primary CTA button per screen.
- Strict 4/8dp spacing grid (`4, 8, 12, 16, 24, 32, 48dp`), minimum `48dp x 48dp` touch targets.
- Tabular figures (`tnum`) for all live scan counters, quota rings, and timers.

## Color Roles (Light / Dark)
| Role | Light Hex | Dark Hex | Usage |
| :--- | :--- | :--- | :--- |
| primary | `#0B6B5A` | `#4FD8BC` | Main CTA, active progress ring |
| onPrimary | `#FFFFFF` | `#00382D` | Content on primary |
| primaryContainer | `#CBEFE5` | `#005143` | Tonal buttons, active nav pill, healthy badge |
| onPrimaryContainer | `#042C24` | `#CBEFE5` | Content on primaryContainer |
| secondary | `#3D5A53` | `#A6C8BE` | Supporting accents |
| secondaryContainer | `#D4E7E1` | `#264840` | Secondary tonal surfaces |
| tertiary | `#9A5800` | `#F7BA63` | Demo accents, pacing/cooldown cues |
| tertiaryContainer | `#FDE7C5` | `#6A3C00` | Demo banner, cooldown surface |
| surface | `#F7F9F8` | `#0D1412` | App canvas |
| surfaceContainer | `#EBF0EE` | `#1A2522` | Cards, list rows, navigation chrome |
| outline | `#6F7E79` | `#849690` | Input borders, focus rings |
| error | `#BA1A1A` | `#FFB4AB` | Destructive confirm, safety stop |

## Typography, Shape & Adaptive Layout
- Arabic line height 1.56x (`16sp / 25sp` bodyLarge), safe at 200% font scale.
- Radii: small `8dp`, medium `16dp`, large `28dp`, full pills.
- Adaptive chrome: Compact (`< 600dp`) uses 4-tab `NavigationBar`; Medium/Expanded uses `NavigationRail`.
- Adaptive launcher icon inside inner `66dp` safe zone of `108dp` canvas + Android 13+ monochrome vector.
