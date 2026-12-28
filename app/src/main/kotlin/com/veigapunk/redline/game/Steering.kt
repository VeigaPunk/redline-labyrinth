package com.veigapunk.redline.game

import android.graphics.Canvas
import android.view.KeyEvent
import com.veigapunk.redline.core.Settings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/** Merges touch, keyboard and gamepad into one steering direction. Coordinates are design units. */
class Steering(private val settings: Settings) {
    private var pointer = NONE
    private var anchorX = 0f
    private var anchorY = 0f
    private var fingerX = 0f
    private var fingerY = 0f
    private var touchX = 0f
    private var touchY = 0f

    private var padX = 0f
    private var padY = 0f

    private var keyBits = 0
    private var axisX = 0f
    private var axisY = 0f
    private val line = Theme.stroke(Theme.WHITE, 3f)
    private val fill = Theme.fill()
    private var glow = 0f

    /** Result, a unit vector or zero. */
    var x = 0f
        private set
    var y = 0f
        private set

    fun layout(left: Float, right: Float, height: Float) {
        padX = if (settings.padOnRight) right - PAD_RADIUS - 60f else left + PAD_RADIUS + 60f
        padY = height - PAD_RADIUS - 56f
    }

    fun reset() {
        pointer = NONE
        touchX = 0f; touchY = 0f
        keyBits = 0
        axisX = 0f; axisY = 0f
        resolve()
    }

    /** Returns true when this pointer now steers. */
    fun down(id: Int, px: Float, py: Float): Boolean {
        if (pointer != NONE) return false
        if (settings.dpad && hypot(px - padX, py - padY) > PAD_RADIUS * 1.5f) return false
        pointer = id
        anchorX = px; anchorY = py
        move(id, px, py)
        return true
    }

    fun move(id: Int, px: Float, py: Float) {
        if (id != pointer) return
        fingerX = px; fingerY = py
        if (settings.dpad) {
            val dx = px - padX
            val dy = py - padY
            if (hypot(dx, dy) < PAD_RADIUS * 0.2f) {
                touchX = 0f; touchY = 0f
            } else {
                val a = round(atan2(dy, dx) / (PI / 4)) * (PI / 4)
                touchX = cos(a).toFloat()
                touchY = sin(a).toFloat()
            }
        } else {
            var dx = px - anchorX
            var dy = py - anchorY
            val d = hypot(dx, dy)
            // The anchor trails behind a long drag, so reversing direction never needs a big movement.
            if (d > REACH) {
                anchorX = px - dx / d * REACH
                anchorY = py - dy / d * REACH
                dx = px - anchorX
                dy = py - anchorY
            }
            if (d < DEAD_ZONE) {
                touchX = 0f; touchY = 0f
            } else {
                val l = hypot(dx, dy)
                touchX = dx / l
                touchY = dy / l
                // Nearly straight drags become exactly straight: corridors reward it.
                if (abs(touchY) < SNAP) {
                    touchY = 0f; touchX = if (touchX > 0) 1f else -1f
                } else if (abs(touchX) < SNAP) {
                    touchX = 0f; touchY = if (touchY > 0) 1f else -1f
                }
            }
        }
        resolve()
    }

    fun up(id: Int) {
        if (id != pointer) return
        pointer = NONE
        touchX = 0f; touchY = 0f
        resolve()
    }

    fun key(code: Int, down: Boolean): Boolean {
        val bit = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> 1
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> 2
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> 4
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> 8
            else -> return false
        }
        keyBits = if (down) keyBits or bit else keyBits and bit.inv()
        resolve()
        return true
    }

    fun axes(ax: Float, ay: Float) {
        val on = hypot(ax, ay) > 0.32f
        axisX = if (on) ax else 0f
        axisY = if (on) ay else 0f
        resolve()
    }

    private fun resolve() {
        var rx = touchX
        var ry = touchY
        if (rx == 0f && ry == 0f) {
            rx = axisX; ry = axisY
            if (rx != 0f || ry != 0f) {
                if (abs(ry) < abs(rx) * SNAP) ry = 0f else if (abs(rx) < abs(ry) * SNAP) rx = 0f
            }
        }
        if (rx == 0f && ry == 0f) {
            rx = (if (keyBits and 2 != 0) 1f else 0f) - (if (keyBits and 1 != 0) 1f else 0f)
            ry = (if (keyBits and 8 != 0) 1f else 0f) - (if (keyBits and 4 != 0) 1f else 0f)
        }
        val l = hypot(rx, ry)
        x = if (l > 0f) rx / l else 0f
        y = if (l > 0f) ry / l else 0f
    }

    fun update(dt: Float) {
        glow += ((if (pointer != NONE) 1f else 0f) - glow) * minOf(1f, dt * 14f)
    }

    fun draw(c: Canvas) {
        if (settings.dpad) {
            fill.color = Theme.alpha(Theme.INK, 0.35f)
            c.drawCircle(padX, padY, PAD_RADIUS, fill)
            line.color = Theme.alpha(Theme.WHITE, 0.16f + 0.14f * glow)
            line.strokeWidth = 3f
            c.drawCircle(padX, padY, PAD_RADIUS, line)
            for (i in 0 until 4) {
                val a = i * PI / 2
                val dx = cos(a).toFloat()
                val dy = sin(a).toFloat()
                val on = touchX * dx + touchY * dy > 0.5f
                line.color = if (on) Theme.RED else Theme.alpha(Theme.WHITE, 0.42f)
                line.strokeWidth = 7f
                val bx = padX + dx * PAD_RADIUS * 0.68f
                val by = padY + dy * PAD_RADIUS * 0.68f
                c.drawLine(bx + dx * 18f, by + dy * 18f, bx - dx * 8f - dy * 26f, by - dy * 8f + dx * 26f, line)
                c.drawLine(bx + dx * 18f, by + dy * 18f, bx - dx * 8f + dy * 26f, by - dy * 8f - dx * 26f, line)
            }
        } else if (pointer != NONE && glow > 0.02f) {
            line.color = Theme.alpha(Theme.WHITE, 0.2f * glow)
            line.strokeWidth = 3f
            c.drawCircle(anchorX, anchorY, REACH * 0.8f, line)
            fill.color = Theme.alpha(Theme.RED, 0.45f * glow)
            c.drawCircle(anchorX + touchX * REACH * 0.8f, anchorY + touchY * REACH * 0.8f, 22f, fill)
        }
    }

    companion object {
        private const val NONE = -1

        // Three design units are about one dp on a phone.
        private const val DEAD_ZONE = 26f
        private const val REACH = 120f
        private const val PAD_RADIUS = 200f
        private const val SNAP = 0.21f
    }
}
