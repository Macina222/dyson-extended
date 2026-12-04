# Supported purifiers + device report — design (short)

**Why:** other Dyson owners should see at once whether their purifier works, and be able to send the
author what is needed to add theirs, quickly and without exposing private data. User request, 4 Dec 2026.

## Approaches
- **Chosen (A):** report from `setup.py` alone: after login it already knows the product type; it then
  listens to the purifier for ~20 s and builds a redacted report. Quick (≈5 min) but a snapshot
  (rare warnings like an empty tank may be missing). A fuller report can be sent later the same way.
- Rejected (B): report from a running collector after a day or two — fuller data, but users would have to
  install the whole collector for an unsupported device.

## Collector (`collector/setup.py`)
- `SUPPORTED = {"358K": "Purifier Humidify+Cool Formaldehyde (PH04)"}` keyed by the MQTT product type (topic root).
- Full setup: after the connection check, an unsupported type prints a notice and offers the report.
- `--report`: uses the saved `~/.dyson_local.json`; subscribes to `status/current` + `status/faults`, asks
  for state, sensor data and faults, keeps the last message of each type for 20 s.
- Report = product type, model name, message payloads. The serial and IP are replaced everywhere; the local
  password never enters it. Saved to `~/dyson_report.json`, printed, plus a link to the GitHub form
  `new_purifier.yml` prefilled with the product type (and the report itself when the URL stays short).

## App
- New first guide step **Supported purifiers** (before "Choose the collector"): the list with a
  "More coming soon" note; not listed → do the first steps anyway, `setup.py` offers the report.
- Same step in `docs/collector-setup.md` (`## Supported purifiers`).

## Non-goals
Actually supporting new models (needs a report first); sending reports without GitHub.
