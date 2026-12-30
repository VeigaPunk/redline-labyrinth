package com.veigapunk.redline.game

import android.graphics.Paint
import android.graphics.Typeface

/** Palette and type. Every colour in the game comes from here. */
object Theme {
    const val INK = 0xFF0B0E13.toInt()
    const val INK_SOFT = 0xFF10141B.toInt()
    const val PANEL = 0xFF161B24.toInt()
    const val PANEL_HIGH = 0xFF1E2530.toInt()
    const val LINE = 0xFF2C3543.toInt()

    const val FLOOR = 0xFF161B23.toInt()
    const val FLOOR_LOW = 0xFF11151C.toInt()
    const val WALL = 0xFF2A3341.toInt()
    const val WALL_LOW = 0xFF222A36.toInt()
    const val WALL_FACE = 0xFF12171F.toInt()
    const val WALL_LIT = 0xFF66758C.toInt()

    const val RED = 0xFFFF3B30.toInt()
    const val RED_BUTTON = 0xFFE02E24.toInt()
    const val RED_DEEP = 0xFFC4201A.toInt()
    const val ICE = 0xFFDDF6FF.toInt()
    const val CYAN = 0xFF58D6FF.toInt()
    const val HAZARD_CORE = 0xFF0A131B.toInt()
    const val AMBER = 0xFFFFB02E.toInt()
    const val INDIGO = 0xFF6F78E8.toInt()
    const val INDIGO_DIM = 0xFF23264A.toInt()
    const val PAD = 0xFFB08CFF.toInt()
    const val WHITE = 0xFFF4F6FA.toInt()
    const val TEXT = 0xFFE4E9F1.toInt()
    const val MUTED = 0xFF93A0B4.toInt()
    const val FAINT = 0xFF5D697C.toInt()

    /** Keycard colours; each also has its own shape: triangle, diamond, ring. */
    val KEYS = intArrayOf(0xFF45E3A9.toInt(), 0xFFFF7CC8.toInt(), 0xFFD9EE57.toInt())

    /** One cast per chapter for walls and floor; 0 keeps the neutral slate of chapter one. */
    val CHAPTER_TINT = intArrayOf(
        0, 0xFFC9853F.toInt(), 0xFF2FB3A6.toInt(), 0xFF8A72E6.toInt(), 0xFF3E8DFF.toInt(), 0xFFC2483C.toInt(),
    )

    const val GOLD = 0xFFFFC94A.toInt()
    const val SILVER = 0xFFC6D3E4.toInt()
    const val BRONZE = 0xFFD28C5E.toInt()

    val display: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val label: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val body: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    fun fill(color: Int = WHITE) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
        isFilterBitmap = true
    }

    fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun text(face: Typeface, color: Int, spacing: Float = 0f) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            this.color = color
            letterSpacing = spacing
        }

    fun alpha(color: Int, a: Float): Int {
        val v = (a.coerceIn(0f, 1f) * (color ushr 24)).toInt()
        return (color and 0xFFFFFF) or (v shl 24)
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = a ushr shift and 0xFF
            val y = b ushr shift and 0xFF
            return (x + (y - x) * t).toInt().coerceIn(0, 255) shl shift
        }
        return ch(24) or ch(16) or ch(8) or ch(0)
    }
}
