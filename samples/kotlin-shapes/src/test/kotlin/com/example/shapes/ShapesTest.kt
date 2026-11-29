package com.example.shapes

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ShapesTest {
    @Test
    fun talliesAdd() {
        val tally = Tally()
        tally.add(2)
        tally.add(3)
        assertEquals(5, tally.count)
    }

    @Test
    fun inlineCallsRun() {
        usesTwice(1)
        usesBump(1)
        calledFromATest { 5 }
        assertEquals(1, evens(listOf(1, 2)).size)
    }

    @Test
    fun coroutinesRun() {
        runBlocking {
            nextOf(1)
            waits(1)
            sumTo(2)
        }
        doubles(2).toList()
    }

    @Test
    fun checksRun() {
        val late = Late()
        late.name = "a"
        late.nameLength()
        late.put("b")
        late.innerLength()
        keep("a")
        lengthOf("a")
        asText("a")
        sizeOf(Holder(1))
        countOf(intArrayOf(1))
        assertThrows(NullPointerException::class.java) { lengthOf(null) }
    }

    @Test
    fun nullsRun() {
        lengthOrNull("a")
        orDefault("a")
        lengthOrZero("a")
        classOf(String::class.java)
        required("a")
        describe()
        isLast(Indexed(0), listOf(1, 2))
        sameText("a", "b")
    }
}
