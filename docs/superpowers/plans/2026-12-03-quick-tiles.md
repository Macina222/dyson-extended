# Quick Tiles Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A user-chosen row of up to 3 Quick Tiles under the Air quality card on Now, edited on one full-page editor reachable from a ✎ on Now and from Settings → General.

**Architecture:** Pure Kotlin in `data/QuickTiles.kt` (tile ids, selection rules, tile content from already-loaded data) — unit tested. Compose UI in `QuickTilesUi.kt` (Now section + editor page). `DysonApp` in `MainActivity.kt` gets a second overlay (the editor) next to Settings, with the same predictive back.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 Expressive 1.5.0, SharedPreferences (`AppSettings`), JUnit 4 unit tests (`./gradlew testDebugUnitTest`).

**Spec:** `docs/superpowers/specs/2026-12-03-quick-tiles-design.md`

## Global Constraints

- Max **3** tiles; tiles share the row width equally (1 = full width, 2 = halves, 3 = thirds).
- Default: **no tiles**, section **visible**. "Reset to defaults" restores exactly that.
- Empty state copy: `Press ✎ to customize your Quick Tiles` (render ✎ as the `Icons.Rounded.Edit` icon inline or the character — builder's choice); dashed outline card; tapping it opens the editor.
- Settings → General: switch `Show Quick Tiles on Now` + button `Edit Quick Tiles`. Switch off → the whole Now section (title, ✎, tiles/placeholder) is gone.
- Editor: full page over the tabs (and over Settings when opened from there), back gesture shrinks it like Settings (`Modifier.predictiveBack`), back returns to wherever it was opened from.
- Tapping a tile only switches tab (no scrolling to a card): see the `target` table in Task 2.
- UI copy in English. Never parse `String.format` output back to numbers (Polish locale → decimal comma).
- Missing data on a tile → value `—`, never alert colour.

## Review Focus

1. Saved prefs contain an unknown id (tile renamed/removed in a later version) → it is skipped, the others load. Test in Task 1.
2. Tiles chosen but data not loaded yet (no `/api/now`, no forecast, history not synced) → every tile shows `—`, no crash. Test in Task 2.
3. Already 3 selected and user flips a 4th → nothing changes (switch disabled in UI, `toggle` refuses in data). Test in Task 1.
4. Editor opened from Settings, back gesture → lands on Settings, not on the tabs; opened from Now → back to Now. Checked on emulator in Task 3.
5. Water tank empty while the prediction still says hours left → tile shows `Empty` in alert colour (device code wins over prediction). Test in Task 2.

---

### Task 1: Tile ids, selection rules, persistence

**Files:**
- Create: `android/app/src/main/java/pl/mzych/dysonextended/data/QuickTiles.kt`
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/data/AppSettings.kt` (new state, init, updaters, `resetToDefaults`)
- Test: `android/app/src/test/java/pl/mzych/dysonextended/QuickTilesTest.kt`

**Interfaces:**
- Produces:
  - `enum class QuickTile(val id: String, val label: String)` with entries, in this order (= order in the editor's "Available" list): `WATER("water","Water tank")`, `FILTER("filter","Filter")`, `DEEP_CLEAN("deep_clean","Deep clean")`, `OUTSIDE("outside","Outside")`, `AIRING("airing","Airing window")`, `TODAY("today","Good today")`, `ABOVE("above","Above limits today")`, `FAN("fan","Fan")`, `HUMIDIFIER("humidifier","Humidifier")`, `BATTERY("battery","Collector battery")`. Icon lives in the UI file (Task 3), not here, to keep this file Compose-free.
  - `const val MAX_QUICK_TILES = 3`
  - `fun parseQuickTiles(s: String?): List<QuickTile>` — comma-separated ids; unknown ids and duplicates dropped; at most 3; null/blank → empty.
  - `fun List<QuickTile>.serialize(): String`
  - `fun List<QuickTile>.toggle(tile: QuickTile): List<QuickTile>` — present → removed; absent and size < 3 → appended; absent and size == 3 → unchanged.
  - `fun List<QuickTile>.move(tile: QuickTile, delta: Int): List<QuickTile>` — swap with neighbour (−1 up, +1 down); at an edge or not present → unchanged.
  - `AppSettings.quickTiles: List<QuickTile>` (pref `quick_tiles`, default empty), `AppSettings.quickTilesVisible: Boolean` (pref `quick_tiles_visible`, default true), `AppSettings.updateQuickTiles(list: List<QuickTile>)`, `AppSettings.updateQuickTilesVisible(visible: Boolean)`. Both cleared in `resetToDefaults()`.

- [ ] **Step 1: Write the failing tests** (`QuickTilesTest`)

```kotlin
@Test fun parse_skipsUnknownAndDuplicates() =
    assertEquals(listOf(QuickTile.WATER, QuickTile.FILTER), parseQuickTiles("water,ghost,water,filter"))
@Test fun parse_blankIsEmpty() { assertEquals(emptyList<QuickTile>(), parseQuickTiles(null)); assertEquals(emptyList<QuickTile>(), parseQuickTiles("")) }
@Test fun parse_capsAtThree() = assertEquals(3, parseQuickTiles("water,filter,fan,battery").size)
@Test fun roundTrip() { val l = listOf(QuickTile.OUTSIDE, QuickTile.WATER); assertEquals(l, parseQuickTiles(l.serialize())) }
@Test fun toggle_addsRemovesAndRefusesFourth() {
    val three = listOf(QuickTile.WATER, QuickTile.FILTER, QuickTile.FAN)
    assertEquals(three, three.toggle(QuickTile.BATTERY))
    assertEquals(listOf(QuickTile.WATER, QuickTile.FAN), three.toggle(QuickTile.FILTER))
    assertEquals(listOf(QuickTile.WATER, QuickTile.OUTSIDE), listOf(QuickTile.WATER).toggle(QuickTile.OUTSIDE))
}
@Test fun move_swapsAndStopsAtEdges() {
    val l = listOf(QuickTile.WATER, QuickTile.FILTER, QuickTile.FAN)
    assertEquals(listOf(QuickTile.FILTER, QuickTile.WATER, QuickTile.FAN), l.move(QuickTile.FILTER, -1))
    assertEquals(l, l.move(QuickTile.WATER, -1))
    assertEquals(l, l.move(QuickTile.FAN, +1))
    assertEquals(l, l.move(QuickTile.BATTERY, +1))
}
```

- [ ] **Step 2: Run, expect FAIL (unresolved references)** — `cd android && ./gradlew --no-daemon -q testDebugUnitTest --tests '*QuickTilesTest*'`
- [ ] **Step 3: Implement `data/QuickTiles.kt` and the `AppSettings` additions** (follow the existing pattern: `mutableStateOf` + `private set`, `prefs.edit { ... }` in the updater).
- [ ] **Step 4: Run the tests, expect PASS** (same command).
- [ ] **Step 5: Commit** — `git add` the three files; `git commit -m "Quick tiles: ids, selection rules, settings"`

### Task 2: What each tile shows

**Files:**
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/data/QuickTiles.kt`
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/NowScreen.kt` (`NowModel.today`)
- Test: `android/app/src/test/java/pl/mzych/dysonextended/QuickTilesTest.kt`

**Interfaces:**
- Consumes: `QuickTile` (Task 1); `NowData`/`DeviceState` (`data/DysonApi.kt`), `Maintenance`/`MaintenanceInfo` (`data/Predictions.kt`), `OutdoorNow`/`Outlook`/`AiringWindow` (`data/Outlook.kt`), `DayStats` (`data/DailyReport.kt`), `ijpClassPm25` + `IJP_LEVELS` (`data/MonthlyReport.kt`), `POLLUTANT_LABELS`.
- Produces:
  - `enum class TileTarget { STATE, OUTSIDE, REPORTS, SETTINGS }`
  - `data class TileInputs(val now: NowData?, val maintenance: Maintenance?, val outdoor: OutdoorNow?, val outlook: Outlook?, val today: DayStats?)`
  - `data class TileContent(val value: String, val caption: String, val alert: Boolean, val colorHex: String?, val target: TileTarget)` — `colorHex` only for OUTSIDE (IJP colour of outdoor PM2.5), else null.
  - `fun tileContent(tile: QuickTile, inp: TileInputs): TileContent`
  - `NowModel.today: DayStats?` — set after each history sync: `buildDailyReport(rows, LocalDate.now(REPORT_ZONE), AppSettings.thresholds).current` on `Dispatchers.Default`, next to `predictMaintenance`.

Rules (value / caption / alert / target); any needed input null → value `—`, alert false:

| Tile | value | caption | alert | target |
|---|---|---|---|---|
| WATER | `Empty` if `device.waterAlertCode == "TNKE"` or `waterTankOk == false`, else `maintenance.water.ringMain` | `Water tank` | the Empty case | STATE |
| FILTER | `"%.0f %%"` of `now.filterPct` | `Filter` | `< 10` | STATE |
| DEEP_CLEAN | `Cleaning` if `deepCleanActive`; `Due` if `deepCleanHoursLeft <= 0`; else `maintenance.deepClean.ringMain` | `Deep clean` | the Due case | STATE |
| OUTSIDE | `"%.0f"` outdoor PM2.5, plus `" · %.0f °C"` when tempC known | `Outside PM2.5` | false | OUTSIDE |
| AIRING | `outlook.best.whenText`; outlook present but `best == null` → `Not today` | `Airing window` | false | OUTSIDE |
| TODAY | `"%.0f %%"` of `today.goodPct` (only if `today.hasData`) | `Good today` | false | REPORTS |
| ABOVE | worst single pollutant's `minutesAbove` formatted like `fmtMinutes` (`1 h 46 min` / `12 min`); none ≥ 1 → `0 min` | `Above limit · PM2.5` (worst's label) / `Under limits today` | false | REPORTS |
| FAN | `AUTO` if `device.autoMode == "ON"` else `fanSpeed`; append ` · Night` when `nightMode` | `Fan` | false | STATE |
| HUMIDIFIER | `Off` / `Misting` (mistActive) / `On · %.0f %%` (targetHumidityPct) | `Humidifier` | false | STATE |
| BATTERY | `"%d %%"`, + ` ⚡` when plugged | `Collector battery` | `< 20` | SETTINGS |

ABOVE takes the worst pollutant rather than a sum because pollutants overlap in time (a sum would count the same minutes twice). Move `fmtMinutes` from `ReportsScreen.kt` to `data/DailyReport.kt` as `internal fun fmtMinutes` and use it from both places.

- [ ] **Step 1: Write the failing tests** — build `NowData`/`DeviceState` fixtures with a small helper in the test file. Assertions:

```kotlin
@Test fun allTilesWithoutData_showDash() = QuickTile.entries.forEach {
    val c = tileContent(it, TileInputs(null, null, null, null, null)); assertEquals("—", c.value); assertFalse(c.alert)
}
@Test fun water_deviceEmptyBeatsPrediction() {  // maintenance.water.ringMain = "6 h", device TNKE
    val c = tileContent(QuickTile.WATER, inputsWith(waterCode = "TNKE", waterRing = "6 h")); assertEquals("Empty", c.value); assertTrue(c.alert)
}
@Test fun filter_alertBelowTen() { assertTrue(tileContent(QuickTile.FILTER, inputsWith(filterPct = 9.0)).alert); assertFalse(tileContent(QuickTile.FILTER, inputsWith(filterPct = 10.0)).alert) }
@Test fun battery_alertBelowTwenty() { assertTrue(tileContent(QuickTile.BATTERY, inputsWith(battery = 19)).alert) }
@Test fun above_worstPollutant() {  // minutesAbove pm25=106, voc=12
    val c = tileContent(QuickTile.ABOVE, inputsWith(minutesAbove = mapOf("pm25" to 106.0, "voc" to 12.0)))
    assertEquals("1 h 46 min", c.value); assertEquals("Above limit · PM2.5", c.caption)
}
@Test fun airing_noWindowIsNotToday() { assertEquals("Not today", tileContent(QuickTile.AIRING, inputsWith(outlookBest = null)).value) }
@Test fun targets() { assertEquals(TileTarget.SETTINGS, tileContent(QuickTile.BATTERY, TileInputs(null, null, null, null, null)).target) }
```

- [ ] **Step 2: Run, expect FAIL** (same command as Task 1).
- [ ] **Step 3: Implement `tileContent`, move `fmtMinutes`, add `NowModel.today`.**
- [ ] **Step 4: Run all unit tests, expect PASS** — `./gradlew --no-daemon -q testDebugUnitTest`
- [ ] **Step 5: Commit** — `git commit -m "Quick tiles: tile content rules"`

### Task 3: Editor page + Settings entry + overlay wiring

**Files:**
- Create: `android/app/src/main/java/pl/mzych/dysonextended/QuickTilesUi.kt` (editor + shared tile composable)
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/MainActivity.kt` (`DysonApp`)
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/SettingsScreen.kt` (`GeneralSection`, `SettingsScreen` signature)

**Interfaces:**
- Consumes: Task 1 (`AppSettings.quickTiles`, `toggle`, `move`, `MAX_QUICK_TILES`), Task 2 (`tileContent`, `TileInputs`, `NowModel.today`).
- Produces:
  - `internal fun quickTileIcon(tile: QuickTile): ImageVector` (Rounded icons: WaterDrop, FilterAlt, CleaningServices, Cloud, Window, Verified, Timer, Air (fan), Humidity/Water, BatteryChargingFull — builder may swap for closer ones).
  - `@Composable internal fun QuickTileCard(tile: QuickTile, content: TileContent, onClick: (() -> Unit)?, modifier: Modifier)` — icon + big value + caption; alert → `errorContainer` colours; OUTSIDE tints the icon with `colorHex`.
  - `@Composable fun QuickTilesEditor(inputs: TileInputs, onBack: () -> Unit, modifier: Modifier = Modifier)` — back arrow + `ScreenTitle("Quick tiles")` + `"n of 3"`; live preview row of `QuickTileCard` (not clickable; empty → the placeholder text); "Selected" list (↑/↓ `IconButton`s disabled at edges, `Switch` on); "Available" list (`Switch` off, disabled when 3 selected). Rows use `SettingsCard`-like surfaces; scrollable.
  - `@Composable internal fun rememberTileInputs(now: NowModel, tips: TipsModel): TileInputs` — builds the outlook exactly as `TipsScreen` does (`upcomingHours` + `buildOutlook(fc, outdoor, indoorPm, 7.0..12.0, limit)`), remembered on the same keys.
  - `SettingsScreen(nowModel, onBack, onEditQuickTiles: () -> Unit, modifier)`; `GeneralSection(onEditQuickTiles)` adds, after "Default chart range": title `Quick tiles`, a row with `Show Quick Tiles on Now` + `Switch`, and `OutlinedButton("Edit Quick Tiles")`.
  - In `DysonApp`: `var tilesEditorOpen by rememberSaveable`, `tilesBack` `BackPreview`, an `AnimatedVisibility` overlay drawn **after** Settings (so it sits on top) with the same enter/exit as Settings; its `PredictiveBackHandler` is declared after Settings' handler (later handler wins) and enabled when `tilesEditorOpen`. Settings' handler stays as is — when the editor closes, Settings (if open) is still underneath.

- [ ] **Step 1: Implement the UI and wiring above.**
- [ ] **Step 2: Build** — `cd android && ./gradlew --no-daemon -q assembleDebug` → BUILD SUCCESSFUL, no new warnings about unused params.
- [ ] **Step 3: Verify on the emulator** (`emulator -avd Pixel_8 -no-window`, `ANDROID_SERIAL=emulator-5554`, install, screenshots via `adb exec-out screencap -p`): Settings → General shows the switch and button; editor opens; selecting 3 disables the rest; ↑/↓ reorder the preview; back from editor returns to Settings; values survive an app restart (`adb shell am force-stop` + relaunch).
- [ ] **Step 4: Commit** — `git commit -m "Quick tiles: editor page and Settings entry"`

### Task 4: Now section + navigation + docs

**Files:**
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/NowScreen.kt` (`NowScreen`, `NowContent`)
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/QuickTilesUi.kt` (`QuickTilesSection`)
- Modify: `android/app/src/main/java/pl/mzych/dysonextended/MainActivity.kt` (`MainTabs`)
- Modify: `android/ROADMAP.md` (Etap 3¾ ✅ with date and the decisions: pencil + Settings button, default none, hide switch, arrows not drag)

**Interfaces:**
- Consumes: Task 3 (`QuickTileCard`, `rememberTileInputs`, editor-open callback), `PagerState.slideTo` in `MainActivity.kt`.
- Produces:
  - `@Composable fun QuickTilesSection(inputs: TileInputs, onEdit: () -> Unit, onOpen: (TileTarget) -> Unit)` — header row `SectionTitle("Quick tiles")` + `IconButton(Icons.Rounded.Edit)`; tiles in a `Row` with `Modifier.weight(1f)` each and `Arrangement.spacedBy(10.dp)`, equal heights (`IntrinsicSize.Min` + `fillMaxHeight`); empty → dashed outline card (`drawBehind` with `PathEffect.dashPathEffect`) with the placeholder text, clickable → `onEdit`. Renders nothing when `!AppSettings.quickTilesVisible`.
  - `NowScreen(model, tiles: TileInputs, onEditTiles: () -> Unit, onOpenTile: (TileTarget) -> Unit, modifier)`; section placed right after `AirQualityCard`. While `data == null` tiles render with `—` (no separate shimmer).
  - `MainTabs` gets `onEditTiles`; maps `TileTarget.STATE/OUTSIDE/REPORTS` → `pager.slideTo(AppTab.X.ordinal, …)`, `SETTINGS` → `onOpenSettings()`.

- [ ] **Step 1: Implement the section, wire it into Now and MainTabs.**
- [ ] **Step 2: Build + all unit tests** — `./gradlew --no-daemon -q assembleDebug testDebugUnitTest` → success.
- [ ] **Step 3: Verify on the emulator**: fresh install → Now shows the dashed placeholder; ✎ and the placeholder open the editor, back returns to Now; pick Water tank · Outside · Filter → three equal tiles; tap each → right tab (Outside, State); Battery tile → Settings opens; Settings switch off → section gone, on → back.
- [ ] **Step 4: Update `android/ROADMAP.md`** (Etap 3¾ marked ✅ with today's date and the decisions above; "Co już jest" Now row mentions Quick tiles).
- [ ] **Step 5: Commit** — `git commit -m "Quick tiles on Now"`
