package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import pl.mzych.dysonextended.data.CollectorDevice
import pl.mzych.dysonextended.data.GUIDE_ANCHORS
import pl.mzych.dysonextended.data.StepId
import pl.mzych.dysonextended.data.githubLink
import pl.mzych.dysonextended.data.guideSteps
import pl.mzych.dysonextended.data.showWelcome

class OnboardingTest {
    private val devices = listOf(null) + CollectorDevice.entries

    @Test fun allStepsForEveryDevice() = devices.forEach { d ->
        assertEquals(StepId.entries.toList(), guideSteps(d).map { it.id })
    }

    @Test fun installAndStartDifferPerDevice() {
        fun cmds(d: CollectorDevice, id: StepId) = guideSteps(d).first { it.id == id }.commands
        for (id in listOf(StepId.INSTALL, StepId.START)) {
            assertNotEquals(cmds(CollectorDevice.PHONE, id), cmds(CollectorDevice.PI, id))
            assertNotEquals(cmds(CollectorDevice.LINUX, id), cmds(CollectorDevice.WINDOWS, id))
        }
        assertNotEquals(cmds(CollectorDevice.PI, StepId.START), cmds(CollectorDevice.MAC, StepId.START))
    }

    /** Linux / macOS / Raspberry Pi OS have no bare `python` / system pip → everything goes through the venv. */
    @Test fun piLinuxAndMacUseTheVenv() = listOf(CollectorDevice.PI, CollectorDevice.LINUX, CollectorDevice.MAC).forEach { d ->
        val all = guideSteps(d).flatMap { it.commands }
        assertTrue(all.contains("python3 -m venv ~/dyson-venv"))
        assertTrue(all.none { it.startsWith("python ") || it.startsWith("pip ") })
    }

    /** A new terminal starts in ~: the steps that run scripts first go to the collector folder. */
    @Test fun scriptStepsStartWithCd() = CollectorDevice.entries.forEach { d ->
        listOf(StepId.CONNECT_PURIFIER, StepId.START).forEach { id ->
            assertEquals("cd ~/dyson-extended/collector", guideSteps(d).first { it.id == id }.commands.first())
        }
    }

    /** Windows: the `py` launcher everywhere, no venv paths, no Linux-only commands. */
    @Test fun windowsUsesPy() {
        val all = guideSteps(CollectorDevice.WINDOWS).flatMap { it.commands }
        assertTrue(all.contains("py setup.py") && all.contains("py run.py --install"))
        assertTrue(all.none { "dyson-venv" in it || "sudo" in it || it.startsWith("python") })
    }

    @Test fun computersAreGrouped() {
        assertEquals(listOf(CollectorDevice.LINUX, CollectorDevice.MAC, CollectorDevice.WINDOWS).toSet(),
            CollectorDevice.entries.filter { it.isComputer }.toSet())
        assertFalse(CollectorDevice.PI.isComputer)
    }

    @Test fun phoneGetsCryptographyFromTermux() =
        assertTrue(guideSteps(CollectorDevice.PHONE).first { it.id == StepId.INSTALL }.commands.first().contains("python-cryptography"))

    @Test fun phoneInstallNeedsStorageAccess() =
        assertTrue(guideSteps(CollectorDevice.PHONE).first { it.id == StepId.INSTALL }.commands.contains("termux-setup-storage"))

    @Test fun anchorsExistInTheDoc() = devices.forEach { d ->
        guideSteps(d).forEach { assertTrue("${it.anchor} for $d", it.anchor in GUIDE_ANCHORS) }
    }

    @Test fun privacyCopyOnTheLoginStep() = devices.forEach { d ->
        val note = guideSteps(d).first { it.id == StepId.CONNECT_PURIFIER }.note.orEmpty()
        assertTrue(note.startsWith("Your data stays home."))
        assertTrue(note.contains("never saved"))
    }

    @Test fun githubLinkPointsAtTheDoc() = assertEquals(
        "https://github.com/Macina222/dyson-extended/blob/main/docs/collector-setup.md#start-automatically",
        githubLink("start-automatically"),
    )

    @Test fun welcomeOnlyOnFreshInstalls() {
        assertTrue(showWelcome(collectorUrl = "", seen = false))
        assertFalse(showWelcome(collectorUrl = "", seen = true))
        assertFalse(showWelcome(collectorUrl = "http://100.1.2.3:8000", seen = false))
    }

    /** GitHub heading slugs: lower case, punctuation dropped, spaces → hyphens. */
    @Test fun everyAnchorHasAHeadingInTheDoc() {
        val doc = listOf("../../docs/collector-setup.md", "../docs/collector-setup.md").map(::File).first { it.exists() }
        val slugs = doc.readLines().filter { it.startsWith("## ") }.map { line ->
            line.removePrefix("## ").lowercase().filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.replace(' ', '-')
        }.toSet()
        assertEquals(GUIDE_ANCHORS, slugs)
    }

    /** Optional step between autostart and connecting the app: setup.py --notify, explained with ntfy. */
    @Test fun notificationsStepIsOptionalAndRunsSetupNotify() = CollectorDevice.entries.forEach { d ->
        val steps = guideSteps(d)
        val i = steps.indexOfFirst { it.id == StepId.NOTIFY }
        assertEquals(steps.indexOfFirst { it.id == StepId.START } + 1, i)
        assertTrue(steps[i].optional)
        assertTrue(steps[i].commands.last().endsWith("setup.py --notify"))
        assertTrue(steps[i].note.orEmpty().contains("ntfy.sh"))
    }

    /** Optional step right before connecting the app: home location for the Outside tab. */
    @Test fun homeLocationStepIsOptionalBeforeConnectApp() = devices.forEach { d ->
        val steps = guideSteps(d)
        val i = steps.indexOfFirst { it.id == StepId.HOME_LOCATION }
        assertEquals(steps.indexOfFirst { it.id == StepId.CONNECT_APP } - 1, i)
        assertTrue(steps[i].optional)
        assertEquals("home-location", steps[i].anchor)
    }
}
