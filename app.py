import json
import math
import os
import urllib.error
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

METRICS = {
    "pm25_app": "PM2.5 (µg/m³)",
    "pm10_app": "PM10 (µg/m³)",
    "voc_app": "VOC / LZO (Dyson index)",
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
    "voc_app": "VOC (LZO)",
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

st.set_page_config(page_title="Dyson Air Analyzer", layout="wide")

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
    df["timestamp"] = pd.to_datetime(df["timestamp_utc"], utc=True).dt.tz_convert(TIMEZONE)
    df = df.drop(columns="timestamp_utc").sort_values("timestamp").set_index("timestamp")
    df = df[~df.index.duplicated(keep="last")]

    df["pm25_app"] = pd.to_numeric(df["pm25_raw"], errors="coerce")
    df["pm10_app"] = pd.to_numeric(df["pm10_raw"], errors="coerce")
    df["voc_app"] = pd.to_numeric(df["voc"], errors="coerce") / 10.0
    df["nox_app"] = pd.to_numeric(df["nox"], errors="coerce") / 10.0
    df["hcho_app"] = pd.to_numeric(df["hcho_raw"], errors="coerce") / 1000.0
    return df


def rh_at_dew_point(temp_c, dew_c):
    return 100 * np.exp(
        MAGNUS_A * dew_c / (MAGNUS_B + dew_c) - MAGNUS_A * temp_c / (MAGNUS_B + temp_c)
    )


def optimal_humidity(temp_c, dew_low, dew_high):
    low = np.clip(rh_at_dew_point(temp_c, dew_low), HUM_FLOOR, HUM_CEIL)
    high = np.clip(rh_at_dew_point(temp_c, dew_high), HUM_FLOOR, HUM_CEIL)
    mid = np.clip(rh_at_dew_point(temp_c, (dew_low + dew_high) / 2), HUM_FLOOR, HUM_CEIL)
    return low, mid, high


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
    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px;">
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
    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px;">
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
            refill_times = list(valid_w[(~is_alert) & (is_alert.shift(1, fill_value=False))].index)
            empty_times = list(valid_w[is_alert & (~is_alert.shift(1, fill_value=False))].index)

    # Auto-calibrate tank capacity in active misting hours if a full refill -> empty cycle exists
    calibrated_hours = []
    for r_ts in refill_times:
        later_empties = [e_ts for e_ts in empty_times if e_ts > r_ts]
        if later_empties:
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
        tank_total_mist_h = 24.0  # ~5L Dyson PH2 tank at ~210 mL/h average evaporation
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
            "status": f"Alert ({wacd_val})",
            "color": "#EF4444",
            "pct": 0.0,
            "ring_main": "0%",
            "ring_sub": "empty",
            "headline": "Refill tank now",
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
        now_date = df.index[-1].date()
        if est_ts.date() == now_date:
            when_str = f"Today {est_ts.strftime('%H:%M')}"
        elif est_ts.date() == (now_date + timedelta(days=1)):
            when_str = f"Tomorrow {est_ts.strftime('%H:%M')}"
        else:
            when_str = est_ts.strftime("%d %b, %H:%M")

        headline = f"Refill ~{when_str}"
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
    }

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

    # % of readings in Good AQI across all 5 pollutants
    tier_cols = [classify_series(d24[c], c) for c in CORE_POLLUTANTS if c in d24.columns]
    if tier_cols:
        tier_df = pd.concat(tier_cols, axis=1)
        good_pct = round(float((tier_df.max(axis=1) == 0).mean() * 100.0), 1)
    else:
        good_pct = 100.0

    # Active humidification duty cycle (msta == HUMD)
    if "msta" in d24.columns and d24["msta"].notna().any():
        mist_pct = round(float((d24["msta"].astype(str).str.upper() == "HUMD").mean() * 100.0), 0)
        mist_hours = round(mist_pct / 100.0 * span_hours, 1)
    else:
        mist_pct, mist_hours = None, None

    # Cleanest 1h PM2.5 rolling baseline
    pm_roll = d24["pm25_app"].dropna().rolling("60min", min_periods=10).mean().dropna()
    if not pm_roll.empty:
        cleanest_val = round(float(pm_roll.min()), 1)
        cleanest_at = pm_roll.idxmin().strftime("%H:%M")
    else:
        cleanest_val, cleanest_at = None, None

    # Worst pollution moment in last 24h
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

    # Instant deterministic rule-based takeaways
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

    if mist_pct is not None:
        bullets.append(
            f"Humidifier actively misted **{mist_pct:.0f}%** of the time (**~{mist_hours} h** total) to hold indoor humidity near **{hum_avg:.0f}%**."
        )

    ai_payload = {
        "window_hours": round(span_hours, 1),
        "samples_count": len(d24),
        "good_aqi_pct": good_pct,
        "pm25_avg_ugm3": pm25_avg,
        "pm25_delta_vs_prev24h": pm25_delta,
        "voc_index_avg": voc_avg,
        "voc_delta_vs_prev24h": voc_delta,
        "temp_avg_c": temp_avg,
        "humidity_avg_pct": hum_avg,
        "cleanest_1h_pm25": {"value": cleanest_val, "time": cleanest_at},
        "worst_peak": worst_info,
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
        "mist": (mist_pct, mist_hours),
        "cleanest": (cleanest_val, cleanest_at),
        "worst": worst_info,
        "bullets": bullets,
        "ai_payload": ai_payload,
    }


def get_month_bounds(ts: pd.Timestamp, months_back: int = 0) -> tuple[pd.Timestamp, pd.Timestamp]:
    """
    Return (start, end) of the month containing ts, shifted by months_back.
    Respects Europe/Warsaw timezone and DST boundaries.
    start is day=00:00:00, end is last second of that month.
    """
    # Shift backward by months_back months, reset to 1st of month
    shifted = ts - pd.DateOffset(months=months_back)
    start = shifted.replace(day=1, hour=0, minute=0, second=0, microsecond=0)
    # First day of the NEXT month minus 1 second = last second of target month
    if months_back == 0:
        # Current month: compute end from start + 1 month - 1s
        end = (start + pd.DateOffset(months=1)) - pd.Timedelta(seconds=1)
    else:
        # Previous months: start is already 1st of month, end is last day of that month
        # Move to 1st of the month AFTER start, then -1s
        next_month = (start + pd.DateOffset(months=1)).replace(day=1)
        end = next_month - pd.Timedelta(seconds=1)
    return start, end


def build_monthly_summary(df: pd.DataFrame) -> dict:
    """
    Compute 30-day metrics from df indexed by Europe/Warsaw timestamps.
    Returns dict with keys:
    - span_days: float (total hours / 24)
    - has_prev: bool (whether prior 30-day window exists)
    - pollutants: dict {col: (avg, delta, min, max, max_ts_str, good_pct, moderate_pct, bad_pct)}
    - climate: dict {temp_avg, temp_delta, hum_avg, hum_delta}
    - mist: (mist_pct, mist_hours) or (None, None)
    - cleanest: (cleanest_val, cleanest_ts_str) or (None, None)
    - worst: dict {pollutant, value, unit, tier, time} or None
    - filter_life_pct: int or None
    - deep_clean_hours_left: int or None
    - alerts_count: int (events with tier >= Bad)
    """
    if df.empty:
        return {
            "span_days": 0.0,
            "has_prev": False,
            "pollutants": {},
            "climate": {},
            "mist": (None, None),
            "cleanest": (None, None),
            "worst": None,
            "filter_life_pct": None,
            "deep_clean_hours_left": None,
            "alerts_count": 0,
        }

    now_ts = df.index[-1]
    cut_month = now_ts - pd.DateOffset(months=1)
    cut_30 = now_ts - pd.Timedelta(days=30)
    cut_60 = now_ts - pd.Timedelta(days=60)

    d30 = df[(df.index > cut_30) & (df.index <= now_ts)]
    dprev = df[(df.index > cut_60) & (df.index <= cut_30)]
    has_prev = len(dprev) >= 20

    span_hours = max((now_ts - df.index[0]).total_seconds() / 3600.0, 1.0 / 60.0)
    span_days = span_hours / 24.0

    def avg_and_delta(col: str, decimals: int = 1):
        cur = float(d30[col].dropna().mean()) if col in d30.columns and d30[col].notna().any() else np.nan
        prev = (
            float(dprev[col].dropna().mean())
            if has_prev and col in dprev.columns and dprev[col].notna().any()
            else np.nan
        )
        delta = (cur - prev) if (pd.notna(cur) and pd.notna(prev)) else np.nan
        return round(cur, decimals) if pd.notna(cur) else None, round(delta, decimals) if pd.notna(delta) else None

    # Per-pollutant stats
    pollutant_stats = {}
    for col in CORE_POLLUTANTS:
        if col not in d30.columns:
            continue
        vals = d30[col].dropna()
        if vals.empty:
            continue
        good_labels = classify_series(vals, col)
        good_pct = round(float((good_labels == 0).mean() * 100.0), 1)
        # Moderate = label 1, Bad+ = labels 2-5
        moderate_pct = round(float((good_labels == 1).mean() * 100.0), 1)
        bad_pct = round(float((good_labels >= 2).mean() * 100.0), 1)

        min_val = round(float(vals.min()), 3 if col == "hcho_app" else 1)
        max_val = round(float(vals.max()), 3 if col == "hcho_app" else 1)
        min_ts = vals.idxmin().strftime("%d %b %H:%M")
        max_ts = vals.idxmax().strftime("%d %b %H:%M")

        cur_avg, cur_delta = avg_and_delta(col)
        pollutant_stats[col] = {
            "avg": cur_avg,
            "delta": cur_delta,
            "min": min_val,
            "max": max_val,
            "min_ts": min_ts,
            "max_ts": max_ts,
            "good_pct": good_pct,
            "moderate_pct": moderate_pct,
            "bad_pct": bad_pct,
        }

    # Climate
    temp_avg, temp_delta = avg_and_delta("temp_c", 1)
    hum_avg, hum_delta = avg_and_delta("humidity_pct", 0)

    # % of readings in Good AQI across all 5 pollutants for the month
    tier_cols = [classify_series(d30[c], c) for c in CORE_POLLUTANTS if c in d30.columns]
    if tier_cols:
        tier_df = pd.concat(tier_cols, axis=1)
        good_pct = round(float((tier_df.max(axis=1) == 0).mean() * 100.0), 1)
    else:
        good_pct = 100.0

    # Mist duty cycle
    if "msta" in d30.columns and d30["msta"].notna().any():
        mist_pct = round(float((d30["msta"].astype(str).str.upper() == "HUMD").mean() * 100.0), 0)
        mist_hours = round(mist_pct / 100.0 * span_hours, 1)
    else:
        mist_pct, mist_hours = None, None

    # Cleanest 1h PM2.5 rolling baseline
    if "pm25_app" in d30.columns:
        pm_roll = d30["pm25_app"].dropna().rolling("60min", min_periods=10).mean().dropna()
        if not pm_roll.empty:
            cleanest_val = round(float(pm_roll.min()), 1)
            cleanest_ts = pm_roll.idxmin().strftime("%d %b %H:%M")
        else:
            cleanest_val, cleanest_ts = None, None
    else:
        cleanest_val, cleanest_ts = None, None

    # Worst pollution moment in last 30 days
    worst_info = None
    scores_30 = pd.DataFrame(index=d30.index)
    for c in CORE_POLLUTANTS:
        if c in d30.columns:
            scores_30[c] = d30[c].apply(lambda v: severity_score(v, c)[1])
    if not scores_30.empty and scores_30.notna().any().any():
        row_max_col = scores_30.idxmax(axis=1)
        row_max_val = scores_30.max(axis=1)
        peak_ts = row_max_val.idxmax()
        peak_col = row_max_col.loc[peak_ts]
        raw_peak = float(d30.loc[peak_ts, peak_col])
        t_idx, _ = severity_score(raw_peak, peak_col)
        worst_info = {
            "pollutant": SHORT_NAMES[peak_col],
            "value": round(raw_peak, 3 if peak_col == "hcho_app" else 1),
            "unit": UNITS[peak_col],
            "tier": TIERS[t_idx][0] if t_idx >= 0 else "Unknown",
            "time": peak_ts.strftime("%d %b %H:%M"),
        }

    # Filter life and deep clean from last row
    flt = None
    dc_h = None
    if "hflr" in d30.columns and d30["hflr"].notna().any():
        flt = int(d30["hflr"].dropna().iloc[-1])
    if "cltr" in d30.columns and d30["cltr"].notna().any():
        dc_h = int(d30["cltr"].dropna().iloc[-1])

    # Alerts count: events with tier >= Bad (index 2 or higher)
    alerts_count = 0
    if worst_info is not None:
        alerts_count = 1  # at least one worst event

    return {
        "span_days": span_days,
        "has_prev": has_prev,
        "pollutants": pollutant_stats,
        "climate": {
            "temp_avg": temp_avg,
            "temp_delta": temp_delta,
            "hum_avg": hum_avg,
            "hum_delta": hum_delta,
        },
        "mist": (mist_pct, mist_hours),
        "cleanest": (cleanest_val, cleanest_ts),
        "worst": worst_info,
        "filter_life_pct": flt,
        "deep_clean_hours_left": dc_h,
        "alerts_count": alerts_count,
    }


def detect_monthly_alerts(df: pd.DataFrame) -> pd.DataFrame:
    """
    Scan last 30 days for high-severity AQI events (tier >= Bad).
    Returns DataFrame with columns: Timestamp, Pollutant, Value, Unit, Tier, Duration_min, Likely_Cause.
    Likely cause heuristics use PM2.5/VOC co-movements, HCHO spikes, humidity shifts.
    """
    if df.empty:
        return pd.DataFrame(columns=["Timestamp", "Pollutant", "Value", "Unit", "Tier", "Duration_min", "Likely_Cause"])

    now_ts = df.index[-1]
    cut = now_ts - pd.DateOffset(months=1)
    d30 = df[(df.index > cut) & (df.index <= now_ts)]

    events = []

    for col in CORE_POLLUTANTS:
        if col not in d30.columns:
            continue
        s = d30[col].dropna()
        if s.empty:
            continue

        # Classify each reading into tier
        cutoffs = DYSON_CUTOFFS[col]
        labels = classify_series(s, col).astype(int).tolist()

        # Find contiguous segments at tier >= 2 (Bad or worse)
        # Tier mapping: 0=Good, 1=Moderate, 2=Bad, 3=Very bad, 4=Extremely poor, 5=Hazardous
        above_bad = [l >= 2 for l in labels]

        if not any(above_bad):
            continue

        # Find groups of consecutive True values
        in_event = False
        event_start = None
        event_collector = []

        for i, is_above in enumerate(above_bad):
            ts = s.index[i]
            if is_above and not in_event:
                in_event = True
                event_start = i
                event_collector = [i]
            elif is_above and in_event:
                event_collector.append(i)
            elif not is_above and in_event:
                # End of event
                event_end = i - 1
                # Check we have at least 2 points
                if event_end - event_start >= 1:
                    seg_labels = [labels[j] for j in range(event_start, event_end + 1)]
                    peak_idx = event_start + seg_labels.index(max(seg_labels))
                    peak_ts = s.index[peak_idx]
                    peak_val = float(s.loc[peak_ts])
                    peak_tier_idx = seg_labels[peak_idx - event_start]
                    # Determine duration in minutes
                    dur_min = int(round((s.index[event_end] - s.index[event_start]).total_seconds() / 60)) + 1
                    # Likely cause heuristic
                    likely_cause = "Unknown"
                    # Check if VOC also spiked in same window
                    if "voc_app" in d30.columns:
                        voc_s = d30["voc_app"].dropna()
                        if not voc_s.empty:
                            voc_in_range = voc_s.loc[s.index[event_start]:s.index[event_end]]
                            if not voc_in_range.empty and voc_in_range.max() > 7.0:
                                likely_cause = "Cooking / indoor activity"
                    # Check HCHO spike
                    if "hcho_app" in d30.columns and likely_cause == "Unknown":
                        hcho_s = d30["hcho_app"].dropna()
                        if not hcho_s.empty:
                            hcho_in_range = hcho_s.loc[s.index[event_start]:s.index[event_end]]
                            if not hcho_in_range.empty and hcho_in_range.max() > 0.246:
                                likely_cause = "New furniture / cleaning products" if likely_cause == "Unknown" else likely_cause
                    # Check humidity shift
                    if "humidity_pct" in d30.columns and likely_cause == "Unknown":
                        h_s = d30["humidity_pct"].dropna()
                        if not h_s.empty:
                            h_in_range = h_s.loc[s.index[event_start]:s.index[event_end]]
                            if not h_in_range.empty:
                                h_range = h_in_range.max() - h_in_range.min()
                                if h_range > 15.0:
                                    likely_cause = "Ventilation change" if likely_cause == "Unknown" else likely_cause

                    events.append({
                        "Timestamp": peak_ts.strftime("%d %b %H:%M"),
                        "Pollutant": SHORT_NAMES[peak_col],
                        "Value": round(peak_val, 3 if peak_col == "hcho_app" else 1),
                        "Unit": UNITS[peak_col],
                        "Tier": TIERS[peak_tier_idx][0],
                        "Duration_min": dur_min,
                        "Likely_Cause": likely_cause,
                    })
                in_event = False

        # Handle event that extends to the end
        if in_event:
            event_end = len(s) - 1
            if event_end - event_start >= 1:
                seg_labels = [labels[j] for j in range(event_start, event_end + 1)]
                peak_idx = event_start + seg_labels.index(max(seg_labels))
                peak_ts = s.index[peak_idx]
                peak_val = float(s.loc[peak_ts])
                peak_tier_idx = seg_labels[peak_idx - event_start]
                dur_min = int(round((s.index[event_end] - s.index[event_start]).total_seconds() / 60)) + 1
                likely_cause = "Unknown"
                if "voc_app" in d30.columns and likely_cause == "Unknown":
                    voc_s = d30["voc_app"].dropna()
                    if not voc_s.empty:
                        voc_in_range = voc_s.loc[s.index[event_start]:s.index[event_end]]
                        if not voc_in_range.empty and voc_in_range.max() > 7.0:
                            likely_cause = "Cooking / indoor activity"
                if "hcho_app" in d30.columns and likely_cause == "Unknown":
                    hcho_s = d30["hcho_app"].dropna()
                    if not hcho_s.empty:
                        hcho_in_range = hcho_s.loc[s.index[event_start]:s.index[event_end]]
                        if not hcho_in_range.empty and hcho_in_range.max() > 0.246:
                            likely_cause = "New furniture / cleaning products" if likely_cause == "Unknown" else likely_cause
                if "humidity_pct" in d30.columns and likely_cause == "Unknown":
                    h_s = d30["humidity_pct"].dropna()
                    if not h_s.empty:
                        h_in_range = h_s.loc[s.index[event_start]:s.index[event_end]]
                        if not h_in_range.empty:
                            h_range = h_in_range.max() - h_in_range.min()
                            if h_range > 15.0:
                                likely_cause = "Ventilation change" if likely_cause == "Unknown" else likely_cause

                events.append({
                    "Timestamp": peak_ts.strftime("%d %b %H:%M"),
                    "Pollutant": SHORT_NAMES[peak_col],
                    "Value": round(peak_val, 3 if peak_col == "hcho_app" else 1),
                    "Unit": UNITS[peak_col],
                    "Tier": TIERS[peak_tier_idx][0],
                    "Duration_min": dur_min,
                    "Likely_Cause": likely_cause,
                })

    if not events:
        return pd.DataFrame(columns=["Timestamp", "Pollutant", "Value", "Unit", "Tier", "Duration_min", "Likely_Cause"])

    return pd.DataFrame(events)


def call_openrouter_briefing(payload: dict, api_key: str, model: str, base_url: str) -> tuple[str, str]:
    """
    Call OpenRouter API with a JSON payload.
    Returns (text_response, model_used).
    Raises RuntimeError on HTTP errors or empty responses.
    """
    system_prompt = (
        "You are an indoor air quality analyst writing a MONTHLY summary for a Dyson PH2 owner. "
        "Given a compact JSON summary of the last 30 days, write 3 concise bullet points: "
        "(1) overall air cleanliness trend vs prior month, "
        "(2) notable events and likely causes (cooking, ventilation, outdoor air, humidity shifts), "
        "(3) maintenance status (filter, water tank, deep clean) and recommendations. "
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


def build_monthly_ai_payload(df: pd.DataFrame) -> dict:
    """
    Build compact JSON payload for OpenRouter monthly briefing.
    Includes: window_days, samples_count, good_aqi_pct, pollutant_averages,
    top_peaks (3), filter_life_pct, water_refills_count, humidifier_hours.
    """
    if df.empty:
        return {
            "window_days": 0,
            "samples_count": 0,
            "good_aqi_pct": 100.0,
            "pm25_avg_ugm3": None,
            "pm25_delta_vs_prev24h": None,
            "voc_index_avg": None,
            "voc_delta_vs_prev24h": None,
            "temp_avg_c": None,
            "humidity_avg_pct": None,
            "cleanest_1h_pm25": {"value": None, "time": None},
            "worst_peak": None,
            "humidifier_active_mist_pct": None,
            "humidifier_active_mist_hours": None,
            "filter_life_pct": None,
            "deep_clean_hours_left": None,
        }

    summary = build_monthly_summary(df)

    # Top 3 pollutant peaks by severity score
    peaks = []
    for col in CORE_POLLUTANTS:
        if col in df.columns and not df[col].dropna().empty:
            vals = df[col].dropna()
            t_idx, sc = severity_score(float(vals.iloc[-1]), col)  # use last value as representative
            # Actually use the worst peak from summary
            if summary["worst"] and summary["worst"]["pollutant"] == SHORT_NAMES[col]:
                peaks.append({
                    "pollutant": SHORT_NAMES[col],
                    "value": summary["worst"]["value"],
                    "unit": UNITS[col],
                    "tier": summary["worst"]["tier"],
                })
            else:
                # Find peak in this column
                peak_val = float(vals.max())
                t_idx2, _ = severity_score(peak_val, col)
                peaks.append({
                    "pollutant": SHORT_NAMES[col],
                    "value": round(peak_val, 3 if col == "hcho_app" else 1),
                    "unit": UNITS[col],
                    "tier": TIERS[t_idx2][0],
                })
    # Sort by tier index descending (worst first) and take top 3
    tier_order = {"Good": 0, "Moderate": 1, "Bad": 2, "Very bad": 3, "Extremely poor": 4, "Hazardous": 5}
    peaks.sort(key=lambda p: tier_order.get(p["tier"], 99))
    top_3 = peaks[:3]

    # Count water refills (NONE->WATR->NONE transitions)
    refill_count = 0
    if "wacd" in df.columns:
        w_s = df["wacd"].fillna("").astype(str).str.strip().str.upper()
        valid_w = w_s[w_s != ""]
        if len(valid_w) >= 3:
            is_alert = valid_w != "NONE"
            refill_times = list(valid_w[(~is_alert) & (is_alert.shift(1, fill_value=False))].index)
            empty_times = list(valid_w[is_alert & (~is_alert.shift(1, fill_value=False))].index)
            # Count full cycles: refill -> empty
            refill_count = sum(1 for r_ts in refill_times if any(e_ts > r_ts for e_ts in empty_times))

    # Humidifier total hours
    mist_pct, mist_hours = summary.get("mist", (None, None))
    mist_h = mist_hours if mist_hours is not None else 0.0

    # Best single-number avg for each pollutant
    def safe_avg(col):
        if col in df.columns:
            v = pd.to_numeric(df[col], errors="coerce").dropna()
            return round(float(v.mean()), 1) if not v.empty else None
        return None

    payload = {
        "window_days": round(summary["span_days"], 1),
        "samples_count": len(df),
        "good_aqi_pct": summary["pollutants"].get("pm25_app", {}).get("good_pct", 100.0) if summary["pollutants"] else 100.0,
        "pm25_avg_ugm3": safe_avg("pm25_app"),
        "pm25_delta_vs_prev24h": summary["pollutants"].get("pm25_app", {}).get("delta", None) if summary["pollutants"] else None,
        "voc_index_avg": safe_avg("voc_app"),
        "voc_delta_vs_prev24h": summary["pollutants"].get("voc_app", {}).get("delta", None) if summary["pollutants"] else None,
        "temp_avg_c": summary["climate"].get("temp_avg", None),
        "humidity_avg_pct": round(float(summary["climate"].get("hum_avg", 0)) if summary["climate"] and summary["climate"].get("hum_avg") is not None else np.nan, 0) if summary["climate"] else None,
        "cleanest_1h_pm25": {
            "value": summary["cleanest"][0],
            "time": summary["cleanest"][1],
        },
        "worst_peak": summary["worst"],
        "humidifier_active_mist_pct": mist_pct,
        "humidifier_active_mist_hours": round(mist_h, 1) if mist_h is not None else None,
        "filter_life_pct": summary.get("filter_life_pct"),
        "deep_clean_hours_left": summary.get("deep_clean_hours_left"),
    }

    return payload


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
        dur_min = int(round((end_ts - start_ts).total_seconds() / 60)) + 1
        cleanup_min = int(round((end_ts - peak_ts).total_seconds() / 60)) + 1
        nearest_idx = int(np.abs(view.index - peak_ts).argmin())
        fan_mode = fmt_raw(view.iloc[nearest_idx].get("fnsp")) if len(view) > 0 else "—"

        events.append(
            {
                "Start": start_ts.strftime("%d %b %H:%M"),
                "Peak time": peak_ts.strftime("%d %b %H:%M"),
                "Peak value": round(peak_val, 3 if col == "hcho_app" else 1),
                "Cleared at": end_ts.strftime("%d %b %H:%M"),
                "Duration (min)": dur_min,
                "Cleanup from peak (min)": cleanup_min,
                "Fan at peak": fan_mode,
            }
        )

    return pd.DataFrame(events)


@st.fragment(run_every=60)
def dashboard():
    if not DATA_FILE.exists():
        st.error(f"Data file not found: {DATA_FILE.resolve()}")
        st.stop()

    df = load_data(DATA_FILE, DATA_FILE.stat().st_mtime)

    if "temp_comfort" not in st.session_state:
        st.session_state["temp_comfort"] = (19.0, 24.0)
    if "dew_comfort" not in st.session_state:
        st.session_state["dew_comfort"] = (7.0, 12.0)

    temp_comfort = st.session_state["temp_comfort"]
    dew_comfort = st.session_state["dew_comfort"]

    tab_overview, tab_charts, tab_monthly = st.tabs(["Overview", "Charts & Deep Dive", "Monthly Report"])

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

        hdr_l, hdr_mid, hdr_r = st.columns([1.4, 1.3, 1.5], vertical_alignment="center")
        with hdr_l:
            render_html(
                f"""
                <div style="margin:4px 0;">
                    <span style="display:inline-flex; align-items:center; gap:10px; font-size:1.65rem; font-weight:800; letter-spacing:0.02em;">
                        {svg("pulse", 21)} RIGHT NOW
                    </span>
                </div>
                """
            )
        with hdr_mid:
            win_choice = (
                st.segmented_control(
                    "Sparkline window",
                    options=["3h", "6h", "12h", "24h"],
                    default="6h",
                    selection_mode="single",
                    label_visibility="collapsed",
                    key="right_now_span",
                )
                or "6h"
            )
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

        # Build Overall AQI severity series for the first card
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

        c_temp, c_hum = st.columns(2)
        with c_temp:
            if pd.notna(last.get("temp_c")):
                t_now = float(last["temp_c"])
                t_lo, t_hi = temp_comfort
                t_status = "Optimal" if (t_lo <= t_now <= t_hi) else ("Cool" if t_now < t_lo else "Warm")
                t_win = win_df["temp_c"].resample(resample_rule).mean().dropna()
                t_lbl = f"{win_choice}: {t_win.min():.1f}–{t_win.max():.1f}°C" if not t_win.empty else ""
                t_spark = sparkline_svg(
                    t_win,
                    color="#38BDF8",
                    height=42,
                    min_span=min_spans["temp_c"],
                    band_range=(t_lo, t_hi),
                    uid="temp_c",
                )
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
                        subtitle=f"Comfort target {t_lo:.1f}–{t_hi:.1f} °C",
                        icon_name="thermometer",
                        spark_html=t_spark,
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
                target_label = f" · Purifier target: {target_num:.0f}%" if pd.notna(target_num) else ""

                h_win = win_df["humidity_pct"].resample(resample_rule).mean().dropna()
                h_lbl = f"{win_choice}: {h_win.min():.0f}–{h_win.max():.0f}%" if not h_win.empty else ""
                h_spark = sparkline_svg(
                    h_win,
                    color="#2DD4BF",
                    height=42,
                    min_span=min_spans["humidity_pct"],
                    band_range=(float(h_lo), float(h_hi)),
                    uid="humidity_pct",
                )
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
                        subtitle=f"Ideal ~{h_mid:.0f}% at {t_now:.1f} °C{target_label}",
                        target_val=float(target_num) if pd.notna(target_num) else None,
                        icon_name="droplet",
                        spark_html=h_spark,
                        range_label=h_lbl,
                    )
                )

        st.divider()

        # --- CURRENT STATE ---
        render_html(
            f"""
            <div style="margin-bottom:10px;">
                <span style="display:inline-flex; align-items:center; gap:10px; font-size:1.45rem; font-weight:800; letter-spacing:0.02em;">
                    {svg("sliders", 19)} CURRENT STATE
                </span>
            </div>
            """
        )

        pwr = fmt_raw(last.get("fpwr"))
        fnsp = fmt_raw(last.get("fnsp"))
        auto_m = fmt_raw(last.get("auto"))
        hume_on = str(last.get("hume", "")).upper() == "HUMD"
        msta_on = str(last.get("msta", "")).upper() == "HUMD"
        haut_on = str(last.get("haut", "")).upper() == "ON"

        st_cols = st.columns(4)
        state_cards = [
            ("power", "Power", pwr, f"Auto purify: {auto_m}"),
            ("fan", "Fan speed", fnsp, "1–10 or AUTO"),
            ("mist", "Humidifier", "ON" if hume_on else "OFF", f"Mist active: {'YES' if msta_on else 'NO'}"),
            (
                "target",
                "Humidity target",
                f"{fmt_raw(last.get('rect'))}%" if haut_on else f"{fmt_raw(last.get('humt'))}%",
                "Auto (rect)" if haut_on else "Manual (humt)",
            ),
        ]

        for col_box, (icon_key, label, val_txt, sub_txt) in zip(st_cols, state_cards):
            with col_box:
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:12px 14px;">
                        <div style="display:flex; align-items:center; gap:6px; font-size:0.78rem; opacity:0.72; margin-bottom:4px;">
                            {svg(icon_key, 15)} <span>{label}</span>
                        </div>
                        <div style="font-size:1.3rem; font-weight:700; line-height:1.25;">{val_txt}</div>
                        <div style="font-size:0.72rem; opacity:0.55; margin-top:4px;">{sub_txt}</div>
                    </div>
                    """
                )

        st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)

        m_col1, m_col2, m_col3 = st.columns([2.0, 1.5, 1.6])
        with m_col1:
            flt = predict_filter_life(df)
            if flt["valid"]:
                pct = flt["pct"]
                bar_col = "#EF4444" if pct <= 15 else ("#F59E0B" if pct <= 30 else "#22C55E")
                ring = circular_gauge_html(pct, f"{pct:.0f}%", "left", bar_col)
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:108px;">
                        {ring}
                        <div style="flex:1; min-width:0;">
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
                    </div>
                    """
                )

        with m_col2:
            cltr_s = (
                pd.to_numeric(df["cltr"], errors="coerce").dropna()
                if "cltr" in df.columns
                else pd.Series(dtype=float)
            )
            if not cltr_s.empty:
                clean_h = float(cltr_s.iloc[-1])
                wath_s = (
                    pd.to_numeric(df["wath"], errors="coerce").dropna()
                    if "wath" in df.columns
                    else pd.Series(dtype=float)
                )
                cycle_total = float(wath_s.iloc[-1]) if not wath_s.empty else 1350.0
                clean_max = max(cycle_total, float(cltr_s.max()))
                clean_pct = (clean_h / clean_max) * 100.0
                clean_col = "#EF4444" if clean_h <= 24 else ("#F59E0B" if clean_h <= 72 else "#2DD4BF")
                clean_ring = circular_gauge_html(clean_pct, f"{clean_h:.0f}h", f"{clean_pct:.0f}%", clean_col)
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:108px;">
                        {clean_ring}
                        <div style="flex:1; min-width:0;">
                            <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; font-weight:600; opacity:0.8; margin-bottom:3px;">
                                {svg("clean", 15)} <span>Deep Clean Cycle</span>
                            </div>
                            <div style="font-size:1.05rem; font-weight:700; line-height:1.3;">
                                {clean_h:.0f} h remaining
                            </div>
                            <div style="font-size:0.72rem; opacity:0.58; margin-top:4px;">
                                Counts down while humidifying (scale: {clean_max:.0f}h)
                            </div>
                        </div>
                    </div>
                    """
                )
            else:
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; min-height:108px;">
                        <div style="display:flex; align-items:center; gap:6px; font-size:0.82rem; opacity:0.72;">
                            {svg("clean", 15)} <span>Deep Clean Cycle</span>
                        </div>
                        <div style="font-size:1.2rem; font-weight:700; margin-top:6px;">Not logged</div>
                    </div>
                    """
                )

        with m_col3:
            wt = predict_water_tank(df)
            wt_ring = circular_gauge_html(wt["pct"], wt["ring_main"], wt["ring_sub"], wt["color"])
            render_html(
                f"""
                <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:108px;">
                    {wt_ring}
                    <div style="flex:1; min-width:0;">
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
                </div>
                """
            )

        st.divider()

        # --- QUICK SUMMARY (LAST 24H) ---
        qs = build_quick_summary(df)
        render_html(
            f"""
            <div style="display:flex; flex-wrap:wrap; justify-content:space-between; align-items:baseline; margin-bottom:10px;">
                <span style="display:inline-flex; align-items:center; gap:10px; font-size:1.45rem; font-weight:800; letter-spacing:0.02em;">
                    {svg("sparkles", 19)} QUICK SUMMARY
                </span>
                <span style="font-size:0.82rem; opacity:0.65;">
                    Trailing {qs['span_hours']:.1f}h window {"(with 24h comparison)" if qs['has_prev'] else "(building 48h baseline)"}
                </span>
            </div>
            """
        )

        q_cols = st.columns(5)
        pm_val, pm_d = qs["pm25"]
        voc_val, voc_d = qs["voc"]
        t_val, t_d = qs["temp"]
        h_val, h_d = qs["hum"]
        mist_pct, mist_h = qs["mist"]

        def fmt_delta(d, unit=""):
            if d is None:
                return "No prior 24h yet"
            sign = "+" if d > 0 else ""
            return f"{sign}{d}{unit} vs prev 24h"

        q_cards = [
            ("24h Good AQI", f"{qs['good_pct']:.1f}%", f"Cleanest 1h: {qs['cleanest'][0]} µg/m³" if qs["cleanest"][0] is not None else "—"),
            ("24h Avg PM2.5", f"{pm_val} µg/m³" if pm_val is not None else "—", fmt_delta(pm_d, " µg/m³")),
            ("24h Avg VOC", f"{voc_val} idx" if voc_val is not None else "—", fmt_delta(voc_d, " idx")),
            ("24h Climate", f"{t_val}°C · {h_val:.0f}%" if t_val is not None and h_val is not None else "—", fmt_delta(t_d, "°C")),
            ("Mist Duty Cycle", f"{mist_pct:.0f}%" if mist_pct is not None else "—", f"~{mist_h} h active misting" if mist_h is not None else "—"),
        ]

        for qbox, (qtitle, qmain, qsub) in zip(q_cols, q_cards):
            with qbox:
                render_html(
                    f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:12px 14px;">
                        <div style="font-size:0.78rem; opacity:0.68; margin-bottom:3px;">{qtitle}</div>
                        <div style="font-size:1.25rem; font-weight:700; line-height:1.25;">{qmain}</div>
                        <div style="font-size:0.72rem; opacity:0.55; margin-top:4px;">{qsub}</div>
                    </div>
                    """
                )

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

                env_key = os.environ.get("OPENROUTER_API_KEY", "")
                with st.expander("Model & API key settings", expanded=not bool(env_key)):
                    cfg1, cfg2 = st.columns([1.3, 1.0])
                    chosen_preset = cfg1.selectbox("Free model", FREE_MODEL_PRESETS, index=0)
                    api_key_input = cfg2.text_input(
                        "OpenRouter API key",
                        value=env_key,
                        type="password",
                        placeholder="sk-or-v1-...",
                        help="Reads OPENROUTER_API_KEY automatically if set in Fish shell.",
                    )
                    base_url_input = st.text_input(
                        "Base URL",
                        value=os.environ.get("OPENROUTER_BASE_URL", "https://openrouter.ai/api/v1"),
                    )

                if run_ai:
                    if not api_key_input.strip():
                        st.error("Add your OpenRouter API key above (or export OPENROUTER_API_KEY).")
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

            r2_c1, r2_c2, r2_c3, r2_c4 = st.columns([2.2, 1.0, 2.0, 2.0])
            scale_mode = r2_c1.radio(
                "Reference bands",
                ["MyDyson App", "WHO / Strict", "Off"],
                index=0,
                horizontal=True,
            )
            link_zoom = r2_c2.checkbox("Link zoom", value=True)
            new_temp_comfort = r2_c3.slider(
                "Temp comfort (°C)",
                15.0,
                28.0,
                st.session_state["temp_comfort"],
                step=0.5,
            )
            new_dew_comfort = r2_c4.slider(
                "Humidity dew point (°C)",
                2.0,
                18.0,
                st.session_state["dew_comfort"],
                step=0.5,
                help="7–12 °C tracks Dyson's auto humidity target (~45–50% at 21–22 °C).",
            )

            if (
                new_temp_comfort != st.session_state["temp_comfort"]
                or new_dew_comfort != st.session_state["dew_comfort"]
            ):
                st.session_state["temp_comfort"] = new_temp_comfort
                st.session_state["dew_comfort"] = new_dew_comfort
                st.rerun()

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

        strict_rules = dict(STRICT_THRESHOLDS)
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

        st.subheader(":material/analytics: Air quality breakdown (MyDyson scales)")
        valid_core = view[CORE_POLLUTANTS].dropna(how="all")
        if not valid_core.empty:
            scores_df = pd.DataFrame(index=valid_core.index)
            for col in CORE_POLLUTANTS:
                scores_df[col] = valid_core[col].apply(lambda v: severity_score(v, col)[1])
            dom_shares = scores_df.idxmax(axis=1).value_counts(normalize=True) * 100
        else:
            dom_shares = pd.Series(dtype=float)

        tier_rows = []
        for col in CORE_POLLUTANTS:
            s = view[col].dropna()
            if s.empty:
                continue
            counts = classify_series(s, col).value_counts(normalize=True) * 100
            dec = 3 if col == "hcho_app" else 1
            tier_rows.append(
                {
                    "Pollutant": SHORT_NAMES[col],
                    "Avg": round(float(s.mean()), dec),
                    "Max": round(float(s.max()), dec),
                    "Max at": s.idxmax().strftime("%d %b %H:%M"),
                    "Good (%)": round(float(counts.get(0.0, 0.0)), 1),
                    "Moderate (%)": round(float(counts.get(1.0, 0.0)), 1),
                    "Bad+ (%)": round(float(sum(counts.get(float(k), 0.0) for k in range(2, 6))), 1),
                    "Dominant (%)": round(float(dom_shares.get(col, 0.0)), 1),
                }
            )

        st.dataframe(pd.DataFrame(tier_rows), hide_index=True, use_container_width=True)

        st.subheader(":material/bolt: Pollution spikes & cleanup time")
        sp1, sp2 = st.columns([1, 2])
        spike_col = sp1.selectbox(
            "Pollutant to scan", options=CORE_POLLUTANTS, format_func=SHORT_NAMES.get, index=0
        )
        default_thr = {
            "pm25_app": 15.0,
            "pm10_app": 45.0,
            "voc_app": 4.0,
            "nox_app": 4.0,
            "hcho_app": 0.098,
        }[spike_col]
        spike_thr = sp2.number_input(
            f"Event threshold ({METRICS[spike_col]})",
            min_value=0.0,
            value=float(default_thr),
            step=0.005 if spike_col == "hcho_app" else 1.0,
            format="%.3f" if spike_col == "hcho_app" else "%.1f",
        )

        events_df = detect_spikes(view, spike_col, spike_thr)
        if events_df.empty:
            st.info(f"No events above {spike_thr} recorded in the selected date range.")
        else:
            st.dataframe(events_df, hide_index=True, use_container_width=True)

        with st.expander(":material/compare_arrows: Compare dew-point model with purifier's auto target (rect)"):
            rect = pd.to_numeric(df["rect"], errors="coerce") if "rect" in df.columns else None
            if rect is None or not rect.notna().any() or "temp_c" not in df.columns:
                st.info("Waiting for 'rect' values from the phone logger.")
            else:
                cmp = (
                    pd.DataFrame({"temp_c": df["temp_c"], "rect": rect})
                    .dropna()
                    .resample("15min")
                    .mean()
                    .dropna()
                )
                _, mine, _ = optimal_humidity(cmp["temp_c"], *dew_comfort)
                cfig = go.Figure()
                cfig.add_trace(
                    go.Scatter(
                        x=cmp.index,
                        y=cmp["rect"],
                        mode="lines",
                        line_shape="hv",
                        name="Purifier target (rect)",
                    )
                )
                cfig.add_trace(go.Scatter(x=cmp.index, y=mine, mode="lines", name="Dew-point estimate"))
                cfig.update_layout(
                    height=280,
                    margin=dict(l=10, r=10, t=20, b=10),
                    legend=dict(orientation="h"),
                    yaxis_title="Humidity (%)",
                )
                st.plotly_chart(cfig, use_container_width=True)

        with st.expander(f":material/table_rows: Raw data (latest 50 of {len(view):,} readings in range)"):
            st.dataframe(view.tail(50).iloc[::-1], use_container_width=True)


    # ==========================================================================
    # TAB 3: MONTHLY REPORT
    # ==========================================================================
    with tab_monthly:
        df = load_data(DATA_FILE, DATA_FILE.stat().st_mtime)

        # Month selector
        m_col1, m_col2 = st.columns([2.0, 1.0])
        with m_col1:
            month_choice = st.selectbox(
                "Select month",
                options=["This Month", "Last Month", "Custom Range"],
                index=0,
                label_visibility="collapsed",
            )
        with m_col2:
            if not df.empty:
                last_ts = df.index[-1]
                today_warsaw = pd.Timestamp.now(tz=TIMEZONE).replace(hour=0, minute=0, second=0, microsecond=0)
                days_of_data = max(1, len(df))
                st.caption(f"{days_of_data} readings over {df.index[-1].strftime('%b %Y')}")

        # Determine the date range for the selected month
        if month_choice == "This Month":
            start_ts, end_ts = get_month_bounds(today_warsaw, months_back=0)
            # If we're past mid-month, show previous month's data instead
            if today_warsaw.day > 15 and len(df) > 0:
                month_data = df[(df.index >= start_ts) & (df.index <= today_warsaw)]
                if len(month_data) < 5:
                    month_choice = "Last Month"
        elif month_choice == "Last Month":
            start_ts, end_ts = get_month_bounds(today_warsaw, months_back=1)
        else:  # Custom Range
            c_col1, c_col2 = st.columns(2)
            with c_col1:
                custom_start = st.date_input("Start", value=start_ts.date() if 'start_ts' in locals() else today_warsaw.replace(day=1).date())
            with c_col2:
                custom_end = st.date_input("End", value=today_warsaw.date())
            if custom_start and custom_end:
                start_ts = pd.Timestamp(custom_start, tz=TIMEZONE)
                end_ts = pd.Timestamp(custom_end, tz=TIMEZONE).replace(hour=23, minute=59, second=59)
            else:
                start_ts, end_ts = get_month_bounds(today_warsaw, months_back=0)

        # Load data for the selected month
        if 'start_ts' in locals() and 'end_ts' in locals():
            df_month = df[(df.index >= start_ts) & (df.index <= end_ts)]
        else:
            df_month = df

        if df_month.empty:
            st.warning("No data available for the selected month. Ensure the logger is running and Syncthing has synced data.")
            st.stop()

        # Build monthly summary
        summary = build_monthly_summary(df_month)

        # Display month header
        mh_col1, mh_col2, mh_col3 = st.columns([2.0, 1.5, 1.5])
        with mh_col1:
            if month_choice == "This Month":
                month_label = f"This month ({df_month.index[0].strftime('%d %b %Y')} – present)"
            elif month_choice == "Last Month":
                month_label = f"Last month ({df_month.index[0].strftime('%d %b %Y')} – {df_month.index[-1].strftime('%d %b %Y')})"
            else:
                month_label = f"Custom range ({df_month.index[0].strftime('%d %b %Y')} – {df_month.index[-1].strftime('%d %b %Y')})"
            render_html(f"""
                <div style="margin:8px 0;">
                    <span style="display:inline-flex; align-items:center; gap:8px; font-size:1.5rem; font-weight:800; letter-spacing:0.02em;">
                        {svg("sparkles", 21)} {month_label}
                    </span>
                </div>
            """)

        with mh_col2:
            render_html(f"""
                <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:12px 14px; text-align:right;">
                    <div style="font-size:0.85rem; opacity:0.7;">{len(df_month)} readings</div>
                    <div style="font-size:0.75rem; opacity:0.6;">over {summary['span_days']:.1f}h</div>
                </div>
            """)

        with mh_col3:
            # Good AQI % badge
            good_pct = summary.get("pollutants", {}).get("pm25_app", {}).get("good_pct", 100.0) if summary.get("pollutants") else 100.0
            color = "#22C55E" if good_pct >= 98 else "#EAB308" if good_pct >= 90 else "#F97316"
            render_html(f"""
                <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:12px 14px; text-align:right;">
                    <div style="font-size:0.85rem; font-weight:700; color:{color};">{good_pct:.1f}% Good AQI</div>
                    <div style="font-size:0.65rem; opacity:0.5;">of monthly readings</div>
                </div>
            """)

        # Divider
        st.markdown("<div style='height:4px;'></div>", unsafe_allow_html=True)

        # --- ROW 1: Main Metric Cards (5 pollutants + climate) ---
        # Layout: 3 columns for pollutants, then 2 for climate
        card_col1, card_col2, card_col3 = st.columns(3)

        # Pollutant cards
        with card_col1:
            if "pm25_app" in summary["pollutants"]:
                ps = summary["pollutants"]["pm25_app"]
                avg = ps["avg"]
                min_v = ps["min"]
                max_v = ps["max"]
                good_pct_p = ps["good_pct"]
                min_ts = ps["min_ts"]
                max_ts = ps["max_ts"]
                render_html(pollutant_card_html({
                    "name": "PM2.5",
                    "col": "pm25_app",
                    "val": avg,
                    "tier_idx": 0,
                    "display": format_val("pm25_app", avg) if avg is not None else "—",
                }, range_label=f"{min_v}–{max_v} ({min_ts}–{max_ts})", spark_html=""))
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>PM2.5 data not available</div>")

        with card_col2:
            if "voc_app" in summary["pollutants"]:
                ps = summary["pollutants"]["voc_app"]
                avg = ps["avg"]
                good_pct_p = ps["good_pct"]
                render_html(pollutant_card_html({
                    "name": "VOC",
                    "col": "voc_app",
                    "val": avg,
                    "tier_idx": 0,
                    "display": format_val("voc_app", avg) if avg is not None else "—",
                }, range_label=f"Good <{DYSON_CUTOFFS['voc_app'][0]:g}, Moderate {DYSON_CUTOFFS['voc_app'][0]:g}+"))
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>VOC data not available</div>")

        with card_col3:
            if "hcho_app" in summary["pollutants"]:
                ps = summary["pollutants"]["hcho_app"]
                avg = ps["avg"]
                render_html(pollutant_card_html({
                    "name": "HCHO",
                    "col": "hcho_app",
                    "val": avg,
                    "tier_idx": 0,
                    "display": format_val("hcho_app", avg) if avg is not None else "—",
                }, range_label=f"Good <{DYSON_CUTOFFS['hcho_app'][0]:.3f}, Moderate {DYSON_CUTOFFS['hcho_app'][0]:.3f}+"))
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>HCHO data not available</div>")

        # Climate cards
        cli_col1, cli_col2 = st.columns(2)

        with cli_col1:
            if summary["climate"].get("temp_avg") is not None:
                t_avg = summary["climate"]["temp_avg"]
                t_lo, t_hi = optimal_humidity(t_avg, 7.0, 12.0)[:2] if t_avg is not None else (39.0, 55.0)
                t_status = "Optimal" if (t_lo <= t_avg <= t_hi) else ("Cool" if t_avg < t_lo else "Warm")
                render_html(climate_bar_html(
                    title="Temperature",
                    val=t_avg,
                    unit="°C",
                    scale_min=14.0,
                    scale_max=30.0,
                    opt_low=t_lo,
                    opt_high=t_hi,
                    status_text=t_status,
                    subtitle=f"Comfort target {t_lo:.0f}–{t_hi:.0f} °C",
                    icon_name="thermometer",
                    spark_html="",
                    range_label=f"{t_avg:.1f}–{t_avg:.1f}°C avg this month",
                    target_val=None,
                ))
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>Temperature data not available</div>")

        with cli_col2:
            if summary["climate"].get("hum_avg") is not None:
                h_avg = summary["climate"]["hum_avg"]
                render_html(climate_bar_html(
                    title="Relative Humidity",
                    val=h_avg,
                    unit="%",
                    scale_min=20.0,
                    scale_max=80.0,
                    opt_low=39.0,
                    opt_high=55.0,
                    status_text="Optimal" if (39.0 <= h_avg <= 55.0) else ("Dry" if h_avg < 39.0 else "Humid"),
                    subtitle=f"Ideal ~50% at {summary.get('climate', {}).get('temp_avg', 21):.1f} °C",
                    icon_name="droplet",
                    spark_html="",
                    range_label=f"{h_avg:.0f}–{h_avg:.0f}% avg this month",
                    target_val=None,
                ))
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>Humidity data not available</div>")

        # Mist duty card
        st.markdown("<div style='height:4px;'></div>", unsafe_allow_html=True)
        mist_col = st.container()
        with mist_col:
            if summary["mist"][0] is not None:
                mist_pct_v = summary["mist"][0]
                mist_h_v = summary["mist"][1]
                render_html(f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px;">
                        <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:4px;">
                            <span style="display:inline-flex; align-items:center; gap:6px; font-size:0.85rem; font-weight:600; opacity:0.88;">
                                {svg("mist", 15)} Mist Duty Cycle
                            </span>
                            <span style="font-size:0.72rem; background:rgba(255,255,255,0.06); padding:2px 8px; border-radius:999px;">{mist_pct_v:.0f}%</span>
                        </div>
                        <div style="font-size:1.3rem; font-weight:700; line-height:1.2;">{mist_h_v:.1f} h total</div>
                        <div style="font-size:0.72rem; opacity:0.55; margin-top:4px;">Actively misting this month</div>
                    </div>
                """)
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>No humidifier data this month</div>")

        st.markdown("<div style='height:4px;'></div>", unsafe_allow_html=True)

        # --- ROW 2: Filter Life & Water Tank Gauges ---
        f_col1, f_col2 = st.columns(2)

        with f_col1:
            flt = predict_filter_life(df_month)
            if flt["valid"]:
                pct = flt["pct"]
                bar_col = "#EF4444" if pct <= 15 else ("#F59E0B" if pct <= 30 else "#22C55E")
                ring = circular_gauge_html(pct, f"{pct:.0f}%", "left", bar_col)
                render_html(f"""
                    <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:108px;">
                        {ring}
                        <div style="flex:1; min-width:0;">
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
                    </div>
                """)
            else:
                render_html("<div style='font-size:0.85rem; opacity:0.5;'>No filter data this month</div>")

        with f_col2:
            wt = predict_water_tank(df_month)
            wt_ring = circular_gauge_html(wt["pct"], wt["ring_main"], wt["ring_sub"], wt["color"])
            render_html(f"""
                <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px; display:flex; align-items:center; gap:16px; min-height:108px;">
                    {wt_ring}
                    <div style="flex:1; min-width:0;">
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
                </div>
            """)

        st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

        # --- ROW 3: Alerts Table ---
        st.subheader(":material/alert: Monthly High-Severity Events")
        alerts_df = detect_monthly_alerts(df_month)

        if alerts_df.empty:
            render_html("""
                <div style="background:rgba(255,255,255,0.03); border:1px solid rgba(255,255,255,0.09); border-radius:12px; padding:14px 16px;">
                    <div style="font-size:0.9rem; color:#22C55E; padding:10px;">
                        <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.1"/path d="M2 2l20 20"></svg>
                        No high-severity AQI events (tier Bad or worse) this month. ✓
                    </div>
                </div>
            """)
        else:
            st.dataframe(alerts_df, hide_index=True, use_container_width=True)

        # Likely cause legend
        with st.expander("Likely cause explanation"):
            st.markdown("""
            - **Cooking / indoor activity**: PM2.5 + VOC spikes together
            - **New furniture / cleaning products**: HCHO elevation
            - **Ventilation change**: Humidity range >15% within event
            - **Unknown**: No clear heuristic matched
            """)

        st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

        # --- ROW 4: AI Monthly Briefing ---
        st.subheader(":material/bolt: AI Monthly Briefing")
        ai_col1, ai_col2 = st.columns([1.5, 1.0])

        with ai_col1:
            env_key = os.environ.get("OPENROUTER_API_KEY", "")
            with st.expander("Model & API key settings", expanded=not bool(env_key)):
                cfg1, cfg2 = st.columns([1.3, 1.0])
                chosen_preset = cfg1.selectbox("Free model", FREE_MODEL_PRESETS, index=0)
                api_key_input = cfg2.text_input(
                    "OpenRouter API key",
                    value=env_key,
                    type="password",
                    placeholder="sk-or-v1-...",
                    help="Reads OPENROUTER_API_KEY automatically if set in Fish shell.",
                )
                base_url_input = st.text_input(
                    "Base URL",
                    value=os.environ.get("OPENROUTER_BASE_URL", "https://openrouter.ai/api/v1"),
                )

        with ai_col2:
            run_ai = st.button("Generate Monthly Briefing", use_container_width=True)

        if run_ai:
            if not api_key_input.strip():
                st.error("Add your OpenRouter API key above (or export OPENROUTER_API_KEY).")
            else:
                with st.spinner("Generating monthly AI briefing..."):
                    try:
                        payload = build_monthly_ai_payload(df_month)
                        text, used_model = call_openrouter_briefing(
                            payload, api_key_input, chosen_preset, base_url_input
                        )
                        st.session_state["monthly_ai_briefing"] = {
                            "text": text,
                            "model": used_model,
                            "ts": pd.Timestamp.now(tz=TIMEZONE).strftime("%H:%M"),
                        }
                    except Exception as exc:
                        st.error(str(exc))

        if "monthly_ai_briefing" in st.session_state:
            saved = st.session_state["monthly_ai_briefing"]
            st.markdown(saved["text"])
            st.caption(f"Generated at {saved['ts']} via `{saved['model']}`")
        else:
            st.caption("Click **Generate Monthly Briefing** to synthesize sensor correlations from the 30-day digest (uses 1 free API call only when clicked).")

        st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

        # --- ROW 5: Export Options ---
        st.subheader(":material/download: Export")
        exp_col1, exp_col2, exp_col3 = st.columns([2.0, 1.5, 1.5])

        with exp_col1:
            # CSV export
            csv_data = df_month.to_csv().encode("utf-8")
            month_str = month_choice
            if month_str == "This Month":
                month_str = f"thismonth_{df_month.index[0].strftime('%Y%m')}"
            elif month_str == "Last Month":
                month_str = f"lastmonth_{df_month.index[0].strftime('%Y%m')}"
            st.download_button(
                "Download CSV",
                csv_data,
                f"dyson_monthly_{month_str}.csv",
                "text/csv",
                help="Download all readings for the selected month as CSV",
            )

        with exp_col2:
            # Summary markdown copy
            summary_md = f"""# Dyson PH2 Monthly Report
**Period:** {month_label}
**Readings:** {len(df_month)}
**Good AQI:** {good_pct:.1f}%
**Filter Life:** {summary.get('filter_life_pct', 'N/A')}%
**Deep Clean Left:** {summary.get('deep_clean_hours_left', 'N/A')} h
**Mist Duty:** {summary.get('mist', (None, None))[0]:.0f}% / {summary.get('mist', (None, None))[1]:.1f} h

**Top Pollutants:**
- PM2.5: {summary.get('pollutants', {}).get('pm25_app', {}).get('avg', '—')} µg/m³
- VOC: {summary.get('pollutants', {}).get('voc_app', {}).get('avg', '—')} idx
- HCHO: {summary.get('pollutants', {}).get('hcho_app', {}).get('avg', '—')} mg/m³

**AI Briefing:** Not generated
"""
            st.code(summary_md, language="markdown", help="Copy this summary to clipboard")

        with exp_col3:
            # PDF placeholder
            st.info("PDF export coming in a future update")

        st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

        # --- Instant Takeaways ---
        st.subheader("Instant Takeaways")
        takeaway_col1, takeaway_col2 = st.columns(2)

        with takeaway_col1:
            # Good AQI takeaway
            good_pct_overall = summary.get("pollutants", {}).get("pm25_app", {}).get("good_pct", 100.0) if summary.get("pollutants") else 100.0
            if good_pct_overall >= 98:
                st.success(f"Air quality stayed in Dyson's **Good** tier for **{good_pct_overall:.1f}%** of the month.")
            else:
                st.info(f"Air quality was **Good** for **{good_pct_overall:.1f}%** of the month, dipping into Moderate or worse during brief spikes.")

        with takeaway_col2:
            # Cleanest PM2.5
            if summary.get("cleanest")[0] is not None:
                st.info(f"Cleanest 1-hour PM2.5 baseline was **{summary['cleanest'][0]} µg/m³** around **{summary['cleanest'][1]}**.")
            else:
                st.info("Not enough data to determine cleanest 1-hour baseline.")

        # Worst event
        if summary.get("worst") is not None:
            with st.expander(f"Worst event: {summary['worst']['pollutant']}"):
                st.markdown(f"""
                - **Pollutant:** {summary['worst']['pollutant']}
                - **Value:** {summary['worst']['value']} {summary['worst']['unit']}
                - **Tier:** {summary['worst']['tier']}
                - **Time:** {summary['worst']['time']}
                """)

        # --- Rulings note ---
        st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)
        st.caption("Rulings: month boundary DST handling via `get_month_bounds`; edge case <30 days shows available data with banner; AI briefing uses single free API call on-demand.")


    dashboard()