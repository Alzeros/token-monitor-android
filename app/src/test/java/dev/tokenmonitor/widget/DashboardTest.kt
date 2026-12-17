package dev.tokenmonitor.widget

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DashboardTest {
    private val sample = """{
        "periods":{"today":{"totalTokens":12,"costUsd":0,"clients":{"codex":10,"claude":2},
        "clientCosts":{"claude":3.1},"sessions":{"secret-title":{}}},"month":{"totalTokens":400}},
        "devices":[{"hostname":"Laptop","stale":false,"periods":{"month":{"totalTokens":21}}}],
        "limits":{"providers":[{"provider":"codex","accountKey":"private-hash","windows":[
        {"kind":"weekly","remainingPercent":0,"usedPercent":100}]}]}}"""

    @Test fun snapshotPreservesOptionalFieldsWithoutCachingSessionsOrAccountHashes() {
        val data = Dashboard.parse(sample)
        val today = data.period("today")
        assertEquals(0.0, today.amount("costUsd")!!, 0.0)
        assertNull(data.period("allTime").count("totalTokens"))
        assertEquals(listOf("codex","claude"), today.rankings(false, false).map { it.name })
        assertEquals(listOf("claude","codex"), today.rankings(false, true).map { it.name })
        assertNull(today.rankings(false, false).first().cost)
        assertFalse(data.json.toString().contains("secret-title"))
        assertFalse(data.json.toString().contains("private-hash"))
        assertEquals(21L, data.devices.single().optJSONObject("periods")?.optJSONObject("month").count("totalTokens"))
        assertEquals(0.0, data.accounts.single().objects("windows").single().amount("remainingPercent")!!, 0.0)
        assertEquals(Usage(12,400), Dashboard.parse(data.json.toString()).totals)
    }

    @Test fun historyUsesCalendarDatesAndLeavesUnreportedDaysMissing() {
        val history = History.parse("""{"daily":[{"date":"2026-11-30","tokens":0,"cost":0},
            {"date":"2026-11-28","tokens":123,"cost":2.5},{"date":"bad","tokens":45}]}""")
        val dates = history.recent(7, LocalDate.parse("2026-11-30"))
        assertEquals(7, dates.size)
        assertEquals(123L, dates[4].tokens)
        assertNull(dates[5].tokens)
        assertEquals(0L, dates[6].tokens)
        assertEquals(2.5, dates[4].cost!!, 0.0)
    }

    @Test fun missingHistoryResponseIsNotASuccessfulEmptyHistory() {
        assertThrows(IllegalArgumentException::class.java) { History.parse("""{"error":"unavailable"}""") }
        assertTrue(History.parse("""{"daily":[]}""").recent(7, LocalDate.now()).all { it.tokens == null })
    }

    @Test fun historyParsesAndRoundTripsDailyClientAndModelBreakdowns() {
        val raw = """{
            "dailyTotals":[{"date":"2026-11-29","tokens":100,"cost":0.5},{"date":"2026-12-01","tokens":300,"cost":1.5}],
            "daily":[{"date":"2026-12-01","tokens":300,"cost":1.5,
                "perClient":{"antigravity":{"tokens":200,"cost":1.0},"codex":{"tokens":100,"cost":0.5}},
                "perModel":{"gemini-4":{"tokens":200,"cost":1.0},"gpt-6":{"tokens":100,"cost":0.5}}
            }]
        }"""
        val parsed = History.parse(raw)
        assertTrue(parsed.hasBreakdownSchema)
        val roundTrip = History.parse(parsed.encode())
        assertTrue(roundTrip.hasBreakdownSchema)
        val today = roundTrip.recent(1, LocalDate.parse("2026-12-01")).single()
        assertEquals(200L, today.perClient["antigravity"]?.tokens)
        assertEquals(1.0, today.perClient["antigravity"]?.cost!!, 0.0001)
        assertEquals(100L, today.perModel["gpt-6"]?.tokens)
        assertFalse(History.parse("""{"daily":[{"date":"2026-12-01","tokens":50}]}""").hasBreakdownSchema)
    }

    @Test fun historyParsesMonthlyAndDeviceHistoryRoundTrips() {
        val raw = """{
            "daily":[{"date":"2026-12-01","tokens":300,"cost":1.5}],
            "monthly":[{"month":"2026-11","tokens":9000,"cost":25.0,"perModel":{"m1":{"tokens":6000,"cost":15.0}}},
                       {"month":"2026-12","tokens":300,"cost":1.5,"perModel":{"m2":{"tokens":300,"cost":1.5}}}]
        }"""
        val h = History.parse(History.parse(raw).encode())
        val months = h.recentMonths(12, java.time.YearMonth.parse("2026-12"))
        assertEquals(2, months.size)
        assertEquals(9000L, months[0].tokens)
        assertEquals(6000L, months[0].perModel["m1"]?.tokens)

        val devRaw = """{"devices":[
            {"deviceId":"mac","history":{"daily":[{"date":"2026-11-30","tokens":500,"cost":1.2}]}},
            {"deviceId":"sr","history":{"daily":[{"date":"2026-12-01","tokens":1200,"cost":3.4}]}}
        ]}"""
        val dh = DeviceHistory.parse(DeviceHistory.parse(devRaw).encode())
        assertTrue(dh.hasDevice("mac"))
        assertEquals(500L, dh.recent("mac", 7, LocalDate.parse("2026-12-01"))[5].tokens)
        assertEquals(1200L, dh.recent("sr", 7, LocalDate.parse("2026-12-01"))[6].tokens)
    }

    @Test fun historyParsesCachesAndAggregatesTokenComponentsAcrossPeriodsAndAliases() {
        val raw = """{
            "daily":[
                {"date":"2026-11-30","tokens":1000,"cost":0.5,"outputTokens":100,"cacheReadTokens":700,"cacheWriteTokens":50,"unclassifiedTokens":0,"tokenComponentsAvailable":true,
                 "perClient":{"claude":{"tokens":1000,"cost":0.5,"outputTokens":100,"cacheReadTokens":700,"cacheWriteTokens":50,"unclassifiedTokens":0}},
                 "perModel":{"moma/glm-5.3":{"tokens":1000,"cost":0.5,"outputTokens":100,"cacheReadTokens":700,"cacheWriteTokens":50,"unclassifiedTokens":0}}},
                {"date":"2026-12-01","tokens":2000,"cost":1.0,"outputTokens":200,"cacheReadTokens":1600,"cacheWriteTokens":0,"unclassifiedTokens":0,"tokenComponentsAvailable":true,
                 "perClient":{"claude":{"tokens":2000,"cost":1.0,"outputTokens":200,"cacheReadTokens":1600,"cacheWriteTokens":0,"unclassifiedTokens":0}},
                 "perModel":{"glm-5.3":{"tokens":2000,"cost":1.0,"outputTokens":200,"cacheReadTokens":1600,"cacheWriteTokens":0,"unclassifiedTokens":0}}}
            ],
            "monthly":[
                {"month":"2026-11","tokens":1000,"cost":0.5},
                {"month":"2026-12","tokens":2000,"cost":1.0}
            ]
        }"""
        val parsed = History.parse(raw)
        assertTrue(parsed.hasTokenComponentsSchema)
        val restored = History.parse(parsed.encode())
        assertTrue(restored.hasTokenComponentsSchema)

        val today = LocalDate.parse("2026-12-01")
        val dayTb = restored.recent(1, today).single().toTokenBreakdown()!!
        assertEquals(200L, dayTb.inputTokens)
        assertEquals(200L, dayTb.outputTokens)
        assertEquals(1600L, dayTb.cacheReadTokens)
        assertEquals(1600.0 / 1800.0, dayTb.cacheHitRatio!!.toDouble(), 0.001)

        // All-time breakdown map retains full daily aggregation and merges across aliases
        val allModelsMap = restored.breakdownMapForPeriod(OverviewPeriod.ALL_TIME, models = true, today = today)
        val periodJson = org.json.JSONObject("""{"models":{"moma/glm-5.3":1000,"glm-5.3":2000}}""")
        val rankedModels = periodJson.rankings(RankDimension.MODELS, byCost = false, modelAliases = ModelAliasConfig.DEFAULT, breakdownMap = allModelsMap)
        assertEquals(1, rankedModels.size)
        val mergedTb = rankedModels.single().breakdown!!
        assertEquals(3000L, mergedTb.totalTokens)
        assertEquals(2300L, mergedTb.cacheReadTokens)
        assertEquals(50L, mergedTb.cacheWriteTokens)
        assertEquals(300L, mergedTb.outputTokens)
        assertEquals(350L, mergedTb.inputTokens)

        // Vendor aggregation inherits summed token breakdown
        val rankedVendors = periodJson.rankings(RankDimension.VENDORS, byCost = false, modelAliases = ModelAliasConfig.DEFAULT, breakdownMap = allModelsMap)
        assertEquals("智谱 GLM", rankedVendors.single().name)
        assertEquals(2300L, rankedVendors.single().breakdown!!.cacheReadTokens)

        // Hero periodTokenBreakdown across TODAY, LAST_7D, MONTH, ALL_TIME
        assertEquals(1600L, restored.periodTokenBreakdown(OverviewPeriod.TODAY, today)!!.cacheReadTokens)
        assertEquals(2300L, restored.periodTokenBreakdown(OverviewPeriod.LAST_7D, today)!!.cacheReadTokens)
        assertEquals(1600L, restored.periodTokenBreakdown(OverviewPeriod.MONTH, today)!!.cacheReadTokens)
        assertEquals(2300L, restored.periodTokenBreakdown(OverviewPeriod.ALL_TIME, today)!!.cacheReadTokens)
    }

    @Test fun rankingsFilterOutZeroUsageRowsAndDeviceHistorySupportsSingleDeviceAnalytics() {
        val today = LocalDate.parse("2026-12-10")
        val periodJson = org.json.JSONObject(
            """{
                "clients": {"claude": 5000, "unknown": 0, "fp-dust": 0},
                "clientCosts": {"claude": 1.2, "unknown": 0.0, "fp-dust": 0.0000001},
                "models": {"claude-opus-5": 5000, "unknown": 0},
                "modelCosts": {"claude-opus-5": 1.2, "unknown": 0.0000001}
            }"""
        )
        val tools = periodJson.rankings(RankDimension.TOOLS, byCost = false)
        assertEquals(listOf("claude"), tools.map { it.name })
        val models = periodJson.rankings(RankDimension.MODELS, byCost = false, modelAliases = ModelAliasConfig.DEFAULT)
        assertEquals(listOf("claude-opus-5"), models.map { it.name })

        // Rich DeviceHistory round-trip preserves per-device periods, perClient/perModel, token components, and monthly
        val devRaw = """{
            "devices": [
                {
                    "deviceId": "sr",
                    "hostname": "SR",
                    "periods": {
                        "today": {
                            "totalTokens": 4000,
                            "costUsd": 2.0,
                            "clients": {"codex": 4000, "unknown": 0},
                            "clientCosts": {"codex": 2.0, "unknown": 0.0},
                            "models": {"gpt-6.2-sol": 4000},
                            "modelCosts": {"gpt-6.2-sol": 2.0}
                        }
                    },
                    "history": {
                        "daily": [
                            {
                                "date": "2026-12-09",
                                "tokens": 2000,
                                "cost": 1.0,
                                "outputTokens": 100,
                                "cacheReadTokens": 1500,
                                "perClient": {"codex": {"tokens": 2000, "cost": 1.0, "outputTokens": 100, "cacheReadTokens": 1500}},
                                "perModel": {"gpt-6.2-sol": {"tokens": 2000, "cost": 1.0, "outputTokens": 100, "cacheReadTokens": 1500}}
                            },
                            {
                                "date": "2026-12-10",
                                "tokens": 4000,
                                "cost": 2.0,
                                "outputTokens": 200,
                                "cacheReadTokens": 3200,
                                "perClient": {"codex": {"tokens": 4000, "cost": 2.0, "outputTokens": 200, "cacheReadTokens": 3200}, "unknown": {"tokens": 0, "cost": 0.0}},
                                "perModel": {"gpt-6.2-sol": {"tokens": 4000, "cost": 2.0, "outputTokens": 200, "cacheReadTokens": 3200}}
                            }
                        ],
                        "monthly": [
                            {"month": "2026-12", "tokens": 6000, "cost": 3.0}
                        ]
                    }
                }
            ]
        }"""
        val dh = DeviceHistory.parse(DeviceHistory.parse(devRaw).encode())
        assertTrue(dh.hasRichDeviceSchema)
        val devHist = dh.historyFor("sr")!!
        val devDash = DeviceHistory.dashboardFor(null, dh, "sr")!!

        val devTodayTools = resolvePeriodRankings(
            OverviewPeriod.TODAY, devDash, devHist, RankDimension.TOOLS, byCost = false,
            modelAliases = ModelAliasConfig.DEFAULT, today = today
        )
        assertEquals(listOf("codex"), devTodayTools.map { it.name })
        assertEquals(4000L, devTodayTools.single().tokens)

        val dev7dModels = resolvePeriodRankings(
            OverviewPeriod.LAST_7D, devDash, devHist, RankDimension.MODELS, byCost = false,
            modelAliases = ModelAliasConfig.DEFAULT, routeRuntime = ModelRouteRuntime(), today = today
        )
        assertEquals(listOf("gpt-6.2-sol"), dev7dModels.map { it.name })
        assertEquals(6000L, dev7dModels.single().tokens)
        assertEquals(4700L, dev7dModels.single().breakdown!!.cacheReadTokens)

        val devTrend = buildOverviewTrend(OverviewPeriod.LAST_7D, devDash, devHist, today)
        assertTrue(devTrend.hasData)
        assertEquals(4000.0, devTrend.values.last()!!, 0.01)
    }
}
