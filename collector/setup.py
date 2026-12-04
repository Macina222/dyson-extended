#!/usr/bin/env python3
"""One-time collector setup: log in to your Dyson account, pick the purifier, save its local
MQTT credentials to ~/.dyson_local.json and check that the purifier answers on the local network.

The Dyson account (e-mail, password, the code Dyson e-mails you) is used only here and is never
saved: afterwards logger.py talks to the purifier locally with the saved credentials.

    python setup.py          full setup (first time, or a new purifier)
    python setup.py --ip     only change the purifier's IP address (e.g. after a router change)
    python setup.py --check  only test the saved settings against the purifier
    python setup.py --notify set up push notifications (ntfy) — also offered at the end of the setup
    python setup.py --report collect what is needed to support a new purifier model and open the GitHub form

Then start the collector: ./start.sh on a Termux phone, python run.py elsewhere.

Needs: pip install libdyson-rest paho-mqtt
"""
import argparse
import getpass
import ipaddress
import json
import os
import secrets
import string
import urllib.parse
import urllib.request
import sys
import threading
import time
from datetime import datetime, timezone

HOME = os.path.expanduser("~")
CFG = os.path.join(HOME, ".dyson_local.json")   # same file logger.py reads
NOTIFY_CFG = os.path.join(HOME, "notify_config.json")   # read by notify.py (the dashboard can push it too)
NTFY_SERVER = "https://ntfy.sh"
MQTT_PORT = 1883
CHECK_TIMEOUT_S = 15
# Not the logger's client: two MQTT clients with one ID keep kicking each other off the purifier.
CHECK_CLIENT_ID = "noxo-airlog-setup"
# Purifiers the app understands, by MQTT product type (the topic root). Keep in sync with
# SUPPORTED_PURIFIERS in android/.../data/Onboarding.kt and docs/collector-setup.md.
SUPPORTED = {"358K": "Purifier Humidify+Cool Formaldehyde (PH04)"}
REPORT_FILE = os.path.join(HOME, "dyson_report.json")
REPORT_LISTEN_S = 20
ISSUE_URL = "https://github.com/Macina222/noxo-airlog/issues/new"
MAX_URL = 7500   # GitHub refuses much longer prefilled links; past it the report is pasted by hand


def ask(prompt, default=None, validate=None):
    """Asks until [validate] (returns an error text or None) accepts the answer."""
    while True:
        suffix = f" [{default}]" if default else ""
        answer = input(f"{prompt}{suffix}: ").strip() or (default or "")
        error = validate(answer) if validate else (None if answer else "Please type an answer.")
        if not error:
            return answer
        print(f"  {error}")


def valid_country(v):
    return None if len(v) == 2 and v.isalpha() else "Two letters, e.g. PL, DE, GB, US."


def valid_ip(v):
    try:
        ipaddress.ip_address(v)
        return None
    except ValueError:
        return "That is not an IP address (example: 192.168.1.50)."


def parse_latlon(v):
    """'52.23, 21.01' → (52.23, 21.01); None if it isn't a valid latitude/longitude pair."""
    try:
        lat, lon = (float(x) for x in v.replace(",", " ").split())
    except ValueError:
        return None
    return (lat, lon) if -90 <= lat <= 90 and -180 <= lon <= 180 else None


def local_password(raw):
    """The decrypted local credentials may be JSON; the broker password is one of its fields."""
    if raw.strip().startswith("{"):
        j = json.loads(raw)
        return j.get("apPasswordHash") or j.get("password") or raw
    return raw


def save(cfg):
    tmp = CFG + ".tmp"
    with open(tmp, "w") as f:
        json.dump(cfg, f)
    os.chmod(tmp, 0o600)
    os.replace(tmp, CFG)


def load():
    try:
        with open(CFG) as f:
            return json.load(f)
    except (OSError, ValueError):
        return None


def login_and_pick():
    """Dyson cloud login (e-mail code) → the chosen purifier's serial, topic root and local password."""
    try:
        from libdyson_rest import DysonClient
        from libdyson_rest.exceptions import DysonAPIError, DysonAuthError
    except ImportError:
        sys.exit("libdyson-rest is missing. Install it first:  pip install libdyson-rest paho-mqtt")

    country = ask("Country of your Dyson account (2 letters, e.g. PL, DE, GB)", validate=valid_country).upper()
    email = ask("Dyson account e-mail")
    password = getpass.getpass("Password (not shown while typing): ")
    client = DysonClient(email=email, password=password, country=country, culture="en-GB")
    try:
        try:
            client.authenticate()   # asks Dyson to e-mail a one-time code
            print("→ Dyson sent a code to your e-mail.")
            for attempt in range(3):
                code = ask("Code from the e-mail")
                try:
                    client.complete_authentication(code)
                    break
                except DysonAuthError:
                    if attempt == 2:
                        raise
                    print("  That code didn't work — check it and try again.")
        except DysonAuthError as e:
            sys.exit(f"Login failed: {e}. Check the e-mail, password and country, then run setup.py again.")
        except DysonAPIError as e:
            sys.exit(f"Couldn't reach Dyson's servers: {e}")

        purifiers = [d for d in client.get_devices() if d.category.value == "ec"]
        if not purifiers:
            sys.exit("No purifier found on this Dyson account.")
        print("Purifiers on this account:")
        for i, d in enumerate(purifiers, 1):
            print(f"  {i}) {d.name} · {d.model or d.type} · serial {d.serial_number}")
        choice = ask("Choose", default="1",
                     validate=lambda v: None if v.isdigit() and 1 <= int(v) <= len(purifiers)
                     else f"A number from 1 to {len(purifiers)}.")
        dev = purifiers[int(choice) - 1]
        mqtt_cfg = dev.connected_configuration.mqtt if dev.connected_configuration else None
        if mqtt_cfg is None:
            sys.exit("This purifier has no local connection details (is it set up in the MyDyson app?).")
        try:
            raw = client.decrypt_local_credentials(mqtt_cfg.local_broker_credentials, dev.serial_number)
        except TypeError:   # older libdyson-rest takes only the credentials
            raw = client.decrypt_local_credentials(mqtt_cfg.local_broker_credentials)
        return {"serial": dev.serial_number, "root": mqtt_cfg.mqtt_root_topic_level, "pw": local_password(raw),
                "model": str(dev.model or dev.name or "")}
    finally:
        client.close()


def check(cfg):
    """Connects to the purifier with the saved credentials and waits for one status message."""
    try:
        import paho.mqtt.client as mqtt
    except ImportError:
        sys.exit("paho-mqtt is missing. Install it first:  pip install paho-mqtt")
    got = threading.Event()
    result = {"rc": None}
    topic = f"{cfg['root']}/{cfg['serial']}"

    def on_connect(cl, ud, flags, rc, props=None):
        result["rc"] = rc
        if rc == 0:
            cl.subscribe(f"{topic}/status/current")
            cl.publish(f"{topic}/command", json.dumps({
                "msg": "REQUEST-CURRENT-STATE",
                "time": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            }))

    def on_message(cl, ud, msg):
        got.set()

    cl = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=CHECK_CLIENT_ID, protocol=mqtt.MQTTv311)
    cl.username_pw_set(cfg["serial"], cfg["pw"])
    cl.on_connect = on_connect
    cl.on_message = on_message
    print(f"→ Testing local connection to {cfg['host']}…")
    try:
        cl.connect(cfg["host"], MQTT_PORT, keepalive=30)
    except OSError as e:
        print(f"  Can't reach {cfg['host']}:{MQTT_PORT} ({e}).")
        print("  Is the purifier on, on the same network, and is this its IP? (python setup.py --ip)")
        return False
    cl.loop_start()
    ok = got.wait(CHECK_TIMEOUT_S)
    cl.loop_stop()
    cl.disconnect()
    if ok:
        print("  OK — the purifier answers.")
    elif result["rc"] not in (None, 0):
        print(f"  The purifier refused the login ({result['rc']}). Run python setup.py again.")
    else:
        print("  No answer from the purifier. Check the IP address (python setup.py --ip).")
    return ok


def redact(obj, secrets_):
    """Replaces every occurrence of the given strings (serial, IP) in a JSON-like value."""
    if isinstance(obj, dict):
        return {k: redact(v, secrets_) for k, v in obj.items()}
    if isinstance(obj, list):
        return [redact(v, secrets_) for v in obj]
    if isinstance(obj, str):
        for s in secrets_:
            if s:
                obj = obj.replace(s, "<hidden>")
    return obj


def build_report(cfg, messages):
    """What a new model needs: product type, model name and one payload of each message type, without
    the serial number or IP (the local password is never part of it)."""
    report = {"product_type": cfg.get("root"), "model": cfg.get("model", ""),
              "supported": cfg.get("root") in SUPPORTED, "messages": messages}
    return redact(report, [cfg.get("serial"), cfg.get("host")])


def report_url(report):
    """GitHub form link prefilled with the product type, and with the whole report while it fits."""
    params = {"template": "new_purifier.yml", "title": f"New purifier: {report['model'] or report['product_type']}",
              "product_type": report["product_type"] or "", "model": report["model"]}
    full = ISSUE_URL + "?" + urllib.parse.urlencode({**params, "report": json.dumps(report, separators=(",", ":"))})
    return (full, True) if len(full) <= MAX_URL else (ISSUE_URL + "?" + urllib.parse.urlencode(params), False)


def collect_messages(cfg):
    """Listens to the purifier for REPORT_LISTEN_S seconds; keeps the last payload of each message type."""
    import paho.mqtt.client as mqtt
    topic = f"{cfg['root']}/{cfg['serial']}"
    messages = {}

    def on_connect(cl, ud, flags, rc, props=None):
        if rc != 0:
            return
        # The broker rejects wildcard subscriptions, so the topics are listed one by one.
        cl.subscribe([(f"{topic}/status/current", 0), (f"{topic}/status/faults", 0)])
        for m in ("REQUEST-CURRENT-STATE", "REQUEST-PRODUCT-ENVIRONMENT-CURRENT-SENSOR-DATA", "REQUEST-CURRENT-FAULTS"):
            cl.publish(f"{topic}/command", json.dumps({
                "msg": m, "time": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")}))

    def on_message(cl, ud, msg):
        try:
            j = json.loads(msg.payload)
        except ValueError:
            return
        if isinstance(j, dict) and j.get("msg"):
            messages[j["msg"]] = j

    cl = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=CHECK_CLIENT_ID, protocol=mqtt.MQTTv311)
    cl.username_pw_set(cfg["serial"], cfg["pw"])
    cl.on_connect = on_connect
    cl.on_message = on_message
    print(f"→ Listening to the purifier for {REPORT_LISTEN_S} s…")
    try:
        cl.connect(cfg["host"], MQTT_PORT, keepalive=30)
    except OSError as e:
        print(f"  Can't reach {cfg['host']}:{MQTT_PORT} ({e}). Check the IP:  python setup.py --ip")
        return {}
    cl.loop_start()
    time.sleep(REPORT_LISTEN_S)
    cl.loop_stop()
    cl.disconnect()
    return messages


def make_report(cfg):
    """Builds the report, saves it to REPORT_FILE, prints it and the link to send it."""
    messages = collect_messages(cfg)
    if not messages:
        print("  The purifier sent nothing. Check it is on and run  python setup.py --report  again.")
        return False
    report = build_report(cfg, messages)
    with open(REPORT_FILE, "w") as f:
        json.dump(report, f, indent=1)
    print(f"Saved {REPORT_FILE} — this is everything it contains (no serial number, IP or password):\n")
    print(json.dumps(report, indent=1))
    url, complete = report_url(report)
    print("\nTo send it, open this link (a free GitHub account is needed) and press Create:")
    print(f"    {url}")
    if not complete:
        print(f"The report is too long for the link: copy the text above (or the file {REPORT_FILE}) "
              "into the \"Report\" field.")
    print("Thank you! It's what lets the app learn your purifier.")
    return True


def setup_notifications():
    """Picks (or keeps) a private ntfy topic, saves it for notify.py and sends a test notification."""
    try:
        with open(NOTIFY_CFG) as f:
            cfg = json.load(f)
    except (OSError, ValueError):
        cfg = {}
    topic = cfg.get("topic")
    if topic and ask(f"Notifications already go to topic '{topic}'. Keep it? (y/n)", default="y").lower() == "y":
        pass
    else:
        # Random, so nobody can guess it: on ntfy.sh anyone who knows a topic can read it.
        topic = "noxo-airlog-" + "".join(secrets.choice(string.ascii_lowercase + string.digits) for _ in range(10))
    cfg["topic"] = topic
    cfg.setdefault("server", NTFY_SERVER)
    # Storm, gust, rain, smog and "good time to air" alerts need the home's forecast.
    where = f"{cfg['lat']}, {cfg['lon']}" if cfg.get("lat") is not None else None
    print("\nWeather alerts need your home's location: latitude, longitude (e.g. 52.23, 21.01 —")
    print("in Google Maps, long-press your home and copy the numbers). Enter = skip.")
    answer = ask("Home location", default=where,
                 validate=lambda v: None if not v or parse_latlon(v) else "Two numbers, e.g. 52.23, 21.01.")
    if answer:
        cfg["lat"], cfg["lon"] = (round(x, 2) for x in parse_latlon(answer))  # ~1 km is plenty for a forecast
    tmp = NOTIFY_CFG + ".tmp"
    with open(tmp, "w") as f:
        json.dump(cfg, f, indent=1)
    os.chmod(tmp, 0o600)
    os.replace(tmp, NOTIFY_CFG)
    print(f"Saved {NOTIFY_CFG}.")
    print("\nOn your phone: install the ntfy app (F-Droid or Google Play), tap +, and subscribe to")
    print(f"    {topic}")
    print(f"(server {cfg['server']}). You'll get: water tank empty, pollution episodes, good times to air the flat.")
    body = json.dumps({"topic": topic, "title": "Noxo AirLog", "priority": 3,
                       "message": "Notifications work! This is a test from your collector."}).encode()
    req = urllib.request.Request(cfg["server"].rstrip("/"), data=body,
                                 headers={"Content-Type": "application/json"}, method="POST")
    try:
        urllib.request.urlopen(req, timeout=15).read()
        print("→ Test notification sent — it shows up once you've subscribed.")
    except OSError as e:
        print(f"  Couldn't send the test notification ({e}). Check the internet connection and run  python setup.py --notify")


def main():
    p = argparse.ArgumentParser(description="Noxo AirLog collector setup")
    g = p.add_mutually_exclusive_group()
    g.add_argument("--ip", action="store_true", help="only change the purifier's IP address")
    g.add_argument("--check", action="store_true", help="only test the saved settings")
    g.add_argument("--notify", action="store_true", help="set up push notifications (ntfy)")
    g.add_argument("--report", action="store_true", help="send what's needed to support a new purifier model")
    args = p.parse_args()

    print("Noxo AirLog — collector setup\n")
    if args.notify:
        setup_notifications()
        sys.exit(0)
    saved = load()
    if args.report:
        if not saved:
            sys.exit(f"No saved settings ({CFG}). Run  python setup.py  first: it logs in once and finds the purifier.")
        sys.exit(0 if make_report(saved) else 1)
    if args.check or args.ip:
        if not saved:
            sys.exit(f"No saved settings ({CFG}). Run  python setup.py  first.")
        if args.ip:
            saved["host"] = ask("Purifier's IP address", default=saved.get("host"), validate=valid_ip)
            save(saved)
            print(f"Saved {CFG}.")
        sys.exit(0 if check(saved) else 1)

    if saved and ask(f"Settings already exist for purifier {saved.get('serial')}. Replace them? (y/n)",
                     default="n").lower() != "y":
        sys.exit("Nothing changed. To change only the IP address:  python setup.py --ip")

    cfg = login_and_pick()
    print("Tip: reserve this address for the purifier in your router, so it never changes.")
    cfg = {"host": ask("Purifier's IP address", validate=valid_ip), **cfg}
    save(cfg)
    print(f"Saved {CFG}.")
    ok = check(cfg)
    if ok and cfg["root"] not in SUPPORTED:
        print(f"\nYour purifier ({cfg.get('model') or cfg['root']}, type {cfg['root']}) isn't supported by the app yet.")
        print("A short report (no serial number, IP or password) lets me add it.")
        if ask("Make the report now? (y/n)", default="y").lower() == "y":
            make_report(cfg)
        print("You can still start the collector, but the app may show wrong or missing values until it's supported.")
    if ask("\nSet up push notifications on your phone now? (y/n)", default="y").lower() == "y":
        setup_notifications()
    start = ("./start.sh" if "com.termux" in os.environ.get("PREFIX", "")
             else "python run.py   (or  python run.py --install  to start it automatically)")
    print(f"\nDone. Start (or restart) the collector:  {start}" if ok else
          "\nSettings are saved, but the purifier didn't answer yet — fix the address and run  python setup.py --check")
    time.sleep(0.1)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit("\nCancelled.")
