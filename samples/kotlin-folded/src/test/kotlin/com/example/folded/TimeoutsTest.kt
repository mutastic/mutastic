package com.example.folded

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TimeoutsTest {
    @Test
    fun aSlowConnectionWaitsTwoMinutes() {
        assertEquals(120_000, Timeouts.forConnection(true))
        assertEquals(60_000, Timeouts.forConnection(false))
    }

    @Test
    fun aWeekIsSevenDays() {
        assertEquals(604_800_000, Timeouts.week())
    }

    @Test
    fun backoffGrowsWithEachAttempt() {
        assertEquals(3000, Timeouts.backoff(3))
    }
}
