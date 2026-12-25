package dev.tokenmonitor.widget

import java.util.Locale
import kotlin.math.abs

internal data class BrandSpec(
    val id: String,
    val iconKey: String?,
    val lightColor: Int,
    val darkColor: Int,
    val adaptiveInk: Boolean,
    val monogram: String
)

internal data class VendorInfo(
    val id: String,
    val displayName: String,
    val brand: BrandSpec,
    val isBuiltIn: Boolean = true
)

internal object BrandCatalog {
    private data class VendorEntry(
        val id: String,
        val iconKey: String = id.replace('-', '_'),
        val lightColor: Int = 0xFF6AB4F0.toInt(),
        val darkColor: Int = lightColor,
        val adaptiveInk: Boolean = false
    )

    private val fallbackColors = listOf(
        0xFF2B7FD9.toInt() to 0xFF6AB4F0.toInt(),
        0xFF2E9460.toInt() to 0xFF5FBF8A.toInt(),
        0xFF7B56D6.toInt() to 0xFFA57DF0.toInt(),
        0xFFBE52A6.toInt() to 0xFFD97BC4.toInt(),
        0xFFB58900.toInt() to 0xFFF0D66A.toInt(),
        0xFFD64559.toInt() to 0xFFF06A7B.toInt()
    )

    // Derived from Javis603/token-monitor src/shared/vendorPresentation.js (MIT)
    private val vendors: Map<String, VendorEntry> = listOf(
        VendorEntry("claude", lightColor = 0xFFCC7C5E.toInt()),
        VendorEntry("codex", lightColor = 0xFF3A8E9B.toInt(), darkColor = 0xFF49A3B0.toInt()),
        VendorEntry("opencode", adaptiveInk = true),
        VendorEntry("hermes", iconKey = "hermes_agent", lightColor = 0xFFB8921F.toInt(), darkColor = 0xFFD4AF37.toInt()),
        VendorEntry("openclaw", lightColor = 0xFFE53E3E.toInt(), darkColor = 0xFFFF4D4D.toInt()),
        VendorEntry("cursor", adaptiveInk = true),
        VendorEntry("antigravity", lightColor = 0xFF4285F4.toInt(), darkColor = 0xFF669DF6.toInt()),
        VendorEntry("gemini", lightColor = 0xFF4285F4.toInt(), darkColor = 0xFF669DF6.toInt()),
        VendorEntry("cline", lightColor = 0xFF8B3FD0.toInt(), darkColor = 0xFFAA68EA.toInt()),
        VendorEntry("amp", lightColor = 0xFFE04132.toInt(), darkColor = 0xFFF34E3F.toInt()),
        VendorEntry("droid", adaptiveInk = true),
        VendorEntry("kimi", adaptiveInk = true),
        VendorEntry("qwen", lightColor = 0xFF615CED.toInt(), darkColor = 0xFF7771F4.toInt()),
        VendorEntry("grok", iconKey = "xai", adaptiveInk = true),
        VendorEntry("copilot", adaptiveInk = true),
        VendorEntry("pi", adaptiveInk = true),
        VendorEntry("omp", lightColor = 0xFFD639AA.toInt(), darkColor = 0xFFED4ABF.toInt()),
        VendorEntry("senpi", lightColor = 0xFF0284C7.toInt(), darkColor = 0xFF00D4FF.toInt()),
        VendorEntry("goose", adaptiveInk = true),
        VendorEntry("zed", lightColor = 0xFF4173E7.toInt(), darkColor = 0xFF5C8BFF.toInt()),
        VendorEntry("kilo", lightColor = 0xFFB09A00.toInt(), darkColor = 0xFFF8F676.toInt()),
        VendorEntry("commandcode", lightColor = 0xFF8C4EDD.toInt(), darkColor = 0xFF9D66E7.toInt()),
        VendorEntry("mimo", iconKey = "xiaomi", adaptiveInk = true),
        VendorEntry("muse", iconKey = "meta", lightColor = 0xFF0866FF.toInt(), darkColor = 0xFF4A90FF.toInt()),
        VendorEntry("zcode", iconKey = "zai", adaptiveInk = true),
        VendorEntry("kiro", lightColor = 0xFF9046FF.toInt(), darkColor = 0xFFA66AFF.toInt()),
        VendorEntry("codebuddy", lightColor = 0xFF6C4DFF.toInt(), darkColor = 0xFF8064FF.toInt()),
        VendorEntry("workbuddy", lightColor = 0xFF09A688.toInt(), darkColor = 0xFF0DC8A5.toInt()),
        VendorEntry("proma", adaptiveInk = true),
        VendorEntry("catpaw", lightColor = 0xFF059669.toInt(), darkColor = 0xFF00FFA2.toInt()),
        VendorEntry("qoder", lightColor = 0xFF15A847.toInt(), darkColor = 0xFF2ADB5C.toInt()),
        VendorEntry("qodercn", lightColor = 0xFF15A847.toInt(), darkColor = 0xFF2ADB5C.toInt()),
        VendorEntry("reasonix", lightColor = 0xFF4D6BFE.toInt(), darkColor = 0xFF6B85FF.toInt()),
        VendorEntry("dsh", lightColor = 0xFF4D6BFE.toInt(), darkColor = 0xFF6B85FF.toInt()),
        VendorEntry("cherrystudio", lightColor = 0xFFEA5E5D.toInt()),
        VendorEntry("lmstudio", lightColor = 0xFF6C5CE7.toInt(), darkColor = 0xFF8074E8.toInt()),
        VendorEntry("unsloth", lightColor = 0xFF2F9E48.toInt(), darkColor = 0xFF40B85A.toInt()),
        VendorEntry("devin", adaptiveInk = true),
        VendorEntry("fx", adaptiveInk = true),
        VendorEntry("mcode", iconKey = "minimax", lightColor = 0xFFF23F5D.toInt()),
        VendorEntry("mistral", lightColor = 0xFFFA520F.toInt()),
        VendorEntry("prime-agent", iconKey = "prime_agent", adaptiveInk = true),
        VendorEntry("jcode", adaptiveInk = true),
        VendorEntry("junie", lightColor = 0xFF22A836.toInt(), darkColor = 0xFF47E054.toInt()),
        VendorEntry("opencodereview", lightColor = 0xFF16A34A.toInt(), darkColor = 0xFF2BDE5E.toInt()),
        VendorEntry("openrouter", lightColor = 0xFF6566F1.toInt(), darkColor = 0xFF7D7EF5.toInt()),
        VendorEntry("deepseek", lightColor = 0xFF4D6BFE.toInt(), darkColor = 0xFF6B85FF.toInt()),
        VendorEntry("xai", iconKey = "grok", adaptiveInk = true),
        VendorEntry("meta", lightColor = 0xFF1D65C1.toInt(), darkColor = 0xFF4385DB.toInt()),
        VendorEntry("moonshot", adaptiveInk = true),
        VendorEntry("zai", adaptiveInk = true),
        VendorEntry("zaiteam", iconKey = "zai", adaptiveInk = true),
        VendorEntry("cohere", lightColor = 0xFF39594D.toInt(), darkColor = 0xFF66937D.toInt()),
        VendorEntry("xiaomi", adaptiveInk = true),
        VendorEntry("minimax", lightColor = 0xFFF23F5D.toInt()),
        VendorEntry("doubao", lightColor = 0xFF1E37FC.toInt(), darkColor = 0xFF5064FF.toInt()),
        VendorEntry("hunyuan", lightColor = 0xFF0053E0.toInt(), darkColor = 0xFF277DE3.toInt()),
        VendorEntry("longcat", iconKey = "longcat", lightColor = 0xFF059669.toInt(), darkColor = 0xFF00FFA2.toInt()),
        VendorEntry("baidu", iconKey = "baidu", lightColor = 0xFF2932E1.toInt(), darkColor = 0xFF5B7BFF.toInt()),
        VendorEntry("iflytek", iconKey = "iflytek", lightColor = 0xFF0070F3.toInt(), darkColor = 0xFF4A9EFF.toInt()),
        VendorEntry("sensetime", iconKey = "sensetime", lightColor = 0xFFE60023.toInt(), darkColor = 0xFFFF4D6A.toInt()),
        VendorEntry("antgroup", iconKey = "antgroup", lightColor = 0xFF1677FF.toInt(), darkColor = 0xFF4D9BFF.toInt()),
        VendorEntry("shailab", iconKey = "shailab", lightColor = 0xFF2B5CE6.toInt(), darkColor = 0xFF5C85FF.toInt()),
        VendorEntry("inception", iconKey = "inception", lightColor = 0xFF5B5CE6.toInt(), darkColor = 0xFF8183FF.toInt()),
        VendorEntry("liquidai", iconKey = "liquidai", lightColor = 0xFF0EA5E9.toInt(), darkColor = 0xFF38BDF8.toInt()),
        VendorEntry("poolside", iconKey = "poolside", lightColor = 0xFF0284C7.toInt(), darkColor = 0xFF38BDF8.toInt()),
        VendorEntry("nexagi", iconKey = "nexagi", lightColor = 0xFF7C3AED.toInt(), darkColor = 0xFFA78BFA.toInt()),
        VendorEntry("tokenrhythm", iconKey = "tokenrhythm", lightColor = 0xFFD97706.toInt(), darkColor = 0xFFFBBF24.toInt()),
        VendorEntry("opencsg", iconKey = "opencsg", lightColor = 0xFF2563EB.toInt(), darkColor = 0xFF60A5FA.toInt()),
        VendorEntry("amazon", iconKey = "amazon", lightColor = 0xFFFF9900.toInt(), darkColor = 0xFFFFB340.toInt()),
        VendorEntry("microsoft", iconKey = "microsoft", lightColor = 0xFF0078D4.toInt(), darkColor = 0xFF4CC2FF.toInt()),
        VendorEntry("perplexity", iconKey = "perplexity", lightColor = 0xFF1FB8CD.toInt(), darkColor = 0xFF2DD4E8.toInt()),
        VendorEntry("ibm", iconKey = "ibm", lightColor = 0xFF0F62FE.toInt(), darkColor = 0xFF4589FF.toInt()),
        VendorEntry("ai21", iconKey = "ai21", lightColor = 0xFFE11D48.toInt(), darkColor = 0xFFFB7185.toInt()),
        VendorEntry("allenai", iconKey = "allenai", lightColor = 0xFFF0529C.toInt(), darkColor = 0xFFF472B6.toInt()),
        VendorEntry("nous", iconKey = "nous", lightColor = 0xFF4F46E5.toInt(), darkColor = 0xFF818CF8.toInt()),
        VendorEntry("kuaishou", iconKey = "kuaishou", lightColor = 0xFFFF4906.toInt(), darkColor = 0xFFFF7847.toInt()),
        VendorEntry("yi", iconKey = "yi", lightColor = 0xFF00A870.toInt(), darkColor = 0xFF2DD4A0.toInt()),
        VendorEntry("baichuan", iconKey = "baichuan", lightColor = 0xFFFF6A00.toInt(), darkColor = 0xFFFF944D.toInt()),
        VendorEntry("minicpm", iconKey = "minicpm", lightColor = 0xFF2563EB.toInt(), darkColor = 0xFF60A5FA.toInt()),
        VendorEntry("pangu", iconKey = "pangu", lightColor = 0xFFCF0A2C.toInt(), darkColor = 0xFFF87171.toInt()),
        VendorEntry("skywork", iconKey = "skywork", lightColor = 0xFF6D28D9.toInt(), darkColor = 0xFFA78BFA.toInt()),
        VendorEntry("volcengine", lightColor = 0xFF006EFF.toInt(), darkColor = 0xFF2A88FF.toInt()),
        VendorEntry("ollama", adaptiveInk = true),
        VendorEntry("trae", lightColor = 0xFF0F9D58.toInt(), darkColor = 0xFF32F08C.toInt()),
        VendorEntry("alibaba", lightColor = 0xFF615CED.toInt(), darkColor = 0xFF7771F4.toInt()),
        VendorEntry("stepfun", adaptiveInk = true),
        VendorEntry("nvidia", lightColor = 0xFF5C9A10.toInt(), darkColor = 0xFF74B71B.toInt()),
        VendorEntry("thinkingmachines", adaptiveInk = true),
        VendorEntry("typesafe", adaptiveInk = true),
        VendorEntry("notion", adaptiveInk = true),
        VendorEntry("manus", adaptiveInk = true),
        VendorEntry("hark", adaptiveInk = true),
        VendorEntry("opendesign", adaptiveInk = true),
        VendorEntry("thirdparty", lightColor = 0xFF64748B.toInt(), darkColor = 0xFF94A3B8.toInt()),
        VendorEntry("factory", iconKey = "droid", adaptiveInk = true),
        VendorEntry("newapi", lightColor = 0xFF3B82F6.toInt(), darkColor = 0xFF60A5FA.toInt()),
        VendorEntry("sub2api", lightColor = 0xFF0EA5E9.toInt(), darkColor = 0xFF38BDF8.toInt()),
        VendorEntry("zhanlu", lightColor = 0xFF3E4CEB.toInt(), darkColor = 0xFF7B85FF.toInt()),
        VendorEntry("recursive", adaptiveInk = true),
        VendorEntry("subq", lightColor = 0xFFEB521E.toInt(), darkColor = 0xFFFF7547.toInt())
    ).associateBy { it.id }

    private val clientAliases = mapOf(
        "antigravity-cli" to "antigravity",
        "antigravity_cli" to "antigravity",
        "claude-code" to "claude",
        "claude_code" to "claude",
        "anthropic" to "claude",
        "codex-cli" to "codex",
        "codex_cli" to "codex",
        "openai" to "codex",
        "github-copilot" to "copilot",
        "github_copilot" to "copilot",
        "gemini-cli" to "gemini",
        "gemini_cli" to "gemini",
        "hermes-agent" to "hermes",
        "hermes_agent" to "hermes",
        "prime_agent" to "prime-agent",
        "factory-droid" to "droid",
        "factory_droid" to "droid",
        "deepseek-harness" to "dsh",
        "kimi-code" to "kimi",
        "kimi-work" to "kimi",
        "qoder-cn" to "qodercn",
        "qoder_cn" to "qodercn",
        "cherry-studio" to "cherrystudio",
        "lm-studio" to "lmstudio",
        "command-code" to "commandcode",
        "open-code" to "opencode",
        "open-claw" to "openclaw",
        "work-buddy" to "workbuddy",
        "code-buddy" to "codebuddy",
        "zhanlu-cli" to "zhanlu",
        "zhanlu_cli" to "zhanlu",
        "zhanlucode" to "zhanlu",
        "muse-code" to "muse",
        "xiaomi-mimo" to "mimo",
        "glm" to "zai",
        "zhipu" to "zai",
        "meituan" to "longcat",
        "ernie" to "baidu",
        "wenxin" to "baidu",
        "qianfan" to "baidu",
        "xinghuo" to "iflytek",
        "sensenova" to "sensetime",
        "inclusionai" to "antgroup",
        "bailing" to "antgroup",
        "intern" to "shailab",
        "internlm" to "shailab",
        "inceptionlabs" to "inception",
        "liquid-ai" to "liquidai",
        "nex-agi" to "nexagi",
        "neohorse" to "tokenrhythm",
        "aws" to "amazon",
        "bedrock" to "amazon",
        "sonar" to "perplexity",
        "granite" to "ibm",
        "jamba" to "ai21",
        "olmo" to "allenai",
        "nousresearch" to "nous",
        "kwai" to "kuaishou",
        "kat" to "kuaishou",
        "01ai" to "yi",
        "01-ai" to "yi",
        "modelbest" to "minicpm",
        "openbmb" to "minicpm",
        "huawei" to "pangu",
        "openpangu" to "pangu",
        "kunlun" to "skywork",
        "open-router" to "openrouter",
        "third-party" to "thirdparty",
        "trae-cn" to "trae",
        "recursivesi" to "recursive",
        "subquadratic" to "subq"
    )

    // Exact model-to-vendor patterns derived from Javis603/token-monitor usageCharts.js (MIT)
    private val reCursor = Regex("^(cursor-)?auto$|^cursor[-_]")
    private val reClaude = Regex("claude|anthropic|sonnet|opus|haiku")
    private val reOpenAi = Regex("gpt|openai|codex|^o[134](?:-|$)|o[134]-(mini|pro|preview)|chatgpt")
    private val reGemini = Regex("gemini|gemma|google")
    private val reXai = Regex("grok|xai")
    private val reDeepSeek = Regex("deepseek")
    private val reNvidia = Regex("nemotron|nvidia")
    private val reMeta = Regex("llama|meta|(?:^|[^a-z0-9])muse(?:[-_\\s]|$)")
    private val reMistral = Regex("mistral|mixtral|codestral")
    private val reQwen = Regex("qwen|qwq|qvq|qmodel")
    private val reKimi = Regex("kimi|moonshot|k2d6-agent|k3-agent|(?:^|[^a-z0-9])k[23](?:[^a-z0-9]|$)")
    private val reZai = Regex("chatglm|\\bglm(?:[-_]|\\d)|\\bzai\\b|z\\.ai|zhipu")
    private val reCohere = Regex("cohere|command-r|\\bnorth[-_]")
    private val reXiaomi = Regex("mimo|xiaomi")
    private val reMiniMax = Regex("minimax|\\babab")
    private val reDoubao = Regex("doubao|\\bseed(?:-|$)")
    private val reStepFun = Regex("stepfun|step-")
    private val reHunyuan = Regex("hy\\d|hunyuan")
    private val reLongCat = Regex("longcat|meituan")
    private val reBaidu = Regex("\\bernie|wenxin|qianfan|baidu")
    private val reIFlytek = Regex("\\bspark[-_x]|iflytek|xinghuo")
    private val reSenseTime = Regex("sensenova|sensechat|sensetime")
    private val reAntGroup = Regex("\\bling[-_\\d]|\\bring[-_\\d]|inclusionai|bailing")
    private val reShAiLab = Regex("\\bintern[-_]|internlm|internvl|internscience|\\bagents[-_]a\\d|\\batria[-_]")
    private val reInception = Regex("\\bmercury[-_\\d]|inceptionlabs")
    private val reLiquidAi = Regex("\\blfm[-_\\d]|liquid[-_]?ai")
    private val rePoolside = Regex("\\blaguna[-_]|poolside")
    private val reNexAgi = Regex("\\bnex[-_]n\\d|nex[-_]?agi")
    private val reTokenRhythm = Regex("neohorse|tokenrhythm")
    private val reOpenCsg = Regex("\\bagentic[-_]\\d+b|opencsg")
    private val reAmazon = Regex("\\bamazon\\b|\\bnova[-_](?:pro|lite|micro|premier|sonic|reel|canvas|2)|\\btitan[-_]")
    private val reMicrosoft = Regex("\\bphi[-_]?[234]\\b|\\bphi[-_](?:mini|small|medium|vision|multimodal)|\\bmai[-_]|wizardlm|microsoft")
    private val rePerplexity = Regex("\\bsonar(?:[-_]|$)|\\br1[-_]1776\\b|perplexity")
    private val reIbm = Regex("\\bgranite[-_\\d]|\\bibm\\b")
    private val reAi21 = Regex("\\bjamba[-_\\d]|\\bai21\\b")
    private val reAllenAi = Regex("\\bolmo[-_\\d]|\\bmolmo[-_\\d]|\\btulu[-_\\d]|allenai")
    private val reNous = Regex("\\bhermes[-_\\d]|nous[-_]?hermes|nousresearch")
    private val reKuaishou = Regex("\\bkat[-_](?:coder|dev|v\\d|pro|flash|mini)|kwai|kuaishou|kolors")
    private val reYi = Regex("\\byi[-_](?:large|lightning|coder|vision|spark|medium|vl|1\\.5|34b|6b|9b)|01[-_]?ai")
    private val reBaichuan = Regex("baichuan")
    private val reMiniCpm = Regex("minicpm|openbmb|modelbest")
    private val rePangu = Regex("openpangu|\\bpangu[-_\\d]|\\bpangu\\b")
    private val reSkywork = Regex("skywork|kunlun")
    private val reDevin = Regex("^swe[-_]|devin|cognition")
    private val reThinking = Regex("inkling|thinking[ -]?machines")
    private val reRecursive = Regex("(?:^|[^a-z0-9])flint(?:[-_\\s]?(?:v?\\d|\\d+b)|$)|recursivesi|\\brecursive(?:[-_/\\s]|$)")
    private val reSubq = Regex("\\bsubq(?:uadratic)?\\b|(?:^|[^a-z0-9])subq[-_]|(?:^|[^a-z0-9])savant[-_\\s]?\\d")
    private val reOpenCodeStealth = Regex("(?:^|[^a-z0-9])(?:big[-_\\s]?pickle|iceman)(?:[^a-z0-9]|$)")

    fun forClient(rawName: String): BrandSpec {
        val key = canonicalKey(rawName)
        if (key == "gemini") {
            return BrandSpec(
                id = "gemini",
                iconKey = "gemini_cli",
                lightColor = 0xFF4285F4.toInt(),
                darkColor = 0xFF669DF6.toInt(),
                adaptiveInk = false,
                monogram = monogramOf(rawName)
            )
        }
        val entry = vendors[key]
        return entry?.toSpec(rawName) ?: fallbackSpec(rawName)
    }

    const val OTHER_VENDOR_ID = "other"
    const val OTHER_VENDOR_NAME = "其他"

    private val builtInVendorDisplayNames: List<Pair<String, String>> = listOf(
        "claude" to "Anthropic",
        "codex" to "OpenAI",
        "gemini" to "Google",
        "deepseek" to "DeepSeek",
        "zai" to "智谱 GLM",
        "minimax" to "MiniMax",
        "kimi" to "Kimi",
        "qwen" to "Qwen",
        "xai" to "xAI",
        "xiaomi" to "小米 MiMo",
        "doubao" to "豆包",
        "hunyuan" to "腾讯混元",
        "longcat" to "美团 LongCat",
        "baidu" to "百度文心",
        "iflytek" to "科大讯飞",
        "sensetime" to "商汤日日新",
        "antgroup" to "蚂蚁百灵",
        "shailab" to "上海 AI Lab",
        "kuaishou" to "快手 KAT",
        "yi" to "零一万物",
        "baichuan" to "百川智能",
        "minicpm" to "面壁智能",
        "pangu" to "华为盘古",
        "skywork" to "昆仑万维",
        "meta" to "Meta",
        "mistral" to "Mistral",
        "stepfun" to "阶跃星辰",
        "nvidia" to "NVIDIA",
        "cohere" to "Cohere",
        "amazon" to "Amazon",
        "microsoft" to "Microsoft",
        "perplexity" to "Perplexity",
        "ibm" to "IBM",
        "ai21" to "AI21",
        "allenai" to "AllenAI",
        "nous" to "Nous Research",
        "inception" to "Inception",
        "liquidai" to "Liquid AI",
        "poolside" to "Poolside",
        "nexagi" to "Nex-AGI",
        "tokenrhythm" to "基元律动",
        "opencsg" to "OpenCSG",
        "cursor" to "Cursor",
        "devin" to "Cognition",
        "thinkingmachines" to "Thinking Machines",
        "recursive" to "Recursive",
        "subq" to "SubQ",
        "opencode" to "OpenCode"
    )

    private val builtInVendorMap: Map<String, VendorInfo> by lazy {
        builtInVendorDisplayNames.associate { (id, title) ->
            val spec = vendors[id]?.toSpec(title) ?: fallbackSpec(title)
            id to VendorInfo(id = id, displayName = title, brand = spec, isBuiltIn = true)
        }
    }

    val modelVendorOptions: List<VendorInfo> by lazy {
        builtInVendorDisplayNames.mapNotNull { (id, _) -> builtInVendorMap[id] }
    }

    private val otherVendorInfo: VendorInfo by lazy {
        VendorInfo(
            id = OTHER_VENDOR_ID,
            displayName = OTHER_VENDOR_NAME,
            brand = BrandSpec(
                id = OTHER_VENDOR_ID,
                iconKey = null,
                lightColor = 0xFF64748B.toInt(),
                darkColor = 0xFF94A3B8.toInt(),
                adaptiveInk = false,
                monogram = "?"
            ),
            isBuiltIn = true
        )
    }

    fun vendorInfo(vendorIdOrCustom: String?): VendorInfo {
        val raw = vendorIdOrCustom?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals(OTHER_VENDOR_ID, ignoreCase = true) || raw == OTHER_VENDOR_NAME) {
            return otherVendorInfo
        }
        val lower = raw.lowercase(Locale.ROOT)
        builtInVendorMap[lower]?.let { return it }
        builtInVendorMap.values.firstOrNull { it.displayName.equals(raw, ignoreCase = true) }?.let { return it }
        val canonical = canonicalKey(raw)
        val mappedId = when (canonical) {
            "grok" -> "xai"
            "moonshot" -> "kimi"
            "alibaba" -> "qwen"
            "mimo" -> "xiaomi"
            "zcode", "zaiteam" -> "zai"
            "mcode" -> "minimax"
            "catpaw" -> "longcat"
            else -> canonical
        }
        builtInVendorMap[mappedId]?.let { return it }
        val strippedCustom = if (lower.startsWith("custom:")) raw.substring(7).trim() else raw
        if (strippedCustom.isEmpty()) return otherVendorInfo
        return VendorInfo(
            id = "custom:${strippedCustom.lowercase(Locale.ROOT)}",
            displayName = strippedCustom,
            brand = fallbackSpec(strippedCustom),
            isBuiltIn = false
        )
    }

    fun forVendor(vendorIdOrCustom: String?): BrandSpec = vendorInfo(vendorIdOrCustom).brand

    fun forModel(
        rawModel: String,
        aliasConfig: ModelAliasConfig? = null,
        fallbackVendorId: String? = null
    ): BrandSpec {
        if (rawModel.trim() == OTHER_VENDOR_NAME) return otherVendorInfo.brand
        val override = aliasConfig?.findVendorOverride(rawModel)
        if (override != null) return vendorInfo(override).brand
        if (isPreservedRouteLabel(rawModel)) return fallbackSpec(rawModel)
        val vendorId = modelVendorId(rawModel) ?: fallbackVendorId?.trim()?.takeIf { it.isNotEmpty() }
        val entry = vendorId?.let { vendors[it] }
        return entry?.toSpec(rawModel) ?: fallbackSpec(rawModel)
    }

    private val clientDisplayNames: Map<String, String> = mapOf(
        "claude" to "Claude",
        "codex" to "Codex",
        "opencode" to "OpenCode",
        "hermes" to "Hermes",
        "openclaw" to "OpenClaw",
        "cursor" to "Cursor",
        "antigravity" to "Antigravity",
        "gemini" to "Gemini",
        "cline" to "Cline",
        "amp" to "Amp",
        "droid" to "Droid",
        "kimi" to "Kimi",
        "qwen" to "Qwen",
        "grok" to "Grok",
        "copilot" to "Copilot",
        "pi" to "Pi",
        "omp" to "OMP",
        "senpi" to "Senpi",
        "goose" to "Goose",
        "zed" to "Zed",
        "kilo" to "Kilo",
        "commandcode" to "Command Code",
        "mimo" to "MiMo",
        "muse" to "Muse",
        "zcode" to "ZCode",
        "kiro" to "Kiro",
        "codebuddy" to "CodeBuddy",
        "workbuddy" to "WorkBuddy",
        "proma" to "Proma",
        "catpaw" to "CatPaw",
        "qoder" to "Qoder",
        "qodercn" to "Qoder CN",
        "reasonix" to "Reasonix",
        "dsh" to "DSH",
        "cherrystudio" to "Cherry Studio",
        "lmstudio" to "LM Studio",
        "unsloth" to "Unsloth",
        "devin" to "Devin",
        "fx" to "FX",
        "mcode" to "MCode",
        "mistral" to "Mistral",
        "prime-agent" to "Prime Agent",
        "jcode" to "JCode",
        "junie" to "Junie",
        "opencodereview" to "OpenCode Review",
        "openrouter" to "OpenRouter",
        "deepseek" to "DeepSeek",
        "xai" to "xAI",
        "meta" to "Meta",
        "moonshot" to "Moonshot",
        "zai" to "Z.ai",
        "zaiteam" to "Z.ai Team",
        "cohere" to "Cohere",
        "xiaomi" to "Xiaomi",
        "minimax" to "MiniMax",
        "doubao" to "Doubao",
        "hunyuan" to "Hunyuan",
        "longcat" to "LongCat",
        "baidu" to "Baidu",
        "volcengine" to "Volcengine",
        "ollama" to "Ollama",
        "trae" to "Trae",
        "alibaba" to "Alibaba",
        "stepfun" to "StepFun",
        "nvidia" to "NVIDIA",
        "thinkingmachines" to "Thinking Machines",
        "typesafe" to "Typesafe",
        "notion" to "Notion",
        "manus" to "Manus",
        "hark" to "Hark",
        "opendesign" to "OpenDesign",
        "thirdparty" to "Third Party",
        "factory" to "Factory",
        "newapi" to "New API",
        "sub2api" to "Sub2API",
        "zhanlu" to "Zhanlu",
        "recursive" to "Recursive",
        "subq" to "SubQ"
    )

    private val modelTokenDisplayNames: Map<String, String> = mapOf(
        "glm" to "GLM",
        "gpt" to "GPT",
        "ernie" to "ERNIE",
        "lfm" to "LFM",
        "xs" to "XS",
        "ibm" to "IBM",
        "ai21" to "AI21",
        "kat" to "KAT",
        "mai" to "MAI",
        "olmo" to "OLMo",
        "molmo" to "Molmo",
        "minicpm" to "MiniCPM",
        "openpangu" to "OpenPangu",
        "wizardlm" to "WizardLM",
        "vl" to "VL",
        "ocr" to "OCR",
        "tts" to "TTS",
        "asr" to "ASR",
        "ai" to "AI",
        "moe" to "MoE",
        "qwq" to "QwQ",
        "qvq" to "QvQ",
        "xl" to "XL",
        "xxl" to "XXL",
        "api" to "API",
        "cli" to "CLI",
        "swe" to "SWE",
        "xai" to "xAI",
        "ui" to "UI",
        "it" to "IT",
        "hd" to "HD",
        "fp8" to "FP8",
        "bf16" to "BF16",
        "nvidia" to "NVIDIA",
        "deepseek" to "DeepSeek",
        "minimax" to "MiniMax",
        "longcat" to "LongCat",
        "sensenova" to "SenseNova",
        "sensechat" to "SenseChat",
        "internlm" to "InternLM",
        "internvl" to "InternVL",
        "chatglm" to "ChatGLM",
        "mimo" to "MiMo",
        "neohorse" to "NeoHorse",
        "chatgpt" to "ChatGPT",
        "openai" to "OpenAI",
        "stepfun" to "StepFun",
        "codegeex" to "CodeGeeX",
        "openrouter" to "OpenRouter",
        "subq" to "SubQ",
        "zai" to "Z.ai"
    )

    private val fusedBrandPrefixes: List<Pair<String, String>> = listOf(
        "sensenova" to "SenseNova",
        "minicpm" to "MiniCPM",
        "baichuan" to "Baichuan",
        "deepseek" to "DeepSeek",
        "minimax" to "MiniMax",
        "longcat" to "LongCat",
        "chatglm" to "ChatGLM",
        "neohorse" to "NeoHorse",
        "gemini" to "Gemini",
        "claude" to "Claude",
        "ernie" to "ERNIE",
        "olmo" to "OLMo",
        "qwen" to "Qwen",
        "grok" to "Grok",
        "kimi" to "Kimi",
        "mimo" to "MiMo",
        "glm" to "GLM",
        "gpt" to "GPT",
        "lfm" to "LFM",
        "phi" to "Phi",
        "xs" to "XS",
        "hy" to "HY"
    )

    private val reOpenAiOSeries = Regex("^o[134]$")
    private val reDigitO = Regex("^\\d+o$")
    private val reParamSize = Regex("^(\\d+(?:\\.\\d+)?)([bkm])$")
    private val reVersionLetter = Regex("^([vrmkxnsa])(\\d+(?:\\.\\d+)?)$")
    private val reVersionLetterGlued = Regex("^([vrmkxnsa])(\\d+(?:\\.\\d+)?)([a-z][a-z0-9]*)$")

    fun formatClientName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        val key = canonicalKey(trimmed)
        clientDisplayNames[key]?.let { return it }
        if (hasMixedCase(trimmed)) return trimmed
        return formatDelimitedTokens(trimmed) { token -> formatModelToken(token) }
    }

    fun formatModelName(raw: String, aliasConfig: ModelAliasConfig? = null): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        if (trimmed.startsWith("<") && trimmed.endsWith(">")) return trimmed
        if (isPreservedRouteLabel(trimmed)) return trimmed
        // Respect custom merge group's explicit casing only when user intentionally included uppercase letters;
        // all-lowercase names (e.g. auto-filled from raw IDs like "minimax-m3.1-flash") still get Style A formatting.
        aliasConfig?.groups?.firstOrNull { it.displayName.trim().equals(trimmed, ignoreCase = true) }?.let { group ->
            val explicit = group.displayName.trim()
            if (explicit.isNotEmpty() && explicit.any { it in 'A'..'Z' }) return explicit
        }
        return formatDelimitedTokens(trimmed) { token -> formatModelToken(token) }
    }

    private fun hasMixedCase(text: String): Boolean =
        text.any { it in 'A'..'Z' } && text.any { it in 'a'..'z' }

    private fun formatDelimitedTokens(text: String, formatToken: (String) -> String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '-' || ch == '_' || ch == '/' || ch == ':' || ch == ' ') {
                out.append(ch)
                i++
            } else {
                val start = i
                while (i < text.length && text[i] !in charArrayOf('-', '_', '/', ':', ' ')) i++
                out.append(formatToken(text.substring(start, i)))
            }
        }
        return out.toString()
    }

    private fun formatModelToken(token: String): String {
        if (token.isEmpty()) return token
        if (hasMixedCase(token)) return token
        val lower = token.lowercase(Locale.ROOT)
        modelTokenDisplayNames[lower]?.let { return it }
        if (reOpenAiOSeries.matches(lower) || reDigitO.matches(lower)) return lower
        reParamSize.matchEntire(lower)?.let { m ->
            return m.groupValues[1] + m.groupValues[2].uppercase(Locale.ROOT)
        }
        reVersionLetter.matchEntire(lower)?.let { m ->
            return m.groupValues[1].uppercase(Locale.ROOT) + m.groupValues[2]
        }
        reVersionLetterGlued.matchEntire(lower)?.let { m ->
            return m.groupValues[1].uppercase(Locale.ROOT) + m.groupValues[2] + formatModelToken(m.groupValues[3])
        }
        for ((prefix, formatted) in fusedBrandPrefixes) {
            if (lower.length > prefix.length && lower.startsWith(prefix)) {
                val rest = lower.substring(prefix.length)
                if (rest[0].isDigit() || rest[0] == '.' || (rest[0] == 'v' && rest.length > 1 && rest[1].isDigit())) {
                    return formatted + formatModelToken(rest)
                }
            }
        }
        if (lower[0] in 'a'..'z') {
            return lower[0].uppercaseChar() + lower.substring(1)
        }
        return token
    }

    fun forProvider(rawProvider: String): BrandSpec {
        val key = canonicalKey(rawProvider)
        val entry = vendors[key]
        return entry?.toSpec(rawProvider) ?: fallbackSpec(rawProvider)
    }

    fun forOs(osName: String?, platform: String?): BrandSpec? {
        val combined = listOfNotNull(osName, platform).joinToString(" ").lowercase(Locale.ROOT)
        if (combined.isBlank()) return null
        return when {
            combined.contains("mac") || combined.contains("darwin") || combined.contains("osx") -> BrandSpec(
                id = "os_apple",
                iconKey = "os_apple",
                lightColor = 0xFF1F2937.toInt(),
                darkColor = 0xFFE5E7EB.toInt(),
                adaptiveInk = true,
                monogram = "M"
            )
            combined.contains("windows") || Regex("\\bwin(?:32|64|dows)?\\b").containsMatchIn(combined) -> BrandSpec(
                id = "os_windows",
                iconKey = "os_windows",
                lightColor = 0xFF0078D4.toInt(),
                darkColor = 0xFF4CC2FF.toInt(),
                adaptiveInk = false,
                monogram = "W"
            )
            combined.contains("linux") || combined.contains("ubuntu") || combined.contains("debian") ||
                combined.contains("arch") || combined.contains("fedora") -> BrandSpec(
                id = "os_linux",
                iconKey = "os_linux",
                lightColor = 0xFFD97706.toInt(),
                darkColor = 0xFFFBBF24.toInt(),
                adaptiveInk = false,
                monogram = "L"
            )
            else -> null
        }
    }

    fun modelVendorId(rawModel: String): String? {
        val name = rawModel.trim().lowercase(Locale.ROOT)
        if (name.isEmpty()) return null
        return when {
            reCursor.containsMatchIn(name) -> "cursor"
            reClaude.containsMatchIn(name) -> "claude"
            reOpenAi.containsMatchIn(name) -> "codex"
            reGemini.containsMatchIn(name) -> "gemini"
            reXai.containsMatchIn(name) -> "xai"
            reDeepSeek.containsMatchIn(name) -> "deepseek"
            reNvidia.containsMatchIn(name) -> "nvidia"
            reMeta.containsMatchIn(name) -> "meta"
            reMistral.containsMatchIn(name) -> "mistral"
            reQwen.containsMatchIn(name) -> "qwen"
            reKimi.containsMatchIn(name) -> "kimi"
            reZai.containsMatchIn(name) -> "zai"
            reCohere.containsMatchIn(name) -> "cohere"
            reXiaomi.containsMatchIn(name) -> "xiaomi"
            reMiniMax.containsMatchIn(name) -> "minimax"
            reDoubao.containsMatchIn(name) -> "doubao"
            reStepFun.containsMatchIn(name) -> "stepfun"
            reHunyuan.containsMatchIn(name) -> "hunyuan"
            reLongCat.containsMatchIn(name) -> "longcat"
            reBaidu.containsMatchIn(name) -> "baidu"
            reIFlytek.containsMatchIn(name) -> "iflytek"
            reSenseTime.containsMatchIn(name) -> "sensetime"
            reAntGroup.containsMatchIn(name) -> "antgroup"
            reShAiLab.containsMatchIn(name) -> "shailab"
            reInception.containsMatchIn(name) -> "inception"
            reLiquidAi.containsMatchIn(name) -> "liquidai"
            rePoolside.containsMatchIn(name) -> "poolside"
            reNexAgi.containsMatchIn(name) -> "nexagi"
            reTokenRhythm.containsMatchIn(name) -> "tokenrhythm"
            reOpenCsg.containsMatchIn(name) -> "opencsg"
            reAmazon.containsMatchIn(name) -> "amazon"
            reMicrosoft.containsMatchIn(name) -> "microsoft"
            rePerplexity.containsMatchIn(name) -> "perplexity"
            reIbm.containsMatchIn(name) -> "ibm"
            reAi21.containsMatchIn(name) -> "ai21"
            reAllenAi.containsMatchIn(name) -> "allenai"
            reNous.containsMatchIn(name) -> "nous"
            reKuaishou.containsMatchIn(name) -> "kuaishou"
            reYi.containsMatchIn(name) -> "yi"
            reBaichuan.containsMatchIn(name) -> "baichuan"
            reMiniCpm.containsMatchIn(name) -> "minicpm"
            rePangu.containsMatchIn(name) -> "pangu"
            reSkywork.containsMatchIn(name) -> "skywork"
            reDevin.containsMatchIn(name) -> "devin"
            reThinking.containsMatchIn(name) -> "thinkingmachines"
            reRecursive.containsMatchIn(name) -> "recursive"
            reSubq.containsMatchIn(name) -> "subq"
            reOpenCodeStealth.containsMatchIn(name) -> "opencode"
            else -> null
        }
    }

    private fun canonicalKey(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.ROOT)
        if (cleaned in clientAliases) return clientAliases.getValue(cleaned)
        if (cleaned in vendors) return cleaned
        val compact = cleaned.replace(" ", "").replace("_", "").replace("-", "")
        return clientAliases[compact] ?: vendors.keys.firstOrNull {
            it.replace("-", "") == compact
        } ?: cleaned
    }

    private fun VendorEntry.toSpec(rawLabel: String) = BrandSpec(
        id = id,
        iconKey = iconKey,
        lightColor = lightColor,
        darkColor = darkColor,
        adaptiveInk = adaptiveInk,
        monogram = monogramOf(rawLabel)
    )

    private fun fallbackSpec(raw: String): BrandSpec {
        val key = raw.trim().lowercase(Locale.ROOT)
        var hash = 0
        for (ch in key) hash = hash * 31 + ch.code
        val (light, dark) = fallbackColors[abs(hash) % fallbackColors.size]
        return BrandSpec(
            id = key.ifEmpty { "unknown" },
            iconKey = null,
            lightColor = light,
            darkColor = dark,
            adaptiveInk = false,
            monogram = monogramOf(raw)
        )
    }

    private fun monogramOf(raw: String): String {
        val segment = raw.trim().substringAfterLast('/')
        val ch = segment.firstOrNull { it.isLetterOrDigit() }
            ?: raw.trim().firstOrNull { it.isLetterOrDigit() }
            ?: '?'
        return ch.uppercaseChar().toString()
    }
}
