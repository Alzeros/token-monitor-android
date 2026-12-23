package dev.tokenmonitor.widget

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal enum class OverviewPeriod(
    val label: String,
    val heroTitle: String,
    val quickCardTitle: String,
    val statsPeriodIndex: Int?,
    val rollingDays: Int?
) {
    TODAY("今日", "今日 Token 用量", "今日用量", 0, null),
    LAST_7D("近7天", "近 7 天 Token 用量", "近 7 天", null, 7),
    LAST_30D("近30天", "近 30 天 Token 用量", "近 30 天", null, 30),
    MONTH("本月", "本月 Token 用量", "本月累计", 1, null),
    ALL_TIME("累计", "累计 Token 用量", "累计总量", 2, null);

    companion object {
        fun fromOrdinal(index: Int): OverviewPeriod =
            entries.getOrElse(index) { TODAY }
    }
}

internal data class OverviewPeriodSnapshot(
    val tokens: Long?,
    val costUsd: Double?,
    val unpricedTokens: Long,
    val activeDays: Int,
    val windowDays: Int?,
    val dailyAverageTokens: Double?,
    val hasHistoryData: Boolean,
    val costEstimated: Boolean = false
)

internal data class TopSourcesResolution(
    val targetPeriod: OverviewPeriod,
    val period: JSONObject?,
    val heading: String
)

internal data class DistributionSlice(
    val label: String,
    val tokens: Long,
    val ratio: Float,
    val isOther: Boolean = false,
    val rawName: String? = null,
    val vendorId: String? = null
)

internal fun buildDistributionSlices(
    rows: List<RankRow>,
    topLimit: Int = 3,
    formatName: (String) -> String = { it }
): List<DistributionSlice> {
    val positive = rows.filter { (it.tokens ?: 0L) > 0L }
        .sortedWith(compareByDescending<RankRow> { it.tokens ?: 0L }.thenBy { it.name })
    if (positive.isEmpty()) return emptyList()
    val total = positive.sumOf { it.tokens ?: 0L }.toDouble()
    if (total <= 0.0) return emptyList()

    // If total items fit cleanly in the 2x2 grid (<= topLimit + 1), show all named items instead of "其他 1 项"
    if (positive.size <= topLimit + 1) {
        return positive.map { r ->
            val t = r.tokens ?: 0L
            DistributionSlice(
                label = formatName(r.name),
                tokens = t,
                ratio = (t / total).toFloat().coerceIn(0f, 1f),
                isOther = false,
                rawName = r.name,
                vendorId = r.vendorId
            )
        }
    }

    val top = positive.take(topLimit)
    val rest = positive.drop(topLimit)
    val restTokens = rest.sumOf { it.tokens ?: 0L }
    return buildList(topLimit + 1) {
        top.forEach { r ->
            val t = r.tokens ?: 0L
            add(
                DistributionSlice(
                    label = formatName(r.name),
                    tokens = t,
                    ratio = (t / total).toFloat().coerceIn(0f, 1f),
                    isOther = false,
                    rawName = r.name,
                    vendorId = r.vendorId
                )
            )
        }
        if (restTokens > 0L) {
            add(
                DistributionSlice(
                    label = "其他 ${rest.size} 项",
                    tokens = restTokens,
                    ratio = (restTokens / total).toFloat().coerceIn(0f, 1f),
                    isOther = true,
                    rawName = null,
                    vendorId = null
                )
            )
        }
    }
}

internal fun statsTodayHistoryDay(data: Dashboard?, today: LocalDate): HistoryDay? {
    val todayPeriod = data?.period("today") ?: return null
    val tokens = todayPeriod.count("totalTokens") ?: return null
    return HistoryDay(
        date = today,
        tokens = tokens,
        cost = todayPeriod.amount("costUsd"),
        unpriced = todayPeriod.count("unpricedTokens"),
        perClient = extractPeriodBreakdown(todayPeriod, models = false),
        perModel = extractPeriodBreakdown(todayPeriod, models = true)
    )
}

private fun extractPeriodBreakdown(period: JSONObject?, models: Boolean): Map<String, BreakdownEntry> {
    if (period == null) return emptyMap()
    val totals = period.optJSONObject(if (models) "models" else "clients")
    val costs = period.optJSONObject(if (models) "modelCosts" else "clientCosts")
    val names = (totals?.keys()?.asSequence().orEmpty() + costs?.keys()?.asSequence().orEmpty()).toSet()
    if (names.isEmpty()) return emptyMap()
    val out = LinkedHashMap<String, BreakdownEntry>(names.size)
    for (name in names) {
        val t = totals.count(name)
        val c = costs.amount(name)
        if (t != null || c != null) {
            out[name] = BreakdownEntry(t, c)
        }
    }
    return out
}

internal fun resolveOverviewPeriod(
    period: OverviewPeriod,
    data: Dashboard?,
    history: History?,
    legacy: Usage?,
    today: LocalDate = LocalDate.now(),
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    routeRuntime: ModelRouteRuntime = ModelRouteRuntime.DISABLED,
    pricingRuntime: ModelPricingRuntime = ModelPricingRuntime.DISABLED
): OverviewPeriodSnapshot {
    val fallback = if (pricingRuntime.isActive) {
        estimatePeriodCostDelta(period, data, history, modelAliases, routeRuntime, pricingRuntime, today)
    } else {
        FallbackCostDelta.ZERO
    }
    val statsIdx = period.statsPeriodIndex
    if (statsIdx != null) {
        val json = data?.period(periodKeys[statsIdx])
        val tokens = json.count("totalTokens") ?: when (statsIdx) {
            0 -> legacy?.today
            1 -> legacy?.month
            else -> null
        }
        val baseCost = json.amount("costUsd")
        val baseUnpriced = json.count("unpricedTokens") ?: 0L
        val finalCost = if (fallback.addedCostUsd > 0.0) (baseCost ?: 0.0) + fallback.addedCostUsd else baseCost
        val finalUnpriced = (baseUnpriced - fallback.coveredTokens).coerceAtLeast(0L)
        return OverviewPeriodSnapshot(
            tokens = tokens,
            costUsd = finalCost,
            unpricedTokens = finalUnpriced,
            activeDays = 0,
            windowDays = null,
            dailyAverageTokens = null,
            hasHistoryData = history != null,
            costEstimated = fallback.addedCostUsd > 0.0
        )
    }

    val windowDays = period.rollingDays ?: 7
    val statsToday = statsTodayHistoryDay(data, today)
    val baseDays = history?.recent(windowDays, today) ?: List(windowDays) { offset ->
        val date = today.minusDays((windowDays - 1 - offset).toLong())
        HistoryDay(date, null, null, null)
    }

    var tokenSum = 0L
    var hasTokens = false
    var costSum = 0.0
    var hasCost = false
    var unpricedSum = 0L
    var activeDays = 0

    for (day in baseDays) {
        val effective = if (day.date == today && statsToday != null &&
            (day.tokens == null || (statsToday.tokens != null && statsToday.tokens > day.tokens))
        ) {
            HistoryDay(
                date = today,
                tokens = statsToday.tokens,
                cost = statsToday.cost ?: day.cost,
                unpriced = statsToday.unpriced ?: day.unpriced
            )
        } else {
            day
        }

        val t = effective.tokens
        if (t != null) {
            hasTokens = true
            tokenSum += t
            if (t > 0L) activeDays++
        }
        val c = effective.cost
        if (c != null) {
            hasCost = true
            costSum += c
        }
        val u = effective.unpriced
        if (u != null) {
            unpricedSum += u
        }
    }

    val hasAny = history != null || hasTokens
    val dailyAvg = if (activeDays > 0) tokenSum.toDouble() / activeDays else null
    val finalCost = when {
        fallback.addedCostUsd > 0.0 -> (if (hasCost) costSum else 0.0) + fallback.addedCostUsd
        hasCost -> costSum
        else -> null
    }
    return OverviewPeriodSnapshot(
        tokens = if (hasTokens) tokenSum else null,
        costUsd = finalCost,
        unpricedTokens = (unpricedSum - fallback.coveredTokens).coerceAtLeast(0L),
        activeDays = activeDays,
        windowDays = windowDays,
        dailyAverageTokens = dailyAvg,
        hasHistoryData = hasAny,
        costEstimated = fallback.addedCostUsd > 0.0
    )
}

internal fun crossPeriodTarget(current: OverviewPeriod): OverviewPeriod = when (current) {
    OverviewPeriod.TODAY -> OverviewPeriod.MONTH
    OverviewPeriod.LAST_7D -> OverviewPeriod.LAST_30D
    OverviewPeriod.LAST_30D -> OverviewPeriod.TODAY
    OverviewPeriod.MONTH -> OverviewPeriod.TODAY
    OverviewPeriod.ALL_TIME -> OverviewPeriod.LAST_30D
}

internal fun rankingFoldBadgeLabel(
    dimension: RankDimension,
    memberCount: Int,
    cacheHitPct: Int?
): String = when {
    dimension == RankDimension.VENDORS && memberCount > 0 -> "$memberCount 个模型"
    cacheHitPct != null -> "缓存 $cacheHitPct%"
    else -> "明细"
}

internal fun resolveRankingPeriodJson(
    overviewPeriod: OverviewPeriod,
    data: Dashboard?,
    history: History?,
    today: LocalDate = LocalDate.now()
): JSONObject? {
    val nativeIdx = overviewPeriod.statsPeriodIndex
    if (nativeIdx != null) {
        return data?.period(periodKeys[nativeIdx])
    }

    val windowDays = overviewPeriod.rollingDays ?: 7
    val statsToday = statsTodayHistoryDay(data, today)
    val baseDays = history?.recent(windowDays, today) ?: List(windowDays) { offset ->
        val date = today.minusDays((windowDays - 1 - offset).toLong())
        HistoryDay(date, null, null, null)
    }

    var tokenSum = 0L
    var hasTokens = false
    var costSum = 0.0
    var hasCost = false
    val clientTokens = LinkedHashMap<String, Long>()
    val clientCosts = LinkedHashMap<String, Double>()
    val modelTokens = LinkedHashMap<String, Long>()
    val modelCosts = LinkedHashMap<String, Double>()

    for (day in baseDays) {
        val effective = if (day.date == today && statsToday != null &&
            (day.tokens == null || (statsToday.tokens != null && statsToday.tokens > day.tokens))
        ) {
            HistoryDay(
                date = today,
                tokens = statsToday.tokens,
                cost = statsToday.cost ?: day.cost,
                unpriced = statsToday.unpriced ?: day.unpriced,
                perClient = statsToday.perClient.ifEmpty { day.perClient },
                perModel = statsToday.perModel.ifEmpty { day.perModel }
            )
        } else {
            day
        }

        effective.tokens?.let {
            hasTokens = true
            tokenSum += it
        }
        effective.cost?.let {
            hasCost = true
            costSum += it
        }
        for ((name, entry) in effective.perClient) {
            if (!hasMeaningfulUsage(entry.tokens, entry.cost)) continue
            entry.tokens?.let { clientTokens[name] = (clientTokens[name] ?: 0L) + it }
            entry.cost?.let { clientCosts[name] = (clientCosts[name] ?: 0.0) + it }
        }
        for ((name, entry) in effective.perModel) {
            if (!hasMeaningfulUsage(entry.tokens, entry.cost)) continue
            entry.tokens?.let { modelTokens[name] = (modelTokens[name] ?: 0L) + it }
            entry.cost?.let { modelCosts[name] = (modelCosts[name] ?: 0.0) + it }
        }
    }

    if (clientTokens.isEmpty() && clientCosts.isEmpty() && modelTokens.isEmpty() && modelCosts.isEmpty()) {
        return null
    }

    return JSONObject().apply {
        if (hasTokens) put("totalTokens", tokenSum)
        if (hasCost) put("costUsd", costSum)
        if (clientTokens.isNotEmpty()) put("clients", JSONObject().also { o -> clientTokens.forEach { (k, v) -> o.put(k, v) } })
        if (clientCosts.isNotEmpty()) put("clientCosts", JSONObject().also { o -> clientCosts.forEach { (k, v) -> o.put(k, v) } })
        if (modelTokens.isNotEmpty()) put("models", JSONObject().also { o -> modelTokens.forEach { (k, v) -> o.put(k, v) } })
        if (modelCosts.isNotEmpty()) put("modelCosts", JSONObject().also { o -> modelCosts.forEach { (k, v) -> o.put(k, v) } })
    }
}

internal fun resolveTopSourcesPeriod(
    overviewPeriod: OverviewPeriod,
    data: Dashboard?,
    history: History? = null,
    today: LocalDate = LocalDate.now()
): TopSourcesResolution {
    val nativeIdx = overviewPeriod.statsPeriodIndex
    if (nativeIdx != null) {
        return TopSourcesResolution(
            targetPeriod = overviewPeriod,
            period = data?.period(periodKeys[nativeIdx]),
            heading = "用量分布"
        )
    }

    val rollingPeriod = resolveRankingPeriodJson(overviewPeriod, data, history, today)
    if (rollingPeriod != null) {
        return TopSourcesResolution(
            targetPeriod = overviewPeriod,
            period = rollingPeriod,
            heading = "用量分布"
        )
    }

    val monthPeriod = data?.period("month")
    val hasMonthRankings = monthPeriod.rankings(models = false, byCost = false).any { it.tokens != null } ||
        monthPeriod.rankings(models = true, byCost = false).any { it.tokens != null }
    return if (hasMonthRankings) {
        TopSourcesResolution(
            targetPeriod = OverviewPeriod.MONTH,
            period = monthPeriod,
            heading = "用量分布（本月口径）"
        )
    } else {
        TopSourcesResolution(
            targetPeriod = OverviewPeriod.ALL_TIME,
            period = data?.period("allTime"),
            heading = "用量分布（累计口径）"
        )
    }
}

private data class FallbackCostDelta(
    val addedCostUsd: Double,
    val coveredTokens: Long
) {
    companion object {
        val ZERO = FallbackCostDelta(0.0, 0L)
    }
}

private fun estimateUnpricedDelta(
    canonicalName: String,
    rawName: String,
    tokens: Long?,
    hubCost: Double?,
    unpricedTokens: Long?,
    breakdown: TokenBreakdown?,
    pricingRuntime: ModelPricingRuntime
): FallbackCostDelta {
    if (!pricingRuntime.isActive) return FallbackCostDelta.ZERO
    val isFullyUnpriced = hubCost == null || hubCost <= 0.0
    if (isFullyUnpriced) {
        val targetTokens = tokens ?: breakdown?.totalTokens ?: return FallbackCostDelta.ZERO
        if (targetTokens <= 0L) return FallbackCostDelta.ZERO
        val est = pricingRuntime.estimateForUsage(canonicalName, rawName, targetTokens, breakdown)
            ?: return FallbackCostDelta.ZERO
        return FallbackCostDelta(est, targetTokens)
    }
    val remUnpriced = unpricedTokens ?: return FallbackCostDelta.ZERO
    if (remUnpriced <= 0L) return FallbackCostDelta.ZERO
    val est = pricingRuntime.estimateForUsage(canonicalName, rawName, remUnpriced, breakdown)
        ?: return FallbackCostDelta.ZERO
    return FallbackCostDelta(est, remUnpriced)
}

private fun estimateDayCostDelta(
    day: HistoryDay,
    modelAliases: ModelAliasConfig,
    routeRuntime: ModelRouteRuntime,
    pricingRuntime: ModelPricingRuntime
): FallbackCostDelta {
    if (!pricingRuntime.isActive || day.perModel.isEmpty()) return FallbackCostDelta.ZERO
    var added = 0.0
    var covered = 0L
    for ((rawName, entry) in day.perModel) {
        if (entry.cost != null && entry.cost > 0.0) continue
        val tb = entry.toTokenBreakdown()
        val match = routeRuntime.resolve(rawName, day.date, modelAliases)
        val canonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
        val delta = estimateUnpricedDelta(canonical, rawName, entry.tokens, entry.cost, null, tb, pricingRuntime)
        added += delta.addedCostUsd
        covered += delta.coveredTokens
    }
    return if (added > 0.0 || covered > 0L) FallbackCostDelta(added, covered) else FallbackCostDelta.ZERO
}

private fun estimatePeriodCostDelta(
    period: OverviewPeriod,
    data: Dashboard?,
    history: History?,
    modelAliases: ModelAliasConfig,
    routeRuntime: ModelRouteRuntime,
    pricingRuntime: ModelPricingRuntime,
    today: LocalDate
): FallbackCostDelta {
    if (!pricingRuntime.isActive) return FallbackCostDelta.ZERO
    val nativeIdx = period.statsPeriodIndex
    val statsToday = statsTodayHistoryDay(data, today)

    if (nativeIdx == null) {
        if (history == null) return FallbackCostDelta.ZERO
        val rawDays = history.recent(period.rollingDays ?: 7, today)
        var added = 0.0
        var covered = 0L
        for (rawDay in rawDays) {
            val day = reconcileDayWithStatsToday(rawDay, statsToday, today)
            val delta = estimateDayCostDelta(day, modelAliases, routeRuntime, pricingRuntime)
            added += delta.addedCostUsd
            covered += delta.coveredTokens
        }
        return if (added > 0.0 || covered > 0L) FallbackCostDelta(added, covered) else FallbackCostDelta.ZERO
    }

    val periodJson = data?.period(periodKeys[nativeIdx])
    val totals = periodJson?.optJSONObject("models")
    if (totals == null || totals.length() == 0) {
        if (history == null) return FallbackCostDelta.ZERO
        val rawDays = when (period) {
            OverviewPeriod.TODAY -> listOfNotNull(history.day(today))
            OverviewPeriod.MONTH -> history.currentMonthDays(today)
            else -> history.allDays()
        }
        var added = 0.0
        var covered = 0L
        for (rawDay in rawDays) {
            val day = reconcileDayWithStatsToday(rawDay, statsToday, today)
            val delta = estimateDayCostDelta(day, modelAliases, routeRuntime, pricingRuntime)
            added += delta.addedCostUsd
            covered += delta.coveredTokens
        }
        return if (added > 0.0 || covered > 0L) FallbackCostDelta(added, covered) else FallbackCostDelta.ZERO
    }

    val breakdownMap = history?.breakdownMapForPeriod(period, models = true, today = today).orEmpty()
    val costs = periodJson.optJSONObject("modelCosts")
    val unpricedObj = periodJson.optJSONObject("modelUnpricedTokens")
    val names = (totals.keys().asSequence() + costs?.keys()?.asSequence().orEmpty()).toSet()
    val reconciledDays = if (period == OverviewPeriod.TODAY) {
        emptyList()
    } else {
        val rawDays = when (period) {
            OverviewPeriod.MONTH -> history?.currentMonthDays(today).orEmpty()
            else -> {
                val all = history?.allDays().orEmpty()
                if (statsToday != null && all.none { it.date == today }) all + statsToday else all
            }
        }
        rawDays.map { reconcileDayWithStatsToday(it, statsToday, today) }
    }

    var added = 0.0
    var covered = 0L
    for (rawName in names) {
        val pTokens = totals.count(rawName)
        val pCost = costs.amount(rawName)
        val pUnpriced = unpricedObj.count(rawName)
        val pBreakdown = breakdownMap[rawName]
        val needsFallback = pCost == null || pCost <= 0.0 || (pUnpriced ?: 0L) > 0L
        if (!needsFallback) continue

        if (period == OverviewPeriod.TODAY) {
            val match = routeRuntime.resolve(rawName, today, modelAliases)
            val canonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
            val d = estimateUnpricedDelta(canonical, rawName, pTokens, pCost, pUnpriced, pBreakdown, pricingRuntime)
            added += d.addedCostUsd
            covered += d.coveredTokens
            continue
        }

        val dayHits = reconciledDays.mapNotNull { d -> d.perModel[rawName]?.let { d.date to it } }
        var dayAdded = 0.0
        var dayCovered = 0L
        for ((date, entry) in dayHits) {
            if (entry.cost != null && entry.cost > 0.0) continue
            val match = routeRuntime.resolve(rawName, date, modelAliases)
            val canonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
            val d = estimateUnpricedDelta(canonical, rawName, entry.tokens, entry.cost, null, entry.toTokenBreakdown(), pricingRuntime)
            dayAdded += d.addedCostUsd
            dayCovered += d.coveredTokens
        }
        if (dayHits.isEmpty() && (pCost == null || pCost <= 0.0)) {
            val match = if (period == OverviewPeriod.MONTH) {
                routeRuntime.resolve(rawName, today, modelAliases)
            } else {
                routeRuntime.resolve(rawName, LocalDate.MIN, modelAliases)
            }
            val canonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
            val d = estimateUnpricedDelta(canonical, rawName, pTokens, pCost, pUnpriced, pBreakdown, pricingRuntime)
            dayAdded += d.addedCostUsd
            dayCovered += d.coveredTokens
        } else {
            val remUnpriced = (pUnpriced ?: 0L) - dayCovered
            if (remUnpriced > 0L && pCost != null && pCost > 0.0) {
                val match = routeRuntime.resolve(rawName, today, modelAliases)
                val canonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
                val d = estimateUnpricedDelta(canonical, rawName, pTokens, pCost, remUnpriced, pBreakdown, pricingRuntime)
                dayAdded += d.addedCostUsd
                dayCovered += d.coveredTokens
            }
        }
        added += dayAdded
        covered += dayCovered
    }
    return if (added > 0.0 || covered > 0L) FallbackCostDelta(added, covered) else FallbackCostDelta.ZERO
}

private class MutableModelAcc(
    val name: String,
    val preserveExactName: Boolean,
    var vendorId: String? = null
) {
    var tokens: Long? = null
    var cost: Double? = null
    var unpriced: Long? = null
    var breakdown: TokenBreakdown? = null
    var costEstimated: Boolean = false
    val provenance = LinkedHashMap<String, MutableMemberAcc>()

    fun add(
        t: Long?,
        c: Double?,
        u: Long?,
        b: TokenBreakdown?,
        provenanceName: String?,
        vId: String?,
        estimated: Boolean = false
    ) {
        if (vendorId == null && !vId.isNullOrBlank()) vendorId = vId
        if (t != null) tokens = (tokens ?: 0L) + t
        if (c != null) cost = (cost ?: 0.0) + c
        if (u != null) unpriced = (unpriced ?: 0L) + u
        if (b != null) breakdown = breakdown?.let { it + b } ?: b
        if (estimated) costEstimated = true
        if (provenanceName != null) {
            val m = provenance.getOrPut(provenanceName) { MutableMemberAcc(provenanceName) }
            if (t != null) m.tokens = (m.tokens ?: 0L) + t
            if (c != null) m.cost = (m.cost ?: 0.0) + c
            if (u != null) m.unpriced = (m.unpriced ?: 0L) + u
            if (b != null) m.breakdown = m.breakdown?.let { it + b } ?: b
            if (estimated) m.costEstimated = true
        }
    }

    fun toRankRow(byCost: Boolean): RankRow {
        val memberList = provenance.values.map {
            RankRow(
                name = it.name,
                tokens = it.tokens,
                cost = it.cost,
                unpriced = it.unpriced,
                breakdown = it.breakdown,
                costEstimated = it.costEstimated
            )
        }.let { list ->
            if (byCost) list.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
            else list.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
        }
        val keepMembers = memberList.size >= 2 || (memberList.size == 1 && memberList.single().name != name)
        return RankRow(
            name = name,
            tokens = tokens,
            cost = cost,
            unpriced = unpriced,
            members = if (keepMembers) memberList else emptyList(),
            vendorId = vendorId,
            breakdown = breakdown,
            preserveExactName = preserveExactName,
            costEstimated = costEstimated
        )
    }
}

private class MutableMemberAcc(val name: String) {
    var tokens: Long? = null
    var cost: Double? = null
    var unpriced: Long? = null
    var breakdown: TokenBreakdown? = null
    var costEstimated: Boolean = false
}

private fun reconcileDayWithStatsToday(
    day: HistoryDay,
    statsToday: HistoryDay?,
    today: LocalDate
): HistoryDay {
    if (day.date != today || statsToday == null) return day
    val statsNewer = day.tokens == null || (statsToday.tokens != null && statsToday.tokens > day.tokens)
    if (!statsNewer) return day
    val mergedModels = if (statsToday.perModel.isNotEmpty()) {
        LinkedHashMap<String, BreakdownEntry>(statsToday.perModel.size).apply {
            for ((k, v) in statsToday.perModel) {
                val old = day.perModel[k]
                put(
                    k,
                    BreakdownEntry(
                        tokens = v.tokens,
                        cost = v.cost ?: old?.cost,
                        outputTokens = v.outputTokens ?: old?.outputTokens,
                        cacheReadTokens = v.cacheReadTokens ?: old?.cacheReadTokens,
                        cacheWriteTokens = v.cacheWriteTokens ?: old?.cacheWriteTokens,
                        unclassifiedTokens = v.unclassifiedTokens ?: old?.unclassifiedTokens
                    )
                )
            }
        }
    } else {
        day.perModel
    }
    return day.copy(
        tokens = statsToday.tokens,
        cost = statsToday.cost ?: day.cost,
        unpriced = statsToday.unpriced ?: day.unpriced,
        perClient = statsToday.perClient.ifEmpty { day.perClient },
        perModel = mergedModels
    )
}

internal fun resolvePeriodRankings(
    overviewPeriod: OverviewPeriod,
    data: Dashboard?,
    history: History?,
    dimension: RankDimension,
    byCost: Boolean,
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    routeRuntime: ModelRouteRuntime = ModelRouteRuntime.DISABLED,
    today: LocalDate = LocalDate.now(),
    pricingRuntime: ModelPricingRuntime = ModelPricingRuntime.DISABLED
): List<RankRow> {
    if (dimension == RankDimension.TOOLS || (!routeRuntime.isActive && !pricingRuntime.isActive)) {
        val period = resolveRankingPeriodJson(overviewPeriod, data, history, today)
        val breakdownMap = history?.breakdownMapForPeriod(
            overviewPeriod = overviewPeriod,
            models = dimension != RankDimension.TOOLS,
            today = today
        ).orEmpty()
        return period.rankings(dimension, byCost, modelAliases, breakdownMap)
    }

    val buckets = LinkedHashMap<Pair<String, Boolean>, MutableModelAcc>()
    fun recordResolved(
        displayName: String,
        preserveExact: Boolean,
        tokens: Long?,
        cost: Double?,
        unpriced: Long?,
        breakdown: TokenBreakdown?,
        provenanceName: String?,
        vendorId: String?,
        costEstimated: Boolean = false
    ) {
        val acc = buckets.getOrPut(displayName to preserveExact) {
            MutableModelAcc(displayName, preserveExact, vendorId)
        }
        acc.add(tokens, cost, unpriced, breakdown, provenanceName, vendorId, costEstimated)
    }

    val statsToday = statsTodayHistoryDay(data, today)
    val nativeIdx = overviewPeriod.statsPeriodIndex

    if (nativeIdx == null) {
        // Rolling periods (LAST_7D / LAST_30D): resolve directly day-by-day
        val windowDays = overviewPeriod.rollingDays ?: 7
        val baseDays = history?.recent(windowDays, today) ?: List(windowDays) { offset ->
            HistoryDay(today.minusDays((windowDays - 1 - offset).toLong()), null, null, null)
        }
        for (rawDay in baseDays) {
            val day = reconcileDayWithStatsToday(rawDay, statsToday, today)
            for ((rawName, entry) in day.perModel) {
                val match = routeRuntime.resolve(rawName, day.date, modelAliases)
                val tb = entry.toTokenBreakdown()
                val display = match?.displayLabel() ?: rawName
                val pricingCanonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
                val delta = estimateUnpricedDelta(pricingCanonical, rawName, entry.tokens, entry.cost, null, tb, pricingRuntime)
                val effCost = if (delta.addedCostUsd > 0.0 || delta.coveredTokens > 0L) (entry.cost ?: 0.0) + delta.addedCostUsd else entry.cost
                val isEst = delta.coveredTokens > 0L
                if (match == null) {
                    recordResolved(rawName, false, entry.tokens, effCost, null, tb, null, null, isEst)
                } else {
                    recordResolved(
                        displayName = display,
                        preserveExact = !match.isMapped,
                        tokens = entry.tokens,
                        cost = effCost,
                        unpriced = null,
                        breakdown = tb,
                        provenanceName = match.provenanceLabel(),
                        vendorId = match.resolvedVendor,
                        costEstimated = isEst
                    )
                }
            }
        }
    } else if (overviewPeriod == OverviewPeriod.TODAY) {
        val periodJson = data?.period("today")
        val breakdownMap = history?.breakdownMapForPeriod(OverviewPeriod.TODAY, models = true, today = today).orEmpty()
        val totals = periodJson?.optJSONObject("models")
        val costs = periodJson?.optJSONObject("modelCosts")
        val unpricedObj = periodJson?.optJSONObject("modelUnpricedTokens")
        val names = (totals?.keys()?.asSequence().orEmpty() + costs?.keys()?.asSequence().orEmpty()).toSet()
        for (rawName in names) {
            val t = totals.count(rawName)
            val c = costs.amount(rawName)
            val u = unpricedObj.count(rawName)
            val tb = breakdownMap[rawName]
            val match = routeRuntime.resolve(rawName, today, modelAliases)
            val display = match?.displayLabel() ?: rawName
            val pricingCanonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
            val delta = estimateUnpricedDelta(pricingCanonical, rawName, t, c, u, tb, pricingRuntime)
            val effCost = if (delta.coveredTokens > 0L) (c ?: 0.0) + delta.addedCostUsd else c
            val effUnpriced = u?.let { (it - delta.coveredTokens).coerceAtLeast(0L) }
            val isEst = delta.coveredTokens > 0L
            if (match == null) {
                recordResolved(rawName, false, t, effCost, effUnpriced, tb, null, null, isEst)
            } else {
                recordResolved(
                    displayName = display,
                    preserveExact = !match.isMapped,
                    tokens = t,
                    cost = effCost,
                    unpriced = effUnpriced,
                    breakdown = tb,
                    provenanceName = match.provenanceLabel(),
                    vendorId = match.resolvedVendor,
                    costEstimated = isEst
                )
            }
        }
    } else {
        // MONTH / ALL_TIME: keep non-routed Hub-priced models verbatim, split routed or unpriced models day-by-day
        val periodJson = data?.period(periodKeys[nativeIdx])
        val breakdownMap = history?.breakdownMapForPeriod(overviewPeriod, models = true, today = today).orEmpty()
        val totals = periodJson?.optJSONObject("models")
        val costs = periodJson?.optJSONObject("modelCosts")
        val unpricedObj = periodJson?.optJSONObject("modelUnpricedTokens")
        val names = (totals?.keys()?.asSequence().orEmpty() + costs?.keys()?.asSequence().orEmpty()).toSet()

        val rawDays = when (overviewPeriod) {
            OverviewPeriod.MONTH -> history?.currentMonthDays(today).orEmpty()
            else -> {
                val all = history?.allDays().orEmpty()
                if (statsToday != null && all.none { it.date == today }) all + statsToday else all
            }
        }
        val reconciledDays = rawDays.map { reconcileDayWithStatsToday(it, statsToday, today) }

        for (rawName in names) {
            val pTokens = totals.count(rawName)
            val pCost = costs.amount(rawName)
            val pUnpriced = unpricedObj.count(rawName)
            val pBreakdown = breakdownMap[rawName]
            val isRouted = routeRuntime.isActive &&
                !modelAliases.hasExplicitGroupForRaw(rawName) &&
                routeRuntime.catalog.matchesRoutedModel(rawName)
            val needsPricingFallback = pricingRuntime.isActive &&
                (pCost == null || pCost <= 0.0 || (pUnpriced ?: 0L) > 0L)

            if (!isRouted && !needsPricingFallback) {
                recordResolved(rawName, false, pTokens, pCost, pUnpriced, pBreakdown, null, null)
                continue
            }

            if (!isRouted) {
                // Non-routed model with unpriced usage: estimate unpriced days individually + any remaining partial unpriced tokens
                val pricingCanonical = modelAliases.canonicalNameForPricing(rawName)
                val dayHits = reconciledDays.mapNotNull { d -> d.perModel[rawName]?.let { d.date to it } }
                var addedEst = 0.0
                var coveredTokens = 0L
                if (dayHits.isNotEmpty()) {
                    for ((_, entry) in dayHits) {
                        if (entry.cost != null && entry.cost > 0.0) continue
                        val d = estimateUnpricedDelta(pricingCanonical, rawName, entry.tokens, entry.cost, null, entry.toTokenBreakdown(), pricingRuntime)
                        addedEst += d.addedCostUsd
                        coveredTokens += d.coveredTokens
                    }
                    val remUnpriced = (pUnpriced ?: 0L) - coveredTokens
                    if (remUnpriced > 0L && pCost != null && pCost > 0.0) {
                        val d = estimateUnpricedDelta(pricingCanonical, rawName, pTokens, pCost, remUnpriced, pBreakdown, pricingRuntime)
                        addedEst += d.addedCostUsd
                        coveredTokens += d.coveredTokens
                    }
                } else {
                    val d = estimateUnpricedDelta(pricingCanonical, rawName, pTokens, pCost, pUnpriced, pBreakdown, pricingRuntime)
                    addedEst = d.addedCostUsd
                    coveredTokens = d.coveredTokens
                }
                val effCost = if (coveredTokens > 0L) (pCost ?: 0.0) + addedEst else pCost
                val effUnpriced = pUnpriced?.let { (it - coveredTokens).coerceAtLeast(0L) }
                recordResolved(rawName, false, pTokens, effCost, effUnpriced, pBreakdown, null, null, coveredTokens > 0L)
                continue
            }

            val dayHits = reconciledDays.mapNotNull { d -> d.perModel[rawName]?.let { d.date to it } }
            if (dayHits.isEmpty()) {
                val fallbackMatch = if (overviewPeriod == OverviewPeriod.MONTH) {
                    routeRuntime.resolve(rawName, today, modelAliases)
                } else {
                    routeRuntime.resolve(rawName, LocalDate.MIN, modelAliases)
                }
                val display = fallbackMatch?.displayLabel() ?: rawName
                val pricingCanonical = fallbackMatch?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
                val d = estimateUnpricedDelta(pricingCanonical, rawName, pTokens, pCost, pUnpriced, pBreakdown, pricingRuntime)
                val effCost = if (d.coveredTokens > 0L) (pCost ?: 0.0) + d.addedCostUsd else pCost
                val effUnpriced = pUnpriced?.let { (it - d.coveredTokens).coerceAtLeast(0L) }
                if (fallbackMatch == null) {
                    recordResolved(rawName, false, pTokens, effCost, effUnpriced, pBreakdown, null, null, d.coveredTokens > 0L)
                } else {
                    recordResolved(
                        displayName = display,
                        preserveExact = !fallbackMatch.isMapped,
                        tokens = pTokens,
                        cost = effCost,
                        unpriced = effUnpriced,
                        breakdown = pBreakdown,
                        provenanceName = fallbackMatch.provenanceLabel(),
                        vendorId = fallbackMatch.resolvedVendor,
                        costEstimated = d.coveredTokens > 0L
                    )
                }
                continue
            }

            var dailyTokenSum = 0L
            var dailyHubCostSum = 0.0
            var hasDailyHubCost = false
            var coveredUnpriced = 0L
            for ((date, entry) in dayHits) {
                entry.tokens?.let { dailyTokenSum += it }
                entry.cost?.let {
                    dailyHubCostSum += it
                    hasDailyHubCost = true
                }
                val match = routeRuntime.resolve(rawName, date, modelAliases)
                val tb = entry.toTokenBreakdown()
                val display = match?.displayLabel() ?: rawName
                val pricingCanonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
                val d = estimateUnpricedDelta(pricingCanonical, rawName, entry.tokens, entry.cost, null, tb, pricingRuntime)
                val effCost = if (d.coveredTokens > 0L) (entry.cost ?: 0.0) + d.addedCostUsd else entry.cost
                coveredUnpriced += d.coveredTokens
                if (match == null) {
                    recordResolved(rawName, false, entry.tokens, effCost, null, tb, null, null, d.coveredTokens > 0L)
                } else {
                    recordResolved(
                        displayName = display,
                        preserveExact = !match.isMapped,
                        tokens = entry.tokens,
                        cost = effCost,
                        unpriced = null,
                        breakdown = tb,
                        provenanceName = match.provenanceLabel(),
                        vendorId = match.resolvedVendor,
                        costEstimated = d.coveredTokens > 0L
                    )
                }
            }

            // Preserve any pre-history residual (e.g. ALL_TIME usage older than cached 370-day daily window)
            val remTokens = if (pTokens != null && pTokens > dailyTokenSum) pTokens - dailyTokenSum else null
            val remCost = if (pCost != null && (!hasDailyHubCost || pCost - dailyHubCostSum > 1e-6)) {
                (pCost - if (hasDailyHubCost) dailyHubCostSum else 0.0).coerceAtLeast(0.0)
            } else {
                null
            }
            if (remTokens != null || (remCost != null && remCost > 1e-6)) {
                val unmapped = routeRuntime.resolve(rawName, LocalDate.MIN, modelAliases)
                recordResolved(
                    displayName = unmapped?.displayLabel() ?: rawName,
                    preserveExact = unmapped != null,
                    tokens = remTokens,
                    cost = remCost,
                    unpriced = pUnpriced?.let { (it - coveredUnpriced).coerceAtLeast(0L) },
                    breakdown = null,
                    provenanceName = rawName,
                    vendorId = null
                )
            }
        }
    }

    val rawRows = buckets.values.map { it.toRankRow(byCost) }
        .filter { hasMeaningfulUsage(it.tokens, it.cost) }
    val sorted = if (byCost) {
        rawRows.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
    } else {
        rawRows.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
    }
    return when (dimension) {
        RankDimension.TOOLS -> sorted
        RankDimension.MODELS -> if (modelAliases.isEnabled) modelAliases.mergeRankRows(sorted, byCost) else sorted
        RankDimension.VENDORS -> modelAliases.groupRankRowsByVendor(sorted, byCost)
    }
}

internal data class DevicePeriodMetrics(
    val tokens: Long?,
    val costUsd: Double?,
    val unpricedTokens: Long,
    val costEstimated: Boolean = false,
    val periodStale: Boolean = false
)

internal fun resolveDevicePeriodMetrics(
    device: JSONObject,
    overviewPeriod: OverviewPeriod,
    deviceHistory: DeviceHistory?,
    today: LocalDate = LocalDate.now(),
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    routeRuntime: ModelRouteRuntime = ModelRouteRuntime.DISABLED,
    pricingRuntime: ModelPricingRuntime = ModelPricingRuntime.DISABLED,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
): DevicePeriodMetrics {
    val deviceId = device.label("deviceId") ?: device.label("hostname")
    val devHist = deviceHistory?.historyFor(deviceId)
    val devDash = if (pricingRuntime.isActive) {
        DeviceHistory.dashboardFor(device, deviceHistory, deviceId, today, zone)
    } else {
        null
    }
    val fallback = if (pricingRuntime.isActive && devHist != null) {
        estimatePeriodCostDelta(overviewPeriod, devDash, devHist, modelAliases, routeRuntime, pricingRuntime, today)
    } else {
        FallbackCostDelta.ZERO
    }

    val nativeIdx = overviewPeriod.statsPeriodIndex
    if (nativeIdx != null) {
        val periodKey = periodKeys[nativeIdx]
        if (!DeviceHistory.isPeriodFresh(device, periodKey, today, zone)) {
            if (overviewPeriod == OverviewPeriod.TODAY) {
                val day = devHist?.day(today)
                if (day != null && (day.tokens != null || day.cost != null)) {
                    val dayDelta = if (pricingRuntime.isActive) {
                        estimateDayCostDelta(day, modelAliases, routeRuntime, pricingRuntime)
                    } else {
                        FallbackCostDelta.ZERO
                    }
                    val finalCost = if (dayDelta.addedCostUsd > 0.0) (day.cost ?: 0.0) + dayDelta.addedCostUsd else day.cost
                    return DevicePeriodMetrics(
                        tokens = day.tokens,
                        costUsd = finalCost,
                        unpricedTokens = ((day.unpriced ?: 0L) - dayDelta.coveredTokens).coerceAtLeast(0L),
                        costEstimated = dayDelta.addedCostUsd > 0.0
                    )
                }
            } else if (overviewPeriod == OverviewPeriod.MONTH) {
                val monthDays = devHist?.currentMonthDays(today).orEmpty().filter { it.tokens != null || it.cost != null }
                if (monthDays.isNotEmpty()) {
                    val hasT = monthDays.any { it.tokens != null }
                    val hasC = monthDays.any { it.cost != null }
                    val baseCost = if (hasC) monthDays.sumOf { it.cost ?: 0.0 } else null
                    val baseUnpriced = monthDays.sumOf { it.unpriced ?: 0L }
                    val finalCost = if (fallback.addedCostUsd > 0.0) (baseCost ?: 0.0) + fallback.addedCostUsd else baseCost
                    return DevicePeriodMetrics(
                        tokens = if (hasT) monthDays.sumOf { it.tokens ?: 0L } else null,
                        costUsd = finalCost,
                        unpricedTokens = (baseUnpriced - fallback.coveredTokens).coerceAtLeast(0L),
                        costEstimated = fallback.addedCostUsd > 0.0
                    )
                }
            }
            return DevicePeriodMetrics(
                tokens = null,
                costUsd = null,
                unpricedTokens = 0L,
                costEstimated = false,
                periodStale = true
            )
        }
        val period = device.optJSONObject("periods")?.optJSONObject(periodKey)
        val baseCost = period.amount("costUsd")
        val baseUnpriced = period.count("unpricedTokens") ?: 0L
        return DevicePeriodMetrics(
            tokens = period.count("totalTokens"),
            costUsd = if (fallback.addedCostUsd > 0.0) (baseCost ?: 0.0) + fallback.addedCostUsd else baseCost,
            unpricedTokens = (baseUnpriced - fallback.coveredTokens).coerceAtLeast(0L),
            costEstimated = fallback.addedCostUsd > 0.0
        )
    }

    val windowDays = overviewPeriod.rollingDays ?: 7
    val todayStats = if (DeviceHistory.isPeriodFresh(device, "today", today, zone)) {
        device.optJSONObject("periods")?.optJSONObject("today")
    } else {
        null
    }
    val todayStatsTokens = todayStats.count("totalTokens")
    val todayStatsCost = todayStats.amount("costUsd")
    val todayStatsUnpriced = todayStats.count("unpricedTokens")

    val baseDays = if (deviceHistory != null && deviceHistory.hasDevice(deviceId)) {
        deviceHistory.recent(deviceId, windowDays, today)
    } else {
        List(windowDays) { offset ->
            HistoryDay(today.minusDays((windowDays - 1 - offset).toLong()), null, null, null)
        }
    }

    var tokenSum = 0L
    var hasTokens = false
    var costSum = 0.0
    var hasCost = false
    var unpricedSum = 0L

    for (day in baseDays) {
        val useStatsToday = day.date == today && todayStatsTokens != null &&
            (day.tokens == null || todayStatsTokens > day.tokens)
        val t = if (useStatsToday) todayStatsTokens else day.tokens
        val c = if (useStatsToday) (todayStatsCost ?: day.cost) else day.cost
        val u = if (useStatsToday) (todayStatsUnpriced ?: day.unpriced) else day.unpriced

        if (t != null) {
            hasTokens = true
            tokenSum += t
        }
        if (c != null) {
            hasCost = true
            costSum += c
        }
        if (u != null) {
            unpricedSum += u
        }
    }

    val finalCost = when {
        fallback.addedCostUsd > 0.0 -> (if (hasCost) costSum else 0.0) + fallback.addedCostUsd
        hasCost -> costSum
        else -> null
    }
    return DevicePeriodMetrics(
        tokens = if (hasTokens) tokenSum else null,
        costUsd = finalCost,
        unpricedTokens = (unpricedSum - fallback.coveredTokens).coerceAtLeast(0L),
        costEstimated = fallback.addedCostUsd > 0.0
    )
}

internal data class TrendPoint(
    val key: String,
    val shortLabel: String,
    val tokens: Long?,
    val costUsd: Double?,
    val unpriced: Long?,
    val perModel: Map<String, BreakdownEntry>,
    val breakdown: TokenBreakdown? = null
)

internal data class TrendSeries(
    val period: OverviewPeriod,
    val points: List<TrendPoint>,
    val totalLabel: String,
    val averageLabel: String,
    val activeUnit: String,
    val detailHeading: String,
    val isMonthly: Boolean
)

private fun addBreakdownEntries(a: BreakdownEntry, b: BreakdownEntry): BreakdownEntry {
    fun sumOpt(x: Long?, y: Long?): Long? = if (x != null || y != null) (x ?: 0L) + (y ?: 0L) else null
    return BreakdownEntry(
        tokens = sumOpt(a.tokens, b.tokens),
        cost = if (a.cost != null || b.cost != null) (a.cost ?: 0.0) + (b.cost ?: 0.0) else null,
        outputTokens = sumOpt(a.outputTokens, b.outputTokens),
        cacheReadTokens = sumOpt(a.cacheReadTokens, b.cacheReadTokens),
        cacheWriteTokens = sumOpt(a.cacheWriteTokens, b.cacheWriteTokens),
        unclassifiedTokens = sumOpt(a.unclassifiedTokens, b.unclassifiedTokens)
    )
}

internal fun resolvePerModelForDate(
    perModel: Map<String, BreakdownEntry>,
    date: LocalDate,
    routeRuntime: ModelRouteRuntime,
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    pricingRuntime: ModelPricingRuntime = ModelPricingRuntime.DISABLED
): Map<String, BreakdownEntry> {
    if ((!routeRuntime.isActive && !pricingRuntime.isActive) || perModel.isEmpty()) return perModel
    val out = LinkedHashMap<String, BreakdownEntry>(perModel.size)
    for ((rawName, entry) in perModel) {
        val match = routeRuntime.resolve(rawName, date, modelAliases)
        val key = match?.displayLabel() ?: rawName
        val pricingCanonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
        val d = estimateUnpricedDelta(pricingCanonical, rawName, entry.tokens, entry.cost, null, entry.toTokenBreakdown(), pricingRuntime)
        val effEntry = if (d.coveredTokens > 0L) entry.copy(cost = (entry.cost ?: 0.0) + d.addedCostUsd) else entry
        out[key] = out[key]?.let { addBreakdownEntries(it, effEntry) } ?: effEntry
    }
    return out
}

private fun resolveMonthPerModel(
    month: HistoryMonth,
    history: History?,
    routeRuntime: ModelRouteRuntime,
    modelAliases: ModelAliasConfig,
    pricingRuntime: ModelPricingRuntime,
    today: LocalDate
): Map<String, BreakdownEntry> {
    if ((!routeRuntime.isActive && !pricingRuntime.isActive) || month.perModel.isEmpty()) return month.perModel
    val monthDays = history?.daysInMonth(month.month).orEmpty()
    val out = LinkedHashMap<String, BreakdownEntry>(month.perModel.size)
    for ((rawName, entry) in month.perModel) {
        val isRouted = routeRuntime.isActive &&
            !modelAliases.hasExplicitGroupForRaw(rawName) &&
            routeRuntime.catalog.matchesRoutedModel(rawName)
        val dayHits = monthDays.mapNotNull { d -> d.perModel[rawName]?.let { d.date to it } }
        if (isRouted && dayHits.isNotEmpty()) {
            for ((date, dayEntry) in dayHits) {
                val match = routeRuntime.resolve(rawName, date, modelAliases)
                val key = match?.displayLabel() ?: rawName
                val pricingCanonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
                val d = estimateUnpricedDelta(pricingCanonical, rawName, dayEntry.tokens, dayEntry.cost, null, dayEntry.toTokenBreakdown(), pricingRuntime)
                val eff = if (d.coveredTokens > 0L) dayEntry.copy(cost = (dayEntry.cost ?: 0.0) + d.addedCostUsd) else dayEntry
                out[key] = out[key]?.let { addBreakdownEntries(it, eff) } ?: eff
            }
        } else if (isRouted) {
            val match = routeRuntime.resolveForMonthFallback(rawName, month.month, modelAliases, today)
            val key = match?.displayLabel() ?: rawName
            val pricingCanonical = match?.displayLabel() ?: modelAliases.canonicalNameForPricing(rawName)
            val d = estimateUnpricedDelta(pricingCanonical, rawName, entry.tokens, entry.cost, null, entry.toTokenBreakdown(), pricingRuntime)
            val eff = if (d.coveredTokens > 0L) entry.copy(cost = (entry.cost ?: 0.0) + d.addedCostUsd) else entry
            out[key] = out[key]?.let { addBreakdownEntries(it, eff) } ?: eff
        } else if (pricingRuntime.isActive && (entry.cost == null || entry.cost <= 0.0)) {
            val pricingCanonical = modelAliases.canonicalNameForPricing(rawName)
            var added = 0.0
            if (dayHits.isNotEmpty()) {
                for ((_, dayEntry) in dayHits) {
                    val d = estimateUnpricedDelta(pricingCanonical, rawName, dayEntry.tokens, dayEntry.cost, null, dayEntry.toTokenBreakdown(), pricingRuntime)
                    added += d.addedCostUsd
                }
            } else {
                added = estimateUnpricedDelta(pricingCanonical, rawName, entry.tokens, entry.cost, null, entry.toTokenBreakdown(), pricingRuntime).addedCostUsd
            }
            val eff = if (added > 0.0) entry.copy(cost = (entry.cost ?: 0.0) + added) else entry
            out[rawName] = out[rawName]?.let { addBreakdownEntries(it, eff) } ?: eff
        } else {
            out[rawName] = out[rawName]?.let { addBreakdownEntries(it, entry) } ?: entry
        }
    }
    return out
}

internal fun buildTrendSeries(
    trendPeriod: OverviewPeriod,
    history: History?,
    today: LocalDate = LocalDate.now(),
    routeRuntime: ModelRouteRuntime = ModelRouteRuntime.DISABLED,
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    pricingRuntime: ModelPricingRuntime = ModelPricingRuntime.DISABLED
): TrendSeries = when (trendPeriod) {
    OverviewPeriod.ALL_TIME -> {
        val months = history?.recentMonths(12, YearMonth.from(today)).orEmpty()
        TrendSeries(
            period = trendPeriod,
            points = months.map { m ->
                val monthDelta = if (pricingRuntime.isActive && history != null) {
                    var sum = 0.0
                    for (d in history.daysInMonth(m.month)) {
                        sum += estimateDayCostDelta(d, modelAliases, routeRuntime, pricingRuntime).addedCostUsd
                    }
                    sum
                } else 0.0
                TrendPoint(
                    key = m.month.toString(),
                    shortLabel = m.month.toString().takeLast(5),
                    tokens = m.tokens,
                    costUsd = if (monthDelta > 0.0) (m.cost ?: 0.0) + monthDelta else m.cost,
                    unpriced = null,
                    perModel = resolveMonthPerModel(m, history, routeRuntime, modelAliases, pricingRuntime, today),
                    breakdown = m.breakdown
                )
            },
            totalLabel = "近 ${months.size.coerceAtLeast(1)} 月总计",
            averageLabel = "活跃月均",
            activeUnit = "月",
            detailHeading = "月度明细",
            isMonthly = true
        )
    }
    OverviewPeriod.MONTH -> {
        val days = history?.currentMonthDays(today).orEmpty()
        TrendSeries(
            period = trendPeriod,
            points = days.map { d ->
                val delta = estimateDayCostDelta(d, modelAliases, routeRuntime, pricingRuntime)
                TrendPoint(
                    key = d.date.toString(),
                    shortLabel = d.date.toString().takeLast(5),
                    tokens = d.tokens,
                    costUsd = if (delta.addedCostUsd > 0.0) (d.cost ?: 0.0) + delta.addedCostUsd else d.cost,
                    unpriced = d.unpriced?.let { (it - delta.coveredTokens).coerceAtLeast(0L) },
                    perModel = resolvePerModelForDate(d.perModel, d.date, routeRuntime, modelAliases, pricingRuntime),
                    breakdown = d.toTokenBreakdown()
                )
            },
            totalLabel = "本月总计",
            averageLabel = "活跃日均",
            activeUnit = "天",
            detailHeading = "本月每日明细",
            isMonthly = false
        )
    }
    else -> {
        val len = trendPeriod.rollingDays ?: 7
        val days = history?.recent(len, today).orEmpty()
        TrendSeries(
            period = trendPeriod,
            points = days.map { d ->
                val delta = estimateDayCostDelta(d, modelAliases, routeRuntime, pricingRuntime)
                TrendPoint(
                    key = d.date.toString(),
                    shortLabel = d.date.toString().takeLast(5),
                    tokens = d.tokens,
                    costUsd = if (delta.addedCostUsd > 0.0) (d.cost ?: 0.0) + delta.addedCostUsd else d.cost,
                    unpriced = d.unpriced?.let { (it - delta.coveredTokens).coerceAtLeast(0L) },
                    perModel = resolvePerModelForDate(d.perModel, d.date, routeRuntime, modelAliases, pricingRuntime),
                    breakdown = d.toTokenBreakdown()
                )
            },
            totalLabel = "$len 天总计",
            averageLabel = "活跃日均",
            activeUnit = "天",
            detailHeading = "每日明细",
            isMonthly = false
        )
    }
}

internal fun summarizeTrendSeries(points: List<TrendPoint>, byCost: Boolean): HistorySummary {
    var total = 0.0
    var hasPrimary = false
    var costSum = 0.0
    var hasCost = false
    var active = 0
    var peakIndex = -1
    var peakValue = -1.0
    var lastActive = -1

    points.forEachIndexed { idx, p ->
        val primary = if (byCost) p.costUsd else p.tokens?.toDouble()
        if (p.costUsd != null) {
            hasCost = true
            costSum += p.costUsd
        }
        if (primary != null) {
            hasPrimary = true
            total += primary
            if (primary > 0.0) active++
            lastActive = idx
            if (primary > peakValue) {
                peakValue = primary
                peakIndex = idx
            }
        }
    }

    return HistorySummary(
        total = if (hasPrimary) total else null,
        totalCost = if (hasCost) costSum else null,
        activeDays = active,
        dailyAverage = if (active > 0) total / active else null,
        peakIndex = peakIndex,
        defaultSelectedIndex = lastActive
    )
}

internal data class OverviewTrendModel(
    val title: String,
    val badgeText: String?,
    val badgeAccent: Boolean,
    val values: List<Double?>,
    val highlightIndex: Int?,
    val averageValue: Double?,
    val startLabel: String?,
    val centerSummary: String?,
    val endLabel: String?,
    val targetTrendPeriod: OverviewPeriod
) {
    val hasData: Boolean
        get() = values.any { it != null && it > 0.0 }
}

internal fun buildOverviewTrend(
    overviewPeriod: OverviewPeriod,
    data: Dashboard?,
    history: History?,
    today: LocalDate = LocalDate.now()
): OverviewTrendModel {
    val statsToday = statsTodayHistoryDay(data, today)

    fun reconcileDays(days: List<HistoryDay>): List<HistoryDay> = days.map { day ->
        if (day.date == today && statsToday?.tokens != null &&
            (day.tokens == null || statsToday.tokens > day.tokens)
        ) {
            day.copy(
                tokens = statsToday.tokens,
                cost = statsToday.cost ?: day.cost,
                unpriced = statsToday.unpriced ?: day.unpriced
            )
        } else {
            day
        }
    }

    fun formatSignedDelta(prefix: String, current: Double, baseline: Double): String {
        val pct = (((current - baseline) / baseline) * 100.0).roundToInt()
        return when {
            pct == 0 -> "$prefix 持平"
            pct > 0 -> "$prefix +$pct%"
            else -> "$prefix $pct%"
        }
    }

    return when (overviewPeriod) {
        OverviewPeriod.TODAY -> {
            val days = reconcileDays(history?.recent(7, today).orEmpty())
            val values = days.map { it.tokens?.toDouble() }
            val activeVals = values.filterNotNull().filter { it > 0.0 }
            val avg = activeVals.takeIf { it.isNotEmpty() }?.average()
            val todayTokens = days.lastOrNull()?.tokens
            val yesterdayTokens = days.getOrNull(days.lastIndex - 1)?.tokens
            val badge = when {
                todayTokens != null && yesterdayTokens != null && yesterdayTokens > 0L ->
                    formatSignedDelta("较昨日", todayTokens.toDouble(), yesterdayTokens.toDouble())
                todayTokens != null && avg != null && avg > 0.0 ->
                    formatSignedDelta("较7日均", todayTokens.toDouble(), avg)
                else -> null
            }
            val center = when {
                yesterdayTokens != null && avg != null ->
                    "昨日 ${formatTokens(yesterdayTokens, compact = true)} · 均 ${formatTokens(avg.roundToLong(), compact = true)}"
                avg != null ->
                    "7 日均 ${formatTokens(avg.roundToLong(), compact = true)}"
                else -> null
            }
            OverviewTrendModel(
                title = "今日对比 · 近 7 天",
                badgeText = badge,
                badgeAccent = true,
                values = values,
                highlightIndex = values.lastIndex.takeIf { it >= 0 },
                averageValue = avg,
                startLabel = days.firstOrNull()?.date?.toString()?.takeLast(5),
                centerSummary = center,
                endLabel = if (days.size > 1) "今日" else null,
                targetTrendPeriod = OverviewPeriod.LAST_7D
            )
        }
        OverviewPeriod.ALL_TIME -> {
            val currentYm = YearMonth.from(today)
            val statsMonthTokens = data?.period("month").count("totalTokens")
            val months = history?.recentMonths(12, currentYm).orEmpty().map { m ->
                if (m.month == currentYm && statsMonthTokens != null &&
                    (m.tokens == null || statsMonthTokens > m.tokens)
                ) {
                    m.copy(tokens = statsMonthTokens)
                } else {
                    m
                }
            }
            val values = months.map { it.tokens?.toDouble() }
            val activeVals = values.filterNotNull().filter { it > 0.0 }
            val avg = activeVals.takeIf { it.isNotEmpty() }?.average()
            val peakIdx = values.indices.filter { (values[it] ?: -1.0) > 0.0 }.maxByOrNull { values[it] ?: -1.0 }
            val badge = peakIdx?.let { idx ->
                val m = months[idx]
                "峰值 ${m.month.toString().takeLast(5)} · ${formatTokens(m.tokens, compact = true)}"
            }
            OverviewTrendModel(
                title = "月度走势",
                badgeText = badge,
                badgeAccent = false,
                values = values,
                highlightIndex = peakIdx,
                averageValue = avg,
                startLabel = months.firstOrNull()?.month?.toString()?.takeLast(5),
                centerSummary = avg?.let { "近 ${months.size} 月 · 月均 ${formatTokens(it.roundToLong(), compact = true)}" },
                endLabel = if (months.size > 1) months.last().month.toString().takeLast(5) else null,
                targetTrendPeriod = OverviewPeriod.ALL_TIME
            )
        }
        OverviewPeriod.MONTH, OverviewPeriod.LAST_7D, OverviewPeriod.LAST_30D -> {
            val rawDays = when (overviewPeriod) {
                OverviewPeriod.MONTH -> history?.currentMonthDays(today).orEmpty()
                else -> history?.recent(overviewPeriod.rollingDays ?: 7, today).orEmpty()
            }
            val days = reconcileDays(rawDays)
            val values = days.map { it.tokens?.toDouble() }
            val activeVals = values.filterNotNull().filter { it > 0.0 }
            val avg = activeVals.takeIf { it.isNotEmpty() }?.average()
            val peakIdx = values.indices.filter { (values[it] ?: -1.0) > 0.0 }.maxByOrNull { values[it] ?: -1.0 }
            val badge = peakIdx?.let { idx ->
                val d = days[idx]
                "峰值 ${d.date.toString().takeLast(5)} · ${formatTokens(d.tokens, compact = true)}"
            }
            val title = when (overviewPeriod) {
                OverviewPeriod.MONTH -> "本月走势"
                OverviewPeriod.LAST_30D -> "近 30 天走势"
                else -> "近 7 天走势"
            }
            OverviewTrendModel(
                title = title,
                badgeText = badge,
                badgeAccent = false,
                values = values,
                highlightIndex = peakIdx,
                averageValue = avg,
                startLabel = days.firstOrNull()?.date?.toString()?.takeLast(5),
                centerSummary = avg?.let { "日均 ${formatTokens(it.roundToLong(), compact = true)}" },
                endLabel = if (days.size > 1) days.last().date.toString().takeLast(5) else null,
                targetTrendPeriod = overviewPeriod
            )
        }
    }
}
