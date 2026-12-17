package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class ActivityHeatmapModelTest {

    @Test
    fun alignsSundayToSaturdayColumnsAndMarksFutureDays() {
        // 2026-12-01 is Tuesday -> last column has Sun(11-29), Mon(11-30), Tue(12-01) non-future, Wed..Sat future
        val endDate = LocalDate.parse("2026-12-01")
        val history = History.parse(
            """{"daily":[
                {"date":"2026-11-29","tokens":1000,"cost":0.1},
                {"date":"2026-11-30","tokens":2000,"cost":0.2},
                {"date":"2026-12-01","tokens":3000,"cost":0.3}
            ]}"""
        )

        val heatmap = buildActivityHeatmap(history, endDate, weeks = 52)
        assertEquals(52, heatmap.columns.size)
        assertEquals(DayOfWeek.SUNDAY, heatmap.columns.first().cells.first().date.dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, heatmap.columns.last().cells.first().date.dayOfWeek)

        val lastWeek = heatmap.columns.last().cells
        assertEquals(7, lastWeek.size)
        assertEquals(LocalDate.parse("2026-11-29"), lastWeek[0].date)
        assertEquals(LocalDate.parse("2026-11-30"), lastWeek[1].date)
        assertEquals(LocalDate.parse("2026-12-01"), lastWeek[2].date)
        assertFalse(lastWeek[0].isFuture)
        assertFalse(lastWeek[1].isFuture)
        assertFalse(lastWeek[2].isFuture)
        assertTrue(lastWeek[3].isFuture)
        assertTrue(lastWeek[6].isFuture)
        assertEquals(3, heatmap.activeDays)
    }

    @Test
    fun quartileBucketingResistsSingleExtremeSpike() {
        val endDate = LocalDate.parse("2026-12-01")
        // 8 active days: 10, 20, 30, 40, 50, 60, 70, 100_000 (extreme spike)
        val rows = listOf(
            "2026-11-20" to 10L,
            "2026-11-21" to 20L,
            "2026-11-22" to 30L,
            "2026-11-23" to 40L,
            "2026-11-24" to 50L,
            "2026-11-25" to 60L,
            "2026-11-26" to 70L,
            "2026-11-27" to 100_000L,
            "2026-11-28" to 0L
        ).joinToString(",") { (d, t) -> """{"date":"$d","tokens":$t,"cost":1.0}""" }

        val heatmap = buildActivityHeatmap(History.parse("""{"daily":[$rows]}"""), endDate, weeks = 12)
        val byDate = heatmap.columns.flatMap { it.cells }.associateBy { it.date }

        assertEquals(0, byDate[LocalDate.parse("2026-11-28")]!!.level)
        assertEquals(0, byDate[LocalDate.parse("2026-11-29")]!!.level)
        assertEquals(1, byDate[LocalDate.parse("2026-11-20")]!!.level)
        assertEquals(1, byDate[LocalDate.parse("2026-11-21")]!!.level)
        assertEquals(2, byDate[LocalDate.parse("2026-11-22")]!!.level)
        assertEquals(2, byDate[LocalDate.parse("2026-11-23")]!!.level)
        assertEquals(3, byDate[LocalDate.parse("2026-11-24")]!!.level)
        assertEquals(3, byDate[LocalDate.parse("2026-11-25")]!!.level)
        assertEquals(4, byDate[LocalDate.parse("2026-11-26")]!!.level)
        assertEquals(4, byDate[LocalDate.parse("2026-11-27")]!!.level)
        assertEquals(8, heatmap.activeDays)
    }

    @Test
    fun handlesSmallActiveDayCountsAndEqualValues() {
        val endDate = LocalDate.parse("2026-12-01")
        val twoDays = History.parse(
            """{"daily":[
                {"date":"2026-11-30","tokens":200,"cost":0.1},
                {"date":"2026-12-01","tokens":1000,"cost":0.5}
            ]}"""
        )
        val mapTwo = buildActivityHeatmap(twoDays, endDate, weeks = 4).columns.flatMap { it.cells }.associateBy { it.date }
        assertEquals(1, mapTwo[LocalDate.parse("2026-11-30")]!!.level)
        assertEquals(4, mapTwo[LocalDate.parse("2026-12-01")]!!.level)

        val equalDays = History.parse(
            """{"daily":[
                {"date":"2026-11-27","tokens":500},
                {"date":"2026-11-28","tokens":500},
                {"date":"2026-11-29","tokens":500},
                {"date":"2026-11-30","tokens":500}
            ]}"""
        )
        val mapEq = buildActivityHeatmap(equalDays, endDate, weeks = 4).columns.flatMap { it.cells }.associateBy { it.date }
        assertEquals(3, mapEq[LocalDate.parse("2026-11-27")]!!.level)
        assertEquals(3, mapEq[LocalDate.parse("2026-11-30")]!!.level)
    }

    @Test
    fun buildsNonOverlappingMonthLabelsAndHandlesNullHistory() {
        val endDate = LocalDate.parse("2026-12-01")
        val heatmap = buildActivityHeatmap(null, endDate, weeks = 52)
        assertEquals(52, heatmap.columns.size)
        assertEquals(0, heatmap.activeDays)
        assertTrue(heatmap.columns.flatMap { it.cells }.all { it.level == 0 })

        // Verify consecutive month labels are spaced at least 3 columns apart
        val markers = heatmap.monthLabels
        assertTrue(markers.isNotEmpty())
        assertEquals("12月", markers.last().label)
        for (i in 1 until markers.size) {
            assertTrue(
                "Month labels too close: ${markers[i - 1]} vs ${markers[i]}",
                markers[i].weekIndex - markers[i - 1].weekIndex >= 3
            )
        }
    }
}
