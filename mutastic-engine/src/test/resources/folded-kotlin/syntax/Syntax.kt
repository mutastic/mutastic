@file:JvmName("Syntax")
@file:Suppress("unused", "UNUSED_PARAMETER", "UNUSED_VARIABLE", "KotlinConstantConditions")

package com.example.folded.syntax

import java.util.concurrent.Callable; import java.util.function.IntSupplier
import kotlin.math.abs as absolute

// Each of Kotlin's ways of writing code around a constant expression, so that a misreading of one
// shows as a count too high or too low. `folds<N>` has every operator worked out and N counted;
// `mixed<N>` keeps operators kotlinc can't work out, and N counted; `misses` and `keeps` are as in
// Limits.kt. KotlinSourcesTest holds each to the class files beside this one.

const val STEP = 5
const val STEPS: kotlin.Int = STEP * 2
const val SHIFTED = Later.BASE shl 1

object Later {
  const val BASE = 3
}

fun call(block: () -> Int): Int = block()

fun folds1Annotated(): Int {
  @Suppress("MagicNumber")
  val local = 2 * 3
  return local
}

fun folds1ArrayAnnotation(): Int {
  @Suppress(names = ["MagicNumber"]) val local = 4 * 3
  return local
}

fun mixed1Loop(items: List<Int>) {
  for (item in items) println(item)
  println(60 * 1000)
}

fun mixed2While(limit: Int) {
  var count = 0
  while (count < limit) count++
  do {
    println(STEP + 1)
  } while (count++ < limit)
  println(2 * 4)
}

fun folds3Try() {
  try {
    println(2 * 3)
  } catch (problem: IllegalStateException) {
    println(4 * 5)
  } finally {
    println(6 * 7)
  }
}

fun folds2Labels() {
  call label@{ return@label 2 * 3 }
  call { 4 shl 1 }
}

fun folds1Object(): Runnable =
  object : Runnable {
    override fun run() {
      println(2 * 3)
    }
  }

fun folds2Local() {
  class Local {
    fun twice() = 2 * 3
  }
  fun inner() = 4 * 5
  println(Local().twice())
  println(inner())
}

fun folds1GenericLocal() {
  fun <T> same(value: T): T = value
  println(same(2 * 3))
}

fun mixed3When(x: Int): Int =
  when (x) {
    1 -> 2 * 3
    in 4..5 -> STEP + 1
    else -> {
      7 shl 1
    }
  }

fun mixed1WhenNoSubject(x: Int): Int =
  when {
    x > 1 -> 1 + 1
    else -> 2
  }

fun mixed1WhenIs(value: Any): Int =
  when (val held = value) {
    is String -> 2 * 3
    !is Int -> 0
    else -> held.hashCode()
  }

fun mixed2If(flag: Boolean) {
  if (flag) println(2 * 3); else println(4 * 5)
}

fun mixed1Is(value: Any): Int {
  if (value !is String) return 2 * 3
  return 0
}

fun mixed1Cast(value: Any): Int = (value as? Int ?: 3) + 2 * 3

fun mixed1In(value: Int): Boolean = value !in 1..3 || STEP > 4

fun folds1Postfix(list: List<Int>?): Int = maxOf(list!![0], listOf<Int>(2 * 3).size)

fun folds1Increments() {
  var count = 1
  ++count
  --count
  count++
  println(2 * 3)
}

fun folds1References(): Any {
  val reference = ::folds1References
  val length = String::length
  println(2 * 3)
  return reference
}

fun folds3Templates(): String = "$STEP ${STEP * 2} ${"inner ${3 + 4}"} ${"""raw ${1 shl 2}"""}"

fun mixed1Anonymous(): (Int) -> Int =
  fun(x: Int): Int {
    return x + STEP * 2 + 0 * 1
  }

fun missesLocalExtension() {
  fun Int.next() = STEP + 1
  println(1.next())
}

fun mixed1Compare(a: Int, b: Int): Boolean = a < b && 2 > 1 + 0

fun foldsThrow(): Nothing = throw IllegalStateException("x" + 2 * 3)

fun folds2Named(): String = listOf(1).joinToString(separator = "" + 2 * 3, prefix = "" + 4 * 5)

fun folds2Statements() {
  println(1 + 1); println(2 + 2)
}

fun folds1Negative(): Int = -1 * 2

fun folds1Chain(): String =
  listOf(1)
    .joinToString(separator = "" + 2 * 3)

fun folds1Multiline(): Int =
  2 *
    3

fun folds1Elvis(text: String?): Int =
  text?.length
    ?: (2 * 3)

fun mixed1AfterBreak(x: Int): Int {
  val sum = x
  + 2
  return sum * 3
}

fun folds1ThisAndSuper(): Any = Later.also { println(2 * 3) }

fun folds1Callable(): Callable<Int> = Callable { 2 * 3 }

fun mixed1Supplier(): IntSupplier = IntSupplier { absolute(-1) + 0 * 1 }

fun folds1Shifted(): Int = SHIFTED + 1

fun folds1Typed(): Int = STEPS - 1

val foldsTopRule: () -> Int = { 2 * 3 }

val foldsTopGetter: Int
  get() {
    return 2 * 3
  }

val Int.foldsExtension: Int
  get() = 2 * 3

val <T> List<T>.foldsGenericExtension: Int
  get() = 4 * 5

@JvmName("foldsRenamed")
fun foldsOriginal(): Int = 2 * 3

@Deprecated("old")
fun foldsDeprecated(): Int = 2 * 3

@[Suppress("a") Deprecated("b")]
fun foldsAnnotations(): Int = 2 * 3

@kotlin.Suppress("x")
fun foldsQualifiedAnnotation(): Int = 2 * 3

typealias Count = Int

fun interface Action {
  fun act(): Int
}

interface Shaped {
  fun foldsDefaultMethod(): Int = 2 * 3

  fun none(): Int
}

open class Base {
  open fun size(): Int = 1
}

class Holder<T : Comparable<T>>(val held: T) : Base(), Comparable<Holder<T>> where T : Any {
  fun missesGenericClass(): Int = STEP * 2

  fun foldsInGenericClass(): Int = 2 * 3

  override fun compareTo(other: Holder<T>): Int = 0
}

class Boxed<T : Comparable<T>>(val held: T) : Base() where T : Any {
  fun foldsGenericClass(): Int = STEP * 2
}

class Delegating(runnable: Runnable) : Runnable by runnable {
  fun missesDelegating(): Int = STEP + 1
}

class Named {
  companion object Factory {
    const val SIZE = 2
  }

  fun foldsNamedCompanion(): Int = SIZE * 2

  fun foldsQualifiedCompanion(): Int = Named.Factory.SIZE + Named.SIZE
}

class Outer {
  class Nested {
    fun foldsNested(): Int = 2 * 3
  }

  inner class Inner {
    fun foldsInner(): Int = STEP shl 2
  }

  object Single {
    const val ONE = 1

    fun foldsInObject(): Int = ONE + 1
  }
}

class Accessors {
  var mixed1Setter: Int = 0
    set(value) {
      field = value + 2 * 3
    }

  var counter = 0
    private set

  constructor()

  constructor(start: Int) : this() {
    println(2 * 3)
  }

  fun foldsAfterConstructor(): Int = 2 * 3
}

enum class Mode(val weight: Int) {
  @Deprecated("x") LIGHT(1),
  HEAVY(2) {
    override fun weigh(): Int = 0
  },
  ;

  open fun weigh(): Int = weight

  fun foldsEnumMember(): Int = STEP * 2
}

data class Point(val x: Int, val y: Int) {
  fun foldsData(): Int = 2 * 3
}

sealed class Result {
  object Done : Result() {
    fun foldsSealed(): Int = 2 * 3
  }
}

@JvmInline
value class Meters(val value: Int) {
  fun foldsValue(): Int = 2 * 3
}
