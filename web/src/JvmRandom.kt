@file:Suppress("PackageDirectoryMismatch")

package java.util

class Random(seed: Int) {
    private val r = kotlin.random.Random(seed)

    fun nextInt(n: Int) = r.nextInt(n)

    fun nextDouble() = r.nextDouble()

    fun nextFloat() = r.nextFloat()
}
