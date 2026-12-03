# "What's inside" in About — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Settings → About gets a "What's inside" button that reopens the 5 LearnMore cards.

**Architecture:** Reuse `LearnMoreScreen` with a `collectorSet` flag that swaps "Skip"/"Set up" for "Close"/"Done".
`MainActivity` already owns `learnMoreOpen`; Settings gets an `onOpenWhatsInside` callback, and the LearnMore
overlay moves above Settings in the z-order.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 Expressive.

**Spec:** `docs/superpowers/specs/2026-12-03-whats-inside-about-design.md`

## Global Constraints
- UI copy in English: "What's inside", "Close", "Done".
- No git commits without the user's explicit OK.

## Review Focus
- Opened from About, back gesture returns to About (not to the tabs, not closing Settings too).
- Opened from About with no collector set: "Set up" opens the guide on top (guide is above LearnMore and Settings).
- Opened from Welcome (fresh install): behaviour unchanged ("Skip", "Set up").
- Theme switch on card 5 still works from About.
- Settings page stays on "About" after closing the cards.

No unit tests: pure UI wiring with no logic worth extracting; verified on the emulator (checklist in Task 1).

---

### Task 1: "What's inside" button and Close/Done mode

**Files:**
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/LearnMoreScreen.kt` (`LearnMoreScreen`, `YourWayVisual`)
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/SettingsScreen.kt` (`SettingsScreen`, `AboutSection`)
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/MainActivity.kt` (overlay order + wiring)

**Interfaces:**
- `fun LearnMoreScreen(onSetUp: () -> Unit, modifier: Modifier = Modifier, collectorSet: Boolean = false, onClose: () -> Unit = onSetUp)`
  — `collectorSet = true`: corner button "Close" → `onClose`, last-card button "Done" → `onClose`.
- `SettingsScreen(..., onOpenWhatsInside: () -> Unit, ...)` → `AboutSection(onOpenWhatsInside)`.

- [ ] **Step 1:** `LearnMoreScreen` / `YourWayVisual`: add the parameters above; labels and actions switch on `collectorSet`. Update KDoc.
- [ ] **Step 2:** `AboutSection`: `FilledTonalButton` "What's inside" with `Icons.Rounded.AutoAwesome`, placed after the description, before "Source code on GitHub".
- [ ] **Step 3:** `MainActivity`: pass `onOpenWhatsInside = { learnMoreOpen = true }` to Settings; move the LearnMore `AnimatedVisibility` after Settings and the tiles editor (still before the guide); pass `collectorSet = AppSettings.collectorUrl.isNotBlank()`, `onClose = { learnMoreOpen = false }`. Update the back-handler comment ("back to Welcome or Settings").
- [ ] **Step 4:** Build: `cd android && ./gradlew --no-daemon -q assembleDebug testDebugUnitTest` → BUILD SUCCESSFUL, no test failures.
- [ ] **Step 5:** Emulator check of every Review Focus line (with a collector address set, and with it blank).
- [ ] **Step 6:** Update `android/ROADMAP.md` ("What's inside" ✅) and the progress memory. Ask the user before any commit.
