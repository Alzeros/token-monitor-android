package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAliasTest {

    @Test
    fun stripsProviderPrefixAndValidDateSuffixWithoutHurtingVersions() {
        assertEquals("glm-5.1", stripModelProviderPrefix("abc/glm-5.1"))
        assertEquals("claude-opus-4", stripModelProviderPrefix("openrouter/anthropic/claude-opus-4"))
        assertEquals("glm-5.1", stripModelProviderPrefix("glm-5.1"))

        assertEquals("DeepSeekv4.1flash", stripModelDateSuffix("DeepSeekv4.1flash-1017"))
        assertEquals("claude-opus-4", stripModelDateSuffix("claude-opus-4-20250514"))
        assertEquals("gpt-5", stripModelDateSuffix("gpt-5-2025-05-14"))

        // Non-date version numbers & invalid dates MUST remain untouched
        assertEquals("qwen3-next-80b", stripModelDateSuffix("qwen3-next-80b"))
        assertEquals("deepseek-v4.1", stripModelDateSuffix("deepseek-v4.1"))
        assertEquals("glm-5.1", stripModelDateSuffix("glm-5.1"))
        assertEquals("model-1399", stripModelDateSuffix("model-1399"))
        assertEquals("model-0231", stripModelDateSuffix("model-0231"))
    }

    @Test
    fun mergesProviderPrefixDateSuffixAndCaseSeparatorVariants() {
        val rows = listOf(
            RankRow("abc/glm-5.1", tokens = 400L, cost = 1.0, unpriced = 0L),
            RankRow("GLM-5.1", tokens = 300L, cost = 0.8, unpriced = 0L),
            RankRow("glm5.1", tokens = 200L, cost = 0.5, unpriced = 10L),
            RankRow("DeepSeekv4.1flash", tokens = 1000L, cost = 2.0, unpriced = 0L),
            RankRow("DeepSeekv4.1flash-1017", tokens = 600L, cost = 1.2, unpriced = 0L),
            RankRow("glm-51", tokens = 50L, cost = 0.1, unpriced = 0L)
        )

        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        assertEquals(3, merged.size)

        // DeepSeekv4.1flash + -1017 -> 1600
        assertEquals("DeepSeekv4.1flash", merged[0].name)
        assertEquals(1600L, merged[0].tokens)
        assertEquals(3.2, merged[0].cost!!, 0.0001)
        assertEquals(2, merged[0].members.size)

        // abc/glm-5.1 + GLM-5.1 + glm5.1 -> 900, prefers clean raw name (GLM-5.1 > glm5.1)
        assertEquals("GLM-5.1", merged[1].name)
        assertEquals(900L, merged[1].tokens)
        assertEquals(2.3, merged[1].cost!!, 0.0001)
        assertEquals(10L, merged[1].unpriced)
        assertEquals(listOf("abc/glm-5.1", "GLM-5.1", "glm5.1"), merged[1].members.map { it.name })

        // glm-51 kept strictly separate from glm-5.1 (decimal dot preserved!)
        assertEquals("glm-51", merged[2].name)
        assertTrue(merged[2].members.isEmpty())
    }

    @Test
    fun appliesCustomCodenameGroupAndMergesTrendBreakdowns() {
        val config = ModelAliasConfig(
            stripProviderPrefix = true,
            stripDateSuffix = true,
            normalizeCaseAndSeparators = true,
            groups = listOf(
                ModelMergeGroup(
                    id = "g1",
                    displayName = "minimax3.1-flash",
                    aliases = listOf("minimax3.1-flash", "space-bunny")
                )
            )
        )

        val rows = listOf(
            RankRow("minimax3.1-flash", tokens = 500L, cost = 1.0, unpriced = null),
            RankRow("proxy/space-bunny-1017", tokens = 800L, cost = 1.5, unpriced = null),
            RankRow("gpt-6", tokens = 100L, cost = 0.2, unpriced = null)
        )
        val merged = config.mergeRankRows(rows, byCost = false)
        assertEquals(2, merged.size)
        assertEquals("minimax3.1-flash", merged[0].name)
        assertEquals(1300L, merged[0].tokens)
        assertEquals(2.5, merged[0].cost!!, 0.0001)
        assertEquals(2, merged[0].members.size)

        // Trend breakdown map also merges before top-3 slicing
        val dayMap = mapOf(
            "minimax3.1-flash" to BreakdownEntry(500L, 1.0),
            "space-bunny" to BreakdownEntry(800L, 1.5),
            "gpt-6" to BreakdownEntry(100L, 0.2)
        )
        val mergedMap = config.mergeBreakdownMap(dayMap)
        assertEquals(2, mergedMap.size)
        assertEquals(1300L, mergedMap["minimax3.1-flash"]?.tokens)
    }

    @Test
    fun encodesAndParsesConfigRoundTrip() {
        val original = ModelAliasConfig(
            stripProviderPrefix = false,
            stripDateSuffix = true,
            stripVariantSuffix = false,
            normalizeCaseAndSeparators = false,
            groupOpaqueIds = false,
            groups = listOf(
                ModelMergeGroup("id1", "minimax3.1-flash", listOf("space-bunny", "minimax-3.1-flash"))
            ),
            vendorOverrides = mapOf(
                "longcat-flash-chat" to "美团 LongCat",
                "cipher" to "deepseek"
            )
        )
        val restored = ModelAliasConfig.parse(original.encode())
        assertEquals(original, restored)
    }

    @Test
    fun normalizesSingleAliasedModelAndPreservesOriginalSourceForFolding() {
        val rows = listOf(
            RankRow("moma/glm-5.3", tokens = 501_900L, cost = 0.26, unpriced = 0L),
            RankRow("claude-sonnet-4", tokens = 200_000L, cost = 0.50, unpriced = 0L)
        )
        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        assertEquals(2, merged.size)

        // Single aliased model displays canonical name and retains 1-item source member
        assertEquals("glm-5.3", merged[0].name)
        assertEquals(501_900L, merged[0].tokens)
        assertEquals(listOf("moma/glm-5.3"), merged[0].members.map { it.name })

        // Already-clean model has NO fold members
        assertEquals("claude-sonnet-4", merged[1].name)
        assertTrue(merged[1].members.isEmpty())

        // Single-item trend breakdown also uses normalized display name
        val breakdown = ModelAliasConfig.DEFAULT.mergeBreakdownMap(
            mapOf("moma/glm-5.3" to BreakdownEntry(501_900L, 0.26))
        )
        assertEquals(setOf("glm-5.3"), breakdown.keys)
        assertEquals(501_900L, breakdown["glm-5.3"]?.tokens)

        // Custom group with only 1 codename present still exposes source alias
        val customCfg = ModelAliasConfig.DEFAULT.copy(
            groups = listOf(ModelMergeGroup("g1", "minimax3.1-flash", listOf("space-bunny")))
        )
        val customMerged = customCfg.mergeRankRows(
            listOf(RankRow("space-bunny", tokens = 100L, cost = 0.1, unpriced = 0L)),
            byCost = false
        )
        assertEquals("minimax3.1-flash", customMerged.single().name)
        assertEquals(listOf("space-bunny"), customMerged.single().members.map { it.name })
    }

    @Test
    fun groupsModelsByVendorAfterAliasMergingAndRespectsManualOverrides() {
        val cfg = ModelAliasConfig.DEFAULT.copy(
            groups = listOf(
                ModelMergeGroup("g1", "minimax3.1-flash", listOf("space-bunny"))
            ),
            vendorOverrides = mapOf(
                "custom-stealth-1" to "自定义实验室",
                "cipher" to "zai"
            )
        )

        val rows = listOf(
            RankRow("moma/glm-5.3", tokens = 500L, cost = 0.25, unpriced = 0L),
            RankRow("glm-5.3", tokens = 1000L, cost = 0.50, unpriced = 0L),
            RankRow("cipher", tokens = 300L, cost = 0.10, unpriced = 0L),
            RankRow("space-bunny", tokens = 900L, cost = 0.30, unpriced = 0L),
            RankRow("longcat-flash-chat", tokens = 400L, cost = 0.05, unpriced = 0L),
            RankRow("ernie-5.5-flash", tokens = 350L, cost = 0.04, unpriced = 0L),
            RankRow("custom-stealth-1", tokens = 250L, cost = 0.03, unpriced = 0L),
            RankRow("mystery-model", tokens = 100L, cost = 0.01, unpriced = 0L)
        )

        val byVendor = cfg.groupRankRowsByVendor(rows, byCost = false)
        assertEquals(6, byVendor.size)

        // 1. 智谱 GLM: glm-5.3 (merged 1500) + cipher (overridden 300) = 1800
        assertEquals("智谱 GLM", byVendor[0].name)
        assertEquals("zai", byVendor[0].vendorId)
        assertEquals(1800L, byVendor[0].tokens)
        assertEquals(listOf("glm-5.3", "cipher"), byVendor[0].members.map { it.name })

        // 2. MiniMax: space-bunny merged into minimax3.1-flash -> auto-attributed to MiniMax!
        assertEquals("MiniMax", byVendor[1].name)
        assertEquals("minimax", byVendor[1].vendorId)
        assertEquals(900L, byVendor[1].tokens)
        assertEquals(listOf("minimax3.1-flash"), byVendor[1].members.map { it.name })

        // 3. Built-in 美团 LongCat auto-recognized
        assertEquals("美团 LongCat", byVendor[2].name)
        assertEquals("longcat", byVendor[2].vendorId)
        assertEquals(400L, byVendor[2].tokens)

        // 4. Built-in 百度文心 auto-recognized
        assertEquals("百度文心", byVendor[3].name)
        assertEquals("baidu", byVendor[3].vendorId)
        assertEquals(350L, byVendor[3].tokens)

        // 5. Custom non-built-in vendor: 自定义实验室
        assertEquals("自定义实验室", byVendor[4].name)
        assertEquals(250L, byVendor[4].tokens)

        // 6. Unrecognized fallback: 其他
        assertEquals("其他", byVendor[5].name)
        assertEquals(BrandCatalog.OTHER_VENDOR_ID, byVendor[5].vendorId)
        assertEquals(100L, byVendor[5].tokens)

        // Removing an override restores automatic fallback
        val cleared = cfg.withVendorOverride("cipher", null)
        assertEquals(BrandCatalog.OTHER_VENDOR_ID, cleared.resolveVendor("cipher").id)
    }

    @Test
    fun mergesStackedPreviewFreeBuildFastAndSingleLetterVariantsWithoutMergingDistinctTiers() {
        val rows = listOf(
            RankRow("grok4.7", tokens = 1000L, cost = 2.0, unpriced = 0L),
            RankRow("grok4.7-build", tokens = 500L, cost = 1.0, unpriced = 0L),
            RankRow("grok4.7-fast", tokens = 300L, cost = 0.6, unpriced = 0L),
            RankRow("gemini3.8-flash", tokens = 700L, cost = 0.7, unpriced = 0L),
            RankRow("gemini3.8-flash-n", tokens = 200L, cost = 0.2, unpriced = 0L),
            RankRow("openrouter/google/gemini-3.8-flash-preview-1017:free", tokens = 100L, cost = 0.0, unpriced = 0L),
            RankRow("gemini3.8-pro", tokens = 400L, cost = 1.6, unpriced = 0L)
        )

        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        assertEquals(3, merged.size)

        assertEquals("grok4.7", merged[0].name)
        assertEquals(1800L, merged[0].tokens)
        assertEquals(3, merged[0].members.size)

        assertEquals("gemini3.8-flash", merged[1].name)
        assertEquals(1000L, merged[1].tokens)
        assertEquals(3, merged[1].members.size)

        // gemini3.8-pro MUST NOT merge into gemini3.8-flash
        assertEquals("gemini3.8-pro", merged[2].name)
        assertEquals(400L, merged[2].tokens)
        assertTrue(merged[2].members.isEmpty())
    }

    @Test
    fun stripsFreeTrialAndChataiApiChannelSuffixes() {
        val rows = listOf(
            RankRow("hy4-flash-free", tokens = 219_100L, cost = null, unpriced = null),
            RankRow("hy4flash-free", tokens = 64_300L, cost = null, unpriced = null),
            RankRow("gemini-4-argon-trial", tokens = 649_000L, cost = 0.70, unpriced = 0L),
            RankRow("longcat-flash-chatai-api", tokens = 35_000L, cost = null, unpriced = null)
        )

        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        assertEquals(3, merged.size)

        assertEquals("gemini-4-argon", merged[0].name)
        assertEquals("Gemini-4-Argon", BrandCatalog.formatModelName(merged[0].name))
        assertEquals(listOf("gemini-4-argon-trial"), merged[0].members.map { it.name })

        assertEquals("hy4-flash", merged[1].name)
        assertEquals("HY4-Flash", BrandCatalog.formatModelName(merged[1].name))
        assertEquals(283_400L, merged[1].tokens)
        assertEquals(2, merged[1].members.size)

        assertEquals("longcat-flash", merged[2].name)
        assertEquals("LongCat-Flash", BrandCatalog.formatModelName(merged[2].name))
        assertEquals(listOf("longcat-flash-chatai-api"), merged[2].members.map { it.name })
    }

    @Test
    fun groupsOpaqueUuidHashEndpointAndSyntheticIntoOtherWhileRespectingCustomGroups() {
        val rows = listOf(
            RankRow("586ec415-1f83-497c-b5c7-92ddea3fc87a:default", tokens = 641_600L, cost = null, unpriced = null),
            RankRow("9f86d081884c7d659a2feaa0c55ad015", tokens = 100_000L, cost = null, unpriced = null),
            RankRow("ep-20250514123456-abcde", tokens = 50_000L, cost = 0.05, unpriced = 0L),
            RankRow("<synthetic>", tokens = 20_000L, cost = null, unpriced = null),
            RankRow("glm-5.2", tokens = 1_000_000L, cost = 1.0, unpriced = 0L)
        )

        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        assertEquals(2, merged.size)
        assertEquals("glm-5.2", merged[0].name)
        assertEquals("其他", merged[1].name)
        assertEquals(811_600L, merged[1].tokens)
        assertEquals(4, merged[1].members.size)

        // Custom merge group takes precedence over opaque ID grouping
        val customCfg = ModelAliasConfig.DEFAULT.copy(
            groups = listOf(
                ModelMergeGroup("g1", "DeepSeek-V4.1", listOf("586ec415-1f83-497c-b5c7-92ddea3fc87a:default"))
            )
        )
        val customMerged = customCfg.mergeRankRows(rows, byCost = false)
        assertEquals(3, customMerged.size)
        assertEquals("DeepSeek-V4.1", customMerged[1].name)
        assertEquals(641_600L, customMerged[1].tokens)
        assertEquals("其他", customMerged[2].name)
        assertEquals(3, customMerged[2].members.size)

        // Turning off groupOpaqueIds keeps opaque IDs separate
        val disabledOpaque = ModelAliasConfig.DEFAULT.copy(groupOpaqueIds = false)
        val separate = disabledOpaque.mergeRankRows(rows, byCost = false)
        assertEquals(5, separate.size)
    }

    @Test
    fun stripsTieredEffortContextAndUnknownBaseModelParamSuffixesWithoutMergingSubTiers() {
        val rows = listOf(
            RankRow("gemini-4-hydrogen-tiered-high", tokens = 800L, cost = 0.8, unpriced = 0L),
            RankRow("gemini-4-hydrogen", tokens = 400L, cost = 0.4, unpriced = 0L),
            RankRow("gemini-4-hydrogen-adaptive-budget", tokens = 200L, cost = 0.2, unpriced = 0L),
            RankRow("gemini-2.5-flash-lite-tiered-high", tokens = 300L, cost = 0.1, unpriced = 0L),
            RankRow("gemini-2.5-flash-image-preview", tokens = 150L, cost = 0.05, unpriced = 0L),
            RankRow("claude-opus-5.5-1m-tiered-high", tokens = 600L, cost = 1.5, unpriced = 0L),
            RankRow("claude-opus-5.5-longctx", tokens = 100L, cost = 0.2, unpriced = 0L),
            RankRow("gpt-6.2-sol-tiered-xhigh", tokens = 500L, cost = 1.0, unpriced = 0L),
            RankRow("gpt-5.3-codex-mini-xhigh", tokens = 250L, cost = 0.3, unpriced = 0L),
            RankRow("kimi-k3.1-pro-highspeed", tokens = 350L, cost = 0.4, unpriced = 0L)
        )

        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        val byName = merged.associateBy { it.name }

        // All 3 Gemini-4-Hydrogen variants collapse to gemini-4-hydrogen (1400)
        assertEquals(1400L, byName["gemini-4-hydrogen"]?.tokens)
        assertEquals(3, byName["gemini-4-hydrogen"]?.members?.size)
        assertEquals("Gemini-4-Hydrogen", BrandCatalog.formatModelName("gemini-4-hydrogen"))

        // Distinct sub-tiers / modalities remain strictly separate
        assertEquals(300L, byName["gemini-2.5-flash-lite"]?.tokens)
        assertEquals(150L, byName["gemini-2.5-flash-image"]?.tokens)

        // Claude & GPT base models absorb tiered / 1m / xhigh / unknown param suffixes while preserving sub-tiers
        assertEquals(700L, byName["claude-opus-5.5"]?.tokens)
        assertEquals(2, byName["claude-opus-5.5"]?.members?.size)
        assertEquals(500L, byName["gpt-6.2-sol"]?.tokens)
        assertEquals(250L, byName["gpt-5.3-codex-mini"]?.tokens)

        // Cross-vendor speed/serving modifiers stripped cleanly
        assertEquals(350L, byName["kimi-k3.1-pro"]?.tokens)
    }

    @Test
    fun defaultConfigPresetsSpaceBunnyAndMiniMaxM31FlashMergeAndSeedsSafely() {
        val rows = listOf(
            RankRow("MiniMax-M3.1-Flash", tokens = 400L, cost = 0.2, unpriced = 0L),
            RankRow("minimax3.1-flash", tokens = 300L, cost = 0.15, unpriced = 0L),
            RankRow("openrouter/space-bunny-free", tokens = 500L, cost = null, unpriced = 500L)
        )
        val merged = ModelAliasConfig.DEFAULT.mergeRankRows(rows, byCost = false)
        assertEquals(1, merged.size)
        assertEquals("MiniMax-M3.1-Flash", merged.single().name)
        assertEquals(1200L, merged.single().tokens)
        assertEquals(3, merged.single().members.size)

        val byVendor = ModelAliasConfig.DEFAULT.groupRankRowsByVendor(rows, byCost = false)
        assertEquals(1, byVendor.size)
        assertEquals("minimax", byVendor.single().vendorId)
        assertEquals("MiniMax", byVendor.single().name)

        // Pricing lookup resolves space-bunny to MiniMax-M3.1-Flash price entry
        val price = ModelPricingCatalog.BUILTIN.lookup(
            ModelAliasConfig.DEFAULT.canonicalNameForPricing("space-bunny"),
            "space-bunny"
        )
        assertEquals(0.15, price!!.inputPerMillion, 0.0001)

        // Seeding: empty existing -> adds built-in preset & marks seeded
        val (seededEmpty, idsEmpty) = ModelAliasConfig.seedBuiltinGroups(emptyList(), emptySet())
        assertEquals(1, seededEmpty.size)
        assertEquals("builtin_minimax_m3_1_flash", seededEmpty.single().id)
        assertTrue("builtin_minimax_m3_1_flash" in idsEmpty)

        // Seeding: user already has a custom space-bunny group -> does not duplicate
        val userGroup = ModelMergeGroup("user_1", "my-minimax", listOf("space-bunny"))
        val (seededExisting, idsExisting) = ModelAliasConfig.seedBuiltinGroups(listOf(userGroup), emptySet())
        assertEquals(listOf(userGroup), seededExisting)
        assertTrue("builtin_minimax_m3_1_flash" in idsExisting)

        // Seeding: already seeded (e.g. user deleted the preset) -> stays empty
        val (seededDeleted, idsDeleted) = ModelAliasConfig.seedBuiltinGroups(emptyList(), setOf("builtin_minimax_m3_1_flash"))
        assertTrue(seededDeleted.isEmpty())
        assertEquals(setOf("builtin_minimax_m3_1_flash"), idsDeleted)
    }
}
