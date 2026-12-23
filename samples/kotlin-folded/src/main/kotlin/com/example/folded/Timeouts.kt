package com.example.folded

/** A day, in milliseconds: a constant's value, which no code runs. */
const val DAY = 24 * 60 * 60 * 1000

/**
 * How long to wait, in milliseconds. kotlinc works out `60 * 1000` and `DAY * 7` as it compiles,
 * so the class file has `60000` and `604800000`, and no `*` for mutastic to change.
 */
object Timeouts {
    /** A minute, or longer for a slow connection. */
    fun forConnection(slow: Boolean): Int = if (slow) 2 * 60 * 1000 else 60 * 1000

    /** A week. */
    fun week(): Int = DAY * 7

    /** `attempts * 1000` is worked out when the code runs, so it has mutants. */
    fun backoff(attempts: Int): Int = attempts * 1000
}
