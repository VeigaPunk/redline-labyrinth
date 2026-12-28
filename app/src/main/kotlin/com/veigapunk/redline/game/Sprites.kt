package com.veigapunk.redline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Glows and bodies baked once per tile size, so a frame is only bitmap copies.
 * All sizes are in world units (a tile is 40 units); [k] converts units to pixels.
 */
class Sprites(val k: Float) {
    /** Bitmap plus its half extent in world units, drawn centred. */
    class Sprite(val bmp: Bitmap, val half: Float)

    private val dst = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(c: Canvas, s: Sprite, x: Float, y: Float, alpha: Float = 1f, scale: Float = 1f) {
        val a = (alpha * 255f).toInt()
        if (a <= 0) return
        paint.alpha = min(255, a)
        val h = s.half * scale
        dst.set(x - h, y - h, x + h, y + h)
        c.drawBitmap(s.bmp, null, dst, paint)
    }

    /** Stretches a soft bar over the given box, for beams. */
    fun drawBar(c: Canvas, vertical: Boolean, l: Float, t: Float, r: Float, b: Float, alpha: Float) {
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        dst.set(l, t, r, b)
        c.drawBitmap(if (vertical) barV else barH, null, dst, paint)
    }

    val redGlow = glow(Theme.RED, 46f, 0.62f)
    val whiteGlow = glow(Theme.WHITE, 60f, 0.5f)
    val iceGlow = glow(Theme.CYAN, 26f, 0.5f)
    val amberGlow = glow(Theme.AMBER, 30f, 0.5f)
    val padGlow = glow(Theme.PAD, 30f, 0.45f)
    val keyGlow = Array(3) { glow(Theme.KEYS[it], 30f, 0.4f) }

    val ember = bake(16f) { c ->
        val p = Theme.fill()
        val r = RectF(-12f, -12f, 12f, 12f)
        p.shader = LinearGradient(0f, -12f, 0f, 12f, 0xFFFF6A55.toInt(), 0xFFE8281F.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 4.2f, 4.2f, p)
        p.shader = RadialGradient(
            0f, 0f, 11f, intArrayOf(0xFFFFFFFF.toInt(), 0xF0FFF1E6.toInt(), 0x90FFB199.toInt(), 0x00FF5A45),
            floatArrayOf(0f, 0.32f, 0.62f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawCircle(0f, 0f, 11f, p)
        val s = Theme.stroke(0x66FFFFFF, 0.9f)
        c.drawRoundRect(RectF(-11.3f, -11.3f, 11.3f, 11.3f), 3.8f, 3.8f, s)
    }

    /** Toothed rotor: clearly a machine part, never a plain ball. */
    val drone = bake(16f) { c ->
        val p = Theme.fill(Theme.ICE)
        for (i in 0 until 6) {
            c.save()
            c.rotate(i * 60f)
            c.drawRoundRect(RectF(-2.6f, -13.6f, 2.6f, -7f), 1.2f, 1.2f, p)
            c.restore()
        }
        c.drawCircle(0f, 0f, 10.6f, p)
        p.color = Theme.HAZARD_CORE
        c.drawCircle(0f, 0f, 7.4f, p)
        val s = Theme.stroke(Theme.CYAN, 1.7f)
        c.drawArc(RectF(-4.4f, -4.4f, 4.4f, 4.4f), 20f, 100f, false, s)
        c.drawArc(RectF(-4.4f, -4.4f, 4.4f, 4.4f), 200f, 100f, false, s)
        p.color = Theme.ICE
        c.drawCircle(0f, 0f, 1.7f, p)
    }

    /** Smaller rotor used along orbiter arms. */
    val bead = bake(14f) { c ->
        val p = Theme.fill(Theme.ICE)
        val path = Path()
        for (i in 0 until 6) {
            val a = i * PI / 3 + PI / 6
            val x = (cos(a) * 11.2).toFloat()
            val y = (sin(a) * 11.2).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, p)
        p.color = Theme.HAZARD_CORE
        c.drawCircle(0f, 0f, 6.6f, p)
        p.color = Theme.CYAN
        c.drawCircle(0f, 0f, 2.4f, p)
    }

    val hub = bake(16f) { c ->
        val p = Theme.fill(Theme.ICE)
        c.drawRoundRect(RectF(-11f, -11f, 11f, 11f), 3f, 3f, p)
        p.color = Theme.HAZARD_CORE
        c.drawRoundRect(RectF(-8f, -8f, 8f, 8f), 2f, 2f, p)
        c.drawCircle(0f, 0f, 4.4f, Theme.stroke(Theme.CYAN, 1.8f))
    }

    /** Power cell: an upright capsule with charge bars. */
    val cell = bake(16f) { c ->
        val p = Theme.fill(Theme.AMBER)
        c.drawRoundRect(RectF(-3f, -12.5f, 3f, -8f), 1.4f, 1.4f, p)
        c.drawRoundRect(RectF(-7.4f, -10f, 7.4f, 12f), 3.4f, 3.4f, p)
        p.color = 0xFF2B1A02.toInt()
        c.drawRoundRect(RectF(-5.2f, -7.8f, 5.2f, 9.8f), 1.9f, 1.9f, p)
        p.color = 0xFFFFE0A0.toInt()
        for (i in 0 until 3) c.drawRoundRect(RectF(-3.4f, -5.9f + i * 5.2f, 3.4f, -2.4f + i * 5.2f), 0.8f, 0.8f, p)
    }

    val keys = Array(3) { i ->
        bake(18f) { c ->
            val p = Theme.fill(Theme.KEYS[i])
            c.drawRoundRect(RectF(-13f, -9f, 13f, 9f), 2.8f, 2.8f, p)
            p.color = 0xFF10141B.toInt()
            c.drawRoundRect(RectF(-11f, -7f, 11f, 7f), 1.6f, 1.6f, p)
            mark(c, i, -4.4f, 0f, 4.6f, Theme.KEYS[i])
            p.color = Theme.KEYS[i]
            c.drawRect(3.4f, -3.6f, 9f, -1.8f, p)
            c.drawRect(3.4f, 0.4f, 7.4f, 2.2f, p)
        }
    }

    val pads = Array(3) { i ->
        bake(20f) { c ->
            val s = Theme.stroke(Theme.PAD, 2.2f)
            for (q in 0 until 4) c.drawArc(RectF(-15f, -15f, 15f, 15f), q * 90f + 12f, 66f, false, s)
            s.strokeWidth = 1.2f
            s.alpha = 150
            c.drawCircle(0f, 0f, 10.5f, s)
            val p = Theme.fill(Theme.PAD)
            for (n in 0..i) {
                val x = (n - i / 2f) * 5f
                c.drawRoundRect(RectF(x - 1.3f, -5f, x + 1.3f, 5f), 1f, 1f, p)
            }
        }
    }

    private val barH = bar(false)
    private val barV = bar(true)

    private fun bar(vertical: Boolean): Bitmap {
        val n = 64
        val bmp = Bitmap.createBitmap(if (vertical) n else 4, if (vertical) 4 else n, Bitmap.Config.ARGB_8888)
        val p = Paint()
        val colors = intArrayOf(0x0058D6FF, 0x3058D6FF, 0xA058D6FF.toInt(), 0xFFEFFBFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFEFFBFF.toInt(), 0xA058D6FF.toInt(), 0x3058D6FF, 0x0058D6FF)
        val stops = floatArrayOf(0f, 0.2f, 0.38f, 0.44f, 0.5f, 0.56f, 0.62f, 0.8f, 1f)
        val e = n.toFloat()
        p.shader = if (vertical) LinearGradient(0f, 0f, e, 0f, colors, stops, Shader.TileMode.CLAMP)
        else LinearGradient(0f, 0f, 0f, e, colors, stops, Shader.TileMode.CLAMP)
        Canvas(bmp).drawRect(0f, 0f, e, e, p)
        return bmp
    }

    private inline fun bake(half: Float, paintIt: (Canvas) -> Unit): Sprite {
        val px = ceil(half * 2 * k).toInt().coerceAtLeast(2)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(px / 2f, px / 2f)
        c.scale(px / (half * 2), px / (half * 2))
        paintIt(c)
        return Sprite(bmp, half)
    }

    private fun glow(color: Int, half: Float, strength: Float): Sprite = bake(half) { c ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rgb = color and 0xFFFFFF
        fun a(f: Float) = rgb or ((f * strength * 255).toInt() shl 24)
        p.shader = RadialGradient(
            0f, 0f, half, intArrayOf(a(1f), a(0.55f), a(0.2f), a(0.05f), rgb), floatArrayOf(0f, 0.25f, 0.5f, 0.76f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawCircle(0f, 0f, half, p)
    }

    companion object {
        /** Keycard shapes: 0 triangle, 1 diamond, 2 ring. */
        fun mark(c: Canvas, i: Int, x: Float, y: Float, r: Float, color: Int) {
            val p = Theme.fill(color)
            when (i) {
                0 -> {
                    val path = Path()
                    path.moveTo(x, y - r)
                    path.lineTo(x + r * 0.95f, y + r * 0.75f)
                    path.lineTo(x - r * 0.95f, y + r * 0.75f)
                    path.close()
                    c.drawPath(path, p)
                }
                1 -> {
                    val path = Path()
                    path.moveTo(x, y - r * 1.1f)
                    path.lineTo(x + r * 0.9f, y)
                    path.lineTo(x, y + r * 1.1f)
                    path.lineTo(x - r * 0.9f, y)
                    path.close()
                    c.drawPath(path, p)
                }
                else -> {
                    val s = Theme.stroke(color, r * 0.55f)
                    c.drawCircle(x, y, r * 0.7f, s)
                }
            }
        }
    }
}
