# Setting up the collector

The **collector** is a small always-on device at home. Every minute it reads your Dyson purifier over your
home Wi-Fi, keeps the history, and serves it to the Noxo AirLog app. The app walks you through the same
steps (first launch, or **Set up collector**); this page is the long version.

## Supported purifiers

| Purifier | Product type |
| --- | --- |
| Dyson Purifier Humidify+Cool Formaldehyde (PH04) | 358K |

More are coming: every new model needs a short report from someone who owns it. **Not on the list?** Go
through the steps below up to [Connect your purifier](#connect-your-purifier). `setup.py` sees that your
model isn't supported yet and offers to make a report (no serial number, IP or password). It opens a
GitHub form with the report filled in (a free GitHub account is needed). You can make it again later with
`setup.py --report`.

## Choose the collector device

- **Android phone** — an old phone that stays at home, plugged in (runs in Termux).
- **Raspberry Pi** — any model with Wi-Fi or Ethernet, running Raspberry Pi OS.
- **Computer** — a computer that stays on: **Windows**, **macOS** or **Linux** (the app asks which).

## What you need

- Your purifier on your home Wi-Fi and set up in the **MyDyson** app.
- **Tailscale** (free) on the collector and on the phone with Noxo AirLog, signed in to the same account.
  It lets the app reach the collector from anywhere, over an encrypted connection.
- On a phone: **Termux**, **Termux:API** and **Termux:Boot** from [F-Droid](https://f-droid.org)
  (the Google Play versions are outdated).
- On Linux: Python 3 and git (e.g. `sudo apt install python3-venv git`).
- On macOS: Apple's command line tools (`xcode-select --install`, brings Python 3 and git).
- On Windows: Python 3 from [python.org](https://www.python.org) (tick **Add python.exe to PATH**) and
  [Git for Windows](https://git-scm.com).

## Install: Android phone

Open Termux and type, one line at a time (allow storage access when asked):

```bash
pkg install python python-cryptography termux-api git
termux-setup-storage
git clone https://github.com/Macina222/noxo-airlog
pip install libdyson-rest paho-mqtt
```

## Install: Raspberry Pi

In a terminal on the Pi (or over SSH):

```bash
git clone https://github.com/Macina222/noxo-airlog
python3 -m venv ~/dyson-venv
~/dyson-venv/bin/pip install libdyson-rest paho-mqtt
```

Raspberry Pi OS doesn't allow installing Python packages system-wide, so they go into their own folder
(`~/dyson-venv`). Use `~/dyson-venv/bin/python` instead of `python` in the next steps.

## Install: Computer

**Linux / macOS** — in a terminal (the libraries go into their own folder, so they don't clash with the system's Python;
on macOS run `xcode-select --install` first if you don't have the command line tools):

```bash
git clone https://github.com/Macina222/noxo-airlog
python3 -m venv ~/dyson-venv
~/dyson-venv/bin/pip install libdyson-rest paho-mqtt
```

Use `~/dyson-venv/bin/python` instead of `python` in the next steps.

**Windows** — in PowerShell:

```powershell
git clone https://github.com/Macina222/noxo-airlog
py -m pip install libdyson-rest paho-mqtt
```

Use `py` instead of `python` in the next steps. No git? Use **Code → Download ZIP** on GitHub and unpack it in your home folder.

## Connect your purifier

```bash
cd ~/noxo-airlog/collector
python setup.py              # Pi / Linux / macOS: ~/dyson-venv/bin/python setup.py · Windows: py setup.py
```

It asks for your country, Dyson e-mail and password, the code Dyson e-mails you, which purifier to use, and
its IP address (find it in your router's list of devices, or in the MyDyson app's device information). Then it checks that the purifier answers.

> **Your data stays home.** Your Dyson password is sent only to Dyson, once, to fetch your purifier's local
> key — it is never saved. After that the collector talks to the purifier only on your home network. There is
> no Noxo AirLog server: readings go from your collector straight to your phone.

Later (in `~/noxo-airlog/collector`, with the same python as above): `setup.py --ip` changes only the purifier's IP,
`setup.py --check` tests the saved settings, `setup.py --report` makes the report for an unsupported model
(see [Supported purifiers](#supported-purifiers)).

## Reserve the purifier's IP

The collector finds the purifier by its IP address, so it must not change. Open your router's settings
(often `192.168.0.1` or `192.168.1.1`), find **DHCP** / **LAN**, and add an **address reservation** (static lease)
for the purifier. If the address changes anyway, run `setup.py --ip` on the collector (see above).

## Start automatically

**Raspberry Pi**

```bash
cd ~/noxo-airlog/collector
~/dyson-venv/bin/python run.py --install
sudo loginctl enable-linger $USER
```

**Linux**

```bash
cd ~/noxo-airlog/collector
~/dyson-venv/bin/python run.py --install
sudo loginctl enable-linger $USER
```

**macOS**

```bash
cd ~/noxo-airlog/collector
~/dyson-venv/bin/python run.py --install
```

**Windows** (PowerShell)

```powershell
cd ~/noxo-airlog/collector
py run.py --install
```

On macOS and Windows it starts when you log in: turn on automatic login and turn off sleep. Without autostart:
`run.py` without `--install` runs it in the terminal window (Ctrl+C stops it). Data and logs go to `~/DysonData`.

**Android phone**

```bash
cd ~/noxo-airlog/collector
bash start.sh
mkdir -p ~/.termux/boot
ln -sf ~/noxo-airlog/collector/start.sh ~/.termux/boot/start-dyson.sh
```

Open the Termux:Boot app once, turn off battery optimisation for Termux in Android settings, and keep the phone
charging.

## Notifications

*Optional.* The collector can send notifications to your phone, even when the app is closed: water tank empty,
pollution episodes, a good time to air the flat (quiet at night). Install the free **ntfy** app (F-Droid or
Google Play), then on the collector:

```bash
cd ~/noxo-airlog/collector
python setup.py --notify     # Pi / Linux / macOS: ~/dyson-venv/bin/python · Windows: py
```

It prints a private topic name (like `noxo-airlog-k7f3q9x2`): in ntfy tap **+** and subscribe to it. A test
notification follows. (`setup.py` also offers this at the end of the first setup.)

Notifications go through the public ntfy.sh server under your random topic name — only someone who knows the
name can read them. Their text includes readings such as "PM2.5 41 µg/m³". Weather alerts (storm, gusts, rain, smog,
good time to air) need your home's latitude and longitude, which `setup.py --notify` asks for. Limits, quiet hours
and the location can be changed in `~/notify_config.json`.

## Home location

*Optional, in the app.* The Outside tab shows outdoor air and weather (and the best time to air the flat) for your
home. In the guide or in **Settings → Home location**, tap **Use my current location** while you're at home, or
search for your town. Only approximate coordinates go to Open-Meteo and GIOŚ (the Polish air-quality network), and
only the town name you type goes to the Open-Meteo search. Until you set it, Warsaw is used.

## Connect the app

In the Tailscale app on your phone, tap the collector and copy its address (`100.x.y.z`, or a name ending in
`.ts.net`). In Noxo AirLog paste it in the last step of the guide (or **Settings → Advanced → Collector**) and
tap **Test connection**. `http://` and port `8000` are added for you.

Not connecting? Check that Tailscale is on, on both devices, and that the collector is running
(`systemctl --user status dyson-collector` on Linux, the `logs` folder in `~/DysonData`, or `~/logger.log` on a phone).
