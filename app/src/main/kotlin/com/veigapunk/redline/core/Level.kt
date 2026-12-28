package com.veigapunk.redline.core

/** Axis-aligned tile rectangle in world units. */
class Zone(val tx: Int, val ty: Int, val tw: Int, val th: Int) {
    val left = tx * TILE
    val top = ty * TILE
    val right = (tx + tw) * TILE
    val bottom = (ty + th) * TILE
    val cx = (left + right) / 2
    val cy = (top + bottom) / 2
    fun contains(x: Double, y: Double) = x >= left && x < right && y >= top && y < bottom
}

class Spot(val x: Double, val y: Double)
class Keycard(val color: Int, val x: Double, val y: Double)
class Door(val color: Int, val tx: Int, val ty: Int)
class Pad(val link: Int, val x: Double, val y: Double, val partner: Int)

/** Short in-world instruction, centred on a tile position. */
class Hint(val x: Double, val y: Double, val text: String)

class Level(
    val chapter: Int,
    val index: Int,
    val name: String,
    val w: Int,
    val h: Int,
    private val solid: BooleanArray,
    /** Bay 0 is always the start bay; the rest are relay bays. */
    val bays: List<Zone>,
    val exit: Zone,
    val cells: List<Spot>,
    val keys: List<Keycard>,
    val doors: List<Door>,
    val pads: List<Pad>,
    val hazards: List<Hazard>,
    val crushers: List<Crusher>,
    val hints: List<Hint>,
) {
    fun isSolid(tx: Int, ty: Int) = tx < 0 || ty < 0 || tx >= w || ty >= h || solid[ty * w + tx]
}

class LevelFormatException(message: String) : IllegalArgumentException(message)

/**
 * Builds a [Level] from an ASCII map plus hazard calls. Map legend:
 * `#` wall, `.` floor, `S` start bay, `R` relay bay, `E` exit gate, `o` power cell,
 * `a b c` keycards, `A B C` doors, `1 2 3` teleport pads (in pairs).
 *
 * Hazard coordinates are tile indices, so `3 to 2` is the centre of column 3, row 2.
 * Speeds are in tiles per second, phases are fractions of a full cycle.
 */
class RoomBuilder(
    private val chapter: Int,
    private val index: Int,
    private val name: String,
    map: String,
    /** Extra speed factor, used by the tuning test to explore how hard a room could get. */
    private val overdrive: Double = 1.0,
) {
    private val rows = map.trimIndent().lines()
    private val w = rows.maxOf { it.length }
    private val h = rows.size
    private val hazards = ArrayList<Hazard>()
    private val crushers = ArrayList<Crusher>()
    private val hints = ArrayList<Hint>()

    /** Tuning knob: how fast every machine in the room runs. Set before adding hazards. */
    var tempo = overdrive
        set(value) {
            field = value * overdrive
        }

    private fun at(x: Int, y: Int): Char = if (y in 0 until h && x in 0 until rows[y].length) rows[y][x] else '#'
    private fun c(v: Number) = (v.toDouble() + 0.5) * TILE

    fun hint(x: Number, y: Number, text: String) {
        hints += Hint(c(x), c(y), text)
    }

    fun drone(speed: Double, vararg path: Pair<Number, Number>, phase: Double = 0.0, loop: Boolean = false, size: Double = 0.28) {
        hazards += Drone(
            DoubleArray(path.size) { c(path[it].first) },
            DoubleArray(path.size) { c(path[it].second) },
            loop, speed * tempo * TILE, phase, size * TILE,
        )
    }

    /** Vertical patrol in column [x]. */
    fun col(x: Number, y0: Number, y1: Number, speed: Double, phase: Double = 0.0, size: Double = 0.28) =
        drone(speed, x to y0, x to y1, phase = phase, size = size)

    /** Horizontal patrol in row [y]. */
    fun row(y: Number, x0: Number, x1: Number, speed: Double, phase: Double = 0.0, size: Double = 0.28) =
        drone(speed, x0 to y, x1 to y, phase = phase, size = size)

    /** [n] drones evenly spaced around a rectangular loop. Clockwise unless [ccw]. */
    fun ring(x0: Number, y0: Number, x1: Number, y1: Number, speed: Double, n: Int, phase: Double = 0.0, ccw: Boolean = false) {
        for (i in 0 until n) {
            val p = phase + i.toDouble() / n
            if (ccw) drone(speed, x0 to y0, x0 to y1, x1 to y1, x1 to y0, phase = p, loop = true)
            else drone(speed, x0 to y0, x1 to y0, x1 to y1, x0 to y1, phase = p, loop = true)
        }
    }

    /** Rotating arms. [radii] are in tiles from the hub; without a [hub] the centre itself is harmless. */
    fun orbit(x: Number, y: Number, arms: Int, radii: List<Double>, spin: Double, phase: Double = 0.0, hub: Boolean = true) {
        hazards += Orbiter(
            c(x), c(y), arms, DoubleArray(radii.size) { radii[it] * TILE }, spin * tempo, phase, 0.25 * TILE, if (hub) 0.26 * TILE else 0.0,
        )
    }

    /** Laser running up and down from floor tile ([x],[y]) to the nearest walls. [sweep] slides it sideways. */
    fun beamV(x: Number, y: Int, on: Double, off: Double, phase: Double = 0.0, sweep: Number = 0, period: Double = 0.0, sweepPhase: Double = 0.0) {
        val tx = Math.floor(x.toDouble() + 0.5).toInt()
        var a = y
        while (at(tx, a - 1) != '#') a--
        var b = y
        while (at(tx, b + 1) != '#') b++
        hazards += Beam(c(x), a * TILE, c(x), (b + 1) * TILE, on / tempo, off / tempo, phase, sweep.toDouble() * TILE, 0.0, period / tempo, sweepPhase)
    }

    /** Laser running left and right from floor tile ([x],[y]) to the nearest walls. [sweep] slides it vertically. */
    fun beamH(x: Int, y: Number, on: Double, off: Double, phase: Double = 0.0, sweep: Number = 0, period: Double = 0.0, sweepPhase: Double = 0.0) {
        val ty = Math.floor(y.toDouble() + 0.5).toInt()
        var a = x
        while (at(a - 1, ty) != '#') a--
        var b = x
        while (at(b + 1, ty) != '#') b++
        hazards += Beam(a * TILE, c(y), (b + 1) * TILE, c(y), on / tempo, off / tempo, phase, 0.0, sweep.toDouble() * TILE, period / tempo, sweepPhase)
    }

    /** Solid block covering tiles from ([x],[y]) sized [bw]x[bh], slamming by ([dx],[dy]) tiles. */
    fun crusher(
        x: Number, y: Number, bw: Number, bh: Number, dx: Number, dy: Number,
        slam: Double = 0.45, hold: Double = 0.35, back: Double = 1.0, rest: Double = 0.8, phase: Double = 0.0,
    ) {
        crushers += Crusher(
            x.toDouble() * TILE, y.toDouble() * TILE, bw.toDouble() * TILE, bh.toDouble() * TILE,
            dx.toDouble() * TILE, dy.toDouble() * TILE, slam / tempo, hold / tempo, back / tempo, rest / tempo, phase,
        )
    }

    fun build(): Level {
        rows.forEachIndexed { y, r ->
            if (r.length != w) throw LevelFormatException("$name: row $y is ${r.length} wide, expected $w")
        }
        val solid = BooleanArray(w * h) { at(it % w, it / w) == '#' }
        val cells = ArrayList<Spot>()
        val keys = ArrayList<Keycard>()
        val doors = ArrayList<Door>()
        val padSpots = ArrayList<Triple<Int, Double, Double>>()
        for (y in 0 until h) for (x in 0 until w) when (val ch = at(x, y)) {
            '#', '.', 'S', 'R', 'E' -> Unit
            'o' -> cells += Spot(c(x), c(y))
            'a', 'b', 'c' -> keys += Keycard(ch - 'a', c(x), c(y))
            'A', 'B', 'C' -> doors += Door(ch - 'A', x, y)
            '1', '2', '3' -> padSpots += Triple(ch - '1', c(x), c(y))
            else -> throw LevelFormatException("$name: unknown tile '$ch' at $x,$y")
        }
        val pads = padSpots.mapIndexed { i, p ->
            val partners = padSpots.indices.filter { it != i && padSpots[it].first == p.first }
            if (partners.size != 1) throw LevelFormatException("$name: pad ${p.first + 1} needs exactly one partner")
            Pad(p.first, p.second, p.third, partners[0])
        }
        val start = zones('S')
        val exit = zones('E')
        if (start.size != 1) throw LevelFormatException("$name: needs exactly one start bay, has ${start.size}")
        if (exit.size != 1) throw LevelFormatException("$name: needs exactly one exit gate, has ${exit.size}")
        return Level(
            chapter, index, name, w, h, solid, start + zones('R'), exit[0],
            cells, keys, doors, pads, hazards.toList(), crushers.toList(), hints.toList(),
        )
    }

    /** Groups tiles of one kind into rectangles. */
    private fun zones(ch: Char): List<Zone> {
        val used = BooleanArray(w * h)
        val out = ArrayList<Zone>()
        for (y in 0 until h) for (x in 0 until w) {
            if (at(x, y) != ch || used[y * w + x]) continue
            var x1 = x
            while (at(x1 + 1, y) == ch) x1++
            var y1 = y
            while ((x..x1).all { at(it, y1 + 1) == ch }) y1++
            for (yy in y..y1) for (xx in x..x1) used[yy * w + xx] = true
            out += Zone(x, y, x1 - x + 1, y1 - y + 1)
        }
        return out
    }
}
