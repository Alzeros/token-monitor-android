package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OverviewPeriodsTest {

    private val dashboardSample = Dashboard.parse(
        """{
            "periods": {
                "today": {
                    "totalTokens": 5000,
                    "costUsd": 1.5,
                    "unpricedTokens": 100,
                    "clients": {"codex": 5000},
                    "models": {"gpt-5": 5000}
                },
                "month": {
                    "totalTokens": 5000,
                    "costUsd": 1.5,
                    "clients": {"codex": 5000},
                    "models": {"gpt-5": 5000}
                },
                "allTime": {
                    "totalTokens": 90000,
                    "costUsd": 25.0,
                    "clients": {"claude": 60000, "codex": 30000},
                    "models": {"claude-opus": 60000}
                }
            }
        }"""
    )

    @Test
    fun resolvesNativePeriodsWithLegacyFallback() {
        val today = LocalDate.parse("2026-12-01")
        val snapToday = resolveOverviewPeriod(OverviewPeriod.TODAY, dashboardSample, null, null, today)
        assertEquals(5000L, snapToday.tokens)
        assertEquals(1.5, snapToday.costUsd!!, 0.0001)
        assertEquals(100L, snapToday.unpricedTokens)

        val snapLegacy = resolveOverviewPeriod(OverviewPeriod.MONTH, null, null, Usage(10L, 200L), today)
        assertEquals(200L, snapLegacy.tokens)
        assertNull(snapLegacy.costUsd)
    }

    @Test
    fun sumsRollingWindowsAndReconcilesFresherStatsToday() {
        val today = LocalDate.parse("2026-12-01")
        // History has stale today (2000 tokens, $0.5) while stats today has fresher 5000 tokens, $1.5
        val history = History.parse(
            """{"daily":[
                {"date":"2026-11-20","tokens":10000,"cost":3.0},
                {"date":"2026-11-28","tokens":3000,"cost":1.0},
                {"date":"2026-11-30","tokens":4000,"cost":1.2},
                {"date":"2026-12-01","tokens":2000,"cost":0.5}
            ]}"""
        )

        val snap7 = resolveOverviewPeriod(OverviewPeriod.LAST_7D, dashboardSample, history, null, today)
        // 11-28 (3000) + 11-30 (4000) + reconciled 12-01 (5000) = 12000
        assertEquals(12000L, snap7.tokens)
        assertEquals(3.7, snap7.costUsd!!, 0.0001)
        assertEquals(100L, snap7.unpricedTokens)
        assertEquals(3, snap7.activeDays)
        assertEquals(7, snap7.windowDays)
        assertEquals(4000.0, snap7.dailyAverageTokens!!, 0.01)
        assertTrue(snap7.hasHistoryData)

        val snap30 = resolveOverviewPeriod(OverviewPeriod.LAST_30D, dashboardSample, history, null, today)
        // 11-20 (10000) + 12000 = 22000
        assertEquals(22000L, snap30.tokens)
        assertEquals(6.7, snap30.costUsd!!, 0.0001)
        assertEquals(4, snap30.activeDays)
        assertEquals(30, snap30.windowDays)
    }

    @Test
    fun rollingWindowHandlesMissingHistoryGracefully() {
        val today = LocalDate.parse("2026-12-01")
        val snapNoData = resolveOverviewPeriod(OverviewPeriod.LAST_7D, null, null, null, today)
        assertNull(snapNoData.tokens)
        assertNull(snapNoData.costUsd)
        assertEquals(0, snapNoData.activeDays)
        assertFalse(snapNoData.hasHistoryData)

        // When history is null but stats today exists, rolling still reflects today cleanly
        val snapTodayOnly = resolveOverviewPeriod(OverviewPeriod.LAST_7D, dashboardSample, null, null, today)
        assertEquals(5000L, snapTodayOnly.tokens)
        assertEquals(1.5, snapTodayOnly.costUsd!!, 0.0001)
        assertEquals(1, snapTodayOnly.activeDays)
    }

    @Test
    fun mapsCrossPeriodTargetsAndTopSourcesFallback() {
        assertEquals(OverviewPeriod.MONTH, crossPeriodTarget(OverviewPeriod.TODAY))
        assertEquals(OverviewPeriod.LAST_30D, crossPeriodTarget(OverviewPeriod.LAST_7D))
        assertEquals(OverviewPeriod.TODAY, crossPeriodTarget(OverviewPeriod.LAST_30D))
        assertEquals(OverviewPeriod.TODAY, crossPeriodTarget(OverviewPeriod.MONTH))
        assertEquals(OverviewPeriod.LAST_30D, crossPeriodTarget(OverviewPeriod.ALL_TIME))

        // Native period keeps exact heading without fallback suffix
        val nativeSources = resolveTopSourcesPeriod(OverviewPeriod.TODAY, dashboardSample)
        assertEquals(OverviewPeriod.TODAY, nativeSources.targetPeriod)
        assertEquals("用量分布", nativeSources.heading)

        // Rolling period with perClient/perModel history resolves true 7d/30d rankings
        val historyWithBreakdowns = History.parse(
            """{"daily":[
                {"date":"2026-11-28","tokens":3000,"cost":1.0,
                    "perClient":{"claude":{"tokens":2000,"cost":0.7},"codex":{"tokens":1000,"cost":0.3}},
                    "perModel":{"claude-opus":{"tokens":2000,"cost":0.7},"gpt-5":{"tokens":1000,"cost":0.3}}},
                {"date":"2026-12-01","tokens":2000,"cost":0.5,
                    "perClient":{"codex":{"tokens":2000,"cost":0.5}},
                    "perModel":{"gpt-5":{"tokens":2000,"cost":0.5}}}
            ]}"""
        )
        val today = LocalDate.parse("2026-12-01")
        // Reconciles fresher stats today (codex 5000, $1.5) over stale history today (codex 2000, $0.5)
        val rollingJson = resolveRankingPeriodJson(OverviewPeriod.LAST_7D, dashboardSample, historyWithBreakdowns, today)!!
        val clientRows = rollingJson.rankings(models = false, byCost = false)
        assertEquals(listOf("codex", "claude"), clientRows.map { it.name })
        assertEquals(6000L, clientRows[0].tokens)
        assertEquals(2000L, clientRows[1].tokens)
        val modelRows = rollingJson.rankings(models = true, byCost = false)
        assertEquals(listOf("gpt-5", "claude-opus"), modelRows.map { it.name })
        assertEquals(6000L, modelRows[0].tokens)

        val trueRollingSources = resolveTopSourcesPeriod(OverviewPeriod.LAST_7D, dashboardSample, historyWithBreakdowns, today)
        assertEquals(OverviewPeriod.LAST_7D, trueRollingSources.targetPeriod)
        assertEquals("用量分布", trueRollingSources.heading)

        // Rolling period falls back to allTime when neither history nor month has rankings
        val emptyMonthDash = Dashboard.parse(
            """{"periods":{"today":{"totalTokens":0},"month":{"totalTokens":0},"allTime":{"totalTokens":800,"clients":{"codex":800}}}}"""
        )
        val rollingFallback = resolveTopSourcesPeriod(OverviewPeriod.LAST_30D, emptyMonthDash, null, today)
        assertEquals(OverviewPeriod.ALL_TIME, rollingFallback.targetPeriod)
        assertEquals("用量分布（累计口径）", rollingFallback.heading)
    }

    @Test
    fun resolvesPerDeviceRollingMetricsAndAlignedTrendSeries() {
        val today = LocalDate.parse("2026-12-01")
        val devJson = org.json.JSONObject(
            """{"deviceId":"mac","hostname":"Mac","periods":{"today":{"totalTokens":500,"costUsd":1.0},"month":{"totalTokens":500,"costUsd":1.0}}}"""
        )
        val devHist = DeviceHistory.parse(
            """{"devices":[{"deviceId":"mac","history":{"daily":[
                {"date":"2026-11-28","tokens":1500,"cost":3.0},
                {"date":"2026-12-01","tokens":200,"cost":0.4}
            ]}}]}"""
        )
        // Reconciles fresher device stats today (500, $1.0) over stale history today (200, $0.4)
        val m7 = resolveDevicePeriodMetrics(devJson, OverviewPeriod.LAST_7D, devHist, today)
        assertEquals(2000L, m7.tokens)
        assertEquals(4.0, m7.costUsd!!, 0.0001)

        // Trend periods align with enabled periods (excluding TODAY) with 7d/30d fallback when only TODAY enabled
        assertEquals(
            listOf(OverviewPeriod.LAST_7D, OverviewPeriod.ALL_TIME),
            trendPeriodsFor(listOf(OverviewPeriod.TODAY, OverviewPeriod.LAST_7D, OverviewPeriod.ALL_TIME))
        )
        assertEquals(
            listOf(OverviewPeriod.LAST_7D, OverviewPeriod.LAST_30D),
            trendPeriodsFor(listOf(OverviewPeriod.TODAY))
        )

        val hist = History.parse(
            """{
                "daily":[{"date":"2026-12-01","tokens":400,"cost":1.2}],
                "monthly":[{"month":"2026-11","tokens":8000,"cost":22.0},{"month":"2026-12","tokens":400,"cost":1.2}]
            }"""
        )
        val monthSeries = buildTrendSeries(OverviewPeriod.MONTH, hist, today)
        assertEquals(1, monthSeries.points.size)
        assertEquals("本月总计", monthSeries.totalLabel)
        val allSeries = buildTrendSeries(OverviewPeriod.ALL_TIME, hist, today)
        assertTrue(allSeries.isMonthly)
        assertEquals(2, allSeries.points.size)
        assertEquals("活跃月均", allSeries.averageLabel)
    }

    @Test
    fun buildsDistributionSlicesShowingAllFourItemsOrTopThreePlusOther() {
        val fourItems = listOf(
            RankRow("antigravity", 340L, 1.0, null),
            RankRow("claude", 290L, 0.9, null),
            RankRow("codex", 210L, 0.7, null),
            RankRow("workbuddy", 160L, 0.5, null)
        )
        val fourSlices = buildDistributionSlices(fourItems, topLimit = 3) { BrandCatalog.formatClientName(it) }
        assertEquals(listOf("Antigravity", "Claude", "Codex", "WorkBuddy"), fourSlices.map { it.label })
        assertEquals(listOf("antigravity", "claude", "codex", "workbuddy"), fourSlices.map { it.rawName })
        assertTrue(fourSlices.none { it.isOther })
        assertEquals(1.0, fourSlices.sumOf { it.ratio.toDouble() }, 0.001)

        val fiveItems = fourItems + RankRow("mcode", 50L, 0.1, null)
        val fiveSlices = buildDistributionSlices(fiveItems, topLimit = 3) { BrandCatalog.formatClientName(it) }
        assertEquals(listOf("Antigravity", "Claude", "Codex", "其他 2 项"), fiveSlices.map { it.label })
        assertEquals(listOf("antigravity", "claude", "codex", null), fiveSlices.map { it.rawName })
        assertTrue(fiveSlices.last().isOther)
        assertEquals(210L, fiveSlices.last().tokens)
    }

    @Test
    fun buildsPeriodAwareOverviewTrendAcrossAllPeriods() {
        val today = LocalDate.parse("2026-12-03")
        val hist = History.parse(
            """{
                "daily":[
                    {"date":"2026-11-20","tokens":12000,"cost":3.0},
                    {"date":"2026-11-29","tokens":8000,"cost":2.0},
                    {"date":"2026-12-02","tokens":4000,"cost":1.0},
                    {"date":"2026-12-03","tokens":2000,"cost":0.5}
                ],
                "monthly":[
                    {"month":"2026-11","tokens":20000,"cost":5.0},
                    {"month":"2026-12","tokens":3000,"cost":0.8}
                ]
            }"""
        )

        // TODAY: 7-day context highlighting today (index 6) and reconciling fresher stats today (5000 vs 4000 yesterday = +25%)
        val todayTrend = buildOverviewTrend(OverviewPeriod.TODAY, dashboardSample, hist, today)
        assertEquals("今日对比 · 近 7 天", todayTrend.title)
        assertEquals("较昨日 +25%", todayTrend.badgeText)
        assertTrue(todayTrend.badgeAccent)
        assertEquals(7, todayTrend.values.size)
        assertEquals(6, todayTrend.highlightIndex)
        assertEquals(5000.0, todayTrend.values.last()!!, 0.01)
        assertEquals("今日", todayTrend.endLabel)
        assertEquals(OverviewPeriod.LAST_7D, todayTrend.targetTrendPeriod)

        // LAST_7D: 7 bars, highlights peak (11-29 = 8000 at index 2)
        val trend7 = buildOverviewTrend(OverviewPeriod.LAST_7D, dashboardSample, hist, today)
        assertEquals("近 7 天走势", trend7.title)
        assertEquals(7, trend7.values.size)
        assertEquals(2, trend7.highlightIndex)
        assertTrue(trend7.badgeText!!.startsWith("峰值 11-29"))
        assertEquals(OverviewPeriod.LAST_7D, trend7.targetTrendPeriod)

        // LAST_30D: 30 bars, highlights 11-20 (12000)
        val trend30 = buildOverviewTrend(OverviewPeriod.LAST_30D, dashboardSample, hist, today)
        assertEquals("近 30 天走势", trend30.title)
        assertEquals(30, trend30.values.size)
        assertTrue(trend30.badgeText!!.startsWith("峰值 11-20"))
        assertEquals(OverviewPeriod.LAST_30D, trend30.targetTrendPeriod)

        // MONTH: 3 days (12-01..12-03), highlights today (5000)
        val trendMonth = buildOverviewTrend(OverviewPeriod.MONTH, dashboardSample, hist, today)
        assertEquals("本月走势", trendMonth.title)
        assertEquals(3, trendMonth.values.size)
        assertEquals(2, trendMonth.highlightIndex)
        assertEquals(OverviewPeriod.MONTH, trendMonth.targetTrendPeriod)

        // ALL_TIME: monthly bars, reconciles current month 2026-12 to stats month (5000 > 3000), highlights 2026-11 (20000)
        val trendAll = buildOverviewTrend(OverviewPeriod.ALL_TIME, dashboardSample, hist, today)
        assertEquals("月度走势", trendAll.title)
        assertEquals(2, trendAll.values.size)
        assertEquals(5000.0, trendAll.values[1]!!, 0.01)
        assertEquals(0, trendAll.highlightIndex)
        assertTrue(trendAll.badgeText!!.startsWith("峰值 26-11"))
        assertEquals(OverviewPeriod.ALL_TIME, trendAll.targetTrendPeriod)

        // Empty history gracefully reports hasData = false
        val emptyTrend = buildOverviewTrend(OverviewPeriod.LAST_7D, dashboardSample, null, today)
        assertFalse(emptyTrend.hasData)
    }

    @Test
    fun rankingFoldBadgeLabelUsesConsistentCacheMetricForModelsAndModelCountForVendors() {
        // Models always show cache rate regardless of single/multi-source merging
        assertEquals("缓存 92%", rankingFoldBadgeLabel(RankDimension.MODELS, memberCount = 0, cacheHitPct = 92))
        assertEquals("缓存 95%", rankingFoldBadgeLabel(RankDimension.MODELS, memberCount = 1, cacheHitPct = 95))
        assertEquals("缓存 88%", rankingFoldBadgeLabel(RankDimension.MODELS, memberCount = 3, cacheHitPct = 88))
        assertEquals("缓存 0%", rankingFoldBadgeLabel(RankDimension.MODELS, memberCount = 1, cacheHitPct = 0))
        assertEquals("明细", rankingFoldBadgeLabel(RankDimension.MODELS, memberCount = 2, cacheHitPct = null))

        // Tools follow the same cache rate convention
        assertEquals("缓存 90%", rankingFoldBadgeLabel(RankDimension.TOOLS, memberCount = 0, cacheHitPct = 90))
        assertEquals("明细", rankingFoldBadgeLabel(RankDimension.TOOLS, memberCount = 0, cacheHitPct = null))

        // Vendors consistently show model count
        assertEquals("4 个模型", rankingFoldBadgeLabel(RankDimension.VENDORS, memberCount = 4, cacheHitPct = 91))
    }

    @Test
    fun ignoresStaleDeviceTodayAndMonthSnapshotsAcrossLocalDates() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val today = LocalDate.parse("2026-12-23")

        // Offline device last reported 2026-12-20 23:50+08 (2026-12-20T15:50:00Z)
        val staleTodayDev = org.json.JSONObject(
            """{
                "deviceId":"starapids",
                "hostname":"Starapids",
                "receivedAt":"2026-12-20T15:50:00Z",
                "periods":{
                    "today":{"totalTokens":400300000,"costUsd":148.81,"unpricedTokens":500,"models":{"gpt-5":400300000}},
                    "month":{"totalTokens":900000000,"costUsd":300.0},
                    "allTime":{"totalTokens":1500000000,"costUsd":500.0}
                }
            }"""
        )
        val devHist = DeviceHistory.parse(
            """{"devices":[{
                "deviceId":"starapids",
                "periods":{
                    "today":{"totalTokens":400300000,"costUsd":148.81},
                    "month":{"totalTokens":900000000,"costUsd":300.0},
                    "allTime":{"totalTokens":1500000000,"costUsd":500.0}
                },
                "history":{"daily":[
                    {"date":"2026-12-20","tokens":400300000,"cost":148.81}
                ]}
            }]}"""
        )

        // TODAY is stale -> null tokens/cost, periodStale = true, zero unpricedTokens
        val mToday = resolveDevicePeriodMetrics(staleTodayDev, OverviewPeriod.TODAY, devHist, today, zone = zone)
        assertTrue(mToday.periodStale)
        assertNull(mToday.tokens)
        assertNull(mToday.costUsd)
        assertEquals(0L, mToday.unpricedTokens)

        // LAST_7D must NOT inject 12-20's stale today snapshot into 12-23
        val m7 = resolveDevicePeriodMetrics(staleTodayDev, OverviewPeriod.LAST_7D, devHist, today, zone = zone)
        assertFalse(m7.periodStale)
        assertEquals(400300000L, m7.tokens)
        assertEquals(148.81, m7.costUsd!!, 0.0001)

        // MONTH (still 2026-12) and ALL_TIME stay fresh
        val mMonth = resolveDevicePeriodMetrics(staleTodayDev, OverviewPeriod.MONTH, devHist, today, zone = zone)
        assertFalse(mMonth.periodStale)
        assertEquals(900000000L, mMonth.tokens)

        val mAll = resolveDevicePeriodMetrics(staleTodayDev, OverviewPeriod.ALL_TIME, devHist, today, zone = zone)
        assertFalse(mAll.periodStale)
        assertEquals(1500000000L, mAll.tokens)

        // Single-device dashboard strips stale today (from both device & deviceHistory) so rankings/trend/heatmap stay clean
        val filteredDash = DeviceHistory.dashboardFor(staleTodayDev, devHist, "starapids", today, zone)!!
        assertNull(filteredDash.period("today"))
        assertNotNull(filteredDash.period("month"))
        assertNotNull(filteredDash.period("allTime"))
        assertNull(statsTodayHistoryDay(filteredDash, today))
        val trend7 = buildOverviewTrend(OverviewPeriod.TODAY, filteredDash, devHist.historyFor("starapids"), today)
        assertNull(trend7.values.last())
        assertEquals(400300000.0, trend7.values[3]!!, 0.01)

        // Device last reported in previous month (2026-11-30 23:50+08) -> BOTH today & month are stale, allTime stays fresh
        val prevMonthDev = org.json.JSONObject(
            """{
                "deviceId":"old",
                "hostname":"OldPC",
                "receivedAt":"2026-11-30T15:50:00Z",
                "periods":{
                    "today":{"totalTokens":100,"costUsd":0.1},
                    "month":{"totalTokens":5000,"costUsd":2.0},
                    "allTime":{"totalTokens":80000,"costUsd":30.0}
                }
            }"""
        )
        val oldMonth = resolveDevicePeriodMetrics(prevMonthDev, OverviewPeriod.MONTH, null, today, zone = zone)
        assertTrue(oldMonth.periodStale)
        assertNull(oldMonth.tokens)
        assertNull(oldMonth.costUsd)
        val oldAll = resolveDevicePeriodMetrics(prevMonthDev, OverviewPeriod.ALL_TIME, null, today, zone = zone)
        assertFalse(oldAll.periodStale)
        assertEquals(80000L, oldAll.tokens)
        val oldDash = DeviceHistory.dashboardFor(prevMonthDev, null, "old", today, zone)!!
        assertNull(oldDash.period("today"))
        assertNull(oldDash.period("month"))
        assertNotNull(oldDash.period("allTime"))

        // Early morning local time (2026-12-23 00:05+08 = 2026-12-22T16:05:00Z) MUST be treated as fresh for 2026-12-23
        val midnightFreshDev = org.json.JSONObject(
            """{
                "deviceId":"sr",
                "hostname":"SR",
                "receivedAt":"2026-12-22T16:05:00Z",
                "periods":{"today":{"totalTokens":1234,"costUsd":0.5}}
            }"""
        )
        val mFresh = resolveDevicePeriodMetrics(midnightFreshDev, OverviewPeriod.TODAY, null, today, zone = zone)
        assertFalse(mFresh.periodStale)
        assertEquals(1234L, mFresh.tokens)
        assertEquals(0.5, mFresh.costUsd!!, 0.0001)
    }
}
