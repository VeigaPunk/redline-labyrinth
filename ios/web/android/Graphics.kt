// android.graphics on a web canvas: the part of it the game draws with, with the same names, units and results.
@file:Suppress("unused", "UNUSED_PARAMETER")

package android.graphics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private fun degrees(a: Float) = a * PI / 180

private val cssColors: dynamic = js("new Map()")

/** An 0xAARRGGBB colour as CSS. The games reuse few colours, fades aside, so the strings are kept. */
internal fun css(color: Int): String {
    val known = cssColors.get(color)
    if (known != undefined) return known.unsafeCast<String>()
    val text = "rgba(${color ushr 16 and 255},${color ushr 8 and 255},${color and 255},${(color ushr 24) / 255.0})"
    if (cssColors.size.unsafeCast<Int>() > 4000) cssColors.clear()
    cssColors.set(color, text)
    return text
}

class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    constructor(r: RectF) : this(r.left, r.top, r.right, r.bottom)

    fun set(l: Float, t: Float, r: Float, b: Float) { left = l; top = t; right = r; bottom = b }
    fun set(r: RectF) = set(r.left, r.top, r.right, r.bottom)
    fun width() = right - left
    fun height() = bottom - top
    fun centerX() = (left + right) * 0.5f
    fun centerY() = (top + bottom) * 0.5f
    fun isEmpty() = left >= right || top >= bottom
    fun contains(x: Float, y: Float) = left < right && top < bottom && x >= left && x < right && y >= top && y < bottom
    fun inset(dx: Float, dy: Float) { left += dx; top += dy; right -= dx; bottom -= dy }
    fun offset(dx: Float, dy: Float) { left += dx; top += dy; right += dx; bottom += dy }
}

class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0)

/** Row by row, as in Skia: x' = a x + c y + e, y' = b x + d y + f. */
class Matrix {
    internal var a = 1f; internal var b = 0f; internal var c = 0f; internal var d = 1f; internal var e = 0f; internal var f = 0f

    fun setSkew(kx: Float, ky: Float, px: Float, py: Float) {
        a = 1f; c = kx; e = -kx * py
        b = ky; d = 1f; f = -ky * px
    }

    fun setScale(sx: Float, sy: Float) { a = sx; b = 0f; c = 0f; d = sy; e = 0f; f = 0f }
    fun setTranslate(dx: Float, dy: Float) { a = 1f; b = 0f; c = 0f; d = 1f; e = dx; f = dy }
}

abstract class Shader {
    enum class TileMode { CLAMP }

    internal abstract val style: dynamic

    protected fun stops(gradient: dynamic, colors: IntArray, at: FloatArray?): dynamic {
        for (i in colors.indices) gradient.addColorStop(at?.get(i)?.coerceIn(0f, 1f) ?: (i / (colors.size - 1f)), css(colors[i]))
        return gradient
    }
}

/** Gradients belong to no canvas in particular, so one is enough to make them. */
private val maker: dynamic by lazy { newCanvas(1, 1).getContext("2d") }

private fun newCanvas(w: Int, h: Int): dynamic {
    val canvas = js("document").createElement("canvas")
    canvas.width = w
    canvas.height = h
    return canvas
}

class LinearGradient(
    private val x0: Float, private val y0: Float, private val x1: Float, private val y1: Float,
    private val colors: IntArray, private val at: FloatArray?, tile: TileMode,
) : Shader() {
    constructor(x0: Float, y0: Float, x1: Float, y1: Float, from: Int, to: Int, tile: TileMode) :
        this(x0, y0, x1, y1, intArrayOf(from, to), null, tile)

    override val style: dynamic by lazy { stops(maker.createLinearGradient(x0, y0, x1, y1), colors, at) }
}

class RadialGradient(
    private val x: Float, private val y: Float, private val r: Float,
    private val colors: IntArray, private val at: FloatArray?, tile: TileMode,
) : Shader() {
    constructor(x: Float, y: Float, r: Float, from: Int, to: Int, tile: TileMode) : this(x, y, r, intArrayOf(from, to), null, tile)

    override val style: dynamic by lazy { stops(maker.createRadialGradient(x, y, 0, x, y, r), colors, at) }
}

abstract class PathEffect
class DashPathEffect(intervals: FloatArray, internal val phase: Float) : PathEffect() {
    internal val dashes: dynamic = intervals.toTypedArray()
}
class CornerPathEffect(internal val radius: Float) : PathEffect()

class ColorMatrix(internal val m: FloatArray)

/** Only what the games ask for: every channel scaled by one factor and raised by one amount, alpha untouched. */
class ColorMatrixColorFilter(matrix: ColorMatrix) {
    internal val whiten = 1f - matrix.m[0]

    init {
        val m = matrix.m
        require(m[0] == m[6] && m[0] == m[12] && m[4] == m[9] && m[4] == m[14] && m[4] / 255f >= whiten * 0.99f)
    }
}

class Typeface private constructor(internal val css: String) {
    companion object {
        const val NORMAL = 0
        const val BOLD = 1

        /** Android's own faces, bundled with the page (fonts/). */
        fun create(family: String, style: Int): Typeface {
            val narrow = family == "sans-serif-condensed"
            val weight = when {
                family == "sans-serif-black" -> 900
                style == BOLD -> 700
                family == "sans-serif-medium" -> 500
                else -> 400
            }
            return Typeface("$weight 100px ${if (narrow) "'Roboto Condensed'" else "Roboto"}, sans-serif")
        }

        val DEFAULT = create("sans-serif", NORMAL)
    }
}

class Paint(flags: Int = 0) {
    enum class Style { FILL, STROKE, FILL_AND_STROKE }
    enum class Cap(internal val css: String) { BUTT("butt"), ROUND("round"), SQUARE("square") }
    enum class Join(internal val css: String) { MITER("miter"), ROUND("round"), BEVEL("bevel") }
    enum class Align { LEFT, CENTER, RIGHT }
    class FontMetrics(val top: Float, val ascent: Float, val descent: Float, val bottom: Float) { val leading = 0f }

    var color = -0x1000000
    var alpha: Int
        get() = color ushr 24
        set(a) { color = (color and 0xFFFFFF) or (a shl 24) }
    var style = Style.FILL
    var strokeWidth = 0f
    var strokeCap = Cap.BUTT
    var strokeJoin = Join.MITER
    var strokeMiter = 4f
    var shader: Shader? = null
    var pathEffect: PathEffect? = null
    var colorFilter: ColorMatrixColorFilter? = null
    var isFilterBitmap = false
    var isAntiAlias = true
    var typeface: Typeface? = null
    var textSize = 12f
    var textAlign = Align.LEFT
    /** In ems. */
    var letterSpacing = 0f

    internal val face get() = (typeface ?: Typeface.DEFAULT).css

    // Roboto's, in ems.
    val fontMetrics get() = FontMetrics(-1.056f * textSize, ascent(), descent(), 0.271f * textSize)
    fun ascent() = -0.9277f * textSize
    fun descent() = 0.2441f * textSize

    fun measureText(s: String): Float = (Glyphs.width(face, s) + s.length * letterSpacing) * textSize
    fun measureText(s: String, start: Int, end: Int) = measureText(s.substring(start, end))

    /** How many characters from [start] fit into [width]. */
    fun breakText(s: String, start: Int, end: Int, forwards: Boolean, width: Float, measured: FloatArray?): Int {
        var n = end - start
        if (measureText(s, start, end) <= width) return n
        var least = 0
        while (n - least > 1) {
            val half = (least + n) / 2
            if (measureText(s, start, start + half) <= width) least = half else n = half
        }
        return least
    }

    /** The outline with this paint's corners rounded off; the games use it for the merged floor of a room. */
    fun getFillPath(from: Path, to: Path): Boolean {
        to.rewind()
        from.roundedInto(to, (pathEffect as CornerPathEffect).radius)
        return true
    }

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        const val FILTER_BITMAP_FLAG = 2
        const val DITHER_FLAG = 4
        const val SUBPIXEL_TEXT_FLAG = 128
    }
}

/** Text widths in ems. Measuring is slow in a browser and the same strings come back every frame. */
internal object Glyphs {
    private val known: dynamic = js("new Map()")
    private var set = ""

    fun width(face: String, s: String): Float {
        if (s.isEmpty()) return 0f
        val key = face + s
        val w = known.get(key)
        if (w != undefined) return w.unsafeCast<Float>()
        if (set != face) { maker.font = face; set = face }
        val measured = (maker.measureText(s).width.unsafeCast<Double>() / 100).toFloat()
        if (known.size.unsafeCast<Int>() > 4000) known.clear()
        known.set(key, measured)
        return measured
    }
}

class Path {
    enum class Direction { CW, CCW }
    enum class FillType { WINDING, EVEN_ODD }
    enum class Op { UNION }

    var fillType = FillType.WINDING
    internal var path: dynamic = js("new Path2D()")
        private set
    /** Set while the path is nothing but upright rectangles: the only shapes [op] can merge. */
    private var rects: ArrayList<RectF>? = null
    private var x = 0f
    private var y = 0f
    private var startX = 0f
    private var startY = 0f
    var isEmpty = true
        private set

    // Around every point and control point, as Android's computeBounds() has it.
    private var l = 0f
    private var t = 0f
    private var r = 0f
    private var b = 0f

    private fun reach(px: Float, py: Float) {
        l = min(l, px); t = min(t, py); r = max(r, px); b = max(b, py)
    }

    fun computeBounds(to: RectF, exact: Boolean) = if (isEmpty) to.set(0f, 0f, 0f, 0f) else to.set(l, t, r, b)

    internal val rule get() = if (fillType == FillType.EVEN_ODD) "evenodd" else "nonzero"

    private fun touched() {
        rects = null
        if (!isEmpty) return
        isEmpty = false
        l = Float.POSITIVE_INFINITY; t = l; r = -l; b = -l
    }

    fun rewind() {
        path = js("new Path2D()")
        isEmpty = true
        rects = null
    }

    fun reset() { rewind(); fillType = FillType.WINDING }

    fun moveTo(px: Float, py: Float) { touched(); path.moveTo(px, py); reach(px, py); x = px; y = py; startX = px; startY = py }
    fun lineTo(px: Float, py: Float) { begin(); path.lineTo(px, py); reach(px, py); x = px; y = py }
    fun rLineTo(dx: Float, dy: Float) = lineTo(x + dx, y + dy)
    fun quadTo(ax: Float, ay: Float, px: Float, py: Float) { begin(); path.quadraticCurveTo(ax, ay, px, py); reach(ax, ay); reach(px, py); x = px; y = py }
    fun cubicTo(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float) {
        begin(); path.bezierCurveTo(ax, ay, bx, by, px, py); reach(ax, ay); reach(bx, by); reach(px, py); x = px; y = py
    }
    fun close() { if (!isEmpty) { path.closePath(); x = startX; y = startY } }

    /** A path that starts with a line starts at the origin on Android. */
    private fun begin() { if (isEmpty) moveTo(0f, 0f) else rects = null }

    fun addRect(l: Float, t: Float, r: Float, b: Float, dir: Direction) {
        val only = if (isEmpty) ArrayList() else rects
        touched()
        only?.add(RectF(l, t, r, b))
        rects = only
        reach(l, t)
        reach(r, b)
        loop(dir == Direction.CCW, l, t, r, t, r, b, l, b)
    }
    fun addRect(r: RectF, dir: Direction) = addRect(r.left, r.top, r.right, r.bottom, dir)

    private fun loop(reverse: Boolean, vararg p: Float) {
        path.moveTo(p[0], p[1])
        val corners = p.size / 2
        for (i in 1 until corners) { val k = if (reverse) corners - i else i; path.lineTo(p[k * 2], p[k * 2 + 1]) }
        path.closePath()
    }

    fun addCircle(cx: Float, cy: Float, r: Float, dir: Direction) = addOval(cx - r, cy - r, cx + r, cy + r, dir)
    fun addOval(r: RectF, dir: Direction) = addOval(r.left, r.top, r.right, r.bottom, dir)
    fun addOval(l: Float, t: Float, r: Float, b: Float, dir: Direction) {
        touched()
        reach(l, t)
        reach(r, b)
        path.moveTo(r, (t + b) / 2)
        path.ellipse((l + r) / 2, (t + b) / 2, abs(r - l) / 2, abs(b - t) / 2, 0, 0, 2 * PI, dir == Direction.CCW)
        path.closePath()
    }

    fun addRoundRect(r: RectF, rx: Float, ry: Float, dir: Direction) = addRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, dir)
    fun addRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, dir: Direction) {
        touched()
        reach(l, t)
        reach(r, b)
        roundRect(path, l, t, r, b, rx, ry, dir == Direction.CCW)
    }
    /** Eight radii: x and y for top left, top right, bottom right, bottom left. */
    fun addRoundRect(r: RectF, radii: FloatArray, dir: Direction) {
        touched()
        reach(r.left, r.top)
        reach(r.right, r.bottom)
        roundRect(path, r.left, r.top, r.right, r.bottom, radii, dir == Direction.CCW)
    }

    fun arcTo(r: RectF, from: Float, sweep: Float) = arcTo(r, from, sweep, false)
    fun arcTo(r: RectF, from: Float, sweep: Float, move: Boolean) {
        val fresh = move || isEmpty
        touched()
        arc(r, from, sweep, fresh)
    }
    fun arcTo(l: Float, t: Float, r: Float, b: Float, from: Float, sweep: Float, move: Boolean) = arcTo(RectF(l, t, r, b), from, sweep, move)
    fun addArc(r: RectF, from: Float, sweep: Float) { touched(); arc(r, from, sweep, true) }
    fun addArc(l: Float, t: Float, r: Float, b: Float, from: Float, sweep: Float) = addArc(RectF(l, t, r, b), from, sweep)

    private fun arc(r: RectF, from: Float, sweep: Float, move: Boolean) {
        val rx = r.width() / 2
        val ry = r.height() / 2
        val a = degrees(from)
        val b = degrees(from + sweep)
        if (move) {
            startX = r.centerX() + (kotlin.math.cos(a) * rx).toFloat()
            startY = r.centerY() + (kotlin.math.sin(a) * ry).toFloat()
            path.moveTo(startX, startY)
        }
        path.ellipse(r.centerX(), r.centerY(), rx, ry, 0, a, b, sweep < 0)
        // The ends and every quarter point in between.
        reach(r.centerX() + (kotlin.math.cos(a) * rx).toFloat(), r.centerY() + (kotlin.math.sin(a) * ry).toFloat())
        for (q in -8..8) if (q * 90f in min(from, from + sweep)..max(from, from + sweep)) {
            reach(r.centerX() + kotlin.math.cos(degrees(q * 90f)).toFloat() * rx, r.centerY() + kotlin.math.sin(degrees(q * 90f)).toFloat() * ry)
        }
        x = r.centerX() + (kotlin.math.cos(b) * rx).toFloat()
        y = r.centerY() + (kotlin.math.sin(b) * ry).toFloat()
        reach(x, y)
    }

    fun addPath(p: Path) = addPath(p, 0f, 0f)
    fun addPath(p: Path, dx: Float, dy: Float) {
        if (p.isEmpty) return
        touched()
        reach(p.l + dx, p.t + dy)
        reach(p.r + dx, p.b + dy)
        path.addPath(p.path, domMatrix(1f, 0f, 0f, 1f, dx, dy))
    }
    fun offset(dx: Float, dy: Float) = transform(Matrix().apply { setTranslate(dx, dy) })
    fun transform(m: Matrix) = transform(m, null)
    fun transform(m: Matrix, to: Path?) {
        val made = js("new Path2D()")
        made.addPath(path, domMatrix(m.a, m.b, m.c, m.d, m.e, m.f))
        val target = to ?: this
        val corners = arrayOf(l to t, r to t, r to b, l to b)
        val empty = isEmpty
        target.rewind()
        target.path = made
        if (empty) return
        target.touched()
        for ((px, py) in corners) target.reach(m.a * px + m.c * py + m.e, m.b * px + m.d * py + m.f)
    }

    private fun domMatrix(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float): dynamic = js("new DOMMatrix([a, b, c, d, e, f])")

    /** Merges the upright rectangles of [other] into this path; the outline is worked out in [roundedInto]. */
    fun op(other: Path, op: Op): Boolean {
        val add = other.rects ?: return false
        for (r in ArrayList(add)) addRect(r, Direction.CW)
        return true
    }

    /** Walks the outline of the merged rectangles and writes it with every corner rounded by [radius]. */
    internal fun roundedInto(to: Path, radius: Float) {
        val all = rects ?: return
        val xs = all.flatMap { listOf(it.left, it.right) }.distinct().sorted()
        val ys = all.flatMap { listOf(it.top, it.bottom) }.distinct().sorted()
        val cols = xs.size - 1
        val rows = ys.size - 1
        val filled = BooleanArray(max(0, cols * rows))
        for (r in all) for (j in ys.indexOf(r.top) until ys.indexOf(r.bottom)) for (i in xs.indexOf(r.left) until xs.indexOf(r.right)) filled[j * cols + i] = true
        fun at(i: Int, j: Int) = i in 0 until cols && j in 0 until rows && filled[j * cols + i]

        // Border edges between grid points, each with the filled side on its right, by starting point.
        val w = xs.size
        val next = HashMap<Int, ArrayList<Int>>()
        fun edge(i0: Int, j0: Int, i1: Int, j1: Int) { next.getOrPut(j0 * w + i0) { ArrayList() }.add(j1 * w + i1) }
        for (j in 0 until rows) for (i in 0 until cols) if (at(i, j)) {
            if (!at(i, j - 1)) edge(i, j, i + 1, j)
            if (!at(i + 1, j)) edge(i + 1, j, i + 1, j + 1)
            if (!at(i, j + 1)) edge(i + 1, j + 1, i, j + 1)
            if (!at(i - 1, j)) edge(i, j + 1, i, j)
        }
        while (next.isNotEmpty()) {
            val first = next.keys.first()
            val points = ArrayList<Int>()
            var here = first
            var dx = 0
            var dy = 0
            do {
                points.add(here)
                val ways = next.getValue(here)
                // Where two cells touch at a corner only, turn right: each keeps its own outline.
                val pick = if (ways.size == 1) 0 else ways.indexOfFirst { val ex = it % w - here % w; val ey = it / w - here / w; dx * ey - dy * ex > 0 }.coerceAtLeast(0)
                val there = ways.removeAt(pick)
                if (ways.isEmpty()) next.remove(here)
                dx = (there % w).compareTo(here % w)
                dy = (there / w).compareTo(here / w)
                here = there
            } while (here != first)
            val corners = points.indices.filter { k ->
                val a = points[(k + points.size - 1) % points.size]; val b = points[k]; val c = points[(k + 1) % points.size]
                !(a % w == b % w && b % w == c % w) && !(a / w == b / w && b / w == c / w)
            }.map { xs[points[it] % w] to ys[points[it] / w] }
            to.roundedLoop(corners, radius)
        }
    }

    private fun roundedLoop(p: List<Pair<Float, Float>>, radius: Float) {
        touched()
        for ((px, py) in p) reach(px, py)
        for (k in p.indices) {
            val (ax, ay) = p[(k + p.size - 1) % p.size]
            val (bx, by) = p[k]
            val (cx, cy) = p[(k + 1) % p.size]
            val before = min(radius / length(bx - ax, by - ay), 0.5f)
            val after = min(radius / length(cx - bx, cy - by), 0.5f)
            val sx = bx + (ax - bx) * before
            val sy = by + (ay - by) * before
            if (k == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            path.quadraticCurveTo(bx, by, bx + (cx - bx) * after, by + (cy - by) * after)
        }
        path.closePath()
    }

    private fun length(dx: Float, dy: Float) = sqrt(dx * dx + dy * dy)
}

private fun roundRect(p: dynamic, l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, ccw: Boolean) =
    roundRect(p, l, t, r, b, floatArrayOf(rx, ry, rx, ry, rx, ry, rx, ry), ccw)

private fun roundRect(p: dynamic, l: Float, t: Float, r: Float, b: Float, radii: FloatArray, ccw: Boolean) {
    var fit = 1f
    fun limit(sum: Float, side: Float) { if (sum > side && sum > 0f) fit = min(fit, max(0f, side) / sum) }
    limit(radii[0] + radii[2], r - l); limit(radii[4] + radii[6], r - l)
    limit(radii[3] + radii[5], b - t); limit(radii[7] + radii[1], b - t)
    val c = FloatArray(8) { max(0f, radii[it] * fit) }
    val q = PI / 2
    if (!ccw) {
        p.moveTo(l + c[0], t)
        p.lineTo(r - c[2], t); p.ellipse(r - c[2], t + c[3], c[2], c[3], 0, -q, 0)
        p.lineTo(r, b - c[5]); p.ellipse(r - c[4], b - c[5], c[4], c[5], 0, 0, q)
        p.lineTo(l + c[6], b); p.ellipse(l + c[6], b - c[7], c[6], c[7], 0, q, 2 * q)
        p.lineTo(l, t + c[1]); p.ellipse(l + c[0], t + c[1], c[0], c[1], 0, 2 * q, 3 * q)
    } else {
        p.moveTo(l + c[0], t)
        p.ellipse(l + c[0], t + c[1], c[0], c[1], 0, 3 * q, 2 * q, true); p.lineTo(l, b - c[7])
        p.ellipse(l + c[6], b - c[7], c[6], c[7], 0, 2 * q, q, true); p.lineTo(r - c[4], b)
        p.ellipse(r - c[4], b - c[5], c[4], c[5], 0, q, 0, true); p.lineTo(r, t + c[3])
        p.ellipse(r - c[2], t + c[3], c[2], c[3], 0, 0, -q, true)
    }
    p.closePath()
}

class Bitmap private constructor(internal val canvas: dynamic, val width: Int, val height: Int) {
    enum class Config { ARGB_8888 }

    var isRecycled = false
        private set
    private var whitened: Bitmap? = null
    private var whitenedBy = 0f

    fun recycle() {
        isRecycled = true
        canvas.width = 0
        canvas.height = 0
        whitened?.recycle()
        whitened = null
    }

    fun prepareToDraw() = Unit

    fun eraseColor(color: Int) {
        val c = canvas.getContext("2d")
        c.save()
        c.setTransform(1, 0, 0, 1, 0, 0)
        c.clearRect(0, 0, width, height)
        c.fillStyle = css(color)
        c.fillRect(0, 0, width, height)
        c.restore()
    }

    /** This drawing as [filter] turns it out: a hit flash, needed again on the next hit. */
    internal fun through(filter: ColorMatrixColorFilter?): dynamic {
        if (filter == null) return canvas
        whitened?.let { if (whitenedBy == filter.whiten) return it.canvas }
        val copy = whitened ?: createBitmap(width, height, Config.ARGB_8888)
        val c = copy.canvas.getContext("2d")
        c.globalCompositeOperation = "copy"
        c.globalAlpha = 1
        c.drawImage(canvas, 0, 0)
        c.globalCompositeOperation = "source-atop"
        c.globalAlpha = filter.whiten
        c.fillStyle = "#fff"
        c.fillRect(0, 0, width, height)
        whitened = copy
        whitenedBy = filter.whiten
        return copy.canvas
    }

    companion object {
        fun createBitmap(w: Int, h: Int, config: Config) = Bitmap(newCanvas(w, h), w, h)
    }
}

class Canvas private constructor(private val c: dynamic) {
    constructor(bitmap: Bitmap) : this(bitmap.canvas.getContext("2d").unsafeCast<Any>())

    val width: Int get() = c.canvas.width.unsafeCast<Int>()
    val height: Int get() = c.canvas.height.unsafeCast<Int>()
    private var depth = 1

    fun save(): Int { c.save(); return depth++ }
    fun restore() { if (depth > 1) { depth--; c.restore() } }
    fun restoreToCount(count: Int) { while (depth > max(1, count)) restore() }
    fun translate(dx: Float, dy: Float) { c.translate(dx, dy) }
    fun scale(sx: Float, sy: Float) { c.scale(sx, sy) }
    fun scale(sx: Float, sy: Float, px: Float, py: Float) { c.translate(px, py); c.scale(sx, sy); c.translate(-px, -py) }
    fun rotate(a: Float) { c.rotate(degrees(a)) }
    fun rotate(a: Float, px: Float, py: Float) { c.translate(px, py); c.rotate(degrees(a)); c.translate(-px, -py) }
    fun skew(sx: Float, sy: Float) { c.transform(1, sy, sx, 1, 0, 0) }
    fun concat(m: Matrix) { c.transform(m.a, m.b, m.c, m.d, m.e, m.f) }

    fun clipRect(l: Float, t: Float, r: Float, b: Float): Boolean {
        c.beginPath()
        c.rect(l, t, r - l, b - t)
        c.clip()
        return r > l && b > t
    }
    fun clipRect(r: RectF) = clipRect(r.left, r.top, r.right, r.bottom)
    fun clipPath(p: Path): Boolean { c.clip(p.path, p.rule); return !p.isEmpty }

    fun drawColor(color: Int) {
        c.save()
        c.setTransform(1, 0, 0, 1, 0, 0)
        c.globalAlpha = 1
        c.fillStyle = css(color)
        c.fillRect(0, 0, width, height)
        c.restore()
    }

    /** Everything inside the clip; the numbers are only larger than any stage. */
    fun drawPaint(p: Paint) = drawRect(-20000f, -20000f, 20000f, 20000f, p)

    /** Sets the paint up and draws through [fill] and [stroke], as its style asks. */
    private inline fun draw(p: Paint, fill: () -> Unit, stroke: () -> Unit) {
        val shader = p.shader
        val ink: dynamic = if (shader != null) shader.style else css(p.color)
        c.globalAlpha = if (shader != null) p.alpha / 255.0 else 1
        if (p.style != Paint.Style.STROKE) {
            c.fillStyle = ink
            fill()
        }
        if (p.style != Paint.Style.FILL) {
            c.strokeStyle = ink
            pen(p)
            stroke()
            if (p.pathEffect != null) c.setLineDash(js("[]"))
        }
    }

    private fun pen(p: Paint) {
        // Width 0 is one pixel at any scale on Android.
        c.lineWidth = if (p.strokeWidth > 0f) p.strokeWidth else { val m = c.getTransform(); 1 / sqrt(abs((m.a * m.d - m.b * m.c).unsafeCast<Double>())) }
        c.lineCap = p.strokeCap.css
        c.lineJoin = p.strokeJoin.css
        c.miterLimit = p.strokeMiter
        val dash = p.pathEffect as? DashPathEffect ?: return
        c.setLineDash(dash.dashes)
        c.lineDashOffset = dash.phase
    }

    private inline fun shape(p: Paint, trace: () -> Unit) {
        c.beginPath()
        trace()
        draw(p, { c.fill() }, { c.stroke() })
    }

    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) = draw(p, { c.fillRect(l, t, r - l, b - t) }, { c.strokeRect(l, t, r - l, b - t) })
    fun drawRect(r: RectF, p: Paint) = drawRect(r.left, r.top, r.right, r.bottom, p)

    fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, p: Paint) {
        if (r > l && b > t) shape(p) { roundRect(c, l, t, r, b, rx, ry, false) }
    }
    fun drawRoundRect(r: RectF, rx: Float, ry: Float, p: Paint) = drawRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, p)

    fun drawCircle(x: Float, y: Float, r: Float, p: Paint) { if (r > 0f) shape(p) { c.arc(x, y, r, 0, 2 * PI) } }

    fun drawOval(l: Float, t: Float, r: Float, b: Float, p: Paint) {
        shape(p) { c.ellipse((l + r) / 2, (t + b) / 2, abs(r - l) / 2, abs(b - t) / 2, 0, 0, 2 * PI) }
    }
    fun drawOval(r: RectF, p: Paint) = drawOval(r.left, r.top, r.right, r.bottom, p)

    fun drawArc(l: Float, t: Float, r: Float, b: Float, from: Float, sweep: Float, useCenter: Boolean, p: Paint) = shape(p) {
        val x = (l + r) / 2
        val y = (t + b) / 2
        if (useCenter) c.moveTo(x, y)
        c.ellipse(x, y, abs(r - l) / 2, abs(b - t) / 2, 0, degrees(from), degrees(from + sweep.coerceIn(-360f, 360f)), sweep < 0)
        if (useCenter) c.closePath()
    }
    fun drawArc(r: RectF, from: Float, sweep: Float, useCenter: Boolean, p: Paint) = drawArc(r.left, r.top, r.right, r.bottom, from, sweep, useCenter, p)

    /** Lines are stroked whatever the paint's style. */
    private inline fun lines(p: Paint, trace: () -> Unit) {
        c.beginPath()
        trace()
        val shader = p.shader
        c.globalAlpha = if (shader != null) p.alpha / 255.0 else 1
        c.strokeStyle = if (shader != null) shader.style else css(p.color)
        pen(p)
        c.stroke()
        if (p.pathEffect != null) c.setLineDash(js("[]"))
    }

    fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) = lines(p) { c.moveTo(x0, y0); c.lineTo(x1, y1) }

    fun drawLines(at: FloatArray, p: Paint) = drawLines(at, 0, at.size, p)
    /** Drawn one by one, so that translucent joints add up as they do on Android. */
    fun drawLines(at: FloatArray, offset: Int, count: Int, p: Paint) {
        for (i in offset until offset + count - 3 step 4) lines(p) { c.moveTo(at[i], at[i + 1]); c.lineTo(at[i + 2], at[i + 3]) }
    }

    fun drawPoints(at: FloatArray, p: Paint) = drawPoints(at, 0, at.size, p)
    fun drawPoints(at: FloatArray, offset: Int, count: Int, p: Paint) {
        c.globalAlpha = 1
        c.fillStyle = css(p.color)
        val r = p.strokeWidth / 2
        for (i in offset until offset + count - 1 step 2) {
            if (p.strokeCap == Paint.Cap.ROUND) { c.beginPath(); c.arc(at[i], at[i + 1], r, 0, 2 * PI); c.fill() }
            else c.fillRect(at[i] - r, at[i + 1] - r, r * 2, r * 2)
        }
    }

    fun drawPath(path: Path, p: Paint) = draw(p, { c.fill(path.path, path.rule) }, { c.stroke(path.path) })

    fun drawBitmap(b: Bitmap, x: Float, y: Float, p: Paint?) {
        c.globalAlpha = (p?.alpha ?: 255) / 255.0
        if (!b.isRecycled) c.drawImage(b.through(p?.colorFilter), x, y)
    }
    fun drawBitmap(b: Bitmap, from: Rect?, to: RectF, p: Paint?) {
        if (b.isRecycled || to.isEmpty()) return
        c.globalAlpha = (p?.alpha ?: 255) / 255.0
        val image = b.through(p?.colorFilter)
        if (from == null) c.drawImage(image, to.left, to.top, to.width(), to.height())
        else c.drawImage(image, from.left, from.top, from.right - from.left, from.bottom - from.top, to.left, to.top, to.width(), to.height())
    }

    fun drawText(s: String, start: Int, end: Int, x: Float, y: Float, p: Paint) = drawText(s.substring(start, end), x, y, p)
    fun drawText(chars: CharArray, start: Int, count: Int, x: Float, y: Float, p: Paint) = drawText(chars.concatToString(start, start + count), x, y, p)

    /** The font is always set at 100px and scaled, so that a size that changes every frame costs nothing extra. */
    fun drawText(s: String, x: Float, y: Float, p: Paint) {
        if (s.isEmpty() || p.textSize <= 0f) return
        val k = p.textSize / 100
        val left = when (p.textAlign) {
            Paint.Align.LEFT -> x
            Paint.Align.CENTER -> x - p.measureText(s) / 2
            Paint.Align.RIGHT -> x - p.measureText(s)
        }
        val plain = p.shader == null
        c.save()
        if (plain) { c.translate(left, y); c.scale(k, k) }
        c.font = if (plain) p.face else p.face.replace("100px", "${p.textSize}px")
        val ox = if (plain) 0f else left
        val oy = if (plain) 0f else y
        val em = if (plain) 100f else p.textSize
        val width = p.strokeWidth
        if (plain) p.strokeWidth = width / k
        draw(p, { letters(s, ox, oy, em, p, false) }, { letters(s, ox, oy, em, p, true) })
        p.strokeWidth = width
        c.restore()
    }

    private fun letters(s: String, x: Float, y: Float, em: Float, p: Paint, outline: Boolean) {
        fun put(t: String, at: Float) { if (outline) c.strokeText(t, at, y) else c.fillText(t, at, y) }
        if (p.letterSpacing == 0f) return put(s, x)
        var at = x + p.letterSpacing * em / 2
        for (letter in s) {
            val one = letter.toString()
            put(one, at)
            at += (Glyphs.width(p.face, one) + p.letterSpacing) * em
        }
    }

    companion object {
        /** The page's own canvas. */
        fun of(element: dynamic) = Canvas(element.getContext("2d", js("({ alpha: false })")).unsafeCast<Any>())
    }
}
