package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.mzych.dysonextended.data.LEGACY_COLLECTOR_URL
import pl.mzych.dysonextended.data.initialCollectorUrl
import pl.mzych.dysonextended.data.normalizeCollectorUrl

class CollectorUrlTest {
    @Test fun addsHttpAndTrims() {
        assertEquals("http://100.64.1.2:8000", normalizeCollectorUrl("  100.64.1.2:8000/ "))
        assertEquals("http://pi.tail1234.ts.net:8000", normalizeCollectorUrl("pi.tail1234.ts.net:8000"))
    }

    @Test fun keepsExplicitScheme() {
        assertEquals("http://192.168.1.20:8000", normalizeCollectorUrl("http://192.168.1.20:8000//"))
        assertEquals("https://x.example:8443", normalizeCollectorUrl("HTTPS://x.example:8443"))
    }

    @Test fun blankStaysBlank() = assertEquals("", normalizeCollectorUrl("   "))

    @Test fun savedAddressWins() = assertEquals("http://a:8000", initialCollectorUrl("http://a:8000", hasHistory = true))

    @Test fun existingInstallKeepsOldDefault() =
        assertEquals(LEGACY_COLLECTOR_URL, initialCollectorUrl(null, hasHistory = true))

    @Test fun newInstallStartsEmpty() = assertEquals("", initialCollectorUrl(null, hasHistory = false))

    @Test fun addsDefaultPortWhenMissing() {
        assertEquals("http://100.64.1.2:8000", normalizeCollectorUrl("100.64.1.2"))
        assertEquals("http://pi.tail1234.ts.net:8000", normalizeCollectorUrl("http://pi.tail1234.ts.net/"))
        assertEquals("http://192.168.1.20:9000", normalizeCollectorUrl("192.168.1.20:9000"))
    }
}
