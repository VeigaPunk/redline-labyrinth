package com.veigapunk.redline.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Every hazard is a pure function of room time, so rooms are deterministic and provably beatable. */
sealed class Hazard {
    /** True when a square of half extent [half] centred on ([px],[py]) touches the hazard at time [t]. */
    abstract fun hits(t: Double, px: Double, py: Double, half: Double, inflate: Double): Boolean
}

/** Moves along a waypoint path at constant speed, either back and forth or around a closed loop. */
class Drone(
    private val xs: DoubleArray,
    private val ys: DoubleArray,
    val loop: Boolean,
    /** Units per second. */
    val speed: Double,
    /** Fraction of the full cycle. */
    val phase: Double,
    val radius: Double,
) : Hazard() {
    val points: Int get() = xs.size
    fun pointX(i: Int) = xs[i]
    fun pointY(i: Int) = ys[i]

    private val legs = if (loop) xs.size else xs.size - 1
    private val legLength = DoubleArray(legs) { i ->
        val j = (i + 1) % xs.size
        hypot(xs[j] - xs[i], ys[j] - ys[i])
    }
    private val length = legLength.sum()
    private val cycle = if (loop) length else length * 2
    val period = cycle / speed

    fun locate(t: Double, out: DoubleArray) {
        var d = frac(t / period + phase) * cycle
        if (d > length) d = cycle - d
        var i = 0
        while (i < legs - 1 && d > legLength[i]) {
            d -= legLength[i]
            i++
        }
        val j = (i + 1) % xs.size
        val f = if (legLength[i] > 0.0) (d / legLength[i]).coerceIn(0.0, 1.0) else 0.0
        out[0] = xs[i] + (xs[j] - xs[i]) * f
        out[1] = ys[i] + (ys[j] - ys[i]) * f
    }

    private val tmp = DoubleArray(2)

    override fun hits(t: Double, px: Double, py: Double, half: Double, inflate: Double): Boolean {
        locate(t, tmp)
        return circleHitsBox(tmp[0], tmp[1], radius + inflate, px, py, half)
    }
}

/** Arms of drones rotating around a hub. */
class Orbiter(
    val cx: Double,
    val cy: Double,
    val arms: Int,
    /** Distances of the drones along each arm, in units. */
    val radii: DoubleArray,
    /** Signed revolutions per second; positive is clockwise on screen. */
    val spin: Double,
    val phase: Double,
    val radius: Double,
    val hubRadius: Double,
) : Hazard() {
    fun armAngle(t: Double, arm: Int): Double = 2.0 * PI * (frac(t * spin + phase) + arm.toDouble() / arms)

    override fun hits(t: Double, px: Double, py: Double, half: Double, inflate: Double): Boolean {
        if (hubRadius > 0.0 && circleHitsBox(cx, cy, hubRadius + inflate, px, py, half)) return true
        val reach = radii[radii.size - 1] + radius + inflate + half * 1.5
        val dx = px - cx
        val dy = py - cy
        if (dx * dx + dy * dy > reach * reach) return false
        for (a in 0 until arms) {
            val ang = armAngle(t, a)
            val c = cos(ang)
            val s = sin(ang)
            for (r in radii) {
                if (circleHitsBox(cx + c * r, cy + s * r, radius + inflate, px, py, half)) return true
            }
        }
        return false
    }
}

/** A laser between two emitters. Cycles off, charge-up, on. May slide sideways along its rail. */
class Beam(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    /** Seconds lit. */
    val on: Double,
    /** Seconds dark, including the charge-up. Zero means always lit. */
    val off: Double,
    val phase: Double,
    val sweepX: Double,
    val sweepY: Double,
    /** Seconds for a full there-and-back slide; 0 when fixed. */
    val sweepPeriod: Double,
    val sweepPhase: Double,
) : Hazard() {
    val period = on + off
    val vertical = x1 == x2

    /** Seconds since the beam last switched on. Lit while below [on]. */
    private fun clock(t: Double): Double = frac(t / period + phase) * period

    fun isLit(t: Double): Boolean = off <= 0.0 || clock(t) < on

    /** 0 while idle, rising to 1 over the charge-up just before the beam fires. */
    fun charge(t: Double): Double {
        if (off <= 0.0) return 0.0
        val left = period - clock(t)
        return if (isLit(t) || left > WARN) 0.0 else 1.0 - left / WARN
    }

    /** 0..1..0 position along the slide. */
    fun slide(t: Double): Double {
        if (sweepPeriod <= 0.0) return 0.0
        val f = frac(t / sweepPeriod + sweepPhase)
        return if (f < 0.5) f * 2 else 2 - f * 2
    }

    override fun hits(t: Double, px: Double, py: Double, half: Double, inflate: Double): Boolean {
        if (!isLit(t)) return false
        val s = slide(t)
        val ox = sweepX * s
        val oy = sweepY * s
        return segmentHitsBox(x1 + ox, y1 + oy, x2 + ox, y2 + oy, px, py, half + THICKNESS + inflate)
    }

    companion object {
        const val WARN = 0.55
        const val THICKNESS = 3.0
    }
}

/** A solid block that slams along one axis, waits, and pulls back. Pushes, and kills when it pins. */
class Crusher(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val dx: Double,
    val dy: Double,
    val slam: Double,
    val hold: Double,
    val back: Double,
    val rest: Double,
    val phase: Double,
) {
    val period = slam + hold + back + rest

    /** Position along the stroke: 0 at rest, 1 fully extended. The slam accelerates. */
    fun stroke(t: Double): Double {
        var c = frac(t / period + phase) * period
        if (c < rest) return 0.0
        c -= rest
        if (c < slam) {
            val f = c / slam
            return f * f
        }
        c -= slam
        if (c < hold) return 1.0
        c -= hold
        return 1.0 - c / back
    }

    /** 0..1 over the last moments before a slam. */
    fun charge(t: Double): Double {
        val c = frac(t / period + phase) * period
        if (c >= rest) return 0.0
        val left = rest - c
        return if (left > 0.45) 0.0 else 1.0 - left / 0.45
    }

    fun left(t: Double) = x + dx * stroke(t)
    fun top(t: Double) = y + dy * stroke(t)

    fun overlaps(t: Double, px: Double, py: Double, half: Double): Boolean {
        val s = stroke(t)
        val l = x + dx * s
        val tp = y + dy * s
        return px + half > l && px - half < l + w && py + half > tp && py - half < tp + h
    }
}
