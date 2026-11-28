package demo

import kotlin.test.Test
import kotlin.test.assertEquals

class TallyTest {
    @Test
    fun addsUpToAHundred() {
        val tally = Tally()
        tally.add(60)
        tally.add(60)
        assertEquals(100, tally.total)
        assertEquals("full", report(tally))
    }

    @Test
    fun saysItsTotal() {
        val tally = Tally()
        tally.add(7)
        assertEquals("7", report(tally))
    }
}
