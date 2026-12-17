package dev.tokenmonitor.widget

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

internal data class RouteMapFetchResult(
    val ok: Boolean,
    val catalog: ModelRouteCatalog? = null,
    val rawJson: String? = null,
    val sourceLabel: String? = null,
    val error: String? = null
)

internal object ModelRouteClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)

    fun fetch(primaryUrl: String): RouteMapFetchResult {
        val candidates = ModelRouteCatalog.candidateUrls(primaryUrl)
        if (candidates.isEmpty()) {
            return RouteMapFetchResult(ok = false, error = "订阅地址为空")
        }
        var lastErr = "无法连接订阅地址"
        for ((urlStr, label) in candidates) {
            val res = fetchOne(urlStr, label)
            if (res.ok) return res
            if (!res.error.isNullOrBlank()) lastErr = res.error
        }
        return RouteMapFetchResult(ok = false, error = lastErr)
    }

    private fun fetchOne(urlStr: String, sourceLabel: String): RouteMapFetchResult {
        val url = runCatching { URL(urlStr) }.getOrNull()
            ?: return RouteMapFetchResult(ok = false, error = "无效的订阅地址")
        val protocol = url.protocol.lowercase()
        if (protocol != "https" && protocol != "http") {
            return RouteMapFetchResult(ok = false, error = "仅支持 http / https 地址")
        }
        val conn = (url.openConnection() as? HttpURLConnection)
            ?: return RouteMapFetchResult(ok = false, error = "无法创建网络连接")
        return try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 10_000
            conn.useCaches = false
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return RouteMapFetchResult(ok = false, error = "$sourceLabel 返回 HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = try {
                ModelRouteCatalog.parse(body)
            } catch (e: Exception) {
                return RouteMapFetchResult(ok = false, error = "映射表格式无效：${e.message ?: "解析失败"}")
            }
            RouteMapFetchResult(
                ok = true,
                catalog = parsed,
                rawJson = body,
                sourceLabel = sourceLabel
            )
        } catch (e: Exception) {
            RouteMapFetchResult(ok = false, error = "$sourceLabel 请求失败（${e.javaClass.simpleName}）")
        } finally {
            conn.disconnect()
        }
    }

    fun refreshAsync(
        context: Context,
        force: Boolean = false,
        onComplete: ((RouteMapFetchResult) -> Unit)? = null
    ) {
        val app = context.applicationContext
        val prefs = UiPrefs(app)
        if (!force && !prefs.routeMapEnabled) {
            onComplete?.invoke(RouteMapFetchResult(ok = false, error = "未启用路由映射表"))
            return
        }
        val url = prefs.routeMapUrl
        val now = System.currentTimeMillis()
        val last = prefs.routeMapCachedTime
        if (!force && prefs.routeMapCachedJson != null && (now - last) in 0L until ROUTE_MAP_TTL_MS) {
            onComplete?.invoke(
                RouteMapFetchResult(
                    ok = true,
                    catalog = prefs.effectiveRouteCatalog(),
                    rawJson = prefs.routeMapCachedJson,
                    sourceLabel = prefs.routeMapLastSourceLabel
                )
            )
            return
        }
        if (!inFlight.compareAndSet(false, true)) {
            if (force) {
                onComplete?.invoke(RouteMapFetchResult(ok = false, error = "正在拉取中，请稍候"))
            }
            return
        }
        scope.launch {
            val result = try {
                fetch(url)
            } finally {
                inFlight.set(false)
            }
            if (result.ok && result.rawJson != null) {
                prefs.saveCachedRouteMap(
                    json = result.rawJson,
                    timestampMillis = System.currentTimeMillis(),
                    sourceLabel = result.sourceLabel
                )
            } else if (force) {
                prefs.recordRouteMapError(result.error ?: "拉取失败")
            }
            onComplete?.invoke(result)
        }
    }
}
