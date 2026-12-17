package dev.tokenmonitor.widget

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

internal const val DEFAULT_ROUTE_MAP_URL =
    "https://raw.githubusercontent.com/Alzeros/qoder-model-map/main/model-map.json"
internal const val DEFAULT_ROUTE_MAP_STALE_DAYS = 14
internal const val ROUTE_MAP_TTL_MS = 6L * 60L * 60L * 1000L
internal const val ROUTE_MAP_SNOOZE_MS = 7L * 24L * 60L * 60L * 1000L

internal data class ModelRoutePeriod(
    val from: LocalDate,
    val model: String,
    val vendor: String? = null
)

internal data class ModelRouteSource(
    val id: String,
    val displayName: String,
    val prefixes: List<String>,
    val codes: Map<String, List<ModelRoutePeriod>>
)

internal data class ModelRouteMatch(
    val sourceId: String,
    val sourceDisplayName: String,
    val rawName: String,
    val code: String,
    val resolvedModel: String?,
    val resolvedVendor: String?,
    val effectiveFrom: LocalDate?,
    val pendingStrictConfirm: Boolean = false
) {
    val isMapped: Boolean get() = resolvedModel != null

    fun displayLabel(): String = when {
        resolvedModel != null -> resolvedModel
        pendingStrictConfirm -> "$sourceDisplayName · $code（待确认）"
        else -> "$sourceDisplayName · $code（未映射）"
    }

    fun provenanceLabel(): String = when {
        effectiveFrom != null -> "$rawName · 路由 ${effectiveFrom.toString().takeLast(5)} 起"
        else -> rawName
    }
}

internal data class ModelRouteCatalog(
    val schema: Int,
    val verifiedThrough: LocalDate?,
    val sources: List<ModelRouteSource>
) {
    val totalCodeCount: Int
        get() = sources.sumOf { it.codes.size }

    val totalPeriodCount: Int
        get() = sources.sumOf { src -> src.codes.values.sumOf { it.size } }

    fun daysSinceVerified(today: LocalDate = LocalDate.now()): Long? =
        verifiedThrough?.let { ChronoUnit.DAYS.between(it, today) }

    fun isStale(staleThresholdDays: Int, today: LocalDate = LocalDate.now()): Boolean {
        if (staleThresholdDays <= 0) return false
        val days = daysSinceVerified(today) ?: return false
        return days >= staleThresholdDays.toLong()
    }

    fun matchesRoutedModel(rawModelName: String): Boolean {
        val hit = findSourceAndCode(rawModelName) ?: return false
        return hit.matchedCodeKey != null || isLikelyOpaqueRouteCode(hit.code.lowercase(Locale.ROOT))
    }

    fun resolve(
        rawModelName: String,
        date: LocalDate,
        strictMode: Boolean = false
    ): ModelRouteMatch? {
        val hit = findSourceAndCode(rawModelName) ?: return null
        val (source, code, matchedCodeKey) = hit
        val periods = matchedCodeKey?.let { source.codes[it] }
        if (periods.isNullOrEmpty()) {
            val codeKey = code.lowercase(Locale.ROOT)
            if (!isLikelyOpaqueRouteCode(codeKey)) return null
            return ModelRouteMatch(
                sourceId = source.id,
                sourceDisplayName = source.displayName,
                rawName = rawModelName.trim(),
                code = code,
                resolvedModel = null,
                resolvedVendor = null,
                effectiveFrom = null,
                pendingStrictConfirm = false
            )
        }
        if (strictMode && verifiedThrough != null && date.isAfter(verifiedThrough)) {
            return ModelRouteMatch(
                sourceId = source.id,
                sourceDisplayName = source.displayName,
                rawName = rawModelName.trim(),
                code = code,
                resolvedModel = null,
                resolvedVendor = null,
                effectiveFrom = null,
                pendingStrictConfirm = true
            )
        }
        val active = periods.lastOrNull { !it.from.isAfter(date) }
        return if (active == null) {
            ModelRouteMatch(
                sourceId = source.id,
                sourceDisplayName = source.displayName,
                rawName = rawModelName.trim(),
                code = code,
                resolvedModel = null,
                resolvedVendor = null,
                effectiveFrom = null,
                pendingStrictConfirm = false
            )
        } else {
            ModelRouteMatch(
                sourceId = source.id,
                sourceDisplayName = source.displayName,
                rawName = rawModelName.trim(),
                code = code,
                resolvedModel = active.model,
                resolvedVendor = active.vendor,
                effectiveFrom = active.from,
                pendingStrictConfirm = false
            )
        }
    }

    fun resolveForMonthFallback(
        rawModelName: String,
        month: YearMonth,
        strictMode: Boolean = false,
        today: LocalDate = LocalDate.now()
    ): ModelRouteMatch? {
        val monthEnd = month.atEndOfMonth()
        val refDate = if (monthEnd.isAfter(today)) today else monthEnd
        return resolve(rawModelName, refDate, strictMode)
    }

    private data class SourceCodeHit(
        val source: ModelRouteSource,
        val code: String,
        val matchedCodeKey: String?
    )

    private fun matchKnownCodeKey(source: ModelRouteSource, code: String): String? {
        val clean = code.trim()
        if (clean.isEmpty()) return null
        val exact = clean.lowercase(Locale.ROOT)
        if (exact in source.codes) return exact
        // Strip colon tags (:free) and runtime variant modifiers (-high/-thinking/-fast/-tiered) without stripping _latest
        var cur = clean
        val colon = cur.indexOf(':')
        if (colon > 0) cur = cur.substring(0, colon).trim()
        for (i in 0 until 4) {
            val next = stripModelVariantSuffix(cur)
            if (next == cur) break
            cur = next
        }
        val stripped = cur.lowercase(Locale.ROOT)
        return if (stripped in source.codes) stripped else null
    }

    private fun findSourceAndCode(rawModelName: String): SourceCodeHit? {
        val trimmed = rawModelName.trim()
        if (trimmed.isEmpty() || sources.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.ROOT)

        // 1. Explicit source prefix match (e.g. "qoder-cn/mmodel_latest", "qoder/qfmodel")
        for (source in sources) {
            for (prefix in source.prefixes) {
                if (lower.startsWith(prefix)) {
                    val code = trimmed.substring(prefix.length).trim()
                    if (code.isNotEmpty()) {
                        return SourceCodeHit(source, code, matchKnownCodeKey(source, code))
                    }
                }
            }
        }

        // 2. Prefix-agnostic fallback for explicit non-generic route codes (e.g. bare "qfmodel" or "qodercn/qfmodel")
        val bare = stripModelProviderPrefix(trimmed)
        if (bare.isNotEmpty()) {
            val bareLower = bare.lowercase(Locale.ROOT)
            if (bareLower !in ROUTE_TIER_CODES) {
                for (source in sources) {
                    val matchedKey = matchKnownCodeKey(source, bare)
                    if (matchedKey != null && matchedKey !in ROUTE_TIER_CODES) {
                        return SourceCodeHit(source, bare, matchedKey)
                    }
                }
            }
        }
        return null
    }

    companion object {
        private val OPAQUE_ROUTE_CODE_RE = Regex("""^[a-z]{1,3}model(?:[_-][a-z0-9]+)*$""")
        private val ROUTE_TIER_CODES = setOf("auto", "default", "ultimate", "fast", "efficient", "performance", "lite")
        private val GITHUB_RAW_RE = Regex(
            """^https://raw\.githubusercontent\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.+)$""",
            RegexOption.IGNORE_CASE
        )

        val EMPTY = ModelRouteCatalog(schema = 1, verifiedThrough = null, sources = emptyList())

        val BUILTIN_JSON = """
{
  "schema": 1,
  "verifiedThrough": "2026-12-04",
  "sources": {
    "qoder": {
      "displayName": "Qoder",
      "prefixes": ["qoder-cn/", "qoder/"],
      "codes": {
        "dmodel": [
          { "from": "2026-08-13", "model": "DeepSeek-V4-Pro", "vendor": "deepseek" }
        ],
        "dfmodel": [
          { "from": "2026-07-31", "model": "DeepSeek-Flash", "vendor": "deepseek" }
        ],
        "qmodel_latest": [
          { "from": "2026-06-23", "model": "Qwen3.7-Max", "vendor": "qwen" },
          { "from": "2026-08-03", "model": "Qwen3.8-Max", "vendor": "qwen" },
          { "from": "2026-11-11", "model": "Qwen4-Max", "vendor": "qwen" }
        ],
        "qmodel_38max": [
          { "from": "2026-08-03", "model": "Qwen3.8-Max", "vendor": "qwen" }
        ],
        "qfmodel": [
          { "from": "2026-08-26", "model": "Qwen3.8-Flash", "vendor": "qwen" }
        ],
        "kmodel_latest": [
          { "from": "2026-07-16", "model": "Kimi-K3", "vendor": "moonshot" },
          { "from": "2026-10-23", "model": "Kimi-K3.1-Pro", "vendor": "moonshot" }
        ],
        "kmodel": [
          { "from": "2026-02-09", "model": "Kimi-K2.5", "vendor": "moonshot" },
          { "from": "2026-06-16", "model": "Kimi-K2.7-Code", "vendor": "moonshot" },
          { "from": "2026-09-11", "model": "Kimi-K2.8-Preview", "vendor": "moonshot" }
        ],
        "gmodel_latest": [
          { "from": "2026-08-14", "model": "GLM-5.3", "vendor": "zai" },
          { "from": "2026-11-23", "model": "GLM-5.4", "vendor": "zai" }
        ],
        "gmodel": [
          { "from": "2026-02-12", "model": "GLM-5", "vendor": "zai" },
          { "from": "2026-06-23", "model": "GLM-5.2", "vendor": "zai" },
          { "from": "2026-08-14", "model": "GLM-5.3", "vendor": "zai" }
        ],
        "gfmodel": [
          { "from": "2026-08-26", "model": "GLM-5.3-Flash", "vendor": "zai" }
        ],
        "mmodel_latest": [
          { "from": "2026-06-01", "model": "MiniMax-M3", "vendor": "minimax" },
          { "from": "2026-10-20", "model": "MiniMax-M3.1-Flash", "vendor": "minimax" },
          { "from": "2026-12-03", "model": "MiniMax-M4", "vendor": "minimax" }
        ],
        "mmodel": [
          { "from": "2026-02-12", "model": "MiniMax-M2.5", "vendor": "minimax" },
          { "from": "2026-03-18", "model": "MiniMax-M2.7", "vendor": "minimax" },
          { "from": "2026-06-01", "model": "MiniMax-M3", "vendor": "minimax" },
          { "from": "2026-10-20", "model": "MiniMax-M3.1-Flash", "vendor": "minimax" }
        ],
        "jmodel": [
          { "from": "2026-12-01", "model": "Step-5", "vendor": "stepfun" }
        ]
      }
    }
  }
}
        """.trimIndent()

        val BUILTIN: ModelRouteCatalog by lazy { parse(BUILTIN_JSON) }

        fun isLikelyOpaqueRouteCode(codeLower: String): Boolean {
            val clean = codeLower.trim().lowercase(Locale.ROOT)
            if (clean.isEmpty()) return false
            if (OPAQUE_ROUTE_CODE_RE.matches(clean)) return true
            if (clean in ROUTE_TIER_CODES) return true
            return false
        }

        fun deriveJsDelivrMirror(rawUrl: String): String? {
            val match = GITHUB_RAW_RE.matchEntire(rawUrl.trim()) ?: return null
            val owner = match.groupValues[1]
            val repo = match.groupValues[2]
            val branch = match.groupValues[3]
            val path = match.groupValues[4]
            return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
        }

        fun candidateUrls(primaryUrl: String): List<Pair<String, String>> {
            val clean = primaryUrl.trim()
            if (clean.isEmpty()) return emptyList()
            val mirror = deriveJsDelivrMirror(clean)
            return if (mirror != null) {
                listOf(
                    clean to "GitHub Raw",
                    mirror to "jsDelivr 镜像"
                )
            } else {
                listOf(clean to "自定义地址")
            }
        }

        fun parse(text: String): ModelRouteCatalog {
            val root = JSONObject(text)
            val schema = root.optInt("schema", -1)
            require(schema == 1) { "Unsupported route map schema: $schema" }
            val verifiedThrough = root.label("verifiedThrough")?.let {
                runCatching { LocalDate.parse(it.trim()) }.getOrNull()
            }
            val sourcesObj = root.optJSONObject("sources")
                ?: throw IllegalArgumentException("Missing sources object")
            val sources = mutableListOf<ModelRouteSource>()
            val sourceKeys = sourcesObj.keys()
            while (sourceKeys.hasNext()) {
                val id = sourceKeys.next()?.trim().orEmpty()
                if (id.isEmpty()) continue
                val srcObj = sourcesObj.optJSONObject(id) ?: continue
                val displayName = srcObj.label("displayName") ?: id
                val prefixArr = srcObj.optJSONArray("prefixes")
                val prefixes = buildList {
                    if (prefixArr != null) {
                        for (i in 0 until prefixArr.length()) {
                            val p = prefixArr.optString(i)?.trim()?.lowercase(Locale.ROOT).orEmpty()
                            if (p.isNotEmpty()) add(p)
                        }
                    }
                }.distinct().sortedByDescending { it.length }
                if (prefixes.isEmpty()) continue

                val codesObj = srcObj.optJSONObject("codes")
                val codes = LinkedHashMap<String, List<ModelRoutePeriod>>()
                if (codesObj != null) {
                    val codeKeys = codesObj.keys()
                    while (codeKeys.hasNext()) {
                        val codeKey = codeKeys.next()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                        if (codeKey.isEmpty()) continue
                        val arr = codesObj.optJSONArray(codeKey) ?: continue
                        val periods = mutableListOf<ModelRoutePeriod>()
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val from = item.label("from")?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
                                ?: continue
                            val model = item.label("model")?.trim().orEmpty()
                            if (model.isEmpty()) continue
                            val vendor = item.label("vendor")?.trim()?.takeIf { it.isNotEmpty() }
                            periods.add(ModelRoutePeriod(from = from, model = model, vendor = vendor))
                        }
                        if (periods.isNotEmpty()) {
                            codes[codeKey] = periods.sortedBy { it.from }
                        }
                    }
                }
                sources.add(
                    ModelRouteSource(
                        id = id,
                        displayName = displayName,
                        prefixes = prefixes,
                        codes = codes
                    )
                )
            }
            require(sources.isNotEmpty()) { "Route map contains no valid sources" }
            return ModelRouteCatalog(schema = schema, verifiedThrough = verifiedThrough, sources = sources)
        }
    }
}

internal data class ModelRouteRuntime(
    val enabled: Boolean = true,
    val strictMode: Boolean = false,
    val catalog: ModelRouteCatalog = ModelRouteCatalog.BUILTIN
) {
    val isActive: Boolean
        get() = enabled && catalog.sources.isNotEmpty()

    fun resolve(
        rawModelName: String,
        date: LocalDate,
        modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED
    ): ModelRouteMatch? {
        if (!isActive) return null
        if (modelAliases.hasExplicitGroupForRaw(rawModelName)) return null
        return catalog.resolve(rawModelName, date, strictMode)
    }

    fun resolveForMonthFallback(
        rawModelName: String,
        month: YearMonth,
        modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
        today: LocalDate = LocalDate.now()
    ): ModelRouteMatch? {
        if (!isActive) return null
        if (modelAliases.hasExplicitGroupForRaw(rawModelName)) return null
        return catalog.resolveForMonthFallback(rawModelName, month, strictMode, today)
    }

    companion object {
        val DISABLED = ModelRouteRuntime(enabled = false, strictMode = false, catalog = ModelRouteCatalog.EMPTY)
    }
}

internal fun hasAnyRoutedModel(
    data: Dashboard?,
    history: History?,
    catalog: ModelRouteCatalog,
    today: LocalDate = LocalDate.now()
): Boolean {
    if (catalog.sources.isEmpty()) return false
    for (key in listOf("today", "month", "allTime")) {
        val p = data?.period(key) ?: continue
        val totals = p.optJSONObject("models")
        if (totals != null) {
            val keys = totals.keys()
            while (keys.hasNext()) {
                if (catalog.matchesRoutedModel(keys.next())) return true
            }
        }
    }
    history?.allDays()?.forEach { day ->
        if (day.perModel.keys.any { catalog.matchesRoutedModel(it) }) return true
    }
    return false
}
