# Dyson PH2 Extended Monitoring Pipeline

## Architecture & Topology
End-to-end environmental monitoring and analytics pipeline for a Dyson Purifier Humidify+Cool Formaldehyde (PH2):

1. **Collector Node (`xperia-5-iii` / Tailscale IP `100.109.88.89`)**
   - Dedicated Android phone running Termux (SSH user `u0_a27`, port `8022`, passwordless key `~/.ssh/id_ed25519` configured on CachyOS).
   - `~/logger.py`: Connects to the Dyson PH2 via local MQTT and appends ~1-minute telemetry rows to `/sdcard/DysonData/env.csv` (symlinked at `~/env.csv`).
   - `~/api.py`: Lightweight HTTP REST server listening on `:8000` (`http://100.109.88.89:8000` / `http://xperia-5-iii:8000`).
   - `~/start.sh`: Acquires `termux-wake-lock`, ensures `sshd` is running, and supervises `logger.py` (in a `while true` auto-restart loop) and `api.py`.

2. **Sync & Transport**
   - **Syncthing**: Mirrors `/sdcard/DysonData/env.csv` from `xperia-5-iii` to `/home/mzych/Dyson/env.csv` on CachyOS (~0–20s lag).
   - **Tailscale**: Provides direct mesh access to `:8000` (REST API) and `:8022` (SSH) from CachyOS and the user's primary phone (Xperia 1 VI).

3. **Desktop Workstation (`MaciejPC` / CachyOS Arch Linux, Fish shell)**
   - Workspace: `/home/mzych/VSCode/dyson-extended`
   - `app.py`: Streamlit dashboard running on `http://localhost:8501`, reading `/home/mzych/Dyson/env.csv`.
   - `diagnose.py` (aliased as `dyson-check`): End-to-end health check covering Tailscale peer/ping, `:8000` API freshness and hardware alerts, Termux SSH process status, Syncthing CSV lag, and Streamlit port `:8501`.
   - `collector/`: Local mirror of remote Termux scripts (`logger.py`, `api.py`, `start.sh`) for version control and editing.

## Remote Deployment & Verification Commands (Fish Shell)
- Run full pipeline health check:

      dyson-check

- Deploy edited collector scripts to Xperia 5 III and restart services:

      scp -P 8022 collector/api.py collector/logger.py u0_a27@100.109.88.89:~/
      ssh -T -n -p 8022 u0_a27@100.109.88.89 "~/start.sh"

- Important SSH rule: Never run `dumpsys battery` over SSH when the Xperia 5 III screen is off (Android Binder hangs in Doze); read `/sys/class/power_supply/battery/capacity` instead.

## Live REST API Contract (`:8000`)
- `GET /api/now` returns JSON with top-level keys:
  - `timestamp` (ISO-8601 string), `timestamp_display` (string), `age_seconds` (int)
  - `aqi`: `{tier, color, dominant_key, dominant_label, dominant_value, dominant_unit}`
  - `pollutants`: `{pm25, pm10, voc, nox, hcho}` — each `{label, value, unit, tier, color}`
  - `climate`: `{temp_c, humidity_pct, optimal_humidity_range: [min, max], target_humidity_pct}`
  - `state`: `{power, fan_speed, auto_mode, humidifier_enabled, mist_active, auto_humidity, water_tank_ok, water_alert_code, filter_life_pct, deep_clean_hours_left, deep_clean_cycle_hours, mist_duty_24h_pct}`
- `GET /api/history?hours=<int>` returns:
  - `{hours, step_min, points: [{t, ts, pm25, pm10, voc, nox, hcho, temp_c, humidity_pct}, ...]}`

## Settled Design Decisions & Constraints
- **Python-first stack**: Keep the project focused on Python (`app.py`, `collector/api.py`, `collector/logger.py`, `diagnose.py`) and optionally a mobile-friendly web UI / PWA served directly by `api.py`. Do not scaffold native Android/Kotlin code.
- **No manual water-refill button**: The Dyson PH2 only exposes a binary float switch (`water_alert_code`: `"NONE"` vs `"WATR"`). Water consumption/runtime estimates should be inferred automatically from `NONE -> WATR -> NONE` empty-to-empty transitions in `env.csv` using a rolling median to ignore occasional early top-ups.
- **Single source of truth**: Keep AQI tiers, threshold logic, and predictive maintenance calculations centralized in Python rather than duplicated across clients.
- **Shell environment**: Always target CachyOS Linux with Fish shell syntax (`set var val`, no bash `export` or `<<EOF` heredocs in terminal snippets).