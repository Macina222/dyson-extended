# Spikes with suspected cause (Charts) — design

Date: 2026-12-03 · ROADMAP „Etap 4a” (4b — notes from the phone — postponed by the user).

## Intent

On the phone, the user wants to see **pollution spikes together with their suspected cause**:
"PM2.5 jumped at 18:20 — probably cooking". The dashboard today draws spikes and inferred home
activities as separate lanes and never links them; this app links them.

## Goals / non-goals / anti-goals

- Goals: a "Spikes" card under the Charts stats for the selected range (6 h / 24 h / 3 d / 7 d); each
  spike shows sensor, peak value + time, duration and one suspected cause; markers on the chart; tap a
  row → chart switches to that sensor and shows the scrub bubble at the peak.
- Non-goals: adding notes from the phone (4b); showing causes in the dashboard; maintenance events
  (tank, filter, deep clean) on this list; a separate "activities" list without spikes.
- Anti-goal: sounding certain when guessing — inferred causes say "Probably …", only the user's own
  note says "You noted: …"; no match → "Unknown cause", never a made-up cause.

## Constraints

- Approach C: computed in Kotlin from the local `HistoryStore` copy; works offline (notes: last fetched list or none).
- No collector change: notes come from the existing `/api/events` (`{"t": epoch s, "type": key}`; types
  `cooking, cleaning, window, candles, refill, tank_empty, other` = `USER_EVENT_TYPES` in app.py; no note text).
- Phone locale is Polish: never parse formatted numbers back.
- Detector rules are copies of `detect_timeline_events` in app.py → add them to CLAUDE.md "Duplicated logic to keep in sync".
- UI copy English.

## Approaches (user picked A)

- **A — Kotlin in the app from local history** (picked): offline, any range instantly, fits approach C, spike detection already exists (`allEpisodes`). Cost: another copy of app.py rules.
- B — collector endpoint `/api/timeline` in stdlib api.py: no pandas → a third hand-written copy; nothing offline.

## Decided

**Spike** = a stretch where a sensor stays above the user's alert threshold (Settings → `AppSettings.thresholds`)
for ≥ 2 readings; readings > 3 min apart split it (same as `allEpisodes` in `MonthlyReport.kt`). All 5 sensors:
pm25, pm10, voc, nox, hcho (the monthly report keeps its 3). A stretch touching the newest reading is "Ongoing".

**Grouping into events (user decision, option B):** per-sensor spikes whose intervals overlap or touch
within 5 min are merged into one **event** (one row). Event start = earliest start, end = latest end,
ongoing if any member is ongoing. **Lead sensor** = member with the highest peak ÷ threshold; the event's
peak time is the lead's peak time. The cause is decided once per event (rules below use the event's
start / end / peak). Rule 3 (VOC-only) applies only when the event contains a VOC spike.

**Cause, first match wins:**
1. **User note** of type cooking / cleaning / window / candles / other with time in [spike start − 30 min, peak] → "You noted: Cooking" (labels from `USER_EVENT_TYPES`). refill / tank_empty are ignored.
2. **Inferred activity** overlapping the spike (activity interval ∩ [start − 5 min, end + 5 min] ≠ ∅), checked in this order:
   - Cooking / vapors → "Probably cooking"
   - Cleaning / dust → "Probably cleaning / dust"
   - Window opened → "Window opened — outdoor air"
3. **VOC-only burst** overlapping (same tolerance) → "Probably spray / cosmetics / chemicals".
4. Otherwise → "Unknown cause".

**Activity detectors** (port of app.py `detect_timeline_events` §2a–2d, on a 1-minute grid with gaps
up to 3 min linearly interpolated, longer gaps = missing; intervals built like `_merge_flag_intervals`:
runs of `true` minutes, merged when the gap ≤ tolerance, kept when ≥ `min_len` = 2 minutes):
- Window: `dT15 = T − T(−15 min)`, `dRH15`, `dVOC15` likewise; flag = `(dT15 ≤ −0.7 ∧ (dRH15 ≤ −3.5 ∨ dVOC15 ≤ −0.5)) ∨ dT15 ≤ −1.2`; merge gap 8.
- Baselines: `base(x)` = rolling 30-min median (min 5 values) shifted by 3 min; `rise = x − base`.
- Cleaning: `rise(PM10) ≥ 15 ∧ (PM10 − PM2.5 ≥ 10 ∨ PM10 ≥ 1.6 · max(PM2.5, 1))`; merge gap 8.
- Cooking: `rise(VOC) ≥ 1.2 ∧ rise(PM2.5) ≥ 10`; merge gap 10.
- VOC-only: `rise(VOC) ≥ 1.5 ∧ rise(PM2.5) < 5`; merge gap 6.
Values are the app-scale ones (`*_app`: VOC = voc/10 etc.), i.e. what `Reading.value(key)` returns.

**UI (Charts):** card `CardHeader(⚡ "Spikes · <range>")` + event count, below `StatsRow`. Row: one colour dot
per member sensor, members as `<label> <peak>` joined by " · " (lead first, unit only for single-sensor rows),
time `HH:mm` of the lead peak (date prefix `dd MMM` when not today), duration ("45 min" / "Ongoing"),
second line = cause icon + text (note → primary colour; "Probably" → normal; Unknown → grey). Newest first.
Empty → "No spikes in the last 24 h ✓". Markers: small dots at peak times of the shown metric's spikes on
`BigChart`. Tap a row → metric chips switch to the **lead** sensor and the chart shows a pinned bubble with
the lead's **exact** peak value and time (not the bucket mean), drawn at the bucket containing the peak.
The pin clears on: touching the chart, changing range or metric, or tapping the same row again.

**Which events (builder-check answers, my calls):** range = rolling "last N hours until now"; events that
overlap the range are listed (start may be before it); all 5 sensors; newest first; first 10 shown, the rest
behind "Show all (n)" (no inner scroll). Spike detection = the raw-reading method of `allEpisodes`
(same numbers as the monthly report), generalised to take the sensor keys (monthly keeps pm25/pm10/voc).
Notes: fetch all types from `/api/events` (existing `fetchTankNotes` keeps working) and persist the last
list in app storage, so offline after a restart "You noted" still works.
Spikes for sensors that aren't chart metrics can't occur (all 5 are in `CHART_METRICS`).

**Data:** spikes + activities computed off the UI thread when the range, thresholds or history change;
notes from `/api/events` fetched with the history sync (kept in memory; offline → no notes, causes fall
back to inferred ones).

## Left to the builder

Icons per cause, exact row typography, marker look, number formats (reuse the pollutant formats from
Reports), how much history before the range start is used to warm up baselines (≥ 30 min suggested).
