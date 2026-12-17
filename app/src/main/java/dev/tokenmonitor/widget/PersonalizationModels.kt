package dev.tokenmonitor.widget

internal const val DEFAULT_CNY_RATE = 7.25
internal const val MIN_VALID_CNY_RATE = 1.0
internal const val MAX_VALID_CNY_RATE = 50.0
internal const val EXCHANGE_RATE_TTL_MS = 24L * 60L * 60L * 1000L

internal enum class CurrencyMode(val key: String, val shortLabel: String, val displayName: String, val symbol: String) {
    USD("usd", "USD ($)", "美元 USD ($)", "$"),
    CNY("cny", "CNY (¥)", "人民币 CNY (¥)", "¥");

    companion object {
        fun fromKey(key: String?): CurrencyMode = entries.firstOrNull { it.key == key } ?: USD
    }
}

internal data class CurrencyConfig(
    val mode: CurrencyMode = CurrencyMode.USD,
    val cnyRate: Double = DEFAULT_CNY_RATE
) {
    fun convertFromUsd(usd: Double): Double = if (mode == CurrencyMode.CNY) usd * effectiveRate else usd

    val effectiveRate: Double
        get() = cnyRate.takeIf { it.isFinite() && it in MIN_VALID_CNY_RATE..MAX_VALID_CNY_RATE } ?: DEFAULT_CNY_RATE

    companion object {
        val USD_DEFAULT = CurrencyConfig(CurrencyMode.USD, DEFAULT_CNY_RATE)
    }
}

internal fun parseValidCnyRate(raw: String?): Double? =
    raw?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it in MIN_VALID_CNY_RATE..MAX_VALID_CNY_RATE }

internal fun resolveEffectiveCnyRate(manualRate: Double?, cachedRate: Double?): Double =
    manualRate?.takeIf { it.isFinite() && it in MIN_VALID_CNY_RATE..MAX_VALID_CNY_RATE }
        ?: cachedRate?.takeIf { it.isFinite() && it in MIN_VALID_CNY_RATE..MAX_VALID_CNY_RATE }
        ?: DEFAULT_CNY_RATE

internal enum class TrendChartStyle(val key: String, val displayName: String) {
    BAR("bar", "柱状图"),
    LINE("line", "折线图");

    companion object {
        fun fromKey(key: String?): TrendChartStyle = entries.firstOrNull { it.key == key } ?: BAR
    }
}

internal enum class AppTab(
    val index: Int,
    val key: String,
    val label: String,
    val icon: UiIcon,
    val pageTitle: String,
    val required: Boolean = false
) {
    OVERVIEW(0, "overview", "总览", UiIcon.OVERVIEW, "Token Monitor", required = true),
    RANKING(1, "ranking", "排行", UiIcon.RANKING, "用量排行"),
    DEVICES(2, "devices", "设备", UiIcon.DEVICES, "设备明细"),
    QUOTA(3, "quota", "额度", UiIcon.QUOTA, "账号额度"),
    TREND(4, "trend", "趋势", UiIcon.TREND, "历史趋势");

    companion object {
        fun fromIndex(index: Int): AppTab = entries.firstOrNull { it.index == index } ?: OVERVIEW
    }
}

internal fun sanitizeEnabledPeriods(keys: Collection<String>?): List<OverviewPeriod> {
    if (keys == null) return OverviewPeriod.entries.toList()
    val set = keys.toSet()
    val filtered = OverviewPeriod.entries.filter { it.name in set }
    return filtered.ifEmpty { listOf(OverviewPeriod.TODAY) }
}

internal fun sanitizeEnabledTabs(keys: Collection<String>?): List<AppTab> {
    if (keys == null) return AppTab.entries.toList()
    val set = keys.toSet()
    return AppTab.entries.filter { it.required || it.key in set }
}

internal fun sanitizeWidgetPeriods(keys: Collection<String>?): List<OverviewPeriod> {
    if (keys == null) return listOf(OverviewPeriod.TODAY, OverviewPeriod.MONTH)
    val set = keys.toSet()
    val filtered = OverviewPeriod.entries.filter { it.name in set }.take(3)
    return filtered.ifEmpty { listOf(OverviewPeriod.TODAY) }
}

internal fun devicePeriodsFor(enabled: List<OverviewPeriod>): List<Int> {
    val native = enabled.mapNotNull { it.statsPeriodIndex }
    return native.ifEmpty { listOf(0, 1, 2) }
}

internal fun crossPeriodTargetIn(current: OverviewPeriod, enabled: List<OverviewPeriod>): OverviewPeriod? {
    if (enabled.size <= 1) return null
    val preferred = crossPeriodTarget(current)
    if (preferred in enabled && preferred != current) return preferred
    return enabled.firstOrNull { it != current }
}

internal fun widgetNeedsHistory(periods: List<OverviewPeriod>): Boolean =
    periods.any { it.rollingDays != null }

internal data class DailyModelSlice(
    val name: String,
    val tokens: Long?,
    val costUsd: Double?,
    val ratio: Float,
    val isOther: Boolean = false,
    val otherCount: Int = 0
)

internal fun trendPeriodsFor(enabled: List<OverviewPeriod>): List<OverviewPeriod> {
    val supported = enabled.filter { it != OverviewPeriod.TODAY }
    return supported.ifEmpty { listOf(OverviewPeriod.LAST_7D, OverviewPeriod.LAST_30D) }
}

internal fun summarizeDailyModels(
    day: HistoryDay,
    byCost: Boolean,
    topLimit: Int = 3
): List<DailyModelSlice> = summarizeModelsMap(
    perModel = day.perModel,
    totalTokens = day.tokens,
    totalCost = day.cost,
    byCost = byCost,
    topLimit = topLimit
)

internal fun summarizeModelsMap(
    perModel: Map<String, BreakdownEntry>,
    totalTokens: Long?,
    totalCost: Double?,
    byCost: Boolean,
    topLimit: Int = 3,
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED
): List<DailyModelSlice> {
    if (perModel.isEmpty()) return emptyList()
    val effective = if (modelAliases.isEnabled) modelAliases.mergeBreakdownMap(perModel) else perModel
    val entries = effective.entries
        .mapNotNull { (name, entry) ->
            val metric = if (byCost) entry.cost else entry.tokens?.toDouble()
            if (metric == null || metric <= 0.0) null else Triple(name, entry, metric)
        }
        .sortedWith(compareByDescending<Triple<String, BreakdownEntry, Double>> { it.third }.thenBy { it.first })

    if (entries.isEmpty()) return emptyList()

    val entriesSum = entries.sumOf { it.third }
    val dayMetric = if (byCost) totalCost else totalTokens?.toDouble()
    val total = maxOf(dayMetric ?: 0.0, entriesSum).coerceAtLeast(entriesSum)

    if (entries.size <= topLimit + 1) {
        return entries.map { (name, entry, metric) ->
            DailyModelSlice(
                name = name,
                tokens = entry.tokens,
                costUsd = entry.cost,
                ratio = shareRatio(metric, total),
                isOther = false
            )
        }
    }

    val top = entries.take(topLimit).map { (name, entry, metric) ->
        DailyModelSlice(
            name = name,
            tokens = entry.tokens,
            costUsd = entry.cost,
            ratio = shareRatio(metric, total),
            isOther = false
        )
    }
    val rest = entries.drop(topLimit)
    val restTokens = rest.mapNotNull { it.second.tokens }.takeIf { it.isNotEmpty() }?.sum()
    val restCost = rest.mapNotNull { it.second.cost }.takeIf { it.isNotEmpty() }?.sum()
    val restMetric = rest.sumOf { it.third }
    val other = DailyModelSlice(
        name = "其他（${rest.size} 个模型）",
        tokens = restTokens,
        costUsd = restCost,
        ratio = shareRatio(restMetric, total),
        isOther = true,
        otherCount = rest.size
    )
    return top + other
}
