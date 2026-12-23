package t

const val LIMIT = 3

@Target(AnnotationTarget.EXPRESSION, AnnotationTarget.LOCAL_VARIABLE, AnnotationTarget.TYPE)
@Retention(AnnotationRetention.SOURCE)
annotation class Mark

fun loops(c: Boolean, x: Int) {
  for (i in 0..1) { println(LIMIT * 2) }
  while (c) { println(LIMIT * 3) }
  do { println(LIMIT * 4) } while (c)
  try { println(1) } catch (e: Exception) { println(LIMIT * 5) } finally { println(LIMIT * 6) }
  if (c) println(1) else { println(LIMIT * 7) }
  when (x) { 1 -> { println(LIMIT * 8) } }
  outer@ for (i in 0..1) { println(LIMIT * 9) }
  val o = object { fun g() = LIMIT * 10 }
  suspend fun g() { println(LIMIT * 11) }
  println(o)
}
fun lambda() = run { println(LIMIT * 2) }
fun goesOn() = true
    && false
fun elvis(x: Int?) = x
    ?: 1 == 2
fun newLine(): Int {
  val a = 1
  -2 * 3
  return a
}
fun inBrackets() = listOf(1
    + 2)
fun noSubject(c: Boolean) = when {
  c -> 2
  -1 > 0 -> 3
  else -> 4
}
fun called() {
  val y = 1 + 2
  (4)
  println(y)
}
fun safe() = 1 + 2?.hashCode()!!
fun template() = run { "${2 * 3}" }
fun reference() = Int::class.simpleName + (2 * 3)
fun conditional(c: Boolean) = (if (c) 1 else 2 * 3)
fun labelled(): Int = run { return@run(1 + 2) }
fun returned(x: Int): Int { return x - 1 }
fun incremented(x: Int): Int { var y = x; ++y; return y + (2 * 3) }
fun spaced() = - 1
fun literal() = -1 + 2
fun plus() = +1 + 2
fun infixes() {
  println(1 shl (2))
  println(1 shl -1)
  println(1 shl +1)
  println(true and !false)
  println(1 shl LIMIT)
}
fun negatedIs() = false == false !is Boolean
fun negatedIn() = false == false !in setOf(true)
fun typeArguments() = emptyList<Map<String, Int>>().size + (2 * 3)
fun comparisons() = LIMIT < LIMIT && LIMIT > 0
fun functionTypes() = listOf<(Int) -> Unit>().size + (2 * 3)
fun annotated() = @Mark 1 + 2
fun annotatedArguments() = @Suppress("x") (2 * 3)
@JvmName ("named") fun renamed() = 2 * 4
fun annotatedLocal() {
  @[Mark] val y = 2 * 3
  @t.Mark val z = 2 * 4
  println(y + z)
}
fun receivers() {
  fun Int.a(): Int? = LIMIT * 2
  fun Int.b(): Map<String, Int> = mapOf("a" to LIMIT * 3)
  fun Int.c(): () -> Int = { LIMIT * 4 }
  fun Int.d(): suspend () -> Int = { LIMIT * 5 }
  fun Int.e(): Int.() -> Int = { LIMIT * 6 }
  fun Int.f(): Int = LIMIT * 2
  fun Int.q(): kotlin.Int = LIMIT * 3
  fun Int.c2(): () -> Int = (LIMIT * 4)::toInt
  fun Int.e2(): Int.() -> Int = (LIMIT * 6)::plus
  fun Int.n(): ((Int) -> Int)? = (LIMIT * 7)::plus
  fun Int.t(): @Mark Int = LIMIT * 8
  fun <T : () -> Unit> T.r() = LIMIT * 9
  fun Int.p(x: List<Int>) = LIMIT * 2 + listOf(2 * 3).size
  fun Int.h() {
    println(1)
    println(LIMIT * 10)
  }
  println(2 * 3)
  println(1.a())
}
fun anonymous() = fun(x: Int) = LIMIT * 2 + x
fun strings() = "a" + "b"
fun branches(x: Any) = when (x) {
  is Int -> LIMIT * 2
  else -> 0
}
fun inLambda() = run {
  fun g() = LIMIT * 2
  g()
}
fun indexed() = "ab"[0] + 1
fun bang() = LIMIT!! + 1
fun safeInverted() = LIMIT?.inv()
fun inverted() = LIMIT.inv() + 1
fun returnedSum(): Int { return 1 + 2 * 3 }
fun anonymousArgument() = listOf(1).map(fun(x: Int) = x + 2 * 3)
fun generic() = listOf<Int>(1) + 2
fun nested() = listOf<Comparable<Int>>(1) + 2
fun nullable() = listOf<Int?>(1) + 2
fun bracketedAnnotation() = 3 * @[Mark] 1 + 2
fun qualifiedAnnotation() = 3 * @t.Mark 1 + 2
fun annotationArguments() = 3 * @Suppress("x") 1 + 2
fun Int.self() = this@self + 2 * 3
fun widened() = LIMIT.toLong() + 1
fun invertedParameter(x: Int) = x.inv() + 2 * 3
fun <T> one(x: Int) = x
fun functionArgument() = one<(Int) -> Int>(1) + 2
fun ifCompare(c: Boolean) = if (c) LIMIT < LIMIT else LIMIT > LIMIT
fun lambdaDefault() {
  class L(val f: () -> Int = { 1 }) { fun g() = LIMIT * 2 }
  println(L().g())
}
