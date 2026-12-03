# Welcome Screen + Onboarding — Implementation Plan

> Executed inline (Native), **no commits** (user rule). Spec: `docs/superpowers/specs/2026-12-03-onboarding-design.md`.

**Goal:** first-run Welcome Screen and a 7-step, device-tailored collector guide ending with a tested address.

**Architecture:** step content as pure Kotlin data (`data/Onboarding.kt`, unit-tested); Compose UI in
`OnboardingScreen.kt` (Welcome + guide) shown as an overlay in `DysonApp` like Settings; collector `start.sh`
made folder-relative; `docs/collector-setup.md` mirrors the steps.

## Global constraints
- English UI copy; commands short, monospace, selectable; Material 3 Expressive; predictive back.
- Welcome only when `!onboardingSeen && collectorUrl.isBlank()`; existing users never see it.
- GitHub link: `https://github.com/Macina222/dyson-extended/blob/main/docs/collector-setup.md#<anchor>`.
- Raspberry Pi uses `~/dyson-venv`; phone uses Termux from F-Droid.
- Never touch the user's phone; emulator only.

## Review focus
1. Existing install updated → no Welcome, app unchanged.
2. "Skip for now" → Collector-not-set-up screen with "Set up collector" reopening the guide.
3. Back gesture inside the guide steps back one step; from "I already have a collector" step 7 → Welcome.
4. Finish saves the normalized address and Now loads.
5. `start.sh` still works when deployed to `~/` by `deploy.sh`.

### Task 1: Collector `start.sh` folder-relative
- Modify `collector/start.sh`: `DIR="$(cd "$(dirname "$0")" && pwd)"`, run `$DIR/logger.py` etc.; logs stay in `~/`.
- Verify: `bash -n`; dry check that `DIR` resolves to `~` when the script lives in `~/` and to the clone otherwise.

### Task 2: Onboarding data (TDD)
- Create `data/Onboarding.kt`: `enum CollectorDevice { PHONE, PI, COMPUTER }`; `data class GuideStep(id, title,
  body, commands: List<String>, note: String?, anchor)`; `fun guideSteps(device: CollectorDevice?): List<GuideStep>`
  (7 steps); `fun githubLink(anchor): String`; `fun showWelcome(collectorUrl: String, seen: Boolean): Boolean`.
- `AppSettings.onboardingSeen`, `onboardingDevice` (prefs `onboarding_seen`, `onboarding_device`).
- Tests `OnboardingTest`: 7 steps for every device and for null; install/start commands differ per device;
  Pi commands use `~/dyson-venv/bin/python`; anchors all in the doc's anchor set; `showWelcome` truth table;
  privacy copy present on the connect-purifier step.

### Task 3: UI + wiring
- `OnboardingScreen.kt`: `WelcomeScreen(onSetUp, onHaveCollector, onSkip)`, `GuideScreen(start, from, onClose, onFinished)`
  with progress, Back/Next, device choice cards, command blocks, GitHub text button, step 7 address + test + Finish.
- `MainActivity.DysonApp`: `guideOpen` overlay + PredictiveBackHandler (step back); Welcome when `showWelcome`.
- Entry points: `CollectorNotSetUp` ("Set up collector" + "Enter address in Settings"); Settings banner
  "Set up collector"; Collector card "Setup guide".
- Verify on emulator: fresh install flow, skip, reopen, finish, existing-install update.

### Task 4: Docs
- `docs/collector-setup.md` with the anchors; README collector section links to it; ROADMAP point 4 ✅; CLAUDE.md note.
