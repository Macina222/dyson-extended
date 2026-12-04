# About the data — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Centered About card + a new full-screen "About the data" guide with 5 expandable cards and 4 sample drawings.
**Architecture:** New `DataGuideScreen.kt` (static content, Compose); opened from `MainActivity` like `LearnMoreScreen` (flag + `AnimatedVisibility` + `PredictiveBackHandler`), triggered by a new `onOpenDataGuide` param of `SettingsScreen`.
**Tech Stack:** Kotlin, Jetpack Compose, Material 3 Expressive.
**Spec:** docs/superpowers/specs/2026-12-04-about-the-data-design.md

## Global Constraints
- UI copy in English; product name "Noxo AirLog"; "Made with ♥ from Poland".
- Drawings use theme colours only (work in dark mode) and fixed sample data.

## Review Focus
- Dark mode: drawings readable (theme colours, no hard-coded black/white).
- Back gesture on the guide returns to Settings → About (not to the tabs).
- Small screens / large font: buttons wrap, no clipped text.

---

### Task 1: Centered About card
**Files:** Modify `SettingsScreen.kt` (`AboutSection`, remove `DataSourcesSection`/`SourceLine`, new param `onOpenDataGuide: () -> Unit` on `SettingsScreen` and `AboutSection`); `MainActivity.kt` passes `{}` for now.
- [ ] Centered column: title, "Made with ♥ from Poland" (bodySmall), version, four centered buttons, description in bodySmall below.
- [ ] `./gradlew :app:assembleDebug` passes; check on the emulator.

### Task 2: DataGuideScreen with text cards
**Files:** Create `DataGuideScreen.kt` with `fun DataGuideScreen(onClose: () -> Unit, modifier: Modifier = Modifier)`; modify `MainActivity.kt` (`dataGuideOpen` flag, overlay above Settings, back handler declared after Settings').
- [ ] Top bar (back arrow + "About the data"), 5 expandable cards (one open at a time), text content from the spec.
- [ ] Build passes; open from About, back returns to About.

### Task 3: Four drawings
**Files:** Modify `DataGuideScreen.kt`.
- [ ] Pipeline drawing (icons + arrows), P95 line sample (`Sparkline` + dashed P95 line + label), spike sample (line with peak + cause chip), weekly bar sample (median dot → P95 bar end, dashed limit), house vs weather shape (`HouseTile`/`SkyTile`).
- [ ] Build passes; check light and dark mode on the emulator.
