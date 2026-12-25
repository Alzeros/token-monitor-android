package dev.tokenmonitor.widget

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

internal data class ModelMergeGroup(
    val id: String,
    val displayName: String,
    val aliases: List<String>
) {
    fun normalizedAliases(): List<String> =
        (listOf(displayName) + aliases).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

internal data class ModelAliasConfig(
    val stripProviderPrefix: Boolean = true,
    val stripDateSuffix: Boolean = true,
    val stripVariantSuffix: Boolean = true,
    val normalizeCaseAndSeparators: Boolean = true,
    val groupOpaqueIds: Boolean = true,
    val groups: List<ModelMergeGroup> = emptyList(),
    val vendorOverrides: Map<String, String> = emptyMap()
) {
    val isEnabled: Boolean
        get() = stripProviderPrefix || stripDateSuffix || stripVariantSuffix || normalizeCaseAndSeparators || groupOpaqueIds || groups.isNotEmpty()

    val enabledAutoRuleCount: Int
        get() = listOf(stripProviderPrefix, stripDateSuffix, stripVariantSuffix, normalizeCaseAndSeparators, groupOpaqueIds).count { it }

    fun encode(): String {
        val groupsArr = JSONArray()
        for (g in groups) {
            val aliasArr = JSONArray()
            g.aliases.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { aliasArr.put(it) }
            groupsArr.put(
                JSONObject()
                    .put("id", g.id)
                    .put("displayName", g.displayName.trim())
                    .put("aliases", aliasArr)
            )
        }
        val vendorObj = JSONObject()
        for ((model, vendor) in vendorOverrides) {
            val m = model.trim()
            val v = vendor.trim()
            if (m.isNotEmpty() && v.isNotEmpty()) vendorObj.put(m, v)
        }
        return JSONObject()
            .put("stripProviderPrefix", stripProviderPrefix)
            .put("stripDateSuffix", stripDateSuffix)
            .put("stripVariantSuffix", stripVariantSuffix)
            .put("normalizeCaseAndSeparators", normalizeCaseAndSeparators)
            .put("groupOpaqueIds", groupOpaqueIds)
            .put("groups", groupsArr)
            .put("vendorOverrides", vendorObj)
            .toString()
    }

    internal data class ResolvedTarget(
        val bucketKey: String,
        val forcedDisplayName: String?,
        val strippedName: String,
        val isCleanRaw: Boolean
    )

    private fun stripConfigured(raw: String): String {
        var cur = raw.trim()
        if (stripProviderPrefix) cur = stripModelProviderPrefix(cur)
        // Loop so stacked suffixes (e.g. "-tiered-high-preview-1017:free") peel cleanly in any order
        for (i in 0 until 6) {
            val before = cur
            if (stripDateSuffix) cur = stripModelTagAndDateSuffix(cur)
            if (stripVariantSuffix) cur = stripModelVariantSuffix(cur)
            if (cur == before) break
        }
        if (stripVariantSuffix) {
            cur = stripKnownBaseModelExtraSuffix(cur, allowDateTrim = stripDateSuffix)
        }
        return cur
    }

    private fun stripAllForGroupMatch(raw: String): String {
        var cur = stripModelProviderPrefix(raw.trim())
        for (i in 0 until 6) {
            val before = cur
            cur = stripModelTagAndDateSuffix(cur)
            cur = stripModelVariantSuffix(cur)
            if (cur == before) break
        }
        return stripKnownBaseModelExtraSuffix(cur, allowDateTrim = true)
    }

    fun hasExplicitGroupForRaw(rawName: String): Boolean {
        if (groups.isEmpty()) return false
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return false
        val rawLower = trimmed.lowercase(Locale.ROOT)
        val withoutPrefixLower = stripModelProviderPrefix(trimmed).lowercase(Locale.ROOT)
        return groups.any { group ->
            group.normalizedAliases().any { alias ->
                val aliasLower = alias.lowercase(Locale.ROOT)
                aliasLower == rawLower || aliasLower == withoutPrefixLower
            }
        }
    }

    fun canonicalNameForPricing(rawName: String): String {
        val target = resolve(rawName)
        return target.forcedDisplayName ?: target.strippedName
    }

    fun resolve(rawName: String): ResolvedTarget {
        val trimmed = rawName.trim()
        val stripped = stripConfigured(trimmed)
        val isCleanRaw = trimmed == stripped

        val lookupKey = if (normalizeCaseAndSeparators) normalizeModelKey(stripped) else stripped
        val rawLower = trimmed.lowercase(Locale.ROOT)
        val normalizedAny = normalizeModelKey(stripAllForGroupMatch(trimmed))

        for (group in groups) {
            val candidates = group.normalizedAliases()
            val matched = candidates.any { alias ->
                val aliasLower = alias.lowercase(Locale.ROOT)
                if (aliasLower == rawLower) return@any true
                if (aliasLower == stripped.lowercase(Locale.ROOT)) return@any true
                val aliasKey = normalizeModelKey(stripAllForGroupMatch(alias))
                aliasKey.isNotEmpty() && aliasKey == normalizedAny
            }
            if (matched) {
                return ResolvedTarget(
                    bucketKey = "group:${group.id}",
                    forcedDisplayName = group.displayName.trim().ifEmpty { stripped },
                    strippedName = stripped,
                    isCleanRaw = isCleanRaw
                )
            }
        }

        if (groupOpaqueIds && (isOpaqueOrPlaceholderModel(stripped) || isOpaqueOrPlaceholderModel(trimmed))) {
            return ResolvedTarget(
                bucketKey = "auto:opaque_other",
                forcedDisplayName = BrandCatalog.OTHER_VENDOR_NAME,
                strippedName = BrandCatalog.OTHER_VENDOR_NAME,
                isCleanRaw = false
            )
        }

        return ResolvedTarget(
            bucketKey = "auto:$lookupKey",
            forcedDisplayName = null,
            strippedName = stripped,
            isCleanRaw = isCleanRaw
        )
    }

    fun mergeRankRows(rows: List<RankRow>, byCost: Boolean): List<RankRow> {
        if (!isEnabled || rows.isEmpty()) return rows

        data class Entry(val row: RankRow, val target: ResolvedTarget)

        val buckets = LinkedHashMap<String, MutableList<Entry>>()
        for (row in rows) {
            val target = if (row.preserveExactName || isPreservedRouteLabel(row.name)) {
                ResolvedTarget(
                    bucketKey = "exact:${row.name}",
                    forcedDisplayName = row.name,
                    strippedName = row.name,
                    isCleanRaw = true
                )
            } else {
                resolve(row.name)
            }
            buckets.getOrPut(target.bucketKey) { mutableListOf() }.add(Entry(row, target))
        }

        val merged = buckets.values.map { list ->
            val forcedName = list.firstNotNullOfOrNull { it.target.forcedDisplayName }
            val flatMembers = mergeMemberRowsByName(
                list.flatMap { entry ->
                    if (entry.row.members.isNotEmpty()) entry.row.members else listOf(entry.row)
                }
            )
            val sortedMembers = flatMembers.let { members ->
                if (byCost) members.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
                else members.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
            }
            val displayName = forcedName ?: pickAutoDisplayName(list.map { it.row to it.target })
            val totalTokens = list.mapNotNull { it.row.tokens }.takeIf { it.isNotEmpty() }?.sum()
            val totalCost = list.mapNotNull { it.row.cost }.takeIf { it.isNotEmpty() }?.sum()
            val totalUnpriced = list.mapNotNull { it.row.unpriced }.takeIf { it.isNotEmpty() }?.sum()
            val totalBreakdown = list.mapNotNull { it.row.breakdown }.reduceOrNull { a, b -> a + b }
            val routeVendorId = list.firstNotNullOfOrNull { it.row.vendorId }
            val preserveExact = list.all { it.row.preserveExactName }
            val anyEstimated = list.any { it.row.costEstimated }
            val keepMembers = sortedMembers.size >= 2 ||
                (sortedMembers.size == 1 && sortedMembers.single().name != displayName)
            RankRow(
                name = displayName,
                tokens = totalTokens,
                cost = totalCost,
                unpriced = totalUnpriced,
                members = if (keepMembers) sortedMembers else emptyList(),
                vendorId = routeVendorId,
                breakdown = totalBreakdown,
                preserveExactName = preserveExact,
                costEstimated = anyEstimated
            )
        }

        return if (byCost) {
            merged.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
        } else {
            merged.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
        }
    }

    private fun mergeMemberRowsByName(rows: List<RankRow>): List<RankRow> {
        if (rows.size <= 1) return rows
        val grouped = LinkedHashMap<String, MutableList<RankRow>>()
        for (r in rows) {
            grouped.getOrPut(r.name) { mutableListOf() }.add(r)
        }
        if (grouped.size == rows.size) return rows
        return grouped.values.map { list ->
            if (list.size == 1) {
                list.single()
            } else {
                RankRow(
                    name = list.first().name,
                    tokens = list.mapNotNull { it.tokens }.takeIf { it.isNotEmpty() }?.sum(),
                    cost = list.mapNotNull { it.cost }.takeIf { it.isNotEmpty() }?.sum(),
                    unpriced = list.mapNotNull { it.unpriced }.takeIf { it.isNotEmpty() }?.sum(),
                    vendorId = list.firstNotNullOfOrNull { it.vendorId },
                    breakdown = list.mapNotNull { it.breakdown }.reduceOrNull { a, b -> a + b },
                    costEstimated = list.any { it.costEstimated }
                )
            }
        }
    }

    fun findVendorOverride(modelName: String, memberNames: List<String> = emptyList()): String? {
        if (vendorOverrides.isEmpty()) return null
        val candidates = buildList {
            add(modelName.trim())
            memberNames.forEach { add(it.trim()) }
        }.filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return null

        val lowerCandidates = candidates.map { it.lowercase(Locale.ROOT) }.toSet()
        for ((key, vendor) in vendorOverrides) {
            if (key.trim().lowercase(Locale.ROOT) in lowerCandidates) return vendor
        }

        val normalizedCandidates = candidates.map { normalizeModelKey(stripAllForGroupMatch(it)) }.filter { it.isNotEmpty() }.toSet()
        for ((key, vendor) in vendorOverrides) {
            val nk = normalizeModelKey(stripAllForGroupMatch(key))
            if (nk.isNotEmpty() && nk in normalizedCandidates) return vendor
        }
        return null
    }

    fun resolveVendor(
        modelName: String,
        memberNames: List<String> = emptyList(),
        routeVendorId: String? = null
    ): VendorInfo {
        findVendorOverride(modelName, memberNames)?.let { return BrandCatalog.vendorInfo(it) }
        if (isPreservedRouteLabel(modelName)) return BrandCatalog.vendorInfo(BrandCatalog.OTHER_VENDOR_ID)
        BrandCatalog.modelVendorId(modelName)?.let { return BrandCatalog.vendorInfo(it) }
        routeVendorId?.trim()?.takeIf { it.isNotEmpty() }?.let { return BrandCatalog.vendorInfo(it) }
        memberNames.firstNotNullOfOrNull { BrandCatalog.modelVendorId(it) }?.let { return BrandCatalog.vendorInfo(it) }
        return BrandCatalog.vendorInfo(BrandCatalog.OTHER_VENDOR_ID)
    }

    fun withVendorOverride(modelName: String, vendorIdOrCustom: String?): ModelAliasConfig {
        val target = modelName.trim()
        if (target.isEmpty()) return this
        val targetLower = target.lowercase(Locale.ROOT)
        val targetNorm = normalizeModelKey(stripAllForGroupMatch(target))
        val updated = LinkedHashMap<String, String>()
        for ((k, v) in vendorOverrides) {
            val kLower = k.trim().lowercase(Locale.ROOT)
            val kNorm = normalizeModelKey(stripAllForGroupMatch(k))
            if (kLower == targetLower || (targetNorm.isNotEmpty() && kNorm == targetNorm)) continue
            updated[k] = v
        }
        val cleanVendor = vendorIdOrCustom?.trim().orEmpty()
        if (cleanVendor.isNotEmpty()) {
            updated[target] = cleanVendor
        }
        return copy(vendorOverrides = updated)
    }

    fun customVendorNames(): List<String> =
        vendorOverrides.values
            .map { BrandCatalog.vendorInfo(it) }
            .filter { !it.isBuiltIn }
            .map { it.displayName }
            .distinct()

    fun groupRankRowsByVendor(rawModelRows: List<RankRow>, byCost: Boolean): List<RankRow> {
        if (rawModelRows.isEmpty()) return emptyList()
        val modelRows = if (isEnabled) mergeRankRows(rawModelRows, byCost) else rawModelRows
        data class VendorBucket(val info: VendorInfo, val rows: MutableList<RankRow> = mutableListOf())
        val buckets = LinkedHashMap<String, VendorBucket>()
        for (row in modelRows) {
            val info = resolveVendor(row.name, row.members.map { it.name }, row.vendorId)
            buckets.getOrPut(info.id) { VendorBucket(info) }.rows.add(row)
        }
        val aggregated = buckets.values.map { bucket ->
            val sortedModels = if (byCost) {
                bucket.rows.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
            } else {
                bucket.rows.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
            }
            val totalTokens = sortedModels.mapNotNull { it.tokens }.takeIf { it.isNotEmpty() }?.sum()
            val totalCost = sortedModels.mapNotNull { it.cost }.takeIf { it.isNotEmpty() }?.sum()
            val totalUnpriced = sortedModels.mapNotNull { it.unpriced }.takeIf { it.isNotEmpty() }?.sum()
            val totalBreakdown = sortedModels.mapNotNull { it.breakdown }.reduceOrNull { a, b -> a + b }
            val anyEstimated = sortedModels.any { it.costEstimated }
            RankRow(
                name = bucket.info.displayName,
                tokens = totalTokens,
                cost = totalCost,
                unpriced = totalUnpriced,
                members = sortedModels,
                vendorId = bucket.info.id,
                breakdown = totalBreakdown,
                costEstimated = anyEstimated
            )
        }
        return if (byCost) {
            aggregated.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
        } else {
            aggregated.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
        }
    }

    fun mergeBreakdownMap(perModel: Map<String, BreakdownEntry>): Map<String, BreakdownEntry> {
        if (!isEnabled || perModel.isEmpty()) return perModel

        data class Entry(val name: String, val value: BreakdownEntry, val target: ResolvedTarget)

        val buckets = LinkedHashMap<String, MutableList<Entry>>()
        for ((name, value) in perModel) {
            val target = if (isPreservedRouteLabel(name)) {
                ResolvedTarget(
                    bucketKey = "exact:$name",
                    forcedDisplayName = name,
                    strippedName = name,
                    isCleanRaw = true
                )
            } else {
                resolve(name)
            }
            buckets.getOrPut(target.bucketKey) { mutableListOf() }.add(Entry(name, value, target))
        }

        val out = LinkedHashMap<String, BreakdownEntry>(buckets.size)
        for (list in buckets.values) {
            val forcedName = list.firstNotNullOfOrNull { it.target.forcedDisplayName }
            val displayName = forcedName ?: pickAutoDisplayName(
                list.map {
                    RankRow(it.name, it.value.tokens, it.value.cost, null) to it.target
                }
            )
            val totalTokens = list.mapNotNull { it.value.tokens }.takeIf { it.isNotEmpty() }?.sum()
            val totalCost = list.mapNotNull { it.value.cost }.takeIf { it.isNotEmpty() }?.sum()
            val totalOut = list.mapNotNull { it.value.outputTokens }.takeIf { it.isNotEmpty() }?.sum()
            val totalCacheRead = list.mapNotNull { it.value.cacheReadTokens }.takeIf { it.isNotEmpty() }?.sum()
            val totalCacheWrite = list.mapNotNull { it.value.cacheWriteTokens }.takeIf { it.isNotEmpty() }?.sum()
            val totalUnclass = list.mapNotNull { it.value.unclassifiedTokens }.takeIf { it.isNotEmpty() }?.sum()
            val existing = out[displayName]
            if (existing == null) {
                out[displayName] = BreakdownEntry(totalTokens, totalCost, totalOut, totalCacheRead, totalCacheWrite, totalUnclass)
            } else {
                fun sumOpt(a: Long?, b: Long?): Long? = if (a != null || b != null) (a ?: 0L) + (b ?: 0L) else null
                out[displayName] = BreakdownEntry(
                    tokens = sumOpt(existing.tokens, totalTokens),
                    cost = if (existing.cost != null || totalCost != null) (existing.cost ?: 0.0) + (totalCost ?: 0.0) else null,
                    outputTokens = sumOpt(existing.outputTokens, totalOut),
                    cacheReadTokens = sumOpt(existing.cacheReadTokens, totalCacheRead),
                    cacheWriteTokens = sumOpt(existing.cacheWriteTokens, totalCacheWrite),
                    unclassifiedTokens = sumOpt(existing.unclassifiedTokens, totalUnclass)
                )
            }
        }
        return out
    }

    private fun pickAutoDisplayName(entries: List<Pair<RankRow, ResolvedTarget>>): String {
        val preferred = entries.sortedWith(
            compareByDescending<Pair<RankRow, ResolvedTarget>> { it.second.isCleanRaw }
                .thenByDescending { it.first.tokens ?: -1L }
                .thenByDescending { it.first.cost ?: -1.0 }
                .thenBy { it.second.strippedName.length }
                .thenBy { it.second.strippedName }
        ).first()
        return preferred.second.strippedName
    }

    companion object {
        val BUILTIN_GROUPS: List<ModelMergeGroup> = listOf(
            ModelMergeGroup(
                id = "builtin_minimax_m3_1_flash",
                displayName = "MiniMax-M3.1-Flash",
                aliases = listOf("MiniMax-M3.1-Flash", "minimax3.1-flash", "space-bunny")
            )
        )

        val DEFAULT = ModelAliasConfig(
            stripProviderPrefix = true,
            stripDateSuffix = true,
            stripVariantSuffix = true,
            normalizeCaseAndSeparators = true,
            groupOpaqueIds = true,
            groups = BUILTIN_GROUPS
        )
        val DISABLED = ModelAliasConfig(
            stripProviderPrefix = false,
            stripDateSuffix = false,
            stripVariantSuffix = false,
            normalizeCaseAndSeparators = false,
            groupOpaqueIds = false,
            groups = emptyList()
        )

        fun seedBuiltinGroups(
            existing: List<ModelMergeGroup>,
            seededIds: Set<String>
        ): Pair<List<ModelMergeGroup>, Set<String>> {
            val nextSeeded = LinkedHashSet(seededIds)
            val additions = mutableListOf<ModelMergeGroup>()
            val existingIds = existing.map { it.id }.toSet()
            val existingAliasKeys = existing.flatMap { group ->
                group.normalizedAliases().map { normalizeModelKey(DEFAULT.stripAllForGroupMatch(it)) }
            }.filter { it.isNotEmpty() }.toSet()

            for (builtin in BUILTIN_GROUPS) {
                if (builtin.id in nextSeeded) continue
                val builtinKeys = builtin.normalizedAliases()
                    .map { normalizeModelKey(DEFAULT.stripAllForGroupMatch(it)) }
                    .filter { it.isNotEmpty() }
                val alreadyCovered = builtin.id in existingIds || builtinKeys.any { it in existingAliasKeys }
                if (!alreadyCovered) {
                    additions.add(builtin)
                }
                nextSeeded.add(builtin.id)
            }
            val merged = if (additions.isEmpty()) existing else additions + existing
            return merged to nextSeeded
        }

        fun parse(raw: String?): ModelAliasConfig {
            if (raw.isNullOrBlank()) return DEFAULT
            return runCatching {
                val obj = JSONObject(raw)
                val groups = obj.objects("groups").mapNotNull { g ->
                    val name = g.label("displayName") ?: return@mapNotNull null
                    val id = g.label("id") ?: name.lowercase(Locale.ROOT)
                    val arr = g.optJSONArray("aliases")
                    val aliases = if (arr == null) emptyList() else {
                        (0 until arr.length()).mapNotNull { idx ->
                            arr.optString(idx)?.trim()?.takeIf { it.isNotEmpty() }
                        }.distinct()
                    }
                    ModelMergeGroup(id = id, displayName = name, aliases = aliases)
                }
                val vendorObj = obj.optJSONObject("vendorOverrides")
                val vendorOverrides = LinkedHashMap<String, String>()
                if (vendorObj != null) {
                    val keys = vendorObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()?.trim().orEmpty()
                        val v = vendorObj.optString(k)?.trim().orEmpty()
                        if (k.isNotEmpty() && v.isNotEmpty()) vendorOverrides[k] = v
                    }
                }
                ModelAliasConfig(
                    stripProviderPrefix = obj.optBoolean("stripProviderPrefix", true),
                    stripDateSuffix = obj.optBoolean("stripDateSuffix", true),
                    stripVariantSuffix = obj.optBoolean("stripVariantSuffix", true),
                    normalizeCaseAndSeparators = obj.optBoolean("normalizeCaseAndSeparators", true),
                    groupOpaqueIds = obj.optBoolean("groupOpaqueIds", true),
                    groups = groups,
                    vendorOverrides = vendorOverrides
                )
            }.getOrDefault(DEFAULT)
        }
    }
}

private val COLON_TAG_SUFFIX = Regex(""":([a-zA-Z0-9._-]+)$""")
private val RELEASE_TAG_SUFFIX = Regex("""[-_@](preview|latest|exp|experimental|beta|alpha|rc\d*|free|trial|contributor|chatai[-_]?api|chatai|api)$""", RegexOption.IGNORE_CASE)
private val VARIANT_TAG_SUFFIX = Regex(
    """[-_](fast|highspeed|build|thinking|think|non[-_]?thinking|no[-_]?thinking|reasoning|non[-_]?reasoning|no[-_]?reasoning|xhigh|extra[-_]?high|very[-_]?high|high|medium|med|low|minimal|effort|tiered|priority|flex|batch|standard|dedicated|provisioned|cached|extended|online|search|1m|2m|200k|1000k)$""",
    RegexOption.IGNORE_CASE
)
private val SINGLE_LETTER_VARIANT_SUFFIX = Regex("""[-_]([a-zA-Z])$""")
private val KNOWN_BASE_MODEL_PREFIXES = listOf(
    // Gemini family: gemini-<ver>-<tier/codename> (preserving distinct sub-tiers/modalities like -lite, -image)
    Regex(
        """^(gemini[-_]?\d+(?:\.\d+)?[-_][a-z][a-z0-9]*(?:[-_](?:lite|mini|nano|micro|pro|flash|ultra|image|audio|voice|tts|live|realtime|video|embed|embedding|robotics|computer[-_]?use))?)(?:[-_].+)$""",
        RegexOption.IGNORE_CASE
    ),
    // Claude modern family: claude-<tier>-<ver> (e.g. claude-opus-5.5, claude-sonnet-4-5, claude-fable-5-1)
    Regex(
        """^(claude[-_](?:opus|sonnet|haiku|fable)[-_]\d+(?:[._-]\d{1,2})?)(?:[-_].+)$""",
        RegexOption.IGNORE_CASE
    ),
    // Claude legacy family: claude-<ver>-<tier> (e.g. claude-3-5-sonnet, claude-3.7-sonnet)
    Regex(
        """^(claude[-_]\d+(?:[._-]\d{1,2})?[-_](?:opus|sonnet|haiku))(?:[-_].+)$""",
        RegexOption.IGNORE_CASE
    ),
    // GPT family with explicit tier/codename: gpt-<ver>-<tier> (preserving sub-tiers like -mini, -audio, -realtime)
    Regex(
        """^(gpt[-_]?\d+(?:\.\d+)?[a-z]?[-_][a-z][a-z0-9]*(?:[-_](?:mini|nano|micro|pro|max|plus|chat|codex|image|audio|realtime|tts|transcribe))?)(?:[-_].+)$""",
        RegexOption.IGNORE_CASE
    )
)
private val PURE_DATE_TAIL = Regex("""^[-_](?:20\d{2}-?(?:0[1-9]|1[0-2])-?(?:0[1-9]|[12]\d|3[01])|(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01]))$""")
private val DISTINCT_SUBMODEL_TAIL = Regex("""^[-_](?:v\d+(?:\.\d+)?|\d+(?:\.\d+)?[bm]|lite|mini|nano|micro|pro|flash|max|plus|ultra|air|codex|coder|code|chat|instruct|vision|vl|image|audio|voice|tts|live|realtime|video|embed|embedding|rerank|omni)(?:[-_]|$)""", RegexOption.IGNORE_CASE)
private val ISO_DATE_SUFFIX = Regex("""[-_@](20\d{2})-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$""")
private val COMPACT_YMD_SUFFIX = Regex("""[-_@](20\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])$""")
private val COMPACT_MD_SUFFIX = Regex("""[-_@](0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])$""")
private val UUID_MODEL_ID = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""", RegexOption.IGNORE_CASE)
private val HEX_HASH_MODEL_ID = Regex("""^[0-9a-f]{16,}$""", RegexOption.IGNORE_CASE)
private val NUMERIC_MODEL_ID = Regex("""^\d{8,}$""")
private val CLOUD_ENDPOINT_MODEL_ID = Regex("""^ep-\d{8,}-[a-z0-9]{4,}$""", RegexOption.IGNORE_CASE)
private val ANGLE_PLACEHOLDER_MODEL = Regex("""^<[^<>]{1,40}>$""")
private val PLACEHOLDER_MODEL_NAMES = setOf("unknown", "null", "none", "n/a", "undefined")

internal fun isOpaqueOrPlaceholderModel(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    if (ANGLE_PLACEHOLDER_MODEL.matches(trimmed)) return true
    if (trimmed.lowercase(Locale.ROOT) in PLACEHOLDER_MODEL_NAMES) return true
    val withoutColon = COLON_TAG_SUFFIX.find(trimmed)?.let { m ->
        trimmed.substring(0, m.range.first).trim()
    } ?: trimmed
    val base = stripModelProviderPrefix(withoutColon)
    if (base.isEmpty()) return false
    if (UUID_MODEL_ID.matches(base)) return true
    if (NUMERIC_MODEL_ID.matches(base)) return true
    if (CLOUD_ENDPOINT_MODEL_ID.matches(base)) return true
    if (HEX_HASH_MODEL_ID.matches(base)) {
        val hasDigit = base.any { it.isDigit() }
        val hasLetter = base.any { it.isLetter() }
        if ((hasDigit && hasLetter) || base.length >= 24) return true
    }
    return false
}

internal fun stripModelProviderPrefix(raw: String): String {
    val trimmed = raw.trim()
    val slash = trimmed.lastIndexOf('/')
    if (slash < 0 || slash == trimmed.lastIndex) return trimmed
    return trimmed.substring(slash + 1).trim().ifEmpty { trimmed }
}

internal fun stripModelTagAndDateSuffix(raw: String): String {
    var cur = raw.trim()
    // 1. Strip colon route tags like :free, :beta, :online, :exacto
    COLON_TAG_SUFFIX.find(cur)?.let { m ->
        val prefix = cur.substring(0, m.range.first).trim()
        if (prefix.isNotEmpty()) cur = prefix
    }
    // 2. Strip valid date suffixes (-1017, -20250514, -2025-05-14)
    cur = stripModelDateSuffix(cur)
    // 3. Strip explicit release tags (-preview, -latest, -beta, -exp, -alpha, -rc)
    RELEASE_TAG_SUFFIX.find(cur)?.let { m ->
        val prefix = cur.substring(0, m.range.first).trimEnd('-', '_', '@', ' ')
        if (prefix.isNotEmpty()) cur = prefix
    }
    return cur
}

internal fun stripModelVariantSuffix(raw: String): String {
    var cur = raw.trim()
    VARIANT_TAG_SUFFIX.find(cur)?.let { m ->
        val prefix = cur.substring(0, m.range.first).trimEnd('-', '_', ' ')
        if (prefix.isNotEmpty()) cur = prefix
    }
    // Single-letter suffix like "gemini3.8-flash-n" or "grok4.7-n" (require prefix >= 5 chars & contains version digit)
    SINGLE_LETTER_VARIANT_SUFFIX.find(cur)?.let { m ->
        val prefix = cur.substring(0, m.range.first).trimEnd('-', '_', ' ')
        if (prefix.length >= 5 && prefix.any { it.isDigit() }) {
            cur = prefix
        }
    }
    return cur
}

internal fun stripKnownBaseModelExtraSuffix(raw: String, allowDateTrim: Boolean = true): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return trimmed
    for (regex in KNOWN_BASE_MODEL_PREFIXES) {
        val match = regex.matchEntire(trimmed) ?: continue
        val base = match.groupValues[1]
        val tail = trimmed.substring(base.length)
        if (tail.isEmpty()) return trimmed
        if (!allowDateTrim && PURE_DATE_TAIL.matches(tail)) return trimmed
        if (DISTINCT_SUBMODEL_TAIL.containsMatchIn(tail)) return trimmed
        return base
    }
    return trimmed
}

internal fun stripModelDateSuffix(raw: String): String {
    val trimmed = raw.trim()
    for ((regex, monthGroup, dayGroup) in listOf(
        Triple(ISO_DATE_SUFFIX, 2, 3),
        Triple(COMPACT_YMD_SUFFIX, 2, 3),
        Triple(COMPACT_MD_SUFFIX, 1, 2)
    )) {
        val match = regex.find(trimmed) ?: continue
        val month = match.groupValues[monthGroup].toIntOrNull() ?: continue
        val day = match.groupValues[dayGroup].toIntOrNull() ?: continue
        if (!isValidMonthDay(month, day)) continue
        val prefix = trimmed.substring(0, match.range.first).trimEnd('-', '_', '@', ' ')
        if (prefix.isNotEmpty()) return prefix
    }
    return trimmed
}

private fun isValidMonthDay(month: Int, day: Int): Boolean {
    if (month !in 1..12 || day < 1) return false
    val maxDay = when (month) {
        2 -> 29
        4, 6, 9, 11 -> 30
        else -> 31
    }
    return day <= maxDay
}

internal fun normalizeModelKey(raw: String): String = buildString(raw.length) {
    for (ch in raw.lowercase(Locale.ROOT)) {
        if (ch != '-' && ch != '_' && !ch.isWhitespace()) {
            append(ch)
        }
    }
}

internal fun collectKnownModels(
    dashboard: Dashboard?,
    history: History?,
    today: LocalDate = LocalDate.now()
): List<String> {
    val weights = LinkedHashMap<String, Long>()
    fun record(name: String, tokens: Long?) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val cur = weights[clean] ?: 0L
        val next = tokens ?: 0L
        if (clean !in weights || next > cur) weights[clean] = maxOf(cur, next)
    }

    for (key in listOf("allTime", "month", "today")) {
        val p = dashboard?.period(key) ?: continue
        val totals = p.optJSONObject("models")
        totals?.keys()?.forEach { name -> record(name, totals.count(name)) }
        val costs = p.optJSONObject("modelCosts")
        costs?.keys()?.forEach { name -> record(name, null) }
    }
    history?.recent(35, today)?.forEach { day ->
        day.perModel.forEach { (name, entry) -> record(name, entry.tokens) }
    }
    history?.recentMonths(18, YearMonth.from(today))?.forEach { m ->
        m.perModel.forEach { (name, entry) -> record(name, entry.tokens) }
    }

    return weights.entries
        .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key.lowercase(Locale.ROOT) })
        .map { it.key }
}

internal fun collectKnownCanonicalModels(
    dashboard: Dashboard?,
    history: History?,
    config: ModelAliasConfig,
    routeRuntime: ModelRouteRuntime = ModelRouteRuntime.DISABLED,
    today: LocalDate = LocalDate.now()
): List<String> {
    val raw = collectKnownModels(dashboard, history, today)
    if (raw.isEmpty()) return emptyList()
    val rows = raw.mapIndexed { idx, name ->
        val route = routeRuntime.resolve(name, today, config)
        if (route != null) {
            RankRow(
                name = route.displayLabel(),
                tokens = (raw.size - idx).toLong(),
                cost = null,
                unpriced = null,
                vendorId = route.resolvedVendor,
                preserveExactName = !route.isMapped
            )
        } else {
            RankRow(name = name, tokens = (raw.size - idx).toLong(), cost = null, unpriced = null)
        }
    }
    return if (config.isEnabled) {
        config.mergeRankRows(rows, byCost = false).map { it.name }
    } else {
        rows.map { it.name }.distinct()
    }
}

internal fun isPreservedRouteLabel(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.endsWith("（未映射）") || trimmed.endsWith("（待确认）")
}
