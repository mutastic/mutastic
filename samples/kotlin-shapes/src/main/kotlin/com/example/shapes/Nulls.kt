package com.example.shapes

// The null checks kotlinc compiles to a jump on a value it keeps on the stack, and the names it
// gives what the source reads as properties: what a card says of each, in the source's words.

fun lengthOrNull(text: String?): Int? = text?.length

fun orDefault(text: String?): String = text ?: "default"

fun lengthOrZero(text: String?): Int = text?.length ?: 0

fun classOf(value: Any?): Class<*> = value as Class<*>

fun required(text: String?): String = requireNotNull(text) { "required" }

class Settings {
    companion object {
        var verbose = false
    }
}

fun describe(): String = if (Settings.verbose) "verbose" else "quiet"

class Indexed(val index: Int)

fun isLast(item: Indexed, items: List<Int>): String = if (item.index == items.size - 1) "last" else "not last"

fun sameText(a: String?, b: String?): String = if (a == b) "same" else "different"
