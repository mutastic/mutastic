package com.example.props

import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.forAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Kotest's property tests, from JUnit 5: a test of what a failure shrinks to. The youngest worker
 * is the smallest age that breaks "no one is of working age", 16, and only shrinking finds it:
 * with shrinking off this test fails whatever the code does.
 */
class WorkingAgeTest {
    @Test
    fun theYoungestWorkerIsSixteen() {
        val failure =
            assertThrows<AssertionError> {
                runBlocking<Unit> { forAll(Arb.int(0..120)) { age -> !Ages.isOfWorkingAge(age) } }
            }
        assertTrue(SIXTEEN.containsMatchIn(failure.message.orEmpty()), failure.message)
    }

    private companion object {
        val SIXTEEN = Regex("""^\s*Arg 0: 16(?: \(shrunk from \d+\))?$""", RegexOption.MULTILINE)
    }
}
