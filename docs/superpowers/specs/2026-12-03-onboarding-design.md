# Welcome Screen + collector onboarding — design

Date: 2026-12-03 · "Droga do MVP" point 4 in `android/ROADMAP.md`.

## Intent

MVP = a stranger installs the APK from GitHub, sets up a collector and sees their own purifier. Today a new
install only shows "Collector not set up" and a Settings field; nobody would know what a collector is or how
to build one. The app itself must walk them through it, click by click, for the device they chose
(user decision: full guide **in the app**, plus an optional "See instructions on GitHub" link per step).

## Goals / non-goals / anti-goals

- Goals: a one-time Welcome Screen; a step-by-step guide tailored to the collector device (Android phone /
  Raspberry Pi / computer); ending with the collector address saved and tested; re-openable later.
- Non-goals: demo mode ("Try with demo data" comes later, with the demo work — decision postponed);
  Dyson login inside the app (decided: `setup.py` on the collector); auto-discovering the collector;
  Polish translation (Etap 6).
- Anti-goals: instructions that don't work when typed exactly as shown; privacy claims that aren't true
  (the Dyson password does go to Dyson once — say exactly that); nagging existing users (anyone with a
  saved collector address never sees the Welcome Screen).

## Constraints

- Commands are typed on **another device** (Pi, computer, second phone): short, readable, monospace, selectable;
  no reliance on copy-paste.
- Collector side as it is now: `collector/setup.py` (`--ip`, `--check`), `collector/run.py` (`--install`,
  `--data-dir`), `collector/start.sh` (Termux), API on port 8000; the app adds `http://` and `:8000` itself
  (`normalizeCollectorUrl`).
- Material 3 Expressive look like the rest of the app; predictive back; English UI copy.
- GitHub: `https://github.com/Macina222/dyson-extended`, branch `main`.

## Approaches

- **A — full guide in the app** (picked by the user): every step on its own screen, commands for the chosen
  device; nothing to look up elsewhere. Cost: texts in the app must follow collector changes.
- B — short in-app checklist + "Open full instructions" (README): less work, but the user leaves the app mid-setup.

## Design

### Welcome Screen
Shown when `onboardingSeen` is false **and** no collector address is saved (fresh install). Content: app icon
(the Air icon in a primaryContainer circle, as in About and the launcher icon), "Dyson Extended", one-line
promise ("Your purifier's air, history and maintenance — on your phone."), three short feature lines with
icons (live air quality & reports · filter / tank / deep-clean predictions · "Your data stays home"), then:
- **Set up** → guide, step 1.
- **I already have a collector** → guide, last step (address + test).
- **Skip for now** (text button) → the app (today's "Collector not set up" screens).
Any of the three sets `onboardingSeen = true`. Back on the Welcome Screen = leave the app (normal system back).

### "What's inside" (added 2026-12-03, user decision)
A **What's inside** button on the Welcome Screen (above Set up) opens 5 swipeable cards (dots, Next, Skip → guide,
back → Welcome), each with a sample made of the app's real components: 1) history & reports (Sparkline + "97 % Good
day" ring), 2) spikes with cause + outdoor air (SpikesCard with an ongoing and a past event), 3) maintenance +
notifications (Quick tiles: tank / filter in alert / deep clean), 4) privacy first & open source (home diagram:
purifier → collector → phone; Dyson account "only once, during setup"), 5) modern Android & your way (theme choice,
limits vs WHO) with **Set up** and "Not convinced yet? A demo with sample data is coming soon." (becomes a button
with the demo mode). Copy says what Dyson Extended adds — no claims about what MyDyson can't do.

### Guide
Full-page overlay above the tabs (like Settings), progress indicator "Step n of 7", **Back** / **Next** buttons,
predictive back = previous step (from step 1 → Welcome if it was opened from there, else close). Each step:
icon, title, short body, optional command block(s), optional note, and a text button
**"See instructions on GitHub"** opening `…/blob/main/docs/collector-setup.md#<anchor>` in the browser.

1. **Choose the collector device** — three large choice cards: *Android phone* (an old phone that stays at home,
   plugged in), *Raspberry Pi*, *Computer* (always-on Linux, Windows or macOS). The choice tailors steps 2–6;
   it can be changed by going back.
2. **What you need** — purifier on your home Wi-Fi and set up in the MyDyson app; Tailscale on the collector and
   on this phone (same account); Python 3 (phone: Termux + Termux:API + Termux:Boot from F-Droid, not Google Play).
3. **Install the collector** — get the files and libraries, per device:
   - Phone (Termux): `pkg install python git` · `termux-setup-storage` · `git clone <repo>` · `pip install libdyson-rest paho-mqtt`
   - Raspberry Pi: `git clone <repo>` · `python3 -m venv ~/dyson-venv` · `~/dyson-venv/bin/pip install libdyson-rest paho-mqtt`
     (Raspberry Pi OS blocks system-wide pip — the venv is required; later commands use `~/dyson-venv/bin/python`)
   - Computer: `git clone <repo>` (or "Download ZIP" on GitHub) · `pip install libdyson-rest paho-mqtt`
     (Windows: `py -m pip …`)
4. **Connect your purifier** — `python setup.py` in `dyson-extended/collector` (Pi: `~/dyson-venv/bin/python setup.py`):
   country, Dyson e-mail + password, the code Dyson e-mails, pick the purifier, its IP (where to find it: the
   router's list of devices, or the MyDyson app's device info). Privacy box with the agreed copy:
   > **Your data stays home.** Your Dyson password is sent only to Dyson, once, to fetch your purifier's local
   > key — it is never saved. After that the collector talks to the purifier only on your home network. There is
   > no Dyson Extended server: readings go from your collector straight to your phone.
5. **Reserve the purifier's IP** — why (the collector finds the purifier by its address); how: router admin page →
   DHCP / LAN → "address reservation" for the purifier; if it changes anyway: `python setup.py --ip`.
6. **Start automatically** — Pi / computer: `python run.py --install` (Linux/Pi also `sudo loginctl enable-linger $USER`;
   Windows/macOS: set auto-login and no sleep). Phone: `bash start.sh` once, plus the Termux:Boot script
   (`~/.termux/boot/start-dyson.sh` containing `bash ~/dyson-extended/collector/start.sh`), battery optimisation
   off for Termux, keep it charging.
7. **Connect this app** — where to find the address: Tailscale app on this phone → the collector device →
   its 100.x.y.z address (or its `…ts.net` name). Address field (same rules as Settings), **Test connection**
   (shows "Connected · last reading N s ago" or the error), **Finish** (enabled after a successful test; saves
   the address, closes the guide, refreshes Now). A text button "Finish without testing" saves anyway.

### Entry points after the first run
- "Collector not set up" screen: primary button **Set up collector** (opens the guide at step 1) and
  secondary **Enter address in Settings**.
- Settings: the "Collector not set up" banner gets **Set up collector** next to "Go to setup"; the Collector card
  (Advanced) gets a text button **Setup guide**.

### Persistence
`AppSettings.onboardingSeen` (pref `onboarding_seen`, default false) and the chosen device (pref
`onboarding_device`, for reopening). Existing installs with a saved/legacy address: Welcome never shows
(`collectorUrl` not blank). "Reset to defaults" does not touch these.

### Repo instructions
New `docs/collector-setup.md`: the same seven steps with the same commands, one section per device where they
differ; anchors used by the app (`#what-you-need`, `#install-android-phone`, `#install-raspberry-pi`,
`#install-computer`, `#connect-your-purifier`, `#reserve-the-purifiers-ip`, `#start-automatically`,
`#connect-the-app`). README's collector section links to it.

### Collector changes this needs
- `collector/start.sh` must work from the cloned folder (today it runs `~/logger.py` etc.): use the script's own
  directory. `deploy.sh` (my own phone, files in `~/`) must keep working — `start.sh` then runs from `~/`.

## Small calls (mine, from the builder check)
- Opened via "I already have a collector": back from step 7 returns to the Welcome Screen (or closes the guide
  when opened from elsewhere), not to step 6.
- Step 7 without a chosen device: generic wording (no device-specific hints).
- Test errors: the existing message plus one plain hint — "Is Tailscale on, on this phone and on the collector?".

## Left to the builder
Exact wording of bodies and notes (short, plain English), icons, step-screen layout details, how commands
wrap on narrow screens, illustrations (none required).
