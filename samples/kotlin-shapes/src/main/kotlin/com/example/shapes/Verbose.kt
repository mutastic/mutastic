package com.example.shapes

// klaxon's logging: a flag in a companion, read through its getter, that only decides whether a
// line is printed. `Debug.verbose` compiles to `Debug.Companion.getVerbose()`, and an `object`'s
// property to `Trace.INSTANCE.getOn()`.
class Debug {
    companion object {
        val verbose = false
    }
}

object Trace {
    var on = false
}

// A getter that does more than give its field: what it decides counts.
object Counted {
    var reads = 0
        private set

    val loud: Boolean
        get() {
            reads++
            return false
        }
}

class Tally {
    var count = 0
        private set

    fun add(n: Int) {
        log("adding $n")
        say("added")
        loud("loudly")
        count += n
        if (Trace.on) println("count $count")
        if (Counted.loud) println("loud")
    }

    // A call of each of these is arid: it only prints, behind a flag. A public one starts with
    // kotlinc's check of its parameter, which decides nothing a Kotlin caller can pass.
    private fun log(s: String) {
        if (Debug.verbose) println(s)
    }

    fun say(s: String) {
        if (Debug.verbose) println(s)
    }

    // Its flag's getter counts its reads, so a call of it does more than print, and is counted.
    private fun loud(s: String) {
        if (Counted.loud) println(s)
    }
}
