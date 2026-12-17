package dev.tokenmonitor.widget

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress
import java.net.URL

class ExchangeRateClientTest {
    private val server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }

    @After
    fun close() = server.shutdown()

    @Test
    fun parsesPrimaryAndFallbackRatesAndRejectsOutOfBounds() {
        assertEquals(7.24, ExchangeRateClient.parseUsdToCnyRate("""{"result":"success","rates":{"CNY":7.24}}""")!!, 0.0001)
        assertNull(ExchangeRateClient.parseUsdToCnyRate("""{"rates":{"CNY":0.2}}"""))
        assertNull(ExchangeRateClient.parseUsdToCnyRate("""{"rates":{"EUR":0.9}}"""))
        assertNull(ExchangeRateClient.parseUsdToCnyRate("not-json"))
    }

    @Test
    fun fallsBackToSecondaryEndpointWhenPrimaryFails() {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody("""{"amount":1.0,"base":"USD","rates":{"CNY":7.28}}"""))
        val primary = URL("http://127.0.0.1:${server.port}/primary")
        val fallback = URL("http://127.0.0.1:${server.port}/fallback")

        val rate = ExchangeRateClient.fetchUsdToCny(listOf(primary, fallback))
        assertEquals(7.28, rate!!, 0.0001)
        assertEquals(2, server.requestCount)
    }
}
