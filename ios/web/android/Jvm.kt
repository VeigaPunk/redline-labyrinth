// The few JVM names the game's sources use without importing them. They sit in package `kotlin`, which every file
// imports by default (build.sh passes -Xallow-kotlin-package).
@file:Suppress("unused", "NOTHING_TO_INLINE")

package kotlin

import kotlin.math.abs as absOf
import kotlin.math.ceil as ceilOf
import kotlin.math.cos as cosOf
import kotlin.math.floor as floorOf
import kotlin.math.sin as sinOf

object Math {
    const val PI = kotlin.math.PI
    fun abs(x: Double) = absOf(x)
    fun abs(x: Float) = absOf(x)
    fun abs(x: Int) = absOf(x)
    fun ceil(x: Double) = ceilOf(x)
    fun floor(x: Double) = floorOf(x)
    fun sin(x: Double) = sinOf(x)
    fun cos(x: Double) = cosOf(x)
    fun round(x: Double): Long = floorOf(x + 0.5).toLong()
    fun round(x: Float): Int = floorOf(x + 0.5f).toInt()
    fun toDegrees(x: Double) = x * 180 / PI
    fun toRadians(x: Double) = x * PI / 180
    fun floorMod(a: Int, b: Int) = a.mod(b)
    fun floorMod(a: Long, b: Long) = a.mod(b)
    fun floorDiv(a: Int, b: Int) = a.floorDiv(b)
    fun floorDiv(a: Long, b: Long) = a.floorDiv(b)
}

object System {
    private val identities: dynamic = js("new WeakMap()")
    private var lastIdentity = 0

    fun nanoTime(): Long = (js("performance.now()").unsafeCast<Double>() * 1e6).toLong()
    fun currentTimeMillis(): Long = js("Date.now()").unsafeCast<Double>().toLong()

    fun identityHashCode(o: Any): Int {
        val known = identities.get(o)
        if (known != undefined) return known.unsafeCast<Int>()
        identities.set(o, ++lastIdentity)
        return lastIdentity
    }

    fun arraycopy(from: ShortArray, at: Int, to: ShortArray, toAt: Int, n: Int) { from.copyInto(to, toAt, at, at + n) }
    fun arraycopy(from: FloatArray, at: Int, to: FloatArray, toAt: Int, n: Int) { from.copyInto(to, toAt, at, at + n) }
    fun arraycopy(from: IntArray, at: Int, to: IntArray, toAt: Int, n: Int) { from.copyInto(to, toAt, at, at + n) }
}

/** The page has one thread. */
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FIELD)
annotation class Volatile

@Target(AnnotationTarget.FUNCTION)
annotation class Synchronized

inline fun <T> synchronized(lock: Any, block: () -> T): T = block()
