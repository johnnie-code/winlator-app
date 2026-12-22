# Kurenai — Design System & Redesign Brief

**App name:** Kurenai (紅, "crimson")
**Wordmark:** `KURENAI` with a small vermilion seal containing `紅`
**Package / applicationId:** unchanged (`com.winlator`) so releases install over existing builds.
**Signing key / version / release tag scheme:** unchanged (`v11.3.<run_number>`).
**Display label:** `@string/app_name` → `Kurenai` in all locales (`values`, `values-pt`, `values-ru`).

This brief is binding for the full UI/UX redesign. Stitch was unavailable (MCP returned `Unauthorized` and the namespace was removed), so the implementation is driven by the tokens and rules below.

## 0. Reference translation (user-supplied direction)

The redesign must read as the following, translated into a single coherent Android app:

| Reference | What to copy | How it shows up in Kurenai |
|---|---|---|
| **Dark UI** | Deep, calm dark surfaces; contrast without glare | Matte obsidian `#08080A`, ink1 `#0E0E11`, cards `#141417`, warm paper text `#F2EFE9`; dark system bars, dialogs, sheets, adaptive icon and landing page. No light theme. |
| **Apple — animations** | Purposeful, interruptible, physically grounded motion; continuity; reduced-motion respected | Compose springs (`dampingRatio 0.86–0.9`, `stiffness 380–520`) or 160–240ms `FastOutSlowInEasing`; shared-axis tab transitions (fade + 8dp slide); sheets slide up with scrim fade; press scale 0.97 over 90ms; animated numbers via `animateFloatAsState`; respect system animator duration scale (skip non-essential motion when 0). No bouncing/confetti in the core app. |
| **Duolingo — onboarding** | Bite-sized steps, one idea per screen, visible progress, instant feedback, encouraging completion | First-run 4-step onboarding overlay (`onboarding_done_v1`): 1) terminal detected/start, 2) broker account ready, 3) start MT5 Control (one tap), 4) Charts + Kronos tour. Step dots + `1 of 4`, one primary button per step, skip, instant status ticks, celebratory seal-stamp + haptic on finish. Also use inline progress/validation in Setup and Bot config. |
| **Linear — UI design** | Dense precision, crisp 1dp hairlines, restrained elevation, speed, consistency | 4dp spacing grid, 10–12dp radii, surface separation by color + hairline not shadow; focus ring 1.5dp vermilion; compact 30–34dp controls with 44dp hit targets; a top-bar quick-action/search sheet (recent actions, jump to tab, start/stop bot); dense rows with tabular monospace numbers. |
| **Pentagram — typography** | Editorial confidence, strong hierarchy, deliberate tracking, grid discipline | Space Grotesk display, Inter UI, JetBrains Mono data. Tight heading tracking (`-0.01em` to `-0.02em`), uppercase 9.5–10sp eyebrows at `0.14em`, strict baseline alignment, controlled line breaks in landing. **App size caps still apply** (max 28sp; titles 18–20sp). Landing may use 44–56px desktop / 32–36px mobile display type. |
| **Muji — minimalism** | Quiet, functional, remove ornament; honest flat surfaces; calm neutral palette | Flat matte cards, no neon/glass blobs; vermilion only for primary action/state; amber only warning; jade only profit/long/online. Generous spacing only where it aids scanning. Empty states are one short line + one action. No decorative illustrations. |
| **Airbnb — search & filters** | Prominent search, pill categories, filter bottom sheet, active chips, clear-all, result counts | Market/Bots/Jobs/Notifications: sticky compact search field with icon + clear + recent searches; horizontal category pill rail; filter button opens a bottom sheet with grouped sections (Symbol, Timeframe, Risk, Status, Date) and live result count; active filters appear as removable chips with `Clear all`; result count line; empty state with reset. Debounce ~150ms. All filtering must be real. |
| **Aesop — art direction** | Editorial restraint, warm paper on ink, literary concise copy, museum-label metadata | Warm paper/ink palette, seal `紅` as the only ornament, thin rules, calm sentence-case microcopy, precise metadata labels. No cyberpunk/neon fintech language. |
| **Notion — dashboards** | Modular blocks, database-like rows with inline properties, section counts, view switcher, peek sheets | Desk composed as blocks: Account summary → Active bot → 2×2 metrics → Positions table (columns + inline P/L + row actions) → Risk guardrails → Kronos → Log. Section headers carry counts; collapsible where useful; filter/sort toolbar on positions and jobs; consistent 8px block rhythm. |
| **Stripe — landing page** | Clean dark nav, hero with product proof, gradient mesh, trust strip, bento features, deep-dive sections, metrics band, developer code block, strong CTA, tidy footer | New self-contained `relay/landing.html` served at `GET /` for browser `Accept: text/html` (JSON index preserved for API clients) and at `GET /home`. Dark Stripe-style layout: slim nav, hero (headline + subcopy + two CTAs + CSS-built app mockup), trust strip, 3-column feature bento, alternating deep-dives (Charts/Kronos, Bots/VPS, Agent API), metrics band, developer code example, architecture/security strip, final CTA, footer. Subtle mesh ≤ 12% opacity, reduced-motion respected, no secrets, no external images, responsive 390→1440px. |
| **Framer — micro-interactions** | Tactile, springy, polished feedback on every interaction | Press scale + haptic tick; spring toggles; sliding tab indicator; chip select crossfade; copy button morphs to check + "Copied"; drag-handle bottom sheets; subtle skeleton shimmer only while loading; animated numbers; snackbar slide/fade; success check draw. 120–260ms, never gratuitous. |

**Shared components to build once** (e.g. `KurenaiComponents.kt` + `Motion.kt`): `SealMark`, `KurenaiWordmark`, `SectionHeader` (eyebrow + title + count + action), `MetricTile`, `DenseRow`, `SegmentedControl`, `SearchField`, `FilterChipRow`, `FilterSheet`, `EmptyState`, `PrimaryButton`, `OutlineButton`, `IconAction`, `CopyButton`, `SheetHandle`, `OnboardingOverlay`, `PressScale` modifier, `rememberReducedMotion()`.

---

## 1. Creative direction — "Ink & Vermilion"

A Japanese editorial fintech look: matte obsidian ink surfaces, warm paper text, hairline rules, restrained vermilion (紅) accent, amber only for warnings, jade for profit/long. Replaces the old neon crimson/orange glassmorphic gradient look and the floating gradient pill nav.

- **No oversized elements.** Maximum text size anywhere is **28sp** (hero numeric only). Page titles **18–20sp**. Section headers **9.5–10sp uppercase, tracked**. Body **12–13sp**. Labels **10–11sp**. Numbers **13–20sp mono**.
- **No giant hero sections, no full-screen empty headers, no decorative text > 20sp, no giant rounded blobs.**
- Cards are compact and content-dense: **radius 10–12dp**, 1dp hairline border, padding **12–14dp**, gaps **8–10dp**. No heavy glow/shadows; subtle 1dp separation only.
- Screen horizontal padding **14dp** (was 18–20dp). Top bar **52dp**. Bottom dock **56dp** + system nav bar.
- Touch targets minimum **44dp** (use hit slop if the visual pill is 30–34dp).
- Buttons: primary = solid vermilion, 10dp radius, 40dp tall; secondary = hairline outline on ink; destructive = vermilion-tinted container; no full-width gradient buttons.
- Motion: restrained 140–180ms color/alpha transitions. No pulsing neon; keep the online dot subtle.
- Fine line icons only (1.5px stroke, 15–18dp). Avoid filled heavy icons.

---

## 2. Tokens (single source of truth: `Theme.kt`)

Keep the existing `CrimsonPalette`, `MtColors`, `MtType`, `MtShapes`, `GlassCard` API names for compatibility, but re-map values:

| Token | Value | Use |
|---|---|---|
| Ink0 / Obsidian | `#08080A` | app background |
| Ink1 | `#0E0E11` | dock, top bar, sheets |
| Ink2 / GlassSurface | `#141417` | cards |
| Ink3 / GlassElevated | `#1B1B20` | inputs, chips, elevated rows |
| Hairline | `#14FFFFFF` (8%) | card borders, dividers |
| HairlineStrong | `#26FFFFFF` (15%) | focused borders, outlines |
| Vermilion / Crimson | `#E5484D` | primary accent, active nav, destructive |
| VermilionDeep | `#C23A3F` | pressed |
| VermilionSoft | `#2A1416` | primary containers/badges |
| Ember (secondary accent) | `#E8703A` | warm secondary highlights, sparingly |
| Amber | `#F5A524` | warnings/paused |
| Jade | `#2FBF71` | profit, long, online |
| JadeSoft | `#12261C` | profit containers |
| Loss | `#F0565B` | loss/short/halt |
| LossSoft | `#2A1416` | loss containers |
| Paper / TextPrimary | `#F2EFE9` | primary text |
| PaperDim / TextSecondary | `#A8A6A0` | secondary text |
| PaperMute / TextMuted | `#6E6C67` | muted/captions |
| Dialog surface | `#15151A` | dialogs, sheets |
| Log background | `#0B0B0D` | compile/log surfaces |

Backdrop (`Modifier.crimsonBackdrop()`): solid `#08080A` + **one** faint vermilion radial glow top-right at **≤ 6% alpha**, radius ~0.55× width. No second orange glow, no bottom glow. Optionally a very subtle 1px hairline vertical rule at 8% alpha every 24dp (ink paper grid) if cheap — keep alpha ≤ 0.025.

`GlassCard`: default `cornerRadius = 12.dp`, `contentPadding = PaddingValues(12.dp)`, background `Ink2` (`#141417`), border 1dp `#14FFFFFF`; `accentGlow` = 1dp vermilion-tinted border (`#55E5484D`) with no gradient brush. Remove `warmShadow` from cards (keep function for dialogs if needed, reduce alpha). `MtShapes`: 6 / 8 / 10 / 12 / 16 dp.

---

## 3. Typography scale (`MtType`) — hard caps

| Style | Font | Size / line | Notes |
|---|---|---|---|
| displayXl | Space Grotesk Bold | **26 / 30** | rare hero number |
| displayLg | Space Grotesk Bold | **22 / 26** | page/account number |
| headlineLg | Space Grotesk Bold | **20 / 25** | page title max |
| headlineMd | Space Grotesk Bold | **17 / 22** | card title max |
| titleLg | Space Grotesk Bold | **14 / 19** | card header |
| titleMd | Space Grotesk Bold | **13 / 18** | row title |
| bodyLg | Inter Medium | **13 / 19** | |
| bodyMd | Inter | **12 / 17** | default body |
| bodySm | Inter | **11 / 15** | dense rows |
| caption | Inter Medium | **10 / 14** | helper text |
| labelEyebrow | Inter Bold | **9.5 / 13**, tracking 0.14em, uppercase | section eyebrow |
| labelChip | Inter Bold | **9 / 12**, tracking 0.05em | chips/badges |
| labelBadge | Inter Bold | **10 / 13**, tracking 0.04em | status badges |
| buttonLg | Inter Bold | **13 / 17** | primary buttons |
| buttonMd | Inter Bold | **12 / 16** | secondary buttons |
| numericXl | JetBrains Mono Medium | **24 / 28** | balance/price hero |
| numericLg | JetBrains Mono Medium | **19 / 24** | card numbers |
| numericMd | JetBrains Mono | **15 / 20** | inline numbers |
| numericSm | JetBrains Mono | **12.5 / 17** | rows |
| numericXs | JetBrains Mono | **10 / 14** | ticker/labels |

Never introduce a `fontSize` above 28sp in any screen. Avoid `headlineLg` on body sections; page titles stay 18–20sp.

---

## 4. Chrome & navigation

### Top bar (52dp)
- Background `Ink1` (#0E0E11) with 1dp bottom hairline; no blur.
- Left: **seal** 24×24dp vermilion rounded square (6dp radius) containing `紅` in Paper at 13sp, 6dp gap, then wordmark `KURENAI` in Space Grotesk Bold 12.5sp, tracking 0.18em, Paper. Optional tiny subtitle `TRADING OPS` 8.5sp tracked PaperMute (hide if space tight).
- Right: compact status pill (`EA LIVE` / `HALTED` / `OFFLINE`, 26dp tall, 9sp bold, 6dp radius, dot 5dp), 30dp icon buttons for bell + agent (hairline border, 9dp radius, no circles), and Terminal action as a compact 30dp pill (primary vermilion when launch; outlined loss when stop). Keep unread badge small 14dp vermilion dot with 8sp count.
- No 34dp logo, no 21sp brand title, no bulky buttons.

### Signal rail (28dp)
- Thin ticker strip under top bar: `Ink0` background, 1dp top/bottom hairline, 9.5sp mono, PaperDim; separators `·` instead of `///`; right chip 18dp tall, hairline border, 9sp. Truncate gracefully. Keep same live data and semantics.

### Bottom navigation — docked rail (56dp)
- Replace the floating 62dp gradient pill with a **docked flat bar**: full width, `Ink1` background, 1dp top hairline, no outer margins/shadow, height 56dp + navigationBarsPadding.
- 6 items: Desk, Market, Charts, Bots, Jobs, Setup. Each: 15dp line icon + 9sp label, gap 2dp.
- Active: vermilion icon + Paper label, 2dp vermilion top indicator spanning ~24dp centered, optional 6% vermilion tint background pill (8dp radius). Inactive: PaperMute icon/label. No horizontal gradient.

### Overlays (Notifications, Agent Access)
- Full-screen with same 52dp header: 30dp back/close square (9dp radius, hairline), eyebrow 9.5sp vermilion, title 17sp, right status chip. Content padding 14dp, list gap 8dp. No 40dp circular buttons or 21sp titles.

### Dialogs & sheets
- Surface `#15151A`, radius 14dp, 1dp hairline, padding 16dp, title 15sp, body 12sp, buttons 38dp. Confirm destructive = solid vermilion; cancel = text PaperDim. Keep all existing confirm flows.

---

## 5. Screen-by-screen UX changes

### Desk (Dashboard)
- Account strip: compact 3-column row card (Balance / Equity / Floating P/L), numbers 15–19sp mono, labels 9sp eyebrow; no 18dp-padded hero card with huge balance.
- Active bot status card: name + phase pill + Start/Stop compact button; metrics row (P/L today, trades, win rate); optional mini sparkline.
- 2×2 metric grid: Positions, Win rate, Drawdown, Kronos bias (use `KronosStore` state when available; else neutral placeholder).
- Positions: dense rows (symbol + side pill + lots, P/L right, actions in compact 28dp pills or overflow). Keep break-even/50%/SL-TP/reverse/close.
- Risk guardrails card compact; kill switch/halt banner high-contrast vermilion but compact.
- Event log: dark `#0B0B0D`, mono 10.5sp, max ~6 rows.
- Empty/offline states: single compact card, no big illustration/empty space.

### Market
- Replace large tab pills with a compact segmented control (Chart / Watchlist / History), 32dp tall, Ink2 container, active Ink3 + vermilion text.
- Quote rows: 10–12dp vertical padding, symbol 12sp, bid/ask mono 12sp, spread chip 9sp; sparkline 40×16dp.
- Chart sub-tab keeps existing drawing but uses new palette and compact controls; history rows dense; price alert dialog restyled.

### Charts (must preserve Kronos work)
- Top controls in 2 compact rows: row 1 symbol dropdown/pills + timeframe chips (M1…D1) 26dp tall; row 2 Kronos controls (Forecast button 32dp, horizon chips 12/24/48, auto toggle, accuracy badge).
- Chart card: radius 12dp, `#101013` canvas background, hairline border; candles jade/vermilion, ghost forecast candles amber/vermilion dashed, confidence cone amber 10–14% alpha; last-price tag 9.5sp mono.
- Kronos badge: `Kronos: bullish 62% · +0.14% · 12 bars` 10.5sp with small confidence bar; accuracy strip `Kronos accuracy · EURUSD M15: 68% hit · 0.21% MAE · 12 evaluated` 9.5sp PaperMute.
- Keep crosshair readout, volume, spread, empty state. Do not change Kronos behavior/state logic in this pass — restyle only.

### Bots
- Compact header; seeded **MT5 Control** card first with Start/Stop; auto-start switch compact.
- Strategy/template cards: 2-column compact grid or dense list rows with risk chip, name 12.5sp, one-line description 10.5sp, params summary 9.5sp mono; no 18dp hero cards.
- Bot config sheet: compact form rows, 36dp inputs, 10dp radius, sticky Save/Start bar 48dp; param labels 10.5sp, values mono 12sp.
- Keep all existing flows (create/edit/delete/start/stop, account selection, custom expert upload/compile).

### Jobs
- Header eyebrow `KURENAI · STRATEGY LAB`; compact active job banner; backtest results metric tiles 2×2 with 12sp values; equity curve compact 120dp height; compile log dark mono 10sp; queue rows dense; editor dialog restyled.

### Setup
- Numbered step cards compact: step number in 22dp vermilion-outline square, title 13sp, status chip, description 11sp, buttons 38dp; less vertical padding.
- Broker accounts card dense rows; VPS card compact; all copy says Kurenai.

### Notifications
- Header; filter/read-all actions 32dp compact; grouped preference card collapsible; notification rows dense with level dot + 10.5sp timestamp; unread uses 2dp vermilion left edge instead of heavy fill.

### Agent Access
- Header; compact status card; relay card + Kronos card + agent token card; endpoint rows with 28dp copy buttons; token masked with `BUILT-IN` chip; keep all existing copy/probe/regenerate behavior.

### VpsCard / OrderTicketDialog / UpdateDialog / other dialogs
- Restyle to tokens: radius 12–14dp, hairline borders, compact paddings, no oversized icon circles.

---

## 6. Branding & rename checklist (user-facing)

- `app/src/main/res/values/strings.xml`: `app_name` → `Kurenai`.
- `values-pt/strings.xml`, `values-ru/strings.xml`: `app_name` → `Kurenai` (they currently override with `Winlator`).
- `Dashboard.kt`: top bar wordmark `KURENAI` + seal `紅`.
- `JobsScreen.kt`: `CRIMSONDESK · STRATEGY LAB` → `KURENAI · STRATEGY LAB`.
- `NotificationCenter.kt`: test alert title → `Kurenai test alert`.
- `AgentApiDocs.kt`: `CrimsonDesk Agent API` → `Kurenai Agent API` (title + quick guide + descriptions).
- `AgentApiServer.kt`: agent prompt string → `Kurenai Agent API`.
- `AgentAccessScreen.kt`: `CrimsonDesk Agent API` → `Kurenai Agent API`.
- `BotsScreen.kt` copy → `Kurenai` (two places).
- `VpsCard.kt` copy → `Kurenai` (two places).
- `AppUpdater.kt` fallback release body → `Kurenai`.
- `.github/workflows/android.yml`: workflow name, APK filename `Kurenai-v11.3.${{ github.run_number }}.apk`, artifact `kurenai-apk`, release name `Kurenai v11.3.${{ github.run_number }}`. **Keep tag `v11.3.${{ github.run_number }}`** (AppUpdater reads version from tag; it picks any `.apk` asset).
- Do NOT rename the Kotlin package, `applicationId`, preferences keys, file paths, Render service names, relay URLs, or repo — upgrades and server config depend on them.

---

## 7. App icon

Create a new adaptive icon:
- `values/ic_launcher_background.xml`: `#08080A`.
- `drawable/ic_launcher_foreground.xml` (and `mipmap/ic_launcher_foreground` reference if used): 108×108 vector — centered vermilion sun disc / rounded seal (about 44dp diameter, `#E5484D`) with a paper (`#F2EFE9`) abstract mark: three short vertical bars or a stylized "K"/torii-like cut, plus a thin paper ring at 1.5dp; must read at small sizes and stay inside the 66dp safe zone. Replace existing blue Winlator mark.
- Keep `ic_launcher_monochrome.xml` updated to a simple paper/white mark if referenced.
- Legacy PNG mipmaps are not critical on Android 16, but update `ic_launcher_bg` color so pre-26 fallback is dark.

---

## 8. First-run onboarding (Duolingo-style, compact)

Implement `OnboardingOverlay` shown from `MainActivity` when `ControlStore` flags/prefs do not have `onboarding_done_v1` (or when the user taps "Replay tour" in Setup):

1. **Step 1/4 — Terminal**: seal mark, "Your trading desk, always on", one line: "Kurenai runs MT5 on this phone. Checking the terminal…" with live status row (RuntimeManager) and primary `Continue` / `Start terminal`.
2. **Step 2/4 — Account**: "One tap between broker accounts" with active profile row or `Open Setup`; status tick when a profile exists or MT5 is online.
3. **Step 3/4 — Bot**: "Start the MT5 Control bot" with preset summary (EURUSD · H1 · Crimson Trend) and `Start bot` primary (or "Already running" tick). Never auto-enables `InpKronosBias`.
4. **Step 4/4 — Charts & Kronos**: "See the broker feed, then forecast it" with two bullets (realtime MT5 candles; Kronos ghost candles + confidence cone, informational by default) and `Finish`.

Chrome: compact 360dp-max card or full-screen dark sheet, step dots + `1 of 4` eyebrow, progress bar 2dp vermilion, one primary button 40dp, text link Skip, close X. Haptic tick on step advance, subtle check draw on finish. Persist `onboarding_done_v1=true` on Skip or Finish. No modal walls, no more than 2 sentences per step.

## 9. Landing page (Stripe layout, Aesop tone)

- File: `relay/landing.html` (self-contained HTML/CSS/JS; no external images/fonts required — optional Google Fonts link with system fallback).
- Route: in `relay/server.js`, `GET /` returns landing HTML when `Accept` contains `text/html`; otherwise keeps the existing JSON index. Also `GET /home` always returns the HTML. `/health`, `/v1/*`, `/mt5/*`, `/tunnel` unchanged.
- Sections: slim 56px nav (Kurenai seal + wordmark, Features, Charts, Kronos, Agent API, Docs, `Get APK` CTA), hero with left headline/subcopy/CTAs + right CSS phone mockup showing the Kurenai Desk screen, trust strip (MetaTrader 5 · Deriv synthetics · Kronos · Render · 24/7), 3-column bento features, alternating deep-dive blocks with CSS UI panels (Charts + Kronos forecast, Bots + VPS, Agent API with code block), metrics band, security/architecture strip, final CTA, footer.
- Visual: same Ink & Vermilion tokens, subtle top gradient mesh ≤ 12% opacity, hairline borders, editorial type (display 44–56px desktop / 32–36px mobile, body 15–16px), no stock photos, no oversized hero gimmicks, no fake testimonials/metrics. `prefers-reduced-motion` disables entrance animations. Include real copy only (no secrets, no token values, no fabricated stats).
- Add a lightweight smoke check in `relay/smoke.js` or new test for `Accept: text/html` returning `text/html` and containing `Kurenai`.

---

## 10. Verification requirements

- `adev bash ./gradlew :app:compileDebugKotlin --console=plain` → `BUILD SUCCESSFUL`.
- `grep -rn 'CrimsonDesk\|CRIMSONDESK' app/src/main` → no user-facing hits.
- No `fontSize =` > 28.sp added in app screens; no new 32sp+ display styles.
- No secrets committed; `watch.bat` untouched; Kronos logic untouched (restyle only).
- Landing HTML parses and `relay/smoke.js` passes (or equivalent route check).
- Compile and report exact result line.
