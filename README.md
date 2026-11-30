# Dyson PH2 Extended Monitoring & Analytics

An end-to-end environmental monitoring, analytics, and predictive maintenance dashboard for the **Dyson Purifier Humidify+Cool Formaldehyde (PH2)**.

## Dashboard screenshots
![Podgląd głównego okna Dyson Extended](img/right_now.png)
![Podgląd głównego okna Dyson Extended](img/quick_summary.png)
![Podgląd głównego okna Dyson Extended](img/deep_dive.png)

## Features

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

### 3. Collector Node (Termux / Linux)

On the always-on collector node connected to your Dyson PH2's local network:

```bash
pip install paho-mqtt
./collector/start.sh
```

### 4. Pipeline Diagnostics

Run the standalone health check or click **Diagnose setup** inside the dashboard's gear menu:

```bash
python diagnose.py
python diagnose.py --json
```

## License

This project is licensed under the [MIT License](LICENSE).
