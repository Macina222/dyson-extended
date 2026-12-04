import hashlib
import html as html_lib
import json
import math
import os
import re
import subprocess
import sys
import threading
import urllib.error
import urllib.parse
import urllib.request
from datetime import timedelta
from pathlib import Path

import numpy as np
import pandas as pd
import plotly.graph_objects as go
import streamlit as st
from plotly.subplots import make_subplots

DATA_FILE = Path.home() / "Dyson" / "env.csv"
TIMEZONE = "Europe/Warsaw"
OUTDOOR_LAT = 52.1653
OUTDOOR_LON = 21.0903

# Approximate Dyson PH2 purified intake/CADR airflow (m³/h) by fan speed 1–10
DYSON_PH2_FLOW_M3H = {
    1: 45.0,
    2: 70.0,
    3: 100.0,
    4: 135.0,
    5: 175.0,
    6: 215.0,
    7: 255.0,
    8: 290.0,
    9: 325.0,
    10: 360.0,
}

METRICS = {
    "pm25_app": "PM2.5 (µg/m³)",
    "pm10_app": "PM10 (µg/m³)",
    "voc_app": "VOC (Dyson index)",
    "nox_app": "NO₂ (Dyson index)",
    "hcho_app": "Formaldehyde (mg/m³)",
    "temp_c": "Temperature (°C)",
    "humidity_pct": "Humidity (%)",
    "pm25": "PM2.5 (internal smoothed)",
    "pm10": "PM10 (internal smoothed)",
    "hcho": "Formaldehyde (internal, µg/m³)",
}

RESAMPLE = {
    "1 min": "1min",
    "5 min": "5min",
    "15 min": "15min",
    "1 hour": "1h",
    "1 day": "1D",
}

TIERS = [
    ("Good", "#22C55E", "rgba(34, 197, 94, 0.14)"),
    ("Moderate", "#EAB308", "rgba(234, 179, 8, 0.16)"),
    ("Bad", "#F97316", "rgba(249, 115, 22, 0.18)"),
    ("Very bad", "#DC2626", "rgba(239, 68, 68, 0.18)"),
    ("Extremely poor", "#991B1B", "rgba(153, 27, 27, 0.20)"),
    ("Hazardous", "#7E22CE", "rgba(126, 34, 206, 0.20)"),
]

# Polish Air Quality Index (IJP 0–6 scale) levels in English
IJP_LEVELS = [
    (0, "0 · Very Good", "#16A34A"),
    (1, "1 · Good", "#22C55E"),
    (2, "2 · Moderate", "#EAB308"),
    (3, "3 · Sufficient", "#F59E0B"),
    (4, "4 · Bad", "#F97316"),
    (5, "5 · Very Bad", "#EF4444"),
    (6, "6 · Hazardous", "#7E22CE"),
]

# What each IJP class means (short paraphrase of GIOŚ health guidance)
IJP_DESCRIPTIONS = {
    0: "Ideal air — no restrictions for anyone.",
    1: "Satisfactory — fine for everyone.",
    2: "Acceptable; very sensitive people may notice it.",
    3: "Sensitive groups (asthma, kids, elderly) should limit exposure.",
    4: "Health effects likely — raise purification, keep windows shut.",
    5: "Serious risk — avoid exposure, run the purifier at high speed.",
    6: "Emergency level — find the source and ventilate it away.",
}

IJP_CUTOFFS = {
    "pm25_app": [13.0, 35.0, 55.0, 75.0, 110.0, 250.0, np.inf],
    "pm10_app": [20.0, 50.0, 80.0, 110.0, 150.0, 350.0, np.inf],
    "voc_app": [2.0, 4.0, 5.5, 7.0, 8.5, 9.5, np.inf],
    "nox_app": [2.0, 4.0, 5.5, 7.0, 8.5, 9.5, np.inf],
    "hcho_app": [0.050, 0.098, 0.170, 0.246, 0.370, 0.491, np.inf],
}

DYSON_CUTOFFS = {
    "pm25_app": [36.0, 54.0, 71.0, 151.0, 251.0, np.inf],
    "pm10_app": [51.0, 76.0, 101.0, 351.0, 421.0, np.inf],
    "hcho_app": [0.098, 0.246, 0.491, np.inf],
    "voc_app": [4.0, 7.0, 9.0, np.inf],
    "nox_app": [4.0, 7.0, 9.0, np.inf],
}

STRICT_THRESHOLDS = {
    "pm25_app": ("max", 15.0, "WHO 24h guideline: 15 µg/m³"),
    "pm10_app": ("max", 45.0, "WHO 24h guideline: 45 µg/m³"),
    "hcho_app": ("max", 0.100, "WHO 30-min guideline: 0.100 mg/m³"),
    "voc_app": ("max", 4.0, "Dyson Moderate cutoff: 4.0"),
    "nox_app": ("max", 4.0, "Dyson Moderate cutoff: 4.0"),
}

CORE_POLLUTANTS = ["pm25_app", "pm10_app", "voc_app", "nox_app", "hcho_app"]
SHORT_NAMES = {
    "pm25_app": "PM2.5",
    "pm10_app": "PM10",
    "voc_app": "VOC",
    "nox_app": "NO₂",
    "hcho_app": "HCHO",
}
UNITS = {
    "pm25_app": "µg/m³",
    "pm10_app": "µg/m³",
    "voc_app": "index",
    "nox_app": "index",
    "hcho_app": "mg/m³",
}

MAGNUS_A, MAGNUS_B = 17.62, 243.12
HUM_FLOOR, HUM_CEIL = 30.0, 60.0
DYSON_RATED_FILTER_HOURS = 4380.0

FREE_MODEL_PRESETS = [
    "openrouter/free",
    "google/gemma-4-26b-a4b-it:free",
    "nvidia/nemotron-3.5-lightning:free",
    "liquid/lfm-2.5-2.6b:free",
]

# Persistent user settings (outside the repo so the API key never lands in git)
SETTINGS_FILE = Path.home() / ".config" / "dyson-extended" / "settings.json"
SPARKLINE_WINDOWS = ["3h", "6h", "12h", "24h"]
SPIKE_THRESHOLD_FIELDS = [
    # (column, label, min, step, format)
    ("pm25_app", "PM2.5 (µg/m³)", 1.0, 1.0, "%.0f"),
    ("pm10_app", "PM10 (µg/m³)", 1.0, 1.0, "%.0f"),
    ("voc_app", "VOC (index)", 0.5, 0.5, "%.1f"),
    ("nox_app", "NO₂ (index)", 0.5, 0.5, "%.1f"),
    ("hcho_app", "HCHO (mg/m³)", 0.005, 0.005, "%.3f"),
]
DEFAULT_SETTINGS = {
    "sparkline_window": "6h",
    "room_volume_m3": 45.0,
    "temp_comfort": (19.0, 24.0),
    "dew_comfort": (7.0, 12.0),
    "thr_pm25_app": 15.0,
    "thr_pm10_app": 45.0,
    "thr_voc_app": 4.0,
    "thr_nox_app": 4.0,
    "thr_hcho_app": 0.100,
    "hum_band": (HUM_FLOOR, HUM_CEIL),
    "outdoor_lat": OUTDOOR_LAT,
    "outdoor_lon": OUTDOOR_LON,
    "ai_model": FREE_MODEL_PRESETS[0],
    "ai_base_url": os.environ.get("OPENROUTER_BASE_URL", "https://openrouter.ai/api/v1"),
    # Push notifications (collector/notify.py on the phone; config is pushed over SSH)
    "ntfy_server": "https://ntfy.sh",
    "ntfy_topic": "",
    "notify_quiet_start": 23,
    "notify_quiet_end": 7,
    "notify_recovery": False,
    "notify_indoor_pm25": True,
    "notify_indoor_voc": True,
    "notify_indoor_hcho": True,
    "notify_water_tank": True,
    "notify_filter": True,
    "notify_collector_power": True,
    "notify_collector_stale": True,
    "notify_forecast_storm": True,
    "notify_forecast_gusts": True,
    "notify_forecast_smog": True,
    "notify_forecast_airing": True,
    "notify_pushed_hash": "",  # hash of the config last pushed to the phone (not a widget)
}

COLLECTOR_SSH = "xperia-collector"  # same SSH alias deploy.sh uses
NOTIFY_RULES = [
    # (settings key suffix, label, group)
    ("indoor_pm25", "PM2.5 above threshold (10+ min)", "Indoor air"),
    ("indoor_voc", "VOC above threshold (10+ min)", "Indoor air"),
    ("indoor_hcho", "HCHO above threshold (10+ min)", "Indoor air"),
    ("water_tank", "Water tank empty", "Purifier"),
    ("filter", "Filter ≤ 10%", "Purifier"),
    ("collector_power", "Collector phone unplugged / battery low", "Collector"),
    ("collector_stale", "No data from purifier (15+ min)", "Collector"),
    ("forecast_storm", "Thunderstorm within 2 h", "Forecast"),
    ("forecast_gusts", "Gusts ≥ 50 km/h within 2 h", "Forecast"),
    ("forecast_smog", "Outdoor smog rising within 3 h", "Forecast"),
    ("forecast_airing", "Good airing window (max 1×/day)", "Forecast"),
]


# The OpenRouter key lives in the project's .env (gitignored), not in settings.json.
ENV_FILE = Path(__file__).with_name(".env")
API_KEY_VAR = "OPENROUTER_API_KEY"


def read_env_file() -> dict[str, str]:
    out: dict[str, str] = {}
    try:
        lines = ENV_FILE.read_text().splitlines()
    except OSError:
        return out
    for line in lines:
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.removeprefix("export ").split("=", 1)
        out[k.strip()] = v.strip().strip("'\"")
    return out


def write_env_value(key: str, value: str) -> None:
    """Set (or remove, when empty) one KEY=value line, keeping the rest of .env intact."""
    try:
        lines = ENV_FILE.read_text().splitlines()
    except OSError:
        lines = []
    kept = [
        ln for ln in lines
        if not (ln.strip().removeprefix("export ").split("=", 1)[0].strip() == key and "=" in ln)
    ]
    if value:
        kept.append(f"{key}={value}")
    tmp = ENV_FILE.with_suffix(".tmp")
    tmp.write_text("\n".join(kept) + ("\n" if kept else ""))
    os.chmod(tmp, 0o600)
    tmp.replace(ENV_FILE)


def alert_thresholds() -> dict[str, float]:
    """User-editable alert limits (Settings) shared by spikes, the weekly report and WHO/Strict bands."""
    return {
        col: float(st.session_state.get(f"cfg_thr_{col}", DEFAULT_SETTINGS[f"thr_{col}"]))
        for col in STRICT_THRESHOLDS
    }


def strict_rule(col: str) -> tuple[str, float, str]:
    kind, default, label = STRICT_THRESHOLDS[col]
    limit = alert_thresholds()[col]
    if not math.isclose(limit, default):
        label = f"Custom limit: {limit:g} {UNITS[col]}"
    return kind, limit, label


def hum_band() -> tuple[float, float]:
    return _coerce_setting("hum_band", st.session_state.get("cfg_hum_band"), (HUM_FLOOR, HUM_CEIL))


def effective_api_key() -> str:
    """Key typed in Settings (= .env) first, then the shell environment."""
    return st.session_state.get("cfg_ai_api_key", "").strip() or os.environ.get(API_KEY_VAR, "")


def _coerce_setting(name: str, raw, default):
    """Validate one stored value against its default's type; fall back to the default."""
    try:
        if isinstance(default, bool):
            return raw if isinstance(raw, bool) else default
        if isinstance(default, int):
            return int(raw)
        if isinstance(default, tuple):
            lo, hi = (float(v) for v in raw)
            return (min(lo, hi), max(lo, hi))
        if isinstance(default, float):
            return float(raw)
        if name == "sparkline_window":
            return raw if raw in SPARKLINE_WINDOWS else default
        if name == "ai_model":
            return raw if raw in FREE_MODEL_PRESETS else default
        return str(raw)
    except (TypeError, ValueError):
        return default


def load_settings() -> dict:
    stored = {}
    try:
        stored = json.loads(SETTINGS_FILE.read_text())
    except (OSError, ValueError):
        pass
    if not isinstance(stored, dict):
        stored = {}
    return {k: _coerce_setting(k, stored[k], d) if k in stored else d for k, d in DEFAULT_SETTINGS.items()}


def save_settings(values: dict) -> None:
    SETTINGS_FILE.parent.mkdir(parents=True, exist_ok=True)
    tmp = SETTINGS_FILE.with_suffix(".tmp")
    payload = {k: list(v) if isinstance(v, tuple) else v for k, v in values.items()}
    tmp.write_text(json.dumps(payload, indent=2))
    os.chmod(tmp, 0o600)
    tmp.replace(SETTINGS_FILE)


def init_settings_state() -> None:
    """Seed widget keys (cfg_*) from disk once per browser session, and repair them on every run.

    The repair pass matters for sessions that were open before a new setting was added (or that
    hold a value of the wrong shape): a slider created without a seeded tuple would silently
    become a single-value slider.
    """
    if not st.session_state.get("cfg_loaded"):
        values = load_settings()
        for k, v in values.items():
            st.session_state[f"cfg_{k}"] = v
        st.session_state["cfg_saved"] = dict(values)
        env_key = read_env_file().get(API_KEY_VAR, "")
        st.session_state["cfg_ai_api_key"] = env_key
        st.session_state["cfg_env_key_saved"] = env_key
        st.session_state["cfg_loaded"] = True
        return

    stored = None
    for k, d in DEFAULT_SETTINGS.items():
        key = f"cfg_{k}"
        cur = st.session_state.get(key)
        if isinstance(d, tuple):
            valid = isinstance(cur, (list, tuple)) and len(cur) == 2
        else:
            valid = cur is not None and _coerce_setting(k, cur, d) == cur
        if valid:
            continue
        if stored is None:
            stored = load_settings()
        st.session_state[key] = stored[k]
    st.session_state.setdefault("cfg_ai_api_key", read_env_file().get(API_KEY_VAR, ""))
    st.session_state.setdefault("cfg_env_key_saved", st.session_state["cfg_ai_api_key"])


def current_settings() -> dict:
    out = {}
    for k, d in DEFAULT_SETTINGS.items():
        v = st.session_state.get(f"cfg_{k}")
        out[k] = d if v is None else _coerce_setting(k, v, d)
    return out


# User-noted events for the Event timeline (desktop only, next to settings.json)
EVENTS_FILE = SETTINGS_FILE.with_name("events.json")
USER_EVENT_TYPES = {
    # key: (label, color)
    "cooking": ("Cooking", "#F97316"),
    "cleaning": ("Cleaning / vacuuming", "#A78BFA"),
    "window": ("Window opened", "#22D3EE"),
    "candles": ("Candles / incense", "#FBBF24"),
    "refill": ("Refilled water tank", "#38BDF8"),
    "tank_empty": ("Water tank ran empty", "#EF4444"),
    "other": ("Other", "#94A3B8"),
}
NOTES_CATEGORY = "My notes"


def load_user_events() -> list[dict]:
    try:
        data = json.loads(EVENTS_FILE.read_text())
    except (OSError, ValueError):
        return []
    out = []
    for e in data if isinstance(data, list) else []:
        try:
            ts = pd.Timestamp(e["ts"])
            ts = ts.tz_localize(TIMEZONE) if ts.tzinfo is None else ts.tz_convert(TIMEZONE)
        except (KeyError, ValueError, TypeError):
            continue
        if e.get("type") in USER_EVENT_TYPES:
            out.append({"id": str(e.get("id", "")), "ts": ts, "type": e["type"], "note": str(e.get("note", ""))})
    return sorted(out, key=lambda e: e["ts"])


def save_user_events(events: list[dict]) -> None:
    EVENTS_FILE.parent.mkdir(parents=True, exist_ok=True)
    payload = [{"id": e["id"], "ts": e["ts"].isoformat(), "type": e["type"], "note": e["note"]} for e in events]
    tmp = EVENTS_FILE.with_suffix(".tmp")
    tmp.write_text(json.dumps(payload, indent=1, ensure_ascii=False))
    tmp.replace(EVENTS_FILE)
    push_user_events(payload)


def push_user_events(payload: list[dict]) -> None:
    """Copy the notes' times/types to the collector (~/dyson_events.json, served as /api/events) so the
    Android app's water-tank prediction sees the same refills as predict_water_tank. Runs in the
    background; if the phone is offline the next note change pushes everything again."""
    body = json.dumps([{"ts": e["ts"], "type": e["type"]} for e in payload])

    def _push():
        _ssh_collector("cat > ~/dyson_events.json.tmp && mv ~/dyson_events.json.tmp ~/dyson_events.json", stdin=body)

    threading.Thread(target=_push, daemon=True).start()


def user_event_times(kind: str) -> list[pd.Timestamp]:
    return [e["ts"] for e in load_user_events() if e["type"] == kind]


def add_user_event_cb() -> None:
    ss = st.session_state
    ts = pd.Timestamp.combine(ss["ue_date"], ss["ue_time"]).tz_localize(TIMEZONE, nonexistent="shift_forward", ambiguous=False)
    events = load_user_events()
    events.append({"id": hashlib.sha1(f"{ts}{ss['ue_type']}{len(events)}".encode()).hexdigest()[:10],
                   "ts": ts, "type": ss["ue_type"], "note": ss.get("ue_note", "").strip()})
    try:
        save_user_events(sorted(events, key=lambda e: e["ts"]))
        ss["ue_msg"] = f"Added: {USER_EVENT_TYPES[ss['ue_type']][0]} at {ts:%d %b %H:%M}"
    except OSError as exc:
        ss["ue_msg"] = f"Could not save: {exc}"
    ss["ue_note"] = ""
    now = pd.Timestamp.now(tz=TIMEZONE)
    ss["ue_date"], ss["ue_time"] = now.date(), now.time().replace(second=0, microsecond=0)


def delete_user_event_cb(event_id: str) -> None:
    save_user_events([e for e in load_user_events() if e["id"] != event_id])


def reset_settings_cb() -> None:
    # The API key is deliberately kept: reset only touches settings.json values.
    for k, v in DEFAULT_SETTINGS.items():
        st.session_state[f"cfg_{k}"] = v

st.set_page_config(page_title="Dyson Extended", layout="wide")

st.markdown(
    """
    <style>
    @import url('https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;500;600;700;800&family=JetBrains+Mono:wght@500;700&display=swap');
    html, body, .stApp, .stMarkdown, p, label, button, input, select, textarea,
    h1, h2, h3, h4, h5, h6, [data-testid="stTabs"] button {
        font-family: 'Plus Jakarta Sans', 'Inter', system-ui, -apple-system, sans-serif !important;
        font-variant-numeric: tabular-nums;
    }
    code, pre, .stCode {
        font-family: 'JetBrains Mono', ui-monospace, SFMono-Regular, monospace !important;
    }
    /* Less empty space above the app header */
    [data-testid="stMainBlockContainer"], .block-container { padding-top: 2.6rem !important; }
    [data-testid="stHeader"] { background: transparent !important; }
    .dx-logo svg { height: 30px; width: auto; display: block; }
    </style>
    """,
    unsafe_allow_html=True,
)

ICONS = {
    "pulse": '<polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/>',
    "shield": '<path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"/><path d="m9 12 2 2 4-4"/>',
    "thermometer": '<path d="M14 4v10.54a4 4 0 1 1-4 0V4a2 2 0 0 1 4 0Z"/>',
    "droplet": '<path d="M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5C6 11.1 5 13 5 15a7 7 0 0 0 7 7z"/>',
    "sliders": '<line x1="4" x2="4" y1="21" y2="14"/><line x1="4" x2="4" y1="10" y2="3"/><line x1="12" x2="12" y1="21" y2="12"/><line x1="12" x2="12" y1="8" y2="3"/><line x1="20" x2="20" y1="21" y2="16"/><line x1="20" x2="20" y1="12" y2="3"/><line x1="2" x2="6" y1="14" y2="14"/><line x1="10" x2="14" y1="8" y2="8"/><line x1="18" x2="22" y1="16" y2="16"/>',
    "power": '<path d="M12 2v10"/><path d="M18.4 6.6a9 9 0 1 1-12.77.04"/>',
    "fan": '<path d="M10.827 16.379a6.082 6.082 0 0 1-8.618-7.002l5.412 1.45a6.082 6.082 0 0 1 7.002-8.618l-1.45 5.412a6.082 6.082 0 0 1 8.618 7.002l-5.412-1.45a6.082 6.082 0 0 1-7.002 8.618l1.45-5.412Z"/><path d="M12 12v.01"/>',
    "mist": '<path d="M2 6c.6.5 1.2 1 2.5 1C7 7 7 5 9.5 5c2.6 0 2.4 2 5 2 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1"/><path d="M2 12c.6.5 1.2 1 2.5 1 2.5 0 2.5-2 5-2 2.6 0 2.4 2 5 2 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1"/><path d="M2 18c.6.5 1.2 1 2.5 1 2.5 0 2.5-2 5-2 2.6 0 2.4 2 5 2 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1"/>',
    "target": '<circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="2"/>',
    "tank": '<path d="M15.2 22H8.8a2 2 0 0 1-2-1.79L5 3h14l-1.81 17.21A2 2 0 0 1 15.2 22Z"/><path d="M6 12a5 5 0 0 1 6 0 5 5 0 0 0 6 0"/>',
    "clean": '<path d="M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z"/><path d="M20 3v4"/><path d="M22 5h-4"/>',
    "filter": '<path d="m12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83Z"/><path d="m22 17.65-9.17 4.16a2 2 0 0 1-1.66 0L2 17.65"/><path d="m22 12.65-9.17 4.16a2 2 0 0 1-1.66 0L2 12.65"/>',
    "chart": '<path d="M3 3v16a2 2 0 0 0 2 2h16"/><path d="m19 9-5 5-4-4-3 3"/>',
    "sparkles": '<path d="M12 3v3"/><path d="M12 18v3"/><path d="M3 12h3"/><path d="M18 12h3"/><path d="m5.6 5.6 2.1 2.1"/><path d="m16.3 16.3 2.1 2.1"/><path d="m18.4 5.6-2.1 2.1"/><path d="m7.7 16.3-2.1 2.1"/>',
    "outdoor": '<path d="M12 2v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="M20 12h2"/><path d="m19.07 4.93-1.41 1.41"/><path d="M15.947 12.65a4 4 0 0 0-5.925-4.128"/><path d="M13 22H7a5 5 0 1 1 4.9-6H13a3 3 0 0 1 0 6Z"/>',
    "table": '<path d="M12 3v18"/><rect width="18" height="18" x="3" y="3" rx="2"/><path d="M3 9h18"/><path d="M3 15h18"/>',
    "timer": '<line x1="10" x2="14" y1="2" y2="2"/><line x1="12" x2="15" y1="14" y2="11"/><circle cx="12" cy="14" r="8"/>',
    "bars": '<path d="M3 3v16a2 2 0 0 0 2 2h16"/><path d="M18 17V9"/><path d="M13 17V5"/><path d="M8 17v-3"/>',
    "calendar": '<path d="M8 2v4"/><path d="M16 2v4"/><rect width="18" height="18" x="3" y="4" rx="2"/><path d="M3 10h18"/>',
    "clock": '<circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/>',
    "oscillate": '<path d="m18 8 4 4-4 4"/><path d="m6 8-4 4 4 4"/><path d="M2 12h20"/><path d="M12 4v4"/><path d="M12 16v4"/>',
    "wind": '<path d="M12.8 19.6A2 2 0 1 0 14 16H2"/><path d="M17.5 8a2.5 2.5 0 1 1 2 4H2"/><path d="M9.8 4.4A2 2 0 1 1 11 8H2"/>',
    "zap": '<path d="M4 14a1 1 0 0 1-.78-1.63l9.9-10.2a.5.5 0 0 1 .86.46l-1.92 6.02A1 1 0 0 0 13 10h7a1 1 0 0 1 .78 1.63l-9.9 10.2a.5.5 0 0 1-.86-.46l1.92-6.02A1 1 0 0 0 11 14z"/>',
    "pie": '<path d="M21 12c.552 0 1.005-.449.95-.998a10 10 0 0 0-8.953-8.951c-.55-.055-.998.398-.998.95v8a1 1 0 0 0 1 1z"/><path d="M21.21 15.89A10 10 0 1 1 8 2.83"/>',
    "timeline": '<path d="M8 6h10"/><path d="M6 12h9"/><path d="M11 18h7"/>',
}


def svg(name: str, size: int = 16) -> str:
    body = ICONS.get(name, "")
    return (
        f'<svg width="{size}" height="{size}" viewBox="0 0 24 24" fill="none" '
        f'stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" '
        f'style="flex-shrink:0; vertical-align:middle;">{body}</svg>'
    )


def render_html(html: str):
    cleaned = "\n".join(line.strip() for line in html.splitlines() if line.strip())
    st.markdown(cleaned, unsafe_allow_html=True)


def section_header_html(icon: str, title: str, right: str = "") -> str:
    """The one section-heading style used across all tabs: icon + uppercase title, optional right-aligned note."""
    right_block = f'<span style="font-size:0.82rem; opacity:0.65;">{right}</span>' if right else ""
    return f"""
    <div style="display:flex; flex-wrap:wrap; justify-content:space-between; align-items:baseline; gap:4px 16px; margin:6px 0 10px 0;">
        <span style="display:inline-flex; align-items:center; gap:10px; font-size:1.3rem; font-weight:800; letter-spacing:0.02em; text-transform:uppercase;">
            {svg(icon, 18)} {title}
        </span>
        {right_block}
    </div>
    """


def section_header(icon: str, title: str, right: str = ""):
    render_html(section_header_html(icon, title, right))


def info_tag_html(text: str) -> str:
    """Plain, muted inline note: context or a label, never a comparison (those are pills)."""
    return (
        f'<span style="font-size:0.72rem; font-weight:600; color:#94A3B8; white-space:nowrap;">{text}</span>'
    )


def delta_pill_html(
    delta: float | None,
    unit: str = "",
    higher_is_better: bool | None = None,
    suffix: str = "vs prior",
    decimals: int = 1,
    fallback_text: str = "No prior baseline",
) -> str:
    """Render a compact colored delta pill badge.

    Pills are reserved for comparisons. Without a delta, the fallback renders as a plain
    info note (info_tag_html) so it can't be mistaken for a "no change" pill.
    """
    if delta is None or pd.isna(delta):
        return info_tag_html(fallback_text)

    is_zero = abs(delta) < (10 ** (-decimals) * 0.5)
    if is_zero:
        arrow = "•"
        fg, bg, bd = "#CBD5E1", "rgba(148,163,184,0.14)", "rgba(148,163,184,0.28)"
    else:
        arrow = "▲" if delta > 0 else "▼"
        if higher_is_better is None:
            fg, bg, bd = "#7DD3FC", "rgba(56,189,248,0.14)", "rgba(56,189,248,0.30)"
        else:
            improved = (delta > 0) if higher_is_better else (delta < 0)
            if improved:
                fg, bg, bd = "#4ADE80", "rgba(34,197,94,0.15)", "rgba(34,197,94,0.32)"
            else:
                fg, bg, bd = "#F87171", "rgba(239,68,68,0.15)", "rgba(239,68,68,0.32)"

    val_txt = f"{delta:+.{decimals}f}{unit}"
    tail = f" {suffix}" if suffix else ""
    return (
        f'<span style="display:inline-flex; align-items:center; gap:4px; font-size:0.70rem; '
        f'font-weight:700; color:{fg}; background:{bg}; border:1px solid {bd}; '
        f'padding:2px 8px; border-radius:999px; white-space:nowrap;">'
        f'{arrow} {val_txt}{tail}</span>'
    )


def kpi_pill_card_html(title: str, main_val: str, pill_html: str, extra_sub: str = "") -> str:
    """KPI card with a fixed vertical rhythm: title · value · pill · sub-line.

    Every row is single-line (ellipsis on overflow) and the sub-line is always reserved,
    so cards placed side by side in st.columns render at identical heights.
    """
    one_line = "white-space:nowrap; overflow:hidden; text-overflow:ellipsis;"
    plain_title = re.sub(r"<[^>]+>", "", title)
    plain_extra = re.sub(r"<[^>]+>", "", extra_sub)
    return f"""
    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:12px 14px; min-width:0;">
        <div title="{html_lib.escape(plain_title)}" style="font-size:0.78rem; opacity:0.68; margin-bottom:4px; {one_line}">{title}</div>
        <div style="font-size:1.28rem; font-weight:800; line-height:1.2; margin-bottom:7px; {one_line}">{main_val}</div>
        <div style="height:24px; display:flex; align-items:center; min-width:0; overflow:hidden;">{pill_html}</div>
        <div title="{html_lib.escape(plain_extra)}" style="font-size:0.70rem; opacity:0.58; margin-top:5px; line-height:1.3; min-height:1.3em; {one_line}">{extra_sub or "&nbsp;"}</div>
    </div>
    """


def circular_gauge_html(
    pct: float, center_main: str, center_sub: str, color: str, size: int = 78
) -> str:
    stroke = 7
    r = (size - stroke) / 2.0
    c = size / 2.0
    circ = 2.0 * math.pi * r
    clamped = min(max(pct, 0.0), 100.0)
    offset = circ * (1.0 - clamped / 100.0)

    return f"""
    <div style="position:relative; width:{size}px; height:{size}px; flex-shrink:0;">
        <svg width="{size}" height="{size}" viewBox="0 0 {size} {size}">
            <circle cx="{c:.1f}" cy="{c:.1f}" r="{r:.1f}" fill="none"
                stroke="rgba(148,163,184,0.2)" stroke-width="{stroke}"/>
            <circle cx="{c:.1f}" cy="{c:.1f}" r="{r:.1f}" fill="none"
                stroke="{color}" stroke-width="{stroke}" stroke-linecap="round"
                stroke-dasharray="{circ:.2f}" stroke-dashoffset="{offset:.2f}"
                transform="rotate(-90 {c:.1f} {c:.1f})"/>
        </svg>
        <div style="position:absolute; inset:0; display:flex; flex-direction:column; align-items:center; justify-content:center; line-height:1.1;">
            <span style="font-size:1.05rem; font-weight:800; color:{color};">{center_main}</span>
            <span style="font-size:0.65rem; opacity:0.62; margin-top:2px;">{center_sub}</span>
        </div>
    </div>
    """


def sparkline_svg(
    series: pd.Series,
    color: str,
    height: int = 34,
    min_span: float = 1.0,
    ref_line: float | None = None,
    band_range: tuple[float, float] | None = None,
    fill_opacity: float = 0.16,
    uid: str = "sp",
) -> str:
    """Render a responsive inline SVG sparkline with a circular live end-dot."""
    s = series.dropna()
    if len(s) < 2:
        return f'<div style="height:{height}px; display:flex; align-items:center; font-size:0.68rem; opacity:0.45;">Collecting trend...</div>'

    vals = s.to_numpy(dtype=float)
    v_min, v_max = float(np.min(vals)), float(np.max(vals))
    lo, hi = v_min, v_max

    if band_range is not None:
        lo = min(lo, float(band_range[0]))
        hi = max(hi, float(band_range[1]))
    if ref_line is not None and hi >= ref_line * 0.65:
        hi = max(hi, float(ref_line))

    if (hi - lo) < min_span:
        mid = 0.5 * (hi + lo)
        lo = max(0.0, mid - 0.5 * min_span) if v_min >= 0 else (mid - 0.5 * min_span)
        hi = lo + min_span

    pad = (hi - lo) * 0.12
    lo -= pad
    hi += pad
    span = max(hi - lo, 1e-9)

    w = 200.0
    xs = np.linspace(0.0, w, len(vals))
    ys = height - ((vals - lo) / span) * height

    pts = " ".join(f"{x:.1f},{y:.1f}" for x, y in zip(xs, ys))
    area_pts = f"0.0,{height} {pts} {w:.1f},{height}"
    last_y = float(ys[-1])

    band_svg = ""
    if band_range is not None:
        b_top = height - ((min(float(band_range[1]), hi) - lo) / span) * height
        b_bot = height - ((max(float(band_range[0]), lo) - lo) / span) * height
        if b_bot > b_top:
            band_svg = (
                f'<rect x="0" y="{b_top:.1f}" width="{w:.0f}" height="{(b_bot - b_top):.1f}" '
                f'fill="rgba(34,197,94,0.14)"/>'
            )

    ref_svg = ""
    if ref_line is not None and lo <= ref_line <= hi:
        ry = height - ((ref_line - lo) / span) * height
        ref_svg = (
            f'<line x1="0" y1="{ry:.1f}" x2="{w:.0f}" y2="{ry:.1f}" '
            f'stroke="rgba(234,179,8,0.45)" stroke-width="1" stroke-dasharray="3,3" '
            f'vector-effect="non-scaling-stroke"/>'
        )

    return f"""
    <div style="position:relative; width:100%; height:{height}px; margin-top:2px;">
        <svg width="100%" height="{height}" viewBox="0 0 200 {height}" preserveAspectRatio="none" style="display:block; overflow:visible;">
            <defs>
                <linearGradient id="grad_{uid}" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stop-color="{color}" stop-opacity="{fill_opacity}"/>
                    <stop offset="100%" stop-color="{color}" stop-opacity="0.0"/>
                </linearGradient>
            </defs>
            {band_svg}
            {ref_svg}
            <polygon points="{area_pts}" fill="url(#grad_{uid})"/>
            <polyline fill="none" stroke="{color}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" vector-effect="non-scaling-stroke" points="{pts}"/>
        </svg>
        <div style="position:absolute; right:-3px; top:{last_y - 3.5:.1f}px; width:7px; height:7px; border-radius:50%; background:{color}; box-shadow:0 0 6px {color};"></div>
    </div>
    """


@st.cache_data
def load_data(path: Path, mtime: float) -> pd.DataFrame:
    df = pd.read_csv(path)
    df["timestamp"] = pd.to_datetime(df["timestamp_utc"], utc=True, errors="coerce").dt.tz_convert(TIMEZONE)
    df = df.dropna(subset=["timestamp"])  # a half-written line must not break the whole dashboard
    df = df.drop(columns="timestamp_utc").sort_values("timestamp").set_index("timestamp")
    df = df[~df.index.duplicated(keep="last")]

    df["pm25_app"] = pd.to_numeric(df["pm25_raw"], errors="coerce")
    df["pm10_app"] = pd.to_numeric(df["pm10_raw"], errors="coerce")
    df["voc_app"] = pd.to_numeric(df["voc"], errors="coerce") / 10.0
    df["nox_app"] = pd.to_numeric(df["nox"], errors="coerce") / 10.0
    df["hcho_app"] = pd.to_numeric(df["hcho_raw"], errors="coerce") / 1000.0
    # This model never sets `wacd`; an empty / removed tank arrives as a CURRENT-FAULTS warning
    # (logged in `faults` as "tnke=FAIL" / "tnkp=FAIL"). Fold it into `wacd` so every
    # NONE→alert→NONE consumer (alerts, tank prediction, refill counts, timeline) sees it.
    if "faults" in df.columns and "wacd" in df.columns:
        f = df["faults"].fillna("").astype(str)
        df.loc[f.str.contains(r"(?:^|;)tnkp=", regex=True), "wacd"] = "TNKP"
        df.loc[f.str.contains(r"(?:^|;)tnke=", regex=True), "wacd"] = "TNKE"
    # This model reports the deep-clean stage as `clcr`; older code/CSV rows use `clsc`.
    if "clcr" in df.columns:
        clcr = df["clcr"].where(df["clcr"].notna() & (df["clcr"].astype(str).str.strip() != ""))
        df["clsc"] = clcr.combine_first(df["clsc"]) if "clsc" in df.columns else clcr
    return df


def rh_at_dew_point(temp_c, dew_c):
    return 100 * np.exp(
        MAGNUS_A * dew_c / (MAGNUS_B + dew_c) - MAGNUS_A * temp_c / (MAGNUS_B + temp_c)
    )


def optimal_humidity(temp_c, dew_low, dew_high):
    h_lo, h_hi = hum_band()
    low = np.clip(rh_at_dew_point(temp_c, dew_low), h_lo, h_hi)
    high = np.clip(rh_at_dew_point(temp_c, dew_high), h_lo, h_hi)
    mid = np.clip(rh_at_dew_point(temp_c, (dew_low + dew_high) / 2), h_lo, h_hi)
    return low, mid, high


def _haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2.0) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2.0) ** 2
    return 2.0 * r * math.asin(math.sqrt(a))


GIOS_API = "https://api.gios.gov.pl/pjp-api/v1/rest"
GIOS_HEADERS = {"User-Agent": "DysonExtended/1.0", "Accept": "application/ld+json"}
GIOS_TZ = "Etc/GMT-1"  # GIOŚ timestamps are CET (UTC+1) all year round, no DST
GIOS_MAX_AGE_H = 6.0  # ignore "latest" readings older than this (station offline)


def _gios_get(path: str, timeout: float = 8.0) -> dict:
    req = urllib.request.Request(f"{GIOS_API}/{path}", headers=GIOS_HEADERS)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.loads(r.read().decode("utf-8"))


def _gios_rows(payload: dict) -> list[dict]:
    """v1 responses put the data list under a Polish title key, next to @context/meta/links."""
    if any(str(k).startswith("error") for k in payload):
        return []
    for k, v in payload.items():
        if isinstance(v, list) and not str(k).startswith("@"):
            return v
    return []


def _gios_ts(raw: str) -> pd.Timestamp:
    return pd.Timestamp(raw).tz_localize(GIOS_TZ).tz_convert(TIMEZONE)


def gios_short_name(station: str | None) -> str:
    """'Warszawa, ul. Wokalna' -> 'ul. Wokalna' for compact labels."""
    if not station:
        return "—"
    return station.split(", ", 1)[1] if station.startswith("Warszawa, ") else station


@st.cache_data(ttl=86400, show_spinner=False)
def _gios_nearest_pm_sensors(lat: float, lon: float, max_stations: int = 6) -> list[dict]:
    """Nearest GIOŚ stations that measure PM, closest first.

    Returns [{"station": name, "km": distance, "pm25": [sensor ids], "pm10": [sensor ids]}].
    """
    ranked = []
    for s in _gios_rows(_gios_get("station/findAll?size=1000")):
        try:
            km = _haversine_km(lat, lon, float(s["WGS84 φ N"]), float(s["WGS84 λ E"]))
        except (KeyError, TypeError, ValueError):
            continue
        ranked.append((km, s))
    ranked.sort(key=lambda x: x[0])

    out = []
    for km, s in ranked[:max_stations]:
        try:
            sensors = _gios_rows(_gios_get(f"station/sensors/{s['Identyfikator stacji']}"))
        except Exception:
            continue
        ids: dict[str, list[int]] = {"PM2.5": [], "PM10": []}
        for sn in sensors:
            code = str(sn.get("Wskaźnik - kod", "")).upper()
            if code in ids and sn.get("Identyfikator stanowiska") is not None:
                ids[code].append(int(sn["Identyfikator stanowiska"]))
        if ids["PM2.5"] or ids["PM10"]:
            out.append({"station": s.get("Nazwa stacji", "GIOŚ"), "km": round(km, 1), "pm25": ids["PM2.5"], "pm10": ids["PM10"]})
    return out


def _gios_latest(sensor_ids: list[int]) -> tuple[float, pd.Timestamp] | None:
    """Newest non-null hourly value across a station's sensors, if fresher than GIOS_MAX_AGE_H."""
    now = pd.Timestamp.now(tz=TIMEZONE)
    for sid in sensor_ids:
        try:
            rows = _gios_rows(_gios_get(f"data/getData/{sid}?size=12", timeout=5))
        except Exception:
            continue
        for row in rows:  # newest first
            if row.get("Wartość") is None:
                continue
            ts = _gios_ts(row["Data"])
            if (now - ts).total_seconds() / 3600.0 <= GIOS_MAX_AGE_H:
                return float(row["Wartość"]), ts
            break
    return None


def _gios_archival_hourly(sensor_id: int, start_date: str, end_date: str) -> pd.Series:
    """Hourly archival values for one sensor over [start_date, end_date] (≤ 366 days), Warsaw time."""
    q_from = urllib.parse.quote(f"{start_date} 00:00")
    q_to = urllib.parse.quote(f"{end_date} 23:00")
    vals, times, page, pages = [], [], 0, 1
    while page < pages:
        payload = _gios_get(
            f"archivalData/getDataBySensor/{sensor_id}?dateFrom={q_from}&dateTo={q_to}&size=1000&page={page}",
            timeout=15,
        )
        for row in _gios_rows(payload):
            if row.get("Wartość") is not None:
                times.append(row["Data"])
                vals.append(float(row["Wartość"]))
        pages = int(payload.get("totalPages") or 1)
        page += 1
    if not vals:
        return pd.Series(dtype=float)
    idx = pd.DatetimeIndex(pd.to_datetime(times)).tz_localize(GIOS_TZ).tz_convert(TIMEZONE)
    return pd.Series(vals, index=idx, dtype="float").sort_index()


def _fetch_gios_nearest_pm(lat: float, lon: float) -> dict:
    """Fresh PM2.5/PM10 from the nearest station that has them; the label follows the PM2.5 station."""
    pm25 = pm10 = None
    station, km, measured_at = None, None, None
    for cand in _gios_nearest_pm_sensors(lat, lon):
        if pm25 is None and cand["pm25"]:
            hit = _gios_latest(cand["pm25"])
            if hit:
                pm25, measured_at = hit
                station, km = cand["station"], cand["km"]
                if pm10 is None and cand["pm10"]:
                    hit10 = _gios_latest(cand["pm10"])
                    pm10 = hit10[0] if hit10 else None
        if pm10 is None and cand["pm10"] and pm25 is not None:
            hit10 = _gios_latest(cand["pm10"])
            pm10 = hit10[0] if hit10 else None
        if pm25 is not None and pm10 is not None:
            break
    return {"pm25": pm25, "pm10": pm10, "station_name": station, "station_km": km, "measured_at": measured_at}


@st.cache_data(ttl=900, show_spinner=False)
def fetch_outdoor_warsaw(lat: float = OUTDOOR_LAT, lon: float = OUTDOOR_LON) -> dict | None:
    """Outdoor PM2.5/PM10 from the nearest GIOŚ station (Open-Meteo model as fallback) + Open-Meteo weather."""
    wx_cur = {}
    wx_url = (
        f"https://api.open-meteo.com/v1/forecast"
        f"?latitude={lat}&longitude={lon}"
        f"&current=temperature_2m,relative_humidity_2m,dew_point_2m&timezone=Europe%2FWarsaw"
    )
    try:
        with urllib.request.urlopen(wx_url, timeout=4) as r:
            wx_cur = json.loads(r.read().decode("utf-8")).get("current", {})
    except Exception:
        pass

    pm25, pm10, station_name, station_km, measured_at = None, None, None, None, None
    try:
        gios = _fetch_gios_nearest_pm(lat, lon)
        pm25, pm10 = gios["pm25"], gios["pm10"]
        station_name, station_km, measured_at = gios["station_name"], gios["station_km"], gios["measured_at"]
    except Exception:
        pass
    source = "gios" if pm25 is not None else None

    if pm25 is None and pm10 is None:
        aq_url = (
            f"https://air-quality-api.open-meteo.com/v1/air-quality"
            f"?latitude={lat}&longitude={lon}"
            f"&current=pm2_5,pm10&timezone=Europe%2FWarsaw"
        )
        try:
            with urllib.request.urlopen(aq_url, timeout=4) as r:
                aq_cur = json.loads(r.read().decode("utf-8")).get("current", {})
            pm25 = float(aq_cur["pm2_5"]) if aq_cur.get("pm2_5") is not None else None
            pm10 = float(aq_cur["pm10"]) if aq_cur.get("pm10") is not None else None
            station_name = "Open-Meteo model"
            source = "model"
        except Exception:
            if not wx_cur:
                return None

    return {
        "pm25": pm25,
        "pm10": pm10,
        "temp_c": float(wx_cur["temperature_2m"]) if wx_cur.get("temperature_2m") is not None else None,
        "humidity_pct": float(wx_cur["relative_humidity_2m"]) if wx_cur.get("relative_humidity_2m") is not None else None,
        "dew_point_c": float(wx_cur["dew_point_2m"]) if wx_cur.get("dew_point_2m") is not None else None,
        "station_name": station_name,
        "station_km": station_km,
        "measured_at": measured_at,
        "source": source,
    }


WMO_LABELS = {
    0: "Clear", 1: "Mostly clear", 2: "Partly cloudy", 3: "Overcast", 45: "Fog", 48: "Rime fog",
    51: "Drizzle", 53: "Drizzle", 55: "Drizzle", 56: "Freezing drizzle", 57: "Freezing drizzle",
    61: "Light rain", 63: "Rain", 65: "Heavy rain", 66: "Freezing rain", 67: "Freezing rain",
    71: "Light snow", 73: "Snow", 75: "Heavy snow", 77: "Snow grains",
    80: "Showers", 81: "Showers", 82: "Heavy showers", 85: "Snow showers", 86: "Snow showers",
    95: "Thunderstorm", 96: "Storm + hail", 99: "Storm + hail",
}
OUTLOOK_HOURS = 12
OUTLOOK_GUST_KMH = 50.0      # gusts at/above this → keep windows shut
OUTLOOK_WET_PROB = 60.0      # precipitation probability (%) treated as "it will rain"
OUTLOOK_NIGHT = range(0, 7)  # don't suggest airing at 00–06 unless nothing else qualifies


@st.cache_data(ttl=1800, show_spinner=False)
def fetch_outdoor_forecast(lat: float, lon: float, hours: int = OUTLOOK_HOURS) -> pd.DataFrame:
    """Hourly Open-Meteo weather + CAMS PM forecast from the current hour on (Warsaw tz index)."""
    base = f"latitude={lat}&longitude={lon}&forecast_hours={hours + 1}&timezone=Europe%2FWarsaw"
    wx_vars = (
        "temperature_2m,relative_humidity_2m,dew_point_2m,precipitation_probability,"
        "precipitation,weather_code,wind_speed_10m,wind_gusts_10m"
    )
    frames = []
    for url in (
        f"https://api.open-meteo.com/v1/forecast?{base}&hourly={wx_vars}",
        f"https://air-quality-api.open-meteo.com/v1/air-quality?{base}&hourly=pm2_5,pm10",
    ):
        try:
            with urllib.request.urlopen(url, timeout=5) as r:
                hourly = json.loads(r.read().decode("utf-8")).get("hourly", {})
            times = hourly.pop("time", [])
            if times:
                frames.append(pd.DataFrame(hourly, index=pd.to_datetime(times)))
        except Exception:
            continue
    if not frames:
        return pd.DataFrame()
    fc = pd.concat(frames, axis=1)
    fc.index = fc.index.tz_localize(TIMEZONE, nonexistent="shift_forward", ambiguous="NaT")
    return fc[fc.index.notna()].astype(float)


def build_outdoor_outlook(
    fc: pd.DataFrame,
    outdoor: dict | None,
    indoor_pm25: float | None,
    dew_comfort: tuple[float, float],
    pm_limit: float,
) -> dict | None:
    """Turn the hourly forecast into: calibrated PM2.5 per hour, a best airing window and short insights."""
    if fc.empty or "pm2_5" not in fc:
        return None
    fc = fc.copy()

    # CAMS is a ~10 km model; scale it so the current hour matches the measured GIOŚ value.
    factor = None
    model_now = fc["pm2_5"].iloc[0]
    if outdoor and outdoor.get("source") == "gios" and outdoor.get("pm25") and model_now and model_now > 0:
        factor = float(np.clip(outdoor["pm25"] / model_now, 0.5, 2.0))
    fc["pm25"] = fc["pm2_5"] * (factor or 1.0)

    code = fc.get("weather_code", pd.Series(np.nan, index=fc.index))
    gust = fc.get("wind_gusts_10m", pd.Series(np.nan, index=fc.index))
    wind = fc.get("wind_speed_10m", pd.Series(np.nan, index=fc.index))
    pprob = fc.get("precipitation_probability", pd.Series(np.nan, index=fc.index)).fillna(0)
    precip = fc.get("precipitation", pd.Series(np.nan, index=fc.index)).fillna(0)
    temp = fc.get("temperature_2m", pd.Series(np.nan, index=fc.index))
    stormy = code >= 95
    windy = gust >= OUTLOOK_GUST_KMH
    wet = (pprob >= OUTLOOK_WET_PROB) | (precip >= 0.5)
    fc["blocked"] = stormy | windy | wet

    def hhmm(ts) -> str:
        return "now" if ts == fc.index[0] else ts.strftime("%H:%M")

    insights: list[tuple[str, str]] = []
    if stormy.any():
        t = stormy.idxmax()
        insights.append(("danger", f"Thunderstorm expected around <b>{hhmm(t)}</b> — close windows beforehand."))
    if (windy & ~stormy).any():
        t = gust[~stormy].idxmax()
        insights.append(("warn", f"Gusts up to <b>{gust.max():.0f} km/h</b> around {hhmm(t)} — keep windows shut or tilted."))
    wet_only = wet & ~stormy
    if wet_only.any():
        t = wet_only.idxmax()
        lbl = WMO_LABELS.get(int(code.loc[t]), "Precipitation") if pd.notna(code.loc[t]) else "Precipitation"
        dry_after = (~wet).loc[t:]
        dry_after = dry_after[dry_after]
        tail = f", dry again ~{hhmm(dry_after.index[0])}" if not dry_after.empty else ""
        insights.append(("info", f"{lbl} from ~<b>{hhmm(t)}</b>{tail} — rain washes particles out; airing right after is usually cleaner."))

    pm = fc["pm25"]
    now_pm, ahead = pm.iloc[0], pm.iloc[1:]
    if not ahead.empty and pd.notna(now_pm):
        peak_t, peak = ahead.idxmax(), ahead.max()
        low_t, low = ahead.idxmin(), ahead.min()
        if peak >= max(now_pm * 1.3, pm_limit) and peak - now_pm >= 5:
            tip = "air now if you need to, then keep closed" if now_pm <= pm_limit else "keep windows closed"
            insights.append(("warn", f"PM2.5 rising to ~<b>{peak:.0f} µg/m³</b> by {hhmm(peak_t)} — {tip}."))
        elif now_pm > pm_limit and low <= pm_limit:
            clear_t = ahead[ahead <= pm_limit].index[0]
            insights.append(("good", f"Air should clear: PM2.5 below {pm_limit:g} µg/m³ from ~<b>{hhmm(clear_t)}</b>."))
        elif now_pm > pm_limit:
            insights.append(("warn", f"PM2.5 stays above {pm_limit:g} µg/m³ all {OUTLOOK_HOURS} h (lowest ~{low:.0f} at {hhmm(low_t)})."))
        elif peak <= pm_limit:
            insights.append(("good", f"Clean air outside for the next {OUTLOOK_HOURS} h (PM2.5 ≤ {peak:.0f} µg/m³)."))

    first6 = fc.iloc[:7]
    if (
        wind.iloc[:7].mean() < 7.0
        and temp.iloc[0] < 10.0
        and first6.index[0].hour >= 15
        and now_pm >= 0.6 * pm_limit
    ):
        insights.append(("info", "Calm, cold evening — heating smog tends to accumulate overnight."))

    # Best airing window: cleanest unblocked hour, preferring daytime, extended to neighbours within +3 µg/m³.
    cand = fc[~fc["blocked"] & pm.notna()]
    day = cand[~cand.index.hour.isin(OUTLOOK_NIGHT)]
    pool = day if not day.empty else cand
    best = None
    if not pool.empty:
        t0 = pool["pm25"].idxmin()
        v0 = pool["pm25"].min()
        ok = (~fc["blocked"]) & (pm <= v0 + 3)
        i0 = fc.index.get_loc(t0)
        i1 = i0
        while i1 + 1 < len(fc) and i1 - i0 < 2 and ok.iloc[i1 + 1] and fc.index[i1 + 1] in pool.index:
            i1 += 1
        while i0 - 1 >= 0 and i1 - i0 < 2 and ok.iloc[i0 - 1] and fc.index[i0 - 1] in pool.index:
            i0 -= 1
        start, end = fc.index[i0], fc.index[i1] + pd.Timedelta(hours=1)
        # Judge the outdoor air on its own: with the purifier running, indoor PM2.5 is almost always
        # lower, but airing is still needed for CO₂/VOC — the purifier cleans up the PM afterwards.
        if v0 <= pm_limit:
            level, verdict = "good", "Best time to air"
        elif v0 <= 2 * pm_limit:
            level, verdict = "warn", "Least-bad time to air"
        else:
            level, verdict = "danger", "No good airing window"
        when = "Now" if i0 == 0 else start.strftime("%H:%M")
        best = {
            "level": level,
            "verdict": verdict,
            "when": f"{when}–{end.strftime('%H:%M')}",
            "pm25": v0,
            "note": (
                f"Outdoor PM2.5 ~{v0:.0f} µg/m³"
                + (f" vs {indoor_pm25:.0f} inside" if indoor_pm25 is not None and pd.notna(indoor_pm25) else "")
                + ("" if level != "danger" else " — recirculate with the purifier instead")
            ),
        }

    # Airing tips only matter when airing is actually on the table.
    if best and best["level"] != "danger":
        t_now = temp.iloc[0]
        if pd.notna(t_now) and t_now < 0:
            insights.append(("info", f"It's {t_now:.0f} °C outside — air in short bursts (5–10 min, wide open) to avoid cooling walls."))
        dp = fc.get("dew_point_2m", pd.Series(np.nan, index=fc.index)).iloc[0]
        if pd.notna(dp) and dp < dew_comfort[0] - 4.0:
            insights.append(("info", f"Outdoor air is very dry (dew point {dp:.0f} °C) — airing will lower indoor humidity."))

    return {"fc": fc, "factor": factor, "insights": insights, "best": best}


OUTLOOK_COLORS = {"danger": "#EF4444", "warn": "#F59E0B", "good": "#22C55E", "info": "#38BDF8"}


def outdoor_outlook_html(outlook: dict, pm_limit: float) -> tuple[str, str]:
    """(hourly strip HTML, side panel HTML) for the Overview outlook section."""
    fc = outlook["fc"]
    cells = []
    for i, (ts, r) in enumerate(fc.iterrows()):
        v = r.get("pm25")
        if pd.isna(v):
            col = "#94A3B8"
        elif v <= pm_limit:
            col = "#22C55E"
        elif v <= 2 * pm_limit:
            col = "#F59E0B"
        else:
            col = "#EF4444"
        code = r.get("weather_code")
        wlabel = WMO_LABELS.get(int(code), "—") if pd.notna(code) else "—"
        w_col = "#EF4444" if pd.notna(code) and code >= 95 else ("#38BDF8" if r.get("blocked") else "inherit")
        pp = r.get("precipitation_probability")
        pp_s = f"{pp:.0f}%" if pd.notna(pp) and pp > 0 else "&nbsp;"
        t_s = f"{r['temperature_2m']:.0f}°" if pd.notna(r.get("temperature_2m")) else "—"
        g = r.get("wind_gusts_10m")
        g_s = f"{r.get('wind_speed_10m', 0):.0f}" + (f"/<b>{g:.0f}</b>" if pd.notna(g) and g >= OUTLOOK_GUST_KMH else "")
        hour = "Now" if i == 0 else ts.strftime("%H")
        cells.append(
            f"""<div style="flex:1 1 0; min-width:44px; text-align:center; padding:8px 2px; border-radius:8px;
                background:{'rgba(255,255,255,0.06)' if i == 0 else 'transparent'};">
                <div style="font-size:0.7rem; opacity:0.6; font-weight:700;">{hour}</div>
                <div style="font-size:1.05rem; font-weight:800; color:{col}; margin:2px 0;">{'—' if pd.isna(v) else f'{v:.0f}'}</div>
                <div style="font-size:0.62rem; color:{w_col}; opacity:0.85; white-space:nowrap; overflow:hidden; text-overflow:ellipsis;" title="{wlabel}">{wlabel}</div>
                <div style="font-size:0.66rem; opacity:0.7;">{t_s}</div>
                <div style="font-size:0.62rem; opacity:0.55;" title="wind / gusts km/h">{g_s}</div>
                <div style="font-size:0.62rem; color:#38BDF8;">{pp_s}</div>
            </div>"""
        )
    legend = (
        f"PM2.5 µg/m³ (green ≤ {pm_limit:g}, amber ≤ {2 * pm_limit:g}) · sky · temp · wind km/h · rain chance"
    )
    strip = f"""
    <div style="border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:10px 10px 6px 10px; background:rgba(255,255,255,0.02);">
        <div style="display:flex; gap:2px;">{''.join(cells)}</div>
        <div style="font-size:0.66rem; opacity:0.5; margin-top:6px; padding-left:4px;">{legend}</div>
    </div>"""

    best = outlook["best"]
    if best:
        bc = OUTLOOK_COLORS[best["level"]]
        best_html = f"""
        <div style="border:1px solid {bc}66; background:{bc}14; border-radius:12px; padding:10px 14px; margin-bottom:8px;">
            <div style="font-size:0.72rem; font-weight:800; letter-spacing:0.04em; text-transform:uppercase; color:{bc};">{best['verdict']}</div>
            <div style="font-size:1.35rem; font-weight:800; margin:2px 0;">{best['when'] if best['level'] != 'danger' else '—'}</div>
            <div style="font-size:0.74rem; opacity:0.75;">{best['note']}</div>
        </div>"""
    else:
        best_html = ""
    rows = "".join(
        f"""<div style="display:flex; gap:8px; align-items:flex-start; margin:5px 0; font-size:0.8rem; line-height:1.35;">
            <span style="flex:0 0 8px; height:8px; margin-top:5px; border-radius:50%; background:{OUTLOOK_COLORS[lvl]};"></span>
            <span style="opacity:0.88;">{txt}</span></div>"""
        for lvl, txt in outlook["insights"]
    ) or "<div style='font-size:0.8rem; opacity:0.6;'>Nothing notable in the forecast.</div>"
    return strip, best_html + rows


@st.cache_data(ttl=1800, show_spinner=False)
def fetch_outdoor_daily_pm25(
    start_date: str, end_date: str, lat: float = OUTDOOR_LAT, lon: float = OUTDOOR_LON
) -> tuple[pd.Series, str]:
    """Daily mean outdoor PM2.5 per Warsaw-local day over [start_date, end_date] (naive date index).

    Measured values from the nearest GIOŚ station first; the Open-Meteo model only as fallback.
    Returns (series, source label).
    """
    try:
        for cand in _gios_nearest_pm_sensors(lat, lon):
            for sid in cand["pm25"]:
                try:
                    hourly = _gios_archival_hourly(sid, start_date, end_date)
                except Exception:
                    continue
                if len(hourly) >= 24:
                    daily = hourly.resample("1D").mean().dropna()
                    daily.index = daily.index.tz_localize(None)
                    return daily, f"GIOŚ · {cand['station']} ({cand['km']:.1f} km)"
    except Exception:
        pass

    url = (
        f"https://air-quality-api.open-meteo.com/v1/air-quality"
        f"?latitude={lat}&longitude={lon}"
        f"&hourly=pm2_5&start_date={start_date}&end_date={end_date}&timezone=Europe%2FWarsaw"
    )
    try:
        with urllib.request.urlopen(url, timeout=5) as r:
            hourly = json.loads(r.read().decode("utf-8")).get("hourly", {})
        times = hourly.get("time") or []
        vals = hourly.get("pm2_5") or []
        if not times or not vals:
            return pd.Series(dtype=float), ""
        s_ = pd.Series(vals, index=pd.to_datetime(times), dtype="float")
        return s_.resample("1D").mean().dropna(), "Open-Meteo model (GIOŚ unavailable)"
    except Exception:
        return pd.Series(dtype=float), ""


def compute_ijp_series(df: pd.DataFrame) -> pd.Series:
    """Compute Polish Air Quality Index (IJP 0–6) per timestamp across available pollutants."""
    sub_indices = []
    for col, cutoffs in IJP_CUTOFFS.items():
        if col in df.columns and df[col].notna().any():
            bins = [-np.inf] + cutoffs
            labels = list(range(len(cutoffs)))
            idx_s = pd.cut(df[col], bins=bins, labels=labels, right=True).astype("float")
            sub_indices.append(idx_s)
    if not sub_indices:
        return pd.Series(dtype=float)
    return pd.concat(sub_indices, axis=1).max(axis=1).dropna()


def ijp_legend_html(levels: list[dict]) -> str:
    """All 7 IJP classes with share, time and what the class means; empty classes are dimmed."""
    rows = []
    for lv in levels:
        num, name = lv["label"].split(" · ", 1)
        has = lv["pct"] > 0
        pct_txt = f"{lv['pct']:.1f}%" if lv["pct"] >= 0.1 else ("<0.1%" if has else "—")
        dur = _format_duration_minutes(lv["hours"] * 60.0) if has else ""
        bar_w = min(max(lv["pct"], 0.0), 100.0)
        rows.append(
            f"""
            <div style="display:grid; grid-template-columns:26px 1fr auto; gap:2px 10px; align-items:center;
                        padding:6px 0; border-bottom:1px solid rgba(148,163,184,0.10); opacity:{1.0 if has else 0.42};">
                <span style="width:22px; height:22px; border-radius:6px; background:{lv['color']}; color:#0B1220;
                             font-size:0.75rem; font-weight:800; display:flex; align-items:center; justify-content:center;">{num}</span>
                <span style="font-size:0.84rem; font-weight:700;">{name}</span>
                <span style="font-size:0.84rem; font-weight:700; text-align:right; white-space:nowrap;">
                    {pct_txt} <span style="font-weight:400; opacity:0.6;">{dur}</span>
                </span>
                <span></span>
                <span style="font-size:0.74rem; opacity:0.68; line-height:1.3;">{IJP_DESCRIPTIONS[lv['lvl']]}</span>
                <span style="width:72px; height:5px; border-radius:999px; background:rgba(148,163,184,0.16); overflow:hidden; justify-self:end;">
                    <span style="display:block; width:{bar_w:.1f}%; height:100%; background:{lv['color']};"></span>
                </span>
            </div>"""
        )
    return "".join(rows)


def build_ijp_charts(cur_df: pd.DataFrame) -> tuple[go.Figure | None, go.Figure | None, dict]:
    """Build the IJP (0–6) time-share donut and the daily mean/peak IJP bar chart."""
    ijp_s = compute_ijp_series(cur_df)
    if ijp_s.empty:
        return None, None, {}

    dt_h = (
        ijp_s.index.to_series()
        .diff()
        .dt.total_seconds()
        .div(3600.0)
        .clip(lower=0.0, upper=0.25)
        .fillna(1.0 / 60.0)
    )
    total_h = max(float(dt_h.sum()), 1e-6)

    levels = []
    for lvl, label, color in IJP_LEVELS:
        hrs = float(dt_h[ijp_s == float(lvl)].sum())
        levels.append({"lvl": lvl, "label": label, "color": color, "hours": hrs, "pct": hrs / total_h * 100.0})
    pcts = [lv["pct"] for lv in levels]
    dom = max(levels, key=lambda lv: lv["pct"])

    shown = [lv for lv in levels if lv["pct"] > 0]  # zero slices only clutter the ring
    dist_fig = go.Figure(
        data=[
            go.Pie(
                labels=[lv["label"] for lv in shown],
                values=[lv["pct"] for lv in shown],
                customdata=[_format_duration_minutes(lv["hours"] * 60.0) for lv in shown],
                text=[f"{lv['pct']:.0f}%" if lv["pct"] >= 4 else "" for lv in shown],
                textinfo="text",
                textposition="inside",
                insidetextorientation="horizontal",
                hole=0.6,
                sort=False,
                direction="clockwise",
                marker=dict(colors=[lv["color"] for lv in shown], line=dict(color="#0B1220", width=2)),
                hovertemplate="<b>IJP %{label}</b><br>Share: %{value:.1f}%<br>Time: %{customdata}<extra></extra>",
            )
        ]
    )
    dom_name = dom["label"].split(" · ", 1)[1]
    dist_fig.update_layout(
        height=370,
        margin=dict(l=10, r=10, t=10, b=10),
        showlegend=False,
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(0,0,0,0)",
        annotations=[
            dict(
                text=(
                    f"<span style='font-size:12px;color:#94A3B8'>Mostly</span><br>"
                    f"<b>{dom_name}</b><br>"
                    f"<span style='font-size:12px;color:#94A3B8'>{dom['pct']:.0f}% of the time</span>"
                ),
                x=0.5,
                y=0.5,
                font=dict(size=17, color=dom["color"]),
                showarrow=False,
            )
        ],
    )

    # Daily mean & peak IJP (0–6) bar chart
    daily_mean = ijp_s.resample("1D").mean().dropna()
    daily_peak = ijp_s.resample("1D").max().dropna()
    day_labels = [d.strftime("%d %b") for d in daily_mean.index]
    bar_colors = [
        IJP_LEVELS[min(max(int(round(v)), 0), 6)][2] for v in daily_mean.values
    ]
    level_names = [
        IJP_LEVELS[min(max(int(round(v)), 0), 6)][1] for v in daily_mean.values
    ]

    daily_fig = go.Figure()
    daily_fig.add_trace(
        go.Bar(
            x=day_labels,
            y=daily_mean.values,
            name="Daily mean IJP",
            marker=dict(color=bar_colors, line=dict(color="#0B1220", width=1)),
            customdata=np.column_stack([level_names, daily_peak.reindex(daily_mean.index).values]),
            hovertemplate=(
                "<b>%{x}</b><br>"
                "Mean IJP: %{y:.2f} (%{customdata[0]})<br>"
                "Peak IJP: %{customdata[1]:.0f}<extra></extra>"
            ),
        )
    )
    daily_fig.add_trace(
        go.Scatter(
            x=day_labels,
            y=daily_peak.reindex(daily_mean.index).values,
            mode="markers",
            name="Daily peak IJP",
            marker=dict(color="#F8FAFC", size=6, symbol="diamond", line=dict(color="#0B1220", width=1)),
            hoverinfo="skip",
        )
    )
    daily_fig.update_yaxes(
        range=[0, 6.3],
        tickmode="array",
        tickvals=[0, 1, 2, 3, 4, 5, 6],
        ticktext=["0 · Very Good", "1 · Good", "2 · Moderate", "3 · Sufficient", "4 · Bad", "5 · Very Bad", "6 · Hazardous"],
        gridcolor="rgba(148,163,184,0.12)",
        zeroline=False,
        tickfont=dict(size=10),
    )
    daily_fig.update_xaxes(tickfont=dict(size=11))
    daily_fig.update_layout(
        height=275,
        margin=dict(l=10, r=10, t=20, b=10),
        legend=dict(orientation="h", yanchor="bottom", y=1.02, x=0, font=dict(size=11)),
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(255,255,255,0.02)",
    )

    stats = {
        "mean_ijp": round(float(ijp_s.mean()), 2),
        "dominant_level": IJP_LEVELS[int(np.argmax(pcts))][1],
        "dominant_pct": round(float(max(pcts)), 1),
        "levels": levels,
        "good_pct": levels[0]["pct"] + levels[1]["pct"],
    }
    return dist_fig, daily_fig, stats


def compute_period_strip(cur_df: pd.DataFrame, prev_df: pd.DataFrame) -> dict:
    """Compute top compact KPI strip metrics and deltas vs previous period."""
    has_prev = len(prev_df) >= 30

    def _good_pct(d: pd.DataFrame) -> float | None:
        t_cols = [classify_series(d[c], c) for c in CORE_POLLUTANTS if c in d.columns and d[c].notna().any()]
        if not t_cols:
            return None
        return round(float((pd.concat(t_cols, axis=1).max(axis=1) == 0).mean() * 100.0), 1)

    def _avg(d: pd.DataFrame, col: str) -> float | None:
        if col not in d.columns or not d[col].notna().any():
            return None
        return round(float(d[col].dropna().mean()), 1)

    def _runtime_stats(d: pd.DataFrame) -> tuple[float | None, float | None, float | None]:
        if d.empty:
            return None, None, None
        dt_h = d.index.to_series().diff().dt.total_seconds().div(3600.0).clip(upper=0.25).fillna(0.0)
        act_h = (
            round(float((dt_h * (d["fpwr"].astype(str).str.upper() == "ON")).sum()), 1)
            if "fpwr" in d.columns
            else None
        )
        mst_h = (
            round(float((dt_h * (d["msta"].astype(str).str.upper() == "HUMD")).sum()), 1)
            if "msta" in d.columns
            else None
        )
        wat_l = round(mst_h * 0.21, 1) if mst_h is not None else None
        return act_h, mst_h, wat_l

    good_cur = _good_pct(cur_df)
    good_prev = _good_pct(prev_df) if has_prev else None
    pm25_cur = _avg(cur_df, "pm25_app")
    pm25_prev = _avg(prev_df, "pm25_app") if has_prev else None
    voc_cur = _avg(cur_df, "voc_app")
    voc_prev = _avg(prev_df, "voc_app") if has_prev else None

    active_h, mist_h, water_l = _runtime_stats(cur_df)
    prev_active_h, prev_mist_h, prev_water_l = _runtime_stats(prev_df) if has_prev else (None, None, None)

    refills = None
    if "wacd" in cur_df.columns:
        w_s = cur_df["wacd"].fillna("").astype(str).str.strip().str.upper()
        valid_w = w_s[w_s != ""]
        if not valid_w.empty:
            is_alert = valid_w != "NONE"
            refills = int(((~is_alert) & (is_alert.shift(1, fill_value=False))).sum())

    return {
        "has_prev": has_prev,
        "good_pct": good_cur,
        "good_delta": round(good_cur - good_prev, 1) if (good_cur is not None and good_prev is not None) else None,
        "pm25_avg": pm25_cur,
        "pm25_delta": round(pm25_cur - pm25_prev, 1) if (pm25_cur is not None and pm25_prev is not None) else None,
        "voc_avg": voc_cur,
        "voc_delta": round(voc_cur - voc_prev, 1) if (voc_cur is not None and voc_prev is not None) else None,
        "active_h": active_h,
        "active_delta": round(active_h - prev_active_h, 1) if (active_h is not None and prev_active_h is not None) else None,
        "mist_h": mist_h,
        "mist_delta": round(mist_h - prev_mist_h, 1) if (mist_h is not None and prev_mist_h is not None) else None,
        "water_l": water_l,
        "water_delta": round(water_l - prev_water_l, 1) if (water_l is not None and prev_water_l is not None) else None,
        "refills": refills,
    }


# Weekly report: per-metric threshold rules. Pollutants reuse the WHO/strict limits;
# humidity counts time outside the healthy band from Settings (hum_band()).
WEEKLY_METRICS = [
    ("pm25_app", "PM2.5", "µg/m³", 1),
    ("pm10_app", "PM10", "µg/m³", 1),
    ("voc_app", "VOC", "idx", 1),
    ("nox_app", "NO₂", "idx", 1),
    ("hcho_app", "HCHO", "mg/m³", 3),
    ("humidity_pct", "Humidity", "%", 0),
]
WEEKLY_MAX_GAP_H = 0.25  # gaps longer than 15 min are not counted as time (collector offline)


def _weekly_rule(col: str) -> tuple[str, str]:
    """Return (rule label, short threshold text) for a weekly metric."""
    if col == "humidity_pct":
        h_lo, h_hi = hum_band()
        return f"outside {h_lo:.0f}–{h_hi:.0f}%", f"{h_lo:.0f}–{h_hi:.0f}%"
    _, limit, label = strict_rule(col)
    return label, f"> {limit:g}"


def _weekly_flags(series: pd.Series, col: str) -> pd.Series:
    """Boolean series: True where the reading breaches the weekly threshold."""
    if col == "humidity_pct":
        h_lo, h_hi = hum_band()
        return (series < h_lo) | (series > h_hi)
    return series > alert_thresholds()[col]


def _sample_hours(index: pd.DatetimeIndex) -> pd.Series:
    """Duration (h) each sample represents: time since the previous sample, gaps capped to zero."""
    dt_h = index.to_series().diff().dt.total_seconds().div(3600.0)
    dt_h = dt_h.where(dt_h <= WEEKLY_MAX_GAP_H, 0.0).fillna(0.0)
    return dt_h


def compute_weekly_stats(d: pd.DataFrame) -> dict[str, dict]:
    """Per metric: mean, median, P95, max, hours beyond threshold, share of time, longest episode."""
    out: dict[str, dict] = {}
    if d.empty:
        return out
    dt_h = _sample_hours(d.index)
    for col, *_ in WEEKLY_METRICS:
        if col not in d.columns or not d[col].notna().any():
            continue
        s = d[col]
        valid = s.notna()
        flags = _weekly_flags(s, col) & valid
        covered_h = float(dt_h[valid].sum())
        above_h = float(dt_h[flags].sum())

        # Longest continuous breach: consecutive flagged samples with no gap > WEEKLY_MAX_GAP_H
        longest_h = 0.0
        if flags.any():
            gap_break = d.index.to_series().diff().dt.total_seconds().div(3600.0) > WEEKLY_MAX_GAP_H
            run_id = ((~flags) | gap_break).cumsum()
            longest_h = float(dt_h[flags].groupby(run_id[flags]).sum().max())

        vals = s.dropna()
        out[col] = {
            "mean": float(vals.mean()),
            "median": float(vals.median()),
            "p95": float(vals.quantile(0.95)),
            "max": float(vals.max()),
            "above_h": above_h,
            "above_pct": (above_h / covered_h * 100.0) if covered_h > 0 else None,
            "longest_h": longest_h,
        }
    return out


def build_weekly_hours_chart(d: pd.DataFrame) -> go.Figure | None:
    """Grouped bars: hours beyond threshold per day, one bar per metric."""
    if d.empty:
        return None
    dt_h = _sample_hours(d.index)
    palette = {
        "pm25_app": "#F97316",
        "pm10_app": "#EAB308",
        "voc_app": "#A78BFA",
        "nox_app": "#F472B6",
        "hcho_app": "#38BDF8",
        "humidity_pct": "#2DD4BF",
    }
    fig = go.Figure()
    any_trace = False
    for col, name, _, _ in WEEKLY_METRICS:
        if col not in d.columns or not d[col].notna().any():
            continue
        flags = _weekly_flags(d[col], col) & d[col].notna()
        daily = dt_h.where(flags, 0.0).resample("1D").sum()
        _, thr_txt = _weekly_rule(col)
        fig.add_trace(
            go.Bar(
                x=[t.strftime("%a %d %b") for t in daily.index],
                y=daily.values,
                name=f"{name} ({thr_txt})",
                marker=dict(color=palette.get(col, "#94A3B8")),
                hovertemplate=f"<b>%{{x}}</b><br>{name} {thr_txt}: %{{y:.1f}} h<extra></extra>",
            )
        )
        any_trace = True
    if not any_trace:
        return None
    fig.update_yaxes(title_text="hours", gridcolor="rgba(148,163,184,0.12)", zeroline=False, rangemode="tozero")
    fig.update_xaxes(tickfont=dict(size=11))
    fig.update_layout(
        barmode="group",
        height=300,
        margin=dict(l=10, r=10, t=30, b=10),
        legend=dict(orientation="h", yanchor="bottom", y=1.02, x=0, font=dict(size=11)),
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(255,255,255,0.02)",
    )
    return fig


def build_weekly_daily_dist_chart(d: pd.DataFrame, col: str) -> go.Figure | None:
    """Per-day median, P95 and max for one metric, with its threshold as a reference line."""
    if d.empty or col not in d.columns or not d[col].notna().any():
        return None
    s = d[col].dropna()
    grp = s.resample("1D")
    med, p95, mx = grp.median(), grp.quantile(0.95), grp.max()
    keep = med.notna()
    med, p95, mx = med[keep], p95[keep], mx[keep]
    days = [t.strftime("%a %d %b") for t in med.index]
    name, unit, dec = next((n, u, dc) for c, n, u, dc in WEEKLY_METRICS if c == col)

    fig = go.Figure()
    fig.add_trace(
        go.Bar(
            x=days,
            y=p95.values,
            name="P95",
            marker=dict(color="rgba(45,212,191,0.55)", line=dict(color="#2DD4BF", width=1)),
            hovertemplate=f"<b>%{{x}}</b><br>P95: %{{y:.{dec}f}} {unit}<extra></extra>",
        )
    )
    fig.add_trace(
        go.Scatter(
            x=days,
            y=med.values,
            mode="lines+markers",
            name="Median",
            line=dict(color="#E6EDF7", width=2),
            marker=dict(size=6),
            hovertemplate=f"<b>%{{x}}</b><br>Median: %{{y:.{dec}f}} {unit}<extra></extra>",
        )
    )
    fig.add_trace(
        go.Scatter(
            x=days,
            y=mx.values,
            mode="markers",
            name="Max",
            marker=dict(color="#F8FAFC", size=6, symbol="diamond-open"),
            hovertemplate=f"<b>%{{x}}</b><br>Max: %{{y:.{dec}f}} {unit}<extra></extra>",
        )
    )
    if col == "humidity_pct":
        for lvl in hum_band():
            fig.add_hline(y=lvl, line=dict(color="#F87171", width=1, dash="dash"))
    else:
        limit = alert_thresholds()[col]
        fig.add_hline(
            y=limit,
            line=dict(color="#F87171", width=1, dash="dash"),
            annotation_text=f"threshold {limit:g}",
            annotation_position="top left",
            annotation_font=dict(size=10, color="#F87171"),
        )
    fig.update_yaxes(title_text=unit, gridcolor="rgba(148,163,184,0.12)", zeroline=False, rangemode="tozero")
    fig.update_xaxes(tickfont=dict(size=11))
    fig.update_layout(
        height=300,
        margin=dict(l=10, r=10, t=30, b=10),
        legend=dict(orientation="h", yanchor="bottom", y=1.02, x=0, font=dict(size=11)),
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(255,255,255,0.02)",
    )
    return fig


def weekly_distribution_html(cur: dict[str, dict], prev: dict[str, dict]) -> str:
    """One range strip per metric (own scale): median→P95 bar, max whisker, threshold, last week's P95,
    plus P95 and hours-beyond figures. Replaces the dense percentile table as the primary view."""
    GOOD, WARN, BAD = "#4ADE80", "#FBBF24", "#F87171"
    h_lo, h_hi = hum_band()
    rows = []
    for col, name, unit, dec in WEEKLY_METRICS:
        st_c = cur.get(col)
        if not st_c:
            continue
        st_p = prev.get(col) or {}
        is_hum = col == "humidity_pct"
        thr = None if is_hum else alert_thresholds()[col]

        # Scale: humidity on a fixed 20–80 % track; pollutants from 0 to comfortably past max/threshold.
        if is_hum:
            lo, hi = 20.0, 80.0
        else:
            lo = 0.0
            hi = max(st_c["max"], thr * 1.6, st_p.get("p95", 0.0)) * 1.06
        pos = lambda v: min(max((v - lo) / (hi - lo) * 100.0, 0.0), 100.0)  # noqa: E731

        med, p95, vmax = st_c["median"], st_c["p95"], st_c["max"]
        if is_hum:
            bar_ok = h_lo <= med and p95 <= h_hi
            zone = (
                f'<div style="position:absolute; top:0; bottom:0; left:{pos(h_lo):.1f}%; width:{pos(h_hi) - pos(h_lo):.1f}%; '
                f'background:rgba(74,222,128,0.16);"></div>'
            )
            limit_marks = [(h_lo, f"{h_lo:.0f}%"), (h_hi, f"{h_hi:.0f}%")]
            limit_col = GOOD
            thr_lbl = f"healthy {h_lo:.0f}–{h_hi:.0f}%"
        else:
            bar_ok = p95 <= thr
            zone = (
                f'<div style="position:absolute; top:0; bottom:0; left:{pos(thr):.1f}%; right:0; background:rgba(248,113,113,0.20);"></div>'
            )
            limit_marks = [(thr, f"{thr:g}")]
            limit_col = BAD
            thr_lbl = f"limit &gt; {thr:g}"
        bar_col = GOOD if bar_ok else WARN
        fmt = lambda v: f"{v:.{dec}f}"  # noqa: E731

        # Limit lines sit above the track (not clipped by it), each with its value.
        limit_lines = "".join(
            f'<div style="position:absolute; top:3px; height:20px; left:{pos(v):.1f}%; border-left:1.5px dashed {limit_col};"></div>'
            f'<div style="position:absolute; top:-9px; left:{pos(v):.1f}%; transform:translateX(-50%); font-size:0.6rem; '
            f'font-weight:700; color:{limit_col};">{lbl}</div>'
            for v, lbl in limit_marks
        )
        prev_mark = ""
        if "p95" in st_p:
            prev_mark = (
                f'<div title="Last week P95: {fmt(st_p["p95"])}" style="position:absolute; top:50%; left:{pos(st_p["p95"]):.1f}%; '
                f'width:9px; height:9px; transform:translate(-50%,-50%) rotate(45deg); border:1.5px solid #CBD5E1; background:#0B1220;"></div>'
            )
        track = f"""
        <div style="position:relative; height:26px; margin:10px 6px 0;">
            <div style="position:absolute; top:9px; height:8px; left:0; right:0; border-radius:4px; background:rgba(148,163,184,0.10); overflow:hidden;">{zone}</div>
            <div style="position:absolute; top:12px; height:2px; left:{pos(med):.1f}%; width:{max(pos(vmax) - pos(med), 0):.1f}%; background:#94A3B8; opacity:0.55;"></div>
            <div style="position:absolute; top:7px; height:12px; width:2px; left:{pos(vmax):.1f}%; background:#94A3B8;"></div>
            <div style="position:absolute; top:8px; height:10px; left:{pos(med):.1f}%; width:{max(pos(p95) - pos(med), 1.2):.1f}%;
                        border-radius:4px; background:{bar_col}; box-shadow:0 0 0 2px #0B1220;"></div>
            <div style="position:absolute; top:13px; left:{pos(med):.1f}%; width:8px; height:8px; transform:translate(-50%,-50%);
                        border-radius:50%; background:#E6EDF7; box-shadow:0 0 0 2px #0B1220;"></div>
            {limit_lines}
            {prev_mark}
        </div>
        <div style="position:relative; height:12px; margin:0 6px; font-size:0.62rem; opacity:0.5;">
            <span style="position:absolute; left:0;">{fmt(lo) if not is_hum else "20%"}</span>
            <span style="position:absolute; right:0;">{fmt(hi) if not is_hum else "80%"}</span>
        </div>"""

        # P95 figure + delta
        p95_pill = (
            delta_pill_html(p95 - st_p["p95"], "", higher_is_better=None if is_hum else False, suffix="", decimals=dec)
            if "p95" in st_p
            else info_tag_html("no prior week")
        )
        # Hours beyond threshold
        above_h, share = st_c["above_h"], st_c["above_pct"]
        hrs_col = BAD if above_h >= 1.0 else (WARN if above_h > 0 else GOOD)
        share_w = min(share or 0.0, 100.0)
        hrs_pill = (
            delta_pill_html(above_h - st_p["above_h"], " h", higher_is_better=False, suffix="")
            if "above_h" in st_p
            else ""
        )
        longest = (
            f"longest {_format_duration_minutes(st_c['longest_h'] * 60.0)}" if st_c["longest_h"] > 0 else "never crossed"
        )
        tip = html_lib.escape(
            f"{name}: mean {fmt(st_c['mean'])} · median {fmt(med)} · P95 {fmt(p95)} · max {fmt(vmax)} {unit}"
            + (f" · last week P95 {fmt(st_p['p95'])}" if "p95" in st_p else "")
        )
        rows.append(
            f"""
            <div title="{tip}" style="display:grid; grid-template-columns:150px minmax(180px,1fr) 128px 190px; gap:14px; align-items:center;
                        padding:10px 4px; border-bottom:1px solid rgba(148,163,184,0.10);">
                <div>
                    <div style="font-weight:700; font-size:0.9rem;">{name} <span style="opacity:0.5; font-weight:500; font-size:0.72rem;">{unit}</span></div>
                    <div style="font-size:0.7rem; opacity:0.6;">{thr_lbl}</div>
                </div>
                <div>{track}</div>
                <div>
                    <div style="font-size:0.66rem; opacity:0.55; text-transform:uppercase; letter-spacing:0.05em;">P95</div>
                    <div style="display:flex; align-items:center; gap:6px;">
                        <span style="font-size:1.1rem; font-weight:800;">{fmt(p95)}</span>{p95_pill}
                    </div>
                </div>
                <div>
                    <div style="display:flex; align-items:baseline; gap:6px;">
                        <span style="font-size:1.0rem; font-weight:800; color:{hrs_col};">{above_h:.1f} h</span>
                        <span style="font-size:0.7rem; opacity:0.6;">{'outside band' if is_hum else 'above'}{f' · {share:.0f}%' if share else ''}</span>
                        {hrs_pill}
                    </div>
                    <div style="height:5px; border-radius:999px; background:rgba(148,163,184,0.14); margin:4px 0 3px; overflow:hidden;">
                        <div style="width:{share_w:.1f}%; min-width:{2 if above_h > 0 else 0}px; height:100%; background:{hrs_col};"></div>
                    </div>
                    <div style="font-size:0.66rem; opacity:0.55;">{longest}</div>
                </div>
            </div>"""
        )
    if not rows:
        return '<div style="opacity:0.6;">No metric data in this week.</div>'

    key = lambda swatch, txt: f'<span style="display:inline-flex; align-items:center; gap:6px; margin-right:16px;">{swatch}{txt}</span>'  # noqa: E731
    legend = (
        key(f'<span style="width:22px; height:9px; border-radius:4px; background:{GOOD};"></span>', "median → P95 (green: within limit, amber: P95 over it)")
        + key('<span style="width:8px; height:8px; border-radius:50%; background:#E6EDF7;"></span>', "median")
        + key('<span style="width:2px; height:11px; background:#94A3B8;"></span>', "max")
        + key(f'<span style="width:0; height:11px; border-left:1.5px dashed {BAD};"></span>', "limit")
        + key('<span style="width:8px; height:8px; transform:rotate(45deg); border:1.5px solid #CBD5E1;"></span>', "last week's P95")
    )
    return (
        '<div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:10px 16px 6px;">'
        f'<div style="font-size:0.72rem; opacity:0.7; padding:2px 4px 8px; display:flex; flex-wrap:wrap; row-gap:4px;">{legend}</div>'
        + "".join(rows)
        + "</div>"
    )


def weekly_stats_table_html(cur: dict[str, dict], prev: dict[str, dict]) -> str:
    """HTML table: one row per metric with distribution stats and hours beyond threshold."""
    head_cells = ["Metric", "Threshold", "Mean", "Median", "P95", "Max", "Hours beyond", "Share", "Longest episode"]
    th = "".join(
        f'<th style="text-align:{"left" if i < 2 else "right"}; padding:8px 10px; font-size:0.72rem; '
        f'font-weight:600; opacity:0.65; border-bottom:1px solid rgba(255,255,255,0.10); white-space:nowrap;">{h}</th>'
        for i, h in enumerate(head_cells)
    )
    rows = []
    for col, name, unit, dec in WEEKLY_METRICS:
        st_c = cur.get(col)
        if not st_c:
            continue
        st_p = prev.get(col) or {}
        _, thr_txt = _weekly_rule(col)

        def num(v, d=dec):
            return "—" if v is None or pd.isna(v) else f"{v:.{d}f}"

        # Delta pills only when a previous week exists; otherwise keep cells single-line.
        p95_pill = (
            "<br>" + delta_pill_html(
                st_c["p95"] - st_p["p95"], "",
                higher_is_better=None if col == "humidity_pct" else False,
                suffix="", decimals=dec,
            )
            if "p95" in st_p
            else ""
        )
        hrs_pill = (
            "<br>" + delta_pill_html(st_c["above_h"] - st_p["above_h"], " h", higher_is_better=False, suffix="")
            if "above_h" in st_p
            else ""
        )
        above_h = st_c["above_h"]
        hrs_color = "#F87171" if above_h >= 1.0 else ("#FBBF24" if above_h > 0 else "#4ADE80")
        share = "—" if st_c["above_pct"] is None else f"{st_c['above_pct']:.1f}%"
        longest = _format_duration_minutes(st_c["longest_h"] * 60.0) if st_c["longest_h"] > 0 else "—"
        td = 'style="text-align:right; padding:8px 10px; white-space:nowrap;"'
        rows.append(
            f"""<tr style="border-bottom:1px solid rgba(255,255,255,0.05);">
            <td style="padding:8px 10px; font-weight:700; white-space:nowrap;">{name} <span style="opacity:0.5; font-weight:500; font-size:0.75rem;">{unit}</span></td>
            <td style="padding:8px 10px; opacity:0.7; font-size:0.8rem; white-space:nowrap;">{thr_txt}</td>
            <td {td}>{num(st_c['mean'])}</td>
            <td {td}>{num(st_c['median'])}</td>
            <td {td}><b>{num(st_c["p95"])}</b>{p95_pill}</td>
            <td {td}>{num(st_c['max'])}</td>
            <td {td}><b style="color:{hrs_color};">{above_h:.1f} h</b>{hrs_pill}</td>
            <td {td}>{share}</td>
            <td {td}>{longest}</td>
            </tr>"""
        )
    if not rows:
        return '<div style="opacity:0.6;">No metric data in this week.</div>'
    return (
        '<div style="overflow-x:auto; background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); '
        'border-radius:12px; padding:4px 6px;">'
        '<table style="width:100%; border-collapse:collapse; font-size:0.88rem; font-variant-numeric:tabular-nums;">'
        f"<thead><tr>{th}</tr></thead><tbody>{''.join(rows)}</tbody></table></div>"
    )


# One color scale for particulate matter in every heatmap: green (clean) → red (polluted),
# anchored at 0 so the same color always means the same concentration.
PM_COLORSCALE = [
    [0.0, "#166534"],
    [0.25, "#22C55E"],
    [0.5, "#EAB308"],
    [0.75, "#F97316"],
    [1.0, "#EF4444"],
]
PM_SCALE_MAX = {"pm25_app": 35.0, "pm10_app": 50.0}  # minimum top of the scale (µg/m³)


def build_calendar_heatmap(cur_df: pd.DataFrame) -> go.Figure:
    """Build a Day-of-Week x Week calendar heatmap colored by daily mean PM2.5."""
    days_idx = pd.date_range(cur_df.index.min().normalize(), cur_df.index.max().normalize(), freq="1D")
    daily_pm = cur_df["pm25_app"].resample("1D").mean() if "pm25_app" in cur_df.columns else pd.Series(dtype=float)
    daily_pm_max = cur_df["pm25_app"].resample("1D").max() if "pm25_app" in cur_df.columns else pd.Series(dtype=float)

    t_cols = [classify_series(cur_df[c], c) for c in CORE_POLLUTANTS if c in cur_df.columns and cur_df[c].notna().any()]
    if t_cols:
        good_s = (pd.concat(t_cols, axis=1).max(axis=1) == 0).astype(float).resample("1D").mean() * 100.0
    else:
        good_s = pd.Series(dtype=float)

    dt_h = cur_df.index.to_series().diff().dt.total_seconds().div(3600.0).clip(upper=0.25).fillna(0.0)
    mist_daily = (
        (dt_h * (cur_df["msta"].astype(str).str.upper() == "HUMD")).resample("1D").sum()
        if "msta" in cur_df.columns
        else pd.Series(dtype=float)
    )

    first_monday = days_idx[0] - pd.Timedelta(days=days_idx[0].weekday())
    n_weeks = ((days_idx[-1] - first_monday).days // 7) + 1

    z = np.full((n_weeks, 7), np.nan)
    text_grid = [["" for _ in range(7)] for _ in range(n_weeks)]
    hover_grid = [["" for _ in range(7)] for _ in range(n_weeks)]
    week_labels = [
        (first_monday + pd.Timedelta(weeks=w)).strftime("%d %b") for w in range(n_weeks)
    ]

    for d in days_idx:
        w = (d - first_monday).days // 7
        dow = d.weekday()
        d_key = d
        pm_val = float(daily_pm.get(d_key, np.nan))
        pm_mx = float(daily_pm_max.get(d_key, np.nan))
        gd = float(good_s.get(d_key, np.nan))
        mh = float(mist_daily.get(d_key, 0.0)) if d_key in mist_daily.index else 0.0

        text_grid[w][dow] = d.strftime("%d")
        if pd.notna(pm_val):
            z[w, dow] = pm_val
            hover_grid[w][dow] = (
                f"<b>{d.strftime('%a %d %b %Y')}</b><br>"
                f"Mean PM2.5: {pm_val:.1f} µg/m³<br>"
                f"Peak PM2.5: {pm_mx:.1f} µg/m³<br>"
                f"Good AQI: {gd:.1f}%<br>"
                f"Mist: {mh:.1f} h"
            )
        else:
            hover_grid[w][dow] = f"<b>{d.strftime('%a %d %b %Y')}</b><br>No data"

    fig = go.Figure(
        data=go.Heatmap(
            z=z,
            x=["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"],
            y=week_labels,
            text=text_grid,
            texttemplate="%{text}",
            hovertext=hover_grid,
            hoverinfo="text",
            colorscale=PM_COLORSCALE,
            zmin=0,
            zmax=max(PM_SCALE_MAX["pm25_app"], float(np.nanmax(z)) if np.isfinite(z).any() else 0.0),
            colorbar=dict(title="µg/m³"),
            xgap=4,
            ygap=4,
        )
    )
    fig.update_yaxes(autorange="reversed")
    fig.update_layout(
        height=max(240, 48 * n_weeks + 60),
        margin=dict(l=10, r=10, t=10, b=10),
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(255,255,255,0.02)",
    )
    return fig


ROUTINE_METRIC_OPTIONS = {
    "pm25_app": ("PM2.5 (µg/m³)", "µg/m³", PM_COLORSCALE, ".1f"),
    "pm10_app": ("PM10 (µg/m³)", "µg/m³", PM_COLORSCALE, ".1f"),
    "voc_app": ("VOC (index)", "index", "YlOrRd", ".1f"),
    "nox_app": ("NO₂ (index)", "index", "YlOrRd", ".1f"),
    "hcho_app": ("Formaldehyde (mg/m³)", "mg/m³", "Viridis", ".3f"),
    "temp_c": ("Temperature (°C)", "°C", "RdYlBu_r", ".1f"),
    "humidity_pct": ("Humidity (%)", "%", "Blues", ".0f"),
    "mist_pct": ("Humidifier mist (%)", "%", "Teal", ".0f"),
    "fan_speed_num": ("Fan speed (1–10)", "lvl", "Purples", ".1f"),
}


def build_routine_heatmap(cur_df: pd.DataFrame, col: str) -> go.Figure:
    """Build a 7x24 (Day of Week x Hour) heatmap across all sensor & device metrics."""
    label, unit, cscale, fmt_spec = ROUTINE_METRIC_OPTIONS.get(
        col, (METRICS.get(col, col), UNITS.get(col, ""), "Viridis", ".1f")
    )

    if col == "mist_pct":
        if "msta" in cur_df.columns:
            s = (cur_df["msta"].astype(str).str.upper() == "HUMD").astype(float) * 100.0
        else:
            s = pd.Series(dtype=float)
    elif col == "fan_speed_num":
        if "fnsp" in cur_df.columns:
            s = pd.to_numeric(cur_df["fnsp"], errors="coerce").dropna()
        else:
            s = pd.Series(dtype=float)
    else:
        s = pd.to_numeric(cur_df[col], errors="coerce").dropna() if col in cur_df.columns else pd.Series(dtype=float)

    tmp = pd.DataFrame({"val": s, "dow": s.index.day_of_week, "hour": s.index.hour})
    piv = tmp.pivot_table(index="dow", columns="hour", values="val", aggfunc="mean")
    piv = piv.reindex(index=range(7), columns=range(24))
    dow_names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

    hover_grid = [["" for _ in range(24)] for _ in range(7)]
    for r_i, d_name in enumerate(dow_names):
        for c_i in range(24):
            val = piv.iloc[r_i, c_i]
            if pd.notna(val):
                hover_grid[r_i][c_i] = f"<b>{d_name} {c_i:02d}:00</b><br>{label}: {val:{fmt_spec}} {unit}"
            else:
                hover_grid[r_i][c_i] = f"<b>{d_name} {c_i:02d}:00</b><br>No data"

    fig = go.Figure(
        data=go.Heatmap(
            z=piv.values,
            x=[f"{h:02d}:00" for h in range(24)],
            y=dow_names,
            hovertext=hover_grid,
            hoverinfo="text",
            colorscale=cscale,
            colorbar=dict(title=unit),
            hoverongaps=False,
            **(
                dict(zmin=0, zmax=max(PM_SCALE_MAX[col], float(np.nanmax(piv.values)) if piv.notna().any().any() else 0.0))
                if col in PM_SCALE_MAX
                else {}
            ),
        )
    )
    fig.update_yaxes(autorange="reversed")
    fig.update_layout(
        height=280,
        margin=dict(l=10, r=10, t=10, b=10),
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(255,255,255,0.02)",
    )
    return fig


def evaluate_ventilation(
    indoor_pm25: float | None,
    outdoor: dict | None,
    dew_comfort: tuple[float, float],
) -> dict:
    """Compare indoor vs outdoor PM2.5 and dew point to produce a ventilation decision."""
    if not outdoor or outdoor.get("pm25") is None or indoor_pm25 is None or pd.isna(indoor_pm25):
        return {
            "label": "Outdoor unavailable",
            "color": "#94A3B8",
            "reason": "GIOŚ & Open-Meteo unreachable or indoor PM2.5 missing",
            "pm25_delta": None,
        }

    out_pm25 = outdoor["pm25"]
    delta = indoor_pm25 - out_pm25
    dp = outdoor.get("dew_point_c")

    if out_pm25 > max(indoor_pm25, 15.0):
        return {
            "label": "Keep closed (recirculate)",
            "color": "#EF4444",
            "reason": f"Outdoor PM2.5 is higher ({out_pm25:.0f} vs {indoor_pm25:.0f} µg/m³)",
            "pm25_delta": delta,
        }

    if out_pm25 < indoor_pm25 or out_pm25 <= 12.0:
        if dp is not None and (dp < dew_comfort[0] - 4.0 or dp > dew_comfort[1] + 2.0):
            return {
                "label": "Brief airing OK",
                "color": "#F59E0B",
                "reason": f"Cleaner air outside, but dew point ({dp:.1f} °C) shifts humidity",
                "pm25_delta": delta,
            }
        return {
            "label": "Ventilation recommended",
            "color": "#22C55E",
            "reason": f"Outdoor air is cleaner ({out_pm25:.0f} vs {indoor_pm25:.0f} µg/m³)",
            "pm25_delta": delta,
        }

    return {
        "label": "Keep closed (recirculate)",
        "color": "#F59E0B",
        "reason": f"Indoor air is cleaner ({indoor_pm25:.0f} vs {out_pm25:.0f} µg/m³)",
        "pm25_delta": delta,
    }


def airflow_text(last: pd.Series) -> tuple[str, str]:
    """(value, subtitle) for the airflow-direction card. fdir ON = front jet, OFF = back (diffused)."""
    raw = str(last.get("fdir", "")).strip().upper() if pd.notna(last.get("fdir")) else ""
    if raw == "ON":
        return "Front", "Cooling jet towards you"
    if raw == "OFF":
        return "Back", "Diffused, no draught"
    return "—", "Not reported yet"


def oscillation_text(last: pd.Series) -> tuple[str, str]:
    """(value, subtitle) for the oscillation card from oson / ancp / osal / osau."""
    def raw(k):
        v = last.get(k)
        return str(v).strip().upper() if pd.notna(v) else ""

    oson, preset = raw("oson"), raw("ancp")
    lo = pd.to_numeric(last.get("osal"), errors="coerce")
    hi = pd.to_numeric(last.get("osau"), errors="coerce")
    if not oson:
        return "—", "Not reported yet"
    if oson != "ON":
        return "Off", "Fixed direction"
    if preset == "BRZE":
        return "Breeze", "Natural breeze pattern"
    if preset.isdigit():
        span = int(preset)
        mid = f" around {(lo + hi) / 2:.0f}°" if pd.notna(lo) and pd.notna(hi) and lo != hi else ""
        return f"{span}°", f"Preset sweep{mid}"
    if pd.notna(lo) and pd.notna(hi):
        return f"{abs(hi - lo):.0f}°", f"Custom {lo:.0f}°–{hi:.0f}°"
    return "On", "Oscillating"


def estimate_ach(pwr: str, fnsp: str, room_volume_m3: float, nmod: str = "") -> tuple[str, str]:
    """Estimate Air Changes per Hour (ACH) and full-exchange time from fan speed, night mode, and room volume."""
    if str(pwr).upper() != "ON":
        return "0.0 ACH", "Purifier standby (OFF)"
    vol = max(float(room_volume_m3), 1.0)
    fnsp_clean = str(fnsp).strip().upper()
    night_on = str(nmod).strip().upper() == "ON"
    if fnsp_clean == "AUTO":
        max_spd = 4 if night_on else 10
        lo = DYSON_PH2_FLOW_M3H[1] / vol
        hi = DYSON_PH2_FLOW_M3H[max_spd] / vol
        mode_lbl = "AUTO · Night (max 4)" if night_on else "AUTO speed"
        return f"{lo:.1f}–{hi:.1f} ACH", f"{mode_lbl} · {vol:.0f} m³ room"
    try:
        speed = int(float(fnsp_clean))
    except ValueError:
        return "—", "Speed unknown"
    speed = max(1, min(10, speed))
    flow = DYSON_PH2_FLOW_M3H[speed]
    ach = flow / vol
    exch_min = 60.0 / ach
    return f"{ach:.1f} ACH", f"{flow:.0f} m³/h · ~{exch_min:.0f} min/exchange"


def classify_series(series: pd.Series, col: str) -> pd.Series:
    cutoffs = DYSON_CUTOFFS[col]
    bins = [-np.inf] + cutoffs
    labels = list(range(len(cutoffs)))
    return pd.cut(series, bins=bins, labels=labels, right=False).astype("float")


def severity_score(val: float, col: str) -> tuple[int, float]:
    if pd.isna(val):
        return -1, -1.0
    cutoffs = DYSON_CUTOFFS[col]
    low = 0.0
    for idx, high in enumerate(cutoffs):
        if val < high:
            span = (high - low) if np.isfinite(high) else max(low, 1.0)
            progress = min(max((val - low) / span, 0.0), 0.999)
            return idx, idx + progress
        low = high
    return len(cutoffs) - 1, float(len(cutoffs))


def format_val(col: str, val: float) -> str:
    if pd.isna(val):
        return "—"
    if col == "hcho_app":
        return f"{val:.3f}"
    if col in ("voc_app", "nox_app"):
        return f"{int(math.floor(val))} <span style='font-size:0.85rem;opacity:0.7;'>({val:.1f})</span>"
    return f"{val:.0f}"


def fmt_raw(v) -> str:
    if pd.isna(v):
        return "—"
    if isinstance(v, float) and v.is_integer():
        return str(int(v))
    return str(v)


def pollutant_bar_position(val: float, col: str) -> float:
    if pd.isna(val) or val <= 0:
        return 0.0
    c = DYSON_CUTOFFS[col]
    if val < c[0]:
        return (val / c[0]) * 35.0
    if val < c[1]:
        return 35.0 + ((val - c[0]) / (c[1] - c[0])) * 25.0
    if val < c[2]:
        return 60.0 + ((val - c[1]) / (c[2] - c[1])) * 20.0
    top_cap = c[3] if (len(c) > 3 and np.isfinite(c[3])) else c[2] * 1.5
    return min(80.0 + ((val - c[2]) / max(top_cap - c[2], 1e-6)) * 20.0, 99.0)


def pollutant_card_html(item: dict, spark_html: str = "", range_label: str = "") -> str:
    pos = pollutant_bar_position(item["val"], item["col"])
    tier_name, tier_color, _ = (
        TIERS[item["tier_idx"]] if item["tier_idx"] >= 0 else ("Unknown", "#94A3B8", "")
    )
    good_max = DYSON_CUTOFFS[item["col"]][0]
    good_label = f"<{good_max:.3f}" if item["col"] == "hcho_app" else f"<{good_max:g}"

    trend_block = ""
    if spark_html:
        trend_block = f"""
        <div style="margin-top:10px; padding-top:8px; border-top:1px solid rgba(255,255,255,0.07);">
            <div style="display:flex; justify-content:space-between; font-size:0.67rem; opacity:0.55; margin-bottom:2px;">
                <span>Trend</span>
                <span>{range_label}</span>
            </div>
            {spark_html}
        </div>
        """

    return f"""
    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; min-height:132px; display:flex; flex-direction:column; justify-content:space-between;">
        <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:4px;">
            <span style="font-size:0.85rem; font-weight:600; opacity:0.85;">{item['name']}</span>
            <span style="font-size:0.72rem; font-weight:700; color:{tier_color}; background:rgba(255,255,255,0.06); padding:2px 8px; border-radius:999px;">{tier_name}</span>
        </div>
        <div style="font-size:1.55rem; font-weight:700; line-height:1.2; margin-bottom:10px;">
            {item['display']} <span style="font-size:0.78rem; font-weight:400; opacity:0.6;">{UNITS[item['col']]}</span>
        </div>
        <div style="position:relative; height:10px; border-radius:999px; background:linear-gradient(90deg, #22C55E 0%, #22C55E 33%, #EAB308 37%, #EAB308 58%, #F97316 62%, #F97316 78%, #EF4444 82%, #EF4444 100%);">
            <div style="position:absolute; left:calc({pos:.1f}% - 7px); top:-3px; width:16px; height:16px; border-radius:50%; background:#FFFFFF; border:3px solid #0B1220; box-shadow:0 0 6px rgba(0,0,0,0.8);"></div>
        </div>
        <div style="display:flex; justify-content:space-between; font-size:0.70rem; opacity:0.55; margin-top:5px;">
            <span>0</span>
            <span>Good {good_label}</span>
            <span>High</span>
        </div>
        {trend_block}
    </div>
    """


def climate_bar_html(
    title: str,
    val: float,
    unit: str,
    scale_min: float,
    scale_max: float,
    opt_low: float,
    opt_high: float,
    status_text: str,
    subtitle: str,
    target_val: float | None = None,
    icon_name: str | None = None,
    spark_html: str = "",
    range_label: str = "",
) -> str:
    def to_pct(x: float) -> float:
        return float(np.clip((x - scale_min) / (scale_max - scale_min) * 100.0, 0.0, 100.0))

    dot_pct = to_pct(val)
    band_left = to_pct(opt_low)
    band_width = max(to_pct(opt_high) - band_left, 2.0)
    in_range = opt_low <= val <= opt_high
    badge_color = "#22C55E" if in_range else "#F59E0B"
    icon_html = f"{svg(icon_name, 16)} " if icon_name else ""

    target_marker = ""
    if target_val is not None and pd.notna(target_val):
        t_pct = to_pct(float(target_val))
        target_marker = f"""<div title="Purifier target: {target_val:.0f}{unit}" style="position:absolute; left:calc({t_pct:.1f}% - 1px); top:-4px; width:2px; height:18px; background:#38BDF8; z-index:2;"></div>"""

    val_str = f"{val:.1f}" if unit == "°C" else f"{val:.0f}"

    trend_block = ""
    if spark_html:
        trend_block = f"""
        <div style="margin-top:10px; padding-top:8px; border-top:1px solid rgba(255,255,255,0.07);">
            <div style="display:flex; justify-content:space-between; font-size:0.68rem; opacity:0.55; margin-bottom:2px;">
                <span>Trend</span>
                <span>{range_label}</span>
            </div>
            {spark_html}
        </div>
        """

    return f"""
    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; min-height:132px; display:flex; flex-direction:column; justify-content:space-between;">
        <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:4px;">
            <span style="display:inline-flex; align-items:center; gap:7px; font-size:0.88rem; font-weight:600; opacity:0.9;">{icon_html}{title}</span>
            <span style="font-size:0.73rem; font-weight:700; color:{badge_color}; background:rgba(255,255,255,0.06); padding:2px 8px; border-radius:999px;">{status_text}</span>
        </div>
        <div style="display:flex; align-items:baseline; gap:10px; margin-bottom:10px;">
            <span style="font-size:1.6rem; font-weight:700;">{val_str}{unit}</span>
            <span style="font-size:0.8rem; opacity:0.68;">{subtitle}</span>
        </div>
        <div style="position:relative; height:10px; border-radius:999px; background:rgba(148,163,184,0.22);">
            <div style="position:absolute; left:{band_left:.1f}%; width:{band_width:.1f}%; top:0; height:10px; border-radius:999px; background:rgba(34,197,94,0.55); border:1px solid #22C55E;"></div>
            {target_marker}
            <div style="position:absolute; left:calc({dot_pct:.1f}% - 7px); top:-3px; width:16px; height:16px; border-radius:50%; background:#FFFFFF; border:3px solid #0B1220; box-shadow:0 0 6px rgba(0,0,0,0.8); z-index:3;"></div>
        </div>
        <div style="display:flex; justify-content:space-between; font-size:0.70rem; opacity:0.55; margin-top:5px;">
            <span>{scale_min:g}{unit}</span>
            <span style="color:#4ADE80; opacity:0.95;">Optimal: {opt_low:.0f}–{opt_high:.0f}{unit}</span>
            <span>{scale_max:g}{unit}</span>
        </div>
        {trend_block}
    </div>
    """


def predict_filter_life(df: pd.DataFrame) -> dict:
    hflr_s = (
        pd.to_numeric(df["hflr"], errors="coerce").dropna()
        if "hflr" in df.columns
        else pd.Series(dtype=float)
    )
    if hflr_s.empty:
        return {"valid": False}

    diffs = hflr_s.diff()
    resets = diffs[diffs > 5].index
    if len(resets) > 0:
        hflr_s = hflr_s.loc[resets[-1]:]

    current_pct = float(hflr_s.iloc[-1])

    if "fpwr" in df.columns:
        sub = df.loc[hflr_s.index[0]:]
        dt_hours = (
            sub.index.to_series().diff().dt.total_seconds().div(3600.0).clip(upper=0.25).fillna(0.0)
        )
        on_mask = sub["fpwr"].astype(str).str.upper() == "ON"
        active_hours_total = float((dt_hours * on_mask).sum())
        span_days = max((sub.index[-1] - sub.index[0]).total_seconds() / 86400.0, 1.0 / 24.0)
        daily_on_hours = active_hours_total / span_days
    else:
        daily_on_hours = 12.0

    effective_daily_hours = daily_on_hours if daily_on_hours >= 0.5 else 12.0
    runtime_note = (
        f"{daily_on_hours:.1f} h/day active"
        if daily_on_hours >= 0.5
        else "12.0 h/day assumed (low runtime)"
    )

    baseline_hours_per_pct = DYSON_RATED_FILTER_HOURS / 100.0
    levels = sorted(hflr_s.unique(), reverse=True)

    if len(levels) >= 3:
        first_seen = {lvl: hflr_s[hflr_s == lvl].index.min() for lvl in levels}
        t_start, t_end = first_seen[levels[1]], first_seen[levels[-1]]
        step_df = df.loc[t_start:t_end]
        dt_h = (
            step_df.index.to_series()
            .diff()
            .dt.total_seconds()
            .div(3600.0)
            .clip(upper=0.25)
            .fillna(0.0)
        )
        on_h = (
            float((dt_h * (step_df["fpwr"].astype(str).str.upper() == "ON")).sum())
            if "fpwr" in step_df.columns
            else (t_end - t_start).total_seconds() / 3600.0
        )
        pct_dropped = levels[1] - levels[-1]
        hours_per_pct = max(on_h / pct_dropped, 1.0)
        mode = f"Calibrated ({pct_dropped:.0f}% drop measured: {hours_per_pct:.1f} active h/%)"
    elif len(levels) == 2:
        t_drop = hflr_s[hflr_s == levels[-1]].index.min()
        step_df = df.loc[hflr_s.index[0]:t_drop]
        dt_h = (
            step_df.index.to_series()
            .diff()
            .dt.total_seconds()
            .div(3600.0)
            .clip(upper=0.25)
            .fillna(0.0)
        )
        on_h = (
            float((dt_h * (step_df["fpwr"].astype(str).str.upper() == "ON")).sum())
            if "fpwr" in step_df.columns
            else (t_drop - hflr_s.index[0]).total_seconds() / 3600.0
        )
        hours_per_pct = max(on_h, baseline_hours_per_pct)
        mode = "Calibrating (1 drop seen; refining on next % step)"
    else:
        hours_per_pct = baseline_hours_per_pct
        mode = "Baseline model (4,380 h rated life; auto-calibrates on first 1% drop)"

    rem_active_hours = current_pct * hours_per_pct
    rem_days = rem_active_hours / effective_daily_hours
    est_date = df.index[-1] + timedelta(days=rem_days)

    return {
        "valid": True,
        "pct": current_pct,
        "rem_hours": rem_active_hours,
        "rem_days": rem_days,
        "est_date": est_date.strftime("%d %b %Y"),
        "runtime_note": runtime_note,
        "mode": mode,
    }


IDLE_CLSC_CODES = {"", "NONE", "OFF", "CLNO", "CLCM", "INV", "NAN"}


def predict_deep_clean(df: pd.DataFrame) -> dict:
    """Predict next deep clean using wath cycle length and detect live 60-min descaling countdown (cdrr/clsc)."""
    last = df.iloc[-1]
    clsc_raw = str(last.get("clsc", "")).strip() if pd.notna(last.get("clsc")) else ""
    clsc_up = clsc_raw.upper()
    cdrr_num = pd.to_numeric(last.get("cdrr"), errors="coerce") if "cdrr" in df.columns else np.nan
    cdrr_min = int(cdrr_num) if pd.notna(cdrr_num) else None

    is_active = (clsc_up not in IDLE_CLSC_CODES) or (cdrr_min is not None and 0 < cdrr_min < 60)

    cltr_s = (
        pd.to_numeric(df["cltr"], errors="coerce").dropna()
        if "cltr" in df.columns
        else pd.Series(dtype=float)
    )
    if cltr_s.empty and not is_active:
        return {"valid": False}

    wath_s = (
        pd.to_numeric(df["wath"], errors="coerce").dropna()
        if "wath" in df.columns
        else pd.Series(dtype=float)
    )
    wath_valid = wath_s[wath_s > 0]
    wath_val = float(wath_valid.iloc[-1]) if not wath_valid.empty else None

    if is_active:
        rem_min = cdrr_min if (cdrr_min is not None and 0 <= cdrr_min <= 60) else 60
        pct = min(max((rem_min / 60.0) * 100.0, 0.0), 100.0)
        finish_ts = df.index[-1] + timedelta(minutes=rem_min)
        stage_lbl = clsc_raw if clsc_up not in IDLE_CLSC_CODES else "Descaling"
        cycle_note = f" · {int(cltr_s.iloc[-1])}h cycle" if not cltr_s.empty else ""
        return {
            "valid": True,
            "active": True,
            "cdrr_min": rem_min,
            "pct": pct,
            "finish_time": finish_ts.strftime("%H:%M"),
            "stage": stage_lbl,
            "cycle_note": cycle_note,
            "color": "#38BDF8",
        }

    diffs = cltr_s.diff()
    resets = diffs[diffs > 50].index
    if len(resets) > 0:
        cltr_s = cltr_s.loc[resets[-1]:]

    current_h = float(cltr_s.iloc[-1])
    cycle_total = wath_val if wath_val is not None else max(1350.0, float(cltr_s.max()))
    cycle_total = max(cycle_total, current_h, 1.0)

    sub = df.loc[cltr_s.index[0]:]
    span_seconds = (sub.index[-1] - sub.index[0]).total_seconds()
    span_days = max(span_seconds / 86400.0, 1.0 / 24.0)

    dt_hours = (
        sub.index.to_series()
        .diff()
        .dt.total_seconds()
        .div(3600.0)
        .clip(upper=0.25)
        .fillna(0.0)
    )
    mist_mask = (
        (sub["msta"].astype(str).str.upper() == "HUMD")
        if "msta" in sub.columns
        else pd.Series(False, index=sub.index)
    )
    mist_hours_total = float((dt_hours * mist_mask).sum())
    daily_mist_hours = mist_hours_total / span_days if span_days > 0 else 0.0

    levels = sorted(cltr_s.unique(), reverse=True)
    if len(levels) >= 3:
        first_val = levels[1]
        last_val = levels[-1]
        t_start = cltr_s[cltr_s == first_val].index[0]
        t_end = cltr_s[cltr_s == last_val].index[0]
        wall_hours = (t_end - t_start).total_seconds() / 3600.0
        cltr_dropped = first_val - last_val
        if cltr_dropped > 0 and wall_hours > 0:
            wall_hours_per_cltr_hour = wall_hours / cltr_dropped
            mode = f"Calibrated ({cltr_dropped:.0f}h drop)"
        else:
            wall_hours_per_cltr_hour = 1.0 / max(daily_mist_hours / 24.0, 0.01)
            mode = "Duty-cycle estimate"
    elif len(levels) == 2:
        first_val = levels[0]
        last_val = levels[-1]
        t_start = cltr_s[cltr_s == first_val].index[0]
        t_end = cltr_s[cltr_s == last_val].index[0]
        wall_hours = (t_end - t_start).total_seconds() / 3600.0
        cltr_dropped = first_val - last_val
        if cltr_dropped > 0 and wall_hours > 0:
            wall_hours_per_cltr_hour = wall_hours / cltr_dropped
            mode = f"Calibrated ({cltr_dropped:.0f}h drop)"
        else:
            wall_hours_per_cltr_hour = 1.0 / max(daily_mist_hours / 24.0, 0.01)
            mode = "Duty-cycle estimate"
    elif daily_mist_hours >= 0.5:
        duty = daily_mist_hours / 24.0
        wall_hours_per_cltr_hour = 1.0 / duty
        mode = f"Duty-cycle ({daily_mist_hours:.1f}h/d)"
    else:
        wall_hours_per_cltr_hour = 24.0 / 12.0
        mode = "Baseline (12h/d assumed)"

    rem_wall_hours = min(current_h * wall_hours_per_cltr_hour, 24.0 * 3650.0)
    rem_days = rem_wall_hours / 24.0
    est_date = df.index[-1] + timedelta(hours=float(rem_wall_hours))
    pct = min((current_h / cycle_total) * 100.0, 100.0)

    if rem_days <= 3:
        color = "#EF4444"
    elif rem_days <= 14:
        color = "#F59E0B"
    else:
        color = "#2DD4BF"

    return {
        "valid": True,
        "active": False,
        "current_h": current_h,
        "cycle_total": cycle_total,
        "pct": pct,
        "rem_wall_hours": rem_wall_hours,
        "rem_days": rem_days,
        "est_date": est_date.strftime("%d %b %Y"),
        "daily_mist_hours": daily_mist_hours,
        "color": color,
        "mode": mode,
    }


def rough_when(today, est_ts) -> str:
    """Part of the day instead of an exact time (a prediction is not minute-accurate). Mirrors roughWhen in Predictions.kt."""
    h = est_ts.hour
    day = (est_ts - timedelta(hours=5)).date() if h < 5 else est_ts.date()
    part = "night" if h < 5 else "morning" if h < 11 else "around noon" if h < 14 else "afternoon" if h < 18 else "evening"
    if day == today:
        return "tonight" if part == "night" else "around noon today" if part == "around noon" else f"this {part}"
    if day == today + timedelta(days=1):
        return f"tomorrow {part}"
    return f"{pd.Timestamp(day).strftime('%a')} {part}"


def predict_water_tank(df: pd.DataFrame) -> dict:
    """Estimate next water refill from active misting hours (msta == HUMD) and wacd alerts."""
    last = df.iloc[-1]
    has_wacd = "wacd" in df.columns and pd.notna(last.get("wacd")) and str(last.get("wacd")).strip() != ""
    wacd_val = str(last["wacd"]).strip().upper() if has_wacd else "UNKNOWN"
    is_empty = has_wacd and wacd_val != "NONE"

    refill_times = []
    empty_times = []
    if "wacd" in df.columns:
        w_s = df["wacd"].fillna("").astype(str).str.strip().str.upper()
        valid_w = w_s[w_s != ""]
        if not valid_w.empty:
            is_alert = valid_w != "NONE"
            # Refill = any alert clearing (TNKE empty or TNKP tank taken out → back to NONE).
            refill_times = list(valid_w[(~is_alert) & (is_alert.shift(1, fill_value=False))].index)
            # Empty = only a real "tank empty" (taking the tank out to top it up is not an empty tank).
            is_empty_code = is_alert & (valid_w != "TNKP")
            empty_times = list(valid_w[is_empty_code & (~is_empty_code.shift(1, fill_value=False))].index)

    # Timeline notes ("Refilled water tank" / "Water tank ran empty") fill in what the sensor missed;
    # a note within 30 min of a detected transition is the same event.
    def _merge(auto: list, manual: list) -> list:
        out = list(auto)
        for m in manual:
            if df.index[0] <= m <= df.index[-1] and all(abs(m - a) > pd.Timedelta(minutes=30) for a in out):
                out.append(m)
        return sorted(out)

    refill_times = _merge(refill_times, user_event_times("refill"))
    empty_times = _merge(empty_times, user_event_times("tank_empty"))

    calibrated_hours = []
    for i, r_ts in enumerate(refill_times):
        next_refill = refill_times[i + 1] if i + 1 < len(refill_times) else None
        later_empties = [e_ts for e_ts in empty_times if e_ts > r_ts]
        # A full cycle only: the next empty must come before any further refill / top-up.
        if later_empties and (next_refill is None or later_empties[0] < next_refill):
            seg = df.loc[r_ts : later_empties[0]]
            dt_seg = seg.index.to_series().diff().dt.total_seconds().div(3600.0).clip(upper=0.25).fillna(0.0)
            if "msta" in seg.columns:
                mist_h = float((dt_seg * (seg["msta"].astype(str).str.upper() == "HUMD")).sum())
                if mist_h >= 4.0:
                    calibrated_hours.append(mist_h)

    if calibrated_hours:
        tank_total_mist_h = float(np.mean(calibrated_hours))
        cal_note = f"Calibrated: {tank_total_mist_h:.1f}h mist/tank"
    else:
        tank_total_mist_h = 24.0
        cal_note = "Baseline: ~24h mist (5L tank)"

    cycle_start = refill_times[-1] if refill_times else df.index[0]
    cur_df = df.loc[cycle_start:]
    dt_h = cur_df.index.to_series().diff().dt.total_seconds().div(3600.0).clip(upper=0.25).fillna(0.0)
    mist_mask = (
        (cur_df["msta"].astype(str).str.upper() == "HUMD")
        if "msta" in cur_df.columns
        else pd.Series(False, index=cur_df.index)
    )
    used_mist_h = float((dt_h * mist_mask).sum())

    if not has_wacd:
        return {
            "status": "Not logged",
            "color": "#94A3B8",
            "pct": 0.0,
            "ring_main": "—",
            "ring_sub": "n/a",
            "headline": "Update logger.py",
            "subline": "Missing wacd column",
        }

    if is_empty:
        return {
            "status": {"TNKE": "Tank empty", "TNKP": "Tank removed"}.get(wacd_val, f"Alert ({wacd_val})"),
            "color": "#EF4444",
            "pct": 0.0,
            "ring_main": "0%",
            "ring_sub": "out" if wacd_val == "TNKP" else "empty",
            "headline": "Put the tank back" if wacd_val == "TNKP" else "Refill tank now",
            "subline": f"{used_mist_h:.1f}h mist logged this cycle",
        }

    rem_mist_h = max(tank_total_mist_h - used_mist_h, 0.5)
    rem_pct = min(max((rem_mist_h / tank_total_mist_h) * 100.0, 3.0), 100.0)
    color = "#F59E0B" if rem_pct <= 20.0 else "#22C55E"

    recent = df[df.index > (df.index[-1] - pd.Timedelta(hours=24))]
    duty = (
        float((recent["msta"].astype(str).str.upper() == "HUMD").mean())
        if "msta" in recent.columns and len(recent) > 0
        else 0.0
    )

    if duty >= 0.05:
        rem_real_h = rem_mist_h / duty
        est_ts = df.index[-1] + timedelta(hours=rem_real_h)
        when_str = rough_when(df.index[-1].date(), est_ts)
        headline = f"Refill {when_str}"
        subline = f"~{rem_real_h:.0f}h left · {used_mist_h:.1f}h mist used ({cal_note.split(':')[0]})"
    else:
        headline = f"~{rem_mist_h:.0f}h mist left"
        subline = f"Humidifier idle · {used_mist_h:.1f}h used ({cal_note.split(':')[0]})"

    return {
        "status": "OK",
        "color": color,
        "pct": rem_pct,
        "ring_main": "OK",
        "ring_sub": f"~{rem_pct:.0f}%",
        "headline": headline,
        "subline": subline,
        "tank_total_mist_h": tank_total_mist_h,
        "cycle_start": cycle_start,
    }


def water_tank_sparkline_series(
    df: pd.DataFrame,
    win_hours: int,
    resample_rule: str,
    tank_total_mist_h: float,
    cycle_start: pd.Timestamp,
) -> pd.Series:
    """Compute estimated water tank % curve over the last win_hours."""
    if df.empty or "msta" not in df.columns:
        return pd.Series(dtype=float)
    cur_df = df.loc[cycle_start:]
    if cur_df.empty:
        return pd.Series(dtype=float)
    dt_h = cur_df.index.to_series().diff().dt.total_seconds().div(3600.0).clip(upper=0.25).fillna(0.0)
    mist_mask = cur_df["msta"].astype(str).str.upper() == "HUMD"
    cum_used = (dt_h * mist_mask).cumsum()
    pct_s = ((tank_total_mist_h - cum_used) / max(tank_total_mist_h, 1.0) * 100.0).clip(lower=0.0, upper=100.0)
    win_cut = df.index[-1] - pd.Timedelta(hours=win_hours)
    pct_win = pct_s[pct_s.index > win_cut]
    if pct_win.empty:
        return pd.Series(dtype=float)
    return pct_win.resample(resample_rule).last().dropna()


def build_quick_summary(df: pd.DataFrame) -> dict:
    """Compute 24h metrics, deltas vs previous 24h, extremes, duty cycle, and compact AI payload."""
    now_ts = df.index[-1]
    cut_24h = now_ts - pd.Timedelta(hours=24)
    cut_48h = now_ts - pd.Timedelta(hours=48)

    d24 = df[df.index > cut_24h]
    dprev = df[(df.index > cut_48h) & (df.index <= cut_24h)]
    has_prev = len(dprev) >= 30

    span_hours = max((d24.index[-1] - d24.index[0]).total_seconds() / 3600.0, 1.0 / 60.0)

    def avg_and_delta(col: str, decimals: int = 1):
        cur = float(d24[col].dropna().mean()) if col in d24.columns and d24[col].notna().any() else np.nan
        prev = (
            float(dprev[col].dropna().mean())
            if has_prev and col in dprev.columns and dprev[col].notna().any()
            else np.nan
        )
        delta = (cur - prev) if (pd.notna(cur) and pd.notna(prev)) else np.nan
        return round(cur, decimals) if pd.notna(cur) else None, round(delta, decimals) if pd.notna(delta) else None

    pm25_avg, pm25_delta = avg_and_delta("pm25_app", 1)
    voc_avg, voc_delta = avg_and_delta("voc_app", 1)
    temp_avg, temp_delta = avg_and_delta("temp_c", 1)
    hum_avg, hum_delta = avg_and_delta("humidity_pct", 0)

    def _good_share(sub: pd.DataFrame) -> float | None:
        t_cols = [classify_series(sub[c], c) for c in CORE_POLLUTANTS if c in sub.columns and sub[c].notna().any()]
        if not t_cols:
            return None
        return round(float((pd.concat(t_cols, axis=1).max(axis=1) == 0).mean() * 100.0), 1)

    good_pct = _good_share(d24)
    if good_pct is None:
        good_pct = 100.0
    prev_good_pct = _good_share(dprev) if has_prev else None
    good_delta = round(good_pct - prev_good_pct, 1) if prev_good_pct is not None else None

    if "msta" in d24.columns and d24["msta"].notna().any():
        mist_pct = round(float((d24["msta"].astype(str).str.upper() == "HUMD").mean() * 100.0), 0)
        mist_hours = round(mist_pct / 100.0 * span_hours, 1)
        if has_prev and "msta" in dprev.columns and dprev["msta"].notna().any():
            prev_mist_pct = round(float((dprev["msta"].astype(str).str.upper() == "HUMD").mean() * 100.0), 0)
            mist_delta = round(mist_pct - prev_mist_pct, 0)
        else:
            mist_delta = None
    else:
        mist_pct, mist_hours, mist_delta = None, None, None

    pm_roll = d24["pm25_app"].dropna().rolling("60min", min_periods=10).mean().dropna()
    if not pm_roll.empty:
        cleanest_val = round(float(pm_roll.min()), 1)
        cleanest_at = pm_roll.idxmin().strftime("%H:%M")
    else:
        cleanest_val, cleanest_at = None, None

    worst_info = None
    scores_24 = pd.DataFrame(index=d24.index)
    for c in CORE_POLLUTANTS:
        if c in d24.columns:
            scores_24[c] = d24[c].apply(lambda v: severity_score(v, c)[1])
    if not scores_24.empty and scores_24.notna().any().any():
        row_max_col = scores_24.idxmax(axis=1)
        row_max_val = scores_24.max(axis=1)
        peak_ts = row_max_val.idxmax()
        peak_col = row_max_col.loc[peak_ts]
        raw_peak = float(d24.loc[peak_ts, peak_col])
        t_idx, _ = severity_score(raw_peak, peak_col)
        worst_info = {
            "pollutant": SHORT_NAMES[peak_col],
            "value": round(raw_peak, 3 if peak_col == "hcho_app" else 1),
            "unit": UNITS[peak_col],
            "tier": TIERS[t_idx][0] if t_idx >= 0 else "Unknown",
            "time": peak_ts.strftime("%d %b %H:%M"),
        }

    bullets = []
    if good_pct >= 98.0:
        bullets.append(
            f"Air quality stayed in Dyson's **Good** tier for **{good_pct:.1f}%** of the last {span_hours:.0f}h."
        )
    else:
        bullets.append(
            f"Air quality was **Good** for **{good_pct:.1f}%** of the last {span_hours:.0f}h, dipping into Moderate or worse during brief spikes."
        )

    if worst_info:
        bullets.append(
            f"Highest reading: **{worst_info['pollutant']}** reached **{worst_info['value']} {worst_info['unit']}** ({worst_info['tier']}) at **{worst_info['time']}**."
        )

    if cleanest_val is not None:
        bullets.append(
            f"Cleanest 1-hour PM2.5 baseline was **{cleanest_val} µg/m³** around **{cleanest_at}**."
        )

    if mist_pct is not None and hum_avg is not None:
        bullets.append(
            f"Humidifier actively misted **{mist_pct:.0f}%** of the time (**~{mist_hours} h** total) to hold indoor humidity near **{hum_avg:.0f}%**."
        )

    spikes_24h = []
    for sp_col, sp_label, sp_unit in [
        ("pm25_app", "PM2.5", "µg/m³"),
        ("voc_app", "VOC", "idx"),
    ]:
        if sp_col in d24.columns and d24[sp_col].notna().any():
            sp_df = detect_spikes(d24, sp_col, threshold=float(DYSON_CUTOFFS[sp_col][0]))
            if not sp_df.empty:
                for _, row in sp_df.sort_values("Peak value", ascending=False).head(2).iterrows():
                    spikes_24h.append(
                        {
                            "pollutant": sp_label,
                            "unit": sp_unit,
                            "peak_time": row["Peak time"],
                            "peak_val": row["Peak value"],
                            "recovery_min": row["Cleanup from peak (min)"],
                            "decay_rate_per_min": row["Decay rate (/min)"],
                            "fan_at_peak": row["Fan at peak"],
                        }
                    )

    ai_payload = {
        "window_hours": round(span_hours, 1),
        "samples_count": len(d24),
        "good_aqi_pct": good_pct,
        "good_aqi_delta_vs_prev24h": good_delta,
        "pm25_avg_ugm3": pm25_avg,
        "pm25_delta_vs_prev24h": pm25_delta,
        "voc_index_avg": voc_avg,
        "voc_delta_vs_prev24h": voc_delta,
        "temp_avg_c": temp_avg,
        "humidity_avg_pct": hum_avg,
        "cleanest_1h_pm25": {"value": cleanest_val, "time": cleanest_at},
        "worst_peak": worst_info,
        "spikes_24h": spikes_24h,
        "humidifier_active_mist_pct": mist_pct,
        "humidifier_active_mist_hours": mist_hours,
        "filter_life_pct": int(df["hflr"].dropna().iloc[-1]) if "hflr" in df.columns and df["hflr"].notna().any() else None,
        "deep_clean_hours_left": int(df["cltr"].dropna().iloc[-1]) if "cltr" in df.columns and df["cltr"].notna().any() else None,
    }

    return {
        "span_hours": span_hours,
        "has_prev": has_prev,
        "pm25": (pm25_avg, pm25_delta),
        "voc": (voc_avg, voc_delta),
        "temp": (temp_avg, temp_delta),
        "hum": (hum_avg, hum_delta),
        "good_pct": good_pct,
        "good_delta": good_delta,
        "mist": (mist_pct, mist_hours, mist_delta),
        "cleanest": (cleanest_val, cleanest_at),
        "worst": worst_info,
        "bullets": bullets,
        "ai_payload": ai_payload,
    }


def call_openrouter_briefing(payload: dict, api_key: str, model: str, base_url: str) -> tuple[str, str]:
    """
    Call OpenRouter API with a JSON payload.
    Returns (text_response, model_used).
    Raises RuntimeError on HTTP errors or empty responses.
    """
    system_prompt = (
        "You are an indoor air quality analyst writing a 24-HOUR digest for a Dyson PH2 owner. "
        "Given a compact JSON summary of the last 24 hours, write 3 concise bullet points: "
        "(1) overall air cleanliness trend vs prior 24h, "
        "(2) notable spikes, recovery time (minutes from peak to baseline), and decay rate if present in spikes_24h, "
        "(3) humidifier / maintenance status and actionable advice. "
        "Be specific with provided numbers, do not invent data, keep under 120 words."
    )

    body = json.dumps(
        {
            "model": model.strip(),
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": json.dumps(payload)},
            ],
            "temperature": 0.3,
            "max_tokens": 1000,
            "reasoning": {"effort": "low"},
        }
    ).encode("utf-8")

    endpoint = base_url.rstrip("/") + "/chat/completions"
    req = urllib.request.Request(
        endpoint,
        data=body,
        headers={
            "Authorization": f"Bearer {api_key.strip()}",
            "Content-Type": "application/json",
            "HTTP-Referer": "http://localhost:8501",
            "X-Title": "Dyson Air Analyzer",
        },
        method="POST",
    )

    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read().decode("utf-8"))
        choices = data.get("choices") or []
        if not choices:
            raise RuntimeError(f"Empty response from OpenRouter: {str(data)[:200]}")
        msg = choices[0].get("message") or {}
        text = (msg.get("content") or "").strip()
        if not text:
            raise RuntimeError(
                "Model returned empty text (reasoning tokens filled output). Click Generate again or pick google/gemma-4-26b-a4b-it:free."
            )
        used_model = data.get("model", model)
        return text, used_model
    except urllib.error.HTTPError as e:
        err_body = e.read().decode("utf-8", errors="replace")[:220]
        raise RuntimeError(f"OpenRouter HTTP {e.code}: {err_body}") from e
    except Exception as e:
        raise RuntimeError(f"Request failed: {e}") from e


def add_dyson_bands(fig, row: int, col: int, metric: str, series: pd.Series):
    cutoffs = DYSON_CUTOFFS[metric]
    ymax_data = float(series.max()) if not series.empty else cutoffs[0]
    y_top = max(ymax_data * 1.18, cutoffs[0] * 1.15)

    low = 0.0
    for idx, high in enumerate(cutoffs):
        if low >= y_top:
            break
        band_top = min(high, y_top) if np.isfinite(high) else y_top
        _, _, fill_col = TIERS[idx]
        fig.add_hrect(
            y0=low,
            y1=band_top,
            fillcolor=fill_col,
            line_width=0,
            layer="below",
            row=row,
            col=col,
        )
        if np.isfinite(high) and high <= y_top:
            next_tier = TIERS[min(idx + 1, len(TIERS) - 1)]
            fig.add_hline(
                y=high,
                line_dash="dot",
                line_width=1,
                line_color=next_tier[1],
                annotation_text=next_tier[0],
                annotation_position="top left",
                annotation_font_size=9,
                row=row,
                col=col,
            )
        low = high

    fig.update_yaxes(range=[0, y_top], row=row, col=col)


def add_strict_reference(fig, row: int, col: int, rule: tuple, series: pd.Series):
    seen_low = float(series.min()) if not series.empty else rule[1]
    seen_high = float(series.max()) if not series.empty else rule[1]
    if rule[0] == "max":
        fig.add_hline(
            y=rule[1],
            line_dash="dash",
            line_color="#EF4444",
            annotation_text=rule[2],
            annotation_position="top left",
            annotation_font_size=10,
            row=row,
            col=col,
        )
        low, high = 0.0, max(seen_high, rule[1])
    else:
        fig.add_hrect(
            y0=rule[1],
            y1=rule[2],
            fillcolor="rgba(34, 197, 94, 0.14)",
            line_width=0,
            annotation_text=rule[3],
            annotation_position="top left",
            annotation_font_size=10,
            row=row,
            col=col,
        )
        low, high = min(seen_low, rule[1]), max(seen_high, rule[2])
    pad = (high - low) * 0.12 or 1.0
    lower = 0.0 if rule[0] == "max" else low - pad
    fig.update_yaxes(range=[lower, high + pad], row=row, col=col)


POLLUTANT_COLORS = {
    "pm25_app": "#38BDF8",
    "pm10_app": "#818CF8",
    "voc_app": "#F59E0B",
    "nox_app": "#F43F5E",
    "hcho_app": "#10B981",
}


def _format_duration_minutes(total_min: float) -> str:
    mins = max(int(round(total_min)), 0)
    if mins < 60:
        return f"{mins}m"
    hours, rem_m = divmod(mins, 60)
    if hours < 48:
        return f"{hours}h {rem_m:02d}m"
    days, rem_h = divmod(hours, 24)
    return f"{days}d {rem_h}h"


def _merge_flag_intervals(
    flag: pd.Series,
    min_len: int = 2,
    gap_tolerance_min: int = 8,
) -> list[tuple[pd.Timestamp, pd.Timestamp]]:
    """Group boolean 1-minute series into (start_ts, end_ts) intervals, merging short gaps."""
    s = flag.fillna(False).astype(bool)
    if not s.any():
        return []

    raw_intervals: list[list[pd.Timestamp]] = []
    groups = (s != s.shift()).cumsum()
    for _, seg in s.groupby(groups):
        if seg.iloc[0]:
            raw_intervals.append([seg.index[0], seg.index[-1]])

    if not raw_intervals:
        return []

    merged = [raw_intervals[0]]
    for st_ts, en_ts in raw_intervals[1:]:
        prev_end = merged[-1][1]
        if (st_ts - prev_end).total_seconds() <= gap_tolerance_min * 60:
            merged[-1][1] = en_ts
        else:
            merged.append([st_ts, en_ts])

    result = []
    for st_ts, en_ts in merged:
        dur = int(round((en_ts - st_ts).total_seconds() / 60)) + 1
        if dur >= min_len:
            result.append((st_ts, en_ts))
    return result


def render_air_quality_breakdown(view: pd.DataFrame):
    """Render 5 pollutant donut cards (Good/Moderate/Bad+) + equal-height Dominant Pollution section."""
    section_header("chart", "Air quality breakdown (MyDyson scales)")

    cols = st.columns(len(CORE_POLLUTANTS))
    for box, col in zip(cols, CORE_POLLUTANTS):
        with box:
            s = view[col].dropna() if col in view.columns else pd.Series(dtype=float)
            if s.empty:
                with st.container(border=True):
                    render_html(
                        f"""
                        <div style="padding:4px 0 10px 0;">
                            <div style="font-size:0.88rem; font-weight:700;">{SHORT_NAMES[col]}</div>
                            <div style="font-size:0.8rem; opacity:0.55; margin-top:12px;">No data in range</div>
                        </div>
                        """
                    )
                continue

            tiers = classify_series(s, col)
            good_pct = float((tiers == 0).mean() * 100.0)
            mod_pct = float((tiers == 1).mean() * 100.0)
            bad_pct = float((tiers >= 2).mean() * 100.0)

            dec = 3 if col == "hcho_app" else 1
            avg_val = float(s.mean())
            max_val = float(s.max())
            max_at = s.idxmax().strftime("%d %b %H:%M")

            pie_fig = go.Figure(
                data=[
                    go.Pie(
                        labels=["Good", "Moderate", "Bad+"],
                        values=[good_pct, mod_pct, bad_pct],
                        hole=0.62,
                        sort=False,
                        direction="clockwise",
                        marker=dict(
                            colors=["#22C55E", "#EAB308", "#EF4444"],
                            line=dict(color="#0B1220", width=2),
                        ),
                        textinfo="none",
                        hovertemplate="<b>%{label}</b>: %{value:.1f}%<extra></extra>",
                    )
                ]
            )
            pie_fig.update_layout(
                height=162,
                margin=dict(l=6, r=6, t=4, b=4),
                showlegend=False,
                paper_bgcolor="rgba(0,0,0,0)",
                plot_bgcolor="rgba(0,0,0,0)",
                annotations=[
                    dict(
                        text=f"<b>{good_pct:.1f}%</b><br><span style='font-size:10px;color:#94A3B8'>Good</span>",
                        x=0.5,
                        y=0.5,
                        font=dict(size=14, color="#F8FAFC"),
                        showarrow=False,
                    )
                ],
            )

            with st.container(border=True):
                render_html(
                    f"""
                    <div style="display:flex; justify-content:space-between; align-items:center; padding-top:2px;">
                        <span style="font-size:0.92rem; font-weight:700;">{SHORT_NAMES[col]}</span>
                        <span style="font-size:0.70rem; opacity:0.6; background:rgba(255,255,255,0.06); padding:2px 7px; border-radius:999px;">{UNITS[col]}</span>
                    </div>
                    """
                )
                st.plotly_chart(
                    pie_fig,
                    use_container_width=True,
                    config={"displayModeBar": False},
                    key=f"aq_pie_{col}",
                )
                render_html(
                    f"""
                    <div style="padding-bottom:10px;">
                        <div style="display:flex; justify-content:space-between; font-size:0.70rem; margin-bottom:8px; padding-bottom:7px; border-bottom:1px solid rgba(255,255,255,0.08);">
                            <span style="color:#4ADE80; font-weight:600;">Good {good_pct:.1f}%</span>
                            <span style="color:#FACC15; font-weight:600;">Mod {mod_pct:.1f}%</span>
                            <span style="color:#F87171; font-weight:600;">Bad {bad_pct:.1f}%</span>
                        </div>
                        <div style="display:grid; grid-template-columns:1fr 1fr; gap:5px 8px; font-size:0.76rem;">
                            <span style="opacity:0.62;">Avg</span>
                            <span style="text-align:right; font-weight:700;">{avg_val:.{dec}f} {UNITS[col]}</span>
                            <span style="opacity:0.62;">Max</span>
                            <span style="text-align:right; font-weight:700;">{max_val:.{dec}f} {UNITS[col]}</span>
                            <span style="opacity:0.62;">Max at</span>
                            <span style="text-align:right; font-weight:600; opacity:0.88;">{max_at}</span>
                        </div>
                    </div>
                    """
                )

    section_header("pie", "Dominant pollution")
    valid_core = view[CORE_POLLUTANTS].dropna(how="all")
    if valid_core.empty:
        st.info("No pollutant readings available in the selected range.")
        return

    scores_df = pd.DataFrame(index=valid_core.index)
    for col in CORE_POLLUTANTS:
        scores_df[col] = valid_core[col].apply(lambda v: severity_score(v, col)[1])

    dom_col = scores_df.idxmax(axis=1).dropna()
    dt_min = (
        valid_core.index.to_series()
        .diff()
        .dt.total_seconds()
        .div(60.0)
        .clip(lower=0.0, upper=15.0)
        .fillna(1.0)
    )

    dom_stats = []
    total_time_min = max(float(dt_min.sum()), 1.0)
    for col in CORE_POLLUTANTS:
        mask = dom_col == col
        mins = float(dt_min[mask].sum())
        share = (mins / total_time_min) * 100.0
        dom_stats.append(
            {
                "col": col,
                "name": SHORT_NAMES[col],
                "share": share,
                "mins": mins,
                "color": POLLUTANT_COLORS[col],
            }
        )

    dom_stats.sort(key=lambda x: x["share"], reverse=True)
    leader = dom_stats[0]

    dom_fig = go.Figure(
        data=[
            go.Pie(
                labels=[d["name"] for d in dom_stats],
                values=[d["share"] for d in dom_stats],
                customdata=[_format_duration_minutes(d["mins"]) for d in dom_stats],
                hole=0.58,
                sort=False,
                marker=dict(
                    colors=[d["color"] for d in dom_stats],
                    line=dict(color="#0B1220", width=2),
                ),
                textinfo="percent",
                textposition="inside",
                insidetextorientation="horizontal",
                hovertemplate="<b>%{label}</b><br>Share: %{value:.1f}%<br>Time: %{customdata}<extra></extra>",
            )
        ]
    )
    dom_fig.update_layout(
        height=272,
        margin=dict(l=10, r=10, t=8, b=8),
        showlegend=False,
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(0,0,0,0)",
        annotations=[
            dict(
                text=f"<b>{leader['name']}</b><br><span style='font-size:12px;color:#94A3B8'>{leader['share']:.1f}% primary</span>",
                x=0.5,
                y=0.5,
                font=dict(size=15, color="#F8FAFC"),
                showarrow=False,
            )
        ],
    )

    d_left, d_right = st.columns([1.05, 1.35], vertical_alignment="center")
    with d_left:
        with st.container(border=True, height=320):
            st.plotly_chart(
                dom_fig,
                use_container_width=True,
                config={"displayModeBar": False},
                key="dominant_pollution_pie",
            )

    with d_right:
        with st.container(border=True, height=320):
            st.caption(
                "Share of time each sensor recorded the highest normalized Dyson AQI severity score."
            )
            for idx_d, d in enumerate(dom_stats):
                bar_w = min(max(d["share"], 0.0), 100.0)
                dur_txt = _format_duration_minutes(d["mins"])
                mb = "0px" if idx_d == len(dom_stats) - 1 else "12px"
                render_html(
                    f"""
                    <div style="margin-bottom:{mb};">
                        <div style="display:flex; justify-content:space-between; align-items:center; font-size:0.82rem; margin-bottom:5px;">
                            <span style="display:inline-flex; align-items:center; gap:8px; font-weight:700;">
                                <span style="width:10px; height:10px; border-radius:50%; background:{d['color']}; display:inline-block;"></span>
                                {d['name']}
                            </span>
                            <span style="font-weight:700;">
                                {d['share']:.1f}% <span style="font-weight:400; opacity:0.6;">({dur_txt})</span>
                            </span>
                        </div>
                        <div style="height:7px; border-radius:999px; background:rgba(148,163,184,0.16); overflow:hidden;">
                            <div style="width:{bar_w:.1f}%; height:100%; border-radius:999px; background:{d['color']};"></div>
                        </div>
                    </div>
                    """
                )


def detect_timeline_events(view: pd.DataFrame, spike_thresholds: dict[str, float]) -> list[dict]:
    """Extract pollution spikes, inferred home activities, and maintenance events for the timeline."""
    events: list[dict] = []

    # 1. POLLUTION SPIKES (all 5 core pollutants)
    for col in CORE_POLLUTANTS:
        if col not in view.columns or not view[col].notna().any():
            continue
        thr = float(spike_thresholds[col])
        s = view[col].resample("1min").mean().interpolate(limit=3).dropna()
        if s.empty:
            continue

        above = s > thr
        groups = (above != above.shift()).cumsum()
        dec = 3 if col == "hcho_app" else 1

        for _, seg in s.groupby(groups):
            if not (seg > thr).all() or len(seg) < 2:
                continue
            start_ts = seg.index[0]
            end_ts = seg.index[-1]
            peak_ts = seg.idxmax()
            peak_val = float(seg.max())
            end_val = float(seg.iloc[-1])
            is_ongoing = end_ts == s.index[-1]
            dur_min = int(round((end_ts - start_ts).total_seconds() / 60)) + 1
            recovery_min = max(1, int(round((end_ts - peak_ts).total_seconds() / 60)))
            decay_rate = (peak_val - end_val) / recovery_min

            nearest_idx = int(np.abs(view.index - peak_ts).argmin())
            fan_mode = fmt_raw(view.iloc[nearest_idx].get("fnsp")) if len(view) > 0 else "—"

            cleanup_txt = (
                "Ongoing"
                if is_ongoing
                else f"{recovery_min} min (decay {decay_rate:.2f} {UNITS[col]}/min)"
            )
            hover = (
                f"<b>Spike: {SHORT_NAMES[col]}</b><br>"
                f"Peak: <b>{peak_val:.{dec}f} {UNITS[col]}</b> (threshold &gt;{thr:g})<br>"
                f"Window: {start_ts.strftime('%d %b %H:%M')} → {'Ongoing' if is_ongoing else end_ts.strftime('%H:%M')} ({dur_min} min)<br>"
                f"Cleanup from peak: {cleanup_txt}<br>"
                f"Fan at peak: {fan_mode}"
            )
            events.append(
                {
                    "category": "Pollution Spikes",
                    "type": f"{SHORT_NAMES[col]} Spike",
                    "start_ts": start_ts,
                    "end_ts": end_ts,
                    "focus_ts": peak_ts,
                    "duration_min": dur_min,
                    "color": POLLUTANT_COLORS[col],
                    "symbol": "circle",
                    "hover": hover,
                }
            )

    # 2. HOME ACTIVITIES (inferred from 1-min resampled multi-sensor signatures)
    num_cols = [c for c in ("temp_c", "humidity_pct", "pm25_app", "pm10_app", "voc_app") if c in view.columns]
    if num_cols:
        m1 = view[num_cols].resample("1min").mean().interpolate(limit=3)

        # 2a. Window opened / airing
        if "temp_c" in m1.columns:
            dt_15 = m1["temp_c"] - m1["temp_c"].shift(15)
            drh_15 = (
                (m1["humidity_pct"] - m1["humidity_pct"].shift(15))
                if "humidity_pct" in m1.columns
                else pd.Series(0.0, index=m1.index)
            )
            dvoc_15 = (
                (m1["voc_app"] - m1["voc_app"].shift(15))
                if "voc_app" in m1.columns
                else pd.Series(0.0, index=m1.index)
            )
            win_flag = ((dt_15 <= -0.7) & ((drh_15 <= -3.5) | (dvoc_15 <= -0.5))) | (dt_15 <= -1.2)

            for st_ts, en_ts in _merge_flag_intervals(win_flag, min_len=2, gap_tolerance_min=8):
                look_start = st_ts - pd.Timedelta(minutes=15)
                seg_t = m1["temp_c"].loc[look_start:en_ts].dropna()
                t_drop = float(seg_t.min() - seg_t.iloc[0]) if len(seg_t) >= 2 else 0.0
                rh_note = ""
                if "humidity_pct" in m1.columns:
                    seg_h = m1["humidity_pct"].loc[look_start:en_ts].dropna()
                    if len(seg_h) >= 2:
                        rh_note = f"<br>Humidity shift: {float(seg_h.min() - seg_h.iloc[0]):+.0f}%"
                dur_min = int(round((en_ts - st_ts).total_seconds() / 60)) + 1
                mid_ts = st_ts + (en_ts - st_ts) / 2
                hover = (
                    f"<b>Window Opened / Airing</b><br>"
                    f"Time: {st_ts.strftime('%d %b %H:%M')} → {en_ts.strftime('%H:%M')} ({dur_min} min)<br>"
                    f"Temp drop: {t_drop:+.1f} °C{rh_note}"
                )
                events.append(
                    {
                        "category": "Home Activity",
                        "type": "Window Opened",
                        "start_ts": st_ts,
                        "end_ts": en_ts,
                        "focus_ts": mid_ts,
                        "duration_min": dur_min,
                        "color": "#06B6D4",
                        "symbol": "triangle-down",
                        "hover": hover,
                    }
                )

        # 2b. Cleaning / vacuuming / dusting
        if "pm10_app" in m1.columns and "pm25_app" in m1.columns:
            pm10_base = m1["pm10_app"].rolling("30min", min_periods=5).median().shift(3)
            pm10_rise = m1["pm10_app"] - pm10_base
            coarse_excess = m1["pm10_app"] - m1["pm25_app"]
            clean_flag = (pm10_rise >= 15.0) & (
                (coarse_excess >= 10.0) | (m1["pm10_app"] >= 1.6 * m1["pm25_app"].clip(lower=1.0))
            )

            for st_ts, en_ts in _merge_flag_intervals(clean_flag, min_len=2, gap_tolerance_min=8):
                seg10 = m1["pm10_app"].loc[st_ts:en_ts].dropna()
                seg25 = m1["pm25_app"].loc[st_ts:en_ts].dropna()
                peak_ts = seg10.idxmax() if not seg10.empty else st_ts
                dur_min = int(round((en_ts - st_ts).total_seconds() / 60)) + 1
                hover = (
                    f"<b>Cleaning / Dust Resuspension</b><br>"
                    f"Time: {st_ts.strftime('%d %b %H:%M')} → {en_ts.strftime('%H:%M')} ({dur_min} min)<br>"
                    f"Peak PM10: {float(seg10.max()):.0f} µg/m³ · PM2.5: {float(seg25.max()):.0f} µg/m³"
                )
                events.append(
                    {
                        "category": "Home Activity",
                        "type": "Cleaning / Dust",
                        "start_ts": st_ts,
                        "end_ts": en_ts,
                        "focus_ts": peak_ts,
                        "duration_min": dur_min,
                        "color": "#A855F7",
                        "symbol": "square",
                        "hover": hover,
                    }
                )

        # 2c. Cooking / vapors vs 2d. Isolated VOC / aerosol burst
        if "voc_app" in m1.columns:
            voc_base = m1["voc_app"].rolling("30min", min_periods=5).median().shift(3)
            voc_rise = m1["voc_app"] - voc_base

            if "pm25_app" in m1.columns:
                pm25_base = m1["pm25_app"].rolling("30min", min_periods=5).median().shift(3)
                pm25_rise = m1["pm25_app"] - pm25_base

                cook_flag = (voc_rise >= 1.2) & (pm25_rise >= 10.0)
                for st_ts, en_ts in _merge_flag_intervals(cook_flag, min_len=2, gap_tolerance_min=10):
                    seg_v = m1["voc_app"].loc[st_ts:en_ts].dropna()
                    seg_p = m1["pm25_app"].loc[st_ts:en_ts].dropna()
                    peak_ts = seg_v.idxmax() if not seg_v.empty else st_ts
                    dur_min = int(round((en_ts - st_ts).total_seconds() / 60)) + 1
                    hover = (
                        f"<b>Cooking / Vapors</b><br>"
                        f"Time: {st_ts.strftime('%d %b %H:%M')} → {en_ts.strftime('%H:%M')} ({dur_min} min)<br>"
                        f"Peak VOC: {float(seg_v.max()):.1f} idx · Peak PM2.5: {float(seg_p.max()):.0f} µg/m³"
                    )
                    events.append(
                        {
                            "category": "Home Activity",
                            "type": "Cooking / Vapors",
                            "start_ts": st_ts,
                            "end_ts": en_ts,
                            "focus_ts": peak_ts,
                            "duration_min": dur_min,
                            "color": "#FB923C",
                            "symbol": "pentagon",
                            "hover": hover,
                        }
                    )

                voc_only_flag = (voc_rise >= 1.5) & (pm25_rise < 5.0)
            else:
                voc_only_flag = voc_rise >= 1.5

            # Aerosol / chemical bursts are merged into the "VOC Spike" lane instead of a lane of their own:
            # they almost always coincide with a threshold spike, which then just gets the likely source.
            voc_spikes = [e for e in events if e["type"] == "VOC Spike"]
            tol = pd.Timedelta(minutes=5)
            for st_ts, en_ts in _merge_flag_intervals(voc_only_flag, min_len=2, gap_tolerance_min=6):
                seg_v = m1["voc_app"].loc[st_ts:en_ts].dropna()
                peak_ts = seg_v.idxmax() if not seg_v.empty else st_ts
                dur_min = int(round((en_ts - st_ts).total_seconds() / 60)) + 1
                overlap = [e for e in voc_spikes if st_ts <= e["end_ts"] + tol and en_ts >= e["start_ts"] - tol]
                if overlap:
                    for e in overlap:
                        if "Likely source" not in e["hover"]:
                            e["hover"] += "<br>Likely source: <b>aerosol / chemical</b> (sudden rise, PM2.5 flat)"
                    continue
                events.append(
                    {
                        "category": "Pollution Spikes",
                        "type": "VOC Spike",
                        "start_ts": st_ts,
                        "end_ts": en_ts,
                        "focus_ts": peak_ts,
                        "duration_min": dur_min,
                        "color": POLLUTANT_COLORS["voc_app"],
                        "symbol": "circle-open",
                        "hover": (
                            f"<b>Sudden VOC rise</b> (below the alert threshold)<br>"
                            f"Time: {st_ts.strftime('%d %b %H:%M')} → {en_ts.strftime('%H:%M')} ({dur_min} min)<br>"
                            f"Peak VOC: {float(seg_v.max()):.1f} idx · likely aerosol / chemical (PM2.5 flat)"
                        ),
                    }
                )

    # 3. MAINTENANCE EVENTS (water tank, filter replacement, deep clean)
    if "wacd" in view.columns:
        w_s = view["wacd"].fillna("").astype(str).str.strip().str.upper()
        valid_w = w_s[w_s != ""]
        if len(valid_w) >= 2:
            is_alert = valid_w != "NONE"
            refills = valid_w[(~is_alert) & (is_alert.shift(1, fill_value=False))].index
            empties = valid_w[is_alert & (~is_alert.shift(1, fill_value=False))].index

            for ts in empties:
                code = valid_w.loc[ts]
                events.append(
                    {
                        "category": "Maintenance",
                        "type": "Water Tank Empty",
                        "start_ts": ts,
                        "end_ts": ts,
                        "focus_ts": ts,
                        "duration_min": 0,
                        "color": "#EF4444",
                        "symbol": "x",
                        "hover": f"<b>Water Tank Empty Alert</b><br>Time: {ts.strftime('%d %b %H:%M')}<br>Alert code: {code}",
                    }
                )

            for ts in refills:
                events.append(
                    {
                        "category": "Maintenance",
                        "type": "Water Tank Refilled",
                        "start_ts": ts,
                        "end_ts": ts,
                        "focus_ts": ts,
                        "duration_min": 0,
                        "color": "#38BDF8",
                        "symbol": "diamond",
                        "hover": f"<b>Water Tank Refilled</b><br>Time: {ts.strftime('%d %b %H:%M')}<br>Humidifier reservoir topped up",
                    }
                )

    if "hflr" in view.columns:
        hflr_s = pd.to_numeric(view["hflr"], errors="coerce").dropna()
        if len(hflr_s) >= 2:
            diffs = hflr_s.diff()
            for ts in diffs[diffs > 5].index:
                prev_v = float(hflr_s.loc[:ts].iloc[-2])
                new_v = float(hflr_s.loc[ts])
                events.append(
                    {
                        "category": "Maintenance",
                        "type": "Filter Replaced",
                        "start_ts": ts,
                        "end_ts": ts,
                        "focus_ts": ts,
                        "duration_min": 0,
                        "color": "#22C55E",
                        "symbol": "star",
                        "hover": f"<b>HEPA + Carbon Filter Replaced</b><br>Time: {ts.strftime('%d %b %H:%M')}<br>Life reset: {prev_v:.0f}% → {new_v:.0f}%",
                    }
                )

    dc_intervals: list[tuple[pd.Timestamp, pd.Timestamp]] = []
    if "cdrr" in view.columns or "clsc" in view.columns:
        cdrr_1m = (
            pd.to_numeric(view["cdrr"], errors="coerce").resample("1min").ffill(limit=3)
            if "cdrr" in view.columns
            else pd.Series(np.nan, index=view.resample("1min").asfreq().index)
        )
        clsc_1m = (
            # gaps created by the 1-min grid must read as "idle" (""), not NaN → "active"
            view["clsc"].fillna("").astype(str).str.strip().str.upper().resample("1min").ffill(limit=3).fillna("")
            if "clsc" in view.columns
            else pd.Series("", index=cdrr_1m.index)
        )
        dc_active_flag = (~clsc_1m.isin(IDLE_CLSC_CODES)) | (cdrr_1m.notna() & (cdrr_1m > 0) & (cdrr_1m < 60))
        dc_intervals = _merge_flag_intervals(dc_active_flag, min_len=2, gap_tolerance_min=5)

        for st_ts, en_ts in dc_intervals:
            dur_min = int(round((en_ts - st_ts).total_seconds() / 60)) + 1
            mid_ts = st_ts + (en_ts - st_ts) / 2
            stages = [s for s in clsc_1m.loc[st_ts:en_ts].unique() if s not in IDLE_CLSC_CODES]
            stage_txt = f"<br>Stages: {', '.join(stages)}" if stages else ""
            events.append(
                {
                    "category": "Maintenance",
                    "type": "Deep Clean Cycle",
                    "start_ts": st_ts,
                    "end_ts": en_ts,
                    "focus_ts": mid_ts,
                    "duration_min": dur_min,
                    "color": "#2DD4BF",
                    "symbol": "star-diamond",
                    "hover": (
                        f"<b>Deep Clean Descaling Cycle</b><br>"
                        f"Time: {st_ts.strftime('%d %b %H:%M')} → {en_ts.strftime('%H:%M')} ({dur_min} min)"
                        f"{stage_txt}"
                    ),
                }
            )

    if "cltr" in view.columns:
        cltr_s = pd.to_numeric(view["cltr"], errors="coerce").dropna()
        if len(cltr_s) >= 2:
            diffs = cltr_s.diff()
            for ts in diffs[diffs > 50].index:
                if any(abs((ts - en_ts).total_seconds()) <= 900 for _, en_ts in dc_intervals):
                    continue
                prev_h = float(cltr_s.loc[:ts].iloc[-2])
                new_h = float(cltr_s.loc[ts])
                events.append(
                    {
                        "category": "Maintenance",
                        "type": "Deep Clean Cycle",
                        "start_ts": ts,
                        "end_ts": ts,
                        "focus_ts": ts,
                        "duration_min": 0,
                        "color": "#2DD4BF",
                        "symbol": "star-diamond",
                        "hover": f"<b>Deep Clean Cycle Completed</b><br>Time: {ts.strftime('%d %b %H:%M')}<br>Countdown reset: {prev_h:.0f}h → {new_h:.0f}h",
                    }
                )

    events.sort(key=lambda e: e["focus_ts"])
    return events


def render_event_timeline(view: pd.DataFrame, thresholds: dict[str, float]):
    """Render clean multi-swimlane Event Timeline synchronized with the top calendar range."""
    thr_txt = " · ".join(
        f"{label.split(' ')[0]} {fmt % thresholds[col]}" for col, label, _, _, fmt in SPIKE_THRESHOLD_FIELDS
    )
    section_header("timeline", "Event timeline", f"Alert thresholds: {thr_txt} · edit in Settings")

    all_events = detect_timeline_events(view, thresholds)
    user_events = load_user_events()
    v_lo, v_hi = view.index.min(), view.index.max()
    for ue in user_events:
        if not (v_lo <= ue["ts"] <= v_hi):
            continue
        label, color = USER_EVENT_TYPES[ue["type"]]
        note_html = f"<br><i>{html_lib.escape(ue['note'])}</i>" if ue["note"] else ""
        all_events.append(
            {
                "category": NOTES_CATEGORY,
                "type": f"{label} · noted",
                "start_ts": ue["ts"],
                "end_ts": ue["ts"],
                "focus_ts": ue["ts"],
                "duration_min": 0,
                "color": color,
                "symbol": "star",
                "hover": f"<b>{label}</b> (your note)<br>{ue['ts']:%d %b %H:%M}{note_html}",
            }
        )

    f_col1, f_col_add, f_col2 = st.columns([2.0, 0.75, 1.45], vertical_alignment="center")
    with f_col1:
        active_cats = st.multiselect(
            "Event layers",
            options=[NOTES_CATEGORY, "Pollution Spikes", "Home Activity", "Maintenance"],
            default=[NOTES_CATEGORY, "Pollution Spikes", "Home Activity", "Maintenance"],
            label_visibility="collapsed",
        )
    with f_col_add:
        with st.popover(":material/add: Add event", use_container_width=True):
            ss = st.session_state
            if "ue_date" not in ss:
                now = pd.Timestamp.now(tz=TIMEZONE)
                ss["ue_date"], ss["ue_time"] = now.date(), now.time().replace(second=0, microsecond=0)
            st.selectbox("What happened", list(USER_EVENT_TYPES), format_func=lambda k: USER_EVENT_TYPES[k][0], key="ue_type")
            d_c, t_c = st.columns(2)
            d_c.date_input("Date", key="ue_date")
            t_c.time_input("Time", key="ue_time", step=60)
            st.text_input("Note (optional)", key="ue_note", placeholder="e.g. fried fish, oven 200 °C")
            st.button("Add to timeline", type="primary", use_container_width=True, on_click=add_user_event_cb)
            st.caption("“Refilled water tank” starts a new tank cycle and helps calibrate the Water Tank estimate.")
    if st.session_state.get("ue_msg"):
        st.toast(st.session_state.pop("ue_msg"), icon=":material/bookmark_added:")
    with f_col2:
        n_notes = sum(1 for e in all_events if e["category"] == NOTES_CATEGORY)
        n_spikes = sum(1 for e in all_events if e["category"] == "Pollution Spikes")
        n_home = sum(1 for e in all_events if e["category"] == "Home Activity")
        n_maint = sum(1 for e in all_events if e["category"] == "Maintenance")
        render_html(
            f"""
            <div style="text-align:right; font-size:0.78rem; opacity:0.72;">
                <b>{n_notes}</b> noted · Detected: <b>{n_spikes}</b> spikes · <b>{n_home}</b> home · <b>{n_maint}</b> maintenance
            </div>
            """
        )

    filtered = [e for e in all_events if e["category"] in active_cats]

    cat_order = {NOTES_CATEGORY: -1, "Pollution Spikes": 0, "Home Activity": 1, "Maintenance": 2}
    type_counts: dict[str, int] = {}
    type_meta: dict[str, dict] = {}
    for ev in filtered:
        t = ev["type"]
        type_counts[t] = type_counts.get(t, 0) + 1
        if t not in type_meta:
            type_meta[t] = ev

    sorted_types = sorted(
        type_meta.keys(),
        key=lambda t: (cat_order.get(type_meta[t]["category"], 9), -type_counts[t], t),
    )
    lane_label_for = {t: f"{t} ({type_counts[t]})" for t in sorted_types}

    lanes_bottom_to_top = [lane_label_for[t] for t in reversed(sorted_types)]
    if "Maintenance" in active_cats and not any(
        e["category"] == "Maintenance" for e in filtered
    ):
        lanes_bottom_to_top.insert(0, "Maintenance (0)")

    if not lanes_bottom_to_top:
        st.info("No events detected in the selected date range and active layers.")
        return

    fig = go.Figure()

    for ev in filtered:
        if ev["duration_min"] >= 2 and ev["end_ts"] > ev["start_ts"]:
            y_lbl = lane_label_for[ev["type"]]
            fig.add_trace(
                go.Scatter(
                    x=[ev["start_ts"], ev["end_ts"]],
                    y=[y_lbl, y_lbl],
                    mode="lines",
                    line=dict(color=ev["color"], width=11),
                    opacity=0.38,
                    customdata=[ev["hover"], ev["hover"]],
                    hovertemplate="%{customdata}<extra></extra>",
                    showlegend=False,
                )
            )

    for cat in (NOTES_CATEGORY, "Pollution Spikes", "Home Activity", "Maintenance"):
        cat_evs = [e for e in filtered if e["category"] == cat]
        if not cat_evs:
            continue
        fig.add_trace(
            go.Scatter(
                x=[e["focus_ts"] for e in cat_evs],
                y=[lane_label_for[e["type"]] for e in cat_evs],
                mode="markers",
                name=cat,
                legendgroup=cat,
                marker=dict(
                    color=[e["color"] for e in cat_evs],
                    symbol=[e["symbol"] for e in cat_evs],
                    size=11,
                    line=dict(color="#0B1220", width=1.5),
                ),
                customdata=[e["hover"] for e in cat_evs],
                hovertemplate="%{customdata}<extra></extra>",
            )
        )

    if "Maintenance (0)" in lanes_bottom_to_top:
        fig.add_trace(
            go.Scatter(
                x=[view.index.min()],
                y=["Maintenance (0)"],
                mode="markers",
                marker=dict(opacity=0, size=1),
                hoverinfo="skip",
                showlegend=False,
            )
        )

    fig.update_yaxes(
        categoryorder="array",
        categoryarray=lanes_bottom_to_top,
        gridcolor="rgba(148,163,184,0.12)",
        zeroline=False,
        tickfont=dict(size=12),
    )
    fig.update_xaxes(
        range=[view.index.min(), view.index.max()],
        gridcolor="rgba(148,163,184,0.10)",
        showspikes=True,
        spikemode="across",
        spikesnap="cursor",
        spikecolor="rgba(148,163,184,0.35)",
        spikethickness=1,
        spikedash="dot",
    )
    fig.update_layout(
        height=max(250, 44 * len(lanes_bottom_to_top) + 75),
        margin=dict(l=10, r=10, t=38, b=10),
        hovermode="closest",
        legend=dict(
            orientation="h",
            yanchor="bottom",
            y=1.02,
            x=0,
            font=dict(size=12),
            itemsizing="constant",
        ),
        paper_bgcolor="rgba(0,0,0,0)",
        plot_bgcolor="rgba(255,255,255,0.02)",
    )

    if not filtered:
        st.info("No events detected in the selected date range.")
    st.plotly_chart(fig, use_container_width=True, config={"displayModeBar": False})

    if user_events:
        with st.expander(f"Your notes ({len(user_events)})"):
            for ue in reversed(user_events[-30:]):
                label, color = USER_EVENT_TYPES[ue["type"]]
                n_l, n_r = st.columns([6.0, 1.0], vertical_alignment="center")
                n_l.markdown(
                    f"<span style='color:{color};'>★</span> **{ue['ts']:%a %d %b %H:%M}** · {label}"
                    + (f" — <i>{html_lib.escape(ue['note'])}</i>" if ue["note"] else ""),
                    unsafe_allow_html=True,
                )
                n_r.button("Delete", key=f"ue_del_{ue['id']}", on_click=delete_user_event_cb, args=(ue["id"],))


def detect_spikes(view: pd.DataFrame, col: str, threshold: float) -> pd.DataFrame:
    s = view[col].resample("1min").mean().interpolate(limit=3).dropna()
    if s.empty:
        return pd.DataFrame()

    above = s > threshold
    groups = (above != above.shift()).cumsum()
    events = []

    for _, seg in s.groupby(groups):
        if not (seg > threshold).all() or len(seg) < 2:
            continue
        start_ts, end_ts, peak_ts = seg.index[0], seg.index[-1], seg.idxmax()
        peak_val = float(seg.max())
        end_val = float(seg.iloc[-1])
        is_ongoing = end_ts == s.index[-1]
        dur_min = int(round((end_ts - start_ts).total_seconds() / 60)) + 1
        recovery_min = max(1, int(round((end_ts - peak_ts).total_seconds() / 60)))
        cleanup_val: int | None = None if is_ongoing else recovery_min
        decay_rate = None if is_ongoing else round((peak_val - end_val) / recovery_min, 2)
        nearest_idx = int(np.abs(view.index - peak_ts).argmin())
        fan_mode = fmt_raw(view.iloc[nearest_idx].get("fnsp")) if len(view) > 0 else "—"

        events.append(
            {
                "Start": start_ts.strftime("%d %b %H:%M"),
                "Peak time": peak_ts.strftime("%d %b %H:%M"),
                "Peak value": round(peak_val, 3 if col == "hcho_app" else 1),
                "Cleared at": "Ongoing" if is_ongoing else end_ts.strftime("%d %b %H:%M"),
                "Duration (min)": dur_min,
                "Cleanup from peak (min)": cleanup_val,
                "Decay rate (/min)": decay_rate,
                "Fan at peak": fan_mode,
            }
        )

    return pd.DataFrame(events)


def run_diagnose() -> None:
    diag_path = Path(__file__).with_name("diagnose.py")
    try:
        proc = subprocess.run(
            [sys.executable, str(diag_path), "--json"],
            capture_output=True,
            text=True,
            timeout=25,
        )
        st.session_state["diagnose_report"] = json.loads(proc.stdout)
    except Exception as exc:
        st.session_state["diagnose_report"] = {"error": str(exc)}


def notify_payload_hash(payload: dict) -> str:
    return hashlib.sha256(json.dumps(payload, sort_keys=True).encode()).hexdigest()[:16]


def notify_payload(cfg: dict) -> dict:
    """notify_config.json for collector/notify.py, built from the dashboard settings."""
    return {
        "server": cfg["ntfy_server"].strip() or "https://ntfy.sh",
        "topic": cfg["ntfy_topic"].strip(),
        "quiet_hours": [int(cfg["notify_quiet_start"]), int(cfg["notify_quiet_end"])],
        "notify_recovery": bool(cfg["notify_recovery"]),
        "thresholds": {
            "pm25": cfg["thr_pm25_app"],
            "voc": cfg["thr_voc_app"],
            "hcho": cfg["thr_hcho_app"],
        },
        "enabled": {key: bool(cfg[f"notify_{key}"]) for key, _, _ in NOTIFY_RULES},
        "lat": cfg["outdoor_lat"],
        "lon": cfg["outdoor_lon"],
        "gios_pm25_sensors": _nearest_gios_pm25_ids(cfg["outdoor_lat"], cfg["outdoor_lon"]),
    }


def _nearest_gios_pm25_ids(lat: float, lon: float, limit: int = 4) -> list[int]:
    """PM2.5 sensor ids of the nearest GIOŚ stations (closest first) for the phone's forecast calibration."""
    try:
        ids = [sid for cand in _gios_nearest_pm_sensors(lat, lon) for sid in cand["pm25"]]
    except Exception:
        return []
    return ids[:limit]


def _ssh_collector(remote_cmd: str, stdin: str | None = None, timeout: float = 25) -> tuple[bool, str]:
    try:
        proc = subprocess.run(
            ["ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=8", COLLECTOR_SSH, remote_cmd],
            input=stdin,
            capture_output=True,
            text=True,
            timeout=timeout,
        )
    except subprocess.TimeoutExpired:
        return False, "SSH timed out — is the collector online (Tailscale)?"
    except FileNotFoundError:
        return False, "ssh not found on this machine"
    out = (proc.stdout + proc.stderr).strip()
    return proc.returncode == 0, out


def push_notify_config_cb() -> None:
    payload = notify_payload(current_settings())
    body = json.dumps(payload, indent=2)
    ok, out = _ssh_collector(
        "cat > ~/notify_config.json.tmp && chmod 600 ~/notify_config.json.tmp && mv ~/notify_config.json.tmp ~/notify_config.json",
        stdin=body,
    )
    if ok:
        st.session_state["cfg_notify_pushed_hash"] = notify_payload_hash(payload)
        st.session_state["notify_msg"] = ("ok", f"Config pushed to the collector at {datetime_now_hm()}.")
    else:
        st.session_state["notify_msg"] = ("err", f"Push failed: {out or 'unknown SSH error'}")


def send_test_notification_cb() -> None:
    ok, out = _ssh_collector("python ~/notify.py --test")
    if ok:
        st.session_state["notify_msg"] = ("ok", "Test sent from the collector — check your phone.")
    elif "No such file" in out or "can't open file" in out:
        st.session_state["notify_msg"] = ("err", "notify.py is not on the collector yet — run ./deploy.sh.")
    else:
        st.session_state["notify_msg"] = ("err", f"Test failed: {out[-300:] or 'unknown error'}")


def datetime_now_hm() -> str:
    return pd.Timestamp.now(tz=TIMEZONE).strftime("%H:%M")


def render_notifications_settings() -> None:
    with st.container(border=True):
        cfg = current_settings()
        payload = notify_payload(cfg)
        pushed = cfg["notify_pushed_hash"] == notify_payload_hash(payload)
        if not payload["topic"]:
            status = "<span style='color:#94A3B8;'>Off — set a topic to enable</span>"
        elif pushed:
            status = "<span style='color:#22C55E;'>Collector is up to date</span>"
        else:
            status = "<span style='color:#F59E0B;'>Changes not pushed to the collector yet</span>"
        section_header("zap", "Notifications (ntfy)", status)

        n1, n2, n3, n4 = st.columns([1.4, 1.6, 0.7, 0.7])
        n1.text_input("Server", key="cfg_ntfy_server")
        n2.text_input(
            "Topic",
            key="cfg_ntfy_topic",
            placeholder="dyson-xxxxxxxxxxxx",
            help="Subscribe to the same topic in the ntfy app. Anyone who knows the name can read it — keep it random.",
        )
        hours = list(range(24))
        n3.selectbox("Quiet from", hours, key="cfg_notify_quiet_start", format_func=lambda h: f"{h:02d}:00")
        n4.selectbox(
            "Quiet until",
            hours,
            key="cfg_notify_quiet_end",
            format_func=lambda h: f"{h:02d}:00",
            help="No notifications in this window (same hours = never quiet). Empty water tank, thunderstorm and collector power alerts still come through.",
        )

        groups: dict[str, list] = {}
        for key, label, group in NOTIFY_RULES:
            groups.setdefault(group, []).append((key, label))
        g_cols = st.columns(len(groups) + 1)
        for g_col, (group, items) in zip(g_cols, groups.items()):
            g_col.markdown(f"**{group}**")
            for key, label in items:
                g_col.toggle(label, key=f"cfg_notify_{key}")
        g_cols[-1].markdown("**Options**")
        g_cols[-1].toggle("Also notify when back to normal", key="cfg_notify_recovery")
        g_cols[-1].caption("Indoor limits come from **Alert thresholds** above.")

        b1, b2, b3 = st.columns([1.0, 1.0, 2.4], vertical_alignment="center")
        b1.button(
            "Push to collector",
            key="notify_push_btn",
            type="primary" if (payload["topic"] and not pushed) else "secondary",
            use_container_width=True,
            on_click=push_notify_config_cb,
        )
        b2.button(
            "Send test notification",
            key="notify_test_btn",
            use_container_width=True,
            disabled=not payload["topic"],
            on_click=send_test_notification_cb,
        )
        msg = st.session_state.get("notify_msg")
        if msg:
            (b3.success if msg[0] == "ok" else b3.error)(msg[1])


LOGO_FILE = Path(__file__).with_name("assets") / "logo.svg"  # optional; drop your own SVG here


def _logo_html() -> tuple[str, bool]:
    """(html, is_custom): user-supplied SVG logo if present, otherwise a neutral fan mark."""
    try:
        raw = LOGO_FILE.read_text(encoding="utf-8")
        raw = re.sub(r"<\?xml[^>]*\?>|<!DOCTYPE[^>]*>|<!--.*?-->", "", raw, flags=re.S).strip()
        raw = re.sub(r"<script.*?</script>", "", raw, flags=re.S | re.I)  # never inline scripts
        # Illustrator exports carry a <style> (e.g. .st0{fill:#231F20}) that would leak into the page
        # and paint the logo near-black on the dark theme: drop it and draw in the text color instead.
        raw = re.sub(r"<style.*?</style>", "", raw, flags=re.S | re.I)
        raw = re.sub(r'\s(?:class|style)="[^"]*"', "", raw)
        raw = re.sub(r'\sfill="(?!none)[^"]*"', ' fill="currentColor"', raw)
        raw = re.sub(r"<svg\b", '<svg fill="currentColor"', raw, count=1)
        if raw.startswith("<svg"):
            return f'<span class="dx-logo" style="color:#E6EDF7;">{raw}</span>', True
    except OSError:
        pass
    return ((
        '<span style="width:38px; height:38px; border-radius:11px; display:inline-flex; align-items:center; '
        'justify-content:center; background:linear-gradient(135deg,#2DD4BF33,#38BDF822); color:#2DD4BF; '
        f'border:1px solid #2DD4BF55;">{svg("fan", 22)}</span>'
    ), False)


def build_verdict(df: pd.DataFrame, cfg: dict) -> list[tuple[str, str]]:
    """Short status phrases, most urgent first: [(level, icon, html)], level ∈ danger/warn/good/info.

    Icons match the cards they summarise (shield = Overall AQI, tank, filter, outdoor).
    """
    last = df.iloc[-1]
    parts: list[tuple[int, str, str, str]] = []  # (priority, level, icon, html)

    # Indoor air: worst pollutant by Dyson severity
    scores = []
    for col in CORE_POLLUTANTS:
        val = float(last[col]) if pd.notna(last.get(col)) else np.nan
        t_idx, sc = severity_score(val, col)
        scores.append((sc, t_idx, col, val))
    sc, t_idx, col, val = max(scores)
    if t_idx >= 0:
        tier = TIERS[t_idx][0].lower()
        if t_idx == 0:
            parts.append((5, "good", "shield", f"air inside is <b>{tier}</b>"))
        else:
            unit = UNITS[col] if col not in ("voc_app", "nox_app") else "idx"
            val_s = f"{val:.3f}" if col == "hcho_app" else f"{val:.1f}" if col in ("voc_app", "nox_app") else f"{val:.0f}"
            parts.append((1, "danger" if t_idx >= 2 else "warn", "shield", f"air inside is <b>{tier}</b> — {SHORT_NAMES[col]} {val_s} {unit}"))

    # Water tank
    try:
        wt = predict_water_tank(df)
        if wt["status"] in ("Tank empty", "Tank removed") or wt["status"].startswith("Alert"):
            parts.append((0, "danger", "tank", "<b>Put the water tank back</b>" if wt["status"] == "Tank removed" else "<b>Refill the water tank now</b>"))
        elif wt["status"] == "OK":
            head = wt["headline"]
            text = head[0].lower() + head[1:] if head.startswith("Refill") else f"water: {head}"
            lvl = "warn" if wt["pct"] <= 20 else "info"
            parts.append((2 if lvl == "warn" else 6, lvl, "tank", text.replace("Refill ~", "refill water ~").replace("refill ~", "refill water ~")))
    except Exception:
        pass

    # Filter
    try:
        flt = predict_filter_life(df)
        if flt.get("valid"):
            when = pd.Timestamp(flt["est_date"]).strftime("%d %b")
            if flt["pct"] <= 10:
                parts.append((3, "warn", "filter", f"filter at <b>{flt['pct']:.0f}%</b>, replace by ~{when}"))
            else:
                parts.append((8, "info", "filter", f"filter good until ~{when}"))
    except Exception:
        pass

    # Outdoor
    try:
        outdoor = fetch_outdoor_warsaw(cfg["outdoor_lat"], cfg["outdoor_lon"])
        in_pm = float(last["pm25_app"]) if pd.notna(last.get("pm25_app")) else None
        vent = evaluate_ventilation(in_pm, outdoor, cfg["dew_comfort"])
        if outdoor and outdoor.get("pm25") is not None:
            advice = {
                "Keep closed (recirculate)": "keep windows closed",
                "Ventilation recommended": "good time to air",
                "Brief airing OK": "brief airing OK",
            }.get(vent["label"], vent["label"].lower())
            lvl = "good" if advice == "good time to air" else "info"
            parts.append((7, lvl, "outdoor", f"outside {outdoor['pm25']:.0f} µg/m³, {advice}"))
    except Exception:
        pass

    parts.sort(key=lambda p: p[0])
    out = [(lvl, icon, html) for _, lvl, icon, html in parts]
    if out:  # sentence case
        lvl0, ic0, h0 = out[0]
        idx = 3 if h0.startswith("<b>") else 0
        out[0] = (lvl0, ic0, h0[:idx] + h0[idx].upper() + h0[idx + 1:])
    return out


def app_header_html(df: pd.DataFrame, cfg: dict) -> str:
    last = df.iloc[-1]
    age_min = (pd.Timestamp.now(tz=TIMEZONE) - df.index[-1]).total_seconds() / 60
    if age_min <= 5:
        st_lbl, st_col = "Connected", "#22C55E"
    elif age_min <= 30:
        st_lbl, st_col = "Delayed", "#F59E0B"
    else:
        st_lbl, st_col = "Offline", "#EF4444"
    age_txt = "just now" if age_min < 1.5 else (f"{age_min:.0f} min ago" if age_min < 120 else f"{age_min / 60:.1f} h ago")
    pwr = fmt_raw(last.get("fpwr"))
    fan = fmt_raw(last.get("fnsp"))
    dev_txt = f"Purifier {pwr}" + (f" · fan {fan.lstrip('0') or fan}" if pwr == "ON" else "")

    colors = {"danger": "#F87171", "warn": "#FBBF24", "good": "#4ADE80", "info": "#E6EDF7"}
    verdict = "".join(
        f"<span style='display:inline-flex; align-items:center; gap:6px; margin:2px 16px 2px 0; color:{colors[lvl]}; white-space:nowrap;'>"
        f"<span style='display:inline-flex; opacity:0.85;'>{svg(icon, 15)}</span><span>{html}</span></span>"
        for lvl, icon, html in build_verdict(df, cfg)
    )
    logo, custom_logo = _logo_html()
    # A wordmark logo already says "dyson", so only the accent word follows it.
    title = '<span style="color:#2DD4BF;">Extended</span>' if custom_logo else 'Dyson <span style="color:#2DD4BF;">Extended</span>'
    pulse = (
        f"<span style='position:relative; width:10px; height:10px; display:inline-block;'>"
        f"<span style='position:absolute; inset:0; border-radius:50%; background:{st_col}; opacity:0.35; transform:scale(1.9);'></span>"
        f"<span style='position:absolute; inset:0; border-radius:50%; background:{st_col};'></span></span>"
    )
    return f"""
    <div style="display:flex; align-items:center; gap:22px; flex-wrap:wrap; padding:14px 18px; margin:0 0 6px 0;
                border-radius:16px; border:1px solid rgba(255,255,255,0.08);
                background:linear-gradient(100deg, rgba(45,212,191,0.07), rgba(56,189,248,0.03) 45%, rgba(255,255,255,0.015));">
        <div style="display:flex; align-items:center; gap:12px; flex:0 0 auto;">
            {logo}
            <div>
                <div style="font-size:1.25rem; font-weight:800; letter-spacing:0.01em; line-height:1.1;">{title}</div>
                <div style="font-size:0.72rem; opacity:0.55; margin-top:2px;">Purifier Humidify+Cool Formaldehyde · PH2</div>
            </div>
        </div>
        <div style="flex:1 1 380px; min-width:260px; font-size:0.95rem; font-weight:500; line-height:1.45;
                    padding-left:22px; border-left:1px solid rgba(255,255,255,0.08);">{verdict or "—"}</div>
        <div style="flex:0 0 auto; text-align:right;">
            <div style="display:inline-flex; align-items:center; gap:9px; padding:5px 12px; border-radius:999px;
                        background:{st_col}1A; border:1px solid {st_col}55; color:{st_col}; font-weight:700; font-size:0.82rem;">
                {pulse}{st_lbl}
            </div>
            <div style="font-size:0.7rem; opacity:0.55; margin-top:5px;">Updated {age_txt} · {dev_txt}</div>
        </div>
    </div>"""


def render_settings_tab() -> None:
    """Global settings; every change is written to SETTINGS_FILE right away."""
    section_header("sliders", "Settings", f"Saved automatically to <code>~/{SETTINGS_FILE.relative_to(Path.home())}</code>")

    c_left, c_right = st.columns(2, gap="large")
    with c_left:
        with st.container(border=True):
            section_header("pulse", "Overview display & room")
            st.segmented_control(
                "Sparkline window (Right now / Current state)",
                options=SPARKLINE_WINDOWS,
                selection_mode="single",
                key="cfg_sparkline_window",
            )
            st.number_input(
                "Room volume (m³)",
                min_value=10.0,
                max_value=250.0,
                step=5.0,
                key="cfg_room_volume_m3",
                help="Used for the air-changes-per-hour (ACH) estimate.",
            )
        with st.container(border=True):
            section_header("thermometer", "Comfort ranges")
            st.slider("Temperature comfort (°C)", 15.0, 28.0, step=0.5, key="cfg_temp_comfort")
            st.slider(
                "Humidity: dew point range (°C)",
                2.0,
                18.0,
                step=0.5,
                key="cfg_dew_comfort",
                help="7–12 °C tracks Dyson's auto humidity target (~45–50% at 21–22 °C).",
            )
            st.slider(
                "Healthy humidity band (%)",
                20.0,
                70.0,
                step=1.0,
                key="cfg_hum_band",
                help="Weekly report counts hours outside this band; the humidity target is also clamped to it.",
            )
    with c_right:
        with st.container(border=True):
            section_header("timeline", "Alert thresholds", "Event timeline · Weekly report · WHO/Strict bands")
            t_cols = st.columns(len(SPIKE_THRESHOLD_FIELDS))
            for t_col, (col, label, vmin, vstep, fmt) in zip(t_cols, SPIKE_THRESHOLD_FIELDS):
                t_col.number_input(
                    label,
                    min_value=vmin,
                    step=vstep,
                    format=fmt,
                    key=f"cfg_thr_{col}",
                    help=STRICT_THRESHOLDS[col][2],
                )
            st.caption("Defaults: WHO 24h guidelines for PM, WHO 30-min for HCHO, Dyson \"Moderate\" cutoff for VOC/NO₂.")
        with st.container(border=True):
            lat = float(st.session_state.get("cfg_outdoor_lat", OUTDOOR_LAT))
            lon = float(st.session_state.get("cfg_outdoor_lon", OUTDOOR_LON))
            try:
                near = _gios_nearest_pm_sensors(lat, lon)
            except Exception:
                near = []
            near_txt = (
                f"Nearest GIOŚ PM station: <b>{html_lib.escape(gios_short_name(near[0]['station']))}</b> ({near[0]['km']:.1f} km)"
                if near
                else "No GIOŚ station found — outdoor data falls back to the Open-Meteo model"
            )
            section_header("outdoor", "Outdoor location", near_txt)
            l1, l2 = st.columns(2)
            l1.number_input("Latitude", min_value=-90.0, max_value=90.0, step=0.001, format="%.4f", key="cfg_outdoor_lat")
            l2.number_input("Longitude", min_value=-180.0, max_value=180.0, step=0.001, format="%.4f", key="cfg_outdoor_lon")
            st.caption("Used for GIOŚ (Poland only) and Open-Meteo weather. Tip: right-click a spot in Google Maps to copy its coordinates.")
        with st.container(border=True):
            section_header("sparkles", "AI Briefing")
            a1, a2 = st.columns([1.3, 1.0])
            a1.selectbox("Free model", FREE_MODEL_PRESETS, key="cfg_ai_model")
            a2.text_input(
                "OpenRouter API key",
                type="password",
                placeholder="sk-or-v1-...",
                key="cfg_ai_api_key",
                help=f"Saved as {API_KEY_VAR} in {ENV_FILE.name} next to app.py (gitignored, chmod 600). Leave empty to use the shell environment.",
            )
            st.text_input("Base URL", key="cfg_ai_base_url")
            if st.session_state.get("cfg_ai_api_key", "").strip():
                st.caption(f"Key stored in `{ENV_FILE}`.")
            elif os.environ.get(API_KEY_VAR):
                st.caption(f"Using `{API_KEY_VAR}` from the shell environment.")
            else:
                st.caption("No API key set — AI Briefing is disabled until you add one.")

    render_notifications_settings()

    with st.container(border=True):
        p_l, p_r = st.columns([3.0, 1.0], vertical_alignment="center")
        with p_l:
            section_header("shield", "Pipeline health")
            st.caption("Checks Tailscale, collector API, Termux SSH, Syncthing CSV freshness and Streamlit.")
        p_r.button("Diagnose setup", use_container_width=True, key="diagnose_setup_btn", on_click=run_diagnose)
    if "diagnose_report" in st.session_state:
        rep = st.session_state["diagnose_report"]
        with st.container(border=True):
            d_hdr_l, d_hdr_r = st.columns([4.0, 1.0], vertical_alignment="center")
            if "error" in rep:
                d_hdr_l.error(f"Diagnostics failed: {rep['error']}")
            else:
                checks = rep.get("checks", [])
                fails = sum(1 for c in checks if c.get("status") == "FAIL")
                warns = sum(1 for c in checks if c.get("status") == "WARN")
                ts_str = rep.get("timestamp", "")[:19].replace("T", " ")
                if fails == 0 and warns == 0:
                    d_hdr_l.markdown(f"**Pipeline Health Check** · :green[ALL SYSTEMS HEALTHY] ({ts_str})")
                elif fails == 0:
                    d_hdr_l.markdown(f"**Pipeline Health Check** · :orange[DEGRADED ({warns} warning)] ({ts_str})")
                else:
                    d_hdr_l.markdown(f"**Pipeline Health Check** · :red[UNHEALTHY ({fails} failed, {warns} warning)] ({ts_str})")

                badge_colors = {"OK": "#22C55E", "WARN": "#F59E0B", "FAIL": "#EF4444", "SKIP": "#94A3B8"}
                rows_html = []
                for c in checks:
                    st_code = c.get("status", "SKIP")
                    col = badge_colors.get(st_code, "#94A3B8")
                    fix_html = (
                        f"<div style='font-size:0.72rem; opacity:0.72; margin-left:56px;'>↳ Fix: <code>{c['fix']}</code></div>"
                        if c.get("fix") and st_code in ("WARN", "FAIL")
                        else ""
                    )
                    rows_html.append(
                        f"<div style='margin:4px 0; font-size:0.82rem;'>"
                        f"<span style='display:inline-block; width:48px; text-align:center; font-weight:700; font-size:0.72rem; color:{col}; border:1px solid {col}66; background:{col}18; border-radius:6px; padding:1px 4px; margin-right:8px;'>{st_code}</span>"
                        f"<b>{c.get('name', '')}</b> — <span style='opacity:0.85;'>{c.get('detail', '')}</span>"
                        f"{fix_html}</div>"
                    )
                render_html("".join(rows_html))
            if d_hdr_r.button("Dismiss", key="diagnose_dismiss_btn", use_container_width=True):
                del st.session_state["diagnose_report"]
                st.rerun()

    st.button("Reset all settings to defaults", key="cfg_reset_btn", on_click=reset_settings_cb)

    values = current_settings()
    if values != st.session_state.get("cfg_saved"):
        try:
            save_settings(values)
            st.session_state["cfg_saved"] = dict(values)
            st.toast("Settings saved", icon=":material/check:")
        except OSError as exc:
            st.error(f"Could not save settings: {exc}")

    new_key = st.session_state.get("cfg_ai_api_key", "").strip()
    if new_key != st.session_state.get("cfg_env_key_saved", ""):
        try:
            write_env_value(API_KEY_VAR, new_key)
            st.session_state["cfg_env_key_saved"] = new_key
            st.toast(f"API key saved to {ENV_FILE.name}" if new_key else f"API key removed from {ENV_FILE.name}",
                     icon=":material/key:")
        except OSError as exc:
            st.error(f"Could not write {ENV_FILE.name}: {exc}")


@st.fragment(run_every=60)
def dashboard():
    if not DATA_FILE.exists():
        st.error(f"Data file not found: {DATA_FILE.resolve()}")
        st.stop()

    df = load_data(DATA_FILE, DATA_FILE.stat().st_mtime)

    init_settings_state()

    header_slot = st.container()  # filled after the settings are read, but shown above the tabs
    tab_overview, tab_charts, tab_weekly, tab_monthly, tab_settings = st.tabs(
        ["Overview", "Charts & Deep Dive", "Weekly Report", "Monthly Report", "Settings"]
    )

    # Settings are rendered first (tabs can be filled in any order) so every
    # other tab in this run already sees the freshly edited values.
    with tab_settings:
        render_settings_tab()
    cfg = current_settings()
    temp_comfort = cfg["temp_comfort"]
    dew_comfort = cfg["dew_comfort"]
    win_choice = cfg["sparkline_window"]
    room_vol = cfg["room_volume_m3"]
    spike_thresholds = {col: cfg[f"thr_{col}"] for col, *_ in SPIKE_THRESHOLD_FIELDS}
    with header_slot:
        render_html(app_header_html(df, cfg))

    # ==========================================================================
    # TAB 1: OVERVIEW (RIGHT NOW + CURRENT STATE + 24H QUICK SUMMARY)
    # ==========================================================================
    with tab_overview:
        last = df.iloc[-1]
        age_min = int((pd.Timestamp.now(tz=TIMEZONE) - df.index[-1]).total_seconds() // 60)
        age_text = f"{age_min} min ago" if age_min < 120 else f"{age_min / 60:.1f} h ago"
        last_ts_str = df.index[-1].strftime("%d %b %Y, %H:%M")

        live_scores = []
        for col in CORE_POLLUTANTS:
            val = float(last[col]) if pd.notna(last.get(col)) else np.nan
            t_idx, score = severity_score(val, col)
            live_scores.append(
                {
                    "col": col,
                    "name": SHORT_NAMES[col],
                    "val": val,
                    "display": format_val(col, val),
                    "tier_idx": t_idx,
                    "score": score,
                }
            )

        ranked_live = sorted(live_scores, key=lambda x: x["score"], reverse=True)
        top_p = ranked_live[0]
        overall_tier, overall_color, _ = (
            TIERS[top_p["tier_idx"]] if top_p["tier_idx"] >= 0 else ("Unknown", "#94A3B8", "")
        )
        overall_text = "#0B1220" if top_p["tier_idx"] in (0, 1, 2) else "#FFFFFF"

        if pd.isna(top_p["val"]):
            dom_val_str = "—"
        elif top_p["col"] == "hcho_app":
            dom_val_str = f"{top_p['val']:.3f} mg/m³"
        elif top_p["col"] in ("voc_app", "nox_app"):
            dom_val_str = f"{top_p['val']:.1f} idx"
        else:
            dom_val_str = f"{top_p['val']:.0f} µg/m³"

        hdr_l, hdr_r = st.columns([2.2, 1.8], vertical_alignment="center")
        with hdr_l:
            section_header("pulse", "Right now")
        with hdr_r:
            render_html(
                f"""
                <div style="text-align:right; font-size:0.82rem; opacity:0.65;">
                    Last reading: {last_ts_str} ({age_text})
                </div>
                """
            )

        if age_min > 15:
            st.warning(f"Latest reading is {age_text}. Check Termux logger or Syncthing.")

        win_hours = int(win_choice.rstrip("h"))
        resample_rule = {"3h": "1min", "6h": "2min", "12h": "5min", "24h": "10min"}[win_choice]
        win_df = df[df.index > (df.index[-1] - pd.Timedelta(hours=win_hours))]
        min_spans = {
            "pm25_app": 2.0,
            "pm10_app": 2.0,
            "voc_app": 0.4,
            "nox_app": 0.4,
            "hcho_app": 0.005,
            "temp_c": 0.4,
            "humidity_pct": 2.0,
        }

        aqi_scores = pd.DataFrame(index=win_df.index)
        for c in CORE_POLLUTANTS:
            if c in win_df.columns:
                aqi_scores[c] = win_df[c].apply(lambda v: severity_score(v, c)[1])
        aqi_series = aqi_scores.max(axis=1).resample(resample_rule).mean().dropna()
        aqi_spark = sparkline_svg(
            aqi_series,
            color=overall_text,
            height=34,
            min_span=0.5,
            ref_line=1.0,
            fill_opacity=0.22,
            uid="aqi_main",
        )

        p_cols = st.columns(6)
        with p_cols[0]:
            render_html(
                f"""
                <div style="background:{overall_color}; color:{overall_text}; border:1px solid rgba(255,255,255,0.18); border-radius:12px; padding:14px 16px; box-shadow:0 4px 14px {overall_color}44;">
                    <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:4px;">
                        <span style="display:inline-flex; align-items:center; gap:6px; font-size:0.85rem; font-weight:700; opacity:0.88;">
                            {svg("shield", 15)} Overall AQI
                        </span>
                        <span style="font-size:0.72rem; font-weight:800; background:rgba(0,0,0,0.14); padding:2px 8px; border-radius:999px;">IJP</span>
                    </div>
                    <div style="font-size:1.55rem; font-weight:900; line-height:1.2; margin-bottom:10px;">
                        {overall_tier}
                    </div>
                    <div style="height:10px; display:flex; align-items:center; font-size:0.78rem; font-weight:700;">
                        Dominant: {top_p['name']}
                    </div>
                    <div style="display:flex; justify-content:space-between; font-size:0.70rem; font-weight:600; opacity:0.8; margin-top:5px;">
                        <span>Level: {dom_val_str}</span>
                    </div>
                    <div style="margin-top:10px; padding-top:8px; border-top:1px solid rgba(0,0,0,0.14);">
                        <div style="display:flex; justify-content:space-between; font-size:0.67rem; font-weight:700; opacity:0.75; margin-bottom:2px;">
                            <span>Severity ({win_choice})</span>
                            <span>Good &lt;1.0</span>
                        </div>
                        {aqi_spark}
                    </div>
                </div>
                """
            )

        for box, item in zip(p_cols[1:], live_scores):
            with box:
                col_name = item["col"]
                tier_color = TIERS[item["tier_idx"]][1] if item["tier_idx"] >= 0 else "#94A3B8"
                s_win = (
                    win_df[col_name].resample(resample_rule).mean().dropna()
                    if col_name in win_df.columns
                    else pd.Series(dtype=float)
                )
                if not s_win.empty:
                    dec = 3 if col_name == "hcho_app" else (1 if col_name in ("voc_app", "nox_app") else 0)
                    r_lbl = f"{s_win.min():.{dec}f}–{s_win.max():.{dec}f}"
                else:
                    r_lbl = "—"
                sp_html = sparkline_svg(
                    s_win,
                    color=tier_color,
                    height=34,
                    min_span=min_spans[col_name],
                    ref_line=DYSON_CUTOFFS[col_name][0],
                    uid=col_name,
                )
                render_html(pollutant_card_html(item, spark_html=sp_html, range_label=r_lbl))

        st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)

        c_temp, c_hum, c_out = st.columns(3)
        with c_temp:
            if pd.notna(last.get("temp_c")):
                t_now = float(last["temp_c"])
                t_lo, t_hi = temp_comfort
                t_status = "Optimal" if (t_lo <= t_now <= t_hi) else ("Cool" if t_now < t_lo else "Warm")
                t_win = win_df["temp_c"].resample(resample_rule).mean().dropna()
                t_lbl = f"{win_choice}: {t_win.min():.1f}–{t_win.max():.1f}°C" if not t_win.empty else ""
                render_html(
                    climate_bar_html(
                        title="Temperature",
                        val=t_now,
                        unit="°C",
                        scale_min=14.0,
                        scale_max=30.0,
                        opt_low=t_lo,
                        opt_high=t_hi,
                        status_text=t_status,
                        subtitle=f"Target {t_lo:.1f}–{t_hi:.1f} °C",
                        icon_name="thermometer",
                        spark_html="",
                        range_label=t_lbl,
                    )
                )

        with c_hum:
            if pd.notna(last.get("humidity_pct")) and pd.notna(last.get("temp_c")):
                h_now = float(last["humidity_pct"])
                t_now = float(last["temp_c"])
                h_lo, h_mid, h_hi = optimal_humidity(t_now, *dew_comfort)
                h_status = "Optimal" if (h_lo <= h_now <= h_hi) else ("Dry" if h_now < h_lo else "Humid")

                haut_on = str(last.get("haut", "")).upper() == "ON"
                target_num = (
                    pd.to_numeric(last.get("rect"), errors="coerce")
                    if haut_on
                    else pd.to_numeric(last.get("humt"), errors="coerce")
                )
                target_label = f" · Target: {target_num:.0f}%" if pd.notna(target_num) else ""

                h_win = win_df["humidity_pct"].resample(resample_rule).mean().dropna()
                h_lbl = f"{win_choice}: {h_win.min():.0f}–{h_win.max():.0f}%" if not h_win.empty else ""
                render_html(
                    climate_bar_html(
                        title="Relative Humidity",
                        val=h_now,
                        unit="%",
                        scale_min=20.0,
                        scale_max=80.0,
                        opt_low=float(h_lo),
                        opt_high=float(h_hi),
                        status_text=h_status,
                        subtitle=f"Ideal ~{h_mid:.0f}%{target_label}",
                        target_val=float(target_num) if pd.notna(target_num) else None,
                        icon_name="droplet",
                        spark_html="",
                        range_label=h_lbl,
                    )
                )

        with c_out:
            outdoor = fetch_outdoor_warsaw(cfg["outdoor_lat"], cfg["outdoor_lon"])
            in_pm25 = float(last.get("pm25_app")) if pd.notna(last.get("pm25_app")) else None
            vent = evaluate_ventilation(in_pm25, outdoor, dew_comfort)
            if outdoor and outdoor.get("pm25") is not None:
                out_pm25_s = f"{outdoor['pm25']:.0f}"
                out_pm10_s = f"{outdoor['pm10']:.0f}" if outdoor.get("pm10") is not None else "—"
                out_t_s = f"{outdoor['temp_c']:.1f}°C" if outdoor.get("temp_c") is not None else "—"
                out_h_s = f"{outdoor['humidity_pct']:.0f}%" if outdoor.get("humidity_pct") is not None else "—"
                if outdoor.get("source") == "gios":
                    out_title = f"Outdoor · {gios_short_name(outdoor.get('station_name'))}"
                    m_at = outdoor.get("measured_at")
                    st_tag = f"GIOŚ {outdoor.get('station_km', 0):.1f} km" + (
                        f" · {m_at.strftime('%H:%M')}" if m_at is not None else ""
                    )
                else:
                    out_title = "Outdoor · model estimate"
                    st_tag = "Open-Meteo (GIOŚ unavailable)"
                delta_s = st_tag
                out_bg = vent["color"]
                out_text = "#FFFFFF" if out_bg == "#EF4444" else "#0B1220"
                render_html(
                    f"""
                    <div style="background:{out_bg}; color:{out_text}; border:1px solid rgba(255,255,255,0.18); border-radius:12px; padding:14px 16px; min-height:132px; display:flex; flex-direction:column; justify-content:space-between; box-shadow:0 4px 14px {out_bg}44;">
                        <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:4px;">
                            <span style="display:inline-flex; align-items:center; gap:7px; font-size:0.88rem; font-weight:700; opacity:0.9;">
                                {svg("outdoor", 16)}{out_title}
                            </span>
                            <span style="font-size:0.73rem; font-weight:800; color:{out_text}; background:rgba(0,0,0,0.15); padding:2px 8px; border-radius:999px;">
                                {vent['label']}
                            </span>
                        </div>
                        <div style="display:flex; align-items:baseline; gap:10px; margin-bottom:8px;">
                            <span style="font-size:1.6rem; font-weight:800;">{out_pm25_s} µg/m³</span>
                            <span style="font-size:0.8rem; font-weight:600; opacity:0.82;">PM10 {out_pm10_s} · {out_t_s} / {out_h_s}</span>
                        </div>
                        <div style="display:flex; justify-content:space-between; gap:8px; font-size:0.72rem; font-weight:600; opacity:0.8;">
                            <span>{vent['reason']}</span>
                            <span style="white-space:nowrap;">{delta_s}</span>
                        </div>
                    </div>
                    """
                )
            else:
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; min-height:132px; display:flex; flex-direction:column; justify-content:space-between;">
                        <div style="display:flex; justify-content:space-between; align-items:center;">
                            <span style="display:inline-flex; align-items:center; gap:7px; font-size:0.88rem; font-weight:600; opacity:0.9;">
                                {svg("outdoor", 16)}Outdoor
                            </span>
                            <span style="font-size:0.73rem; font-weight:700; color:#94A3B8; background:rgba(255,255,255,0.06); padding:2px 8px; border-radius:999px;">
                                Offline
                            </span>
                        </div>
                        <div style="font-size:1.15rem; font-weight:700; opacity:0.6;">Unavailable</div>
                        <div style="font-size:0.70rem; opacity:0.5;">GIOŚ &amp; Open-Meteo unreachable</div>
                    </div>
                    """
                )

        # --- OUTDOOR OUTLOOK (forecast-based airing advice) ---
        outlook = build_outdoor_outlook(
            fetch_outdoor_forecast(cfg["outdoor_lat"], cfg["outdoor_lon"]),
            outdoor,
            in_pm25,
            dew_comfort,
            cfg["thr_pm25_app"],
        )
        st.markdown("<div style='height:14px;'></div>", unsafe_allow_html=True)
        if outlook:
            src = (
                f"PM2.5: CAMS forecast calibrated to GIOŚ (×{outlook['factor']:.2f})"
                if outlook["factor"]
                else "PM2.5: CAMS model forecast"
            )
            section_header("outdoor", f"Outdoor outlook · next {OUTLOOK_HOURS} h", f"{src} · weather: Open-Meteo")
            strip_html, side_html = outdoor_outlook_html(outlook, cfg["thr_pm25_app"])
            o_l, o_r = st.columns([2.3, 1.0], gap="medium")
            with o_l:
                render_html(strip_html)
            with o_r:
                render_html(side_html)
        else:
            section_header("outdoor", "Outdoor outlook", "Forecast unavailable (Open-Meteo unreachable)")

        st.divider()

        # --- CURRENT STATE ---
        section_header("sliders", "Current state")

        pwr = fmt_raw(last.get("fpwr"))
        fnsp = fmt_raw(last.get("fnsp"))
        auto_m = fmt_raw(last.get("auto"))
        nmod_raw = fmt_raw(last.get("nmod"))
        night_on = str(last.get("nmod", "")).strip().upper() == "ON"
        hume_on = str(last.get("hume", "")).upper() == "HUMD"
        msta_on = str(last.get("msta", "")).upper() == "HUMD"
        haut_on = str(last.get("haut", "")).upper() == "ON"
        ach_val, ach_sub = estimate_ach(pwr, fnsp, room_vol, nmod_raw)

        fan_sub = "Night mode: ON (max 4)" if night_on else ("Night mode: OFF" if nmod_raw != "—" else "1–10 or AUTO")

        flow_val, flow_sub = airflow_text(last)
        osc_val, osc_sub = oscillation_text(last)
        st_cols = st.columns(7)
        state_cards = [
            ("power", "Power", pwr, f"Auto purify: {auto_m}"),
            ("fan", "Fan speed", fnsp, fan_sub),
            ("pulse", "Air changes", ach_val, ach_sub),
            ("mist", "Humidifier", "ON" if hume_on else "OFF", f"Mist active: {'YES' if msta_on else 'NO'}"),
            (
                "target",
                "Humidity target",
                f"{fmt_raw(last.get('rect'))}%" if haut_on else f"{fmt_raw(last.get('humt'))}%",
                "Auto (rect)" if haut_on else "Manual (humt)",
            ),
            ("wind", "Airflow", flow_val, flow_sub),
            ("oscillate", "Oscillation", osc_val, osc_sub),
        ]

        for col_box, (icon_key, label, val_txt, sub_txt) in zip(st_cols, state_cards):
            with col_box:
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:12px 14px;">
                        <div style="display:flex; align-items:center; gap:6px; font-size:0.78rem; opacity:0.72; margin-bottom:4px;">
                            {svg(icon_key, 15)} <span>{label}</span>
                        </div>
                        <div style="font-size:1.3rem; font-weight:700; line-height:1.25; white-space:nowrap; overflow:hidden; text-overflow:ellipsis;">{val_txt}</div>
                        <div style="font-size:0.72rem; opacity:0.55; margin-top:4px; white-space:nowrap; overflow:hidden; text-overflow:ellipsis;" title="{html_lib.escape(str(sub_txt))}">{sub_txt}</div>
                    </div>
                    """
                )

        st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)

        m_col1, m_col2, m_col3 = st.columns([2.1, 2.1, 1.3])
        with m_col1:
            flt = predict_filter_life(df)
            if flt["valid"]:
                pct = flt["pct"]
                bar_col = "#EF4444" if pct <= 15 else ("#F59E0B" if pct <= 30 else "#22C55E")
                ring = circular_gauge_html(pct, f"{pct:.0f}%", "left", bar_col)
                flt_90d = (
                    pd.to_numeric(df["hflr"], errors="coerce")
                    .dropna()
                    .loc[df.index[-1] - pd.Timedelta(days=90):]
                    .resample("1D")
                    .last()
                    .dropna()
                    if "hflr" in df.columns
                    else pd.Series(dtype=float)
                )
                flt_spark = sparkline_svg(flt_90d, color=bar_col, height=54, min_span=2.0, uid="filter_90d")
                flt_chart_col = (
                    f"""
                    <div style="flex:1.05; min-width:140px; text-align:right;">
                        <div style="font-size:0.68rem; opacity:0.55; margin-bottom:3px;">90d ({flt_90d.iloc[0]:.0f}→{flt_90d.iloc[-1]:.0f}%)</div>
                        {flt_spark}
                    </div>
                    """
                    if len(flt_90d) >= 2
                    else ""
                )
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:14px; min-height:124px;">
                        {ring}
                        <div style="flex:1.2; min-width:0;">
                            <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; font-weight:600; opacity:0.8; margin-bottom:3px;">
                                {svg("filter", 15)} <span>HEPA + Carbon + De-NOx Filter</span>
                            </div>
                            <div style="font-size:1.05rem; font-weight:700; line-height:1.3;">
                                Replace ~{flt['est_date']}
                                <span style="font-size:0.8rem; font-weight:400; opacity:0.7;">({flt['rem_days']:.0f}d / {flt['rem_hours']:.0f}h)</span>
                            </div>
                            <div style="font-size:0.72rem; opacity:0.58; margin-top:4px;">
                                {flt['runtime_note']} · {flt['mode'].split('(')[0].strip()}
                            </div>
                        </div>
                        {flt_chart_col}
                    </div>
                    """
                )

        with m_col2:
            wt = predict_water_tank(df)
            wt_ring = circular_gauge_html(wt["pct"], wt["ring_main"], wt["ring_sub"], wt["color"])
            wt_series = (
                water_tank_sparkline_series(
                    df,
                    win_hours,
                    resample_rule,
                    wt["tank_total_mist_h"],
                    wt["cycle_start"],
                )
                if "tank_total_mist_h" in wt and "cycle_start" in wt
                else pd.Series(dtype=float)
            )
            wt_spark = sparkline_svg(wt_series, color=wt["color"], height=54, min_span=5.0, uid="water_tank")
            wt_chart_col = (
                f"""
                <div style="flex:1.05; min-width:140px; text-align:right;">
                    <div style="font-size:0.68rem; opacity:0.55; margin-bottom:3px;">{win_choice} tank level</div>
                    {wt_spark}
                </div>
                """
                if len(wt_series) >= 2
                else ""
            )
            render_html(
                f"""
                <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:14px; min-height:124px;">
                    {wt_ring}
                    <div style="flex:1.2; min-width:0;">
                        <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; font-weight:600; opacity:0.8; margin-bottom:3px;">
                            {svg("tank", 15)} <span>Water Tank</span>
                        </div>
                        <div style="font-size:1.05rem; font-weight:700; line-height:1.3;">
                            {wt['headline']}
                        </div>
                        <div style="font-size:0.72rem; opacity:0.58; margin-top:4px;">
                            {wt['subline']}
                        </div>
                    </div>
                    {wt_chart_col}
                </div>
                """
            )

        with m_col3:
            dc = predict_deep_clean(df)
            if dc["valid"] and dc.get("active"):
                dc_ring = circular_gauge_html(dc["pct"], f"{dc['cdrr_min']}m", "left", dc["color"])
                render_html(
                    f"""
                    <div style="background:rgba(56,189,248,0.08); border:1px solid rgba(56,189,248,0.45); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:124px;">
                        {dc_ring}
                        <div style="flex:1; min-width:0;">
                            <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; font-weight:700; color:#38BDF8; margin-bottom:3px;">
                                {svg("clean", 15)} <span>Deep Clean Active</span>
                            </div>
                            <div style="font-size:1.05rem; font-weight:700; line-height:1.3;">
                                Cleaning (~{dc['finish_time']})
                                <span style="font-size:0.8rem; font-weight:400; opacity:0.75;">({dc['cdrr_min']} min left)</span>
                            </div>
                            <div style="font-size:0.72rem; opacity:0.72; margin-top:4px;">
                                Stage: {dc['stage']}{dc['cycle_note']}
                            </div>
                        </div>
                    </div>
                    """
                )
            elif dc["valid"]:
                dc_ring = circular_gauge_html(dc["pct"], f"{dc['current_h']:.0f}h", f"{dc['pct']:.0f}%", dc["color"])
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:124px;">
                        {dc_ring}
                        <div style="flex:1; min-width:0;">
                            <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; font-weight:600; opacity:0.8; margin-bottom:3px;">
                                {svg("clean", 15)} <span>Deep Clean Cycle</span>
                            </div>
                            <div style="font-size:1.05rem; font-weight:700; line-height:1.3;">
                                Clean ~{dc['est_date']}
                                <span style="font-size:0.8rem; font-weight:400; opacity:0.7;">({dc['rem_days']:.0f}d / {dc['current_h']:.0f}h mist)</span>
                            </div>
                            <div style="font-size:0.72rem; opacity:0.58; margin-top:4px;">
                                {dc['mode']} · {dc['daily_mist_hours']:.1f}h mist/day
                            </div>
                        </div>
                    </div>
                    """
                )
            else:
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; min-height:124px;">
                        <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; opacity:0.72;">
                            {svg("clean", 15)} <span>Deep Clean Cycle</span>
                        </div>
                        <div style="font-size:1.2rem; font-weight:700; margin-top:6px;">Not logged</div>
                    </div>
                    """
                )

        st.divider()

        # --- QUICK SUMMARY (LAST 24H) WITH KPI PILLS & DELTAS ---
        qs = build_quick_summary(df)
        section_header(
            "sparkles",
            "Quick summary",
            f"Trailing {qs['span_hours']:.1f}h window "
            + ("(with 24h comparison)" if qs["has_prev"] else "(building 48h baseline)"),
        )

        q_cols = st.columns(5)
        pm_val, pm_d = qs["pm25"]
        voc_val, voc_d = qs["voc"]
        t_val, t_d = qs["temp"]
        h_val, h_d = qs["hum"]
        mist_pct, mist_h, mist_d = qs["mist"]

        q_cards = [
            (
                "24h Good AQI",
                f"{qs['good_pct']:.1f}%",
                delta_pill_html(qs["good_delta"], "%", higher_is_better=True, suffix="vs 24h", fallback_text="No prior 24h"),
                f"Cleanest 1h: {qs['cleanest'][0]} µg/m³" if qs["cleanest"][0] is not None else "",
            ),
            (
                "24h Avg PM2.5",
                f"{pm_val} µg/m³" if pm_val is not None else "—",
                delta_pill_html(pm_d, " µg/m³", higher_is_better=False, suffix="vs 24h", fallback_text="No prior 24h"),
                "",
            ),
            (
                "24h Avg VOC",
                f"{voc_val} idx" if voc_val is not None else "—",
                delta_pill_html(voc_d, " idx", higher_is_better=False, suffix="vs 24h", fallback_text="No prior 24h"),
                "",
            ),
            (
                "24h Climate",
                f"{t_val}°C · {h_val:.0f}%" if t_val is not None and h_val is not None else "—",
                delta_pill_html(t_d, "°C", higher_is_better=None, suffix="vs 24h", fallback_text="No prior 24h"),
                f"Humidity {h_d:+.0f}% vs 24h" if h_d is not None else "",
            ),
            (
                "Mist Duty Cycle",
                f"{mist_pct:.0f}%" if mist_pct is not None else "—",
                delta_pill_html(mist_d, "%", higher_is_better=None, suffix="vs 24h", decimals=0, fallback_text="No prior 24h"),
                f"~{mist_h} h active misting" if mist_h is not None else "",
            ),
        ]

        for qbox, (qtitle, qmain, qpill, qextra) in zip(q_cols, q_cards):
            with qbox:
                render_html(kpi_pill_card_html(qtitle, qmain, qpill, qextra))

        st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)

        b_left, b_right = st.columns([1.25, 1.0])
        with b_left:
            with st.container(border=True):
                st.markdown("**Instant Takeaways**")
                for line in qs["bullets"]:
                    st.markdown(f"- {line}")

        with b_right:
            with st.container(border=True):
                h_ai1, h_ai2 = st.columns([1.4, 1.0])
                h_ai1.markdown("**AI Briefing (OpenRouter Free)**")
                run_ai = h_ai2.button("Generate AI Briefing", use_container_width=True)

                api_key_input = effective_api_key()
                chosen_preset = cfg["ai_model"]
                base_url_input = cfg["ai_base_url"]

                if run_ai:
                    if not api_key_input.strip():
                        st.error("Add your OpenRouter API key in **Settings → AI Briefing** (or export OPENROUTER_API_KEY).")
                    else:
                        with st.spinner("Analyzing 24h digest..."):
                            try:
                                text, used_model = call_openrouter_briefing(
                                    qs["ai_payload"], api_key_input, chosen_preset, base_url_input
                                )
                                st.session_state["ai_briefing"] = {
                                    "text": text,
                                    "model": used_model,
                                    "ts": pd.Timestamp.now(tz=TIMEZONE).strftime("%H:%M"),
                                }
                            except Exception as exc:
                                st.error(str(exc))

                if "ai_briefing" in st.session_state:
                    saved = st.session_state["ai_briefing"]
                    st.markdown(saved["text"])
                    st.caption(f"Generated at {saved['ts']} via `{saved['model']}`")
                else:
                    st.caption(
                        "Click **Generate AI Briefing** to synthesize sensor correlations from the compact 24h digest (uses 1 free API call only when clicked)."
                        + ("" if api_key_input.strip() else " No API key set yet — add one in **Settings → AI Briefing**.")
                    )

    # ==========================================================================
    # TAB 2: CHARTS & DEEP DIVE
    # ==========================================================================
    with tab_charts:
        render_html(
            f"""
            <div style="margin:6px 0 8px 0;">
                <span style="display:inline-flex; align-items:center; gap:10px; font-size:1.55rem; font-weight:800; letter-spacing:0.02em;">
                    {svg("chart", 20)} CHARTS & DEEP DIVE
                </span>
            </div>
            """
        )

        with st.container(border=True):
            r1_c1, r1_c2, r1_c3, r1_c4 = st.columns([3.2, 1.8, 1.1, 1.1])
            selected = r1_c1.multiselect(
                "Metrics",
                options=list(METRICS),
                default=["pm25_app", "voc_app", "hcho_app", "humidity_pct"],
                format_func=METRICS.get,
            )
            first_day, last_day = df.index.min().date(), df.index.max().date()
            picked = r1_c2.date_input(
                "Date range", value=(first_day, last_day), min_value=first_day, max_value=last_day
            )
            step = r1_c3.selectbox("Average over", list(RESAMPLE), index=1)
            per_row = r1_c4.selectbox("Charts / row", [1, 2, 3], index=1)

            r2_c1, r2_c2, r2_c3 = st.columns([2.2, 1.0, 4.0], vertical_alignment="bottom")
            scale_mode = r2_c1.radio(
                "Reference bands",
                ["MyDyson App", "WHO / Strict", "Off"],
                index=0,
                horizontal=True,
            )
            link_zoom = r2_c2.checkbox("Link zoom", value=True)
            r2_c3.caption(
                f"Comfort: {temp_comfort[0]:.1f}–{temp_comfort[1]:.1f} °C · dew point "
                f"{dew_comfort[0]:.1f}–{dew_comfort[1]:.1f} °C — change in **Settings**"
            )

        if len(picked) != 2:
            st.info("Select an end date to display charts.")
            st.stop()
        if not selected:
            st.info("Select at least one metric above.")
            st.stop()

        start = pd.Timestamp(picked[0], tz=TIMEZONE)
        end = pd.Timestamp(picked[1], tz=TIMEZONE) + pd.Timedelta(days=1)
        view = df[(df.index >= start) & (df.index < end)]
        if view.empty:
            st.warning("No readings in this date range.")
            st.stop()

        data = view[selected].resample(RESAMPLE[step]).mean()
        n = len(selected)
        ncols = min(per_row, n)
        nrows = math.ceil(n / ncols)

        fig = make_subplots(
            rows=nrows,
            cols=ncols,
            shared_xaxes="all" if link_zoom else False,
            vertical_spacing=0.12 if nrows > 1 else 0.06,
            horizontal_spacing=0.06,
            subplot_titles=[METRICS[c] for c in selected],
        )

        strict_rules = {c: strict_rule(c) for c in STRICT_THRESHOLDS}
        strict_rules["temp_c"] = (
            "range",
            temp_comfort[0],
            temp_comfort[1],
            f"Comfort: {temp_comfort[0]:.1f}–{temp_comfort[1]:.1f} °C",
        )

        for i, col in enumerate(selected):
            r, c = divmod(i, ncols)
            r, c = r + 1, c + 1

            if col == "humidity_pct" and scale_mode != "Off" and "temp_c" in view.columns:
                temp = view["temp_c"].resample(RESAMPLE[step]).mean()
                lo, _, hi = optimal_humidity(temp, *dew_comfort)
                fig.add_trace(
                    go.Scatter(
                        x=lo.index, y=lo, mode="lines", line=dict(width=0), hoverinfo="skip", showlegend=False
                    ),
                    row=r,
                    col=c,
                )
                fig.add_trace(
                    go.Scatter(
                        x=hi.index,
                        y=hi,
                        mode="lines",
                        line=dict(width=0),
                        fill="tonexty",
                        fillcolor="rgba(34, 197, 94, 0.15)",
                        hoverinfo="skip",
                        showlegend=False,
                    ),
                    row=r,
                    col=c,
                )
                hum = data[col].dropna()
                if not hum.empty and lo.notna().any():
                    ymin, ymax = min(hum.min(), lo.min()), max(hum.max(), hi.max())
                    pad = (ymax - ymin) * 0.1 or 1
                    fig.update_yaxes(range=[ymin - pad, ymax + pad], row=r, col=c)

            if col == "temp_c" and scale_mode != "Off":
                add_strict_reference(fig, r, c, strict_rules["temp_c"], data[col].dropna())

            fig.add_trace(
                go.Scatter(x=data.index, y=data[col], mode="lines", name=METRICS[col]),
                row=r,
                col=c,
            )

            if scale_mode == "MyDyson App" and col in DYSON_CUTOFFS:
                add_dyson_bands(fig, r, c, col, data[col].dropna())
            elif scale_mode == "WHO / Strict" and col in strict_rules and col != "temp_c":
                add_strict_reference(fig, r, c, strict_rules[col], data[col].dropna())

        if ncols > 1:
            fig.update_xaxes(showticklabels=True)

        fig.update_layout(
            height=300 * nrows + 40,
            showlegend=False,
            margin=dict(l=10, r=10, t=40, b=10),
            hovermode="x unified",
        )
        st.plotly_chart(fig, use_container_width=True)

        render_air_quality_breakdown(view)
        render_event_timeline(view, spike_thresholds)

    # ==========================================================================
    # TAB 3: WEEKLY REPORT (P95 + HOURS BEYOND THRESHOLD)
    # ==========================================================================
    with tab_weekly:
        naive_idx = df.index.tz_localize(None)
        avail_weeks = sorted(naive_idx.to_period("W-SUN").unique(), reverse=True)

        def _week_label(p: pd.Period) -> str:
            s, e = p.start_time, p.end_time
            return f"Week {s.isocalendar().week} · {s.strftime('%d %b')} – {e.strftime('%d %b %Y')}"

        week_labels = {_week_label(p): p for p in avail_weeks}
        week_options = ["Last 7 Days"] + list(week_labels)

        w_col1, w_col2 = st.columns([1.6, 2.4], vertical_alignment="center")
        with w_col1:
            selected_week = st.selectbox("Report week", options=week_options, index=0, key="weekly_period_select")

        if selected_week == "Last 7 Days":
            w_end = df.index[-1]
            w_start = w_end - pd.Timedelta(days=7)
            wk_df = df[(df.index > w_start) & (df.index <= w_end)]
            wk_prev_df = df[(df.index > w_start - pd.Timedelta(days=7)) & (df.index <= w_start)]
        else:
            wp = week_labels[selected_week]
            w_start = pd.Timestamp(wp.start_time, tz=TIMEZONE)
            w_end = pd.Timestamp(wp.end_time, tz=TIMEZONE)
            wk_df = df[(df.index >= w_start) & (df.index <= w_end)]
            wk_prev_df = df[
                (df.index >= w_start - pd.Timedelta(days=7)) & (df.index < w_start)
            ]

        with w_col2:
            if not wk_df.empty:
                cov_h = float(_sample_hours(wk_df.index).sum())
                st.caption(
                    f"{wk_df.index[0].strftime('%a %d %b %H:%M')} – {wk_df.index[-1].strftime('%a %d %b %H:%M')}"
                    f" · {len(wk_df):,} samples · {cov_h:.0f} h of data"
                    + ("" if len(wk_prev_df) >= 30 else " · no previous week to compare")
                )

        if wk_df.empty:
            st.warning("No readings found for the selected week.")
        else:
            wk_stats = compute_weekly_stats(wk_df)
            wk_prev_stats = compute_weekly_stats(wk_prev_df) if len(wk_prev_df) >= 30 else {}

            # --- 1. HEADLINE KPIs ---
            def _wk_delta(col: str, key: str) -> float | None:
                if col in wk_stats and col in wk_prev_stats:
                    return wk_stats[col][key] - wk_prev_stats[col][key]
                return None

            pm = wk_stats.get("pm25_app")
            voc = wk_stats.get("voc_app")
            hum = wk_stats.get("humidity_pct")
            wk_strip = compute_period_strip(wk_df, wk_prev_df)
            wk_cards = [
                (
                    "PM2.5 P95",
                    f"{pm['p95']:.1f} µg/m³" if pm else "—",
                    delta_pill_html(_wk_delta("pm25_app", "p95"), " µg/m³", higher_is_better=False),
                    f"Mean {pm['mean']:.1f} · median {pm['median']:.1f}" if pm else "",
                ),
                (
                    "PM2.5 > 15 µg/m³",
                    f"{pm['above_h']:.1f} h" if pm else "—",
                    delta_pill_html(_wk_delta("pm25_app", "above_h"), " h", higher_is_better=False),
                    f"Longest: {_format_duration_minutes(pm['longest_h'] * 60)}" if pm and pm["longest_h"] > 0 else "",
                ),
                (
                    "VOC P95",
                    f"{voc['p95']:.1f} idx" if voc else "—",
                    delta_pill_html(_wk_delta("voc_app", "p95"), " idx", higher_is_better=False),
                    f"> 4.0 for {voc['above_h']:.1f} h" if voc else "",
                ),
                (
                    f"Humidity outside {hum_band()[0]:.0f}–{hum_band()[1]:.0f}%",
                    f"{hum['above_h']:.1f} h" if hum else "—",
                    delta_pill_html(_wk_delta("humidity_pct", "above_h"), " h", higher_is_better=False),
                    f"Median {hum['median']:.0f}% · P95 {hum['p95']:.0f}%" if hum else "",
                ),
                (
                    "Purifier runtime",
                    f"{wk_strip['active_h']:.0f} h" if wk_strip["active_h"] is not None else "—",
                    delta_pill_html(wk_strip["active_delta"], " h", higher_is_better=None),
                    f"Mist active: {wk_strip['mist_h']:.1f} h" if wk_strip["mist_h"] is not None else "",
                ),
            ]
            for col_box, (k_title, k_val, k_pill, k_extra) in zip(st.columns(5), wk_cards):
                with col_box:
                    render_html(kpi_pill_card_html(k_title, k_val, k_pill, k_extra))

            st.markdown("<div style='height:12px;'></div>", unsafe_allow_html=True)

            # --- 2. DISTRIBUTION + THRESHOLD TABLE ---
            section_header("target", "Typical levels vs limits", "Each row has its own scale · hover a row for all numbers")
            st.caption(
                "The bar runs from the median (a typical moment) to P95 (the worse moments, ignoring one-off blips). "
                "Hours = time above your alert threshold (humidity: outside the healthy band); collector gaps over 15 min are not counted."
            )
            render_html(weekly_distribution_html(wk_stats, wk_prev_stats))
            with st.expander("Show as table"):
                render_html(weekly_stats_table_html(wk_stats, wk_prev_stats))

            st.markdown("<div style='height:12px;'></div>", unsafe_allow_html=True)

            # --- 3. DAILY CHARTS ---
            wc_l, wc_r = st.columns([1.15, 1.0])
            with wc_l:
                section_header("timer", "Hours beyond threshold per day")
                hrs_fig = build_weekly_hours_chart(wk_df)
                if hrs_fig is not None:
                    st.plotly_chart(hrs_fig, use_container_width=True, config={"displayModeBar": False})
                else:
                    st.info("No metric data for this week.")
            with wc_r:
                dd_h1, dd_h2 = st.columns([1.5, 1.0], vertical_alignment="center")
                with dd_h1:
                    section_header("bars", "Daily P95 vs median")
                dist_options = [c for c, *_ in WEEKLY_METRICS if c in wk_stats]
                dist_col = dd_h2.selectbox(
                    "Metric",
                    options=dist_options,
                    format_func=lambda c: next(n for cc, n, *_ in WEEKLY_METRICS if cc == c),
                    label_visibility="collapsed",
                    key="weekly_dist_metric",
                )
                dist_fig = build_weekly_daily_dist_chart(wk_df, dist_col) if dist_col else None
                if dist_fig is not None:
                    st.plotly_chart(dist_fig, use_container_width=True, config={"displayModeBar": False})

            # --- 4. EXPORT ---
            export_rows = []
            for col, name, unit, _ in WEEKLY_METRICS:
                if col not in wk_stats:
                    continue
                s_ = wk_stats[col]
                export_rows.append(
                    {
                        "metric": name,
                        "unit": unit,
                        "threshold": _weekly_rule(col)[1],
                        "mean": round(s_["mean"], 3),
                        "median": round(s_["median"], 3),
                        "p95": round(s_["p95"], 3),
                        "max": round(s_["max"], 3),
                        "hours_beyond": round(s_["above_h"], 2),
                        "share_pct": round(s_["above_pct"], 2) if s_["above_pct"] is not None else None,
                        "longest_episode_h": round(s_["longest_h"], 2),
                    }
                )
            wk_slug = "last_7_days" if selected_week == "Last 7 Days" else w_start.strftime("%G-W%V")
            st.download_button(
                "Download weekly stats (CSV)",
                data=pd.DataFrame(export_rows).to_csv(index=False).encode("utf-8"),
                file_name=f"dyson_weekly_{wk_slug}.csv",
                mime="text/csv",
                key="weekly_csv_dl",
            )

    # ==========================================================================
    # TAB 4: MONTHLY REPORT
    # ==========================================================================
    with tab_monthly:
        avail_periods = sorted(
            df.index.tz_localize(None).to_period("M").unique(),
            reverse=True,
        )
        month_labels = {p: p.strftime("%b %Y") for p in avail_periods}
        period_options = ["Last 30 Days"] + [month_labels[p] for p in avail_periods]

        p_col1, p_col2 = st.columns([1.6, 2.4], vertical_alignment="center")
        with p_col1:
            selected_period = st.selectbox(
                "Report period",
                options=period_options,
                index=0,
                key="monthly_period_select",
            )

        if selected_period == "Last 30 Days":
            end_ts = df.index[-1]
            start_ts = end_ts - pd.Timedelta(days=30)
            prev_end = start_ts
            prev_start = prev_end - pd.Timedelta(days=30)
            cur_df = df[(df.index > start_ts) & (df.index <= end_ts)]
            prev_df = df[(df.index > prev_start) & (df.index <= prev_end)]
            period_caption = (
                f"Rolling 30 days ({cur_df.index[0].strftime('%d %b')} – {cur_df.index[-1].strftime('%d %b %Y')})"
                if not cur_df.empty
                else "Rolling 30 days"
            )
        else:
            chosen_p = next(p for p, lbl in month_labels.items() if lbl == selected_period)
            start_ts = pd.Timestamp(chosen_p.start_time, tz=TIMEZONE)
            end_ts = pd.Timestamp(chosen_p.end_time, tz=TIMEZONE)
            prev_p = chosen_p - 1
            prev_start = pd.Timestamp(prev_p.start_time, tz=TIMEZONE)
            prev_end = pd.Timestamp(prev_p.end_time, tz=TIMEZONE)
            cur_df = df[(df.index >= start_ts) & (df.index <= end_ts)]
            prev_df = df[(df.index >= prev_start) & (df.index <= prev_end)]
            period_caption = f"{selected_period} ({len(cur_df):,} readings)"

        with p_col2:
            st.caption(f"{period_caption} · {len(cur_df):,} samples")

        if cur_df.empty:
            st.warning("No readings found for the selected period.")
            st.stop()

        # --- 1. KPI PILLS WITH DELTAS ---
        strip = compute_period_strip(cur_df, prev_df)
        s_cols = st.columns(5)

        runtime_main = f"{strip['active_h']:.0f} h" if strip["active_h"] is not None else "—"
        runtime_extra = f"Mist active: {strip['mist_h']:.1f} h" if strip["mist_h"] is not None else "Mist not logged"
        water_main = f"~{strip['water_l']:.1f} L" if strip["water_l"] is not None else "—"
        water_extra = (
            f"{strip['refills']} tank refill(s)"
            if strip["refills"] is not None
            else "Refills not logged"
        )

        strip_cards = [
            (
                "Good AQI",
                f"{strip['good_pct']:.1f}%" if strip["good_pct"] is not None else "—",
                delta_pill_html(strip["good_delta"], "%", higher_is_better=True),
                "",
            ),
            (
                "Mean PM2.5",
                f"{strip['pm25_avg']:.1f} µg/m³" if strip["pm25_avg"] is not None else "—",
                delta_pill_html(strip["pm25_delta"], " µg/m³", higher_is_better=False),
                "",
            ),
            (
                "Mean VOC",
                f"{strip['voc_avg']:.1f} idx" if strip["voc_avg"] is not None else "—",
                delta_pill_html(strip["voc_delta"], " idx", higher_is_better=False),
                "",
            ),
            (
                "Purifier runtime",
                runtime_main,
                delta_pill_html(strip["active_delta"], " h", higher_is_better=None),
                runtime_extra,
            ),
            (
                "Est. water used",
                water_main,
                delta_pill_html(strip["water_delta"], " L", higher_is_better=None),
                water_extra,
            ),
        ]

        for col_box, (k_title, k_val, k_pill, k_extra) in zip(s_cols, strip_cards):
            with col_box:
                render_html(kpi_pill_card_html(k_title, k_val, k_pill, k_extra))

        st.markdown("<div style='height:12px;'></div>", unsafe_allow_html=True)

        # --- 2. IJP (0–6): TIME-SHARE DONUT + LEGEND, DAILY CHART ---
        ijp_dist_fig, ijp_daily_fig, ijp_stats = build_ijp_charts(cur_df)
        if ijp_dist_fig is not None and ijp_daily_fig is not None:
            section_header(
                "bars",
                "Air Quality Index (IJP 0–6)",
                f"Mean IJP: <b>{ijp_stats['mean_ijp']:.2f}</b> · Dominant class: "
                f"<b>{ijp_stats['dominant_level']}</b> ({ijp_stats['dominant_pct']:.1f}%)",
            )
            ijp_c1, ijp_c2 = st.columns([1.0, 1.45], vertical_alignment="center")
            with ijp_c1:
                with st.container(border=True, height=465):
                    st.caption(f"Share of time in each IJP class · Good or better: {ijp_stats['good_pct']:.0f}%")
                    st.plotly_chart(
                        ijp_dist_fig, use_container_width=True, config={"displayModeBar": False}, key="ijp_donut"
                    )
            with ijp_c2:
                with st.container(border=True, height=465):
                    st.caption("Polish Air Quality Index (GIOŚ) — worst pollutant at each reading decides the class")
                    render_html(ijp_legend_html(ijp_stats["levels"]))
            with st.container(border=True):
                st.caption("Daily mean & peak IJP (0–6)")
                st.plotly_chart(ijp_daily_fig, use_container_width=True, config={"displayModeBar": False})

        # --- 3. CALENDAR HEATMAP + ROUTINE PATTERN HEATMAP (ALL METRICS) ---
        hm_l, hm_r = st.columns([1.05, 1.25])
        with hm_l:
            section_header("calendar", "Daily PM2.5 calendar")
            st.plotly_chart(build_calendar_heatmap(cur_df), use_container_width=True, config={"displayModeBar": False})

        with hm_r:
            rh_hdr1, rh_hdr2 = st.columns([1.45, 1.05], vertical_alignment="center")
            with rh_hdr1:
                section_header("clock", "Routine by hour & weekday")
            routine_metric = rh_hdr2.selectbox(
                "Routine metric",
                options=list(ROUTINE_METRIC_OPTIONS.keys()),
                format_func=lambda c: ROUTINE_METRIC_OPTIONS[c][0],
                label_visibility="collapsed",
                key="monthly_routine_metric",
            )
            st.plotly_chart(
                build_routine_heatmap(cur_df, routine_metric),
                use_container_width=True,
                config={"displayModeBar": False},
            )

        # --- 4. INDOOR VS OUTDOOR PM2.5 (NEAREST GIOŚ STATION) ---
        in_daily = cur_df["pm25_app"].resample("1D").mean().dropna() if "pm25_app" in cur_df.columns else pd.Series(dtype=float)
        out_daily, out_source = pd.Series(dtype=float), ""
        if not in_daily.empty:
            in_daily.index = in_daily.index.tz_localize(None)  # Warsaw-local calendar days
            out_daily, out_source = fetch_outdoor_daily_pm25(
                in_daily.index.min().strftime("%Y-%m-%d"),
                in_daily.index.max().strftime("%Y-%m-%d"),
                cfg["outdoor_lat"],
                cfg["outdoor_lon"],
            )
        section_header("wind", "Indoor vs. outdoor PM2.5", f"Outdoor: {out_source}" if out_source else "")

        if not in_daily.empty:
            in_mean = float(in_daily.mean())
            if not out_daily.empty:
                aligned = pd.DataFrame({"indoor": in_daily, "outdoor": out_daily}).dropna()
                out_mean = float(aligned["outdoor"].mean()) if not aligned.empty else float(out_daily.mean())
                in_aligned_mean = float(aligned["indoor"].mean()) if not aligned.empty else in_mean
                reduction_pct = ((out_mean - in_aligned_mean) / out_mean * 100.0) if out_mean > 0 else 0.0
                io_ratio = (in_aligned_mean / out_mean) if out_mean > 0 else np.nan

                if not aligned.empty:
                    worst_day = aligned["outdoor"].idxmax()
                    worst_out = float(aligned.loc[worst_day, "outdoor"])
                    worst_in = float(aligned.loc[worst_day, "indoor"])
                    worst_txt = f"{worst_day.strftime('%d %b')}: {worst_out:.0f} out → {worst_in:.1f} in"
                else:
                    worst_txt = "—"

                is_model = out_source.startswith("Open-Meteo")
                io_cols = st.columns(4)
                io_cards = [
                    (
                        "Mean Indoor PM2.5",
                        f"{in_mean:.1f} µg/m³",
                        delta_pill_html(round(in_aligned_mean - out_mean, 1), " µg/m³", higher_is_better=False, suffix="vs outdoor"),
                        "Dyson PH2 sensor · daily mean",
                    ),
                    (
                        "Mean Outdoor PM2.5",
                        f"{out_mean:.1f} µg/m³",
                        info_tag_html("Model estimate" if is_model else "Measured · GIOŚ"),
                        out_source,
                    ),
                    (
                        "Filtration Protection",
                        (
                            f"{reduction_pct:.0f}% cleaner inside"
                            if reduction_pct >= 0
                            else f"{-reduction_pct:.0f}% dirtier inside"
                        ),
                        info_tag_html(f"I/O ratio {io_ratio:.2f}" if pd.notna(io_ratio) else "I/O ratio —"),
                        "Indoor ÷ outdoor; lower is better",
                    ),
                    (
                        "Peak Outdoor Smog Day",
                        worst_txt,
                        info_tag_html("WHO 24h limit: 15 µg/m³"),
                        "Outdoor peak vs indoor",
                    ),
                ]
                for io_box, (ititle, imain, ipill, iextra) in zip(io_cols, io_cards):
                    with io_box:
                        render_html(kpi_pill_card_html(ititle, imain, ipill, iextra))

                st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

            # One category per calendar day: bar and point sit on the same day, no hour ticks.
            days = in_daily.index.union(out_daily.index) if not out_daily.empty else in_daily.index
            day_labels = [d.strftime("%a %d %b") for d in days]
            # out_source looks like "GIOŚ · Warszawa, ul. Wokalna (3.9 km)" or "Open-Meteo model (…)"
            out_station = out_source.split(" · ", 1)[1].rsplit(" (", 1)[0] if out_source.startswith("GIOŚ") else ""
            out_legend = f"Outdoor PM2.5 ({gios_short_name(out_station)})" if out_station else "Outdoor PM2.5 (model)"
            io_fig = go.Figure()
            if not out_daily.empty:
                io_fig.add_trace(
                    go.Bar(
                        x=day_labels,
                        y=out_daily.reindex(days).values,
                        name=out_legend,
                        marker=dict(color="rgba(249, 115, 22, 0.35)", line=dict(color="#F97316", width=1)),
                        hovertemplate="Outdoor: %{y:.1f} µg/m³<extra></extra>",
                    )
                )
            io_fig.add_trace(
                go.Scatter(
                    x=day_labels,
                    y=in_daily.reindex(days).values,
                    mode="lines+markers",
                    name="Indoor PM2.5 (Dyson)",
                    line=dict(color="#22C55E", width=2.8),
                    marker=dict(size=6, color="#22C55E", line=dict(color="#0B1220", width=1)),
                    connectgaps=True,
                    hovertemplate="Indoor: %{y:.1f} µg/m³<extra></extra>",
                )
            )
            io_fig.add_hline(
                y=15.0,
                line_dash="dot",
                line_width=1,
                line_color="rgba(148, 163, 184, 0.6)",
                annotation_text="WHO 24h (15 µg/m³)",
                annotation_position="top left",
                annotation_font_size=10,
            )
            if out_daily.empty:
                st.caption("Outdoor PM2.5 history unavailable (GIOŚ and Open-Meteo unreachable); showing indoor daily mean only.")

            io_fig.update_yaxes(title="PM2.5 (µg/m³)", gridcolor="rgba(148,163,184,0.12)", zeroline=False, rangemode="tozero")
            io_fig.update_xaxes(type="category", tickfont=dict(size=11))
            io_fig.update_layout(
                height=280,
                margin=dict(l=10, r=10, t=28, b=10),
                hovermode="x unified",
                legend=dict(orientation="h", yanchor="bottom", y=1.02, x=0),
                paper_bgcolor="rgba(0,0,0,0)",
                plot_bgcolor="rgba(255,255,255,0.02)",
            )
            st.plotly_chart(io_fig, use_container_width=True, config={"displayModeBar": False})

        # --- 5. TOP POLLUTION EPISODES + RECOVERY LEADERBOARD ---
        section_header("zap", "Top pollution episodes & recovery")
        ep_frames = []
        for ep_col, ep_thr in [("pm25_app", 15.0), ("voc_app", 4.0), ("pm10_app", 45.0)]:
            if ep_col in cur_df.columns and cur_df[ep_col].notna().any():
                ep_df = detect_spikes(cur_df, ep_col, threshold=ep_thr)
                if not ep_df.empty:
                    ep_df.insert(0, "Pollutant", SHORT_NAMES[ep_col])
                    ep_frames.append(ep_df)

        if ep_frames:
            all_eps = pd.concat(ep_frames, ignore_index=True)
            all_eps = all_eps.sort_values("Peak value", ascending=False).head(10)
            st.dataframe(all_eps, hide_index=True, use_container_width=True)
        else:
            st.success("No pollution spikes above threshold in this period.")

        # --- 6. CLEAN EXPORT ---
        ex_c1, ex_c2 = st.columns([1.0, 2.5], vertical_alignment="top")
        with ex_c1:
            safe_slug = selected_period.lower().replace(" ", "_")
            st.download_button(
                "Download Period CSV",
                data=cur_df.to_csv().encode("utf-8"),
                file_name=f"dyson_{safe_slug}.csv",
                mime="text/csv",
                use_container_width=True,
                key="monthly_csv_dl",
            )
        with ex_c2:
            md_lines = [
                f"# Dyson PH2 Report — {selected_period}",
                f"- Readings: {len(cur_df):,}",
                f"- Good AQI: {strip['good_pct']}%" if strip["good_pct"] is not None else "- Good AQI: —",
                f"- Mean PM2.5: {strip['pm25_avg']} µg/m³" if strip["pm25_avg"] is not None else "- Mean PM2.5: —",
                f"- Mean VOC: {strip['voc_avg']} idx" if strip["voc_avg"] is not None else "- Mean VOC: —",
                f"- Purifier runtime: {runtime_main} ({runtime_extra})",
                f"- Est. water used: {water_main} ({water_extra})",
            ]
            with st.expander("Markdown summary"):
                st.code("\n".join(md_lines), language="markdown")


dashboard()