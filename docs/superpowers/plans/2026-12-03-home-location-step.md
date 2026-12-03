# Home location step — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** optional "Home location" guide step + town search, shared with Settings → Home location.
**Architecture:** `data/Geocoding.kt` (parse + fetch), `AppSettings.homeLabel` replaces `homeFromPhone`,
`HomeLocationPicker.kt` (UI moved out of SettingsScreen), new `StepId.HOME_LOCATION`.
**Tech Stack:** Kotlin, Compose, org.json, HttpURLConnection.
**Spec:** `docs/superpowers/specs/2026-12-03-home-location-step-design.md`

## Global Constraints
- Endpoint: `https://geocoding-api.open-meteo.com/v1/search?name=<urlencoded>&count=5&language=en&format=json`;
  an empty result has no `results` key.
- English UI copy. No commits without the user's OK.

## Review Focus
- No network / timeout while typing: a short message, no crash, previous place kept.
- Old installs with `home_from_phone = true` keep showing "From this phone" (migration).
- Typing fast: only the latest query's results are shown.
- Guide: Skip and Next both move on; back gesture steps back normally.
- Keyboard does not cover the results in the guide (imePadding already on the guide column).

---

### Task 1: Geocoding parser + fetch
**Files:** Create `data/Geocoding.kt`, `test/.../GeocodingTest.kt`; Modify `data/Outdoor.kt` (`httpGet` → `internal`).
**Produces:** `data class Place(name: String, region: String?, country: String?, lat: Double, lon: Double)` with
`val listLabel` ("Krakow · Lesser Poland, Poland") and `val savedLabel` ("Krakow, Poland");
`fun parsePlaces(json: String): List<Place>`; `suspend fun searchPlaces(query: String): List<Place>`.
- [ ] Test `parsesResults` (Krakow sample: name, lat 50.06143, labels), `noResultsKey` (`{"generationtime_ms":0.1}` → empty),
      `missingRegionAndCountry` (labels without dangling separators). Run → FAIL (unresolved).
- [ ] Implement; run `./gradlew -q testDebugUnitTest --tests '*GeocodingTest'` → PASS.

### Task 2: Settings + picker + guide step + docs
**Files:** Modify `data/AppSettings.kt`, `SettingsScreen.kt`, `data/Onboarding.kt`, `OnboardingScreen.kt`,
`docs/collector-setup.md`, `test/.../OnboardingTest.kt`; Create `HomeLocationPicker.kt`.
**Interfaces:** `AppSettings.homeLabel: String` ("" = default), `updateHomeLocation(lat, lon, label: String)`,
`homeIsDefault`; migration: `home_from_phone == true` and no `home_label` → "From this phone".
`@Composable fun HomeLocationPicker(modifier: Modifier = Modifier)`.
- [ ] OnboardingTest `homeLocationStepIsOptionalBeforeConnectApp` (optional, index = CONNECT_APP − 1, anchor
      `home-location`). Run → FAIL.
- [ ] Add `StepId.HOME_LOCATION`, step + anchor, docs `## Home location`, guide renders the picker; move Settings
      UI into the picker; Settings card = picker + Reset. Update "7/8 steps" comments.
- [ ] `./gradlew -q assembleDebug testDebugUnitTest` → success. Emulator: guide step search "Krak" → pick →
      Settings shows "Krakow, Poland"; GPS button; Reset; offline search message.
- [ ] ROADMAP ✅ + progress memory; ask before committing.
