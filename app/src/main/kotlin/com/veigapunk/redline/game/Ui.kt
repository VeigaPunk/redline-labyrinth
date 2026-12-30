package com.veigapunk.redline.game

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.veigapunk.redline.core.Medal

/** One touchable thing on a menu. */
class Widget(val id: Int, val kind: Kind, val l: Float, val t: Float, val r: Float, val b: Float, val label: String, var enabled: Boolean = true) {
    enum class Kind { PRIMARY, SECONDARY, GHOST, PAUSE, BACK, CARD, TAB, TOGGLE, SLIDER, SEGMENT }

    var on = false
    var value = 0f
    var press = 0f
    /** Touch hit bounds in design units, kept clear of other widgets' hit bounds. Drawn bounds stay [l], [t], [r], [b]. */
    var touchL = l
    var touchT = t
    var touchR = r
    var touchB = b
    val cx get() = (l + r) / 2
    val cy get() = (t + b) / 2
    fun hit(x: Float, y: Float, slop: Float) = x >= touchL - slop && x <= touchR + slop && y >= touchT - slop && y <= touchB + slop
}

/** Shared drawing vocabulary for menus and the in-room display. */
class Ui {
    val display = Theme.text(Theme.display, Theme.TEXT, 0.02f)
    val label = Theme.text(Theme.label, Theme.TEXT, 0.12f)
    val body = Theme.text(Theme.body, Theme.MUTED, 0.01f)
    val fill = Theme.fill()
    val line = Theme.stroke(Theme.LINE, 2f)
    private val rect = RectF()
    private val path = Path()

    fun text(c: Canvas, p: Paint, s: String, x: Float, baseline: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT) {
        p.textSize = size
        p.color = color
        p.textAlign = align
        // Trailing letter spacing would push centred and right-aligned text off by half a gap.
        val nudge = when (align) {
            Paint.Align.CENTER -> p.letterSpacing * size / 2
            Paint.Align.RIGHT -> p.letterSpacing * size
            else -> 0f
        }
        c.drawText(s, x + nudge, baseline, p)
    }

    /** Shrinks text until it fits [maxWidth]. Returns the size used. */
    fun fit(c: Canvas, p: Paint, s: String, x: Float, baseline: Float, size: Float, maxWidth: Float, color: Int, align: Paint.Align = Paint.Align.LEFT): Float {
        p.textSize = size
        val w = p.measureText(s)
        val used = if (w > maxWidth) size * maxWidth / w else size
        text(c, p, s, x, baseline, used, color, align)
        return used
    }

    fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int) {
        fill.color = color
        c.drawRoundRect(l, t, r, b, radius, radius, fill)
    }

    fun frame(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int, width: Float) {
        line.color = color
        line.strokeWidth = width
        c.drawRoundRect(l + width / 2, t + width / 2, r - width / 2, b - width / 2, radius, radius, line)
    }

    fun button(c: Canvas, w: Widget, focused: Boolean) {
        val s = 1f - 0.035f * w.press
        c.save()
        c.scale(s, s, w.cx, w.cy)
        val baseline = w.cy + 13f
        when (w.kind) {
            Widget.Kind.PRIMARY -> {
                box(c, w.l, w.t, w.r, w.b, 14f, Theme.mix(Theme.RED_BUTTON, Theme.RED_DEEP, w.press))
                fitLabel(c, w, baseline, 37f, 0xFFFFFFFF.toInt())
            }
            Widget.Kind.SECONDARY -> {
                box(c, w.l, w.t, w.r, w.b, 14f, Theme.mix(Theme.PANEL, Theme.PANEL_HIGH, w.press))
                frame(c, w.l, w.t, w.r, w.b, 14f, Theme.mix(Theme.LINE, Theme.FAINT, w.press), 2.5f)
                fitLabel(c, w, baseline, 34f, if (w.enabled) Theme.TEXT else Theme.FAINT)
            }
            Widget.Kind.GHOST -> fitLabel(c, w, baseline, 34f, Theme.mix(Theme.MUTED, Theme.WHITE, w.press))
            Widget.Kind.PAUSE -> {
                fill.color = Theme.mix(Theme.MUTED, Theme.WHITE, w.press)
                c.drawRoundRect(w.cx - 17f, w.cy - 21f, w.cx - 6f, w.cy + 21f, 3f, 3f, fill)
                c.drawRoundRect(w.cx + 6f, w.cy - 21f, w.cx + 17f, w.cy + 21f, 3f, 3f, fill)
            }
            Widget.Kind.BACK -> {
                line.color = Theme.mix(Theme.TEXT, Theme.RED, w.press)
                line.strokeWidth = 6f
                path.rewind()
                path.moveTo(w.cx + 10f, w.cy - 24f)
                path.lineTo(w.cx - 14f, w.cy)
                path.lineTo(w.cx + 10f, w.cy + 24f)
                c.drawPath(path, line)
            }
            Widget.Kind.TOGGLE -> {
                text(c, label, w.label, w.l, w.cy + 12f, 32f, Theme.TEXT)
                val tr = w.r
                val tl = tr - 104f
                box(c, tl, w.cy - 28f, tr, w.cy + 28f, 28f, if (w.on) Theme.RED else Theme.PANEL_HIGH)
                if (!w.on) frame(c, tl, w.cy - 28f, tr, w.cy + 28f, 28f, Theme.LINE, 2.5f)
                fill.color = if (w.on) 0xFFFFFFFF.toInt() else Theme.MUTED
                c.drawCircle(if (w.on) tr - 28f else tl + 28f, w.cy, 19f, fill)
            }
            Widget.Kind.SLIDER -> {
                val textColor = if (w.enabled) Theme.MUTED else Theme.FAINT
                text(c, label, w.label, w.l, w.cy - 26f, 24f, textColor)
                text(c, label, "${Math.round(w.value * 20) * 5}%", w.r, w.cy - 26f, 24f, textColor, Paint.Align.RIGHT)
                box(c, w.l, w.cy - 4f, w.r, w.cy + 4f, 4f, Theme.LINE)
                val x = w.l + (w.r - w.l) * w.value
                val color = if (w.enabled) Theme.RED else Theme.FAINT
                if (x > w.l + 2f) box(c, w.l, w.cy - 4f, x, w.cy + 4f, 4f, color)
                fill.color = if (w.enabled) Theme.WHITE else Theme.MUTED
                c.drawCircle(x, w.cy, 18f + 4f * w.press, fill)
            }
            Widget.Kind.SEGMENT -> {
                box(c, w.l, w.t, w.r, w.b, 12f, if (w.on) Theme.PANEL_HIGH else Theme.INK)
                frame(c, w.l, w.t, w.r, w.b, 12f, if (w.on) Theme.RED else Theme.LINE, if (w.on) 3.5f else 2.5f)
                fitLabel(c, w, w.cy + 11f, 30f, if (w.on) Theme.WHITE else Theme.MUTED)
            }
            Widget.Kind.CARD, Widget.Kind.TAB -> Unit
        }
        if (focused) focus(c, w)
        c.restore()
    }

    fun focus(c: Canvas, w: Widget) = frame(c, w.l - 9f, w.t - 9f, w.r + 9f, w.b + 9f, 20f, Theme.WHITE, 4f)

    private fun fitLabel(c: Canvas, w: Widget, baseline: Float, size: Float, color: Int) {
        fit(c, label, w.label, w.cx, baseline, size, w.r - w.l - 28f, color, Paint.Align.CENTER)
    }

    /** Hexagonal plate with one to three chevrons, so medals differ by shape as well as colour. */
    fun medal(c: Canvas, m: Medal, x: Float, y: Float, r: Float) {
        val color = when (m) {
            Medal.GOLD -> Theme.GOLD
            Medal.SILVER -> Theme.SILVER
            Medal.BRONZE -> Theme.BRONZE
            Medal.NONE -> Theme.LINE
        }
        path.rewind()
        path.moveTo(x, y - r)
        path.lineTo(x + r * 0.87f, y - r * 0.5f)
        path.lineTo(x + r * 0.87f, y + r * 0.5f)
        path.lineTo(x, y + r)
        path.lineTo(x - r * 0.87f, y + r * 0.5f)
        path.lineTo(x - r * 0.87f, y - r * 0.5f)
        path.close()
        if (m == Medal.NONE) {
            line.color = color
            line.strokeWidth = r * 0.12f
            c.drawPath(path, line)
            return
        }
        fill.color = color
        c.drawPath(path, fill)
        val n = m.ordinal
        line.color = Theme.INK
        line.strokeWidth = r * 0.17f
        path.rewind()
        for (i in 0 until n) {
            val cy = y + (i - (n - 1) / 2f) * r * 0.36f
            path.moveTo(x - r * 0.4f, cy + r * 0.14f)
            path.lineTo(x, cy - r * 0.14f)
            path.lineTo(x + r * 0.4f, cy + r * 0.14f)
        }
        c.drawPath(path, line)
    }

    fun lock(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        line.color = color
        line.strokeWidth = s * 0.18f
        rect.set(x - s * 0.36f, y - s * 0.8f, x + s * 0.36f, y)
        c.drawArc(rect, 180f, 180f, false, line)
        box(c, x - s * 0.58f, y - s * 0.36f, x + s * 0.58f, y + s * 0.56f, s * 0.14f, color)
    }

    fun cross(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        line.color = color
        line.strokeWidth = r * 0.42f
        c.drawLine(x - r, y - r, x + r, y + r, line)
        c.drawLine(x - r, y + r, x + r, y - r, line)
    }
}

/** The word REDLINE as corridor-like strokes, with the redline cut straight through it. */
object Wordmark {
    private val glyphs = arrayOf(
        floatArrayOf(0f, 6f, 0f, 0f, 4f, 0f, 4f, 3f, 0f, 3f), // R
        floatArrayOf(4f, 0f, 0f, 0f, 0f, 6f, 4f, 6f),
        floatArrayOf(0f, 0f, 2.7f, 0f, 4f, 1.3f, 4f, 4.7f, 2.7f, 6f, 0f, 6f, 0f, 0f),
        floatArrayOf(0f, 0f, 0f, 6f, 4f, 6f),
        floatArrayOf(0f, 0f, 0f, 6f),
        floatArrayOf(0f, 6f, 0f, 0f, 4f, 6f, 4f, 0f),
        floatArrayOf(4f, 0f, 0f, 0f, 0f, 6f, 4f, 6f),
    )
    private val offsets = floatArrayOf(0f, 6f, 12f, 18f, 24f, 26f, 32f)

    /** Width in glyph units, including stroke overhang. */
    const val WIDTH = 36f
    const val HEIGHT = 6f

    fun build(unit: Float): Path {
        val p = Path()
        for (g in glyphs.indices) {
            val pts = glyphs[g]
            for (i in pts.indices step 2) {
                val x = (offsets[g] + pts[i]) * unit
                val y = pts[i + 1] * unit
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            if (g == 0) {
                p.moveTo(2.55f * unit, 3.82f * unit)
                p.lineTo(4f * unit, 6f * unit)
            }
            if (g == 1 || g == 6) {
                p.moveTo(offsets[g] * unit, 3f * unit)
                p.lineTo((offsets[g] + 3.2f) * unit, 3f * unit)
            }
        }
        return p
    }
}
