package dev.tokenmonitor.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal data class UpdateCheckResult(
    val ok: Boolean,
    val release: AppReleaseInfo? = null,
    val hasUpdate: Boolean = false,
    val error: String? = null
)

internal sealed class AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState()
    data class Downloading(
        val versionTag: String,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateDownloadState() {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class Verifying(val versionTag: String) : AppUpdateDownloadState()
    data class ReadyToInstall(
        val versionTag: String,
        val apkPath: String,
        val sha256Verified: Boolean
    ) : AppUpdateDownloadState()
    data class Failed(
        val versionTag: String,
        val error: String
    ) : AppUpdateDownloadState()
}

internal enum class InstallLaunchResult {
    LAUNCHED,
    PERMISSION_REQUIRED,
    FILE_MISSING,
    ERROR
}

internal object AppUpdateClient {
    private const val UPDATES_SUBDIR = "updates"
    private const val MAX_REDIRECTS = 6
    private const val USER_AGENT_PREFIX = "TokenMonitorAndroid"
    private const val CACHE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkInFlight = AtomicBoolean(false)

    @Volatile
    private var downloadJob: Job? = null

    private val _downloadState = MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    val downloadState: StateFlow<AppUpdateDownloadState> = _downloadState.asStateFlow()

    fun currentAppVersionName(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.1.0"

    @Suppress("DEPRECATION")
    fun currentAppVersionCode(context: Context): Long =
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        }.getOrDefault(0L)

    fun updatesDir(context: Context): File = File(context.applicationContext.cacheDir, UPDATES_SUBDIR)

    fun cachedApkFile(context: Context, release: AppReleaseInfo): File =
        File(updatesDir(context), release.safeApkFileName())

    fun resetDownloadState() {
        if (downloadJob?.isActive != true) {
            _downloadState.value = AppUpdateDownloadState.Idle
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _downloadState.value = AppUpdateDownloadState.Idle
    }

    fun fetchLatest(
        apiBaseUrl: String = DEFAULT_RELEASES_API_BASE,
        includePrerelease: Boolean = false,
        currentVersionName: String = "0.1.0"
    ): UpdateCheckResult {
        val base = apiBaseUrl.trim().trimEnd('/')
        if (!AppUpdateCatalog.isHttpOrHttpsUrl(base)) {
            return UpdateCheckResult(ok = false, error = "无效的更新接口地址")
        }
        val userAgent = "$USER_AGENT_PREFIX/$currentVersionName"
        if (!includePrerelease) {
            val latestResp = httpGetText("$base/releases/latest", userAgent, acceptGithubJson = true)
            when {
                latestResp.status == HttpURLConnection.HTTP_OK && latestResp.body != null -> {
                    val parsed = runCatching {
                        AppUpdateCatalog.parseSingleRelease(latestResp.body, includePrerelease = false)
                    }.getOrNull()
                    if (parsed != null) {
                        return UpdateCheckResult(
                            ok = true,
                            release = parsed,
                            hasUpdate = parsed.isNewerThan(currentVersionName)
                        )
                    }
                    // Latest release had no APK asset yet; fall back to release list
                }
                latestResp.status == HttpURLConnection.HTTP_NOT_FOUND -> {
                    // No non-prerelease release published yet; verify via release list
                }
                else -> {
                    return UpdateCheckResult(ok = false, error = latestResp.error ?: "检查更新失败")
                }
            }
        }

        val listResp = httpGetText("$base/releases?per_page=15", userAgent, acceptGithubJson = true)
        if (listResp.status != HttpURLConnection.HTTP_OK || listResp.body == null) {
            return UpdateCheckResult(ok = false, error = listResp.error ?: "检查更新失败")
        }
        val parsed = runCatching {
            AppUpdateCatalog.parseReleaseList(listResp.body, includePrerelease = includePrerelease)
        }.getOrElse {
            return UpdateCheckResult(ok = false, error = "版本信息解析失败")
        }
        return UpdateCheckResult(
            ok = true,
            release = parsed,
            hasUpdate = parsed?.isNewerThan(currentVersionName) == true
        )
    }

    fun checkAsync(
        context: Context,
        force: Boolean = false,
        onComplete: ((UpdateCheckResult) -> Unit)? = null
    ) {
        val app = context.applicationContext
        val prefs = UiPrefs(app)
        val currentVersion = currentAppVersionName(app)
        if (!force && !prefs.autoCheckUpdateEnabled) {
            onComplete?.invoke(UpdateCheckResult(ok = false, error = "已关闭自动检查更新"))
            return
        }
        val now = System.currentTimeMillis()
        val last = prefs.updateLastCheckTime
        if (!force && last > 0L && (now - last) in 0L until UPDATE_CHECK_TTL_MS) {
            val cached = prefs.cachedLatestRelease()
            onComplete?.invoke(
                UpdateCheckResult(
                    ok = true,
                    release = cached,
                    hasUpdate = cached?.isNewerThan(currentVersion) == true
                )
            )
            return
        }
        if (!checkInFlight.compareAndSet(false, true)) {
            if (force) {
                onComplete?.invoke(UpdateCheckResult(ok = false, error = "正在检查更新，请稍候"))
            }
            return
        }
        val includePre = prefs.includePrereleaseUpdates
        scope.launch {
            val result = try {
                fetchLatest(
                    apiBaseUrl = DEFAULT_RELEASES_API_BASE,
                    includePrerelease = includePre,
                    currentVersionName = currentVersion
                )
            } finally {
                checkInFlight.set(false)
            }
            val ts = System.currentTimeMillis()
            if (result.ok) {
                prefs.saveUpdateCheckResult(result.release, ts)
            } else if (force) {
                prefs.recordUpdateError(result.error ?: "检查更新失败")
            }
            onComplete?.invoke(result)
        }
    }

    fun startDownload(
        context: Context,
        release: AppReleaseInfo,
        forceRedownload: Boolean = false
    ) {
        val app = context.applicationContext
        val prefs = UiPrefs(app)
        val proxyPrefix = prefs.updateProxyUrl
        val currentVersion = currentAppVersionName(app)

        if (downloadJob?.isActive == true) return

        downloadJob = scope.launch {
            val dir = updatesDir(app).apply { mkdirs() }
            val targetFile = File(dir, release.safeApkFileName())
            val partFile = File(dir, "${release.safeApkFileName()}.part")

            try {
                // Reuse already downloaded & valid APK unless forced
                if (!forceRedownload && targetFile.isFile && targetFile.length() > 0L && hasValidZipHeader(targetFile)) {
                    _downloadState.value = AppUpdateDownloadState.Verifying(release.tagName)
                    val verifyResult = verifyDownloadedFile(targetFile, release, proxyPrefix, currentVersion)
                    if (verifyResult.valid) {
                        _downloadState.value = AppUpdateDownloadState.ReadyToInstall(
                            versionTag = release.tagName,
                            apkPath = targetFile.absolutePath,
                            sha256Verified = verifyResult.sha256Matched
                        )
                        return@launch
                    } else {
                        targetFile.delete()
                    }
                }

                if (forceRedownload && targetFile.exists()) {
                    targetFile.delete()
                }
                if (partFile.exists()) {
                    partFile.delete()
                }

                val downloadUrl = AppUpdateCatalog.applyDownloadProxy(release.apkUrl, proxyPrefix)
                _downloadState.value = AppUpdateDownloadState.Downloading(
                    versionTag = release.tagName,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes
                )

                val downloaded = downloadToFile(
                    urlStr = downloadUrl,
                    destination = partFile,
                    fallbackTotalBytes = release.apkSizeBytes,
                    userAgent = "$USER_AGENT_PREFIX/$currentVersion",
                    isCancelled = { !isActive }
                ) { done, total ->
                    _downloadState.value = AppUpdateDownloadState.Downloading(
                        versionTag = release.tagName,
                        downloadedBytes = done,
                        totalBytes = total
                    )
                }

                if (!isActive) {
                    partFile.delete()
                    _downloadState.value = AppUpdateDownloadState.Idle
                    return@launch
                }

                if (!downloaded.ok) {
                    partFile.delete()
                    _downloadState.value = AppUpdateDownloadState.Failed(
                        versionTag = release.tagName,
                        error = downloaded.error ?: "下载安装包失败"
                    )
                    return@launch
                }

                _downloadState.value = AppUpdateDownloadState.Verifying(release.tagName)
                if (!hasValidZipHeader(partFile)) {
                    partFile.delete()
                    _downloadState.value = AppUpdateDownloadState.Failed(
                        versionTag = release.tagName,
                        error = "下载内容不是有效的 APK 文件（请检查网络或下载加速前缀）"
                    )
                    return@launch
                }

                val verify = verifyDownloadedFile(partFile, release, proxyPrefix, currentVersion)
                if (!verify.valid) {
                    partFile.delete()
                    _downloadState.value = AppUpdateDownloadState.Failed(
                        versionTag = release.tagName,
                        error = verify.error ?: "安装包 SHA-256 校验失败，请重试"
                    )
                    return@launch
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                _downloadState.value = AppUpdateDownloadState.ReadyToInstall(
                    versionTag = release.tagName,
                    apkPath = targetFile.absolutePath,
                    sha256Verified = verify.sha256Matched
                )
            } catch (e: Exception) {
                partFile.delete()
                if (isActive) {
                    _downloadState.value = AppUpdateDownloadState.Failed(
                        versionTag = release.tagName,
                        error = "下载失败（${e.javaClass.simpleName}）"
                    )
                } else {
                    _downloadState.value = AppUpdateDownloadState.Idle
                }
            }
        }
    }

    fun cleanupOldUpdates(context: Context) {
        val app = context.applicationContext
        val currentVersion = AppSemVer.parse(currentAppVersionName(app))
        scope.launch {
            if (downloadJob?.isActive == true) return@launch
            val dir = updatesDir(app)
            if (!dir.isDirectory) return@launch
            val now = System.currentTimeMillis()
            dir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".part", ignoreCase = true)) {
                    file.delete()
                    return@forEach
                }
                val isExpired = (now - file.lastModified()) > CACHE_MAX_AGE_MS
                val versionInName = Regex("""(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)""").find(file.name)?.groupValues?.get(1)
                val apkVer = AppSemVer.parse(versionInName)
                val isObsolete = currentVersion != null && apkVer != null && apkVer <= currentVersion
                if (isExpired || isObsolete) {
                    file.delete()
                }
            }
        }
    }

    fun launchInstall(activity: Activity, apkFile: File): InstallLaunchResult {
        if (!apkFile.isFile || apkFile.length() <= 0L) return InstallLaunchResult.FILE_MISSING
        if (!activity.packageManager.canRequestPackageInstalls()) {
            return InstallLaunchResult.PERMISSION_REQUIRED
        }
        return runCatching {
            val authority = "${activity.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(activity, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
            InstallLaunchResult.LAUNCHED
        }.getOrElse {
            InstallLaunchResult.ERROR
        }
    }

    fun openUnknownSourcesSettings(activity: Activity): Boolean = runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${activity.packageName}")
        )
        activity.startActivity(intent)
        true
    }.getOrDefault(false)

    fun openUrlInBrowser(activity: Activity, url: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
        true
    }.getOrDefault(false)

    internal fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun hasValidZipHeader(file: File): Boolean = runCatching {
        val header = ByteArray(4)
        FileInputStream(file).use { input ->
            val n = input.read(header)
            n == 4 && AppUpdateCatalog.hasZipMagic(header)
        }
    }.getOrDefault(false)

    private data class VerifyResult(
        val valid: Boolean,
        val sha256Matched: Boolean,
        val error: String? = null
    )

    private fun verifyDownloadedFile(
        file: File,
        release: AppReleaseInfo,
        proxyPrefix: String,
        currentVersion: String
    ): VerifyResult {
        val sumsUrl = release.sha256SumsUrl ?: return VerifyResult(valid = true, sha256Matched = false)
        val userAgent = "$USER_AGENT_PREFIX/$currentVersion"
        val proxiedUrl = AppUpdateCatalog.applyDownloadProxy(sumsUrl, proxyPrefix)
        var resp = httpGetText(proxiedUrl, userAgent, acceptGithubJson = false)
        if ((resp.status != HttpURLConnection.HTTP_OK || resp.body == null) && proxiedUrl != sumsUrl) {
            resp = httpGetText(sumsUrl, userAgent, acceptGithubJson = false)
        }
        val body = resp.body ?: return VerifyResult(valid = true, sha256Matched = false)
        val expectedHash = AppUpdateCatalog.parseSha256Sums(body, release.apkName)
            ?: return VerifyResult(valid = true, sha256Matched = false)
        val actualHash = computeFileSha256(file)
        return if (actualHash.equals(expectedHash, ignoreCase = true)) {
            VerifyResult(valid = true, sha256Matched = true)
        } else {
            VerifyResult(
                valid = false,
                sha256Matched = false,
                error = "安装包 SHA-256 校验不匹配，已取消安装，请重新下载"
            )
        }
    }

    private data class TextResponse(
        val status: Int,
        val body: String? = null,
        val error: String? = null
    )

    private fun httpGetText(urlStr: String, userAgent: String, acceptGithubJson: Boolean): TextResponse {
        return try {
            val conn = openFollowingSafeRedirects(urlStr, userAgent, acceptGithubJson)
                ?: return TextResponse(status = -1, error = "无效的请求地址或重定向被拒绝")
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    TextResponse(status = code, body = body)
                } else {
                    val remaining = conn.getHeaderField("X-RateLimit-Remaining")
                    val errMsg = when {
                        code == 403 && remaining == "0" -> "GitHub API 请求频率受限，请稍后再试或使用浏览器查看"
                        code == 404 -> "暂未找到可下载的 Release 版本"
                        else -> "更新服务返回 HTTP $code"
                    }
                    TextResponse(status = code, error = errMsg)
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            TextResponse(status = -1, error = "连接 GitHub 失败，请检查网络（${e.javaClass.simpleName}）")
        } catch (e: Exception) {
            TextResponse(status = -1, error = "检查更新失败（${e.javaClass.simpleName}）")
        }
    }

    internal data class DownloadFileResult(val ok: Boolean, val error: String? = null)

    internal fun downloadToFile(
        urlStr: String,
        destination: File,
        fallbackTotalBytes: Long,
        userAgent: String,
        isCancelled: () -> Boolean = { false },
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): DownloadFileResult {
        return try {
            val conn = openFollowingSafeRedirects(urlStr, userAgent, acceptGithubJson = false)
                ?: return DownloadFileResult(ok = false, error = "下载地址无效或发生不安全跳转")
            try {
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    return DownloadFileResult(ok = false, error = "下载返回 HTTP $code")
                }
                val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: fallbackTotalBytes
                val buf = ByteArray(16 * 1024)
                var downloaded = 0L
                var lastReportMs = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(destination).use { output ->
                        while (true) {
                            if (isCancelled()) return DownloadFileResult(ok = false, error = "已取消下载")
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 120L || (contentLength > 0L && downloaded >= contentLength)) {
                                lastReportMs = now
                                onProgress(downloaded, contentLength)
                            }
                        }
                        output.flush()
                    }
                }
                if (downloaded <= 0L) {
                    return DownloadFileResult(ok = false, error = "下载的安装包为空")
                }
                onProgress(downloaded, contentLength.takeIf { it > 0L } ?: downloaded)
                DownloadFileResult(ok = true)
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            DownloadFileResult(ok = false, error = "下载中断，请检查网络（${e.javaClass.simpleName}）")
        } catch (e: Exception) {
            DownloadFileResult(ok = false, error = "下载失败（${e.javaClass.simpleName}）")
        }
    }

    private fun openFollowingSafeRedirects(
        initialUrl: String,
        userAgent: String,
        acceptGithubJson: Boolean
    ): HttpURLConnection? {
        var current = runCatching { URL(initialUrl) }.getOrNull() ?: return null
        val initialProtocol = current.protocol.lowercase(Locale.ROOT)
        if (initialProtocol != "https" && initialProtocol != "http") return null

        for (hop in 0..MAX_REDIRECTS) {
            val conn = (current.openConnection() as? HttpURLConnection) ?: return null
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", userAgent)
            if (acceptGithubJson) {
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            } else {
                conn.setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            val isRedirect = code == 301 || code == 302 || code == 303 || code == 307 || code == 308
            if (!isRedirect) {
                return conn
            }
            val location = conn.getHeaderField("Location")?.trim()
            conn.disconnect()
            if (location.isNullOrEmpty() || hop == MAX_REDIRECTS) return null
            val next = runCatching { URL(current, location) }.getOrNull() ?: return null
            val nextProto = next.protocol.lowercase(Locale.ROOT)
            if (nextProto != "https" && nextProto != "http") return null
            // Never allow HTTPS -> HTTP downgrade during redirect
            if (current.protocol.equals("https", ignoreCase = true) && nextProto != "https") return null
            current = next
        }
        return null
    }
}
