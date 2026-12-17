package dev.tokenmonitor.widget

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

internal data class PricingFetchResult(
    val ok: Boolean,
    val catalog: ModelPricingCatalog? = null,
    val error: String? = null
)

internal object ModelPricingClient {
    private const val CACHE_FILENAME = "model_pricing_cache_v1.json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)

    @Volatile
    private var memoryCatalog: ModelPricingCatalog? = null
    @Volatile
    private var memoryLoadedAt: Long = -1L

    fun cacheFile(context: Context): File = File(context.applicationContext.filesDir, CACHE_FILENAME)

    fun loadCachedCatalog(context: Context, expectedTimestamp: Long): ModelPricingCatalog? {
        if (expectedTimestamp <= 0L) return null
        if (memoryCatalog != null && memoryLoadedAt == expectedTimestamp) return memoryCatalog
        val file = cacheFile(context)
        if (!file.exists()) return null
        val parsed = runCatching { ModelPricingCatalog.parseCompact(file.readText(Charsets.UTF_8)) }.getOrNull()
        if (parsed != null) {
            memoryCatalog = parsed
            memoryLoadedAt = expectedTimestamp
        }
        return parsed
    }

    fun fetch(urlStr: String = DEFAULT_PRICING_URL): PricingFetchResult {
        val url = runCatching { URL(urlStr.trim()) }.getOrNull()
            ?: return PricingFetchResult(ok = false, error = "无效的价格表地址")
        val protocol = url.protocol.lowercase()
        if (protocol != "https" && protocol != "http") {
            return PricingFetchResult(ok = false, error = "仅支持 http / https 地址")
        }
        val conn = (url.openConnection() as? HttpURLConnection)
            ?: return PricingFetchResult(ok = false, error = "无法创建网络连接")
        return try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.useCaches = false
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return PricingFetchResult(ok = false, error = "models.dev 返回 HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val catalog = try {
                ModelPricingCatalog.parseModelsDev(body, System.currentTimeMillis())
            } catch (e: Exception) {
                return PricingFetchResult(ok = false, error = "价格表解析失败：${e.message ?: "格式异常"}")
            }
            PricingFetchResult(ok = true, catalog = catalog)
        } catch (e: Exception) {
            PricingFetchResult(ok = false, error = "拉取失败（${e.javaClass.simpleName}）")
        } finally {
            conn.disconnect()
        }
    }

    fun refreshAsync(
        context: Context,
        force: Boolean = false,
        onComplete: ((PricingFetchResult) -> Unit)? = null
    ) {
        val app = context.applicationContext
        val prefs = UiPrefs(app)
        if (!force && !prefs.pricingFallbackEnabled) {
            onComplete?.invoke(PricingFetchResult(ok = false, error = "未启用价格补算"))
            return
        }
        val now = System.currentTimeMillis()
        val last = prefs.pricingCachedTime
        if (!force && last > 0L && (now - last) in 0L until PRICING_TTL_MS && cacheFile(app).exists()) {
            onComplete?.invoke(PricingFetchResult(ok = true, catalog = loadCachedCatalog(app, last)))
            return
        }
        if (!inFlight.compareAndSet(false, true)) {
            if (force) {
                onComplete?.invoke(PricingFetchResult(ok = false, error = "正在同步价格表，请稍候"))
            }
            return
        }
        scope.launch {
            val result = try {
                fetch(DEFAULT_PRICING_URL)
            } finally {
                inFlight.set(false)
            }
            val cat = result.catalog
            if (result.ok && cat != null) {
                val ts = System.currentTimeMillis()
                runCatching {
                    val tmp = File(app.filesDir, "$CACHE_FILENAME.tmp")
                    tmp.writeText(cat.encodeCompact(), Charsets.UTF_8)
                    val target = cacheFile(app)
                    if (!tmp.renameTo(target)) {
                        target.writeText(cat.encodeCompact(), Charsets.UTF_8)
                        tmp.delete()
                    }
                    memoryCatalog = cat
                    memoryLoadedAt = ts
                }
                prefs.savePricingSyncMetadata(ts, cat.size)
            } else if (force) {
                prefs.recordPricingError(result.error ?: "同步失败")
            }
            onComplete?.invoke(result)
        }
    }
}
