package dev.tokenmonitor.widget

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

internal const val WIDGET_REFRESH_TIMEOUT_MS = 15_000L

internal enum class UsageSizeTier {
    MINI_1X1,
    STACKED_1X2,
    COMPACT_2X1,
    STACKED_2X2,
    STRIP_4X1,
    CARD_4X2,
    TALL_4X3
}

internal enum class QuotaSizeTier {
    STRIP_4X1,
    CARD_4X2,
    CARD_4X3
}

internal enum class WidgetMetricLevel {
    OK,
    WARN,
    ERROR,
    MUTED
}

internal enum class WidgetThemeMode(val key: String, val displayName: String) {
    FOLLOW_APP("follow", "跟随 App"),
    JADE("jade", "玉石森绿"),
    SWISS("swiss", "瑞士极简"),
    TERRACOTTA("terracotta", "暖陶纸韵"),
    ROSE("rose", "玫瑰雾粉"),
    SKY("sky", "海盐晴空"),
    OBSIDIAN("obsidian", "深空石墨"),
    AURORA("aurora", "极光紫夜"),
    OLED_GOLD("oled_gold", "黑金曜石");

    companion object {
        fun fromKey(key: String?): WidgetThemeMode = entries.firstOrNull { it.key == key } ?: FOLLOW_APP
    }
}

internal fun resolveWidgetTheme(appTheme: ThemeId, widgetTheme: WidgetThemeMode): ThemeId = when (widgetTheme) {
    WidgetThemeMode.FOLLOW_APP -> appTheme
    WidgetThemeMode.JADE -> ThemeId.JADE
    WidgetThemeMode.SWISS -> ThemeId.SWISS
    WidgetThemeMode.TERRACOTTA -> ThemeId.TERRACOTTA
    WidgetThemeMode.ROSE -> ThemeId.ROSE
    WidgetThemeMode.SKY -> ThemeId.SKY
    WidgetThemeMode.OBSIDIAN -> ThemeId.OBSIDIAN
    WidgetThemeMode.AURORA -> ThemeId.AURORA
    WidgetThemeMode.OLED_GOLD -> ThemeId.OLED_GOLD
}

internal data class PeriodSummary(
    val tokens: Long?,
    val costUsd: Double?
)

internal data class WidgetPeriodItem(
    val period: OverviewPeriod,
    val label: String,
    val tokens: Long?,
    val costUsd: Double?
)

internal data class UsageWidgetSnapshot(
    val isConfigured: Boolean,
    val today: PeriodSummary,
    val month: PeriodSummary,
    val allTime: PeriodSummary,
    val items: List<WidgetPeriodItem>,
    val updatedMillis: Long,
    val errorMessage: String,
    val isRefreshing: Boolean
)

internal data class QuotaWindowItem(
    val label: String,
    val remainingText: String,
    val ratio: Float?,
    val level: WidgetMetricLevel,
    val compactReset: String?
)

internal data class QuotaAccountCard(
    val title: String,
    val brand: BrandSpec,
    val planLabel: String?,
    val stale: Boolean,
    val windows: List<QuotaWindowItem>
)

internal data class QuotaWidgetSnapshot(
    val isConfigured: Boolean,
    val activeAccounts: List<QuotaAccountCard>,
    val inactiveCount: Int,
    val updatedMillis: Long,
    val errorMessage: String,
    val isRefreshing: Boolean
)

internal fun usageSizeTier(widthDp: Float, heightDp: Float): UsageSizeTier = when {
    widthDp < 115f && heightDp < 108f -> UsageSizeTier.MINI_1X1
    widthDp < 115f -> UsageSizeTier.STACKED_1X2
    widthDp < 220f && heightDp < 108f -> UsageSizeTier.COMPACT_2X1
    widthDp < 220f -> UsageSizeTier.STACKED_2X2
    heightDp < 108f -> UsageSizeTier.STRIP_4X1
    heightDp < 200f -> UsageSizeTier.CARD_4X2
    else -> UsageSizeTier.TALL_4X3
}

internal fun quotaSizeTier(heightDp: Float): QuotaSizeTier = when {
    heightDp < 108f -> QuotaSizeTier.STRIP_4X1
    heightDp < 200f -> QuotaSizeTier.CARD_4X2
    else -> QuotaSizeTier.CARD_4X3
}

internal fun formatCompactMoney(
    valueUsd: Double?,
    narrow: Boolean = false,
    currency: CurrencyConfig = CurrencyConfig.USD_DEFAULT
): String {
    if (valueUsd == null) return "—"
    val converted = currency.convertFromUsd(valueUsd)
    if (!narrow || abs(converted) < 1_000.0) return formatMoney(valueUsd, currency)
    val symbol = currency.mode.symbol
    return if (abs(converted) >= 999_950.0) {
        compactMoneyScaled(converted / 1_000_000.0, "M", symbol)
    } else {
        compactMoneyScaled(converted / 1_000.0, "K", symbol)
    }
}

private fun compactMoneyScaled(scaled: Double, suffix: String, symbol: String): String {
    val pattern = if (abs(scaled) >= 100.0) "%.0f" else "%.1f"
    val formatted = String.format(Locale.US, pattern, scaled).trimEnd('0').trimEnd('.')
    return "$symbol$formatted$suffix"
}

internal data class WidgetInset(
    val startDp: Int = 0,
    val topDp: Int = 0,
    val endDp: Int = 0,
    val bottomDp: Int = 0
) {
    val isZero: Boolean get() = startDp == 0 && topDp == 0 && endDp == 0 && bottomDp == 0
}

internal fun singleRowWidgetInsetDp(tier: UsageSizeTier, alignToIcon: Boolean): WidgetInset {
    if (!alignToIcon) return WidgetInset()
    return when (tier) {
        UsageSizeTier.MINI_1X1 -> WidgetInset(startDp = 6, topDp = 2, endDp = 6, bottomDp = 18)
        UsageSizeTier.COMPACT_2X1 -> WidgetInset(startDp = 3, topDp = 1, endDp = 3, bottomDp = 16)
        UsageSizeTier.STRIP_4X1 -> WidgetInset(startDp = 2, topDp = 1, endDp = 2, bottomDp = 16)
        else -> WidgetInset()
    }
}

internal fun usageTokenFontSizeSp(text: String, tier: UsageSizeTier, alignedCompact: Boolean = false): Int = when (tier) {
    UsageSizeTier.MINI_1X1 -> if (alignedCompact) {
        when {
            text.length <= 5 -> 14
            text.length <= 7 -> 12
            else -> 11
        }
    } else {
        when {
            text.length <= 5 -> 17
            text.length <= 7 -> 15
            else -> 13
        }
    }
    UsageSizeTier.STACKED_1X2 -> if (text.length <= 6) 16 else 14
    UsageSizeTier.COMPACT_2X1 -> when {
        text.length <= 4 -> if (alignedCompact) 15 else 16
        text.length <= 5 -> if (alignedCompact) 14 else 15
        text.length <= 6 -> 13
        else -> 12
    }
    UsageSizeTier.STACKED_2X2 -> when {
        text.length <= 6 -> 18
        text.length <= 8 -> 16
        else -> 14
    }
    UsageSizeTier.STRIP_4X1 -> when {
        text.length <= 7 -> 19
        text.length <= 10 -> 16
        text.length <= 13 -> 14
        else -> 12
    }
    UsageSizeTier.CARD_4X2, UsageSizeTier.TALL_4X3 -> when {
        text.length <= 7 -> 22
        text.length <= 10 -> 18
        text.length <= 13 -> 16
        else -> 14
    }
}

internal fun formatWidgetClock(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    if (millis <= 0L) "" else
        DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA).withZone(zone).format(Instant.ofEpochMilli(millis))

internal fun formatCompactResetHint(
    raw: String?,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
): String? {
    val instant = raw?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
    val diffMillis = instant.toEpochMilli() - nowMillis
    if (diffMillis <= 0L || diffMillis >= 24L * 60L * 60L * 1000L) {
        val dateTime = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(zone).format(instant)
        return "$dateTime 重置"
    }
    val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA).withZone(zone).format(instant)
    val totalMinutes = (diffMillis / 60_000.0).roundToLong().coerceAtLeast(1L)
    if (totalMinutes < 60L) {
        return "$hm · 约${totalMinutes}m"
    }
    val hours = totalMinutes / 60L
    val remMinutes = totalMinutes % 60L
    return if (remMinutes == 0L || hours >= 10L) {
        "$hm · 约${hours}h"
    } else {
        "$hm · 约${hours}h${remMinutes}m"
    }
}

internal fun isWidgetRefreshing(
    sinceMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): Boolean = sinceMillis > 0L && (nowMillis - sinceMillis) in 0L until WIDGET_REFRESH_TIMEOUT_MS

internal fun metricLevelForRatio(ratio: Float?): WidgetMetricLevel = when {
    ratio == null -> WidgetMetricLevel.MUTED
    ratio < 0.20f -> WidgetMetricLevel.ERROR
    ratio < 0.50f -> WidgetMetricLevel.WARN
    else -> WidgetMetricLevel.OK
}

internal fun formatWidgetWindowRemaining(window: JSONObject): String {
    window.amount("remainingPercent")?.takeIf { it <= 100.0 }?.let { return "剩 ${formatDecimal(it)}%" }
    window.amount("usedPercent")?.takeIf { it <= 100.0 }?.let {
        return "剩 ${formatDecimal((100.0 - it).coerceAtLeast(0.0))}%"
    }
    val unit = window.label("currency").orEmpty()
    window.amount("remaining")?.let { return "剩 ${formatDecimal(it)} $unit".trim() }
    return "—"
}

internal fun buildUsageWidgetSnapshot(
    isConfigured: Boolean,
    dashboard: Dashboard?,
    legacy: WidgetData,
    refreshingSince: Long,
    nowMillis: Long = System.currentTimeMillis(),
    history: History? = null,
    selectedPeriods: List<OverviewPeriod> = listOf(OverviewPeriod.TODAY, OverviewPeriod.MONTH),
    todayDate: LocalDate = LocalDate.now()
): UsageWidgetSnapshot {
    val todayPeriod = dashboard?.period("today")
    val monthPeriod = dashboard?.period("month")
    val allPeriod = dashboard?.period("allTime")
    val effectivePeriods = selectedPeriods.ifEmpty { listOf(OverviewPeriod.TODAY) }.take(3)
    val items = effectivePeriods.map { period ->
        val resolved = resolveOverviewPeriod(period, dashboard, history, legacy.usage, todayDate)
        WidgetPeriodItem(
            period = period,
            label = period.label,
            tokens = resolved.tokens,
            costUsd = resolved.costUsd
        )
    }
    return UsageWidgetSnapshot(
        isConfigured = isConfigured,
        today = PeriodSummary(
            tokens = todayPeriod.count("totalTokens") ?: legacy.usage?.today,
            costUsd = todayPeriod.amount("costUsd")
        ),
        month = PeriodSummary(
            tokens = monthPeriod.count("totalTokens") ?: legacy.usage?.month,
            costUsd = monthPeriod.amount("costUsd")
        ),
        allTime = PeriodSummary(
            tokens = allPeriod.count("totalTokens"),
            costUsd = allPeriod.amount("costUsd")
        ),
        items = items,
        updatedMillis = legacy.updated,
        errorMessage = legacy.message,
        isRefreshing = isConfigured && isWidgetRefreshing(refreshingSince, nowMillis)
    )
}

internal fun buildQuotaWidgetSnapshot(
    isConfigured: Boolean,
    dashboard: Dashboard?,
    updatedMillis: Long,
    errorMessage: String,
    refreshingSince: Long,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
): QuotaWidgetSnapshot {
    val groups = partitionAccounts(dashboard?.accounts.orEmpty())
    val cards = groups.active.map { acc ->
        val sortedWindows = acc.windows
            .sortedBy { windowRemainingRatio(it) ?: Float.MAX_VALUE }
            .map { win ->
                val ratio = windowRemainingRatio(win)
                QuotaWindowItem(
                    label = win.label("label") ?: translateWindowKind(win.label("kind")),
                    remainingText = formatWidgetWindowRemaining(win),
                    ratio = ratio,
                    level = metricLevelForRatio(ratio),
                    compactReset = formatCompactResetHint(win.label("resetsAt"), nowMillis, zone)
                )
            }
        QuotaAccountCard(
            title = acc.title,
            brand = BrandCatalog.forProvider(acc.provider.ifBlank { acc.title }),
            planLabel = acc.planLabel,
            stale = acc.stale,
            windows = sortedWindows
        )
    }
    return QuotaWidgetSnapshot(
        isConfigured = isConfigured,
        activeAccounts = cards,
        inactiveCount = groups.inactive.size,
        updatedMillis = updatedMillis,
        errorMessage = errorMessage,
        isRefreshing = isConfigured && isWidgetRefreshing(refreshingSince, nowMillis)
    )
}

internal fun selectQuotaCards(
    accounts: List<QuotaAccountCard>,
    tier: QuotaSizeTier
): List<QuotaAccountCard> {
    val valid = accounts.filter { it.windows.isNotEmpty() }
    if (valid.isEmpty()) return emptyList()
    if (tier == QuotaSizeTier.STRIP_4X1) {
        val first = valid.first()
        return listOf(first.copy(windows = first.windows.take(1)))
    }
    val budget = if (tier == QuotaSizeTier.CARD_4X2) 5 else 9
    val maxAccounts = if (tier == QuotaSizeTier.CARD_4X2) 2 else 4
    val maxWinsPerAccount = if (valid.size == 1) {
        if (tier == QuotaSizeTier.CARD_4X2) 3 else 4
    } else {
        2
    }

    var remaining = budget
    val result = mutableListOf<QuotaAccountCard>()
    for (account in valid) {
        if (result.size >= maxAccounts || remaining < 2) break
        val allowed = minOf(maxWinsPerAccount, remaining - 1, account.windows.size)
        if (allowed <= 0) break
        result.add(account.copy(windows = account.windows.take(allowed)))
        remaining -= (1 + allowed)
    }
    return result
}
