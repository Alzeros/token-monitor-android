package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.time.LocalDate
import org.junit.Test

class PersonalizationModelsTest {

    @Test
    fun formatsUsdAndCnyMoneyAndCompactMoney() {
        val cny = CurrencyConfig(CurrencyMode.CNY, 7.20)
        assertEquals("$10.00", formatMoney(10.0, CurrencyConfig.USD_DEFAULT))
        assertEquals("¥72.00", formatMoney(10.0, cny))
        assertEquals("¥0.0036", formatMoney(0.0005, cny))
        assertEquals("—", formatMoney(null, cny))

        assertEquals("¥7.2K", formatCompactMoney(1000.0, narrow = true, currency = cny))
        assertEquals("$1K", formatCompactMoney(1000.0, narrow = true, currency = CurrencyConfig.USD_DEFAULT))
    }

    @Test
    fun resolvesExchangeRatePriorityAndValidatesBounds() {
        assertEquals(7.15, resolveEffectiveCnyRate(manualRate = 7.15, cachedRate = 7.30), 0.0001)
        assertEquals(7.30, resolveEffectiveCnyRate(manualRate = null, cachedRate = 7.30), 0.0001)
        assertEquals(DEFAULT_CNY_RATE, resolveEffectiveCnyRate(manualRate = 0.0, cachedRate = -2.0), 0.0001)
        assertNull(parseValidCnyRate("abc"))
        assertNull(parseValidCnyRate("0.5"))
        assertNull(parseValidCnyRate("99"))
        assertEquals(7.28, parseValidCnyRate(" 7.28 ")!!, 0.0001)
    }

    @Test
    fun enforcesPeriodTabAndWidgetConstraints() {
        // At least 1 enabled period
        assertEquals(listOf(OverviewPeriod.TODAY), sanitizeEnabledPeriods(emptyList()))
        assertEquals(
            listOf(OverviewPeriod.LAST_7D, OverviewPeriod.MONTH),
            sanitizeEnabledPeriods(listOf("MONTH", "LAST_7D"))
        )
        // Devices intersects with native periods, falling back to all 3 when empty
        assertEquals(listOf(1), devicePeriodsFor(listOf(OverviewPeriod.LAST_7D, OverviewPeriod.MONTH)))
        assertEquals(listOf(0, 1, 2), devicePeriodsFor(listOf(OverviewPeriod.LAST_7D, OverviewPeriod.LAST_30D)))

        // Cross-period target respects enabled periods
        assertNull(crossPeriodTargetIn(OverviewPeriod.TODAY, listOf(OverviewPeriod.TODAY)))
        assertEquals(
            OverviewPeriod.LAST_7D,
            crossPeriodTargetIn(OverviewPeriod.TODAY, listOf(OverviewPeriod.TODAY, OverviewPeriod.LAST_7D))
        )

        // Overview tab is always required and pinned first
        assertEquals(listOf(AppTab.OVERVIEW), sanitizeEnabledTabs(emptyList()))
        assertEquals(listOf(AppTab.OVERVIEW, AppTab.TREND), sanitizeEnabledTabs(listOf("trend")))

        // Widget periods clamped to 1..3
        assertEquals(listOf(OverviewPeriod.TODAY), sanitizeWidgetPeriods(emptyList()))
        assertEquals(
            listOf(OverviewPeriod.TODAY, OverviewPeriod.LAST_7D, OverviewPeriod.LAST_30D),
            sanitizeWidgetPeriods(OverviewPeriod.entries.map { it.name })
        )
        assertTrue(widgetNeedsHistory(listOf(OverviewPeriod.TODAY, OverviewPeriod.LAST_7D)))
        assertFalse(widgetNeedsHistory(listOf(OverviewPeriod.TODAY, OverviewPeriod.MONTH)))
    }

    @Test
    fun summarizesDailyModelsWithTopThreeAndOtherGrouping() {
        val fiveModelsDay = HistoryDay(
            date = LocalDate.parse("2026-12-01"),
            tokens = 1000L,
            cost = 10.0,
            unpriced = null,
            perModel = mapOf(
                "m1" to BreakdownEntry(500L, 4.0),
                "m2" to BreakdownEntry(250L, 3.0),
                "m3" to BreakdownEntry(120L, 1.5),
                "m4" to BreakdownEntry(80L, 1.0),
                "m5" to BreakdownEntry(50L, 0.5)
            )
        )
        val byTokens = summarizeDailyModels(fiveModelsDay, byCost = false, topLimit = 3)
        assertEquals(4, byTokens.size)
        assertEquals(listOf("m1", "m2", "m3", "其他（2 个模型）"), byTokens.map { it.name })
        assertFalse(byTokens[0].isOther)
        assertTrue(byTokens[3].isOther)
        assertEquals(130L, byTokens[3].tokens)
        assertEquals(1.5, byTokens[3].costUsd!!, 0.0001)
        assertEquals(0.5f, byTokens[0].ratio, 0.001f)
        assertEquals(0.13f, byTokens[3].ratio, 0.001f)

        // 4 models should NOT collapse the 4th model into "其他（1 个模型）"
        val fourModelsDay = fiveModelsDay.copy(perModel = fiveModelsDay.perModel - "m5")
        val allFour = summarizeDailyModels(fourModelsDay, byCost = true, topLimit = 3)
        assertEquals(4, allFour.size)
        assertTrue(allFour.none { it.isOther })
    }
}
