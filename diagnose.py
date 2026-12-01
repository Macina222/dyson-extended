#!/usr/bin/env python3
"""End-to-end health diagnostic for the Dyson PH2 + Termux + Tailscale + PC pipeline."""

import argparse
import json
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

PEER_HOST = "xperia-5-iii"
API_PORT = 8000
SSH_PORT = 8022
STREAMLIT_PORT = 8501
LOCAL_CSV = Path.home() / "Dyson" / "env.csv"

# ANSI colors (disabled automatically when piped or with --json)
USE_COLOR = sys.stdout.isatty()
C_RESET = "\033[0m" if USE_COLOR else ""
C_BOLD = "\033[1m" if USE_COLOR else ""
C_DIM = "\033[2m" if USE_COLOR else ""
C_GREEN = "\033[32m" if USE_COLOR else ""
C_YELLOW = "\033[33m" if USE_COLOR else ""
C_RED = "\033[31m" if USE_COLOR else ""
C_CYAN = "\033[36m" if USE_COLOR else ""

BADGES = {
    "OK": f"{C_GREEN}[ OK ]{C_RESET}",
    "WARN": f"{C_YELLOW}[WARN]{C_RESET}",
    "FAIL": f"{C_RED}[FAIL]{C_RESET}",
    "SKIP": f"{C_DIM}[SKIP]{C_RESET}",
}


def run_cmd(cmd: list[str], timeout: float = 6.0) -> tuple[int, str, str]:
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        return proc.returncode, proc.stdout.strip(), proc.stderr.strip()
    except FileNotFoundError:
        return 127, "", f"Command not found: {cmd[0]}"
    except subprocess.TimeoutExpired:
        return 124, "", f"Timed out after {timeout:.0f}s"


def port_open(host: str, port: int, timeout: float = 2.0) -> bool:
    try:
        with socket.create_connection((host, port), timeout=timeout):
            return True
    except OSError:
        return False


def check_tailscale(peer_name: str) -> tuple[dict, str | None]:
    rc, out, err = run_cmd(["tailscale", "status", "--json"], timeout=5.0)
    if rc != 0:
        return {
            "name": "Tailscale Daemon",
            "status": "FAIL",
            "detail": err or "tailscaled not running (run: sudo systemctl start tailscaled)",
            "fix": "sudo systemctl enable --now tailscaled && sudo tailscale up",
        }, None

    try:
        data = json.loads(out)
    except json.JSONDecodeError:
        return {
            "name": "Tailscale Daemon",
            "status": "FAIL",
            "detail": "Invalid JSON from tailscale status",
            "fix": "Check `tailscale status` manually.",
        }, None

    backend = data.get("BackendState", "Unknown")
    if backend != "Running":
        return {
            "name": "Tailscale Daemon",
            "status": "FAIL",
            "detail": f"BackendState is '{backend}'",
            "fix": "sudo tailscale up",
        }, None

    peers = data.get("Peer") or {}
    target = None
    for p in peers.values():
        h = (p.get("HostName") or "").lower()
        dns = (p.get("DNSName") or "").lower()
        if h == peer_name.lower() or dns.startswith(f"{peer_name.lower()}."):
            target = p
            break

    if not target:
        return {
            "name": "Tailscale Peer",
            "status": "FAIL",
            "detail": f"Peer '{peer_name}' not found in tailnet",
            "fix": "Verify Tailscale is signed into the same account on the Xperia 5 III.",
        }, None

    ips = [ip for ip in (target.get("TailscaleIPs") or []) if "." in ip]
    peer_ip = ips[0] if ips else peer_name
    online = bool(target.get("Online"))
    cur_addr = target.get("CurAddr") or ""
    relay = target.get("Relay") or ""
    link_type = f"direct ({cur_addr})" if cur_addr else (f"DERP relay ({relay})" if relay else "idle")

    if not online:
        last_seen = target.get("LastSeen", "unknown")
        return {
            "name": "Tailscale Peer",
            "status": "FAIL",
            "detail": f"{peer_name} ({peer_ip}) is OFFLINE (last seen: {last_seen})",
            "fix": "Wake the Xperia 5 III and check Tailscale VPN toggle & battery restrictions.",
        }, peer_ip

    return {
        "name": "Tailscale Peer",
        "status": "OK",
        "detail": f"{peer_name} ({peer_ip}) online · {link_type}",
        "fix": None,
    }, peer_ip


def check_tailscale_ping(target: str) -> dict:
    t0 = time.monotonic()
    rc, out, err = run_cmd(["tailscale", "ping", "--c", "2", "--timeout", "4s", target], timeout=6.0)
    ms = int((time.monotonic() - t0) * 1000)
    if rc != 0:
        return {
            "name": "Tailscale Ping",
            "status": "FAIL",
            "detail": err or out or "No pong received",
            "fix": "Check Wi-Fi/5G connectivity on the Xperia 5 III.",
        }
    lines = [ln.strip() for ln in out.splitlines() if "pong from" in ln]
    summary = lines[-1] if lines else f"reachable in {ms} ms"
    return {
        "name": "Tailscale Ping",
        "status": "OK",
        "detail": summary,
        "fix": None,
    }


def check_collector_api(host: str, port: int) -> tuple[dict, dict | None]:
    url = f"http://{host}:{port}/api/now"
    t0 = time.monotonic()
    try:
        req = urllib.request.Request(url, headers={"Accept": "application/json"})
        with urllib.request.urlopen(req, timeout=5.0) as resp:
            raw = resp.read().decode("utf-8")
        ms = int((time.monotonic() - t0) * 1000)
    except urllib.error.URLError as e:
        return {
            "name": "Collector API (:8000)",
            "status": "FAIL",
            "detail": f"Unreachable ({e.reason})",
            "fix": "In Termux on Xperia 5 III run: ~/start.sh",
        }, None
    except Exception as e:
        return {
            "name": "Collector API (:8000)",
            "status": "FAIL",
            "detail": str(e),
            "fix": "Inspect ~/api.log in Termux on Xperia 5 III.",
        }, None

    try:
        payload = json.loads(raw)
    except json.JSONDecodeError:
        return {
            "name": "Collector API (:8000)",
            "status": "FAIL",
            "detail": "Returned non-JSON response",
            "fix": "Inspect ~/api.log in Termux.",
        }, None

    if "error" in payload:
        return {
            "name": "Collector API (:8000)",
            "status": "FAIL",
            "detail": f"API error: {payload['error']}",
            "fix": "Verify ~/env.csv symlink points to /sdcard/DysonData/env.csv in Termux.",
        }, None

    age_sec = int(payload.get("age_seconds", 99999))
    aqi_tier = (payload.get("aqi") or {}).get("tier", "?")
    dom = (payload.get("aqi") or {}).get("dominant_label", "?")
    st_info = payload.get("state") or {}
    tank_ok = st_info.get("water_tank_ok")
    flt_pct = st_info.get("filter_life_pct")
    cltr_h = st_info.get("deep_clean_hours_left")

    alerts = []
    if tank_ok is False:
        alerts.append(f"WATER TANK ALERT ({st_info.get('water_alert_code')})")
    if isinstance(flt_pct, (int, float)) and flt_pct <= 15:
        alerts.append(f"Filter low ({flt_pct:.0f}%)")
    if isinstance(cltr_h, (int, float)) and cltr_h <= 24:
        alerts.append(f"Deep clean due soon ({cltr_h:.0f}h)")

    alert_str = f" · {' | '.join(alerts)}" if alerts else ""
    detail = f"HTTP 200 ({ms} ms) · last sample {age_sec}s ago · AQI {aqi_tier} ({dom}){alert_str}"

    if age_sec > 300:
        return {
            "name": "Collector API & MQTT",
            "status": "FAIL",
            "detail": f"API up, but data is STALE ({age_sec // 60} min old) — logger.py or Dyson MQTT stopped",
            "fix": "Check Termux `logger.py` process and confirm Xperia 5 III is on home Wi-Fi (192.168.x.x).",
        }, payload

    if age_sec > 120 or alerts:
        return {
            "name": "Collector API & MQTT",
            "status": "WARN",
            "detail": detail,
            "fix": "Check Dyson water tank / filter or verify 1-minute logger interval." if alerts else None,
        }, payload

    return {
        "name": "Collector API & MQTT",
        "status": "OK",
        "detail": detail,
        "fix": None,
    }, payload


def check_collector_power(api_payload: dict | None) -> dict:
    """Collector phone battery/charger state, as reported by api.py (Termux:API)."""
    name = "Collector Battery"
    if api_payload is None:
        return {"name": name, "status": "SKIP", "detail": "Skipped (collector API unreachable)", "fix": None}
    bat = api_payload.get("collector")
    if bat is None:
        return {
            "name": name,
            "status": "WARN",
            "detail": "Collector API does not report battery yet",
            "fix": "Deploy the new api.py: ./deploy.sh",
        }
    if bat.get("error"):
        return {
            "name": name,
            "status": "WARN",
            "detail": bat["error"],
            "fix": "Install the Termux:API app (same store as Termux) and run `pkg install termux-api` in Termux.",
        }
    pct = bat.get("battery_pct")
    plugged = bool(bat.get("plugged"))
    temp = bat.get("temperature_c")
    temp_s = f" · {temp:.0f} °C" if isinstance(temp, (int, float)) else ""
    if plugged:
        detail = f"{pct}% · charging via {bat.get('plugged_raw', '?')} ({str(bat.get('status', '')).lower()}){temp_s}"
    else:
        detail = f"{pct}% · UNPLUGGED ({str(bat.get('status', '')).lower()}){temp_s}"

    if isinstance(temp, (int, float)) and temp >= 45:
        return {"name": name, "status": "WARN", "detail": detail + " — running hot", "fix": "Move the phone somewhere cooler / out of direct sun."}
    if not isinstance(pct, (int, float)):
        return {"name": name, "status": "WARN", "detail": detail, "fix": None}
    if not plugged and pct < 20:
        return {"name": name, "status": "FAIL", "detail": detail + " — collector will die soon", "fix": "Plug the collector phone into its charger now."}
    if not plugged:
        return {"name": name, "status": "WARN", "detail": detail, "fix": "Plug the collector phone into its charger."}
    if pct < 20:
        return {"name": name, "status": "WARN", "detail": detail + " — charging too slowly?", "fix": "Check the cable/charger (use a ≥ 1 A adapter)."}
    return {"name": name, "status": "OK", "detail": detail, "fix": None}


def check_termux_ssh(host: str, port: int, ssh_user: str | None) -> dict:
    if not port_open(host, port, timeout=2.0):
        return {
            "name": "Termux Remote SSH",
            "status": "SKIP",
            "detail": f"Port {port} closed (optional — install openssh & run sshd in Termux to enable)",
            "fix": None,
        }

    user_prefix = f"{ssh_user}@" if ssh_user else ""
    remote_cmd = (
        'echo PROCS=$(timeout 3 pgrep -af "[p]ython.*(logger|api)\\.py" | tr "\\n" ";"); '
        'BAT=$(cat /sys/class/power_supply/battery/capacity 2>/dev/null); '
        '[ -n "$BAT" ] && echo BAT=${BAT}%; true'
    )
    rc, out, err = run_cmd(
        [
            "ssh",
            "-T",
            "-n",
            "-p",
            str(port),
            "-o",
            "BatchMode=yes",
            "-o",
            "ConnectTimeout=6",
            "-o",
            "StrictHostKeyChecking=accept-new",
            f"{user_prefix}{host}",
            remote_cmd,
        ],
        timeout=10.0,
    )
    if rc != 0:
        first_err = err.splitlines()[0] if err else "timeout or auth failed"
        return {
            "name": "Termux Remote SSH",
            "status": "WARN",
            "detail": f"Port {port} open, but SSH check failed ({first_err})",
            "fix": f"Test manually: ssh -p {port} {user_prefix}{host}",
        }

    procs = ""
    bat = ""
    for line in out.splitlines():
        if line.startswith("PROCS="):
            procs = line.split("=", 1)[1].strip("; ")
        elif line.startswith("BAT="):
            bat = line.split("=", 1)[1].strip()

    has_logger = "logger.py" in procs
    has_api = "api.py" in procs
    status = "OK" if (has_logger and has_api) else "WARN"
    l_state = "UP" if has_logger else "DOWN"
    a_state = "UP" if has_api else "DOWN"
    detail = f"logger.py={l_state}, api.py={a_state}"
    if bat:
        detail += f" · {bat}"

    return {
        "name": "Termux Remote SSH",
        "status": status,
        "detail": detail,
        "fix": None if status == "OK" else "Run ~/start.sh in Termux on Xperia 5 III.",
    }


def check_local_sync(csv_path: Path, api_payload: dict | None) -> dict:
    rc, svc_out, _ = run_cmd(["systemctl", "--user", "is-active", "syncthing"], timeout=3.0)
    sync_active = svc_out == "active"

    if not csv_path.exists():
        return {
            "name": "Local Sync (env.csv)",
            "status": "FAIL",
            "detail": f"Missing {csv_path} (syncthing={svc_out or 'inactive'})",
            "fix": "Check Syncthing-Fork on Xperia 5 III and `systemctl --user status syncthing` on PC.",
        }

    mtime = datetime.fromtimestamp(csv_path.stat().st_mtime, tz=timezone.utc)
    file_age_sec = int((datetime.now(timezone.utc) - mtime).total_seconds())
    size_kb = csv_path.stat().st_size / 1024.0

    # Read last CSV row timestamp
    last_csv_ts = None
    try:
        with csv_path.open("rb") as f:
            f.seek(0, 2)
            pos = max(f.tell() - 2048, 0)
            f.seek(pos)
            lines = f.read().decode("utf-8", errors="replace").splitlines()
            if len(lines) >= 1:
                first_col = lines[-1].split(",")[0].strip()
                last_csv_ts = datetime.fromisoformat(first_col.replace("Z", "+00:00"))
    except Exception:
        pass

    lag_note = ""
    if api_payload and last_csv_ts and api_payload.get("timestamp"):
        try:
            api_ts = datetime.fromisoformat(api_payload["timestamp"]).astimezone(timezone.utc)
            lag_sec = int((api_ts - last_csv_ts).total_seconds())
            if lag_sec > 300:
                return {
                    "name": "Local Sync (env.csv)",
                    "status": "WARN",
                    "detail": f"Phone API is live, but local env.csv lags behind by {lag_sec // 60} min (syncthing={svc_out})",
                    "fix": "Open Syncthing-Fork on Xperia 5 III or check `systemctl --user status syncthing`.",
                }
            lag_note = f" · sync lag {max(lag_sec, 0)}s"
        except Exception:
            pass

    if not sync_active or file_age_sec > 600:
        return {
            "name": "Local Sync (env.csv)",
            "status": "WARN",
            "detail": f"syncthing={svc_out or 'inactive'} · env.csv ({size_kb:.0f} KB) updated {file_age_sec // 60}m ago{lag_note}",
            "fix": "systemctl --user restart syncthing",
        }

    return {
        "name": "Local Sync (env.csv)",
        "status": "OK",
        "detail": f"syncthing=active · {size_kb:.0f} KB · updated {file_age_sec}s ago{lag_note}",
        "fix": None,
    }


def check_streamlit(port: int) -> dict:
    up = port_open("127.0.0.1", port, timeout=1.0)
    if up:
        return {
            "name": "PC Streamlit UI (:8501)",
            "status": "OK",
            "detail": f"Listening on http://localhost:{port}",
            "fix": None,
        }
    return {
        "name": "PC Streamlit UI (:8501)",
        "status": "WARN",
        "detail": f"Not running on port {port}",
        "fix": "streamlit run /home/mzych/VSCode/dyson-extended/app.py",
    }


def main():
    parser = argparse.ArgumentParser(description="Diagnose Dyson PH2 monitoring pipeline.")
    parser.add_argument("--peer", default=PEER_HOST, help="Collector Tailscale hostname or IP")
    parser.add_argument("--ssh-user", default="u0_a27", help="Termux SSH username (default: u0_a27)")
    parser.add_argument("--json", action="store_true", help="Output raw JSON report")
    args = parser.parse_args()

    results = []
    ts_res, peer_ip = check_tailscale(args.peer)
    results.append(ts_res)

    target = peer_ip or args.peer
    if ts_res["status"] == "OK":
        results.append(check_tailscale_ping(target))
        api_res, api_payload = check_collector_api(target, API_PORT)
        results.append(api_res)
        results.append(check_collector_power(api_payload))
        results.append(check_termux_ssh(target, SSH_PORT, args.ssh_user))
    else:
        api_payload = None
        results.append({"name": "Tailscale Ping", "status": "SKIP", "detail": "Skipped (Tailscale peer offline)", "fix": None})
        results.append({"name": "Collector API (:8000)", "status": "SKIP", "detail": "Skipped (Tailscale peer offline)", "fix": None})
        results.append({"name": "Collector Battery", "status": "SKIP", "detail": "Skipped (Tailscale peer offline)", "fix": None})
        results.append({"name": "Termux Remote SSH", "status": "SKIP", "detail": "Skipped (Tailscale peer offline)", "fix": None})

    results.append(check_local_sync(LOCAL_CSV, api_payload))
    results.append(check_streamlit(STREAMLIT_PORT))

    if args.json:
        print(json.dumps({"timestamp": datetime.now().isoformat(), "checks": results}, indent=2))
        sys.exit(1 if any(r["status"] == "FAIL" for r in results) else 0)

    print(f"\n{C_BOLD}{C_CYAN}Dyson Pipeline Health Check{C_RESET}  {C_DIM}({datetime.now().strftime('%Y-%m-%d %H:%M:%S')}){C_RESET}")
    print("-" * 72)
    for r in results:
        badge = BADGES[r["status"]]
        print(f"{badge} {C_BOLD}{r['name']:<22}{C_RESET} {r['detail']}")
        if r.get("fix") and r["status"] in ("WARN", "FAIL"):
            print(f"       {C_YELLOW}↳ Fix:{C_RESET} {r['fix']}")
    print("-" * 72)

    fails = [r for r in results if r["status"] == "FAIL"]
    warns = [r for r in results if r["status"] == "WARN"]
    if not fails and not warns:
        print(f"{C_GREEN}{C_BOLD}ALL SYSTEMS HEALTHY{C_RESET} — end-to-end telemetry & sync verified.\n")
        sys.exit(0)
    elif not fails:
        print(f"{C_YELLOW}{C_BOLD}DEGRADED ({len(warns)} warning){C_RESET} — core pipeline works, see notes above.\n")
        sys.exit(0)
    else:
        print(f"{C_RED}{C_BOLD}UNHEALTHY ({len(fails)} failed, {len(warns)} warning){C_RESET}\n")
        sys.exit(1)


if __name__ == "__main__":
    main()