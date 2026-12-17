package dev.tokenmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UsageTest {
    private fun stats(today: String, month: String) =
        """{"periods":{"today":{"totalTokens":$today},"month":{"totalTokens":$month}}}"""

    @Test fun readsHubTotalsWithoutTruncatingLargeCounts() {
        assertEquals(Usage(0, 7_000_000_003L), Usage.parse(stats("0", "7000000003")))
    }

    @Test fun malformedStatsNeverBecomeZero() {
        listOf("{}", stats("null", "5"), stats("1.5", "5"), stats("-1", "5")).forEach {
            assertThrows(IllegalArgumentException::class.java) { Usage.parse(it) }
        }
    }
}
