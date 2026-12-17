package dev.tokenmonitor.widget

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal const val DEFAULT_PRICING_URL = "https://models.dev/api.json"
internal const val PRICING_TTL_MS = 24L * 60L * 60L * 1000L

internal data class ModelPrice(
    val inputPerMillion: Double,
    val outputPerMillion: Double,
    val cacheReadPerMillion: Double? = null,
    val cacheWritePerMillion: Double? = null,
    val sourceProvider: String? = null
) {
    fun estimateCostUsd(breakdown: TokenBreakdown): Double? {
        val inp = breakdown.inputTokens
        val out = breakdown.outputTokens
        val read = breakdown.cacheReadTokens
        val write = breakdown.cacheWriteTokens
        if (inp <= 0L && out <= 0L && read <= 0L && write <= 0L) return null
        val readRate = cacheReadPerMillion ?: inputPerMillion
        val writeRate = cacheWritePerMillion ?: inputPerMillion
        val cost = (
            inp.toDouble() * inputPerMillion +
                out.toDouble() * outputPerMillion +
                read.toDouble() * readRate +
                write.toDouble() * writeRate
            ) / 1_000_000.0
        return cost.takeIf { it.isFinite() && it >= 0.0 }
    }

    fun estimateCostForTokens(tokens: Long, breakdown: TokenBreakdown? = null): Double? {
        if (tokens <= 0L) return null
        if (breakdown != null && breakdown.totalTokens > 0L) {
            val fullBreakdownCost = estimateCostUsd(breakdown)
            if (fullBreakdownCost != null) {
                val scale = (tokens.toDouble() / breakdown.totalTokens.toDouble()).coerceIn(0.0, 1.0)
                return (fullBreakdownCost * scale).takeIf { it.isFinite() && it >= 0.0 }
            }
        }
        // Fallback when Hub only reports total tokens without 4-part split: estimate at official input rate
        return ((tokens.toDouble() * inputPerMillion) / 1_000_000.0).takeIf { it.isFinite() && it >= 0.0 }
    }
}

internal data class ModelPricingCatalog(
    val prices: Map<String, ModelPrice>,
    val updatedAtMillis: Long = 0L
) {
    val size: Int get() = prices.size

    fun lookup(canonicalName: String, rawName: String? = null): ModelPrice? {
        for (key in buildPricingLookupKeys(canonicalName, rawName)) {
            prices[key]?.let { return it }
        }
        return null
    }

    fun encodeCompact(): String {
        val mapObj = JSONObject()
        for ((k, p) in prices) {
            val arr = JSONArray()
                .put(p.inputPerMillion)
                .put(p.outputPerMillion)
                .put(p.cacheReadPerMillion ?: JSONObject.NULL)
                .put(p.cacheWritePerMillion ?: JSONObject.NULL)
                .put(p.sourceProvider ?: JSONObject.NULL)
            mapObj.put(k, arr)
        }
        return JSONObject()
            .put("v", COMPACT_VERSION)
            .put("u", updatedAtMillis)
            .put("p", mapObj)
            .toString()
    }

    companion object {
        private const val COMPACT_VERSION = 1

        private val VENDOR_NATIVE_PROVIDERS: Map<String, Set<String>> = mapOf(
            "claude" to setOf("anthropic"),
            "openai" to setOf("openai"),
            "gemini" to setOf("google"),
            "deepseek" to setOf("deepseek"),
            "zai" to setOf("zai", "zhipuai"),
            "minimax" to setOf("minimax", "minimax-cn"),
            "moonshot" to setOf("moonshotai", "moonshotai-cn"),
            "qwen" to setOf("alibaba", "alibaba-cn"),
            "stepfun" to setOf("stepfun", "stepfun-ai"),
            "xai" to setOf("xai"),
            "mistral" to setOf("mistral"),
            "cohere" to setOf("cohere"),
            "hunyuan" to setOf("tencent-token-plan", "tencent-token-plan-intl", "tencent-tokenhub", "tencent"),
            "longcat" to setOf("longcat"),
            "xiaomi" to setOf("xiaomi"),
            "doubao" to setOf("volcengine"),
            "subq" to setOf("subq", "subquadratic")
        )

        private val TRUSTED_AGGREGATORS = setOf(
            "openrouter",
            "alibaba",
            "alibaba-cn",
            "tencent-token-plan",
            "tencent-token-plan-intl",
            "tencent-tokenhub",
            "fireworks-ai",
            "siliconflow"
        )

        val EMPTY = ModelPricingCatalog(emptyMap(), 0L)

        // Curated offline snapshot of common domestic & flagship models (USD / 1M tokens, verified against models.dev 2026-12-14)
        val BUILTIN: ModelPricingCatalog by lazy {
            val entries = linkedMapOf(
                "hy4flash" to ModelPrice(0.074858, 0.299433, 0.002994, null, "tencent-token-plan"),
                "hy4" to ModelPrice(0.834, 2.501, 0.042, null, "huggingface"),
                "glm5.4" to ModelPrice(1.19773, 4.192057, 0.299433, null, "tencent-token-plan"),
                "glm5.3" to ModelPrice(1.201047, 4.203664, 0.300262, null, "tencent-token-plan"),
                "glm5.3flash" to ModelPrice(0.120105, 0.420366, 0.03453, null, "tencent-token-plan"),
                "glm5.2" to ModelPrice(1.4, 4.4, 0.26, 0.0, "zai"),
                "glm5.1" to ModelPrice(1.4, 4.4, 0.26, 0.0, "zai"),
                "glm5" to ModelPrice(1.0, 3.2, 0.2, 0.0, "zai"),
                "minimaxm4" to ModelPrice(0.8, 3.1, 0.05, null, "minimax"),
                "minimaxm3.1flash" to ModelPrice(0.15, 0.6, 0.015, null, "minimax"),
                "minimaxm3" to ModelPrice(0.3, 1.2, 0.06, null, "openrouter"),
                "minimaxm2.7" to ModelPrice(0.3, 1.2, 0.03, 0.375, "minimax"),
                "minimaxm2.5" to ModelPrice(0.3, 1.2, 0.03, 0.375, "minimax"),
                "kimik3.1pro" to ModelPrice(2.0, 10.0, 0.2, 2.0, "moonshotai"),
                "kimik3" to ModelPrice(3.0, 15.0, 0.3, 3.0, "moonshotai"),
                "kimik2.8preview" to ModelPrice(1.0, 4.0, 0.16, null, "moonshotai"),
                "deepseekv4pro" to ModelPrice(0.66, 1.98, 0.022, null, "deepseek"),
                "deepseekv4.1flash" to ModelPrice(0.15, 0.6, 0.003, null, "deepseek"),
                "deepseekv4flash" to ModelPrice(0.15, 0.6, 0.003, null, "deepseek"),
                "deepseekflash" to ModelPrice(0.15, 0.6, 0.003, null, "deepseek"),
                "qwen4max" to ModelPrice(1.497163, 4.491489, 0.074858, 1.871454, "alibaba-cn"),
                "qwen3.8max" to ModelPrice(2.0, 6.0, 0.25, 2.5, "alibaba"),
                "qwen3.8flash" to ModelPrice(0.15, 0.5, 0.03, null, "alibaba"),
                "step5" to ModelPrice(1.0, 2.7, 0.1, null, "stepfun"),
                "gemini4hydrogen" to ModelPrice(1.5, 7.5, 0.075, null, "google"),
                "gemini4neon" to ModelPrice(3.0, 15.0, 0.15, null, "google"),
                "gemini4argon" to ModelPrice(4.0, 20.0, 0.2, null, "google"),
                "claudeopus5.5" to ModelPrice(4.0, 20.0, 0.2, 5.0, "anthropic"),
                "claudeopus5" to ModelPrice(5.0, 25.0, 0.5, 6.25, "anthropic"),
                "claudesonnet5.5" to ModelPrice(2.0, 10.0, 0.1, 2.5, "anthropic"),
                "gpt6.2sol" to ModelPrice(2.0, 10.0, 0.1, 2.5, "openai"),
                "gpt6.3astra" to ModelPrice(8.0, 40.0, 0.4, 10.0, "openai"),
                "subqsavant1.4" to ModelPrice(0.10, 0.50, 0.01, null, "subq")
            )
            ModelPricingCatalog(entries, 0L)
        }

        private fun providerPriority(providerId: String, modelId: String): Int {
            val provLower = providerId.lowercase(Locale.ROOT)
            val vendor = BrandCatalog.modelVendorId(modelId)
            val nativeSet = vendor?.let { VENDOR_NATIVE_PROVIDERS[it] }
            if (nativeSet != null && provLower in nativeSet) return 0
            if (provLower in TRUSTED_AGGREGATORS) return 1
            return 2
        }

        fun parseModelsDev(rawJson: String, timestampMillis: Long = System.currentTimeMillis()): ModelPricingCatalog {
            val root = JSONObject(rawJson)
            data class Scored(val rank: Int, val price: ModelPrice)
            val best = LinkedHashMap<String, Scored>()
            val provKeys = root.keys()
            while (provKeys.hasNext()) {
                val provId = provKeys.next()?.trim().orEmpty()
                if (provId.isEmpty()) continue
                val provObj = root.optJSONObject(provId) ?: continue
                val modelsObj = provObj.optJSONObject("models") ?: continue
                val modelKeys = modelsObj.keys()
                while (modelKeys.hasNext()) {
                    val modelId = modelKeys.next()?.trim().orEmpty()
                    if (modelId.isEmpty()) continue
                    val modelObj = modelsObj.optJSONObject(modelId) ?: continue
                    val costObj = modelObj.optJSONObject("cost") ?: continue
                    val inp = costObj.amount("input") ?: continue
                    val out = costObj.amount("output") ?: continue
                    if (inp <= 0.0 && out <= 0.0) continue
                    val cacheRead = costObj.amount("cache_read")
                    val cacheWrite = costObj.amount("cache_write")
                    val key = normalizePricingKey(modelId)
                    if (key.isEmpty()) continue
                    val rank = providerPriority(provId, modelId)
                    val candidate = ModelPrice(
                        inputPerMillion = inp,
                        outputPerMillion = out,
                        cacheReadPerMillion = cacheRead,
                        cacheWritePerMillion = cacheWrite,
                        sourceProvider = provId
                    )
                    val cur = best[key]
                    if (cur == null || rank < cur.rank) {
                        best[key] = Scored(rank, candidate)
                    }
                    // Also index Claude hyphenated version as dotted key (e.g. claude-opus-5-5 -> claudeopus5.5)
                    val claudeAlt = claudeDottedAltKey(modelId)
                    if (claudeAlt != null && claudeAlt != key) {
                        val curAlt = best[claudeAlt]
                        if (curAlt == null || rank < curAlt.rank) {
                            best[claudeAlt] = Scored(rank, candidate)
                        }
                    }
                }
            }
            require(best.isNotEmpty()) { "No valid model prices found in catalog" }
            val result = LinkedHashMap<String, ModelPrice>(best.size)
            for ((k, scored) in best) result[k] = scored.price
            return ModelPricingCatalog(result, timestampMillis)
        }

        fun parseCompact(text: String): ModelPricingCatalog {
            val root = JSONObject(text)
            val v = root.optInt("v", 0)
            require(v == COMPACT_VERSION) { "Unsupported compact pricing cache version: $v" }
            val updatedAt = root.optLong("u", 0L)
            val mapObj = root.optJSONObject("p") ?: throw IllegalArgumentException("Missing prices map")
            val out = LinkedHashMap<String, ModelPrice>()
            val keys = mapObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()?.trim().orEmpty()
                if (k.isEmpty()) continue
                val arr = mapObj.optJSONArray(k) ?: continue
                if (arr.length() < 2) continue
                val inp = arr.optDouble(0, Double.NaN).takeIf { it.isFinite() && it >= 0.0 } ?: continue
                val outP = arr.optDouble(1, Double.NaN).takeIf { it.isFinite() && it >= 0.0 } ?: continue
                val cr = if (arr.length() > 2 && !arr.isNull(2)) {
                    arr.optDouble(2, Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
                } else null
                val cw = if (arr.length() > 3 && !arr.isNull(3)) {
                    arr.optDouble(3, Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
                } else null
                val prov = if (arr.length() > 4 && !arr.isNull(4)) {
                    arr.optString(4)?.takeIf { it.isNotBlank() }
                } else null
                out[k] = ModelPrice(inp, outP, cr, cw, prov)
            }
            return ModelPricingCatalog(out, updatedAt)
        }
    }
}

private val CLAUDE_HYPHEN_VER_RE = Regex("""^(claude[-_](?:opus|sonnet|haiku|fable)[-_]\d+)[-_](\d{1,2})$""", RegexOption.IGNORE_CASE)

private fun claudeDottedAltKey(rawModel: String): String? {
    val stripped = stripModelProviderPrefix(rawModel.trim())
    val match = CLAUDE_HYPHEN_VER_RE.matchEntire(stripped) ?: return null
    return normalizePricingKey("${match.groupValues[1]}.${match.groupValues[2]}")
}

internal fun normalizePricingKey(raw: String): String {
    var cur = raw.trim()
    if (cur.isEmpty()) return ""
    cur = stripModelProviderPrefix(cur)
    val colon = cur.indexOf(':')
    if (colon > 0) cur = cur.substring(0, colon).trim()
    return normalizeModelKey(cur)
}

private val INLINE_LATEST_RE = Regex("""[-_](?:latest|preview|exp|experimental|beta|alpha|free|trial)(?=[-_])""", RegexOption.IGNORE_CASE)

internal fun buildPricingLookupKeys(canonicalName: String, rawName: String? = null): List<String> {
    val out = LinkedHashSet<String>()
    fun addVariants(name: String?) {
        val clean = name?.trim().orEmpty()
        if (clean.isEmpty()) return
        val direct = normalizePricingKey(clean)
        if (direct.isNotEmpty()) out.add(direct)
        claudeDottedAltKey(clean)?.let { out.add(it) }
        val stripped = ModelAliasConfig.DEFAULT.resolve(clean).strippedName
        val strippedKey = normalizePricingKey(stripped)
        if (strippedKey.isNotEmpty()) out.add(strippedKey)
        claudeDottedAltKey(stripped)?.let { out.add(it) }
        val noInlineLatest = INLINE_LATEST_RE.replace(stripped, "")
        if (noInlineLatest != stripped) {
            val inlineKey = normalizePricingKey(noInlineLatest)
            if (inlineKey.isNotEmpty()) out.add(inlineKey)
        }
        // Also try without dot for Claude models (e.g. claude-opus-5.5 -> claude-opus-5-5 -> claudeopus55)
        if (direct.startsWith("claude") && direct.contains('.')) {
            out.add(direct.replace(".", ""))
        }
    }
    addVariants(canonicalName)
    addVariants(rawName)
    return out.toList()
}

internal data class ModelPricingRuntime(
    val enabled: Boolean = true,
    val catalog: ModelPricingCatalog = ModelPricingCatalog.BUILTIN,
    val customPrices: Map<String, ModelPrice> = emptyMap()
) {
    val isActive: Boolean
        get() = enabled && (customPrices.isNotEmpty() || catalog.size > 0 || ModelPricingCatalog.BUILTIN.size > 0)

    fun lookup(canonicalName: String, rawName: String? = null): ModelPrice? {
        if (!enabled) return null
        val keys = buildPricingLookupKeys(canonicalName, rawName)
        if (customPrices.isNotEmpty()) {
            for (k in keys) {
                customPrices[k]?.let { return it }
            }
            for ((rawKey, price) in customPrices) {
                val nk = normalizePricingKey(rawKey)
                if (nk.isNotEmpty() && nk in keys) return price
            }
        }
        catalog.lookup(canonicalName, rawName)?.let { return it }
        return ModelPricingCatalog.BUILTIN.lookup(canonicalName, rawName)
    }

    fun estimateForBreakdown(
        canonicalName: String,
        rawName: String?,
        breakdown: TokenBreakdown?
    ): Double? {
        if (!enabled || breakdown == null) return null
        val price = lookup(canonicalName, rawName) ?: return null
        return price.estimateCostUsd(breakdown)
    }

    fun estimateForUsage(
        canonicalName: String,
        rawName: String?,
        tokens: Long?,
        breakdown: TokenBreakdown?
    ): Double? {
        if (!enabled) return null
        val t = tokens ?: breakdown?.totalTokens ?: return null
        if (t <= 0L) return null
        val price = lookup(canonicalName, rawName) ?: return null
        return price.estimateCostForTokens(t, breakdown)
    }

    companion object {
        val DISABLED = ModelPricingRuntime(enabled = false, catalog = ModelPricingCatalog.EMPTY, customPrices = emptyMap())

        fun encodeCustomPrices(map: Map<String, ModelPrice>): String {
            val out = JSONObject()
            for ((name, p) in map) {
                val key = name.trim()
                if (key.isEmpty()) continue
                val obj = JSONObject()
                    .put("i", p.inputPerMillion)
                    .put("o", p.outputPerMillion)
                if (p.cacheReadPerMillion != null) obj.put("cr", p.cacheReadPerMillion)
                if (p.cacheWritePerMillion != null) obj.put("cw", p.cacheWritePerMillion)
                out.put(key, obj)
            }
            return out.toString()
        }

        fun parseCustomPrices(raw: String?): Map<String, ModelPrice> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                val out = LinkedHashMap<String, ModelPrice>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()?.trim().orEmpty()
                    if (k.isEmpty()) continue
                    val item = obj.optJSONObject(k) ?: continue
                    val inp = item.amount("i") ?: continue
                    val outP = item.amount("o") ?: continue
                    val cr = item.amount("cr")
                    val cw = item.amount("cw")
                    out[k] = ModelPrice(inp, outP, cr, cw, sourceProvider = "自定义")
                }
                out
            }.getOrDefault(emptyMap())
        }
    }
}
