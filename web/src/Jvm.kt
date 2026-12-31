@file:Suppress("PackageDirectoryMismatch")

package ru.akimov.podhod.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/** The few things from Java that the engine uses and JavaScript does not have. */
object Math {
    fun toRadians(d: Double) = d / 180 * PI

    fun toDegrees(r: Double) = r * 180 / PI

    fun pow(a: Double, b: Double) = a.pow(b)
}

object System {
    fun nanoTime() = (js("performance.now()").unsafeCast<Double>() * 1e6).toLong()
}

private val spec = Regex("%(0?)(\\d*)(?:\\.(\\d+))?([dfs])")

/** Only %d, %02d, %.1f and %s: nothing else is used. */
fun String.format(vararg args: Any?): String {
    var i = 0
    return spec.replace(this) { m ->
        val (zero, width, digits, kind) = m.destructured
        val a = args[i++]
        val s =
            when (kind) {
                "f" -> fixed((a as Number).toDouble(), digits.ifEmpty { "6" }.toInt())
                else -> a.toString()
            }
        s.padStart(width.ifEmpty { "0" }.toInt(), if (zero == "0") '0' else ' ')
    }
}

private fun fixed(v: Double, n: Int): String {
    val k = 10.0.pow(n)
    val r = floor(abs(v) * k + 0.5)
    val s = r.toLong().toString().padStart(n + 1, '0')
    val sign = if (v < 0 && r > 0) "-" else ""
    return sign + if (n == 0) s else s.dropLast(n) + "." + s.takeLast(n)
}

fun DoubleArray.binarySearch(v: Double): Int {
    var lo = 0
    var hi = size - 1
    while (lo <= hi) {
        val mid = (lo + hi) / 2
        if (this[mid] < v) lo = mid + 1 else if (this[mid] > v) hi = mid - 1 else return mid
    }
    return -(lo + 1)
}
