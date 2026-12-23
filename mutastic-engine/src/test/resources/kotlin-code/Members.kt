package u

const val LIMIT = 3
const val NAME = "x"

open class Base { companion object { const val B = 1 } }

@JvmName("renamed") @Suppress("UNUSED") fun first() = 2 * 3
@get:JvmName("size") @get:Suppress("x") val p: Int get() = 2 * 3
@JvmName(NAME) fun byConstant() = 2 * 3
fun template() = "${object { fun g() = LIMIT * 2 }.g()}"
fun dotted() = object { fun g() = 1 }.g() + 2 * 3
fun twice() = object { fun g() = "${2 * 3}" }
val x = object { fun f() = 1 }.f() + 2 * 3
fun interface Action { fun run(): Int; fun h() = LIMIT * 2 }
class P(val a: Int) {
  constructor(g: () -> Int = { 1 }) : this(g()) { listOf(1).forEach { println(it + 2 * 3) } }
}
var q = 1
  get() = 2 * 3
  set(value) { field = value + 2 * 4 }
fun outer() { class L { inner class N { fun g() = 2 * 3 } } }
fun <T : () -> Unit> T.ext() = 2 * 3
fun blockBody(): Int { return LIMIT * 2 }
val Int.ext2 get() = LIMIT * 2
val y get() = with(mapOf(1 to 2)) { get(1)!! } + 2 * 3
val z get() = mapOf(1 to 2).get(1)!! + 2 * 3
fun second() = 2 * 4
var w = 1
  private set
class D private constructor(val x: Int) : Base() { fun f() = LIMIT + 1 }
class W<T, U> : Base() where T : Any, U : Any { fun f() = LIMIT + 2 }
enum class E { A { override fun g() = LIMIT }; open fun g() = 0; fun k() = 2 * 3 }
fun usesLimit() = LIMIT * 5
fun template2() = "${1 + object { fun g() = 2 }.g()}"
fun outer2() { class L { inner class Holder } }
object Holder { const val C = 1 }
fun usesHolder() = Holder.C * 2
enum class G { X, Y }
fun afterEnum() = 2 * 3
@JvmName("y${1}") fun byTemplate() = 2 * 3
val get = 1
val getter get() = get + 2 * 3
