package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModelPricingCatalogTest {

    @Test
    fun parsesModelsDevPrioritizingNativeProvidersAndRoundTripsCompactCache() {
        val sample = """
            {
              "random-proxy": {
                "models": {
                  "deepseek-v4-pro": { "cost": { "input": 9.9, "output": 29.9, "cache_read": 1.0 } },
                  "hy4-flash": { "cost": { "input": 0.5, "output": 1.5 } }
                }
              },
              "tencent-tokenhub": {
                "models": {
                  "deepseek-v4-pro": { "cost": { "input": 1.74, "output": 3.48, "cache_read": 0.145 } },
                  "hy4-flash": { "cost": { "input": 0.075, "output": 0.30, "cache_read": 0.003 } }
                }
              },
              "deepseek": {
                "models": {
                  "deepseek-v4-pro": { "cost": { "input": 0.66, "output": 1.98, "cache_read": 0.022 } }
                }
              },
              "anthropic": {
                "models": {
                  "claude-opus-5-5": { "cost": { "input": 4.0, "output": 20.0, "cache_read": 0.2, "cache_write": 5.0 } }
                }
              },
              "free-mirror": {
                "models": {
                  "deepseek-v4-pro": { "cost": { "input": 0.0, "output": 0.0 } }
                }
              }
            }
        """.trimIndent()

        val parsed = ModelPricingCatalog.parseModelsDev(sample, 1700000000000L)
        val restored = ModelPricingCatalog.parseCompact(parsed.encodeCompact())

        // Native deepseek ($0.66) beats tencent-tokenhub ($1.74), random-proxy ($9.9), and $0 mirror
        val ds = restored.lookup("DeepSeek-V4-Pro")!!
        assertEquals(0.66, ds.inputPerMillion, 1e-6)
        assertEquals(1.98, ds.outputPerMillion, 1e-6)
        assertEquals(0.022, ds.cacheReadPerMillion!!, 1e-6)
        assertEquals("deepseek", ds.sourceProvider)

        // Native tencent-tokenhub wins for hy4-flash (and resolves hy4-flash-free via stripped key!)
        val hy = restored.lookup("hy4-flash-free")!!
        assertEquals(0.075, hy.inputPerMillion, 1e-6)
        assertEquals("tencent-tokenhub", hy.sourceProvider)

        // Anthropic hyphenated claude-opus-5-5 resolves dotted claude-opus-5.5
        val claude = restored.lookup("Claude-Opus-5.5")!!
        assertEquals(4.0, claude.inputPerMillion, 1e-6)
        assertEquals(5.0, claude.cacheWritePerMillion!!, 1e-6)
    }

    @Test
    fun estimatesFourComponentCostAndRespectsCustomOverridesAndUnclassifiedSafety() {
        val price = ModelPrice(inputPerMillion = 1.0, outputPerMillion = 4.0, cacheReadPerMillion = 0.1, cacheWritePerMillion = 1.25)
        // 100K input ($0.10) + 50K output ($0.20) + 800K cacheRead ($0.08) + 50K cacheWrite ($0.0625) = $0.4425
        val tb = TokenBreakdown(
            totalTokens = 1_000_000L,
            outputTokens = 50_000L,
            cacheReadTokens = 800_000L,
            cacheWriteTokens = 50_000L,
            unclassifiedTokens = 0L
        )
        assertEquals(0.4425, price.estimateCostUsd(tb)!!, 1e-6)

        // 100% unclassified breakdown must NOT invent a cost
        val unclassified = TokenBreakdown(totalTokens = 500_000L, outputTokens = 0L, cacheReadTokens = 0L, cacheWriteTokens = 0L, unclassifiedTokens = 500_000L)
        assertNull(price.estimateCostUsd(unclassified))

        // Custom override (including $0 free override) takes priority over catalog
        val rt = ModelPricingRuntime(
            enabled = true,
            catalog = ModelPricingCatalog.BUILTIN,
            customPrices = mapOf("hy4-flash" to ModelPrice(0.0, 0.0, 0.0, 0.0, "自定义"))
        )
        assertEquals(0.0, rt.estimateForBreakdown("hy4-flash", "hy4-flash-free", tb)!!, 1e-6)

        // Custom price round-trip encoding
        val customRoundTrip = ModelPricingRuntime.parseCustomPrices(ModelPricingRuntime.encodeCustomPrices(rt.customPrices))
        assertEquals(0.0, customRoundTrip["hy4-flash"]!!.inputPerMillion, 1e-6)
    }

    @Test
    fun supplementsUnpricedModelsAcrossOverviewRankingsDevicesAndTrendsWithoutDoubleCounting() {
        val today = LocalDate.of(2026, 12, 14)
        val dashboard = Dashboard.parse(
            """
            {
              "updatedAt": "2026-12-14T19:00:00Z",
              "periods": {
                "today": {
                  "totalTokens": 3000000,
                  "costUsd": 10.0,
                  "unpricedTokens": 2000000,
                  "models": {
                    "claude-opus-5": 1000000,
                    "hy4-flash-free": 1000000,
                    "qoder-cn/mmodel_latest": 1000000
                  },
                  "modelCosts": {
                    "claude-opus-5": 10.0
                  },
                  "modelUnpricedTokens": {
                    "hy4-flash-free": 1000000,
                    "qoder-cn/mmodel_latest": 1000000
                  }
                },
                "month": {
                  "totalTokens": 3000000,
                  "costUsd": 10.0,
                  "unpricedTokens": 2000000,
                  "models": {
                    "claude-opus-5": 1000000,
                    "hy4-flash-free": 1000000,
                    "qoder-cn/mmodel_latest": 1000000
                  },
                  "modelCosts": {
                    "claude-opus-5": 10.0
                  },
                  "modelUnpricedTokens": {
                    "hy4-flash-free": 1000000,
                    "qoder-cn/mmodel_latest": 1000000
                  }
                }
              }
            }
            """.trimIndent()
        )
        // claude-opus-5 already priced by Hub ($10.0); hy4-flash-free & qoder-cn/mmodel_latest unpriced with full breakdown
        val history = History.parse(
            """
            {
              "daily": [
                {
                  "date": "2026-12-14",
                  "tokens": 3000000,
                  "cost": 10.0,
                  "unpricedTokens": 2000000,
                  "outputTokens": 300000,
                  "cacheReadTokens": 2400000,
                  "perModel": {
                    "claude-opus-5": { "tokens": 1000000, "cost": 10.0, "outputTokens": 100000, "cacheReadTokens": 800000 },
                    "hy4-flash-free": { "tokens": 1000000, "outputTokens": 100000, "cacheReadTokens": 800000 },
                    "qoder-cn/mmodel_latest": { "tokens": 1000000, "outputTokens": 100000, "cacheReadTokens": 800000 }
                  }
                }
              ],
              "monthly": [
                {
                  "month": "2026-12",
                  "tokens": 3000000,
                  "cost": 10.0,
                  "perModel": {
                    "claude-opus-5": { "tokens": 1000000, "cost": 10.0 },
                    "hy4-flash-free": { "tokens": 1000000 },
                    "qoder-cn/mmodel_latest": { "tokens": 1000000 }
                  }
                }
              ]
            }
            """.trimIndent()
        )

        val aliases = ModelAliasConfig.DEFAULT
        val routes = ModelRouteRuntime(enabled = true, strictMode = false, catalog = ModelRouteCatalog.BUILTIN)
        val pricing = ModelPricingRuntime(
            enabled = true,
            catalog = ModelPricingCatalog(
                mapOf(
                    "hy4flash" to ModelPrice(0.10, 0.40, 0.01),
                    "minimaxm4" to ModelPrice(1.00, 3.00, 0.05)
                )
            )
        )
        // Expected fallback estimates (each has 100K input, 100K output, 800K cacheRead):
        // hy4-flash: 0.1*0.1 + 0.1*0.4 + 0.8*0.01 = 0.01 + 0.04 + 0.008 = 0.058
        // minimax-m4: 0.1*1.0 + 0.1*3.0 + 0.8*0.05 = 0.10 + 0.30 + 0.04 = 0.44
        val expectedAdded = 0.058 + 0.44

        // 1. Overview Hero total cost = Hub $10.0 + $0.498 = $10.498, unpriced cleared to 0
        val ovToday = resolveOverviewPeriod(OverviewPeriod.TODAY, dashboard, history, null, today, aliases, routes, pricing)
        assertEquals(10.0 + expectedAdded, ovToday.costUsd!!, 1e-6)
        assertEquals(0L, ovToday.unpricedTokens)
        assertTrue(ovToday.costEstimated)

        // 2. Rankings (TODAY & MONTH): claude-opus-5 keeps exact $10.0 (not estimated); hy4-flash & MiniMax-M4 estimated!
        val rankedToday = resolvePeriodRankings(
            OverviewPeriod.TODAY, dashboard, history, RankDimension.MODELS, byCost = true,
            modelAliases = aliases, routeRuntime = routes, today = today, pricingRuntime = pricing
        ).associateBy { it.name }
        assertEquals(10.0, rankedToday["claude-opus-5"]!!.cost!!, 1e-6)
        assertFalse(rankedToday["claude-opus-5"]!!.costEstimated)
        assertEquals(0.44, rankedToday["MiniMax-M4"]!!.cost!!, 1e-6)
        assertTrue(rankedToday["MiniMax-M4"]!!.costEstimated)
        assertEquals(0.058, rankedToday["hy4-flash"]!!.cost!!, 1e-6)
        assertTrue(rankedToday["hy4-flash"]!!.costEstimated)

        val rankedMonth = resolvePeriodRankings(
            OverviewPeriod.MONTH, dashboard, history, RankDimension.MODELS, byCost = true,
            modelAliases = aliases, routeRuntime = routes, today = today, pricingRuntime = pricing
        ).associateBy { it.name }
        assertEquals(0.058, rankedMonth["hy4-flash"]!!.cost!!, 1e-6)
        assertEquals(0.44, rankedMonth["MiniMax-M4"]!!.cost!!, 1e-6)

        // 3. Trends daily & monthly cost both include exact fallback delta
        val trend7d = buildTrendSeries(OverviewPeriod.LAST_7D, history, today, routes, aliases, pricing)
        assertEquals(10.0 + expectedAdded, trend7d.points.last().costUsd!!, 1e-6)
        val trendMonthly = buildTrendSeries(OverviewPeriod.ALL_TIME, history, today, routes, aliases, pricing)
        assertEquals(10.0 + expectedAdded, trendMonthly.points.last().costUsd!!, 1e-6)

        // 4. Disabling pricingRuntime immediately restores pure Hub cost ($10.0)
        val ovDisabled = resolveOverviewPeriod(OverviewPeriod.TODAY, dashboard, history, null, today, aliases, routes, ModelPricingRuntime.DISABLED)
        assertEquals(10.0, ovDisabled.costUsd!!, 1e-6)
        assertEquals(2_000_000L, ovDisabled.unpricedTokens)
        assertFalse(ovDisabled.costEstimated)
    }

    @Test
    fun pricesThirdPartyAliasesWithoutBreakdownPartialUnpricedAndInlineLatestUsingCanonicalModelPrice() {
        val today = LocalDate.of(2026, 12, 14)
        val dashboard = Dashboard.parse(
            """
            {
              "updatedAt": "2026-12-14T19:45:00Z",
              "periods": {
                "today": {
                  "totalTokens": 7000000,
                  "costUsd": 2.0,
                  "unpricedTokens": 4000000,
                  "models": {
                    "moma/glm-5.3": 2000000,
                    "deepseek-latest-flash": 1000000,
                    "deepseek-v4.1-flash": 4000000
                  },
                  "modelCosts": {
                    "deepseek-v4.1-flash": 2.0
                  },
                  "modelUnpricedTokens": {
                    "moma/glm-5.3": 2000000,
                    "deepseek-latest-flash": 1000000,
                    "deepseek-v4.1-flash": 1000000
                  }
                },
                "month": {
                  "totalTokens": 7000000,
                  "costUsd": 2.0
                }
              }
            }
            """.trimIndent()
        )
        // moma/glm-5.3 & deepseek-latest-flash have NO 4-part TokenBreakdown; deepseek-v4.1-flash is partially unpriced (1M of 4M)
        val history = History.parse(
            """
            {
              "daily": [
                {
                  "date": "2026-12-14",
                  "tokens": 7000000,
                  "cost": 2.0,
                  "unpricedTokens": 4000000,
                  "perModel": {
                    "moma/glm-5.3": { "tokens": 2000000 },
                    "deepseek-latest-flash": { "tokens": 1000000 },
                    "deepseek-v4.1-flash": { "tokens": 4000000, "cost": 2.0, "outputTokens": 400000, "cacheReadTokens": 3200000 }
                  }
                }
              ]
            }
            """.trimIndent()
        )
        val pricing = ModelPricingRuntime(
            enabled = true,
            catalog = ModelPricingCatalog(
                mapOf(
                    "glm5.3" to ModelPrice(1.2, 4.2, 0.3),
                    "deepseekflash" to ModelPrice(0.15, 0.6, 0.003),
                    "deepseekv4.1flash" to ModelPrice(0.15, 0.6, 0.003)
                )
            )
        )
        val aliases = ModelAliasConfig.DEFAULT
        val ranked = resolvePeriodRankings(
            OverviewPeriod.TODAY, dashboard, history, RankDimension.MODELS, byCost = false,
            modelAliases = aliases, routeRuntime = ModelRouteRuntime.DISABLED, today = today, pricingRuntime = pricing
        ).associateBy { it.name }

        // moma/glm-5.3 (2M, no breakdown) -> falls back to glm-5.3 input rate: 2 * 1.2 = $2.40, unpriced cleared!
        val glm = ranked["glm-5.3"]!!
        assertEquals(2.4, glm.cost!!, 1e-6)
        assertEquals(0L, glm.unpriced)
        assertTrue(glm.costEstimated)

        // deepseek-latest-flash (1M, no breakdown) -> matches deepseek-flash input rate: 1 * 0.15 = $0.15!
        val dsLatest = ranked["deepseek-latest-flash"]!!
        assertEquals(0.15, dsLatest.cost!!, 1e-6)
        assertEquals(0L, dsLatest.unpriced)
        assertTrue(dsLatest.costEstimated)

        // deepseek-v4.1-flash (4M total, $2.0 priced + 1M unpriced scaled to its 80% cache breakdown):
        // Full 4M breakdown cost = (0.4M*0.15 + 0.4M*0.6 + 3.2M*0.003) = 0.06 + 0.24 + 0.0096 = 0.3096
        // 1M/4M unpriced slice = 0.0774 -> total = $2.0774, unpriced cleared to 0!
        val ds41 = ranked["deepseek-v4.1-flash"]!!
        assertEquals(2.0774, ds41.cost!!, 1e-6)
        assertEquals(0L, ds41.unpriced)
        assertTrue(ds41.costEstimated)

        // Overview Hero matches rankings total ($2.0 + $2.4 + $0.15 + $0.0774 = $4.6274) and clears unpricedTokens!
        val ov = resolveOverviewPeriod(OverviewPeriod.TODAY, dashboard, history, null, today, aliases, ModelRouteRuntime.DISABLED, pricing)
        assertEquals(4.6274, ov.costUsd!!, 1e-6)
        assertEquals(0L, ov.unpricedTokens)
        assertTrue(ov.costEstimated)
    }
}
