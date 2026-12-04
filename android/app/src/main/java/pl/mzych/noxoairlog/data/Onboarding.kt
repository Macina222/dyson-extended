package pl.mzych.noxoairlog.data

/**
 * Content of the collector setup guide (Welcome → 10 steps), per collector device. Keep it in sync with
 * docs/collector-setup.md (same steps, commands and anchors) and with collector/setup.py / run.py / start.sh.
 */
/** Where the collector runs. A computer is chosen in two taps: "Computer", then its system. */
enum class CollectorDevice(val label: String, val hint: String, val isComputer: Boolean = false) {
    PHONE("Android phone", "An old phone that stays at home, plugged in"),
    PI("Raspberry Pi", "Any model with Wi-Fi or Ethernet"),
    LINUX("Linux", "Ubuntu, Debian, Fedora…", isComputer = true),
    MAC("macOS", "A Mac that stays on", isComputer = true),
    WINDOWS("Windows", "Windows 10 or 11", isComputer = true),
}

enum class StepId { SUPPORTED, DEVICE, NEEDS, INSTALL, CONNECT_PURIFIER, RESERVE_IP, START, NOTIFY, HOME_LOCATION, CONNECT_APP }

data class GuideStep(
    val id: StepId,
    val title: String,
    val body: String,
    val commands: List<String> = emptyList(),
    /** Shown in a highlighted box under the commands. */
    val note: String? = null,
    /** Section of docs/collector-setup.md for "See instructions on GitHub". */
    val anchor: String,
    /** Can be skipped ("Optional" label, "Skip" instead of "Done, next"). */
    val optional: Boolean = false,
)

const val REPO_URL = "https://github.com/Macina222/noxo-airlog"
private const val DOC_URL = "$REPO_URL/blob/main/docs/collector-setup.md"

/** Every anchor the guide links to; docs/collector-setup.md must have a heading for each. */
val GUIDE_ANCHORS = setOf(
    "supported-purifiers", "choose-the-collector-device", "what-you-need", "install-android-phone", "install-raspberry-pi",
    "install-computer", "connect-your-purifier", "reserve-the-purifiers-ip", "start-automatically", "notifications",
    "home-location", "connect-the-app",
)

/**
 * Purifiers the app understands: name + MQTT product type. Keep in sync with SUPPORTED in
 * collector/setup.py and the list in docs/collector-setup.md.
 */
val SUPPORTED_PURIFIERS = listOf("Purifier Humidify+Cool Formaldehyde (PH04)" to "358K")

fun githubLink(anchor: String): String = "$DOC_URL#$anchor"

/** The Welcome Screen shows once, and only on a fresh install (no collector address yet). */
fun showWelcome(collectorUrl: String, seen: Boolean): Boolean = !seen && collectorUrl.isBlank()

const val PRIVACY_NOTE = "Your data stays home. Your Dyson password is sent only to Dyson, once, to fetch your " +
    "purifier's local key — it is never saved. After that the collector talks to the purifier only on your home " +
    "network. There is no Noxo AirLog server: readings go from your collector straight to your phone."

/** The 10 steps; [device] == null (not chosen yet) gives generic wording with the Linux commands. */
fun guideSteps(device: CollectorDevice?): List<GuideStep> {
    val d = device ?: CollectorDevice.LINUX
    // Raspberry Pi OS, Debian/Ubuntu and macOS have no bare `python` and block system-wide pip, so they
    // install into their own folder (~/dyson-venv); Termux has plain python, Windows the `py` launcher.
    val py = when (d) {
        CollectorDevice.PHONE -> "python"
        CollectorDevice.WINDOWS -> "py"
        else -> "~/dyson-venv/bin/python"
    }
    val clone = "git clone $REPO_URL"
    // A new terminal starts in the home folder, so every step that runs a script goes there first
    // (PowerShell understands ~ and / too).
    val cd = "cd ~/noxo-airlog/collector"
    val venvInstall = listOf(clone, "python3 -m venv ~/dyson-venv", "~/dyson-venv/bin/pip install libdyson-rest paho-mqtt")
    val sameNetwork = "• Your purifier on your home Wi-Fi, set up in the MyDyson app\n"
    val tailscale = "• Tailscale on the collector and on this phone, signed in to the same account"
    return listOf(
        GuideStep(
            StepId.SUPPORTED, "Supported purifiers",
            "Noxo AirLog works with these Dyson purifiers so far. More are coming: every new model needs a short " +
                "report from someone who owns it.",
            note = "Not on the list? Go through the next steps anyway, up to \"Connect your purifier\". setup.py " +
                "sees that your model isn't supported yet and offers to send a report (no serial number, IP or " +
                "password) through a GitHub form. That's all I need to add it.",
            anchor = "supported-purifiers",
        ),
        GuideStep(
            StepId.DEVICE, "Choose the collector",
            "The collector is a small always-on device at home. Every minute it reads your purifier over Wi-Fi " +
                "and keeps the history; this app reads it from there. Which device will it be?",
            anchor = "choose-the-collector-device",
        ),
        GuideStep(
            StepId.NEEDS, "What you need",
            sameNetwork + when (d) {
                CollectorDevice.PHONE -> "• The phone, staying at home and plugged in\n" +
                    "• Termux, Termux:API and Termux:Boot from F-Droid (the Google Play versions are outdated)\n"
                CollectorDevice.PI -> "• A Raspberry Pi with Raspberry Pi OS, on the same network\n"
                CollectorDevice.LINUX -> "• The computer, staying on, with Python 3 and git (e.g. sudo apt install python3-venv git)\n"
                CollectorDevice.MAC -> "• The Mac, staying on, with Apple's command line tools (they bring Python 3 and git)\n"
                CollectorDevice.WINDOWS -> "• The PC, staying on, with Python 3 from python.org (tick \"Add python.exe to PATH\") " +
                    "and Git for Windows\n"
            } + tailscale,
            note = "Tailscale is a free private network: this phone can then reach the collector from anywhere, safely.",
            anchor = "what-you-need",
        ),
        when (d) {
            CollectorDevice.PHONE -> GuideStep(
                StepId.INSTALL, "Install the collector",
                "Open Termux on the collector phone and type these, one at a time. Allow storage access when asked.",
                listOf("pkg install python python-cryptography termux-api git", "termux-setup-storage", clone,
                    "pip install libdyson-rest paho-mqtt"),
                anchor = "install-android-phone",
            )
            CollectorDevice.PI -> GuideStep(
                StepId.INSTALL, "Install the collector",
                "Open a terminal on the Pi (or SSH into it) and type these, one at a time.",
                venvInstall,
                note = "Raspberry Pi OS doesn't allow installing Python packages system-wide, so they go into " +
                    "their own folder (~/dyson-venv).",
                anchor = "install-raspberry-pi",
            )
            CollectorDevice.LINUX, CollectorDevice.MAC -> GuideStep(
                StepId.INSTALL, "Install the collector",
                "Open ${if (d == CollectorDevice.MAC) "Terminal" else "a terminal"} and type these, one at a time. " +
                    "The libraries go into their own folder (~/dyson-venv), so they don't clash with the system's Python.",
                if (d == CollectorDevice.MAC) listOf("xcode-select --install") + venvInstall else venvInstall,
                note = if (d == CollectorDevice.MAC) "The first command installs Apple's command line tools; skip it if " +
                    "you already have them." else null,
                anchor = "install-computer",
            )
            CollectorDevice.WINDOWS -> GuideStep(
                StepId.INSTALL, "Install the collector",
                "Open PowerShell and type these, one at a time.",
                listOf(clone, "py -m pip install libdyson-rest paho-mqtt"),
                note = "No git? Download the ZIP from GitHub (Code → Download ZIP) and unpack it in your user folder " +
                    "as noxo-airlog.",
                anchor = "install-computer",
            )
        },
        GuideStep(
            StepId.CONNECT_PURIFIER, "Connect your purifier",
            "This logs in to your Dyson account once and saves the purifier's local key. It asks for your " +
                "country, e-mail, password, the code Dyson e-mails you, and the purifier's IP address (find it in " +
                "your router's list of devices, or in the MyDyson app's device information).",
            listOf(cd, "$py setup.py"),
            note = PRIVACY_NOTE,
            anchor = "connect-your-purifier",
        ),
        GuideStep(
            StepId.RESERVE_IP, "Reserve the purifier's address",
            "The collector finds the purifier by its IP address, so it must not change. Open your router's " +
                "settings (often 192.168.0.1 or 192.168.1.1), find DHCP / LAN, and add an address reservation " +
                "for the purifier.",
            note = "If the address changes anyway, run  $cd  and then  $py setup.py --ip  on the collector.",
            anchor = "reserve-the-purifiers-ip",
        ),
        when (d) {
            CollectorDevice.PHONE -> GuideStep(
                StepId.START, "Start automatically",
                "Start it now, then let Termux:Boot start it after every restart (open the Termux:Boot app once).",
                listOf(
                    cd,
                    "bash start.sh",
                    "mkdir -p ~/.termux/boot",
                    "ln -sf ~/noxo-airlog/collector/start.sh ~/.termux/boot/start-dyson.sh",
                ),
                note = "In Android settings turn off battery optimisation for Termux, and keep the phone charging.",
                anchor = "start-automatically",
            )
            CollectorDevice.PI, CollectorDevice.LINUX -> GuideStep(
                StepId.START, "Start automatically",
                "This starts the collector now and after every restart, even before anyone logs in.",
                listOf(cd, "$py run.py --install", "sudo loginctl enable-linger \$USER"),
                anchor = "start-automatically",
            )
            CollectorDevice.MAC, CollectorDevice.WINDOWS -> GuideStep(
                StepId.START, "Start automatically",
                "This starts the collector now and whenever you log in.",
                listOf(cd, "$py run.py --install"),
                note = "Turn on automatic login and turn off sleep, so the collector keeps running.",
                anchor = "start-automatically",
            )
        },
        GuideStep(
            StepId.NOTIFY, "Notifications",
            "The collector can send notifications to this phone, even when the app is closed: water tank empty, " +
                "pollution episodes, a good time to air the flat (quiet at night). Install the free ntfy app " +
                "(F-Droid or Google Play), then run this on the collector — it shows a private topic name: in ntfy " +
                "tap + and subscribe to it. A test notification follows.",
            listOf(cd, "$py setup.py --notify"),
            note = "Notifications go through the public ntfy.sh server under your random topic name — only someone " +
                "who knows the name can read them. Their text includes readings such as \"PM2.5 41 µg/m³\".",
            anchor = "notifications",
            optional = true,
        ),
        GuideStep(
            StepId.HOME_LOCATION, "Home location",
            "The Outside tab shows outdoor air and weather for this place — and when it's a good time to air the " +
                "flat. Use this phone's location while you're at home, or search for your town.",
            note = "Only approximate coordinates go to Open-Meteo and GIOŚ (weather and air quality), and only " +
                "the town name you type goes to the search. You can change it later in Settings.",
            anchor = "home-location",
            optional = true,
        ),
        GuideStep(
            StepId.CONNECT_APP, "Connect this app",
            "Open the Tailscale app on this phone, tap the collector and copy its address (100.x.y.z or a name " +
                "ending in .ts.net). Paste it here — http:// and port 8000 are added for you.",
            anchor = "connect-the-app",
        ),
    )
}
