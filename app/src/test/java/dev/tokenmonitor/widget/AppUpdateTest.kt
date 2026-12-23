package dev.tokenmonitor.widget

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.nio.file.Files

class AppUpdateTest {
    private val server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }

    @After
    fun close() = server.shutdown()

    @Test
    fun parsesAndComparesSemVerCorrectly() {
        val v010 = AppSemVer.parse("v0.1.0")
        val plain010 = AppSemVer.parse("0.1.0")
        val v011 = AppSemVer.parse("0.1.1")
        val v0110 = AppSemVer.parse("v0.1.10")
        val alpha1 = AppSemVer.parse("v0.1.1-alpha.1")
        val beta2 = AppSemVer.parse("0.1.1-beta.2")
        val beta10 = AppSemVer.parse("0.1.1-beta.10")
        val meta = AppSemVer.parse("0.1.0+build.42")

        assertNotNull(v010)
        assertEquals(v010, plain010)
        assertEquals(0, v010!!.compareTo(meta!!))
        assertTrue(v011!! > v010)
        assertTrue(v0110!! > v011)
        assertTrue(alpha1!! < beta2!!)
        assertTrue(beta2 < beta10!!)
        assertTrue(beta10 < v011)
        assertTrue(alpha1.isPrerelease)
        assertFalse(v011.isPrerelease)
        assertEquals("0.1.1-beta.2", beta2.normalizedString)

        assertNull(AppSemVer.parse(""))
        assertNull(AppSemVer.parse("nightly"))
        assertNull(AppSemVer.parse("v0.1.0-beta..1"))
    }

    @Test
    fun parsesReleaseListFiltersDraftsPrereleasesAndSelectsSignedApk() {
        val json = """
        [
          {
            "tag_name": "v0.3.0",
            "draft": true,
            "prerelease": false,
            "assets": [
              {"name": "token-monitor-android-0.3.0.apk", "browser_download_url": "https://github.com/Alzeros/token-monitor-android/releases/download/v0.3.0/token-monitor-android-0.3.0.apk", "size": 4500000}
            ]
          },
          {
            "tag_name": "v0.2.0-beta.1",
            "draft": false,
            "prerelease": true,
            "name": "v0.2.0 Beta 1",
            "body": "## Changes\n- Added beta widget",
            "html_url": "https://github.com/Alzeros/token-monitor-android/releases/tag/v0.2.0-beta.1",
            "published_at": "2026-12-20T10:00:00Z",
            "assets": [
              {"name": "token-monitor-android-0.2.0-beta.1.apk", "browser_download_url": "https://github.com/Alzeros/token-monitor-android/releases/download/v0.2.0-beta.1/token-monitor-android-0.2.0-beta.1.apk", "size": 4300000}
            ]
          },
          {
            "tag_name": "v0.1.2",
            "draft": false,
            "prerelease": false,
            "assets": []
          },
          {
            "tag_name": "v0.1.1",
            "draft": false,
            "prerelease": false,
            "name": "v0.1.1",
            "body": "## What's Changed\n* Fix update check",
            "html_url": "https://github.com/Alzeros/token-monitor-android/releases/tag/v0.1.1",
            "published_at": "2026-12-18T08:30:00Z",
            "assets": [
              {"name": "app-debug.apk", "browser_download_url": "https://github.com/Alzeros/token-monitor-android/releases/download/v0.1.1/app-debug.apk", "size": 5700000},
              {"name": "token-monitor-android-0.1.1.apk", "browser_download_url": "https://github.com/Alzeros/token-monitor-android/releases/download/v0.1.1/token-monitor-android-0.1.1.apk", "size": 4406129},
              {"name": "SHA256SUMS.txt", "browser_download_url": "https://github.com/Alzeros/token-monitor-android/releases/download/v0.1.1/SHA256SUMS.txt", "size": 100}
            ]
          }
        ]
        """.trimIndent()

        val stable = AppUpdateCatalog.parseReleaseList(json, includePrerelease = false)
        assertNotNull(stable)
        assertEquals("v0.1.1", stable!!.tagName)
        assertEquals("token-monitor-android-0.1.1.apk", stable.apkName)
        assertEquals(4406129L, stable.apkSizeBytes)
        assertNotNull(stable.sha256SumsUrl)
        assertTrue(stable.isNewerThan("0.1.0"))
        assertFalse(stable.isNewerThan("0.1.1"))

        val withPre = AppUpdateCatalog.parseReleaseList(json, includePrerelease = true)
        assertNotNull(withPre)
        assertEquals("v0.2.0-beta.1", withPre!!.tagName)
        assertTrue(withPre.isPrerelease)

        val roundTripped = AppReleaseInfo.parseCached(stable.encode())
        assertEquals(stable, roundTripped)
    }

    @Test
    fun parsesSha256SumsFormatsAccurately() {
        val hashA = "a".repeat(64)
        val hashB = "B".repeat(64)
        val sums = """
            # checksums
            $hashA  token-monitor-android-0.1.1.apk
            $hashB *./dist/other-file.apk
        """.trimIndent()

        assertEquals(hashA, AppUpdateCatalog.parseSha256Sums(sums, "token-monitor-android-0.1.1.apk"))
        assertEquals("b".repeat(64), AppUpdateCatalog.parseSha256Sums(sums, "other-file.apk"))
        assertNull(AppUpdateCatalog.parseSha256Sums(sums, "missing.apk"))
        assertEquals(hashA, AppUpdateCatalog.parseSha256Sums("$hashA\n", "anything.apk"))
    }

    @Test
    fun normalizesAndAppliesDownloadProxySafely() {
        assertEquals("https://ghfast.top/", AppUpdateCatalog.normalizeProxyPrefix("ghfast.top"))
        assertEquals("https://ghfast.top/", AppUpdateCatalog.normalizeProxyPrefix("  https://ghfast.top/  "))
        assertEquals("https://mirror.example.com/?u={url}", AppUpdateCatalog.normalizeProxyPrefix("https://mirror.example.com/?u={url}"))
        assertNull(AppUpdateCatalog.normalizeProxyPrefix(""))
        assertNull(AppUpdateCatalog.normalizeProxyPrefix("ftp://ghfast.top"))
        assertNull(AppUpdateCatalog.normalizeProxyPrefix("https://user:pass@ghfast.top"))

        val ghApk = "https://github.com/Alzeros/token-monitor-android/releases/download/v0.1.1/token-monitor-android-0.1.1.apk"
        assertEquals(
            "https://ghfast.top/$ghApk",
            AppUpdateCatalog.applyDownloadProxy(ghApk, "ghfast.top")
        )
        assertEquals(
            "https://mirror.example.com/get?target=$ghApk",
            AppUpdateCatalog.applyDownloadProxy(ghApk, "https://mirror.example.com/get?target={url}")
        )
        val nonGh = "https://example.com/app.apk"
        assertEquals(nonGh, AppUpdateCatalog.applyDownloadProxy(nonGh, "https://ghfast.top/"))
    }

    @Test
    fun sanitizesApkFileNamesAndFormatsUtilities() {
        val rel = AppReleaseInfo(
            tagName = "v0.1.1",
            version = AppSemVer(0, 1, 1),
            title = "v0.1.1",
            notes = "## What's Changed\n- **Feature** `A`\n* Fix B\n\n\n\nTail",
            htmlUrl = DEFAULT_RELEASES_PAGE_URL,
            publishedAt = "2026-12-18T08:30:00Z",
            isPrerelease = false,
            apkName = "../../evil/app.exe",
            apkUrl = "https://github.com/Alzeros/token-monitor-android/releases/download/v0.1.1/app.apk",
            apkSizeBytes = 4_406_129L,
            sha256SumsUrl = null
        )
        assertEquals("token-monitor-android-0.1.1.apk", rel.safeApkFileName())
        assertEquals("4.2 MB", AppUpdateCatalog.formatByteSize(rel.apkSizeBytes))
        assertEquals("2026-12-18", AppUpdateCatalog.formatPublishedDate(rel.publishedAt))
        assertEquals("What's Changed\n• Feature A\n• Fix B\n\nTail", AppUpdateCatalog.cleanReleaseNotes(rel.notes))
        assertTrue(AppUpdateCatalog.hasZipMagic(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00)))
        assertFalse(AppUpdateCatalog.hasZipMagic("<html>error</html>".toByteArray()))
    }

    @Test
    fun fetchesLatestReleaseAndHandlesRateLimit() {
        val baseUrl = "http://127.0.0.1:${server.port}/repos/Alzeros/token-monitor-android"
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "tag_name": "v0.1.1",
                  "draft": false,
                  "prerelease": false,
                  "name": "v0.1.1",
                  "body": "Bug fixes",
                  "html_url": "https://github.com/Alzeros/token-monitor-android/releases/tag/v0.1.1",
                  "assets": [
                    {
                      "name": "token-monitor-android-0.1.1.apk",
                      "browser_download_url": "https://github.com/Alzeros/token-monitor-android/releases/download/v0.1.1/token-monitor-android-0.1.1.apk",
                      "size": 12345
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val okRes = AppUpdateClient.fetchLatest(baseUrl, includePrerelease = false, currentVersionName = "0.1.0")
        assertTrue(okRes.ok)
        assertTrue(okRes.hasUpdate)
        assertEquals("v0.1.1", okRes.release?.tagName)
        assertEquals("/repos/Alzeros/token-monitor-android/releases/latest", server.takeRequest().path)

        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .addHeader("X-RateLimit-Remaining", "0")
        )
        val limitedRes = AppUpdateClient.fetchLatest(baseUrl, includePrerelease = false, currentVersionName = "0.1.0")
        assertFalse(limitedRes.ok)
        assertTrue(limitedRes.error.orEmpty().contains("频率受限"))
    }

    @Test
    fun downloadsFileFollowingRedirectAndComputesSha256() {
        val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "fake-apk-content-123456".toByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "/cdn/token-monitor-android-0.1.1.apk")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(payload))
        )

        val tmpFile: File = Files.createTempFile("tm-update-test-", ".apk").toFile()
        try {
            var lastDone = 0L
            val res = AppUpdateClient.downloadToFile(
                urlStr = "http://127.0.0.1:${server.port}/releases/download/v0.1.1/token-monitor-android-0.1.1.apk",
                destination = tmpFile,
                fallbackTotalBytes = payload.size.toLong(),
                userAgent = "TokenMonitorAndroid/0.1.0"
            ) { done, _ ->
                lastDone = done
            }
            assertTrue(res.ok)
            assertEquals(payload.size.toLong(), lastDone)
            assertEquals(payload.size.toLong(), tmpFile.length())
            assertEquals(64, AppUpdateClient.computeFileSha256(tmpFile).length)
            assertEquals("/releases/download/v0.1.1/token-monitor-android-0.1.1.apk", server.takeRequest().path)
            assertEquals("/cdn/token-monitor-android-0.1.1.apk", server.takeRequest().path)
        } finally {
            tmpFile.delete()
        }
    }
}
