#!/usr/bin/env python3
"""Push notifications for the Dyson collector (runs on the Termux phone, stdlib only).

Reads env.csv (via api.py helpers) and the phone battery, evaluates alert rules with
hysteresis and sends each *episode* once to an ntfy topic.

Config:  ~/notify_config.json  (pushed from the dashboard's Settings tab over SSH)
State:   ~/notify_state.json   (which alerts are currently "open", so we never repeat them)

Usage:
    python notify.py            # loop forever (started by start.sh)
    python notify.py --once     # evaluate once and exit
    python notify.py --dry-run  # evaluate once, print what would be sent, change nothing
    python notify.py --test     # send a test notification
"""

import argparse
import json
import sys
import time
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from api import load_rows, read_battery  # noqa: E402  (same directory on the phone)

HOME = Path.home()
CONFIG_FILE = HOME / "notify_config.json"
STATE_FILE = HOME / "notify_state.json"

DEFAULT_CONFIG = {
    "server": "https://ntfy.sh",
    "topic": "",
    "interval_s": 120,
    "quiet_hours": [23, 7],        # [start, end) local hours; [0, 0] disables
    "notify_recovery": False,      # also send a low-priority "back to normal"
    "thresholds": {"pm25": 15.0, "voc": 4.0, "hcho": 0.100},
    "lat": None,                   # outdoor location (Settings → Outdoor location)
    "lon": None,
    "gios_pm25_sensors": [],       # nearest GIOŚ PM2.5 sensor ids, used to calibrate the CAMS forecast
    "enabled": {
        "indoor_pm25": True,
        "indoor_voc": True,
        "indoor_hcho": True,
        "water_tank": True,
        "filter": True,
        "collector_power": True,
        "collector_stale": True,
        "forecast_storm": True,
        "forecast_gusts": True,
        "forecast_smog": True,
        "forecast_airing": True,
    },
}

# Alerts that may break through quiet hours.
QUIET_BYPASS = {"collector_power", "forecast_storm", "water_tank"}

SUSTAIN_MIN = 10      # pollutant must stay above the threshold this long to alert
CLEAR_MIN = 15        # ...and below CLEAR_RATIO × threshold this long to re-arm
CLEAR_RATIO = 0.8
STALE_MIN = 15        # no new CSV row for this long → collector/MQTT problem
UNPLUGGED_MIN = 10    # ignore short unplugs (cable wiggle)
LOW_BATTERY_PCT = 20
FILTER_LOW_PCT = 10

# Forecast rules (mirror app.py's build_outdoor_outlook — keep the constants in sync)
FORECAST_TTL_S = 1800
FORECAST_HOURS = 6
STORM_CODE = 95          # WMO weather codes 95–99 = thunderstorm
GUST_KMH = 50.0
WET_PROB = 60.0
STORM_LEAD_H = 2         # warn about storms / gusts this far ahead
SMOG_LEAD_H = 3          # warn about rising PM this far ahead
AIRING_HOURS = range(7, 22)
GIOS_API = "https://api.gios.gov.pl/pjp-api/v1/rest"
GIOS_TZ = timezone(timedelta(hours=1))  # GIOŚ timestamps are CET all year (no DST)
GIOS_MAX_AGE_H = 6
_fc_cache: dict = {"at": 0.0, "key": None, "data": None}

POLLUTANTS = {
    # rule key: (row field, label, unit, decimals)
    "indoor_pm25": ("pm25", "PM2.5", "µg/m³", 0),
    "indoor_voc": ("voc", "VOC", "index", 1),
    "indoor_hcho": ("hcho", "HCHO", "mg/m³", 3),
}


# --------------------------------------------------------------------------- io

def load_json(path: Path, default):
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError):
        return default


def save_json(path: Path, data) -> None:
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, indent=2))
    tmp.replace(path)


def load_config() -> dict:
    cfg = json.loads(json.dumps(DEFAULT_CONFIG))  # deep copy
    user = load_json(CONFIG_FILE, {})
    for k, v in user.items():
        if isinstance(v, dict) and isinstance(cfg.get(k), dict):
            cfg[k].update(v)
        else:
            cfg[k] = v
    return cfg


def send(cfg: dict, title: str, message: str, priority: int = 3, tags: list[str] | None = None) -> None:
    """Publish via ntfy's JSON API (UTF-8 safe, unlike the header-based API)."""
    if not cfg.get("topic"):
        raise RuntimeError("No ntfy topic configured")
    body = {"topic": cfg["topic"], "title": title, "message": message, "priority": priority}
    if tags:
        body["tags"] = tags
    req = urllib.request.Request(
        cfg["server"].rstrip("/"),
        data=json.dumps(body).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=15) as r:
        r.read()


# --------------------------------------------------------------------- forecast

def _get_json(url: str, timeout: float = 10, headers: dict | None = None):
    req = urllib.request.Request(url, headers={"User-Agent": "NoxoAirLog/1.0", **(headers or {})})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.loads(r.read().decode("utf-8"))


def gios_latest_pm25(sensor_ids: list[int]) -> float | None:
    now = datetime.now().astimezone()
    for sid in sensor_ids:
        try:
            payload = _get_json(f"{GIOS_API}/data/getData/{sid}?size=12", timeout=20, headers={"Accept": "application/ld+json"})
        except Exception:
            continue
        if any(str(k).startswith("error") for k in payload):
            continue
        rows = next((v for k, v in payload.items() if isinstance(v, list) and not str(k).startswith("@")), [])
        for row in rows:  # newest first
            if row.get("Wartość") is None:
                continue
            ts = datetime.fromisoformat(str(row["Data"])).replace(tzinfo=GIOS_TZ)
            if (now - ts).total_seconds() / 3600 <= GIOS_MAX_AGE_H:
                return float(row["Wartość"])
            break
    return None


def fetch_forecast(cfg: dict) -> list[dict] | None:
    """Hourly forecast from the current hour: weather + CAMS PM2.5 scaled to the live GIOŚ value.

    Cached for FORECAST_TTL_S so the 2-minute loop doesn't hammer the APIs.
    """
    lat, lon = cfg.get("lat"), cfg.get("lon")
    if lat is None or lon is None:
        return None
    key = (lat, lon, tuple(cfg.get("gios_pm25_sensors") or []))
    if _fc_cache["key"] == key and time.monotonic() - _fc_cache["at"] < FORECAST_TTL_S:
        return _fc_cache["data"]

    base = f"latitude={lat}&longitude={lon}&forecast_hours={FORECAST_HOURS + 1}&timeformat=unixtime"
    wx = _get_json(
        "https://api.open-meteo.com/v1/forecast?"
        f"{base}&hourly=weather_code,wind_gusts_10m,precipitation_probability,precipitation"
    ).get("hourly", {})
    try:
        aq = _get_json(f"https://air-quality-api.open-meteo.com/v1/air-quality?{base}&hourly=pm2_5").get("hourly", {})
    except Exception:
        aq = {}
    pm_by_time = dict(zip(aq.get("time", []), aq.get("pm2_5", [])))

    hours = []
    for i, t in enumerate(wx.get("time", [])):
        hours.append({
            "ts": datetime.fromtimestamp(t).astimezone(),
            "code": (wx.get("weather_code") or [None])[i],
            "gust": (wx.get("wind_gusts_10m") or [None])[i],
            "pprob": (wx.get("precipitation_probability") or [None])[i] or 0,
            "precip": (wx.get("precipitation") or [None])[i] or 0,
            "pm25_model": pm_by_time.get(t),
        })
    if not hours:
        return None

    factor = 1.0
    model_now = hours[0]["pm25_model"]
    measured = gios_latest_pm25(cfg.get("gios_pm25_sensors") or [])
    if measured and model_now:
        factor = min(2.0, max(0.5, measured / model_now))
    for h in hours:
        h["pm25"] = h["pm25_model"] * factor if h["pm25_model"] is not None else None
    _fc_cache.update(at=time.monotonic(), key=key, data=hours)
    return hours


def _ahead(fc: list[dict], now: datetime, hours: int) -> list[dict]:
    """Forecast hours overlapping [now, now + hours]."""
    end = now + timedelta(hours=hours)
    return [h for h in fc if h["ts"] + timedelta(hours=1) > now and h["ts"] <= end]


def _hm(ts: datetime, now: datetime) -> str:
    return "now" if ts <= now else ts.strftime("%H:%M")


def rule_storm(fc: list[dict], now: datetime, cfg: dict) -> dict:
    soon = [h for h in _ahead(fc, now, STORM_LEAD_H) if (h["code"] or 0) >= STORM_CODE]
    later = [h for h in _ahead(fc, now, STORM_LEAD_H + 1) if (h["code"] or 0) >= STORM_CODE]
    t = soon[0]["ts"] if soon else now
    return {
        "firing": bool(soon),
        "clear": not later,
        "title": f"Thunderstorm expected {'now' if t <= now else 'around ' + t.strftime('%H:%M')}",
        "message": "Close the windows now.",
        "priority": 5,
        "tags": ["cloud_with_lightning_and_rain"],
        "recovery": "Storm has passed",
    }


def rule_gusts(fc: list[dict], now: datetime, cfg: dict) -> dict:
    win = _ahead(fc, now, STORM_LEAD_H)
    windy = [h for h in win if (h["gust"] or 0) >= GUST_KMH and (h["code"] or 0) < STORM_CODE]
    top = max(windy, key=lambda h: h["gust"]) if windy else None
    return {
        "firing": bool(windy),
        "clear": all((h["gust"] or 0) < 0.8 * GUST_KMH for h in _ahead(fc, now, STORM_LEAD_H + 1)),
        "title": f"Strong gusts up to {top['gust']:.0f} km/h around {_hm(top['ts'], now)}" if top else "Strong gusts",
        "message": "Keep windows shut or only tilted.",
        "priority": 4,
        "tags": ["wind_face"],
        "recovery": "Wind has calmed down",
    }


def rule_smog(fc: list[dict], now: datetime, cfg: dict) -> dict | None:
    thr = float(cfg["thresholds"].get("pm25", 15.0))
    win = [h for h in _ahead(fc, now, SMOG_LEAD_H) if h["pm25"] is not None]
    if len(win) < 2:
        return None
    now_pm = win[0]["pm25"]
    peak = max(win[1:], key=lambda h: h["pm25"])
    return {
        "firing": now_pm <= thr and peak["pm25"] > thr and peak["pm25"] - now_pm >= 5,
        "clear": max(h["pm25"] for h in win) < 0.8 * thr,
        "title": f"Smog rising: ~{peak['pm25']:.0f} µg/m³ outside by {peak['ts']:%H:%M}",
        "message": f"Outdoor PM2.5 is ~{now_pm:.0f} now. If you want to air the flat, do it now — then keep windows closed.",
        "priority": 3,
        "tags": ["fog"],
        "recovery": "Outdoor air is clean again",
    }


def rule_airing(fc: list[dict], now: datetime, cfg: dict, state: dict) -> dict | None:
    """First good airing opportunity of the day (at most one notification per day)."""
    thr = float(cfg["thresholds"].get("pm25", 15.0))
    mem = state.setdefault("_airing", {})
    today = now.date().isoformat()

    def ok(h: dict) -> bool:
        return (
            h["pm25"] is not None
            and h["pm25"] <= thr
            and h["ts"].hour in AIRING_HOURS
            and (h["code"] or 0) < STORM_CODE
            and (h["gust"] or 0) < GUST_KMH
            and h["pprob"] < WET_PROB
            and h["precip"] < 0.5
        )

    win = _ahead(fc, now, 1)
    start = next((h for h in win if ok(h)), None)
    firing = start is not None and mem.get("date") != today
    run = []
    if start:
        for h in fc[fc.index(start):]:
            if not ok(h) or len(run) == 3:
                break
            run.append(h)
    end = (run[-1]["ts"] + timedelta(hours=1)) if run else now
    best = min((h["pm25"] for h in run), default=0)

    def mark_sent():
        mem["date"] = today

    return {
        "firing": firing,
        "clear": not firing,
        "title": f"Good time to air: {_hm(start['ts'], now)}–{end:%H:%M}" if start else "Good time to air",
        "message": f"Outdoor PM2.5 ~{best:.0f} µg/m³, no rain or storm expected. Short, wide-open airing works best.",
        "priority": 3,
        "tags": ["window"],
        "recovery": None,  # nothing to "recover" from
        "on_sent": mark_sent,
    }


# ------------------------------------------------------------------------ rules
# Each rule returns None (no opinion this round) or a dict:
#   {"firing": bool, "clear": bool, "title", "message", "priority", "tags", "recovery"}
# "firing" opens an episode (one notification); the episode closes only once "clear" is True.

def _window(rows: list[dict], now: datetime, minutes: int) -> list[dict]:
    cut = now - timedelta(minutes=minutes)
    return [r for r in rows if r["ts"] >= cut]


def rule_pollutant(key: str, rows: list[dict], now: datetime, cfg: dict) -> dict | None:
    field, label, unit, dec = POLLUTANTS[key]
    thr = float(cfg["thresholds"].get(field, DEFAULT_CONFIG["thresholds"][field]))
    on = [r[field] for r in _window(rows, now, SUSTAIN_MIN) if r[field] is not None]
    off = [r[field] for r in _window(rows, now, CLEAR_MIN) if r[field] is not None]
    if len(on) < max(3, SUSTAIN_MIN // 2):
        return None  # not enough fresh data to judge
    cur, peak = on[-1], max(on)
    fmt = f"{{:.{dec}f}}"
    return {
        "firing": min(on) > thr,
        "clear": bool(off) and max(off) < CLEAR_RATIO * thr,
        "title": f"{label} high indoors: {fmt.format(cur)} {unit}",
        "message": f"Above {fmt.format(thr)} {unit} for {SUSTAIN_MIN}+ min (peak {fmt.format(peak)}). "
        "Check for cooking, candles or an open window; boost the fan if needed.",
        "priority": 4 if cur > 2 * thr else 3,
        "tags": ["warning"],
        "recovery": f"{label} back to normal: {fmt.format(cur)} {unit}",
    }


TANK_EMPTY_MIN = 2      # TNKE (empty) for this many rows → alert
TANK_REMOVED_MIN = 15   # TNKP (removed) only after this long — taking it out to refill is normal


def rule_water_tank(rows: list[dict], now: datetime, cfg: dict) -> dict | None:
    """Empty or forgotten tank. `wacd` already folds in the CURRENT-FAULTS tnke/tnkp warnings (api.effective_wacd)."""
    recent = [r["wacd"].upper() for r in rows[-TANK_REMOVED_MIN:]]
    if len(recent) < TANK_EMPTY_MIN or any(c in ("", "NAN") for c in recent[-TANK_EMPTY_MIN:]):
        return None
    empty = all(c not in ("NONE", "TNKP") for c in recent[-TANK_EMPTY_MIN:])
    removed = len(recent) >= TANK_REMOVED_MIN and all(c == "TNKP" for c in recent)
    return {
        "firing": empty or removed,
        "clear": all(c == "NONE" for c in recent[-3:]),
        "title": "Water tank still out" if removed and not empty else "Water tank empty",
        "message": (
            f"The tank has been out for {TANK_REMOVED_MIN}+ min — put it back to resume humidifying."
            if removed and not empty
            else "The humidifier stopped misting — refill the tank."
        ),
        "priority": 4,
        "tags": ["droplet"],
        "recovery": "Water tank OK again",
    }


def rule_filter(rows: list[dict], now: datetime, cfg: dict) -> dict | None:
    pct = rows[-1]["hflr"] if rows else None
    if pct is None:
        return None
    return {
        "firing": pct <= FILTER_LOW_PCT,
        "clear": pct > 50,  # a new filter resets to 100%
        "title": f"Filter at {pct:.0f}%",
        "message": "Order / replace the HEPA + carbon filter soon.",
        "priority": 3,
        "tags": ["wrench"],
        "recovery": "New filter detected",
    }


def rule_collector_stale(rows: list[dict], now: datetime, cfg: dict) -> dict | None:
    if not rows:
        return None
    age = (now - rows[-1]["ts"]).total_seconds() / 60
    return {
        "firing": age >= STALE_MIN,
        "clear": age < 3,
        "title": f"No data from the purifier for {age:.0f} min",
        "message": "logger.py is running but gets nothing over MQTT — is the purifier on Wi-Fi? "
        "Check ~/logger.log on the collector.",
        "priority": 4,
        "tags": ["satellite"],
        "recovery": "Purifier data flowing again",
    }


def rule_collector_power(state: dict, now: datetime, cfg: dict) -> dict | None:
    bat = read_battery()
    if bat.get("error"):
        return None
    pct, plugged = bat.get("battery_pct"), bool(bat.get("plugged"))
    mem = state.setdefault("_power", {})
    if plugged:
        mem.pop("unplugged_since", None)
    else:
        mem.setdefault("unplugged_since", now.isoformat())
    since = datetime.fromisoformat(mem["unplugged_since"]) if "unplugged_since" in mem else None
    unplugged_long = since is not None and now - since >= timedelta(minutes=UNPLUGGED_MIN)
    low = isinstance(pct, (int, float)) and pct < LOW_BATTERY_PCT
    return {
        "firing": unplugged_long or (low and not plugged),
        "clear": plugged and not low,
        "title": f"Collector phone unplugged ({pct}%)" if not plugged else f"Collector battery low ({pct}%)",
        "message": "Plug the collector phone into its charger, or logging will stop when it dies.",
        "priority": 5 if low else 4,
        "tags": ["battery"],
        "recovery": f"Collector charging again ({pct}%)",
    }


# ----------------------------------------------------------------------- engine

def in_quiet_hours(cfg: dict, now: datetime) -> bool:
    start, end = (int(x) for x in cfg.get("quiet_hours", [0, 0]))
    if start == end:
        return False
    h = now.hour
    return start <= h < end if start < end else (h >= start or h < end)


def evaluate(cfg: dict, state: dict, now: datetime) -> list[tuple[str, dict]]:
    rows = load_rows(max_rows=120)
    results: dict[str, dict | None] = {}
    for key in POLLUTANTS:
        results[key] = rule_pollutant(key, rows, now, cfg)
    results["water_tank"] = rule_water_tank(rows, now, cfg)
    results["filter"] = rule_filter(rows, now, cfg)
    results["collector_stale"] = rule_collector_stale(rows, now, cfg)
    results["collector_power"] = rule_collector_power(state, now, cfg)

    forecast_keys = ("forecast_storm", "forecast_gusts", "forecast_smog", "forecast_airing")
    if any(cfg["enabled"].get(k) for k in forecast_keys):
        try:
            fc = fetch_forecast(cfg)
        except Exception as exc:
            print(f"forecast unavailable: {exc}", flush=True)
            fc = None
        if fc:
            results["forecast_storm"] = rule_storm(fc, now, cfg)
            results["forecast_gusts"] = rule_gusts(fc, now, cfg)
            results["forecast_smog"] = rule_smog(fc, now, cfg)
            airing = rule_airing(fc, now, cfg, state)
            # Don't suggest airing while a storm/gust/smog warning applies (the smog alert already says "air now").
            if airing and any(
                (results.get(k) or {}).get("firing") and cfg["enabled"].get(k)
                for k in ("forecast_storm", "forecast_gusts", "forecast_smog")
            ):
                airing["firing"] = False
            results["forecast_airing"] = airing
    return [(k, v) for k, v in results.items() if v is not None]


def run_once(cfg: dict, dry_run: bool = False) -> list[str]:
    now = datetime.now().astimezone()
    state = load_json(STATE_FILE, {})
    quiet = in_quiet_hours(cfg, now)
    log = []
    for key, res in evaluate(cfg, state, now):
        if not cfg["enabled"].get(key, False):
            state.pop(key, None)
            continue
        open_ep = state.get(key, {}).get("open", False)
        if not open_ep and res["firing"]:
            if quiet and key not in QUIET_BYPASS:
                log.append(f"{key}: firing but quiet hours — will send later if still active")
                continue
            log.append(f"{key}: SEND {res['title']}")
            if not dry_run:
                try:
                    send(cfg, res["title"], res["message"], res["priority"], res["tags"])
                except Exception as exc:
                    # Leave this episode closed so it retries next round, and still save the others'
                    # state below; otherwise alerts already sent this round would be sent again.
                    log.append(f"{key}: send failed ({exc}), will retry")
                    continue
                if res.get("on_sent"):
                    res["on_sent"]()
            state[key] = {"open": True, "since": now.isoformat()}
        elif open_ep and res["clear"]:
            log.append(f"{key}: cleared")
            if cfg.get("notify_recovery") and res.get("recovery") and not quiet:
                log.append(f"{key}: SEND {res['recovery']}")
                if not dry_run:
                    try:
                        send(cfg, res["recovery"], "Back within normal range.", 2, ["white_check_mark"])
                    except Exception as exc:  # low priority: don't retry, just keep the state save below
                        log.append(f"{key}: recovery send failed ({exc})")
            state[key] = {"open": False, "since": now.isoformat()}
    if not dry_run:
        save_json(STATE_FILE, state)
    return log


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--once", action="store_true")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--test", action="store_true")
    args = ap.parse_args()
    cfg = load_config()

    if args.test:
        send(cfg, "Dyson notifications work", f"Test from the collector at {datetime.now().astimezone():%H:%M}.", 3, ["tada"])
        print("test notification sent")
        return
    if args.once or args.dry_run:
        for line in run_once(cfg, dry_run=args.dry_run) or ["nothing to do"]:
            print(line)
        return

    print(f"notify.py started · topic={'set' if cfg.get('topic') else 'MISSING'} · every {cfg['interval_s']}s", flush=True)
    while True:
        cfg = load_config()  # pick up pushed config without a restart
        try:
            for line in run_once(cfg):
                print(f"{datetime.now().astimezone():%Y-%m-%d %H:%M:%S} {line}", flush=True)
        except Exception as exc:
            print(f"{datetime.now().astimezone():%Y-%m-%d %H:%M:%S} error: {exc}", flush=True)
        time.sleep(max(30, int(cfg.get("interval_s", 120))))


if __name__ == "__main__":
    main()
