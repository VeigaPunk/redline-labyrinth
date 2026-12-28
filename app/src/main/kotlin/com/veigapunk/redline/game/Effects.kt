package com.veigapunk.redline.game

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The redline: a bright fading tail, a faint record of the whole attempt, and the ghost of the last one. */
class Trail {
    private val tx = FloatArray(TAIL)
    private val ty = FloatArray(TAIL)
    private val jump = BooleanArray(TAIL)
    private var head = 0
    private var size = 0

    private var attempt = Path()
    private var ghost = Path()
    private var hasGhost = false
    private var attemptPoints = 0
    private var lastX = 0f
    private var lastY = 0f
    private var dirX = 0f
    private var dirY = 0f
    private var seenX = 0f
    private var seenY = 0f
    private var reach = 0f

    private val bucket = Path()
    private val wide = Theme.stroke(Theme.RED, 9f).apply { strokeCap = Paint.Cap.BUTT }
    private val core = Theme.stroke(0xFFFF6B58.toInt(), 3.2f).apply { strokeCap = Paint.Cap.BUTT }
    private val faint = Theme.stroke(Theme.alpha(Theme.RED, 0.2f), 2f)
    private val dim = Theme.stroke(Theme.alpha(0xFFFF8A7E.toInt(), 0.3f), 2f)

    fun reset(x: Float, y: Float) {
        size = 0
        head = 0
        attempt.rewind()
        attempt.moveTo(x, y)
        attemptPoints = 1
        lastX = x; lastY = y; seenX = x; seenY = y; dirX = 0f; dirY = 0f; reach = 0f
        push(x, y, true)
    }

    fun clearGhost() {
        hasGhost = false
        ghost.rewind()
    }

    /** The attempt just ended: keep its line as the ghost. */
    fun toGhost(x: Float, y: Float) {
        attempt.lineTo(seenX, seenY)
        attempt.lineTo(x, y)
        val t = ghost
        ghost = attempt
        attempt = t
        attempt.rewind()
        hasGhost = true
    }

    private fun push(x: Float, y: Float, cut: Boolean) {
        tx[head] = x; ty[head] = y; jump[head] = cut
        head = (head + 1) % TAIL
        if (size < TAIL) size++
    }

    /** Call at a fixed rate; the tail's fade is counted in samples. */
    fun sample(x: Float, y: Float, cut: Boolean) {
        push(x, y, cut)
        if (attemptPoints >= MAX_POINTS) return
        if (cut) {
            attempt.moveTo(x, y)
            lastX = x; lastY = y; seenX = x; seenY = y; dirX = 0f; dirY = 0f; reach = 0f
            attemptPoints++
            return
        }
        val dx = x - lastX
        val dy = y - lastY
        val d = hypot(dx, dy)
        if (d < 3f) return
        // Straight runs collapse into one segment, so long attempts stay cheap to draw.
        if (dirX == 0f && dirY == 0f) {
            dirX = dx / d; dirY = dy / d
        } else if (abs(dx * dirY - dy * dirX) > 1.2f || dx * dirX + dy * dirY < reach - 1f) {
            attempt.lineTo(seenX, seenY)
            attemptPoints++
            lastX = seenX; lastY = seenY
            val nx = x - lastX
            val ny = y - lastY
            val n = hypot(nx, ny)
            dirX = if (n > 0.5f) nx / n else 0f
            dirY = if (n > 0.5f) ny / n else 0f
            reach = n
        }
        reach = maxOf(reach, (x - lastX) * dirX + (y - lastY) * dirY)
        seenX = x; seenY = y
    }

    fun drawGhost(c: Canvas) {
        if (hasGhost) c.drawPath(ghost, dim)
    }

    fun draw(c: Canvas, x: Float, y: Float, alive: Boolean) {
        c.drawPath(attempt, faint)
        c.drawLine(lastX, lastY, seenX, seenY, faint)
        if (size < 2) return
        val per = TAIL / BUCKETS
        var newest = 0
        for (b in 0 until BUCKETS) {
            // Bucket 0 is the freshest part, next to the ember.
            if (newest >= size - 1) break
            bucket.rewind()
            if (b == 0 && alive) bucket.moveTo(x, y) else bucket.moveTo(at(tx, newest), at(ty, newest))
            val last = minOf(newest + per, size - 1)
            for (i in newest + (if (b == 0) 0 else 1)..last) {
                val idx = ((head - 1 - i) % TAIL + TAIL) % TAIL
                val newer = (idx + 1) % TAIL
                val cut = i > 0 && jump[newer]
                if (cut) bucket.moveTo(tx[idx], ty[idx]) else bucket.lineTo(tx[idx], ty[idx])
            }
            val f = 1f - b.toFloat() / BUCKETS
            wide.alpha = (f * f * 80).toInt()
            core.alpha = (f * f * 235).toInt() + 10
            core.strokeWidth = 1.8f + 2.6f * f
            c.drawPath(bucket, wide)
            c.drawPath(bucket, core)
            newest = last
        }
    }

    private fun at(a: FloatArray, i: Int) = a[((head - 1 - i) % TAIL + TAIL) % TAIL]

    companion object {
        const val TAIL = 96
        const val BUCKETS = 12
        const val MAX_POINTS = 3000
    }
}

/** Fixed pools of sparks and expanding rings. Nothing is allocated while playing. */
class Particles {
    private val x = FloatArray(N)
    private val y = FloatArray(N)
    private val vx = FloatArray(N)
    private val vy = FloatArray(N)
    private val age = FloatArray(N)
    private val life = FloatArray(N)
    private val size = FloatArray(N)
    private val color = IntArray(N)
    private var next = 0

    private val rx = FloatArray(R)
    private val ry = FloatArray(R)
    private val rAge = FloatArray(R) { 1f }
    private val rTo = FloatArray(R)
    private val rColor = IntArray(R)
    private var rNext = 0

    private val fill = Theme.fill()
    private val line = Theme.stroke(Theme.WHITE, 2f)
    private var seed = 12345

    private fun rnd(): Float {
        seed = seed * 1103515245 + 12345
        return (seed ushr 16 and 0x7FFF) / 32768f
    }

    fun clear() {
        life.fill(0f)
        rAge.fill(1f)
    }

    fun burst(px: Float, py: Float, count: Int, tint: Int, speed: Float, big: Float) {
        for (i in 0 until count) {
            val a = (i + rnd()) / count * 6.2832f
            val v = speed * (0.35f + 0.65f * rnd())
            x[next] = px; y[next] = py
            vx[next] = cos(a) * v; vy[next] = sin(a) * v
            age[next] = 0f
            life[next] = 0.35f + 0.35f * rnd()
            size[next] = big * (0.5f + 0.5f * rnd())
            color[next] = if (i % 4 == 0) Theme.WHITE else tint
            next = (next + 1) % N
        }
    }

    fun ring(px: Float, py: Float, to: Float, tint: Int) {
        rx[rNext] = px; ry[rNext] = py; rAge[rNext] = 0f; rTo[rNext] = to; rColor[rNext] = tint
        rNext = (rNext + 1) % R
    }

    fun update(dt: Float) {
        for (i in 0 until N) {
            if (age[i] >= life[i]) continue
            age[i] += dt
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            val drag = 1f - 4.2f * dt
            vx[i] *= drag; vy[i] *= drag
        }
        for (i in 0 until R) if (rAge[i] < 1f) rAge[i] = minOf(1f, rAge[i] + dt / 0.5f)
    }

    fun draw(c: Canvas) {
        for (i in 0 until N) {
            if (age[i] >= life[i]) continue
            val f = 1f - age[i] / life[i]
            fill.color = color[i]
            fill.alpha = (f * 255).toInt()
            val s = size[i] * (0.4f + 0.6f * f)
            c.drawRect(x[i] - s, y[i] - s, x[i] + s, y[i] + s, fill)
        }
        for (i in 0 until R) {
            if (rAge[i] >= 1f) continue
            val f = rAge[i]
            val e = 1f - (1f - f) * (1f - f)
            line.color = rColor[i]
            line.alpha = ((1f - f) * 220).toInt()
            line.strokeWidth = 3.4f * (1f - f) + 0.6f
            c.drawCircle(rx[i], ry[i], 6f + rTo[i] * e, line)
        }
    }

    companion object {
        const val N = 160
        const val R = 10
    }
}
