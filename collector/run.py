#!/usr/bin/env python3
"""Runs the collector on a Raspberry Pi, Linux, Windows or macOS computer (a Termux phone uses start.sh).

Keeps three programs going, restarting them when they stop:
  logger.py  reads the purifier every minute → env.csv
  api.py     serves the readings to the Android app on port 8000
  notify.py  push notifications (one pass every 30 s)

    python run.py                    run in this window (Ctrl+C stops everything)
    python run.py --install          start automatically at boot / login (systemd, Task Scheduler, launchd)
    python run.py --uninstall        remove that again
    python run.py --install --dry-run  only show what --install would do
    --data-dir DIR                   where env.csv goes (default ~/DysonData)

Run  python setup.py  once before this.
"""
import argparse
import os
import platform
import shlex
import signal
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
NAME = "dyson-collector"                         # systemd unit / Windows task name
LAUNCHD_LABEL = "pl.mzych.dysonextended.collector"

# (script, seconds to wait before starting it again after it stops)
PROGRAMS = [("logger.py", 10), ("api.py", 10), ("notify.py", 30)]


def log_dir(data_dir: Path) -> Path:
    d = data_dir / "logs"
    d.mkdir(parents=True, exist_ok=True)
    return d


def supervise(data_dir: Path) -> None:
    if not (Path.home() / ".dyson_local.json").exists():
        sys.exit("No purifier settings yet. Run  python setup.py  first.")
    env = {**os.environ, "DYSON_DATA_DIR": str(data_dir), "PYTHONUNBUFFERED": "1"}
    logs = log_dir(data_dir)
    procs: dict[str, subprocess.Popen] = {}
    next_start = {script: 0.0 for script, _ in PROGRAMS}
    stopping = False

    def stop(*_):
        nonlocal stopping
        stopping = True

    signal.signal(signal.SIGINT, stop)
    signal.signal(signal.SIGTERM, stop)
    print(f"Collector running · data in {data_dir} · logs in {logs} · Ctrl+C to stop", flush=True)
    try:
        while not stopping:
            for script, delay in PROGRAMS:
                p = procs.get(script)
                if p is not None and p.poll() is None:
                    continue                                  # still running
                if p is not None:                             # it stopped: wait, then start again
                    print(f"{time.strftime('%H:%M:%S')} {script} stopped ({p.returncode})", flush=True)
                    procs.pop(script)
                    next_start[script] = time.monotonic() + delay
                if time.monotonic() >= next_start[script]:
                    out = open(logs / script.replace(".py", ".log"), "a")
                    procs[script] = subprocess.Popen([sys.executable, "-u", str(HERE / script)], cwd=HERE,
                                                     env=env, stdout=out, stderr=subprocess.STDOUT)
                    out.close()  # the child keeps its own copy; leaving it open leaks one file per restart
            time.sleep(1)
    finally:
        for p in procs.values():
            if p.poll() is None:
                p.terminate()
        for p in procs.values():
            try:
                p.wait(timeout=10)
            except subprocess.TimeoutExpired:
                p.kill()
        print("Collector stopped.", flush=True)


# --- Autostart --------------------------------------------------------------------------------

def run_cmd(cmd: list[str], dry: bool) -> None:
    print("  $ " + " ".join(shlex.quote(c) for c in cmd))
    if not dry:
        subprocess.run(cmd, check=True)


def write_file(path: Path, text: str, dry: bool) -> None:
    print(f"  write {path}")
    if dry:
        print("    " + text.replace("\n", "\n    "))
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)


def systemd_unit(data_dir: Path) -> str:
    return f"""[Unit]
Description=Dyson Extended collector (logger, API, notifications)
After=network-online.target
Wants=network-online.target

[Service]
ExecStart={shlex.quote(sys.executable)} {shlex.quote(str(HERE / 'run.py'))} --data-dir {shlex.quote(str(data_dir))}
WorkingDirectory={HERE}
Restart=always
RestartSec=10

[Install]
WantedBy=default.target
"""


def launchd_plist(data_dir: Path) -> str:
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>{LAUNCHD_LABEL}</string>
  <key>ProgramArguments</key>
  <array>
    <string>{sys.executable}</string>
    <string>{HERE / 'run.py'}</string>
    <string>--data-dir</string>
    <string>{data_dir}</string>
  </array>
  <key>WorkingDirectory</key><string>{HERE}</string>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
</dict>
</plist>
"""


def install(data_dir: Path, dry: bool) -> None:
    system = platform.system()
    if "com.termux" in os.environ.get("PREFIX", ""):
        sys.exit("On a Termux phone use start.sh with Termux:Boot (~/.termux/boot/start-dyson.sh) instead.")
    print(f"Installing autostart for {system}{' (dry run)' if dry else ''}:")
    if system == "Linux":
        unit = Path.home() / ".config/systemd/user" / f"{NAME}.service"
        write_file(unit, systemd_unit(data_dir), dry)
        run_cmd(["systemctl", "--user", "daemon-reload"], dry)
        run_cmd(["systemctl", "--user", "enable", "--now", f"{NAME}.service"], dry)
        print("\nTo start it at boot even before anyone logs in, run once:\n"
              f"  sudo loginctl enable-linger {os.environ.get('USER', '$USER')}\n"
              f"Status: systemctl --user status {NAME}   Logs: {data_dir / 'logs'}")
    elif system == "Windows":
        pythonw = Path(sys.executable).with_name("pythonw.exe")      # no console window
        exe = pythonw if pythonw.exists() else Path(sys.executable)
        action = f'"{exe}" "{HERE / "run.py"}" --data-dir "{data_dir}"'
        run_cmd(["schtasks", "/Create", "/TN", NAME, "/TR", action, "/SC", "ONLOGON", "/RL", "LIMITED", "/F"], dry)
        if not dry:
            run_cmd(["schtasks", "/Run", "/TN", NAME], dry)
        print("\nIt starts when you log in to Windows — set the laptop to log in automatically and never sleep.")
    elif system == "Darwin":
        plist = Path.home() / "Library/LaunchAgents" / f"{LAUNCHD_LABEL}.plist"
        write_file(plist, launchd_plist(data_dir), dry)
        run_cmd(["launchctl", "load", "-w", str(plist)], dry)
        print("\nIt starts when you log in — set the Mac to log in automatically and never sleep.")
    else:
        sys.exit(f"Don't know how to set up autostart on {system}. Start  python run.py  yourself.")


def uninstall(dry: bool) -> None:
    system = platform.system()
    print(f"Removing autostart for {system}{' (dry run)' if dry else ''}:")
    if system == "Linux":
        unit = Path.home() / ".config/systemd/user" / f"{NAME}.service"
        run_cmd(["systemctl", "--user", "disable", "--now", f"{NAME}.service"], dry)
        print(f"  remove {unit}")
        if not dry:
            unit.unlink(missing_ok=True)
            run_cmd(["systemctl", "--user", "daemon-reload"], dry)
    elif system == "Windows":
        run_cmd(["schtasks", "/Delete", "/TN", NAME, "/F"], dry)
    elif system == "Darwin":
        plist = Path.home() / "Library/LaunchAgents" / f"{LAUNCHD_LABEL}.plist"
        run_cmd(["launchctl", "unload", "-w", str(plist)], dry)
        print(f"  remove {plist}")
        if not dry:
            plist.unlink(missing_ok=True)


def main() -> None:
    ap = argparse.ArgumentParser(description="Dyson Extended collector")
    ap.add_argument("--data-dir", type=Path, default=Path.home() / "DysonData", help="where env.csv goes")
    g = ap.add_mutually_exclusive_group()
    g.add_argument("--install", action="store_true", help="start automatically at boot / login")
    g.add_argument("--uninstall", action="store_true", help="remove the autostart")
    ap.add_argument("--dry-run", action="store_true", help="with --install / --uninstall: only show the steps")
    a = ap.parse_args()
    data_dir = a.data_dir.expanduser().resolve()
    if a.install:
        install(data_dir, a.dry_run)
    elif a.uninstall:
        uninstall(a.dry_run)
    else:
        supervise(data_dir)


if __name__ == "__main__":
    main()
