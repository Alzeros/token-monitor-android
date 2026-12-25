package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandCatalogTest {
    @Test fun resolvesKnownClientsAndAliases() {
        assertEquals("codex", BrandCatalog.forClient("codex").iconKey)
        assertEquals("claude", BrandCatalog.forClient("claude").iconKey)
        assertEquals("claude", BrandCatalog.forClient("claude-code").iconKey)
        assertEquals("antigravity", BrandCatalog.forClient("antigravity").iconKey)
        assertEquals("antigravity", BrandCatalog.forClient("antigravity-cli").iconKey)
        assertEquals("workbuddy", BrandCatalog.forClient("workbuddy").iconKey)
        assertEquals("copilot", BrandCatalog.forClient("github-copilot").iconKey)
        assertEquals("opencode", BrandCatalog.forClient("opencode").iconKey)
        assertEquals("qoder", BrandCatalog.forClient("qoder").iconKey)
        assertEquals("qodercn", BrandCatalog.forClient("qodercn").iconKey)
        assertEquals("hermes_agent", BrandCatalog.forClient("hermes").iconKey)
        assertEquals("xiaomi", BrandCatalog.forClient("mimo").iconKey)
        assertEquals("zai", BrandCatalog.forClient("zcode").iconKey)
        assertEquals("minimax", BrandCatalog.forClient("mcode").iconKey)
        assertEquals("meta", BrandCatalog.forClient("muse").iconKey)
        assertEquals("gemini_cli", BrandCatalog.forClient("gemini").iconKey)
        assertEquals("zhanlu", BrandCatalog.forClient("zhanlu").iconKey)
        assertEquals("zhanlu", BrandCatalog.forClient("zhanlu-cli").iconKey)
        assertEquals("Zhanlu", BrandCatalog.formatClientName("zhanlu"))
    }

    @Test fun resolvesModelVendorsAcrossEcosystems() {
        val cases = mapOf(
            "gpt-6.2-astra" to "codex",
            "gpt-5-codex" to "codex",
            "o3-mini" to "codex",
            "o4-mini-high" to "codex",
            "claude-sonnet-4-5" to "claude",
            "anthropic/claude-opus-4" to "claude",
            "gemini-2.5-pro" to "gemini",
            "gemma-3-27b" to "gemini",
            "deepseek-r1" to "deepseek",
            "qwen3-coder-plus" to "qwen",
            "qwq-32b" to "qwen",
            "kimi-k2" to "kimi",
            "k3-256k" to "kimi",
            "glm-4.5" to "zai",
            "glm5.3" to "zai",
            "chatglm-pro" to "zai",
            "minimax-m1" to "minimax",
            "grok-3" to "grok",
            "llama-3.3-70b-instruct" to "meta",
            "muse-ember-1.1" to "meta",
            "muse-ember-1.1-free" to "meta",
            "Muse Ember 1.1 Free" to "meta",
            "muse-spark-2" to "meta",
            "mistral-large-latest" to "mistral",
            "doubao-1.5-pro" to "doubao",
            "hunyuan-turbos" to "hunyuan",
            "hy4-flash-free" to "hunyuan",
            "longcat-flash-chat" to "longcat",
            "ernie-5.5-flash" to "baidu",
            "spark-x2.6" to "iflytek",
            "sensenova-6.7-flash-lite" to "sensetime",
            "ling-3.1-flash" to "antgroup",
            "intern-s2" to "shailab",
            "agents-a1" to "shailab",
            "atria-dawn" to "shailab",
            "mercury-3" to "inception",
            "lfm-2.5-2.6b" to "liquidai",
            "laguna-xs.2" to "poolside",
            "nex-n2.5-pro" to "nexagi",
            "neohorse-1-9b" to "tokenrhythm",
            "agentic-27b" to "opencsg",
            "north-mini-code" to "cohere",
            "cursor-small" to "cursor",
            "amazon-nova-pro" to "amazon",
            "nova-lite" to "amazon",
            "phi-4" to "microsoft",
            "mai-ds-r1" to "microsoft",
            "sonar-pro" to "perplexity",
            "granite-3.3-8b" to "ibm",
            "jamba-1.5-large" to "ai21",
            "olmo-3-32b" to "allenai",
            "hermes-4-70b" to "nous",
            "kat-coder" to "kuaishou",
            "yi-lightning" to "yi",
            "baichuan4-turbo" to "baichuan",
            "minicpm-v-2.6" to "minicpm",
            "openpangu-embedded-7b" to "pangu",
            "skywork-r1v" to "skywork",
            "mimo-v2-flash" to "xiaomi",
            "nemotron-70b" to "nvidia",
            "step-2-16k" to "stepfun",
            "command-r-plus" to "cohere",
            "swe-1" to "devin",
            "inkling-2-small" to "thinkingmachines",
            "big-pickle" to "opencode",
            "opencode/big-pickle" to "opencode",
            "Big Pickle" to "opencode",
            "iceman-free" to "opencode",
            "iceman-contributor-free" to "opencode",
            "flint-v1.1-free" to "recursive",
            "flint-40b-free" to "recursive",
            "recursive/flint-v1.1:free" to "recursive",
            "subq-savant-1.4-free" to "subq",
            "subquadratic/subq-savant-1.4" to "subq",
            "cursor-auto" to "cursor"
        )
        for ((model, expectedIcon) in cases) {
            val brand = BrandCatalog.forModel(model)
            assertEquals("Model $model", expectedIcon, brand.iconKey)
        }
    }

    @Test fun resolvesQuotaProviders() {
        assertEquals("copilot", BrandCatalog.forProvider("copilot").iconKey)
        assertEquals("minimax", BrandCatalog.forProvider("minimax").iconKey)
        assertEquals("opencode", BrandCatalog.forProvider("opencode").iconKey)
        assertEquals("qoder", BrandCatalog.forProvider("qoder").iconKey)
        assertEquals("workbuddy", BrandCatalog.forProvider("workbuddy").iconKey)
        assertEquals("droid", BrandCatalog.forProvider("factory").iconKey)
        assertEquals("zai", BrandCatalog.forProvider("zaiteam").iconKey)
        assertEquals("openrouter", BrandCatalog.forProvider("openrouter").iconKey)
        assertEquals("newapi", BrandCatalog.forProvider("newapi").iconKey)
        assertEquals("sub2api", BrandCatalog.forProvider("sub2api").iconKey)
    }

    @Test fun resolvesOsIcons() {
        assertEquals("os_windows", BrandCatalog.forOs("Windows 11", "win32")?.iconKey)
        assertEquals("os_apple", BrandCatalog.forOs("macOS 15", "darwin")?.iconKey)
        assertEquals("os_linux", BrandCatalog.forOs("Ubuntu 24.04", "linux")?.iconKey)
        assertNull(BrandCatalog.forOs(null, null))
    }

    @Test fun monochromeBrandsUseAdaptiveInkWhileColoredBrandsKeepTint() {
        val cursor = BrandCatalog.forClient("cursor")
        assertTrue(cursor.adaptiveInk)

        val claude = BrandCatalog.forClient("claude")
        assertFalse(claude.adaptiveInk)
        assertEquals(0xFFCC7C5E.toInt(), claude.lightColor)

        val meta = BrandCatalog.forModel("llama-3.3-70b")
        assertFalse(meta.adaptiveInk)
        assertEquals(0xFF1D65C1.toInt(), meta.lightColor)
        assertEquals(0xFF4385DB.toInt(), meta.darkColor)
    }

    @Test fun unknownBrandProducesDeterministicFallbackMonogram() {
        val first = BrandCatalog.forModel("myorg/zebra-1")
        val second = BrandCatalog.forModel("myorg/zebra-1")
        assertNull(first.iconKey)
        assertEquals("Z", first.monogram)
        assertEquals(first.lightColor, second.lightColor)
        assertFalse(first.adaptiveInk)

        val client = BrandCatalog.forClient("acme-cli")
        assertNull(client.iconKey)
        assertEquals("A", client.monogram)
        assertNotNull(client.lightColor)
    }

    @Test fun formatsClientAndModelDisplayNamesWithStyleACasing() {
        assertEquals("Claude", BrandCatalog.formatClientName("claude"))
        assertEquals("Codex", BrandCatalog.formatClientName("codex"))
        assertEquals("WorkBuddy", BrandCatalog.formatClientName("workbuddy"))
        assertEquals("Antigravity", BrandCatalog.formatClientName("antigravity"))
        assertEquals("MCode", BrandCatalog.formatClientName("mcode"))
        assertEquals("MiMo", BrandCatalog.formatClientName("mimo"))
        assertEquals("DSH", BrandCatalog.formatClientName("dsh"))
        assertEquals("Cherry Studio", BrandCatalog.formatClientName("cherrystudio"))

        assertEquals("GLM-5.2", BrandCatalog.formatModelName("glm-5.2"))
        assertEquals("Claude-Opus-5", BrandCatalog.formatModelName("claude-opus-5"))
        assertEquals("DeepSeek-V4.1-Flash", BrandCatalog.formatModelName("deepseek-v4.1-flash"))
        assertEquals("GPT-6.1-Sol", BrandCatalog.formatModelName("gpt-6.1-sol"))
        assertEquals("Claude-Fable-5-1", BrandCatalog.formatModelName("claude-fable-5-1"))
        assertEquals("GPT-4o-Mini", BrandCatalog.formatModelName("gpt-4o-mini"))
        assertEquals("o3-Mini", BrandCatalog.formatModelName("o3-mini"))
        assertEquals("MiniMax-M2.5", BrandCatalog.formatModelName("minimax-m2.5"))
        assertEquals("Kimi-K2.6-Coding", BrandCatalog.formatModelName("kimi-k2.6-coding"))
        assertEquals("LongCat-Flash-Chat", BrandCatalog.formatModelName("longcat-flash-chat"))
        assertEquals("ERNIE-5.5-Flash", BrandCatalog.formatModelName("ernie-5.5-flash"))
        assertEquals("Qwen3-Coder-Plus", BrandCatalog.formatModelName("qwen3-coder-plus"))
        assertEquals("Agentic-27B", BrandCatalog.formatModelName("agentic-27b"))
        assertEquals("NeoHorse-1.5-Flash", BrandCatalog.formatModelName("neohorse-1.5-flash"))
        assertEquals("SenseNova-6.7-Flash-Lite", BrandCatalog.formatModelName("sensenova-6.7-flash-lite"))
        assertEquals("LFM-2.5-2.6B", BrandCatalog.formatModelName("lfm-2.5-2.6b"))
        assertEquals("Laguna-XS.2", BrandCatalog.formatModelName("laguna-xs.2"))
        assertEquals("Spark-X2.6", BrandCatalog.formatModelName("spark-x2.6"))
        assertEquals("Nex-N2.5-Pro", BrandCatalog.formatModelName("nex-n2.5-pro"))
        assertEquals("Intern-S2", BrandCatalog.formatModelName("intern-s2"))
        assertEquals("Agents-A1", BrandCatalog.formatModelName("agents-a1"))
        assertEquals("KAT-Coder", BrandCatalog.formatModelName("kat-coder"))
        assertEquals("OLMo-3-32B", BrandCatalog.formatModelName("olmo-3-32b"))
        assertEquals("MiniCPM-V-2.6", BrandCatalog.formatModelName("minicpm-v-2.6"))
        assertEquals("OpenPangu-7B", BrandCatalog.formatModelName("openpangu-7b"))
        assertEquals("SubQ-Savant-1.4", BrandCatalog.formatModelName("subq-savant-1.4"))
        assertEquals("Flint-V1.1", BrandCatalog.formatModelName("flint-v1.1"))
        assertEquals("<synthetic>", BrandCatalog.formatModelName("<synthetic>"))

        // All-lowercase custom group names (e.g. auto-filled from raw IDs) still get Style A formatting,
        // while intentionally capitalized custom group names keep user casing.
        val cfg = ModelAliasConfig.DEFAULT.copy(
            groups = listOf(
                ModelMergeGroup("g1", "minimax-m3.1-flash", listOf("space-bunny")),
                ModelMergeGroup("g2", "deepseek-v4-flash", listOf("deepseek-v4-flash-1017")),
                ModelMergeGroup("g3", "MyCustom-v2", listOf("foo-bar"))
            )
        )
        assertEquals("MiniMax-M3.1-Flash", BrandCatalog.formatModelName("minimax-m3.1-flash", cfg))
        assertEquals("DeepSeek-V4-Flash", BrandCatalog.formatModelName("deepseek-v4-flash", cfg))
        assertEquals("MyCustom-v2", BrandCatalog.formatModelName("MyCustom-v2", cfg))
    }
}
