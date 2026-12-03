# Home location step in the setup guide — short design (2026-12-03)

**Why:** the Outside tab (outdoor air + weather) uses Warsaw until the user sets a home location in Settings,
and Settings only offers "Use my current location". A new user elsewhere should set the place during setup,
and anyone should be able to pick a place without GPS.

**Goals:** optional guide step "Home location" (step 8 of 9, before "Connect this app") with "Use my current
location" or a town search; the same picker in Settings → Home location; the chosen place's name remembered.
**Non-goals:** what Outside shows far from GIOŚ stations / outside Poland (separate ROADMAP item); a map.
**Anti-goals:** sending anything beyond a typed town name / approximate coordinates; a step that blocks setup.

**Approaches (user picked A):** (A) town search via Open-Meteo Geocoding — free, no key, a service the app
already uses; (B) latitude/longitude fields — no network but amateurs must hunt for numbers; (C) map picker —
needs a big library or a Google key.

**Design (approved):**
- One shared picker composable for the guide step and Settings (Settings keeps "Reset to default").
- Search: results while typing, from 2 letters, short debounce; up to 5 rows "Name · region, country";
  tapping a row saves it.
- Saved label: "Krakow, Poland" for a search result, "From this phone" for GPS, "Warsaw (default)" otherwise.
- Privacy note: only approximate coordinates go to Open-Meteo and GIOŚ.
- Guide step optional; `docs/collector-setup.md` gets `## Home location` (OnboardingTest checks anchors).
- Geocoding JSON parsing is a pure function in `data/` with a unit test. English UI copy.

**Left to the builder:** exact debounce, icons, layout inside the step.
