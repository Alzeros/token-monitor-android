package dev.tokenmonitor.widget

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

internal class HubResponseException(val status: Int) : IOException("HTTP $status")

internal object HubUrl {
    private val schemePrefixRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val hostPortPrefixRegex = Regex("^[a-zA-Z0-9.-]+:\\d+(/.*)?$")
    private val trailingApiSuffixes = listOf("/api/stats", "/api/history", "/api/health", "/api")

    fun isCleartext(raw: String): Boolean =
        raw.trim().startsWith("http://", ignoreCase = true)

    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.code <= 0x20 || it.code == 0x7F }) return null

        val candidate = if (trimmed.contains("://")) {
            trimmed
        } else {
            if (schemePrefixRegex.containsMatchIn(trimmed) && !hostPortPrefixRegex.matches(trimmed)) {
                return null
            }
            "https://$trimmed"
        }

        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null

        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host.isBlank() || host.startsWith('.') || host.endsWith('.')) return null

        val port = uri.port
        if (port < -1 || port > 65535 || port == 0) return null

        val portPart = when {
            port == -1 -> ""
            scheme == "https" && port == 443 -> ""
            scheme == "http" && port == 80 -> ""
            else -> ":$port"
        }

        var path = (uri.rawPath ?: "").trimEnd('/')
        val lowerPath = path.lowercase(Locale.ROOT)
        for (suffix in trailingApiSuffixes) {
            if (lowerPath == suffix || lowerPath.endsWith(suffix)) {
                path = path.dropLast(suffix.length).trimEnd('/')
                break
            }
        }

        return "$scheme://$host$portPart$path"
    }

    fun statsEndpoint(baseUrl: String): URL {
        val clean = normalize(baseUrl) ?: throw IllegalArgumentException("Invalid Hub URL")
        return URL("$clean/api/stats")
    }
}

internal class HubClient(private val endpoint: URL) {
    fun fetch(secret: String): Dashboard = Dashboard.parse(request(secret, endpoint))
    fun history(secret: String): History = History.parse(request(secret, URL(endpoint, "history")))
    fun deviceHistory(secret: String): DeviceHistory = DeviceHistory.parse(request(secret, URL(endpoint, "devices")))

    private fun request(secret: String, url: URL): String {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer $secret")
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw HubResponseException(connection.responseCode)
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        fun forBaseUrl(baseUrl: String): HubClient = HubClient(HubUrl.statsEndpoint(baseUrl))
    }
}
