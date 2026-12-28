package com.veigapunk.redline.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** World units per tile. The simulation is unit-based; the renderer scales units to pixels. */
const val TILE = 40.0

/** Fixed simulation rate. */
const val TICKS_PER_SECOND = 120
const val DT = 1.0 / TICKS_PER_SECOND

/** Half extent of the ember used against walls (60% of a tile). */
const val BODY_HALF = 12.0

/** Half extent used against hazards: 2 units smaller on each side so grazes are forgiven. */
const val HIT_HALF = 10.0

/** Ember speed in units per second (4.8 tiles). */
const val PLAYER_SPEED = 192.0
const val PLAYER_STEP = PLAYER_SPEED * DT

fun circleHitsBox(cx: Double, cy: Double, r: Double, bx: Double, by: Double, half: Double): Boolean {
    val dx = max(0.0, abs(cx - bx) - half)
    val dy = max(0.0, abs(cy - by) - half)
    return dx * dx + dy * dy < r * r
}

/** Segment against an axis-aligned square, using the slab method. */
fun segmentHitsBox(
    x1: Double, y1: Double, x2: Double, y2: Double,
    bx: Double, by: Double, half: Double,
): Boolean {
    var t0 = 0.0
    var t1 = 1.0
    val dx = x2 - x1
    val dy = y2 - y1
    if (abs(dx) < 1e-9) {
        if (abs(x1 - bx) >= half) return false
    } else {
        val a = (bx - half - x1) / dx
        val b = (bx + half - x1) / dx
        t0 = max(t0, min(a, b)); t1 = min(t1, max(a, b))
        if (t0 >= t1) return false
    }
    if (abs(dy) < 1e-9) {
        if (abs(y1 - by) >= half) return false
    } else {
        val a = (by - half - y1) / dy
        val b = (by + half - y1) / dy
        t0 = max(t0, min(a, b)); t1 = min(t1, max(a, b))
        if (t0 >= t1) return false
    }
    return true
}

/** Fractional part that is always in 0..1, also for negative input. */
fun frac(v: Double): Double {
    val f = v - Math.floor(v)
    return if (f >= 1.0) 0.0 else f
}
