package dev.tokenmonitor.widget

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FormattersTest {
    @Test fun formatsExactAndCompactTokens() {
        assertEquals("—", formatTokens(null, compact = false))
        assertEquals("—", formatTokens(null, compact = true))
        assertEquals("0", formatTokens(0L, compact = false))
        assertEquals("0", formatTokens(0L, compact = true))
        assertEquals("999", formatTokens(999L, compact = true))
        assertEquals("12,340", formatTokens(12_340L, compact = false))
        assertEquals("12.3K", formatTokens(12_340L, compact = true))
        assertEquals("26,403,080", formatTokens(26_403_080L, compact = false))
        assertEquals("26.4M", formatTokens(26_403_080L, compact = true))
        assertEquals("946.7M", formatTokens(946_744_128L, compact = true))
        assertEquals("1.25B", formatTokens(1_250_000_000L, compact = true))
    }

    @Test fun formatsMoneyAndShareSafely() {
        assertEquals("—", formatMoney(null))
        assertEquals("$0.00", formatMoney(0.0))
        assertEquals("$17.09", formatMoney(17.09))
        assertEquals("$0.00045", formatMoney(0.00045))
        assertEquals("97.7%", formatShare(25_794_179.0, 26_403_080.0))
        assertEquals("100%", formatShare(10.0, 10.0))
        assertNull(formatShare(0.0, 0.0))
        assertNull(formatShare(null, 100.0))
    }

    @Test fun translatesAllAccountStatusesIncludingNotConfigured() {
        assertEquals("已上报", translateAccountStatus("ok"))
        assertEquals("未配置", translateAccountStatus("notConfigured"))
        assertEquals("未配置", translateAccountStatus("not_configured"))
        assertEquals("未配置", translateAccountStatus("unconfigured"))
        assertEquals("暂不可用", translateAccountStatus("unavailable"))
        assertEquals("读取异常", translateAccountStatus("error"))
        assertEquals("认证失效", translateAccountStatus("expired"))
        assertEquals("认证失效", translateAccountStatus("unauthorized"))
        assertEquals("customState", translateAccountStatus("customState"))
        assertNull(translateAccountStatus(null))
        assertNull(translateAccountStatus("   "))
    }

    @Test fun partitionsSortsAndNamesAccountsWithoutSkippedIndices() {
        val raw = listOf(
            JSONObject("""{"provider":"copilot","status":"notConfigured","windows":[]}"""),
            JSONObject("""{"provider":"minimax","accountLabel":"MiniMax Code","status":"unavailable","windows":[]}"""),
            JSONObject("""{"provider":"opencode","status":"notConfigured","windows":[]}"""),
            JSONObject("""{"provider":"qoder","status":"notConfigured","windows":[]}"""),
            JSONObject("""{"provider":"copilot","status":"notConfigured","windows":[]}"""),
            JSONObject("""{"provider":"workbuddy","accountLabel":"Personal","status":"notConfigured","windows":[]}"""),
            JSONObject("""{"provider":"codex","accountLabel":"Personal","status":"ok","windows":[{"kind":"session","remainingPercent":72},{"kind":"weekly","remainingPercent":31}]}"""),
            JSONObject("""{"provider":"claude","accountLabel":"Max","status":"ok","windows":[{"kind":"session","usedPercent":86}]}""")
        )
        val groups = partitionAccounts(raw)

        // Active accounts sorted by tightest remaining ratio first (claude 14% before codex 31%)
        assertEquals(listOf("claude · Max", "codex · Personal"), groups.active.map { it.title })
        assertEquals(0.14f, groups.active[0].minRemainingRatio!!, 0.001f)
        assertEquals(0.31f, groups.active[1].minRemainingRatio!!, 0.001f)

        // Inactive accounts: unavailable before notConfigured; no skipped global numbering!
        assertEquals(
            listOf(
                "minimax · MiniMax Code",
                "copilot · 账号 1",
                "copilot · 账号 2",
                "opencode",
                "qoder",
                "workbuddy · Personal"
            ),
            groups.inactive.map { it.title }
        )
    }

    @Test fun computesWindowRemainingRatioFromPercentOrNumericLimit() {
        assertEquals(0.72f, windowRemainingRatio(JSONObject("""{"remainingPercent":72}"""))!!, 0.001f)
        assertEquals(0.14f, windowRemainingRatio(JSONObject("""{"usedPercent":86}"""))!!, 0.001f)
        assertEquals(0.30f, windowRemainingRatio(JSONObject("""{"remaining":30,"limit":100}"""))!!, 0.001f)
        assertNull(windowRemainingRatio(JSONObject("""{"kind":"session"}""")))
    }

    @Test fun formatsResetHintWithCountdownWithin24HoursAndNoNegatives() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = Instant.parse("2026-11-30T09:00:00Z").toEpochMilli() // 17:00+08
        assertEquals(
            "17:45 重置 · 约 45 分钟后",
            formatResetHint("2026-11-30T09:45:00Z", now, zone)
        )
        assertEquals(
            "19:30 重置 · 约 2 小时 30 分后",
            formatResetHint("2026-11-30T11:30:00Z", now, zone)
        )
        assertEquals(
            "12-02 17:00 重置",
            formatResetHint("2026-12-02T09:00:00Z", now, zone)
        )
        assertEquals(
            "11-30 16:00 重置",
            formatResetHint("2026-11-30T08:00:00Z", now, zone)
        )
        assertNull(formatResetHint(null, now, zone))
    }

    @Test fun summarizesHistoryUsingActiveDaysOnly() {
        val days = listOf(
            HistoryDay(LocalDate.parse("2026-11-24"), 50_000_000L, 30.0, null),
            HistoryDay(LocalDate.parse("2026-11-25"), 150_000_000L, 90.0, null),
            HistoryDay(LocalDate.parse("2026-11-26"), null, null, null),
            HistoryDay(LocalDate.parse("2026-11-27"), 100_000_000L, 60.0, null)
        )
        val summary = summarizeHistory(days, byCost = false)
        assertEquals(300_000_000.0, summary.total!!, 0.001)
        assertEquals(180.0, summary.totalCost!!, 0.001)
        assertEquals(3, summary.activeDays)
        assertEquals(100_000_000.0, summary.dailyAverage!!, 0.001)
        assertEquals(1, summary.peakIndex)
        assertEquals(3, summary.defaultSelectedIndex)

        val empty = summarizeHistory(listOf(HistoryDay(LocalDate.parse("2026-11-30"), null, null, null)), false)
        assertNull(empty.total)
        assertEquals(0, empty.activeDays)
        assertNull(empty.dailyAverage)
        assertEquals(-1, empty.peakIndex)
        assertEquals(-1, empty.defaultSelectedIndex)
    }

    @Test fun themeIdResolvesAllThreeThemesWithJadeDefault() {
        assertEquals(ThemeId.JADE, ThemeId.fromKey("jade"))
        assertEquals(ThemeId.OBSIDIAN, ThemeId.fromKey("obsidian"))
        assertEquals(ThemeId.SWISS, ThemeId.fromKey("swiss"))
        assertEquals(ThemeId.JADE, ThemeId.fromKey(null))
        assertEquals(ThemeId.JADE, ThemeId.fromKey("unknown"))
    }

    @Test fun classifiesDeviceStatusAsOnlineDelayedOrOfflineAndSummarizes() {
        val ref = Instant.parse("2026-12-01T07:24:00Z").toEpochMilli() // 15:24+08
        val onlineDev = JSONObject("""{"hostname":"SR","stale":false,"receivedAt":"2026-12-01T07:20:00Z"}""")
        val delayedDev = JSONObject("""{"hostname":"Mac","stale":true,"receivedAt":"2026-12-01T06:50:00Z"}""")
        val offlineDev = JSONObject("""{"hostname":"Starapids","stale":true,"receivedAt":"2026-11-30T15:37:00Z"}""")
        val offlineEvenIfNotStale = JSONObject("""{"hostname":"OldPC","stale":false,"receivedAt":"2026-12-01T06:24:00Z"}""")

        assertEquals(DeviceStatus.ONLINE, classifyDeviceStatus(onlineDev, ref))
        assertEquals(DeviceStatus.DELAYED, classifyDeviceStatus(delayedDev, ref))
        assertEquals(DeviceStatus.OFFLINE, classifyDeviceStatus(offlineDev, ref))
        assertEquals(DeviceStatus.OFFLINE, classifyDeviceStatus(offlineEvenIfNotStale, ref))

        assertEquals("等待设备上报", formatDeviceSummary(emptyList(), ref))
        assertEquals("1 台设备在线", formatDeviceSummary(listOf(onlineDev), ref))
        assertEquals("1 台设备离线", formatDeviceSummary(listOf(offlineDev), ref))
        assertEquals("1 台在线 · 1 台离线", formatDeviceSummary(listOf(onlineDev, offlineDev), ref))
        assertEquals("1 台在线 · 1 台延迟 · 1 台离线", formatDeviceSummary(listOf(onlineDev, delayedDev, offlineDev), ref))

        // Sorting puts ONLINE before DELAYED before OFFLINE
        val sorted = sortDevicesByStatus(listOf(offlineDev, delayedDev, onlineDev), ref)
        assertEquals(listOf("SR", "Mac", "Starapids"), sorted.map { it.label("hostname") })
    }
}
