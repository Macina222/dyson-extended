# Monthly Report Tab Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a "Monthly Report" tab to the Streamlit dashboard that provides a 30-day retrospective with summary metrics, maintenance outlook, alert log, AI insights, visual overview, and export options.

**Architecture:** Extend the existing `app.py` dashboard by adding a third tab (`tab_monthly`) alongside the existing "Overview" and "Charts & Deep Dive" tabs. Reuse existing utility functions (`predict_filter_life`, `predict_water_tank`, `build_quick_summary`, `severity_score`, `classify_series`, `sparkline_svg`, `circular_gauge_html`) and create new monthly-specific analytics functions. All data comes from the same `env.csv` loaded via `load_data()`.

**Tech Stack:** Python 3.11+, Streamlit, Pandas, NumPy, Plotly, OpenRouter API (for AI briefing), existing project utilities.

**Spec:** This plan implements the Monthly Report tab as discussed in the brainstorming session.

## Global Constraints

- **Python-first stack**: No native Android/Kotlin; keep everything in Python (per CLAUDE.md).
- **Single source of truth**: AQI tiers, threshold logic, and predictive maintenance calculations must stay centralized in Python (per CLAUDE.md).
- **No manual water-refill button**: Water consumption/runtime estimates inferred automatically from `NONE → WATR → NONE` transitions using rolling median (per CLAUDE.md).
- **Fish shell syntax**: Target CachyOS Linux with Fish shell for any deployment commands (per CLAUDE.md).
- **Existing code patterns**: Follow the HTML-rendering pattern using `render_html()` and SVG-based gauges/sparklines.
- **Styling consistency**: Match the dark theme (`#0b1220` background, `rgba(255,255,255,0.03)` cards, tier colors from `TIERS`).
- **Timezone**: All timestamps in `Europe/Warsaw` (TIMEZONE constant).

## Review Focus

1. **Insufficient data edge cases**: When < 30 days of data exists, the report should gracefully handle partial months and show "building baseline" messaging.
2. **Timezone boundaries**: Month boundaries must respect `Europe/Warsaw` DST transitions — use `pd.Timestamp` with tz-aware indices.
3. **OpenRouter API failures**: AI briefing must fail gracefully with clear error messages, not crash the tab.
4. **Empty wacd/msta columns**: Water tank predictions and humidifier duty cycle must handle missing columns (logger.py may not have them).
5. **Export functionality**: PDF/CSV export must include all visible data and not expose internal state.

---

### Task 1: Add Monthly Analytics Functions

**Files:**
- Create: `app.py` (add new functions before `dashboard()`)
- Test: Manual verification via Streamlit UI

**Interfaces:**
- Consumes: `df: pd.DataFrame` (from `load_data()`), constants `TIERS`, `DYSON_CUTOFFS`, `CORE_POLLUTANTS`, `SHORT_NAMES`, `UNITS`, `TIMEZONE`
- Produces: New functions `build_monthly_summary(df) -> dict`, `detect_monthly_alerts(df) -> pd.DataFrame`, `build_monthly_ai_payload(df) -> dict`

- [ ] **Step 1: Write `build_monthly_summary(df: pd.DataFrame) -> dict`**

```python
def build_monthly_summary(df: pd.DataFrame) -> dict:
    """
    Compute 30-day metrics, deltas vs previous 30 days, extremes, duty cycles.
    Returns dict with keys:
    - span_days: float
    - has_prev: bool
    - pollutants: {col: (avg, delta, min, max, max_ts, good_pct, moderate_pct, bad_pct)}
    - climate: {temp_avg, temp_delta, hum_avg, hum_delta, hum_good_pct}
    - mist: (mist_pct, mist_hours)
    - cleanest: (cleanest_val, cleanest_ts)
    - worst: {pollutant, value, unit, tier, time}
    - filter_life_pct, deep_clean_hours_left
    - alerts_count: int
    """
```

- [ ] **Step 2: Write `detect_monthly_alerts(df: pd.DataFrame) -> pd.DataFrame`**

```python
def detect_monthly_alerts(df: pd.DataFrame) -> pd.DataFrame:
    """
    Scan last 30 days for high-severity events (tier >= Bad = index 2).
    Returns DataFrame with columns: Timestamp, Pollutant, Value, Unit, Tier, Duration_min, Likely_Cause.
    Likely_Cause heuristics:
      - PM2.5 + VOC rise together → "Cooking / indoor activity"
      - PM2.5 alone → "Outdoor infiltration / dust"
      - HCHO spike → "New furniture / cleaning products"
      - Humidity shift → "Ventilation change"
      - Default → "Unknown"
    """
```

- [ ] **Step 3: Write `build_monthly_ai_payload(df: pd.DataFrame) -> dict`**

```python
def build_monthly_ai_payload(df: pd.DataFrame) -> dict:
    """
    Build compact JSON for OpenRouter monthly briefing.
    Includes: window_days, samples_count, good_aqi_pct, pollutant_averages,
    top_peaks (3), filter_life_pct, water_refills_count, humidifier_hours.
    """
```

- [ ] **Step 4: Add month-boundary helpers**

```python
def get_month_bounds(ts: pd.Timestamp, months_back: int = 0) -> tuple[pd.Timestamp, pd.Timestamp]:
    """Return (start, end) of month containing ts, shifted by months_back."""
    start = (ts - pd.DateOffset(months=months_back)).replace(day=1, hour=0, minute=0, second=0, microsecond=0)
    end = (start + pd.DateOffset(months=1)) - pd.Timedelta(seconds=1)
    return start, end
```

- [ ] **Step 5: Commit**

```bash
git add app.py
git commit -m "feat: add monthly analytics functions (build_monthly_summary, detect_monthly_alerts, build_monthly_ai_payload)"
```

---

### Task 2: Add Monthly Report Tab UI Skeleton

**Files:**
- Modify: `app.py` (inside `dashboard()` function, after `tab_charts`)

**Interfaces:**
- Consumes: `df` from `load_data()`, new functions from Task 1, `st` (Streamlit), `render_html`, `svg`, `circular_gauge_html`, `sparkline_svg`
- Produces: Third tab "Monthly Report" with header, metric cards, alert table, AI briefing section

- [ ] **Step 1: Update tab creation line**

```python
tab_overview, tab_charts, tab_monthly = st.tabs(["Overview", "Charts & Deep Dive", "Monthly Report"])
```

- [ ] **Step 2: Add Monthly Report tab content skeleton**

```python
with tab_monthly:
    # Header with month selector
    # Metric cards row (Good AQI %, Avg PM2.5, Avg VOC, Climate, Mist Duty)
    # Filter & Water gauges (reuse circular_gauge_html)
    # Alerts table (from detect_monthly_alerts)
    # AI Briefing section (reuse OpenRouter pattern from Overview tab)
    # Export buttons (CSV, PDF placeholder)
```

- [ ] **Step 3: Implement month selector (current month vs previous month)**

Use `st.selectbox` with options ["This Month", "Last Month", "Custom Range"] and optional `st.date_input` for custom.

- [ ] **Step 4: Commit**

```bash
git add app.py
git commit -m "feat: add Monthly Report tab skeleton with month selector"
```

---

### Task 3: Implement Monthly Metric Cards & Gauges

**Files:**
- Modify: `app.py` (inside `tab_monthly` block)

**Interfaces:**
- Consumes: `monthly_summary` dict from `build_monthly_summary()`, `predict_filter_life()`, `predict_water_tank()`, `circular_gauge_html()`, `sparkline_svg()`
- Produces: Visual metric cards matching Overview tab style

- [ ] **Step 1: Create pollutant metric cards (5 cards: PM2.5, PM10, VOC, NOx, HCHO)**

Each card shows: average, delta vs prev month, min/max, Good/Moderate/Bad % bars, sparkline for the month.

- [ ] **Step 2: Create climate cards (Temperature, Humidity)**

Show average, delta, % time in comfort zone, sparkline with optimal band.

- [ ] **Step 3: Create Mist Duty card**

Show mist %, total hours, sparkline.

- [ ] **Step 4: Add Filter Life & Water Tank gauges**

Reuse `circular_gauge_html` with data from `predict_filter_life()` and `predict_water_tank()`.

- [ ] **Step 5: Commit**

```bash
git add app.py
git commit -m "feat: add monthly metric cards, climate cards, mist duty, filter/water gauges"
```

---

### Task 4: Implement Alerts Table & Incident Log

**Files:**
- Modify: `app.py` (inside `tab_monthly` block)

**Interfaces:**
- Consumes: `alerts_df` from `detect_monthly_alerts()`
- Produces: Styled DataFrame with alert details and likely cause

- [ ] **Step 1: Render alerts table using `st.dataframe`**

Columns: Timestamp, Pollutant, Value, Unit, Tier (colored badge), Duration (min), Likely Cause.

- [ ] **Step 2: Add tier color coding to DataFrame**

Use `st.column_config` with custom formatting for Tier column (green/yellow/orange/red badges).

- [ ] **Step 3: Handle empty alerts case**

Show "No high-severity events this month ✓" message.

- [ ] **Step 4: Commit**

```bash
git add app.py
git commit -m "feat: add monthly alerts table with tier badges and likely cause"
```

---

### Task 5: Implement AI Monthly Briefing

**Files:**
- Modify: `app.py` (inside `tab_monthly` block, reuse `call_openrouter_briefing`)

**Interfaces:**
- Consumes: `build_monthly_ai_payload()` output, `OPENROUTER_API_KEY` from env or UI input
- Produces: AI-generated 3-bullet briefing displayed below alerts

- [ ] **Step 1: Add "Generate Monthly AI Briefing" button**

Reuse the model selector and API key input from Overview tab (share via `st.session_state`).

- [ ] **Step 2: Update system prompt for monthly context**

```python
system_prompt = (
    "You are an indoor air quality analyst writing a MONTHLY summary for a Dyson PH2 owner. "
    "Given a compact JSON summary of the last 30 days, write 3 concise bullet points: "
    "(1) overall air cleanliness trend vs prior month, "
    "(2) notable events and likely causes (cooking, ventilation, outdoor air, humidity shifts), "
    "(3) maintenance status (filter, water tank, deep clean) and recommendations. "
    "Be specific with provided numbers, do not invent data, keep under 120 words."
)
```

- [ ] **Step 3: Cache result in `st.session_state["monthly_ai_briefing"]`**

Display with timestamp and model used.

- [ ] **Step 4: Commit**

```bash
git add app.py
git commit -m "feat: add monthly AI briefing with monthly-specific system prompt"
```

---

### Task 6: Implement Export Functionality

**Files:**
- Modify: `app.py` (inside `tab_monthly` block)

**Interfaces:**
- Consumes: `monthly_summary`, `alerts_df`, `df` (filtered to month)
- Produces: CSV download button, PDF generation placeholder

- [ ] **Step 1: Add CSV export button**

```python
csv_data = df_month.to_csv().encode("utf-8")
st.download_button("Download CSV", csv_data, f"dyson_monthly_{month_str}.csv", "text/csv")
```

- [ ] **Step 2: Add PDF export placeholder**

Show "PDF export coming soon" or use `fpdf2` if dependency acceptable. For now, button that shows toast "Not yet implemented".

- [ ] **Step 3: Add "Copy Summary to Clipboard" button**

Generate markdown summary and use `st.code` with copy button.

- [ ] **Step 4: Commit**

```bash
git add app.py
git commit -m "feat: add monthly CSV export and summary copy"
```

---

### Task 7: Polish, Edge Cases & Visual Consistency

**Files:**
- Modify: `app.py` (entire `tab_monthly` block)

**Interfaces:**
- Consumes: All previous tasks' outputs
- Produces: Production-ready Monthly Report tab

- [ ] **Step 1: Handle < 30 days of data**

If `span_days < 28`, show banner "Building monthly baseline — need 30 days of data" and compute with available data.

- [ ] **Step 2: Ensure visual consistency with Overview tab**

Same card styles, gauge sizes, color scheme, spacing, icon usage.

- [ ] **Step 3: Add loading states**

Wrap heavy computations in `st.spinner()` or use `@st.cache_data` where appropriate.

- [ ] **Step 4: Test month boundary DST transitions**

Verify `get_month_bounds` works across DST changes (March/October in Europe/Warsaw).

- [ ] **Step 5: Commit**

```bash
git add app.py
git commit -m "feat: polish Monthly Report tab — edge cases, visual consistency, DST handling"
```

---

### Task 8: Update diagnose.py Health Check (Optional)

**Files:**
- Modify: `diagnose.py`

**Interfaces:**
- Consumes: None new
- Produces: Optional check that Monthly Report tab renders without error

- [ ] **Step 1: Add quick Streamlit page load check**

In `check_streamlit()`, also verify `/monthly` or tab content loads (if using multi-page). For single-page with tabs, just verify port 8501 responds.

- [ ] **Step 2: Commit**

```bash
git add diagnose.py
git commit -m "chore: verify Streamlit health check covers new tab"
```

---

## Execution Handoff

Plan complete and saved to `docs/superpowers/plans/2026-11-30-monthly-report-tab.md`. Please review the plan. Which execution approach would you prefer?

- **Subagent-driven** - A fresh subagent implements each task and a fresh reviewer checks it before the next one starts, then a whole-branch review at the end. Most thorough; costs a fresh context per task and per review.
- **Native** - I implement every task myself in this session, the way this harness runs work, then one fresh reviewer on the most capable model checks the whole branch. Cheapest and fastest; no independent review until the end. Runs well with a mid-tier session model, since the plan carries the design.

**For this plan I recommend Native**, because the tasks are tightly coupled (all modify the same `app.py` file), the interfaces are well-defined from existing code patterns, and a shipped mistake would only affect one dashboard tab (low blast radius). Does the plan capture what you want, and which approach should we use?