package dev.tokenmonitor.widget

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class HubUrlTest {
    private val server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }

    @After fun close() = server.shutdown()

    @Test fun normalizesHttpsAndHttpUrls() {
        assertEquals("https://hub.example.com", HubUrl.normalize("https://hub.example.com"))
        assertEquals("https://hub.example.com", HubUrl.normalize("  HTTPS://HUB.EXAMPLE.COM///  "))
        assertEquals("https://hub.example.com", HubUrl.normalize("hub.example.com"))
        assertEquals("https://hub.example.com", HubUrl.normalize("https://hub.example.com:443/"))
        assertEquals("http://192.168.1.20:8787", HubUrl.normalize("http://192.168.1.20:8787/"))
        assertEquals("http://hub.local", HubUrl.normalize("http://hub.local:80/"))
        assertEquals("http://[::1]:8787", HubUrl.normalize("http://[::1]:8787/"))
    }

    @Test fun stripsAccidentalApiSuffixesWhilePreservingBasePath() {
        assertEquals("https://hub.example.com", HubUrl.normalize("https://hub.example.com/api/stats"))
        assertEquals("https://hub.example.com", HubUrl.normalize("https://hub.example.com/api/history/"))
        assertEquals("https://hub.example.com", HubUrl.normalize("https://hub.example.com/api/health"))
        assertEquals("https://hub.example.com", HubUrl.normalize("https://hub.example.com/api"))
        assertEquals("https://hub.example.com/token-hub", HubUrl.normalize("https://hub.example.com/token-hub/"))
        assertEquals("https://hub.example.com/token-hub", HubUrl.normalize("https://hub.example.com/token-hub/api/stats"))
        assertEquals("https://hub.example.com/myapi", HubUrl.normalize("https://hub.example.com/myapi"))
    }

    @Test fun rejectsInvalidOrUnsafeUrls() {
        val invalid = listOf(
            "",
            "   ",
            "ftp://hub.example.com",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "https://user:pass@hub.example.com",
            "https://hub.example.com?token=1",
            "https://hub.example.com#frag",
            "https://hub example.com",
            "https://",
            "http://",
            "https://hub.example.com:99999",
            "https://hub.example.com:abc",
            "https://.invalid",
            "https://invalid."
        )
        for (raw in invalid) {
            assertNull("Expected rejection for: $raw", HubUrl.normalize(raw))
        }
    }

    @Test fun detectsCleartextHttpInput() {
        assertTrue(HubUrl.isCleartext("http://192.168.1.10:8787"))
        assertTrue(HubUrl.isCleartext("  HTTP://localhost:3000"))
        assertFalse(HubUrl.isCleartext("https://hub.example.com"))
        assertFalse(HubUrl.isCleartext("hub.example.com"))
        assertFalse(HubUrl.isCleartext(""))
    }

    @Test fun forBaseUrlHitsStatsAndHistoryWithSubpath() {
        val base = "http://127.0.0.1:${server.port}/sub/hub"
        server.enqueue(MockResponse().setBody("""{"periods":{"today":{"totalTokens":10},"month":{"totalTokens":20}}}"""))
        server.enqueue(MockResponse().setBody("""{"daily":[]}"""))

        val client = HubClient.forBaseUrl(base)
        assertEquals(Usage(10, 20), client.fetch("secret-1").totals)
        client.history("secret-1")

        assertEquals("/sub/hub/api/stats", server.takeRequest().path)
        assertEquals("/sub/hub/api/history", server.takeRequest().path)
    }
}
