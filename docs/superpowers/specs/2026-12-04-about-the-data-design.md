# About the data — design (short)

**Why:** users (and the author) need to understand where every number comes from and how to read the
harder charts (P95, spikes, weekly bars, house vs weather shape). Starts from the user's request of 4 Dec 2026.

## About card (Settings → About)
Centered: "Noxo AirLog" (title), "Made with ♥ from Poland" (small), version; centered buttons
What's inside · Source code on GitHub ↗ · Send feedback ↗ · **About the data** (new). The short
description with "not affiliated with Dyson" stays below the buttons in small text. The
"Where the data comes from" card is removed (its content moves to the new screen); "Built with" stays.

## About the data screen (`DataGuideScreen.kt`)
Full screen over Settings, opened like "What's inside" (same predictive back). Five expandable cards with icons:
1. **How it's collected** — drawing: purifier → collector → Tailscale → phone; text: local MQTT, one row a minute, local copy.
2. **Other sources** — text: GIOŚ, Open-Meteo, CAMS scaled to GIOŚ, scales (Dyson tiers, WHO 2021, IJP).
3. **Reading the charts** — four drawings (A): P95 on a sample line, a spike with its suspected cause,
   weekly median→P95 bar with the limit line, house vs weather shape. Text (B) for Severity, calendar,
   routine heatmap, donuts.
4. **Glossary** — text: P95, median, µg/m³, VOC/NO₂ index, tier, IJP.
5. **Predictions** — text: filter, water tank, deep clean.

## Approaches
- **Chosen:** drawings made in code from fixed sample data in theme colours, reusing `Sparkline`, `HouseTile`/`SkyTile`.
- Rejected: annotated screenshots (break in dark mode, go stale); drawings from the user's own data (empty before first sync, show an atypical day).

## Non-goals
"i" buttons next to the charts (later); Polish translation.
