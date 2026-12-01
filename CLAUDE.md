# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Monitoring and analytics dashboard for a Dyson PH2 purifier (Purifier Humidify+Cool Formaldehyde). There are two halves that run on different machines and share no code:

- **Collector** (`collector/`): runs under Termux on an always-on Android phone (SSH alias `xperia-collector`, Tailscale host `xperia-5-iii`). It talks to the purifier over local MQTT and appends one row per minute to `env.csv`.
- **Dashboard** (`app.py`): a single-file Streamlit app on the desktop. It reads `~/Dyson/env.csv`, which Syncthing copies over from the phone's `~/storage/shared/DysonData/env.csv`.

There is no test suite, linter config, or packaging. Dependencies are installed by hand (see below).

## Commands

```bash
# Dashboard (desktop); the venv lives at .venv/
pip install streamlit pandas numpy plotly
streamlit run app.py                 # serves on :8501; theme comes from .streamlit/config.toml

# Try it with the sample data
mkdir -p ~/Dyson && cp data/env.csv ~/Dyson/env.csv

# Pipeline health check (Tailscale, collector API :8000, Termux SSH :8022, Syncthing CSV freshness, Streamlit :8501)
python diagnose.py [--peer HOST] [--ssh-user u0_a27] [--json]

# Deploy the collector: scp logger.py + api.py to the phone's ~/, then run ~/start.sh there
./deploy.sh
```

`deploy.sh` copies only `logger.py` and `api.py`. If `collector/start.sh` changes, copy it to the phone yourself.

Optional: `OPENROUTER_API_KEY` (and `OPENROUTER_BASE_URL`) turn on the AI Briefing feature. The key can also be entered in the UI.

## Data contract: `env.csv`

`collector/logger.py` defines the schema in `COLS`: `timestamp_utc`, `temp_c`, `humidity_pct`, smoothed `pm25`/`pm10`, `pm25_raw`/`pm10_raw`, `voc`, `nox`, `hcho`, `hcho_raw`, followed by the device-state keys in `STATE_KEYS` (`fpwr fnsp auto hume humt hflr haut rect msta wacd cltr nmod`), stored as raw Dyson MQTT strings.

- When you add a column, append it to `STATE_KEYS`/`COLS`. `migrate_csv_header()` rewrites an existing CSV's header on startup. Older rows, including the sample `data/env.csv`, can lack the newer columns, so consumers must accept missing columns.
- The "app" values, meaning the numbers shown in the MyDyson app, are derived from raw fields with the same scaling in **both** consumers:
  - `pm25_app = pm25_raw`
  - `pm10_app = pm10_raw`
  - `voc_app = voc / 10`
  - `nox_app = nox / 10`
  - `hcho_app = hcho_raw / 1000` (mg/m³)

  The dashboard and the API use these `*_app` values everywhere. The unscaled `pm25`/`pm10`/`hcho` columns are the device's internal smoothed values.
- Timestamps are stored in UTC and displayed in `Europe/Warsaw`.

## Duplicated logic to keep in sync

`collector/api.py` is deliberately stdlib-only (it runs on Termux with no pandas) and has its own copies of logic that also lives in `app.py`. If you change one side, update the other:

- The tier names and colors (`TIERS`) and the per-pollutant cutoffs (`CUTOFFS` in api.py, `DYSON_CUTOFFS` in app.py)
- The raw→app scaling described above
- The idle deep-clean codes (`IDLE_CLSC` in api.py, `IDLE_CLSC_CODES` in app.py)

api.py serves `/api/now`, `/api/history`, and a mobile HTML status page at `/`. It looks for `env.csv` in the paths listed in `CANDIDATES`. `diagnose.py` checks the `/api/now` payload against the local synced CSV.

## `app.py` structure

The file is roughly 3.7k lines, ordered top to bottom as follows:

1. Constants: thresholds, `DYSON_PH2_FLOW_M3H` for the ACH estimate, OpenRouter free-model presets, inline SVG `ICONS`.
2. HTML/SVG render helpers. Most of the UI is custom HTML pushed through `render_html`, not native Streamlit widgets.
3. Cached data and network functions:
   - `load_data` is cached on the file's mtime.
   - Outdoor data comes from Open-Meteo and the Polish GIOŚ API for coordinates near Warsaw (`OUTDOOR_LAT/LON`), with `st.cache_data` TTLs.
4. Analytics:
   - Predictions: `predict_filter_life`, `predict_water_tank` (calibrated from `NONE→WATR→NONE` transitions), `predict_deep_clean` (from `cltr` plus the misting duty cycle)
   - `build_quick_summary`
   - Spike/event detection
   - Monthly-report builders (calendar heatmap, routine heatmap, IJP index)
5. `dashboard()` is an `@st.fragment(run_every=60)` with five tabs: Overview, Charts & Deep Dive, Weekly Report, Monthly Report and Settings. User settings (sparkline window, room volume, comfort ranges, spike thresholds, AI model/base URL) are defined in `DEFAULT_SETTINGS`, bound to `cfg_*` widget keys and persisted to `~/.config/dyson-extended/settings.json` (chmod 600, outside the repo). The OpenRouter key typed in Settings is written as `OPENROUTER_API_KEY` to the gitignored `.env` next to `app.py` (other lines preserved); an empty field falls back to the shell environment. The Settings tab is rendered first in code so other tabs see fresh values in the same run; it also runs `diagnose.py --json` as a subprocess.

UI copy is in English. Some shell-script messages and README image alt text are in Polish.
