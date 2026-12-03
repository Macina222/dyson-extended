# Dyson PH2 Extended

An **Android app** for monitoring, analysing and predicting maintenance of the **Dyson Purifier Humidify+Cool Formaldehyde (PH2)**, fed by a small always-on collector that logs the purifier over local MQTT. A desktop Streamlit dashboard with deeper analytics is included as a companion.

## Android app

<p align="center">
  <img src="img/android/now.png" width="32%" alt="Now: air quality, quick tiles, climate">
  <img src="img/android/outside.png" width="32%" alt="Outside: indoor vs outdoor air, 12 h forecast, airing advice">
  <img src="img/android/state.png" width="32%" alt="Purifier state and maintenance predictions">
</p>
<p align="center">
  <img src="img/android/charts.png" width="32%" alt="Charts: full history with spike markers">
  <img src="img/android/spikes.png" width="32%" alt="Spikes with suspected cause">
  <img src="img/android/reports.png" width="32%" alt="Daily report">
</p>

- **Now** — overall air quality with a 6 h severity chart, user-chosen **Quick tiles** (water tank, filter, outside air, airing window, …), temperature and humidity comfort, five sensors with 6 h sparklines.
- **Outside** — indoor vs outdoor air (GIOŚ station + Open-Meteo), 12 h forecast in Polish air-quality-index colours, the best time to air the flat, storm / wind / smog warnings.
- **State** — purifier settings at a glance and maintenance predictions for the filter, water tank and deep clean (same calculations as the dashboard).
- **Charts** — the full history kept on the phone (6 h – 7 days), touch to read values, min / avg / P95 / max, and **pollution spikes with a suspected cause** (your note, cooking, cleaning, an open window, sprays) marked as ongoing or past.
- **Reports** — day, week and month: score vs the previous period, takeaways, time in each air-quality class (Dyson or Polish IJP), routine heatmap, calendar, pollution episodes and recovery time.
- Material 3 Expressive, swipe between tabs, predictive back, works offline from its local copy.

The app reads the collector's REST API (`collector/api.py`) over Tailscale. Build it from `android/` in Android Studio; on first launch it guides you through setting up the collector ([docs/collector-setup.md](docs/collector-setup.md)).

## Desktop dashboard

![Podgląd głównego okna Dyson Extended](img/right_now.png)
![Podgląd głównego okna Dyson Extended](img/quick_summary.png)
![Podgląd głównego okna Dyson Extended](img/deep_dive.png)

### Dashboard features

- **Overview Tab (`RIGHT NOW` & `CURRENT STATE`)**
  - Real-time AQI hero card and per-pollutant cards (`PM2.5`, `PM10`, `VOC`, `NO₂`, `HCHO`) with configurable sparkline windows (`3h` / `6h` / `12h` / `24h` in the gear menu).
  - Indoor **Temperature** and **Relative Humidity** comfort bars with dew-point-derived optimal zones.
  - **Outdoor (Warsaw) vs. Indoor** comparison via Open-Meteo with live ventilation guidance (*Ventilation recommended*, *Brief airing OK*, *Keep closed*).
  - **Air Changes per Hour (ACH)** estimation from fan speed (`1–10` / `AUTO`) and configurable room volume (`m³` in the gear menu).
  - **Predictive Maintenance** cards with circular gauges and trend sparklines:
    - **HEPA + Carbon + De-NOx Filter** replacement date & 90-day trend.
    - **Water Tank** refill time prediction (auto-calibrated from `NONE -> WATR -> NONE` transitions) & tank-level sparkline.
    - **Deep Clean Cycle** countdown & predicted date from `cltr` and misting duty cycle.
  - **24h Quick Summary** & optional on-demand **AI Briefing** via OpenRouter free models (including spike recovery metrics).
  - Built-in **Diagnose setup** runner in the gear menu (`diagnose.py --json`).

- **Charts & Deep Dive Tab**
  - Interactive Plotly time series with **MyDyson App** tiers or **WHO / Strict** reference bands, linked zoom, and comfort-zone overlays.
  - Pollutant tier breakdown table and **Pollution spikes & cleanup time** scanner (post-peak recovery minutes and decay rate `/min`).

- **Monthly Report Tab**
  - Rolling **Last 30 Days** or **Calendar Month** selector compared against the prior period.
  - Top compact KPI strip, **Daily PM2.5 Calendar Heatmap**, **Hour × Weekday Routine Heatmap**, **Indoor vs. Outdoor PM2.5** overlay, top pollution episodes leaderboard, and CSV / Markdown export.

## Architecture

| Component | Purpose |
| --- | --- |
| `android/` | Android app (Jetpack Compose, Material 3 Expressive) reading the collector API |
| `app.py` | Streamlit dashboard reading `~/Dyson/env.csv` |
| `collector/logger.py` | Local MQTT telemetry logger appending 1-minute rows to `env.csv` |
| `collector/api.py` | Lightweight REST API (`:8000`) & mobile status endpoint |
| `collector/start.sh` | Termux supervisor script (`termux-wake-lock`, `sshd`, `logger.py`, `api.py`) |
| `diagnose.py` | End-to-end pipeline health check (Tailscale, API `:8000`, SSH, Syncthing CSV, Streamlit `:8501`) |
| `data/env.csv` | Sample telemetry CSV |

## Quick Start

### 1. Dashboard (Desktop / Server)

```bash
python -m venv .venv
source .venv/bin/activate
pip install streamlit pandas numpy plotly
streamlit run app.py
```

By default, `app.py` reads telemetry from `~/Dyson/env.csv`. To try the dashboard with the included sample data:

```bash
mkdir -p ~/Dyson
cp data/env.csv ~/Dyson/env.csv
streamlit run app.py
```

### 2. Optional AI Briefing

Set `OPENROUTER_API_KEY` in your environment (or enter it in the dashboard's **Model & API key settings** expander):

```bash
export OPENROUTER_API_KEY="sk-or-v1-..."
```

### 3. Collector Node (Android phone, Raspberry Pi, Linux / Windows / macOS computer)

Step-by-step guide for every device: **[docs/collector-setup.md](docs/collector-setup.md)** (the Android app shows
the same guide on first launch). In short, on any always-on device on the same network as your Dyson PH2:

```bash
pip install libdyson-rest paho-mqtt
python collector/setup.py      # once: Dyson account login (code by e-mail), pick the purifier, its IP
```

Then start it:

- **Raspberry Pi / Linux / Windows / macOS:** `python collector/run.py` runs the logger, the API (port 8000) and
  notifications and restarts them if they stop. `python collector/run.py --install` starts it automatically
  (systemd user service on Linux — add `sudo loginctl enable-linger $USER` to start before login;
  Task Scheduler at logon on Windows; launchd on macOS). Data goes to `~/DysonData` (`--data-dir` to change).
  Windows and macOS autostart are untested so far.
- **Android phone (Termux):** `./collector/start.sh`, with Termux:Boot for autostart. Data goes to the shared
  `DysonData` folder.

`setup.py` saves only the purifier's local credentials (`~/.dyson_local.json`); your Dyson password is not stored.
Reserve the purifier's IP address in your router. If it changes anyway: `python collector/setup.py --ip`;
to test the saved settings: `python collector/setup.py --check`.

### 4. Pipeline Diagnostics

Run the standalone health check or click **Diagnose setup** inside the dashboard's gear menu:

```bash
python diagnose.py
python diagnose.py --json
```

## License

This project is licensed under the [MIT License](LICENSE).
