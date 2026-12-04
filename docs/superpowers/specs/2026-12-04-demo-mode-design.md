# Demo mode — design

**Status:** approved by the user on 4 Dec 2026, to be built in a new chat **before the 1.0 release**.

## Why
Someone deciding whether to set up a collector should see the whole app working first: every tab with
believable data, without a purifier or a collector. Card 5 of "What's inside" has promised "demo coming soon".

## Goals
- Every tab (Now, State, Charts, Reports, Outside) works in demo exactly as with a real collector.
- A loud, always-visible **DEMO MODE** banner, with **Exit**.
- Demo data never mixes with real history or settings; Exit returns to the state before the demo.

## Non-goals / anti-goals
- No demo-only code paths in the screens (they must not know about demo beyond the banner).
- No second Kotlin port of `collector/api.py` logic (another duplicated pair to keep in sync).
- Outside stays real (public weather for the home location, default Warsaw).

## Data (user's decisions)
- **14 days**, because the Weekly report compares with the previous week (7 days would leave it empty).
- Built from the user's real data `~/Dyson/env.csv` (28 Nov – 4 Dec 2026, ~6 days, spikes up to 118 µg/m³):
  the 6 real days as the most recent days + **8 fabricated days** made from the real ones (re-ordered days,
  slight noise), not random numbers. The user is fine with their routine being public in the repo / APK.
- Added on purpose (missing in the real data): **two "tank empty" episodes** (`wacd` TNKE → refill → NONE)
  so the water-tank prediction is calibrated; the filter (`hflr`) dropping 1 %; the deep-clean counter
  (`cltr`) counting down while misting; a few notes (cooking, refilled water tank) for spike causes.
- One row per minute (the real file has up to ~4/min on some days), no gap over 15 min.

## Approach (chosen)
**A collector stand-in inside the app, fed by files generated offline.**
1. A Python script (repo, run once by hand with `.venv`) builds the 14 days and writes app assets:
   `demo/readings.csv` (HistoryStore's CSV format), `demo/now.json` and `demo/history.json` made by the **real**
   `collector/api.py` functions over that data, and `demo/events.json` (notes). Times are stored relative
   to the last reading.
2. In demo the app reads these assets instead of HTTP and shifts all times so the last reading is "now"
   (offset fixed when the demo starts).

Rejected: porting `build_now_payload` / `build_history_payload` to Kotlin (duplicated logic);
random synthetic data (doesn't look real).

## UI
- Entries: **"Try the demo"** on Welcome, on "Collector not set up", and replacing the "demo coming soon"
  sentence on card 5 of "What's inside".
- Banner on every tab and in Settings: `DEMO MODE · sample data from a real purifier · [Exit]`, strong colour.
- Settings → Advanced → Collector / Diagnose in demo: say it's the demo, no collector.
- Exit: demo off, demo files removed, back to Welcome if no collector is set (else the user's own data).

## Left to the builder
Banner colour/shape (Material 3 Expressive, readable in dark mode); exact noise and which real days get reused;
whether Now "replays" the last minutes or stays still (still is fine).
