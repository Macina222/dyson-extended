package pl.mzych.noxoairlog

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.mzych.noxoairlog.data.normalizeCollectorUrl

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

    @Test fun addsDefaultPortWhenMissing() {
        assertEquals("http://100.64.1.2:8000", normalizeCollectorUrl("100.64.1.2"))
        assertEquals("http://pi.tail1234.ts.net:8000", normalizeCollectorUrl("http://pi.tail1234.ts.net/"))
        assertEquals("http://192.168.1.20:9000", normalizeCollectorUrl("192.168.1.20:9000"))
    }
}
