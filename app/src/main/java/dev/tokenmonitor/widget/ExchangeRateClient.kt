package dev.tokenmonitor.widget

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

internal object ExchangeRateClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)

    val DEFAULT_ENDPOINTS = listOf(
        URL("https://open.er-api.com/v6/latest/USD"),
        URL("https://api.frankfurter.app/latest?from=USD&to=CNY")
    )

    fun parseUsdToCnyRate(body: String): Double? = runCatching {
        val obj = JSONObject(body)
        val rate = obj.optJSONObject("rates")?.optDouble("CNY", Double.NaN)
        rate?.takeIf { it.isFinite() && it in MIN_VALID_CNY_RATE..MAX_VALID_CNY_RATE }
    }.getOrNull()

    fun fetchUsdToCny(endpoints: List<URL> = DEFAULT_ENDPOINTS): Double? {
        for (url in endpoints) {
            val rate = fetchOne(url)
            if (rate != null) return rate
        }
        return null
    }

    private fun fetchOne(url: URL): Double? {
        val conn = (url.openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 10_000
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseUsdToCnyRate(text)
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    fun refreshAsync(
        context: Context,
        force: Boolean = false,
        onComplete: ((Double?) -> Unit)? = null
    ) {
        val app = context.applicationContext
        val prefs = UiPrefs(app)
        val now = System.currentTimeMillis()
        val last = prefs.cachedCnyRateTime
        if (!force && prefs.cachedCnyRate != null && (now - last) in 0L until EXCHANGE_RATE_TTL_MS) {
            onComplete?.invoke(prefs.cachedCnyRate)
            return
        }
        if (!inFlight.compareAndSet(false, true)) return
        scope.launch {
            val rate = try {
                fetchUsdToCny()
            } finally {
                inFlight.set(false)
            }
            if (rate != null) {
                prefs.saveCachedCnyRate(rate, System.currentTimeMillis())
                WidgetUpdater.scheduleUpdateAll(app)
            }
            onComplete?.invoke(rate)
        }
    }
}
