package dev.tokenmonitor.widget

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.Locale

internal const val DEFAULT_UPDATE_REPO = "Alzeros/token-monitor-android"
internal const val DEFAULT_RELEASES_API_BASE = "https://api.github.com/repos/$DEFAULT_UPDATE_REPO"
internal const val DEFAULT_RELEASES_PAGE_URL = "https://github.com/$DEFAULT_UPDATE_REPO/releases"
internal const val UPDATE_CHECK_TTL_MS = 24L * 60L * 60L * 1000L

internal data class AppSemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String> = emptyList()
) : Comparable<AppSemVer> {
    val isPrerelease: Boolean get() = prerelease.isNotEmpty()

    val normalizedString: String
        get() = buildString {
            append(major).append('.').append(minor).append('.').append(patch)
            if (prerelease.isNotEmpty()) {
                append('-').append(prerelease.joinToString("."))
            }
        }

    override fun compareTo(other: AppSemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        val aEmpty = prerelease.isEmpty()
        val bEmpty = other.prerelease.isEmpty()
        if (aEmpty && bEmpty) return 0
        if (aEmpty) return 1
        if (bEmpty) return -1
        val count = minOf(prerelease.size, other.prerelease.size)
        for (i in 0 until count) {
            val aPart = prerelease[i]
            val bPart = other.prerelease[i]
            if (aPart == bPart) continue
            val aNum = aPart.toLongOrNull()
            val bNum = bPart.toLongOrNull()
            return when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> aPart.compareTo(bPart)
            }
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    companion object {
        private val SEMVER_REGEX = Regex(
            """^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$"""
        )

        fun parse(raw: String?): AppSemVer? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val preRaw = match.groupValues[4]
            val preParts = if (preRaw.isEmpty()) {
                emptyList()
            } else {
                val split = preRaw.split('.')
                if (split.any { it.isEmpty() }) return null
                split
            }
            return AppSemVer(major, minor, patch, preParts)
        }
    }
}

internal data class AppReleaseInfo(
    val tagName: String,
    val version: AppSemVer,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val publishedAt: String?,
    val isPrerelease: Boolean,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val sha256SumsUrl: String?
) {
    fun isNewerThan(currentVersionName: String?): Boolean {
        val current = AppSemVer.parse(currentVersionName) ?: return false
        return version > current
    }

    fun safeApkFileName(): String {
        val rawBase = File(apkName.replace('\\', '/')).name.trim()
        val sanitized = rawBase.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (sanitized.endsWith(".apk", ignoreCase = true) && sanitized.length > 4 && !sanitized.startsWith('.')) {
            sanitized
        } else {
            "token-monitor-android-${version.normalizedString}.apk"
        }
    }

    fun encode(): String = JSONObject()
        .put("tagName", tagName)
        .put("title", title)
        .put("notes", notes)
        .put("htmlUrl", htmlUrl)
        .put("publishedAt", publishedAt ?: JSONObject.NULL)
        .put("isPrerelease", isPrerelease)
        .put("apkName", apkName)
        .put("apkUrl", apkUrl)
        .put("apkSizeBytes", apkSizeBytes)
        .put("sha256SumsUrl", sha256SumsUrl ?: JSONObject.NULL)
        .toString()

    companion object {
        fun parseCached(raw: String?): AppReleaseInfo? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val tag = obj.optString("tagName", "").trim()
                val version = AppSemVer.parse(tag) ?: return null
                val apkUrl = obj.optString("apkUrl", "").trim()
                val apkName = obj.optString("apkName", "").trim()
                if (apkUrl.isEmpty() || apkName.isEmpty()) return null
                AppReleaseInfo(
                    tagName = tag,
                    version = version,
                    title = obj.optString("title", tag).ifBlank { tag },
                    notes = obj.optString("notes", ""),
                    htmlUrl = obj.optString("htmlUrl", DEFAULT_RELEASES_PAGE_URL).ifBlank { DEFAULT_RELEASES_PAGE_URL },
                    publishedAt = obj.optString("publishedAt", "").takeIf { it.isNotBlank() && it != "null" },
                    isPrerelease = obj.optBoolean("isPrerelease", version.isPrerelease),
                    apkName = apkName,
                    apkUrl = apkUrl,
                    apkSizeBytes = obj.optLong("apkSizeBytes", 0L).coerceAtLeast(0L),
                    sha256SumsUrl = obj.optString("sha256SumsUrl", "").takeIf { it.isNotBlank() && it != "null" }
                )
            }.getOrNull()
        }
    }
}

internal object AppUpdateCatalog {
    private data class ReleaseAsset(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long
    )

    fun parseSingleRelease(body: String, includePrerelease: Boolean = false): AppReleaseInfo? {
        val obj = JSONObject(body)
        return parseReleaseObject(obj, includePrerelease)
    }

    fun parseReleaseList(body: String, includePrerelease: Boolean = false): AppReleaseInfo? {
        val arr = JSONArray(body)
        var best: AppReleaseInfo? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val parsed = parseReleaseObject(obj, includePrerelease) ?: continue
            if (best == null || parsed.version > best.version) {
                best = parsed
            }
        }
        return best
    }

    private fun parseReleaseObject(obj: JSONObject, includePrerelease: Boolean): AppReleaseInfo? {
        if (obj.optBoolean("draft", false)) return null
        val tagName = obj.optString("tag_name", "").trim()
        val version = AppSemVer.parse(tagName) ?: return null
        val prerelease = obj.optBoolean("prerelease", false) || version.isPrerelease
        if (prerelease && !includePrerelease) return null

        val assetsArr = obj.optJSONArray("assets") ?: return null
        val assets = buildList {
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(i) ?: continue
                val name = a.optString("name", "").trim()
                val url = a.optString("browser_download_url", "").trim()
                if (name.isEmpty() || !isHttpOrHttpsUrl(url)) continue
                add(ReleaseAsset(name, url, a.optLong("size", 0L).coerceAtLeast(0L)))
            }
        }

        val apkAsset = selectPreferredApk(assets) ?: return null
        val sumsAsset = selectSha256Sums(assets, apkAsset.name)
        val htmlUrl = obj.optString("html_url", "").trim().takeIf { isHttpOrHttpsUrl(it) }
            ?: "$DEFAULT_RELEASES_PAGE_URL/tag/$tagName"
        val title = obj.optString("name", "").trim().ifEmpty { tagName }
        val notes = obj.optString("body", "").trim()
        val publishedAt = obj.optString("published_at", "").trim().takeIf { it.isNotEmpty() && it != "null" }

        return AppReleaseInfo(
            tagName = tagName,
            version = version,
            title = title,
            notes = notes,
            htmlUrl = htmlUrl,
            publishedAt = publishedAt,
            isPrerelease = prerelease,
            apkName = apkAsset.name,
            apkUrl = apkAsset.downloadUrl,
            apkSizeBytes = apkAsset.sizeBytes,
            sha256SumsUrl = sumsAsset?.downloadUrl
        )
    }

    private fun selectPreferredApk(assets: List<ReleaseAsset>): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null
        fun score(a: ReleaseAsset): Int {
            val lower = a.name.lowercase(Locale.ROOT)
            var s = 0
            if (lower.startsWith("token-monitor-android")) s += 20
            if (!lower.contains("unsigned")) s += 10
            if (!lower.contains("debug")) s += 5
            return s
        }
        return apks.maxByOrNull(::score)
    }

    private fun selectSha256Sums(assets: List<ReleaseAsset>, apkName: String): ReleaseAsset? {
        val exactSums = assets.firstOrNull { it.name.equals("SHA256SUMS.txt", ignoreCase = true) }
        if (exactSums != null) return exactSums
        val perApk = assets.firstOrNull { it.name.equals("$apkName.sha256", ignoreCase = true) }
        if (perApk != null) return perApk
        return assets.firstOrNull {
            val lower = it.name.lowercase(Locale.ROOT)
            lower.contains("sha256") && (lower.endsWith(".txt") || lower.endsWith(".sha256") || !lower.contains('.'))
        }
    }

    fun parseSha256Sums(content: String, expectedFileName: String): String? {
        val targetBase = File(expectedFileName.replace('\\', '/')).name.lowercase(Locale.ROOT)
        val hexRegex = Regex("^[0-9a-fA-F]{64}$")
        val lineRegex = Regex("""^\s*([0-9a-fA-F]{64})\s+[*]?(.+?)\s*$""")
        val lines = content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith('#') }.toList()

        for (line in lines) {
            val match = lineRegex.matchEntire(line) ?: continue
            val hash = match.groupValues[1].lowercase(Locale.ROOT)
            val listedFile = File(match.groupValues[2].trim().removePrefix("./").replace('\\', '/')).name.lowercase(Locale.ROOT)
            if (listedFile == targetBase) return hash
        }
        // Fallback only for single-hash .sha256 files with no filename attached
        if (lines.size == 1 && hexRegex.matches(lines[0])) {
            return lines[0].lowercase(Locale.ROOT)
        }
        return null
    }

    fun normalizeProxyPrefix(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.code <= 0x20 || it.code == 0x7F }) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uriCheck = candidate.replace("{url}", "placeholder")
        val uri = runCatching { URI(uriCheck) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.rawUserInfo != null || uri.rawFragment != null) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host.isBlank() || host.startsWith('.') || host.endsWith('.')) return null
        return if (candidate.contains("{url}")) {
            candidate
        } else {
            if (candidate.endsWith("/")) candidate else "$candidate/"
        }
    }

    fun applyDownloadProxy(rawUrl: String, proxyPrefix: String?): String {
        val normalized = normalizeProxyPrefix(proxyPrefix) ?: return rawUrl
        if (normalized.contains("{url}")) {
            return normalized.replace("{url}", rawUrl)
        }
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return rawUrl
        val host = uri.host?.lowercase(Locale.ROOT) ?: return rawUrl
        val isGithubDownloadHost = host == "github.com" ||
            host == "objects.githubusercontent.com" ||
            host == "release-assets.githubusercontent.com" ||
            host == "raw.githubusercontent.com"
        return if (isGithubDownloadHost) "$normalized$rawUrl" else rawUrl
    }

    fun isHttpOrHttpsUrl(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
    }

    fun hasZipMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun cleanReleaseNotes(raw: String, maxChars: Int = 1800): String {
        if (raw.isBlank()) return ""
        val cleaned = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lineSequence()
            .map { line ->
                line.trimEnd()
                    .replace(Regex("""^#{1,6}\s+"""), "")
                    .replace(Regex("""^\*\s+"""), "• ")
                    .replace(Regex("""^-\s+"""), "• ")
                    .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                    .replace(Regex("""`([^`]+)`"""), "$1")
            }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars).trimEnd() + "…"
    }

    fun formatPublishedDate(isoTimestamp: String?): String? {
        val trimmed = isoTimestamp?.trim().orEmpty()
        if (trimmed.length < 10) return null
        val prefix = trimmed.substring(0, 10)
        return if (prefix.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) prefix else null
    }
}
