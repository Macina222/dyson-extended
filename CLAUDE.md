# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

**Noxo AirLog** (formerly Dyson Extended; Android package `pl.mzych.noxoairlog`, GitHub repo `noxo-airlog`): an Android app for a Dyson PH2 purifier (Purifier Humidify+Cool Formaldehyde). Never use "Dyson" in the product name; descriptions may say it works with Dyson purifiers. The parts run on different machines and share no code:

- **Collector** (`collector/`): runs under Termux on an always-on Android phone (SSH alias `xperia-collector`, Tailscale host `xperia-5-iii`). It talks to the purifier over local MQTT and appends one row per minute to `env.csv`.
- **Android app** (`android/`): the product. Reads the collector API over Tailscale.
- **Legacy dashboard** (`legacy/app.py`, `legacy/diagnose.py`): the old single-file Streamlit app, **not maintained** (user decision, 4 Dec 2026). Don't add features to it and don't mirror Android changes into it. It reads `~/Dyson/env.csv`, which Syncthing copies over from the phone's `~/storage/shared/DysonData/env.csv`.

There is no linter config or packaging. Dependencies are installed by hand (see below). Tests: `python -m unittest discover collector` (collector paging, CSV tail reads, notify quiet hours / failed sends) and the Android unit tests under `android/app/src/test`.

## Commands

```bash
# Legacy dashboard (desktop); the venv lives at .venv/
pip install streamlit pandas numpy plotly
cd legacy && streamlit run app.py    # legacy, unmaintained; serves on :8501; theme from legacy/.streamlit/

# Try it with the sample data
mkdir -p ~/Dyson && cp data/env.csv ~/Dyson/env.csv

# Pipeline health check (Tailscale, collector API :8000, Termux SSH :8022, Syncthing CSV freshness, Streamlit :8501)
python legacy/diagnose.py [--peer HOST] [--ssh-user u0_a27] [--json]

# Deploy the collector: scp logger.py, api.py, notify.py, setup.py, start.sh to the phone's ~/, then run ~/start.sh there
./deploy.sh
```

`collector/setup.py` is the one-time purifier setup (Dyson account login with an e-mailed code via `libdyson_rest`, pick the purifier, its IP, local MQTT check under its own client ID) and writes `~/.dyson_local.json`, which `logger.py` reads; `logger.py` exits with a hint when that file is missing. `--ip` changes only the IP, `--check` only tests, `--notify` (also offered after the first setup) picks a random ntfy topic (`noxo-airlog-…`), merges it into `~/notify_config.json` (keeps the dashboard's other keys) and sends a test push. The Dyson password/token is never stored.

Off the phone (Raspberry Pi, Linux/Windows/macOS computer) the collector runs via `collector/run.py`: a stdlib supervisor that keeps `logger.py`, `api.py` and `notify.py` going (restart delays 10/10/30 s, logs in `<data dir>/logs`), and `--install` / `--uninstall` set up autostart (systemd user unit, Windows Task Scheduler, launchd; `--dry-run` prints the steps). The data folder is `$DYSON_DATA_DIR` (set by `run.py --data-dir`, default `~/DysonData`); `logger.py` falls back to `~/storage/shared/DysonData` when `~/storage/shared` exists (Termux), and `api.py`'s `CANDIDATES` list both. On non-Termux devices `read_battery` reads a Linux laptop battery from sysfs or reports "no battery on this collector".

`deploy.sh` copies `logger.py`, `api.py`, `notify.py`, `setup.py` and `start.sh` to the phone, then runs `~/start.sh` there (which restarts all three loops). On the phone, `~/.termux/boot/start-dyson.sh` runs `start.sh` at boot. The old `dyson.sh` boot script was disabled (renamed `.disabled`) because it started a second `logger.py`: two MQTT clients with the same ID keep kicking each other off the purifier.

Optional: `OPENROUTER_API_KEY` (and `OPENROUTER_BASE_URL`) turn on the AI Briefing feature. The key can also be entered in the UI.

## Releases

The About screen's "Check for updates" (`android/.../data/Updates.kt`) reads GitHub's `releases/latest` and compares its tag with `versionName`. So every GitHub Release tag must be `v` + `versionName` from `android/app/build.gradle.kts` (e.g. `v1.1`), published as a full release (not draft/pre-release, which `latest` skips), and `versionCode` goes up by 1 each release.

## Data contract: `env.csv`

`collector/logger.py` defines the schema in `COLS`: `timestamp_utc`, `temp_c`, `humidity_pct`, smoothed `pm25`/`pm10`, `pm25_raw`/`pm10_raw`, `voc`, `nox`, `hcho`, `hcho_raw`, followed by the device-state keys in `STATE_KEYS` (`fpwr fnsp auto hume humt hflr haut rect msta wacd cltr nmod wath cdrr clcr fdir oson osal osau ancp oscs faults`), stored as raw Dyson MQTT strings. This PH04 reports the deep-clean stage as `clcr` (older code used `clsc`; `load_data` and `api.parse_row` alias it). `fdir` ON = front/cooling jet, OFF = back/diffused; `ancp` is the oscillation preset (`0045`/`0090`/`0180`/`0350`/`CUST`/`BRZE` = Breeze). The logger also dumps the full latest product-state to `~/dyson_state.json` on the phone for discovering further keys.

**Faults / water tank.** This model never sets `wacd` (always `NONE`). Warnings arrive as `CURRENT-FAULTS` on the separate `status/faults` topic (the purifier's broker rejects wildcard subscriptions, so `logger.py` subscribes to `status/current` and `status/faults` explicitly and sends `REQUEST-CURRENT-FAULTS` every minute). `faults` holds the non-OK entries, `;`-joined (e.g. `tnke=FAIL;ui02=FAIL`); `ui02=FAIL` seems permanent and harmless. Product warnings: `tnke` tank empty, `tnkp` tank present, `fltr` filter, `cldu` clean due. `app.load_data` and `api.effective_wacd` fold `tnke`/`tnkp` into `wacd` as `TNKE`/`TNKP`, so every `wacd != NONE` consumer works unchanged. The full latest payload is in `~/dyson_faults.json` and the message types seen are in `~/dyson_msgtypes.json`.

- When you add a column, append it to `STATE_KEYS`/`COLS`. `migrate_csv_header()` rewrites an existing CSV's header on startup. Older rows, including the sample `data/env.csv`, can lack the newer columns, so consumers must accept missing columns.
- The "app" values, meaning the numbers shown in the MyDyson app, are derived from raw fields with the same scaling in **both** consumers:
  - `pm25_app = pm25_raw`
  - `pm10_app = pm10_raw`
  - `voc_app = voc / 10`
  - `nox_app = nox / 10`
  - `hcho_app = hcho_raw / 1000` (mg/m³)

  The dashboard and the API use these `*_app` values everywhere. The unscaled `pm25`/`pm10`/`hcho` columns are the device's internal smoothed values.
- Timestamps are stored in UTC and displayed in the local time zone (the phone's in the app, the collector's in `api.py`/`notify.py`).

## Duplicated logic to keep in sync

`legacy/app.py` is no longer kept in sync: the items below that name app.py now describe where a port came from (the parity fixtures were generated from it). The collector ↔ Android pairs still must stay in sync.

`collector/api.py` is deliberately stdlib-only (it runs on Termux with no pandas) and has its own copies of logic that also lives in `app.py`. If you change one side, update the other:

- The tier names and colors (`TIERS`) and the per-pollutant cutoffs (`CUTOFFS` in api.py, `DYSON_CUTOFFS` in app.py) — also `DYSON_CUTOFFS` in `android/.../data/Severity.kt` (the Now card's severity chart, port of `severity_score`)
- The raw→app scaling described above
- The idle deep-clean codes (`IDLE_CLSC` in api.py, `IDLE_CLSC_CODES` in app.py)
- The forecast rules: `notify.py` (`STORM_CODE`, `GUST_KMH`, `WET_PROB`, `AIRING_HOURS`, GIOŚ calibration clamp 0.5–2) mirrors `build_outdoor_outlook` / `OUTLOOK_*` in app.py
- The notification rule keys: `NOTIFY_RULES` + `notify_*` settings in app.py ↔ `DEFAULT_CONFIG["enabled"]` in notify.py
- The maintenance predictions: `predict_filter_life` / `predict_water_tank` / `predict_deep_clean` in app.py ↔ `android/.../data/Predictions.kt` (line-by-line port, run on the app's local history; it drops duplicate timestamps like `load_data`). `PredictionsParityTest` prints the Kotlin results for an exported rows file (`ROWS_FILE`, optional `NOTES_FILE`) to compare with the dashboard
- The home-activity detectors (window opened, cleaning / dust, cooking, VOC-only burst): `detect_timeline_events` §2a–2d / `_merge_flag_intervals` in app.py ↔ `android/.../data/Activities.kt` (constants copied one to one). The Android Charts tab uses them to give each spike a suspected cause (`data/Spikes.kt`; the dashboard shows no causes). Spike detection there = `findEpisodes` in `data/MonthlyReport.kt` over all 5 sensors
- The supported models: `SUPPORTED` in `collector/setup.py` (by MQTT product type, e.g. `358K`) ↔ `SUPPORTED_PURIFIERS` in `data/Onboarding.kt` ↔ the table in `docs/collector-setup.md`. `setup.py --report` (also offered after setting up an unsupported model) writes a redacted `~/dyson_report.json` and prints a link to the `.github/ISSUE_TEMPLATE/new_purifier.yml` form
- The collector setup guide: `android/.../data/Onboarding.kt` (steps, commands, `GUIDE_ANCHORS`) ↔ `docs/collector-setup.md` (same steps; `OnboardingTest` checks every anchor is a `##` heading) ↔ the actual commands of `collector/setup.py`, `run.py`, `start.sh`
- The demo mode data: `android/app/src/main/assets/demo/` (read by `data/Demo.kt`) is made by `tools/make_demo_data.py` (run with `.venv/bin/python`, from `~/Dyson/env.csv`) through `api.py`'s own `build_rows_payload` / `build_now_payload` / `build_history_payload`. Re-run it after changing those payloads, `SYNC_COLUMNS` or `HistoryStore`'s CSV format; `DemoTest` checks the assets parse
- The outdoor outlook (Android Outside tab, `TipsScreen.kt`): `build_outdoor_outlook` / `OUTLOOK_*` / `WMO_LABELS` in app.py ↔ `android/.../data/Outlook.kt` (line-by-line port; `notify.py` has a subset). `OutlookParityTest` checks the texts against fixtures generated from app.py by `android/app/src/test/resources/outlook/make_fixtures.py` — re-run it after changing the rules. GIOŚ/Open-Meteo fetching is ported in `data/Outdoor.kt` (GIOŚ responses repeat `@context`; `giosRows` renames those keys first). `IJP_CUTOFFS` ↔ `data/MonthlyReport.kt` (`ijpClassPm25`, used for the Outside tab colours)

api.py serves `/api/now`, `/api/history`, and a mobile HTML status page at `/`. It looks for `env.csv` in the paths listed in `CANDIDATES`. `/api/now` also carries `collector` (phone battery via Termux:API `termux-battery-status`, cached 60 s). Each pollutant has `good_below` (first `CUTOFFS` edge) and `climate` has `temp_comfort_range` (`TEMP_COMFORT`, mirrors the dashboard's default temp comfort) for clients such as the Android app (`android/`), which reads `/api/now`, `/api/history` and `/api/rows` over Tailscale. `/api/events` (the dashboard's notes, pushed by `push_user_events` over SSH to `~/dyson_events.json` whenever they change, so the app's water-tank prediction sees the same refills) and `/api/rows?since=<epoch s>&limit=<≤10000>` returns every reading after `since` as compact arrays (`columns` = `SYNC_COLUMNS`, `rows`, `more`, `next_since`); the app keeps a local copy (`android/.../data/HistoryStore.kt`, `readings.csv` in app storage) and only fetches new rows. If you change `SYNC_COLUMNS`, keep `HistoryStore.rowToReading` in sync. `diagnose.py` checks the `/api/now` payload against the local synced CSV and reports the collector battery.

`collector/notify.py` (stdlib; imports `load_rows`/`read_battery` from `api.py`) sends ntfy push notifications with per-episode hysteresis (`~/notify_state.json`). Its config `~/notify_config.json` is written by the dashboard's Settings → Notifications ("Push to collector" over SSH, since Syncthing is send-only phone → desktop); indoor limits come from the dashboard's alert thresholds. Run `python ~/notify.py --dry-run` on the phone to see what it would send.

## `legacy/app.py` structure (unmaintained)

The file is roughly 3.7k lines, ordered top to bottom as follows:

1. Constants: thresholds, `DYSON_PH2_FLOW_M3H` for the ACH estimate, OpenRouter free-model presets, inline SVG `ICONS`.
2. HTML/SVG render helpers. Most of the UI is custom HTML pushed through `render_html`, not native Streamlit widgets.
3. Cached data and network functions:
   - `load_data` is cached on the file's mtime.
   - Outdoor data comes from Open-Meteo and the Polish GIOŚ API for coordinates near Warsaw (`OUTDOOR_LAT/LON`), with `st.cache_data` TTLs.
4. Analytics:
   - Predictions: `predict_filter_life`, `predict_water_tank` (calibrated from `wacd` NONE→alert→NONE transitions, i.e. `TNKE` episodes), `predict_deep_clean` (from `cltr` plus the misting duty cycle)
   - `build_quick_summary`
   - Outdoor outlook: `fetch_outdoor_forecast` (Open-Meteo weather + CAMS PM, next 12 h) → `build_outdoor_outlook` (scales CAMS to the live GIOŚ reading, picks a daytime airing window, emits storm/gust/rain/smog-trend insights against the PM2.5 alert threshold)
   - Spike/event detection, plus user-noted events (`USER_EVENT_TYPES`, stored in `~/.config/dyson-extended/events.json`, shown as the "My notes" timeline layer). "Refilled water tank" / "Water tank ran empty" notes are merged into `predict_water_tank`'s refill/empty times (ignored within 30 min of a detected transition).
   - Monthly-report builders (calendar heatmap, routine heatmap, IJP index)
5. `dashboard()` is an `@st.fragment(run_every=60)`. Above the tabs sits an always-visible header (`app_header_html`: logo from optional `assets/logo.svg`, connection status from data age, and the one-line verdict from `build_verdict`, most urgent phrase first); it is placed via a `header_slot` container created before `st.tabs` and filled once settings are read. It has five tabs: Overview, Charts & Deep Dive, Weekly Report, Monthly Report and Settings. User settings (sparkline window, room volume, comfort ranges, healthy humidity band, alert thresholds, outdoor lat/lon, AI model/base URL) are defined in `DEFAULT_SETTINGS`, bound to `cfg_*` widget keys and persisted to `~/.config/dyson-extended/settings.json` (chmod 600, outside the repo). The OpenRouter key typed in Settings is written as `OPENROUTER_API_KEY` to the gitignored `.env` next to `app.py` (other lines preserved); an empty field falls back to the shell environment. Code reads the live values through `alert_thresholds()` / `strict_rule()` (spikes, weekly report, WHO/Strict bands; `STRICT_THRESHOLDS` only holds defaults and labels) and `hum_band()`; `OUTDOOR_LAT/LON`, `HUM_FLOOR/CEIL` are just defaults. Outdoor fetchers take `lat, lon` as arguments so the cache keys follow the location. The Settings tab is rendered first in code so other tabs see fresh values in the same run; it also runs `diagnose.py --json` as a subprocess.

UI copy is in English. Some shell-script messages and README image alt text are in Polish.
