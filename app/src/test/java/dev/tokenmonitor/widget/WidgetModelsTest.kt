package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WidgetModelsTest {

    @Test fun classifiesUsageSizeTiersAcrossAllResizeShapes() {
        assertEquals(UsageSizeTier.MINI_1X1, usageSizeTier(widthDp = 72f, heightDp = 64f))
        assertEquals(UsageSizeTier.MINI_1X1, usageSizeTier(widthDp = 114f, heightDp = 107f))
        assertEquals(UsageSizeTier.STACKED_1X2, usageSizeTier(widthDp = 80f, heightDp = 140f))
        assertEquals(UsageSizeTier.COMPACT_2X1, usageSizeTier(widthDp = 115f, heightDp = 64f))
        assertEquals(UsageSizeTier.COMPACT_2X1, usageSizeTier(widthDp = 219f, heightDp = 107f))
        assertEquals(UsageSizeTier.STACKED_2X2, usageSizeTier(widthDp = 160f, heightDp = 140f))
        assertEquals(UsageSizeTier.STRIP_4X1, usageSizeTier(widthDp = 220f, heightDp = 68f))
        assertEquals(UsageSizeTier.STRIP_4X1, usageSizeTier(widthDp = 320f, heightDp = 107f))
        assertEquals(UsageSizeTier.CARD_4X2, usageSizeTier(widthDp = 300f, heightDp = 108f))
        assertEquals(UsageSizeTier.CARD_4X2, usageSizeTier(widthDp = 300f, heightDp = 199f))
        assertEquals(UsageSizeTier.TALL_4X3, usageSizeTier(widthDp = 300f, heightDp = 200f))
    }

    @Test fun classifiesQuotaSizeTiersByHeight() {
        assertEquals(QuotaSizeTier.STRIP_4X1, quotaSizeTier(68f))
        assertEquals(QuotaSizeTier.STRIP_4X1, quotaSizeTier(107f))
        assertEquals(QuotaSizeTier.CARD_4X2, quotaSizeTier(108f))
        assertEquals(QuotaSizeTier.CARD_4X2, quotaSizeTier(199f))
        assertEquals(QuotaSizeTier.CARD_4X3, quotaSizeTier(200f))
        assertEquals(QuotaSizeTier.CARD_4X3, quotaSizeTier(280f))
    }

    @Test fun formatsCompactMoneyForNarrowAndWideContainers() {
        assertEquals("—", formatCompactMoney(null, narrow = true))
        assertEquals("—", formatCompactMoney(null, narrow = false))
        assertEquals("$0.00", formatCompactMoney(0.0, narrow = true))
        assertEquals("$17.09", formatCompactMoney(17.09, narrow = true))
        assertEquals("$999.99", formatCompactMoney(999.99, narrow = true))
        assertEquals("$1,240.00", formatCompactMoney(1240.0, narrow = false))
        assertEquals("$1.2K", formatCompactMoney(1240.0, narrow = true))
        assertEquals("$1K", formatCompactMoney(1000.0, narrow = true))
        assertEquals("$12.5K", formatCompactMoney(12_500.0, narrow = true))
        assertEquals("$105K", formatCompactMoney(105_000.0, narrow = true))
        assertEquals("$1.5M", formatCompactMoney(1_500_000.0, narrow = true))
    }

    @Test fun formatsCompactResetHintWithinAndBeyond24HoursWithoutNegatives() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = Instant.parse("2026-12-01T09:00:00Z").toEpochMilli() // 17:00+08

        assertEquals("17:00 · 约1m", formatCompactResetHint("2026-12-01T09:00:10Z", now, zone))
        assertEquals("17:45 · 约45m", formatCompactResetHint("2026-12-01T09:45:00Z", now, zone))
        assertEquals("19:00 · 约2h", formatCompactResetHint("2026-12-01T11:00:00Z", now, zone))
        assertEquals("19:30 · 约2h30m", formatCompactResetHint("2026-12-01T11:30:00Z", now, zone))
        assertEquals("05:30 · 约12h", formatCompactResetHint("2026-12-01T21:30:00Z", now, zone))
        assertEquals("12-02 17:00 重置", formatCompactResetHint("2026-12-02T09:00:00Z", now, zone))
        assertEquals("12-01 16:00 重置", formatCompactResetHint("2026-12-01T08:00:00Z", now, zone))
        assertNull(formatCompactResetHint(null, now, zone))
        assertNull(formatCompactResetHint("invalid", now, zone))
    }

    @Test fun expiresWidgetRefreshingFlagAfter15Seconds() {
        val start = 1_700_000_000_000L
        assertFalse(isWidgetRefreshing(0L, start))
        assertTrue(isWidgetRefreshing(start, start))
        assertTrue(isWidgetRefreshing(start, start + 14_999L))
        assertFalse(isWidgetRefreshing(start, start + 15_000L))
        assertFalse(isWidgetRefreshing(start + 1_000L, start))
    }

    @Test fun buildsUsageSnapshotFromDashboardAndFallsBackToLegacyData() {
        val sample = """{
            "periods": {
                "today": {"totalTokens": 26403080, "costUsd": 17.09},
                "month": {"totalTokens": 412800000, "costUsd": 286.4},
                "allTime": {"totalTokens": 1250000000, "costUsd": 910.5}
            }
        }"""
        val dashboard = Dashboard.parse(sample)
        val legacy = WidgetData(Usage(1L, 2L), 1_700_000_000_000L, "")

        val snap = buildUsageWidgetSnapshot(
            isConfigured = true,
            dashboard = dashboard,
            legacy = legacy,
            refreshingSince = 1_700_000_005_000L,
            nowMillis = 1_700_000_010_000L
        )
        assertTrue(snap.isConfigured)
        assertTrue(snap.isRefreshing)
        assertEquals(26_403_080L, snap.today.tokens)
        assertEquals(17.09, snap.today.costUsd!!, 0.001)
        assertEquals(412_800_000L, snap.month.tokens)
        assertEquals(286.4, snap.month.costUsd!!, 0.001)
        assertEquals(1_250_000_000L, snap.allTime.tokens)
        assertEquals(910.5, snap.allTime.costUsd!!, 0.001)

        // Legacy fallback when dashboard JSON is absent
        val fallback = buildUsageWidgetSnapshot(
            isConfigured = true,
            dashboard = null,
            legacy = WidgetData(Usage(1234L, 56789L), 1_700_000_000_000L, "连接 Hub 失败"),
            refreshingSince = 0L,
            nowMillis = 1_700_000_010_000L
        )
        assertEquals(1234L, fallback.today.tokens)
        assertNull(fallback.today.costUsd)
        assertEquals(56789L, fallback.month.tokens)
        assertNull(fallback.allTime.tokens)
        assertEquals("连接 Hub 失败", fallback.errorMessage)
        assertFalse(fallback.isRefreshing)
    }

    @Test fun buildsQuotaSnapshotSortingAccountsAndWindowsByTightestRatio() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = Instant.parse("2026-12-01T09:00:00Z").toEpochMilli()
        val json = """{
            "periods": {"today": {"totalTokens": 100}, "month": {"totalTokens": 200}},
            "limits": {
                "providers": [
                    {"provider": "copilot", "status": "notConfigured", "windows": []},
                    {"provider": "codex", "accountLabel": "Personal", "planLabel": "Pro", "status": "ok", "windows": [
                        {"kind": "session", "remainingPercent": 74, "resetsAt": "2026-12-01T13:00:00Z"}
                    ]},
                    {"provider": "claude", "accountLabel": "Work", "planLabel": "Max", "status": "ok", "stale": true, "windows": [
                        {"kind": "weekly", "remainingPercent": 46, "resetsAt": "2026-12-04T00:00:00Z"},
                        {"kind": "session", "usedPercent": 82, "resetsAt": "2026-12-01T11:30:00Z"}
                    ]}
                ]
            }
        }"""
        val snap = buildQuotaWidgetSnapshot(
            isConfigured = true,
            dashboard = Dashboard.parse(json),
            updatedMillis = now,
            errorMessage = "",
            refreshingSince = 0L,
            nowMillis = now,
            zone = zone
        )

        assertEquals(2, snap.activeAccounts.size)
        assertEquals(1, snap.inactiveCount)
        // Claude (min 18%) comes before Codex (74%)
        val first = snap.activeAccounts[0]
        assertEquals("claude · Work", first.title)
        assertEquals("claude", first.brand.iconKey)
        assertTrue(first.stale)
        // Inside Claude, session (18%) sorted ahead of weekly (46%)
        assertEquals(listOf("会话额度", "每周额度"), first.windows.map { it.label })
        assertEquals("剩 18%", first.windows[0].remainingText)
        assertEquals(WidgetMetricLevel.ERROR, first.windows[0].level)
        assertEquals("19:30 · 约2h30m", first.windows[0].compactReset)
        assertEquals(WidgetMetricLevel.WARN, first.windows[1].level)
        assertEquals("12-04 08:00 重置", first.windows[1].compactReset)

        val second = snap.activeAccounts[1]
        assertEquals("codex · Personal", second.title)
        assertEquals(WidgetMetricLevel.OK, second.windows[0].level)
    }

    @Test fun selectsQuotaCardsWithinVerticalUnitBudgetPerTier() {
        fun win(label: String, pct: Float) =
            QuotaWindowItem(label, "剩 ${(pct * 100).toInt()}%", pct, metricLevelForRatio(pct), null)

        fun acc(name: String, vararg wins: QuotaWindowItem) =
            QuotaAccountCard(name, BrandCatalog.forProvider(name), "Pro", false, wins.toList())

        val singleMulti = listOf(acc("claude", win("w1", 0.1f), win("w2", 0.3f), win("w3", 0.7f), win("w4", 0.9f)))
        // STRIP_4X1 -> 1 account, 1 window
        val strip = selectQuotaCards(singleMulti, QuotaSizeTier.STRIP_4X1)
        assertEquals(1, strip.size)
        assertEquals(listOf("w1"), strip[0].windows.map { it.label })

        // CARD_4X2 with 1 account -> up to 3 windows
        val single4x2 = selectQuotaCards(singleMulti, QuotaSizeTier.CARD_4X2)
        assertEquals(1, single4x2.size)
        assertEquals(listOf("w1", "w2", "w3"), single4x2[0].windows.map { it.label })

        // CARD_4X2 with 2 accounts (2 wins + 2 wins) -> acc1 gets 2 wins (3u), acc2 gets 1 win (2u) = 5u
        val twoMulti = listOf(
            acc("claude", win("c1", 0.15f), win("c2", 0.45f)),
            acc("codex", win("x1", 0.60f), win("x2", 0.80f))
        )
        val two4x2 = selectQuotaCards(twoMulti, QuotaSizeTier.CARD_4X2)
        assertEquals(2, two4x2.size)
        assertEquals(listOf("c1", "c2"), two4x2[0].windows.map { it.label })
        assertEquals(listOf("x1"), two4x2[1].windows.map { it.label })

        // CARD_4X2 with 2 accounts (1 win + 2 wins) -> acc1 gets 1 win (2u), acc2 gets 2 wins (3u) = 5u
        val onePlusTwo = listOf(
            acc("claude", win("c1", 0.15f)),
            acc("codex", win("x1", 0.60f), win("x2", 0.80f))
        )
        val onePlusTwo4x2 = selectQuotaCards(onePlusTwo, QuotaSizeTier.CARD_4X2)
        assertEquals(listOf("c1"), onePlusTwo4x2[0].windows.map { it.label })
        assertEquals(listOf("x1", "x2"), onePlusTwo4x2[1].windows.map { it.label })

        // CARD_4X3 (9u) with 4 accounts (2+2+2+1 wins) -> 3 accounts x 2 wins = 9u cleanly, 4th omitted
        val fourAccs = listOf(
            acc("claude", win("c1", 0.10f), win("c2", 0.40f)),
            acc("codex", win("x1", 0.50f), win("x2", 0.70f)),
            acc("copilot", win("p1", 0.65f), win("p2", 0.85f)),
            acc("qoder", win("q1", 0.90f))
        )
        val res4x3 = selectQuotaCards(fourAccs, QuotaSizeTier.CARD_4X3)
        assertEquals(listOf("claude", "codex", "copilot"), res4x3.map { it.title })
        assertEquals(listOf(2, 2, 2), res4x3.map { it.windows.size })

        // CARD_4X3 with 4 single-window accounts -> all 4 fit (4 * 2u = 8u <= 9u)
        val fourSingle = listOf(
            acc("claude", win("c1", 0.10f)),
            acc("codex", win("x1", 0.50f)),
            acc("copilot", win("p1", 0.65f)),
            acc("qoder", win("q1", 0.90f))
        )
        val res4x3Single = selectQuotaCards(fourSingle, QuotaSizeTier.CARD_4X3)
        assertEquals(4, res4x3Single.size)
    }

    @Test fun parsesAndResolvesIndependentWidgetThemeMode() {
        assertEquals(WidgetThemeMode.FOLLOW_APP, WidgetThemeMode.fromKey(null))
        assertEquals(WidgetThemeMode.FOLLOW_APP, WidgetThemeMode.fromKey("follow"))
        assertEquals(WidgetThemeMode.FOLLOW_APP, WidgetThemeMode.fromKey("unknown"))
        assertEquals(WidgetThemeMode.JADE, WidgetThemeMode.fromKey("jade"))
        assertEquals(WidgetThemeMode.OBSIDIAN, WidgetThemeMode.fromKey("obsidian"))
        assertEquals(WidgetThemeMode.SWISS, WidgetThemeMode.fromKey("swiss"))

        // FOLLOW_APP mirrors whatever the App theme is
        assertEquals(ThemeId.JADE, resolveWidgetTheme(ThemeId.JADE, WidgetThemeMode.FOLLOW_APP))
        assertEquals(ThemeId.OBSIDIAN, resolveWidgetTheme(ThemeId.OBSIDIAN, WidgetThemeMode.FOLLOW_APP))
        assertEquals(ThemeId.SWISS, resolveWidgetTheme(ThemeId.SWISS, WidgetThemeMode.FOLLOW_APP))

        // Explicit widget theme stays independent of App theme
        assertEquals(ThemeId.OBSIDIAN, resolveWidgetTheme(ThemeId.SWISS, WidgetThemeMode.OBSIDIAN))
        assertEquals(ThemeId.JADE, resolveWidgetTheme(ThemeId.OBSIDIAN, WidgetThemeMode.JADE))
        assertEquals(ThemeId.SWISS, resolveWidgetTheme(ThemeId.JADE, WidgetThemeMode.SWISS))
    }

    @Test fun buildsCustomPeriodItemsForUsageWidgetIncludingRollingHistory() {
        val dash = Dashboard.parse(
            """{"periods":{"today":{"totalTokens":500,"costUsd":1.2},"month":{"totalTokens":500,"costUsd":1.2},"allTime":{"totalTokens":9000,"costUsd":20.0}}}"""
        )
        val hist = History.parse(
            """{"daily":[
                {"date":"2026-11-28","tokens":1500,"cost":3.0},
                {"date":"2026-12-01","tokens":400,"cost":1.0}
            ]}"""
        )
        val today = java.time.LocalDate.parse("2026-12-01")
        val legacy = WidgetData(Usage(500L, 500L), 1000L, "")

        // Single-period today-only
        val single = buildUsageWidgetSnapshot(
            isConfigured = true,
            dashboard = dash,
            legacy = legacy,
            refreshingSince = 0L,
            history = hist,
            selectedPeriods = listOf(OverviewPeriod.TODAY),
            todayDate = today
        )
        assertEquals(1, single.items.size)
        assertEquals("今日", single.items[0].label)
        assertEquals(500L, single.items[0].tokens)

        // 3-period with rolling 7d reconciled with fresher stats today (1500 + 500 = 2000)
        val multi = buildUsageWidgetSnapshot(
            isConfigured = true,
            dashboard = dash,
            legacy = legacy,
            refreshingSince = 0L,
            history = hist,
            selectedPeriods = listOf(OverviewPeriod.TODAY, OverviewPeriod.LAST_7D, OverviewPeriod.ALL_TIME),
            todayDate = today
        )
        assertEquals(listOf("今日", "近7天", "累计"), multi.items.map { it.label })
        assertEquals(2000L, multi.items[1].tokens)
        assertEquals(4.2, multi.items[1].costUsd!!, 0.0001)
        assertEquals(9000L, multi.items[2].tokens)
    }

    @Test fun computesSingleRowWidgetInsetsAndPrevents2x1SixCharTruncation() {
        assertTrue(singleRowWidgetInsetDp(UsageSizeTier.MINI_1X1, alignToIcon = false).isZero)
        val inset1x1 = singleRowWidgetInsetDp(UsageSizeTier.MINI_1X1, alignToIcon = true)
        assertTrue(inset1x1.bottomDp >= 16)
        assertTrue(inset1x1.startDp > 0 && inset1x1.endDp > 0)
        assertTrue(singleRowWidgetInsetDp(UsageSizeTier.COMPACT_2X1, alignToIcon = true).bottomDp >= 14)
        assertTrue(singleRowWidgetInsetDp(UsageSizeTier.STACKED_1X2, alignToIcon = true).isZero)
        assertTrue(singleRowWidgetInsetDp(UsageSizeTier.CARD_4X2, alignToIcon = true).isZero)

        // 6-char tokens like "688.9M" use <= 13sp in 2x1 so they do not ellipsize
        assertTrue(usageTokenFontSizeSp("688.9M", UsageSizeTier.COMPACT_2X1) <= 13)
        assertTrue(usageTokenFontSizeSp("91.2M", UsageSizeTier.MINI_1X1, alignedCompact = true) <= 14)
    }

    @Test fun resolvesAllEightAppAndWidgetThemesWithFiveLevelHeatmapRamps() {
        assertEquals(8, ThemeId.entries.size)
        assertEquals(9, WidgetThemeMode.entries.size)
        for (themeId in ThemeId.entries) {
            assertEquals(themeId, ThemeId.fromKey(themeId.key))
            val palette = AppThemes.of(themeId)
            assertEquals(themeId, palette.id)
            assertEquals(5, palette.heatmapLevels.size)
            val solid = WidgetThemes.of(themeId, translucent = false)
            val glass = WidgetThemes.of(themeId, translucent = true)
            assertTrue(solid.outerBgRes != glass.outerBgRes)
            val mode = WidgetThemeMode.fromKey(themeId.key)
            assertEquals(themeId, resolveWidgetTheme(ThemeId.JADE, mode))
        }
        assertEquals(ThemeId.AURORA, resolveWidgetTheme(ThemeId.AURORA, WidgetThemeMode.FOLLOW_APP))
    }
}
