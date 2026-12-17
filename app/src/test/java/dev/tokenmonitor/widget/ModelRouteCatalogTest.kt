package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModelRouteCatalogTest {

    @Test
    fun builtinCatalogParsesAllQoderCodesAndPeriods() {
        val cat = ModelRouteCatalog.BUILTIN
        assertEquals(1, cat.schema)
        assertEquals(LocalDate.of(2026, 12, 4), cat.verifiedThrough)
        assertEquals(1, cat.sources.size)
        assertEquals(13, cat.totalCodeCount)
        assertEquals(26, cat.totalPeriodCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseRejectsUnsupportedSchema() {
        ModelRouteCatalog.parse("""{"schema": 99, "sources": {}}""")
    }

    @Test
    fun resolvesTimeRangeBoundariesAccurately() {
        val cat = ModelRouteCatalog.BUILTIN

        // Before first period (2026-06-01): unmapped
        val before = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 5, 31))
        assertNotNull(before)
        assertFalse(before!!.isMapped)
        assertEquals("Qoder · mmodel_latest（未映射）", before.displayLabel())

        // Period 1: MiniMax-M3
        val p1 = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 10, 19))
        assertEquals("MiniMax-M3", p1?.resolvedModel)
        assertEquals("minimax", p1?.resolvedVendor)
        assertEquals(LocalDate.of(2026, 6, 1), p1?.effectiveFrom)

        // Period 2: MiniMax-M3.1-Flash
        val p2 = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 2))
        assertEquals("MiniMax-M3.1-Flash", p2?.resolvedModel)
        assertEquals(LocalDate.of(2026, 10, 20), p2?.effectiveFrom)

        // Period 3: MiniMax-M4
        val p3 = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 3))
        assertEquals("MiniMax-M4", p3?.resolvedModel)
        assertEquals("minimax", p3?.resolvedVendor)
        assertEquals("qoder-cn/mmodel_latest · 路由 12-03 起", p3?.provenanceLabel())
    }

    @Test
    fun strictModeMarksDatesAfterVerifiedThroughAsPending() {
        val cat = ModelRouteCatalog.BUILTIN

        val onVerified = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 4), strictMode = true)
        assertTrue(onVerified!!.isMapped)
        assertEquals("MiniMax-M4", onVerified.resolvedModel)

        val afterVerified = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 5), strictMode = true)
        assertNotNull(afterVerified)
        assertFalse(afterVerified!!.isMapped)
        assertTrue(afterVerified.pendingStrictConfirm)
        assertEquals("Qoder · mmodel_latest（待确认）", afterVerified.displayLabel())

        // Non-strict mode still carries forward latest rule
        val relaxed = cat.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 10), strictMode = false)
        assertTrue(relaxed!!.isMapped)
        assertEquals("MiniMax-M4", relaxed.resolvedModel)
    }

    @Test
    fun unknownOpaqueCodeStaysUnmappedAndRegularPrefixedModelPassesThrough() {
        val cat = ModelRouteCatalog.BUILTIN

        val unknownOpaque = cat.resolve("qoder-cn/xmodel_latest", LocalDate.of(2026, 12, 4))
        assertNotNull(unknownOpaque)
        assertFalse(unknownOpaque!!.isMapped)
        assertEquals("Qoder · xmodel_latest（未映射）", unknownOpaque.displayLabel())

        // Regular model name with qoder-cn/ prefix should not be hijacked as unmapped route code
        val regularModel = cat.resolve("qoder-cn/claude-sonnet-4", LocalDate.of(2026, 12, 4))
        assertNull(regularModel)

        // Bare unprefixed code ("qfmodel"), alternate prefix ("qodercn/qfmodel"), and variant suffix ("qfmodel-high") all resolve
        val bareQf = cat.resolve("qfmodel", LocalDate.of(2026, 12, 16))
        assertEquals("Qwen3.8-Flash", bareQf?.resolvedModel)
        assertEquals("qwen", bareQf?.resolvedVendor)

        val altPrefix = cat.resolve("qodercn/qfmodel", LocalDate.of(2026, 12, 16))
        assertEquals("Qwen3.8-Flash", altPrefix?.resolvedModel)

        val withVariant = cat.resolve("qfmodel-high", LocalDate.of(2026, 12, 16))
        assertEquals("Qwen3.8-Flash", withVariant?.resolvedModel)

        // Bare mmodel_latest still stays distinct from bare mmodel
        assertEquals("MiniMax-M4", cat.resolve("mmodel_latest", LocalDate.of(2026, 12, 16))?.resolvedModel)
        assertEquals("MiniMax-M3.1-Flash", cat.resolve("mmodel", LocalDate.of(2026, 12, 16))?.resolvedModel)
    }

    @Test
    fun manualMergeGroupTakesPriorityOverRouteCatalog() {
        val runtime = ModelRouteRuntime(enabled = true, strictMode = false, catalog = ModelRouteCatalog.BUILTIN)
        val aliases = ModelAliasConfig.DEFAULT.copy(
            groups = listOf(
                ModelMergeGroup("g1", "Custom-M", listOf("qoder-cn/mmodel_latest"))
            )
        )
        // Explicit group for qoder-cn/mmodel_latest overrides route catalog
        assertNull(runtime.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 4), aliases))
        // Unrelated code mmodel still resolves via route catalog
        assertEquals("MiniMax-M3.1-Flash", runtime.resolve("qoder-cn/mmodel", LocalDate.of(2026, 12, 4), aliases)?.resolvedModel)

        // A manual group targeting mmodel must NOT hijack mmodel_latest
        val aliasesOnlyBase = ModelAliasConfig.DEFAULT.copy(
            groups = listOf(
                ModelMergeGroup("g2", "Base-M", listOf("mmodel"))
            )
        )
        assertEquals("MiniMax-M4", runtime.resolve("qoder-cn/mmodel_latest", LocalDate.of(2026, 12, 4), aliasesOnlyBase)?.resolvedModel)
    }

    @Test
    fun derivesJsDelivrMirrorForGithubRawUrls() {
        assertEquals(
            "https://cdn.jsdelivr.net/gh/Alzeros/qoder-model-map@main/model-map.json",
            ModelRouteCatalog.deriveJsDelivrMirror(DEFAULT_ROUTE_MAP_URL)
        )
        assertEquals(
            "https://cdn.jsdelivr.net/gh/Alzeros/qoder-model-map@main/model-map.json",
            ModelRouteCatalog.deriveJsDelivrMirror(
                "https://raw.githubusercontent.com/Alzeros/qoder-model-map/refs/heads/main/model-map.json"
            )
        )
        assertNull(ModelRouteCatalog.deriveJsDelivrMirror("https://example.com/model-map.json"))
        assertEquals(2, ModelRouteCatalog.candidateUrls(DEFAULT_ROUTE_MAP_URL).size)
        assertEquals(1, ModelRouteCatalog.candidateUrls("https://example.com/model-map.json").size)
    }

    @Test
    fun resolvePeriodRankingsSplitsRoutedUsageAcrossDatesAndMergesDirectUsage() {
        val today = LocalDate.of(2026, 12, 4)
        val dashboard = Dashboard.parse(
            """
            {
              "updatedAt": "2026-12-04T12:00:00Z",
              "periods": {
                "today": {
                  "totalTokens": 6000,
                  "costUsd": 6.0,
                  "models": {
                    "qoder-cn/mmodel_latest": 4000,
                    "minimax/minimax-m4": 2000
                  },
                  "modelCosts": {
                    "qoder-cn/mmodel_latest": 4.0,
                    "minimax/minimax-m4": 2.0
                  }
                },
                "month": {
                  "totalTokens": 9000,
                  "costUsd": 9.0,
                  "models": {
                    "qoder-cn/mmodel_latest": 7000,
                    "minimax/minimax-m4": 2000
                  },
                  "modelCosts": {
                    "qoder-cn/mmodel_latest": 7.0,
                    "minimax/minimax-m4": 2.0
                  }
                },
                "allTime": {
                  "totalTokens": 12000,
                  "costUsd": 12.0,
                  "models": {
                    "qoder-cn/mmodel_latest": 10000,
                    "minimax/minimax-m4": 2000
                  },
                  "modelCosts": {
                    "qoder-cn/mmodel_latest": 10.0,
                    "minimax/minimax-m4": 2.0
                  }
                }
              }
            }
            """.trimIndent()
        )
        val history = History.parse(
            """
            {
              "daily": [
                {
                  "date": "2026-12-02",
                  "tokens": 3000,
                  "cost": 3.0,
                  "outputTokens": 100,
                  "cacheReadTokens": 2500,
                  "perModel": {
                    "qoder-cn/mmodel_latest": { "tokens": 3000, "cost": 3.0, "outputTokens": 100, "cacheReadTokens": 2500 }
                  }
                },
                {
                  "date": "2026-12-04",
                  "tokens": 6000,
                  "cost": 6.0,
                  "outputTokens": 200,
                  "cacheReadTokens": 5000,
                  "perModel": {
                    "qoder-cn/mmodel_latest": { "tokens": 4000, "cost": 4.0, "outputTokens": 120, "cacheReadTokens": 3500 },
                    "minimax/minimax-m4": { "tokens": 2000, "cost": 2.0, "outputTokens": 80, "cacheReadTokens": 1500 }
                  }
                }
              ],
              "monthly": [
                {
                  "month": "2026-12",
                  "tokens": 9000,
                  "cost": 9.0,
                  "perModel": {
                    "qoder-cn/mmodel_latest": { "tokens": 7000, "cost": 7.0 },
                    "minimax/minimax-m4": { "tokens": 2000, "cost": 2.0 }
                  }
                }
              ]
            }
            """.trimIndent()
        )
        val runtime = ModelRouteRuntime(enabled = true, strictMode = false, catalog = ModelRouteCatalog.BUILTIN)
        val aliases = ModelAliasConfig.DEFAULT

        // 1. TODAY: qoder-cn/mmodel_latest (4000) + minimax/minimax-m4 (2000) merge into MiniMax-M4 (6000)
        val todayModels = resolvePeriodRankings(
            OverviewPeriod.TODAY, dashboard, history, RankDimension.MODELS, byCost = false,
            modelAliases = aliases, routeRuntime = runtime, today = today
        )
        assertEquals(1, todayModels.size)
        assertEquals("MiniMax-M4", todayModels[0].name)
        assertEquals(6000L, todayModels[0].tokens)
        assertEquals(2, todayModels[0].members.size)
        assertTrue(todayModels[0].members.any { it.name == "qoder-cn/mmodel_latest · 路由 12-03 起" && it.tokens == 4000L })
        assertTrue(todayModels[0].members.any { it.name == "minimax/minimax-m4" && it.tokens == 2000L })

        // 2. MONTH: Dec 2 (3000) -> MiniMax-M3.1-Flash, Dec 4 (4000 + 2000) -> MiniMax-M4 (6000)
        val monthModels = resolvePeriodRankings(
            OverviewPeriod.MONTH, dashboard, history, RankDimension.MODELS, byCost = false,
            modelAliases = aliases, routeRuntime = runtime, today = today
        )
        assertEquals(2, monthModels.size)
        assertEquals("MiniMax-M4", monthModels[0].name)
        assertEquals(6000L, monthModels[0].tokens)
        assertEquals("MiniMax-M3.1-Flash", monthModels[1].name)
        assertEquals(3000L, monthModels[1].tokens)
        assertEquals("qoder-cn/mmodel_latest · 路由 10-20 起", monthModels[1].members.single().name)

        // 3. VENDORS: both MiniMax-M4 and MiniMax-M3.1-Flash roll up into MiniMax (9000)
        val monthVendors = resolvePeriodRankings(
            OverviewPeriod.MONTH, dashboard, history, RankDimension.VENDORS, byCost = false,
            modelAliases = aliases, routeRuntime = runtime, today = today
        )
        assertEquals(1, monthVendors.size)
        assertEquals("minimax", monthVendors[0].vendorId)
        assertEquals(9000L, monthVendors[0].tokens)

        // 4. ALL_TIME: preserves 3000 pre-history residual as unmapped rather than misattributing
        val allTimeModels = resolvePeriodRankings(
            OverviewPeriod.ALL_TIME, dashboard, history, RankDimension.MODELS, byCost = false,
            modelAliases = aliases, routeRuntime = runtime, today = today
        )
        assertEquals(3, allTimeModels.size)
        assertEquals(12000L, allTimeModels.sumOf { it.tokens ?: 0L })
        assertTrue(allTimeModels.any { it.name == "Qoder · mmodel_latest（未映射）" && it.tokens == 3000L })

        // 5. Trends: Dec 2 resolves to MiniMax-M3.1-Flash, Dec 4 resolves to MiniMax-M4, monthly Dec splits both
        val dailySeries = buildTrendSeries(OverviewPeriod.LAST_7D, history, today, runtime, aliases)
        val dec2 = dailySeries.points.first { it.key == "2026-12-02" }
        val dec4 = dailySeries.points.first { it.key == "2026-12-04" }
        assertTrue("MiniMax-M3.1-Flash" in dec2.perModel)
        assertTrue("MiniMax-M4" in dec4.perModel)

        val monthlySeries = buildTrendSeries(OverviewPeriod.ALL_TIME, history, today, runtime, aliases)
        val decMonth = monthlySeries.points.first { it.key == "2026-12" }
        assertEquals(3000L, decMonth.perModel["MiniMax-M3.1-Flash"]?.tokens)
        assertEquals(4000L, decMonth.perModel["MiniMax-M4"]?.tokens)
    }

    @Test
    fun historyCacheV5RetainsPerModelBeyond35Days() {
        val sb = StringBuilder("""{"daily":[""")
        val start = LocalDate.of(2026, 9, 1)
        for (i in 0 until 60) {
            if (i > 0) sb.append(',')
            val d = start.plusDays(i.toLong())
            sb.append("""{"date":"$d","tokens":1000,"cost":1.0,"perModel":{"qoder-cn/mmodel":{"tokens":1000,"cost":1.0}}}""")
        }
        sb.append("]}")

        val parsed = History.parse(sb.toString())
        assertTrue(parsed.hasFullModelHistory)
        val reEncoded = History.parse(parsed.encode())
        assertTrue(reEncoded.hasFullModelHistory)
        // Oldest day (60 days ago, beyond the old 35-day cutoff) still retains perModel
        val oldest = reEncoded.day(start)
        assertEquals(1000L, oldest?.perModel?.get("qoder-cn/mmodel")?.tokens)
    }
}
