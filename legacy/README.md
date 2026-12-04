# Desktop dashboard (legacy, not maintained)

> The Streamlit dashboard was the first version of this project. The product is now the
> **Noxo AirLog Android app** (see the [main README](../README.md)); this folder is kept as-is for reference
> and no longer gets new features or fixes. Its predictions may differ from the app's over time.

Run everything below from this `legacy/` folder (Streamlit reads its theme from `legacy/.streamlit/`).

## Screenshots

![Desktop dashboard](img/right_now.png)
![Desktop dashboard](img/quick_summary.png)
![Desktop dashboard](img/deep_dive.png)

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


## Quick start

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
cp ../data/env.csv ~/Dyson/env.csv
streamlit run app.py
```

### 2. Optional AI Briefing

Set `OPENROUTER_API_KEY` in your environment (or enter it in the dashboard's **Model & API key settings** expander):

```bash
export OPENROUTER_API_KEY="sk-or-v1-..."
```

### 3. Pipeline Diagnostics

Run the standalone health check or click **Diagnose setup** inside the dashboard's gear menu:

```bash
python diagnose.py
python diagnose.py --json
```

