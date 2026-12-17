package dev.tokenmonitor.widget

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.net.InetAddress
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HubClientTest {
    private val server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
    private val endpoint = URL("http://127.0.0.1:${server.port}/api/stats")

    @After fun close() = server.shutdown()

    @Test fun authenticatedRequestReadsBothPeriods() {
        server.enqueue(MockResponse().setBody("""{"periods":{"today":{"totalTokens":17},"month":{"totalTokens":35}}}"""))
        assertEquals(Usage(17, 35), HubClient(endpoint).fetch("test-only").totals)
        val request = server.takeRequest()
        assertEquals("Bearer test-only", request.getHeader("Authorization"))
        assertEquals("/api/stats", request.path)
    }

    @Test fun historyUsesAuthenticatedSiblingEndpoint() {
        server.enqueue(MockResponse().setBody("""{"daily":[]}"""))
        HubClient(endpoint).history("test-only")
        val request = server.takeRequest()
        assertEquals("/api/history", request.path)
        assertEquals("Bearer test-only", request.getHeader("Authorization"))
    }

    @Test fun redirectsDoNotReceiveTheSecret() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/other"))
        assertEquals(302, assertThrows(HubResponseException::class.java) {
            HubClient(endpoint).fetch("test-only")
        }.status)
        assertEquals(1, server.requestCount)
    }
}
