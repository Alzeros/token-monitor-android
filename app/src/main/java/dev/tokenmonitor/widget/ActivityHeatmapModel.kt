package dev.tokenmonitor.widget

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class HeatmapCell(
    val date: LocalDate,
    val tokens: Long?,
    val cost: Double?,
    val level: Int,
    val isFuture: Boolean
)

internal data class HeatmapWeek(
    val weekIndex: Int,
    val cells: List<HeatmapCell>
)

internal data class HeatmapMonthLabel(
    val weekIndex: Int,
    val label: String
)

internal data class ActivityHeatmap(
    val columns: List<HeatmapWeek>,
    val monthLabels: List<HeatmapMonthLabel>,
    val activeDays: Int,
    val hasAnyHistory: Boolean
) {
    fun findCell(date: LocalDate?): HeatmapCell? {
        if (date == null) return null
        for (week in columns) {
            for (cell in week.cells) {
                if (!cell.isFuture && cell.date == date) return cell
            }
        }
        return null
    }
}

internal fun buildActivityHeatmap(
    history: History?,
    endDate: LocalDate = LocalDate.now(),
    weeks: Int = 52,
    todayOverride: HistoryDay? = null
): ActivityHeatmap {
    val safeWeeks = weeks.coerceAtLeast(1)
    val daysSinceSunday = endDate.dayOfWeek.value % 7
    val lastWeekSunday = endDate.minusDays(daysSinceSunday.toLong())
    val firstWeekSunday = lastWeekSunday.minusWeeks((safeWeeks - 1).toLong())
    val spanDays = (ChronoUnit.DAYS.between(firstWeekSunday, endDate).toInt() + 1).coerceAtLeast(1)

    val byDate = mutableMapOf<LocalDate, HistoryDay>()
    history?.recent(spanDays, endDate)?.forEach { day ->
        byDate[day.date] = day
    }
    if (todayOverride != null && todayOverride.date == endDate) {
        val existing = byDate[endDate]
        val overrideTokens = todayOverride.tokens
        if (overrideTokens != null && (existing?.tokens == null || overrideTokens > existing.tokens)) {
            byDate[endDate] = HistoryDay(
                date = endDate,
                tokens = overrideTokens,
                cost = todayOverride.cost ?: existing?.cost,
                unpriced = todayOverride.unpriced ?: existing?.unpriced
            )
        }
    }

    val activeValues = byDate.values
        .filter { !it.date.isAfter(endDate) && (it.tokens ?: 0L) > 0L }
        .map { it.tokens!! }
        .sorted()

    val columns = ArrayList<HeatmapWeek>(safeWeeks)
    val rawMarkers = mutableListOf<HeatmapMonthLabel>()

    for (w in 0 until safeWeeks) {
        val weekStart = firstWeekSunday.plusWeeks(w.toLong())
        val cells = ArrayList<HeatmapCell>(7)
        var firstOfMonth: LocalDate? = null
        for (d in 0 until 7) {
            val date = weekStart.plusDays(d.toLong())
            val isFuture = date.isAfter(endDate)
            val record = if (isFuture) null else byDate[date]
            val tokens = record?.tokens
            val cost = record?.cost
            val level = if (isFuture) 0 else computeHeatmapLevel(tokens, activeValues)
            if (!isFuture && date.dayOfMonth == 1 && firstOfMonth == null) {
                firstOfMonth = date
            }
            cells.add(HeatmapCell(date, tokens, cost, level, isFuture))
        }
        columns.add(HeatmapWeek(w, cells))

        if (firstOfMonth != null) {
            rawMarkers.add(HeatmapMonthLabel(w, "${firstOfMonth.monthValue}月"))
        } else if (w == 0) {
            rawMarkers.add(HeatmapMonthLabel(0, "${weekStart.monthValue}月"))
        }
    }

    // Filter out crowded month labels (e.g. partial stub at week 0 right next to week 1/2)
    val filteredMarkers = mutableListOf<HeatmapMonthLabel>()
    for (marker in rawMarkers) {
        if (filteredMarkers.isEmpty()) {
            filteredMarkers.add(marker)
        } else {
            val prev = filteredMarkers.last()
            if (marker.weekIndex - prev.weekIndex >= 3) {
                filteredMarkers.add(marker)
            } else if (prev.weekIndex == 0) {
                // Drop the leftmost partial stub in favor of the actual 1st-of-month column
                filteredMarkers[filteredMarkers.lastIndex] = marker
            }
        }
    }

    val hasAnyHistory = history != null || byDate.values.any { it.tokens != null }
    return ActivityHeatmap(
        columns = columns,
        monthLabels = filteredMarkers,
        activeDays = activeValues.size,
        hasAnyHistory = hasAnyHistory
    )
}

private fun computeHeatmapLevel(tokens: Long?, sortedActive: List<Long>): Int {
    if (tokens == null || tokens <= 0L || sortedActive.isEmpty()) return 0
    val n = sortedActive.size
    if (n < 4) {
        val max = sortedActive.last().toDouble().coerceAtLeast(1.0)
        val ratio = tokens / max
        return when {
            ratio <= 0.25 -> 1
            ratio <= 0.50 -> 2
            ratio <= 0.75 -> 3
            else -> 4
        }
    }
    if (sortedActive.first() == sortedActive.last()) return 3
    val p25 = sortedActive[(n - 1) * 25 / 100]
    val p50 = sortedActive[(n - 1) * 50 / 100]
    val p75 = sortedActive[(n - 1) * 75 / 100]
    return when {
        tokens <= p25 -> 1
        tokens <= p50 -> 2
        tokens <= p75 -> 3
        else -> 4
    }
}
