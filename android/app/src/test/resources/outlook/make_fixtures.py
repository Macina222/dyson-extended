"""Generate parity fixtures for OutlookParityTest from the dashboard's build_outdoor_outlook.

Run from the repo root:  .venv/bin/python android/app/src/test/resources/outlook/make_fixtures.py
Each scenario writes <name>.json = {"input": {...}, "expected": {...}} next to this script.
"""
import json
import math
import re
from pathlib import Path

import numpy as np
import pandas as pd

ROOT = Path(__file__).resolve().parents[6]
OUT = Path(__file__).resolve().parent

# Load app.py's functions without starting the Streamlit dashboard.
src = (ROOT / "legacy" / "app.py").read_text().rsplit("\ndashboard()", 1)[0]
g = {"__name__": "appmod", "__file__": str(ROOT / "legacy" / "app.py")}
exec(compile(src, "app.py", "exec"), g)
build_outdoor_outlook = g["build_outdoor_outlook"]

COLS = {  # Open-Meteo name -> ForecastHour field
    "temperature_2m": "tempC",
    "relative_humidity_2m": "humidityPct",
    "dew_point_2m": "dewPointC",
    "precipitation_probability": "precipProbPct",
    "precipitation": "precipMm",
    "weather_code": "weatherCode",
    "wind_speed_10m": "windKmh",
    "wind_gusts_10m": "gustKmh",
    "pm2_5": "pm25Model",
    "pm10": "pm10Model",
}


def base(start="2026-12-02 10:00", n=13):
    idx = pd.date_range(start, periods=n, freq="1h", tz="Europe/Warsaw")
    return pd.DataFrame(
        {
            "temperature_2m": 8.0, "relative_humidity_2m": 70.0, "dew_point_2m": 3.0,
            "precipitation_probability": 5.0, "precipitation": 0.0, "weather_code": 2.0,
            "wind_speed_10m": 12.0, "wind_gusts_10m": 25.0, "pm2_5": 8.0, "pm10": 12.0,
        },
        index=idx,
    )


def scenarios():
    s = {}
    fc = base(); fc.loc[fc.index[8], "weather_code"] = 95; fc.loc[fc.index[11], "wind_gusts_10m"] = 55
    s["storm_and_gusts"] = (fc, {"source": "gios", "pm25": 8.0})

    fc = base(); fc.loc[fc.index[3:6], ["weather_code", "precipitation_probability", "precipitation"]] = [63, 80, 1.2]
    s["rain_then_dry"] = (fc, {"source": "gios", "pm25": 10.0})

    fc = base(); fc["pm2_5"] = [8, 9, 10, 12, 14, 17, 20, 24, 28, 30, 26, 22, 20]
    s["smog_rising"] = (fc, {"source": "gios", "pm25": 8.0})

    fc = base(); fc["pm2_5"] = [25, 22, 18, 14, 10, 8, 7, 7, 8, 9, 10, 11, 12]
    s["clearing"] = (fc, {"source": "gios", "pm25": 25.0})

    fc = base(); fc["pm2_5"] = [30, 32, 34, 35, 36, 38, 40, 38, 36, 34, 33, 32, 31]
    s["stays_high"] = (fc, {"source": "gios", "pm25": 30.0})

    fc = base(); fc["pm2_5"] = 5.0; fc["temperature_2m"] = -3.0; fc["dew_point_2m"] = -6.0
    s["clean_cold_dry"] = (fc, {"source": "gios", "pm25": 5.0})

    fc = base("2026-12-02 16:00"); fc["wind_speed_10m"] = 4.0; fc["temperature_2m"] = 5.0; fc["pm2_5"] = 12.0
    s["calm_cold_evening"] = (fc, {"source": "gios", "pm25": 12.0})

    fc = base(); fc["precipitation_probability"] = 90.0; fc["weather_code"] = 61
    s["all_blocked"] = (fc, {"source": "gios", "pm25": 8.0})

    fc = base(); fc["pm2_5"] = [10, 10, 11, 12, 12, 11, 10, 9, 9, 10, 11, 12, 12]
    s["calibration_clamped"] = (fc, {"source": "gios", "pm25": 60.0})

    fc = base(); fc.loc[fc.index[4:7], ["pm2_5", "weather_code"]] = np.nan
    s["null_hours"] = (fc, {"source": "gios", "pm25": 8.0})
    return s


def num(v):
    return None if v is None or (isinstance(v, float) and math.isnan(v)) else float(v)


for name, (fc, outdoor) in scenarios().items():
    fc = fc.astype(float)
    res = build_outdoor_outlook(fc, outdoor, indoor_pm25=6.0, dew_comfort=(7.0, 12.0), pm_limit=15.0)
    hours = []
    for ts, row in fc.iterrows():
        h = {"time": ts.strftime("%Y-%m-%dT%H:%M")}
        for col, field in COLS.items():
            v = num(row[col])
            h[field] = int(v) if field == "weatherCode" and v is not None else v
        hours.append(h)
    best = res["best"]
    expected = {
        "factor": res["factor"],
        "best": None if best is None else {
            "level": best["level"], "verdict": best["verdict"], "when": best["when"],
            "pm25": float(best["pm25"]), "note": best["note"],
        },
        "insights": [[lvl, re.sub(r"</?b>", "", txt)] for lvl, txt in res["insights"]],
    }
    data = {"input": {"hours": hours, "outdoor": outdoor, "indoorPm25": 6.0, "pmLimit": 15.0}, "expected": expected}
    (OUT / f"{name}.json").write_text(json.dumps(data, indent=1, ensure_ascii=False))
    print(name, "best:", None if best is None else best["when"], "insights:", len(expected["insights"]))
