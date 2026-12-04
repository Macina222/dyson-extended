"""Builds the Android demo-mode assets from a real env.csv (run by hand, then rebuild the app).

    .venv/bin/python tools/make_demo_data.py ~/Dyson/env.csv

14 days, one row per minute: the real readings are the newest days, the 8 earlier days are real days
re-ordered with slight noise. Two "tank empty" episodes, a filter-% step and a deep-clean countdown
are added so every prediction has something to show. The JSON files come from collector/api.py
itself. Times are stored relative to the newest reading (newest = 0); the app shifts them to "now".
Re-run after changing api.py payloads or SYNC_COLUMNS.
"""
import csv
import json
import math
import random
import sys
import tempfile
from pathlib import Path

import pandas as pd

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "collector"))
import api  # noqa: E402

OUT = ROOT / "android" / "app" / "src" / "main" / "assets" / "demo"
DAYS = 14
N = DAYS * 1440
TZ = "Europe/Warsaw"
POLLUTANTS = ["pm25", "pm10", "pm25_raw", "pm10_raw", "voc", "nox", "hcho", "hcho_raw"]
NUMERIC = ["temp_c", "humidity_pct", *POLLUTANTS]


def load_real(path: str) -> pd.DataFrame:
    """Real rows snapped to a 1-minute grid that ends at the newest reading; gaps interpolated."""
    df = pd.read_csv(path, dtype=str)
    ts = pd.to_datetime(df["timestamp_utc"], utc=True, errors="coerce")
    df = df[ts.notna()]
    ts = ts[ts.notna()]
    last = ts.max()
    df["slot"] = ((last - ts).dt.total_seconds() / 60).round().astype(int)
    df = df.drop_duplicates("slot", keep="last").set_index("slot").sort_index(ascending=False)
    grid = pd.Index(range(df.index.max(), -1, -1), name="slot")
    df = df.reindex(grid)
    for c in NUMERIC:
        df[c] = pd.to_numeric(df[c]).interpolate(limit_direction="both")
    cltr = df["cltr"]  # rebuilt in build(): filling it backwards would freeze the countdown
    df = df.drop(columns="timestamp_utc").ffill().bfill()
    df["cltr"] = cltr.ffill()
    df.index = [last - pd.Timedelta(minutes=int(s)) for s in df.index]
    return df


def build(path: str):
    real = load_real(path)
    last = real.index[-1]
    rng = random.Random(42)

    # Earlier days: each fake date copies a full real local day at the same clock time, with noise.
    local = real.index.tz_convert(TZ)
    counts = pd.Series(local.date).value_counts()
    full_days = sorted(d for d, n in counts.items() if n == 1440)
    n_fake = N - len(real)
    fake_index = [real.index[0] - pd.Timedelta(minutes=n_fake - i) for i in range(n_fake)]
    fake_dates = sorted({t.tz_convert(TZ).date() for t in fake_index})
    order = []
    while len(order) < len(fake_dates):
        batch = full_days[:]
        rng.shuffle(batch)
        if order and batch[0] == order[-1]:
            batch.reverse()
        order += batch
    source = dict(zip(fake_dates, order))
    noise = {d: (rng.uniform(0.95, 1.05), rng.uniform(-0.2, 0.2), rng.uniform(-1, 1)) for d in fake_dates}
    rows = []
    for t in fake_index:
        d = t.tz_convert(TZ).date()
        r = real.loc[t + pd.Timedelta(days=(source[d] - d).days)].copy()
        f, dt, drh = noise[d]
        for c in POLLUTANTS:
            r[c] = r[c] * f
        r["temp_c"] += dt
        r["humidity_pct"] += drh
        rows.append(r)
    fake = pd.DataFrame(rows, index=fake_index)
    df = pd.concat([fake, real])

    # Device state the real file lacks in its first days (older logger) or never showed.
    for c, v in {"wacd": "NONE", "wath": "1350", "cdrr": "0060", "clcr": "CLNO", "faults": "ui02=FAIL"}.items():
        df.loc[df[c].isna() | (df[c] == ""), c] = v
    hflr = df.columns.get_loc("hflr")
    df.iloc[:n_fake, hflr] = "0010"
    df.iloc[: 1440 * 3, hflr] = "0011"     # filter drops 11 % → 10 % on day 4, then the real drops follow

    # Two "tank empty" episodes: no misting while empty, refill clears it. The second empty comes
    # after ~21.5 misting hours, so the water-tank prediction gets one full calibrated cycle.
    msta = df.columns.get_loc("msta")
    faults = df.columns.get_loc("faults")

    def empty(start: int, minutes: int):
        df.iloc[start:start + minutes, msta] = "OFF"
        df.iloc[start:start + minutes, faults] = "tnke=FAIL;ui02=FAIL"
        return start + minutes

    first = next(i for i in range(1440, n_fake) if df.index[i].tz_convert(TZ).strftime("%H:%M") == "06:40")
    refill1 = empty(first, 130)
    misting = (df["msta"] == "HUMD").to_numpy()
    acc, second = 0, None
    for i in range(refill1, n_fake):
        acc += misting[i]
        if acc >= 21.5 * 60:
            second = i + 1
            break
    assert second is not None, "second tank-empty would land in the real days"
    refill2 = empty(second, 95)

    # Deep-clean counter: misting hours left, counting down while misting, ending at the real value.
    misting = (df["msta"] == "HUMD").to_numpy()
    real_cltr = pd.to_numeric(df["cltr"], errors="coerce")
    real_cltr.iloc[:n_fake] = float("nan")
    j = int(real_cltr.notna().to_numpy().argmax())
    c0 = real_cltr.iloc[j]
    left = 0
    cltr = df.columns.get_loc("cltr")
    for i in range(j - 1, -1, -1):
        left += misting[i]
        df.iloc[i, cltr] = f"{int(c0 + left // 60):04d}"

    # Notes: cooking just before the biggest real PM2.5 spike, the two refills.
    real_part = df.iloc[n_fake:]
    peak = real_part["pm25_raw"].astype(float).idxmax()
    rise = real_part.loc[:peak, "pm25_raw"].astype(float)
    start = rise[rise < 10].index[-1] if (rise < 10).any() else peak
    events = [
        {"t": start - pd.Timedelta(minutes=5), "type": "cooking"},
        {"t": df.index[refill1], "type": "refill"},
        {"t": df.index[refill2], "type": "refill"},
    ]
    return df, events, last


def write_assets(df: pd.DataFrame, events: list, last) -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    rel = lambda t: int(t.timestamp()) - int(last.timestamp())  # noqa: E731
    with tempfile.TemporaryDirectory() as tmp:
        env = Path(tmp) / "env.csv"
        out = df.copy()
        for c in ["pm25", "pm10", "pm25_raw", "pm10_raw", "voc", "nox", "hcho", "hcho_raw", "humidity_pct"]:
            out[c] = out[c].round().astype(int)
        out["temp_c"] = out["temp_c"].round(2)
        out.insert(0, "timestamp_utc", [t.strftime("%Y-%m-%dT%H:%M:%SZ") for t in df.index])
        out.to_csv(env, index=False)
        api.CANDIDATES[:] = [env]

        page = api.build_rows_payload(0, N + 10)
        assert not page["more"]
        cols = page["columns"]
        lines = []
        for row in page["rows"]:
            v = dict(zip(cols, row))
            s = lambda k: "" if v[k] is None else str(v[k]).strip().replace(",", ";")  # noqa: E731
            d = lambda k: "" if v[k] is None else repr(float(v[k]))  # noqa: E731
            lines.append(",".join([
                str(v["t"] - int(last.timestamp())), d("pm25"), d("pm10"), d("voc"), d("nox"), d("hcho"),
                d("temp_c"), d("humidity_pct"), "1" if s("msta").upper() == "HUMD" else "0",
                "1" if s("fpwr").upper() == "ON" else "0", s("wacd").upper(), d("hflr"), d("cltr"),
                d("wath"), d("cdrr"), s("clsc"),
            ]))
        (OUT / "readings.csv").write_text("\n".join(lines) + "\n")

        now = api.build_now_payload()
        now["age_seconds"] = 0
        now["timestamp"] = 0      # relative; the app rewrites timestamp/timestamp_display
        now["collector"] = {"battery_pct": 86, "plugged": True, "plugged_raw": "AC", "status": "CHARGING",
                            "temperature_c": 27.0}
        (OUT / "now.json").write_text(json.dumps(now, ensure_ascii=False, indent=1))
        hist = api.build_history_payload(6, 5)   # NowScreen: fetchHistory(HISTORY_HOURS = 6), step 5
        for p in hist["points"]:
            p["ts"] = rel(pd.Timestamp(p["ts"]))
        (OUT / "history.json").write_text(json.dumps(hist, ensure_ascii=False))
    (OUT / "events.json").write_text(json.dumps({"events": [{"t": rel(e["t"]), "type": e["type"]} for e in events]}))
    self_check(lines, events)


def self_check(lines: list, events: list) -> None:
    rows = list(csv.reader(lines))
    t = [int(r[0]) for r in rows]
    assert len(rows) == N, len(rows)
    assert t[-1] == 0, t[-1]
    assert max(b - a for a, b in zip(t, t[1:])) <= 15 * 60
    wacd = [r[10] for r in rows]
    starts = sum(1 for a, b in zip(wacd, wacd[1:]) if a == "NONE" and b == "TNKE")
    assert starts == 2, starts
    assert all(not math.isnan(float(r[1])) for r in rows if r[1])
    print(f"ok: {len(rows)} rows, {(t[-1] - t[0]) / 86400:.2f} days, {starts} tank-empty episodes, "
          f"{len(events)} notes → {OUT}")


if __name__ == "__main__":
    df, events, last = build(sys.argv[1] if len(sys.argv) > 1 else str(Path.home() / "Dyson" / "env.csv"))
    write_assets(df, events, last)
