# Quick Tiles on Now — design (short)

Date: 2026-12-03 · ROADMAP „Etap 3¾” · approved by the user in conversation.

## Intent

A row of 1–3 small tiles under the Air quality card on Now: quick facts (tank, filter, outside…) without
going deeper. The user picks which ones; tapping a tile goes to where the details are.

## Goals / non-goals

- Goals: user-chosen tiles (max 3, equal widths), alert colour without reading, one shared editor screen.
- Non-goals: drag-to-reorder, long-press on Now, scrolling to a specific card after navigation.
- Anti-goal: tiles shown by default that the user never asked for — the default is **no tiles**.

## Decided by the user

- Now shows a section "Quick tiles" with a ✎ pencil icon; the pencil opens the editor.
- Default: no tiles; instead a dashed placeholder card "Press ✎ to customize your Quick Tiles" (tapping it also opens the editor).
- Settings → General: switch "Show Quick Tiles on Now" (off hides the whole section incl. the pencil) and a button "Edit Quick Tiles" that opens the same editor.

## Approaches

1. **Settings list only** — discoverable, but far from where tiles are seen.
2. **Long-press on Now → bottom sheet** — handy but hidden.
3. **One editor screen reachable from both Now (✎) and Settings** — picked by the user: discoverable from both places, one implementation.

## Design (my calls, accepted)

- Editor = full-page overlay like Settings, same predictive-back shrink. Content: title + "n of 3", live preview of the row, "Selected" list with ↑/↓ order arrows and a switch, "Available" list (switches disabled when 3 chosen).
- Tiles (from ROADMAP): Water tank, Filter, Deep clean, Outside, Airing window, Today % Good, Above limits today, Fan, Humidifier, Collector battery. Alert colour: tank empty, filter < 10 %, battery < 20 % (and deep clean due).
- Tap → tab switch only: State (tank/filter/deep clean/fan/humidifier), Outside (outside/airing), Reports (today/above limits, Day view), Settings (battery).
- Persistence in `AppSettings` (SharedPreferences): ordered id list + visibility flag; reset to defaults clears to no tiles, visible.
- Data: maintenance from `NowModel.maintenance`; outside/airing from `TipsModel` (now also passed to Now); today stats from the same daily-report code as Reports; fan/humidifier/battery from `/api/now`.

## Left to the builder

Exact copy of tile captions, icons, tile height, how missing data looks ("—").
