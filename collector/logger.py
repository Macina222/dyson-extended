import csv, json, os, signal, sys, time
from datetime import datetime, timezone
import paho.mqtt.client as mqtt

HOME = os.path.expanduser("~")
CFG = os.path.join(HOME, ".dyson_local.json")
# Where env.csv goes: $DYSON_DATA_DIR if set (run.py --data-dir), else the Android shared folder on a
# Termux phone (Syncthing copies it to the PC), else ~/DysonData (Raspberry Pi, laptop). Keep in sync
# with CANDIDATES in api.py.
LEGACY_TERMUX_DIR = os.path.join(HOME, "storage/shared/DysonData")
OUT_DIR = (os.environ.get("DYSON_DATA_DIR")
           or (LEGACY_TERMUX_DIR if os.path.isdir(os.path.join(HOME, "storage/shared")) else None)
           or os.path.join(HOME, "DysonData"))
OUT = os.path.join(OUT_DIR, "env.csv")
INTERVAL = 60  # seconds between readings

def now():
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

def load_cfg():
    # Written by setup.py (Dyson account login → the purifier's local MQTT credentials).
    if not os.path.exists(CFG):
        sys.exit(f"No purifier settings ({CFG}). Run  python setup.py  first.")
    return json.load(open(CFG))

cfg = load_cfg()
serial, root = cfg["serial"], cfg["root"]
os.makedirs(OUT_DIR, exist_ok=True)

STATE_KEYS = ("fpwr", "fnsp", "auto", "hume", "humt", "hflr", "haut", "rect", "msta", "wacd", "cltr", "nmod",
              # deep clean: water-hardness cycle length, minutes left, stage
              "wath", "cdrr", "clcr",
              # airflow direction (ON = front/cooling, OFF = back/diffuse) and oscillation
              # (oson on/off, osal/osau sweep angles, ancp preset: 0045/0090/0180/0350/CUST/BRZE, oscs state)
              "fdir", "oson", "osal", "osau", "ancp", "oscs",
              # active device warnings/errors from CURRENT-FAULTS, e.g. "tnke=FAIL" (";"-joined, "" = all OK)
              "faults")
STATE_DUMP = os.path.join(HOME, "dyson_state.json")  # full latest product-state, for discovering keys
FAULTS_DUMP = os.path.join(HOME, "dyson_faults.json")  # latest CURRENT-FAULTS payload (tank, filter… warnings)
MSG_TYPES = os.path.join(HOME, "dyson_msgtypes.json")  # every MQTT message type seen, with last-seen time
OK_FAULT = {"OK", "NONE", "OFF", "", "INV"}
seen_msgs = {}


def dump(path, data):
    try:
        with open(path, "w") as f:
            json.dump(data, f, indent=1, sort_keys=True)
    except OSError:
        pass


def update_faults(j):
    """Flatten product/module errors+warnings into state['faults'] = 'key=VALUE;…' (non-OK only)."""
    flat = {}
    for section, vals in j.items():
        if isinstance(vals, dict) and ("error" in section or "warning" in section or "fault" in section):
            flat.update({k: str(v) for k, v in vals.items()})
    if not flat:
        return
    state["faults"] = ";".join(f"{k}={v}" for k, v in sorted(flat.items()) if v.upper() not in OK_FAULT)
    dump(FAULTS_DUMP, {"time": now(), "raw": j})
COLS = ["timestamp_utc", "temp_c", "humidity_pct", "pm25", "pm10",
        "pm25_raw", "pm10_raw", "voc", "nox", "hcho", "hcho_raw"] + list(STATE_KEYS)
state = {}
last_ts = None

def migrate_csv_header():
    if not os.path.exists(OUT):
        return
    # Check only the header: loading the whole file (~1 KB of memory per row) at every start would
    # need ~600 MB after a year.
    with open(OUT, "r", newline="") as f:
        old_header = next(csv.reader(f), None)
    if not old_header or old_header == COLS:
        return
    tmp = OUT + ".tmp"
    with open(OUT, "r", newline="") as src, open(tmp, "w", newline="") as f:
        rows = csv.reader(src)
        next(rows)
        w = csv.writer(f)
        w.writerow(COLS)
        for r in rows:
            mapping = dict(zip(old_header, r))
            w.writerow([mapping.get(c, "") for c in COLS])
    os.replace(tmp, OUT)
    print(now(), f"migrated CSV header ({len(old_header)} -> {len(COLS)} columns)", flush=True)

migrate_csv_header()

def num(v):
    try:
        return int(v)
    except (TypeError, ValueError):
        return ""

def write_row(ts, d):
    global last_ts
    if ts == last_ts:
        return
    last_ts = ts
    t = num(d.get("tact"))
    row = [ts, round(t / 10 - 273.15, 2) if t != "" else "",
           num(d.get("hact")), num(d.get("pm25")), num(d.get("pm10")),
           num(d.get("p25r")), num(d.get("p10r")), num(d.get("va10")),
           num(d.get("noxl")), num(d.get("hcho")), num(d.get("hchr"))]
    row += [state.get(k, "") for k in STATE_KEYS]
    new = not os.path.exists(OUT)
    with open(OUT, "a", newline="") as f:
        w = csv.writer(f)
        if new:
            w.writerow(COLS)
        w.writerow(row)
    print(ts, "saved", flush=True)

def on_connect(cl, ud, flags, rc, props=None):
    print(now(), "connected:", rc, flush=True)
    # The purifier's broker rejects wildcard subscriptions, so list topics explicitly.
    cl.subscribe([(f"{root}/{serial}/status/current", 0), (f"{root}/{serial}/status/faults", 0)])
    cl.publish(f"{root}/{serial}/command",
               json.dumps({"msg": "REQUEST-CURRENT-STATE", "time": now()}))
    cl.publish(f"{root}/{serial}/command",
               json.dumps({"msg": "REQUEST-CURRENT-FAULTS", "time": now()}))

def on_disconnect(cl, ud, flags, rc, props=None):
    print(now(), "disconnected:", rc, flush=True)

def on_message(cl, ud, msg):
    try:
        j = json.loads(msg.payload)
    except ValueError:
        return
    # A message without "msg" would put a None key in seen_msgs; json.dump(sort_keys) then raises,
    # and paho ends its network thread while this process stays alive, so nothing restarts it.
    if not isinstance(j, dict) or not j.get("msg"):
        return
    m = j["msg"]
    if m not in seen_msgs:
        print(now(), "new message type:", m, "on", msg.topic.split("/")[-1], flush=True)
    seen_msgs[m] = {"topic": msg.topic.split("/", 2)[-1], "at": now()}
    dump(MSG_TYPES, seen_msgs)
    if "FAULT" in m:
        update_faults(j)
    if m == "CURRENT-STATE":
        state.update(j.get("product-state", {}))
        try:
            with open(STATE_DUMP, "w") as f:
                json.dump(state, f, indent=1, sort_keys=True)
        except OSError:
            pass
    elif m == "STATE-CHANGE":
        for k, v in j.get("product-state", {}).items():
            state[k] = v[-1] if isinstance(v, list) else v
    elif m == "ENVIRONMENTAL-CURRENT-SENSOR-DATA":
        write_row(str(j.get("time", ""))[:19] + "Z", j.get("data", {}))

cl = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, protocol=mqtt.MQTTv311)
cl.username_pw_set(serial, cfg["pw"])
cl.on_connect, cl.on_disconnect, cl.on_message = on_connect, on_disconnect, on_message
cl.reconnect_delay_set(min_delay=10, max_delay=120)

stop = False
def handle(*a):
    global stop
    stop = True
signal.signal(signal.SIGTERM, handle)
signal.signal(signal.SIGINT, handle)

cl.connect_async(cfg["host"], 1883, 60)
cl.loop_start()
while not stop:
    if cl.is_connected():
        cl.publish(f"{root}/{serial}/command", json.dumps(
            {"msg": "REQUEST-PRODUCT-ENVIRONMENT-CURRENT-SENSOR-DATA", "time": now()}))
        cl.publish(f"{root}/{serial}/command", json.dumps(
            {"msg": "REQUEST-CURRENT-FAULTS", "time": now()}))
    for _ in range(INTERVAL):
        if stop:
            break
        time.sleep(1)
cl.disconnect()
cl.loop_stop()