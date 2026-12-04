# Noxo AirLog

An **Android app for Dyson air purifiers**: monitoring, analysing and predicting maintenance of the **Dyson Purifier Humidify+Cool Formaldehyde (PH04)**, fed by a small always-on collector that logs the purifier over local MQTT. Not affiliated with or endorsed by Dyson; "Dyson" is used only to say which devices it works with.

The old desktop Streamlit dashboard lives in [`legacy/`](legacy/README.md) and is no longer maintained.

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
- **State** — purifier settings at a glance and maintenance predictions for the filter, water tank and deep clean.
- **Charts** — the full history kept on the phone (6 h – 7 days), touch to read values, min / avg / P95 / max, and **pollution spikes with a suspected cause** (your note, cooking, cleaning, an open window, sprays) marked as ongoing or past.
- **Reports** — day, week and month: score vs the previous period, takeaways, time in each air-quality class (Dyson or Polish IJP), routine heatmap, calendar, pollution episodes and recovery time.
- Material 3 Expressive, swipe between tabs, predictive back, works offline from its local copy.

The app reads the collector's REST API (`collector/api.py`) over Tailscale. Build it from `android/` in Android Studio; on first launch it guides you through setting up the collector ([docs/collector-setup.md](docs/collector-setup.md)).
No purifier or collector yet? Tap **Try the demo** on the first screen: every tab runs on two weeks of sample data from a real purifier, with a DEMO MODE bar and an Exit button that leaves no trace.

## Architecture

| Component | Purpose |
| --- | --- |
| `android/` | Android app (Jetpack Compose, Material 3 Expressive) reading the collector API |
| `collector/logger.py` | Local MQTT telemetry logger appending 1-minute rows to `env.csv` |
| `collector/api.py` | Lightweight REST API (`:8000`) & mobile status endpoint |
| `collector/start.sh` | Termux supervisor script (`termux-wake-lock`, `sshd`, `logger.py`, `api.py`) |
| `legacy/` | The old desktop Streamlit dashboard and `diagnose.py` — kept for reference, not maintained |
| `data/env.csv` | Sample telemetry CSV |

## Quick Start

### Collector Node (Android phone, Raspberry Pi, Linux / Windows / macOS computer)

Step-by-step guide for every device: **[docs/collector-setup.md](docs/collector-setup.md)** (the Android app shows
the same guide on first launch). In short, on any always-on device on the same network as your Dyson purifier:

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

## License

This project is licensed under the [MIT License](LICENSE).

## Ending

Build by Macina222 x Claude. Made with <3 from Poland
