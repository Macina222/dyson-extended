# Spikes with Suspected Cause — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A "Spikes" card on Charts listing pollution events in the selected range, each with one suspected cause, plus chart markers and a pinned bubble at the event's peak.

**Architecture:** Pure Kotlin in `data/` (spike grouping, activity detectors ported from app.py, cause rules) with JUnit tests on synthetic minute series; notes fetched from `/api/events` and cached in app storage; Compose UI added to `ChartsScreen.kt`.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 Expressive, org.json, JUnit 4 (`./gradlew testDebugUnitTest`).

**Spec:** `docs/superpowers/specs/2026-12-03-spike-causes-design.md`

## Global Constraints

- **No git commits** (user: "Nic nie commituj bez mojej zgody"). Every "Checkpoint" step = run tests, leave changes uncommitted, write the ledger line.
- Spike = above `AppSettings.thresholds[key]` for ≥ 2 readings; readings > 180 s apart split it; keys `pm25, pm10, voc, nox, hcho`. Monthly report keeps `pm25, pm10, voc`.
- Grouping tolerance 5 min (300 s); lead = highest `peak / threshold`.
- Cause order: NOTE (types `cooking, cleaning, window, candles, other`, time in [start − 30 min, lead peak]) → COOKING → CLEANING → WINDOW (activity ∩ [start − 300 s, end + 300 s]) → CHEMICAL (VOC-only activity, only if the event has a VOC member) → UNKNOWN.
- Cause copy: `You noted: <label>` with labels Cooking / Cleaning / vacuuming / Window opened / Candles / incense / Other; `Probably cooking`; `Probably cleaning / dust`; `Window opened — outdoor air`; `Probably spray / cosmetics / chemicals`; `Unknown cause`.
- Detector constants exactly as in the spec (window −0.7 / −3.5 / −0.5 / −1.2 over 15 min, gap 8; cleaning rise ≥ 15 and (PM10 − PM2.5 ≥ 10 or PM10 ≥ 1.6 · max(PM2.5, 1)), gap 8; cooking VOC rise ≥ 1.2 and PM2.5 rise ≥ 10, gap 10; VOC-only VOC rise ≥ 1.5 and PM2.5 rise < 5, gap 6; min_len 2; baseline = 30-min rolling median, ≥ 5 values, shifted 3 min; interpolate gaps ≤ 3 min).
- List: newest first, 10 shown + `Show all (n)`; empty → `No spikes in the last <range label> ✓`.
- Never parse formatted numbers (Polish locale). UI copy English.

## Review Focus

1. Collector offline for an hour in the middle of the range → detectors must not invent a window/cooking activity across the gap (no interpolation over > 3 min). Test in Task 2.
2. Event starting before the range start (e.g. cooking from 17:50 in a "6 h" view starting 18:00) → listed, with its real start/duration. Test in Task 3.
3. No notes available (offline, first run) → causes fall back to inferred ones, no crash. Test in Task 3.
4. Spike still rising at the newest reading → "Ongoing", not a duration. Test in Task 1.
5. Thresholds changed in Settings → list recomputes with the new limits (UI keyed on `AppSettings.thresholds`). Checked on emulator in Task 4.

---

### Task 1: Spike events (per-sensor episodes + grouping)

**Files:**
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/data/MonthlyReport.kt` (`allEpisodes` → shared `findEpisodes`)
- Create: `android/app/src/main/java/pl/mzych/dysonextended/data/Spikes.kt`
- Test: `android/app/src/test/java/pl/mzych/dysonextended/SpikesTest.kt`

**Interfaces:**
- Produces:
  - `internal fun findEpisodes(rows: List<Reading>, thresholds: Map<String, Double>, keys: List<String>): List<Episode>` — body = today's `allEpisodes` loop, unsorted. `allEpisodes(rows, thresholds)` becomes `findEpisodes(rows, thresholds, listOf("pm25","pm10","voc")).sortedByDescending { it.peak / thresholds.getValue(it.key) }` (behaviour unchanged).
  - `val SPIKE_KEYS = listOf("pm25", "pm10", "voc", "nox", "hcho")`
  - `data class SpikeEvent(val members: List<Episode>, val lead: Episode, val start: Long, val end: Long, val ongoing: Boolean)` — members ordered lead first, then by ratio.
  - `fun groupSpikes(episodes: List<Episode>, thresholds: Map<String, Double>, toleranceS: Long = 300): List<SpikeEvent>` — sweep episodes sorted by start; an episode joins the current group when `ep.start <= groupEnd + toleranceS`; result newest first (by `start` descending).

- [ ] **Step 1: Write failing tests** (`SpikesTest`; helper `row(t, pm25=…, pm10=…, voc=…)` builds `Reading` with other fields null/false; one reading per 60 s)

```kotlin
@Test fun overlappingSpikesBecomeOneEvent()   // pm25 >15 at t=0..600, voc >4 at t=420..900 → 1 event, start 0, end 900, 2 members
@Test fun leadIsHighestRatio()                // pm25 peak 30 (limit 15 → 2.0), voc peak 10 (limit 4 → 2.5) → lead.key == "voc"
@Test fun separateWhenGapOverTolerance()      // pm25 spike ends t=600, pm10 spike starts t=1200 → 2 events, newest first (first.start == 1200)
@Test fun ongoingAtNewestReading()            // pm25 above limit in the last two readings → event.ongoing == true
@Test fun nineHundredSecondGapSplitsEpisode() // readings t=0,60 (>limit), t=300,360 (>limit) → findEpisodes gives 2 episodes
@Test fun monthlyEpisodesUnchanged()          // allEpisodes still ignores nox/hcho (call through buildMonthlyReport or make allEpisodes internal for the test)
```

- [ ] **Step 2: Run, expect FAIL** — `cd android && ./gradlew --no-daemon -q testDebugUnitTest --tests '*SpikesTest*'` → unresolved `groupSpikes` / `findEpisodes`.
- [ ] **Step 3: Implement `findEpisodes`, `SPIKE_KEYS`, `SpikeEvent`, `groupSpikes`.**
- [ ] **Step 4: Run, expect PASS**, then the whole suite (`testDebugUnitTest`) to prove the monthly report is unchanged.
- [ ] **Step 5: Checkpoint** (no commit).

### Task 2: Activity detectors (port of `detect_timeline_events` §2a–2d)

**Files:**
- Create: `android/app/src/main/java/pl/mzych/dysonextended/data/Activities.kt`
- Test: `android/app/src/test/java/pl/mzych/dysonextended/ActivitiesTest.kt`

**Interfaces:**
- Produces:
  - `enum class ActivityKind { COOKING, CLEANING, WINDOW, VOC_ONLY }`
  - `data class Activity(val kind: ActivityKind, val start: Long, val end: Long)` (epoch s, minute-aligned, inclusive)
  - `fun detectActivities(rows: List<Reading>): List<Activity>`
- Internals the implementer writes (private, names free): minute grid = per-minute mean of `temp_c, humidity_pct, pm25, pm10, voc`; linear interpolation only across ≤ 3 missing minutes (longer → null); `shiftedDelta(x, 15)`; `baseline(x)` = median of grid values in (t − 30 min, t] with ≥ 5 non-null, then taken from 3 minutes earlier; flags with null → false; `mergeIntervals(flags, minLen = 2, gapMin)` = runs of true, merged when the gap between runs ≤ gapMin minutes, kept when the merged run spans ≥ 2 minutes (as `_merge_flag_intervals`).

- [ ] **Step 1: Write failing tests** — synthetic rows, one per minute, 90 min of calm baseline (temp 22, RH 45, PM2.5 5, PM10 8, VOC 1.0) then the episode:

```kotlin
@Test fun cooking()        // 12 min of VOC 3.0 + PM2.5 25 → exactly one COOKING covering those minutes (±1 min); no VOC_ONLY
@Test fun vocOnly()        // 10 min of VOC 3.0, PM2.5 stays 5 → one VOC_ONLY; no COOKING
@Test fun cleaning()       // 10 min of PM10 40, PM2.5 6 → one CLEANING
@Test fun window()         // temp 22 → 20.5 linearly over 10 min, RH 45 → 40 → one WINDOW
@Test fun calmGivesNothing()          // 3 h flat → empty list
@Test fun longGapInventsNothing()     // calm, 60-min hole, then calm at temp 20.5 (lower) → no WINDOW (Review Focus 1)
@Test fun shortRunsMergeWithinGap()   // two 3-min VOC-only bursts 4 min apart → one VOC_ONLY (gap 6)
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew --no-daemon -q testDebugUnitTest --tests '*ActivitiesTest*'`.
- [ ] **Step 3: Implement `detectActivities`.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Checkpoint** (no commit).

### Task 3: Causes, notes, and the one entry point

**Files:**
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/data/Spikes.kt`
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/data/DysonApi.kt` (`fetchUserNotes`)
- Create: `android/app/src/main/java/pl/mzych/dysonextended/data/NotesStore.kt`
- Test: `android/app/src/test/java/pl/mzych/dysonextended/SpikesTest.kt`

**Interfaces:**
- Consumes: Task 1 (`SpikeEvent`, `groupSpikes`, `findEpisodes`, `SPIKE_KEYS`), Task 2 (`Activity`, `detectActivities`).
- Produces:
  - `data class UserNote(val t: Long, val type: String)`
  - `enum class CauseKind { NOTE, COOKING, CLEANING, WINDOW, CHEMICAL, UNKNOWN }`
  - `data class SpikeCause(val kind: CauseKind, val noteType: String? = null) { val text: String }` — copy from Global Constraints.
  - `fun assignCause(e: SpikeEvent, activities: List<Activity>, notes: List<UserNote>): SpikeCause`
  - `data class CausedSpike(val event: SpikeEvent, val cause: SpikeCause)`
  - `fun spikeTimeline(rows: List<Reading>, thresholds: Map<String, Double>, notes: List<UserNote>, fromT: Long): List<CausedSpike>` — rows include warm-up before `fromT` (caller passes ≥ 2 h extra); keeps events with `end >= fromT`; newest first.
  - `suspend fun fetchUserNotes(): List<UserNote>` (DysonApi.kt, all types, sorted by t).
  - `object NotesStore { suspend fun refresh(context: Context): List<UserNote>; suspend fun cached(context: Context): List<UserNote> }` — `refresh` fetches and writes `filesDir/user_notes.json` (JSON array of `{t, type}`), on failure returns `cached`; `cached` reads the file, missing/corrupt → empty.

- [ ] **Step 1: Write failing tests** (in `SpikesTest`, events built directly from `Episode`s):

```kotlin
@Test fun noteBeatsActivity()        // note "cooking" 20 min before start + COOKING overlap → NOTE, text "You noted: Cooking"
@Test fun noteAfterPeakIgnored()     // note 5 min after lead peak → falls through to COOKING, "Probably cooking"
@Test fun refillNoteIgnored()        // note "refill" in window → UNKNOWN when no activity
@Test fun cookingBeforeCleaning()    // both overlap → COOKING
@Test fun activityWithinTolerance()  // CLEANING ends 4 min before event start → CLEANING; 6 min before → UNKNOWN
@Test fun chemicalNeedsVocMember()   // VOC_ONLY overlap, event only pm25 → UNKNOWN; event with voc member → CHEMICAL
@Test fun noNotesFallsBack()         // notes = emptyList(), COOKING overlap → COOKING (Review Focus 3)
@Test fun timelineKeepsEventStartingBeforeRange() // rows spike t=−600..+600 around fromT=0 → 1 event, start == −600 (Review Focus 2)
```

- [ ] **Step 2: Run, expect FAIL** (`--tests '*SpikesTest*'`).
- [ ] **Step 3: Implement `assignCause`, `SpikeCause.text`, `spikeTimeline`, `fetchUserNotes`, `NotesStore`.** `fetchTankNotes` stays as is.
- [ ] **Step 4: Run all unit tests, expect PASS.**
- [ ] **Step 5: Checkpoint** (no commit).

### Task 4: Spikes card, markers, pinned bubble; docs

**Files:**
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/ChartsScreen.kt`
- Modify: `CLAUDE.md` ("Duplicated logic to keep in sync": activity detectors in `data/Activities.kt` ↔ `detect_timeline_events` §2 in app.py)
- Modify: `android/ROADMAP.md` (Etap 4 → 4a ✅ with date and decisions; 4b postponed)

**Interfaces:**
- Consumes: Task 3 (`spikeTimeline`, `CausedSpike`, `CauseKind`, `NotesStore`), `pollutantIcon`, `POLLUTANT_LABELS`, `hexColor`, `CardHeader`.
- Produces (all in ChartsScreen.kt):
  - State in `ChartsScreen`: `notes` (load `NotesStore.cached` at start, `NotesStore.refresh` inside `syncNow`), `timeline` computed with `produceState`/`LaunchedEffect` on `Dispatchers.Default` keyed on `(readings, range, AppSettings.thresholds, notes)` from `readings.filter { it.t > start - 2 * 3600 }`; `pinned: Episode?` (`rememberSaveable` not required) cleared when range or metric changes.
  - `BigChart(..., markers: List<Long>, pinned: Pair<Long, Double>?, onTouch: () -> Unit)` — markers = peak times of the shown metric's members (small filled circle on the line at the bucket of that time); `pinned` draws the same bubble as scrubbing at the bucket containing `t`, with the exact value and `HH:mm`; any touch calls `onTouch` (caller clears the pin).
  - `@Composable private fun SpikesCard(items: List<CausedSpike>, rangeLabel: String, onSelect: (CausedSpike) -> Unit)` — header `CardHeader(Icons.Rounded.Bolt, "Spikes · $rangeLabel")` + count; rows per spec (dots in sensor colour from `CHART_METRICS`/tier colours — builder's choice, member list lead first, unit only when single member, `HH:mm` or `dd MMM HH:mm` when not today, duration via `fmtMinutes(durationMin)` or `Ongoing`, cause line with icon: NOTE `EditNote` primary, COOKING `Restaurant`, CLEANING `CleaningServices`, WINDOW `Window`, CHEMICAL `Sanitizer` (or `Science`), UNKNOWN `HelpOutline` grey); first 10 + `TextButton("Show all (n)")`; empty text from Global Constraints.
  - Row tap: `metricKey = lead.key`, `pinned = lead`; same row again → `pinned = null`.

- [ ] **Step 1: Implement the card, BigChart parameters and wiring; update CLAUDE.md and ROADMAP.**
- [ ] **Step 2: Build + tests** — `./gradlew --no-daemon -q assembleDebug testDebugUnitTest` → success.
- [ ] **Step 3: Emulator check** (`emulator-5554` only — never the user's phone): Charts 24 h shows the card with real events and causes; 7 d shows "Show all (n)" when > 10; tapping a row switches the chip to the lead sensor and pins the bubble at the peak; touching the chart / tapping the row again clears it; changing the PM2.5 threshold in Settings changes the list (Review Focus 5); airplane mode on the emulator + app restart still shows "You noted" causes if any note exists.
- [ ] **Step 4: Checkpoint** (no commit) — report the uncommitted file list to the user and ask whether to commit.
