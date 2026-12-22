package com.example.folded

// Each place kotlinc works out a constant expression, beside code it doesn't. A `folds` function's
// every operator is worked out, and a `keeps` function's none, as its class file shows; a `misses`
// function's are worked out, but not counted, as which constant a name means there can't be told
// from this file alone; a `skips` function has nothing counted. KotlinSourcesTest holds the count
// to the class files beside this one, compiled by kotlinc 2.2.21 with `-jvm-target 17`.

const val LIMIT = 10
const val WIDE = 1L shl 40
const val NAME = "x"
const val ZERO = 0
const val TWICE: Int = LIMIT * 2

val plain = 5

object Holder {
  const val INNER = 3

  fun foldsInnerUnqualified(): Int = INNER * 2
}

class Box {
  companion object {
    const val SIDES = 4
  }

  /// A property's value is in the constructor, which isn't mutated; its lambda is.
  val skipsValue = SIDES * 3
  val foldsRule: () -> Int = { 2 - 1 }

  init {
    println(SIDES - 1)
  }

  val foldsGetter: Int
    get() = SIDES + 1

  fun foldsCompanion(): Int = SIDES * 2
}

/// Extends a type of another file, which could have a member named `LIMIT`.
class Listed : java.util.ArrayList<String>() {
  fun missesForeignSupertype(): Int = LIMIT + 1
}

fun foldsMinute(): Int = 60 * 1000

fun foldsUseOfConst(): Int = LIMIT + 1

fun foldsQualified(): Int = Holder.INNER * 2

fun foldsCompanionQualified(): Int = Box.SIDES - 1

fun foldsShift(): Int = 1 shl 3

fun foldsBitwise(): Int = 6 and 3

fun foldsInv(): Int = 5.inv()

fun foldsNegation(): Int = -(3 + 4)

fun foldsLong(): Long = WIDE + 1

fun foldsDouble(): Double = 1.5 * 2

fun foldsComparison(): Boolean = LIMIT > 3

fun foldsLogic(): Boolean = true && false

fun foldsNot(): Boolean = !true

fun foldsChar(): Char = 'a' + 1

fun foldsCharDifference(): Int = 'b' - 'a'

fun foldsTemplate(): String = "a${LIMIT + 1}b"

fun foldsLocal(): Int {
  val local = 3 * 2
  return local
}

fun foldsInLambda(): () -> Int = { 2 * 3 }

fun foldsDivision(): Int = 7 / 2

fun foldsTypedConst(): Int = TWICE + 1

fun foldsSpread(): Int =
  60 *
    1000

fun foldsBeforeConversion(): Long = (3 + 4).toLong()

inline fun foldsInline(): Int = 2 * 3

fun keepsParameter(x: Int): Int = x * 2 + 3

fun keepsNonConstVal(): Int = plain + 1

fun keepsLocalVal(): Int {
  val local = 3
  return local * 2
}

fun keepsDivisionByZero(): Int = 7 / (3 - 3)

fun keepsDivisionByConstZero(): Int = 2 * 3 + 7 / ZERO

fun keepsUnsigned(): UInt = 3u + 4u

fun keepsElvis(): Int = (null ?: 3) + 1

fun keepsCall(): Int = maxOf(2, 3) * 4

fun keepsInlineCall(): Int = foldsInline() + 1

fun skipsNewLine(x: Int): Int {
  val sum = x
  -2
  return sum
}

fun skipsDefault(x: Int = 2 * 3): Int = x

fun missesStringEquality(): Boolean = NAME == "x"

fun missesReceiverLambda(): Int = with("s") { LIMIT + 1 }

fun missesConstDivisor(): Int = 60 / LIMIT
