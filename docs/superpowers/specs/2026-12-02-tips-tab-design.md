# Tips tab — inside vs outside, airing and weather (Android)

Date: 2 December 2026 · Status: draft for approval

Calls made by Claude (not discussed, check while reading): weather → shape mapping, 30 min refresh, "Home
location" card above Advanced, default location = dashboard's, coarse (not precise) location, PM2.5 limit for
the airing verdict = the Settings alert threshold, indoor side shows PM2.5 only (outdoor stations report PM).

## Intent

At a glance the user wants to see **how the air is inside the flat and outside it, in colour**, and be told
**whether it is worth opening the window** and **whether bad weather is coming**. The place that matters is
the flat: the air outside *its* windows, not wherever the phone happens to be (shop, family visit).

## Goals

- A new tab, second in the bar: **Now · Tips · State · Charts · Reports**.
  - Bar label **"Tips"** with a **star** icon (short label so the 5-tab pill fits on ~400 dp screens).
  - Screen title **"Recommendations"** (room for more advice later, e.g. filter / tank).
- Top of the screen, layout "B2" chosen in the mockups:
  - **House** (Material Expressive `MaterialShapes.Pentagon`, point up) filled with the indoor IJP colour,
    text centred inside: "Inside" + icon, big PM2.5 number, "µg/m³ · IJP class", "temp · humidity".
  - **Outside shape** next to it, same size, filled with the outdoor IJP colour, text centred the same way:
    "Outside" + icon, big PM2.5, "µg/m³ · IJP class", "temp · weather/wind".
    The shape follows the current weather and **morphs** when it changes (Expressive shape morph).
  - Under them a small source line: "GIOŚ · <station> · 1.2 km away" (or "Open-Meteo model").
  - No "N× cleaner" badge (user: too cluttered).
- Card "Next 12 h outside": hourly weather icons, a strip of outdoor PM2.5 colours (forecast, calibrated),
  the best airing window outlined, hour labels.
- Advice pills under the strip (rounded, tinted by level, icon in a bubble):
  - airing verdict: "Best time to air 13:00–15:00" / "Least-bad time…" / "No good airing window", with a note
    (outdoor vs indoor PM2.5);
  - weather / air warnings: thunderstorm, gusts, rain (+ "dry again ~"), PM2.5 rising / clearing / staying high,
    clean air all 12 h, calm cold evening smog, short-burst airing below 0 °C, very dry outdoor air.
- **Home location set once** in Settings and stored; the tab always uses it.

## Non-goals

- No live phone location tracking; the phone's position is read only when the user taps the button in Settings.
- No push notifications from the app (ntfy from the collector already does that).
- No outdoor history charts / indoor-vs-outdoor history yet (dashboard's monthly chart) — later, if wanted.
- No other recommendation types yet (filter, tank…) — the screen title leaves room for them.

## Anti-goals

- Clutter: extra badges, ratios, long paragraphs. One glance should be enough.
- Clip-art look: shapes must come from the Material Expressive shape library (or `RoundedPolygon` from the
  same `androidx.graphics.shapes` library), in the theme's colours and motion.
- Depending on the collector: the tab must work when the collector phone is off.
- Different answers on the phone and on the dashboard / ntfy for the same moment and place.

## Constraints

- Android app: Compose, Material 3 Expressive (material3 1.5.0), minSdk 34, no Google Play services.
  Prefer no new dependencies: `HttpURLConnection` + `org.json` (as `DysonApi.kt`), `LocationManager` for the
  one-time location.
- Phone locale is Polish: never parse `String.format` output back into numbers (decimal comma).
- UI copy in English. The user loves icons: every pill, row and legend gets a fitting Material Rounded icon.
- Rules must match `build_outdoor_outlook` in `app.py` (and the subset in `collector/notify.py`); add the new
  Kotlin copy to "Duplicated logic to keep in sync" in `CLAUDE.md`.

## Approaches considered

- **A — the app fetches and computes (chosen).** The phone calls GIOŚ (nearest station to the home location)
  and Open-Meteo (weather + CAMS PM forecast, 12 h) and runs a Kotlin port of the dashboard's rules.
  Works without the collector; matches the plan in `android/ROADMAP.md`. Cost: a third copy of the rules.
- **B — the collector computes, the app displays** (`/api/outlook?lat&lon` in `api.py`). Logic stays in Python
  and `notify.py` could share it later. Rejected: the tab would die with the collector / Tailscale, needs
  deploys, and `notify.py` only has a 6 h subset, so a full Python version would be new code anyway.

## Decided how (by the user)

- Approach A.
- Tab second, label "Tips" + star, title "Recommendations".
- Layout B2 with a weather-dependent outside shape; no ratio badge.
- Colour scale: **IJP (Polish index, 0–6) for both** the house and the outside shape, and for the 12 h strip,
  so inside and outside are compared on one scale (the one GIOŚ uses outdoors). The class comes from PM2.5
  (`IJP_CUTOFFS["pm25"]`, already in `data/MonthlyReport.kt`); colours and names from `IJP_LEVELS`
  ("Very good" … "Hazardous"). The screen says "IJP" next to the tier name so it isn't confused with the
  Dyson tiers on Now.
- Location: set once for the flat, not the phone's live position.

## Design

### Data — `data/Outdoor.kt` (new)

- `HomeLocation` in `AppSettings`: `homeLat`, `homeLon` (default = dashboard `OUTDOOR_LAT/LON`
  52.1653, 21.0903), plus a flag/label telling whether it was set from the phone or is the default.
- `fetchOutdoorNow(lat, lon)`: port of `fetch_outdoor_warsaw` + `_fetch_gios_nearest_pm` /
  `_gios_nearest_pm_sensors` / `_gios_latest`: nearest GIOŚ station with fresh (≤ 6 h) PM2.5 (PM10 too),
  station name and distance; Open-Meteo current temperature / humidity / dew point; fallback to the
  Open-Meteo air-quality model when GIOŚ has nothing. GIOŚ times are CET all year (UTC+1).
- `fetchForecast(lat, lon)`: Open-Meteo hourly weather (`temperature_2m, relative_humidity_2m, dew_point_2m,
  precipitation_probability, precipitation, weather_code, wind_speed_10m, wind_gusts_10m`) + air-quality
  `pm2_5, pm10`, 13 hourly points from the current hour, Europe/Warsaw.
- `buildOutlook(forecast, outdoorNow, indoorPm25, pmLimit)`: line-by-line port of `build_outdoor_outlook`
  (GIOŚ calibration factor clamped 0.5–2; stormy = code ≥ 95; windy = gusts ≥ 50 km/h; wet = probability ≥ 60 %
  or precipitation ≥ 0.5 mm; best window: cleanest unblocked hour, daytime preferred (not 00–06), extended to
  neighbours within +3 µg/m³, max 3 h; verdict levels good / warn / danger vs the PM2.5 limit; all insights).
  `pmLimit` = the PM2.5 alert threshold from Settings; dew comfort = 7–12 °C (app default).
- Station list from GIOŚ changes rarely: cache it in memory for the app session.

### State — `TipsModel` (like `NowModel`)

- Created once in `DysonApp`, so data survives tab switches.
- Refresh every 30 min, on pull-to-refresh, and right after the home location changes.
- Keeps the last good result on errors and shows a small "showing last data" line (like Now).
- Indoor values come from `NowModel` (PM2.5, temperature, humidity) — no extra collector calls.

### UI — `TipsScreen.kt` (new)

- Title "Recommendations", pull-to-refresh (`RefreshBox`), skeleton while the first fetch runs (same shimmer
  style as Now / State).
- House + outside shape side by side (each ~148 dp, square), text centred in the shape's body, IJP colour
  fill with dark text (as the Now hero card; white text on the dark classes 5–6).
- Outside shape by WMO weather code (current hour):
  - 0–1 clear → `MaterialShapes.Sunny`
  - 2–3, 45, 48 cloudy / fog → `MaterialShapes.Puffy` (cloud)
  - 51–67, 80–82 rain / drizzle / showers → a rain-drop `RoundedPolygon` (built with `androidx.graphics.shapes`)
  - 71–77, 85–86 snow → `MaterialShapes.Flower`
  - 95–99 storm → `MaterialShapes.SoftBurst`
  - Shape changes animate with `Morph` and the theme's spatial spring.
- 12 h card: icon per hour (Material Rounded weather icons, not emoji), IJP-coloured PM2.5 tile per hour, outline on
  the best window, labels now / +3 / +6 / +9 / +12 h.
- Advice pills: one per insight + the airing verdict first; colours good = green, warn = amber,
  danger = red, info = sky (dashboard `OUTLOOK_COLORS`).
- If the outdoor fetch fails and nothing is cached: house still shown, outside shape greyed with "Outside data
  unavailable" and a retry hint.

### Settings — new card "Home location" (in the main list, above Advanced)

- Shows the coordinates (rounded to 3 decimals) and the nearest GIOŚ station + distance.
- Button "Use my current location" with the hint "Tap this while you're at home". Asks for
  `ACCESS_COARSE_LOCATION` only then; reads one fix via `LocationManager.getCurrentLocation`; saves it.
- "Reset to default (Warsaw)".
- Approximate location is enough to pick the GIOŚ station and the weather grid cell.

### Navigation

- `AppTab` gets `TIPS("Tips", Icons.Rounded.Star)` after `NOW`.

## Testing

- JVM parity test like `PredictionsParityTest`: feed one saved Open-Meteo forecast + GIOŚ value into the Kotlin
  `buildOutlook` and into Python `build_outdoor_outlook`; best window, verdict and insight kinds must match.
- On the phone: deny location → default used; grant → station changes; airplane mode → cached data + hint.

## Left to the builder

- Exact icons per weather code and per insight, spacing, text sizes, animation timings within the theme's
  motion scheme.
- How the rain-drop polygon is drawn, as long as it morphs with the library shapes.
- Caching details (TTL, in-memory only).
