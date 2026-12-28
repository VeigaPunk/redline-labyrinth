package com.veigapunk.redline.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Finds an input sequence that clears a room without dying.
 *
 * 1. A shortest-path search over (items held, tile) picks the collection order, honouring doors and pads.
 * 2. A layered search over (stage, position, time) then walks that order through the moving hazards. Positions
 *    sit on an 8-unit lattice, which is exactly the distance the ember covers in 5 ticks, so the route
 *    replays in the real engine without rounding.
 *
 * Every step of the route must stay clear of every hazard inflated by [margin] units, not only now but also
 * [slack] ticks earlier and later. A found route therefore tolerates sloppy steering and sloppy timing.
 */
class Solver(
    private val level: Level,
    private val margin: Double = MARGIN,
    private val slack: Int = SLACK,
    /** Checks hazards at lattice points only. Much faster; used for difficulty readings, not for validation. */
    private val quick: Boolean = false,
) {
    class Route(val dx: ByteArray, val dy: ByteArray, val items: Int) {
        val ticks get() = dx.size
        val seconds get() = dx.size * DT
    }

    private val startX = level.bays[0].cx
    private val startY = level.bays[0].cy
    private val x0 = startX - (startX / G).toInt() * G
    private val y0 = startY - (startY / G).toInt() * G
    private val nx = (level.w * TILE / G).toInt()
    private val ny = (level.h * TILE / G).toInt()
    private val n = nx * ny
    private fun wx(p: Int) = x0 + (p % nx) * G
    private fun wy(p: Int) = y0 + (p / nx) * G
    private fun indexOf(x: Double, y: Double): Int = ((y - y0) / G).roundToInt() * nx + ((x - x0) / G).roundToInt()

    private class Item(val x: Double, val y: Double, val key: Int)

    private val items = level.cells.map { Item(it.x, it.y, -1) } + level.keys.map { Item(it.x, it.y, it.color) }

    /** Items in the order a shortest walk to the open gate picks them up, or null if no walk exists. */
    private fun plan(): List<Int>? {
        val w = level.w
        val tiles = w * level.h
        val masks = 1 shl items.size
        val cellMask = (1 shl level.cells.size) - 1
        val from = IntArray(tiles * masks) { -1 }
        val itemAt = IntArray(tiles) { -1 }
        items.forEachIndexed { i, it -> itemAt[(it.y / TILE).toInt() * w + (it.x / TILE).toInt()] = i }
        val doorAt = IntArray(tiles) { -1 }
        level.doors.forEach { doorAt[it.ty * w + it.tx] = it.color }
        val padAt = IntArray(tiles) { -1 }
        level.pads.forEach { padAt[(it.y / TILE).toInt() * w + (it.x / TILE).toInt()] = it.partner }
        val start = (startY / TILE).toInt() * w + (startX / TILE).toInt()
        val queue = IntArray(tiles * masks)
        var head = 0
        var tail = 0
        queue[tail++] = start
        from[start] = start
        while (head < tail) {
            val s = queue[head++]
            val mask = s / tiles
            val t = s % tiles
            val zx = (t % w + 0.5) * TILE
            val zy = (t / w + 0.5) * TILE
            if (mask and cellMask == cellMask && level.exit.contains(zx, zy)) {
                val order = ArrayList<Int>()
                var c = s
                while (from[c] != c) {
                    val gained = (c / tiles) and (from[c] / tiles).inv()
                    if (gained != 0) order += Integer.numberOfTrailingZeros(gained)
                    c = from[c]
                }
                return order.reversed()
            }
            for (m in 1..4) {
                val tx = t % w + DX[m]
                val ty = t / w + DY[m]
                if (level.isSolid(tx, ty)) continue
                var nt = ty * w + tx
                val door = doorAt[nt]
                if (door >= 0 && items.indices.none { mask shr it and 1 == 1 && items[it].key == door }) continue
                if (padAt[nt] >= 0) {
                    val q = level.pads[padAt[nt]]
                    nt = (q.y / TILE).toInt() * w + (q.x / TILE).toInt()
                }
                val nm = if (itemAt[nt] >= 0) mask or (1 shl itemAt[nt]) else mask
                val ns = nm * tiles + nt
                if (from[ns] < 0) {
                    from[ns] = s
                    queue[tail++] = ns
                }
            }
        }
        return null
    }

    var failure = ""
        private set

    fun solve(maxSeconds: Double = 90.0): Route? {
        if (level.pads.isNotEmpty()) {
            require(abs((level.pads[0].x - x0) / G % 1.0) < 1e-6 && abs((level.pads[0].y - y0) / G % 1.0) < 1e-6) {
                "${level.name}: rooms with pads need a start bay with odd dimensions"
            }
        }
        val order = plan()
        if (order == null) {
            failure = "no walkable route even without hazards"
            return null
        }
        val stages = order.size + 1
        // Walls and doors per stage.
        val free = Array(stages) { st ->
            val held = order.subList(0, st).map { items[it].key }.filter { it >= 0 }.toSet()
            BooleanArray(n) { p -> isFree(wx(p), wy(p), held) }
        }
        val itemHit = Array(order.size) { k ->
            val it = items[order[k]]
            BooleanArray(n) { p -> circleHitsBox(it.x, it.y, World.PICKUP_REACH, wx(p), wy(p), BODY_HALF) }
        }
        val padHit = IntArray(n) { p ->
            level.pads.indexOfFirst { abs(wx(p) - it.x) < World.PAD_REACH && abs(wy(p) - it.y) < World.PAD_REACH }
        }
        val inExit = BooleanArray(n) { p -> level.exit.contains(wx(p), wy(p)) }

        val layers = ArrayList<ByteArray>()
        var cur = ByteArray(stages * n)
        cur[indexOf(startX, startY)] = 1
        layers += cur
        val firstReach = IntArray(stages) { Int.MAX_VALUE }
        firstReach[0] = 0
        val edge = ByteArray(n * 5)
        val maxLayers = (maxSeconds * TICKS_PER_SECOND / STEP).toInt()
        for (layer in 0 until maxLayers) {
            val t0 = layer * STEP
            if (quick) slideWindow(layer) else { edge.fill(0); markNear(t0, near) }
            val next = ByteArray(stages * n)
            var any = false
            for (st in 0 until stages) {
                // Once the next goal has been reachable for a while, older branches stop mattering.
                if (st + 1 < stages && firstReach[st + 1] != Int.MAX_VALUE && layer - firstReach[st + 1] > PATIENCE) continue
                if (firstReach[st] == Int.MAX_VALUE) continue
                val base = st * n
                val fr = free[st]
                for (p in 0 until n) {
                    if (cur[base + p] == 0.toByte()) continue
                    for (m in 0..4) {
                        if (layer < LEAD_IN && m != 0) break
                        val q = p + DX[m] + DY[m] * nx
                        if (!fr[q]) continue
                        val ei = p * 5 + m
                        if (quick) {
                            if (window[p] != 0 || window[q] != 0) continue
                        } else if (edge[ei] == 0.toByte()) edge[ei] = if (safeEdge(p, m, q, t0, near, padHit)) 1 else 2
                        if (edge[ei] == 2.toByte()) continue
                        var to = q
                        var tele = 0
                        if (padHit[q] >= 0 && padHit[p] != padHit[q]) {
                            val d = level.pads[level.pads[padHit[q]].partner]
                            to = indexOf(d.x, d.y)
                            tele = 1
                        }
                        var ns = st
                        while (ns < order.size && itemHit[ns][to]) ns++
                        val idx = ns * n + to
                        if (next[idx] == 0.toByte()) {
                            next[idx] = (1 + m + 5 * tele + 10 * (ns - st)).toByte()
                            any = true
                            if (firstReach[ns] == Int.MAX_VALUE) firstReach[ns] = layer + 1
                            if (ns == order.size && inExit[to]) {
                                layers += next
                                return trace(layers, idx, padHit, order.size)
                            }
                        }
                    }
                }
            }
            if (!any) {
                failure = "trapped after ${"%.1f".format(t0 * DT)}s"
                return null
            }
            layers += next
            cur = next
        }
        val best = firstReach.indexOfLast { it != Int.MAX_VALUE }
        failure = "stuck at stage $best of ${order.size}" + if (best < order.size) " (next item ${items[order[best]].let { "${(it.x / TILE).toInt()},${(it.y / TILE).toInt()}" }})" else " (gate)"
        return null
    }

    private val reach = (slack + STEP - 1) / STEP
    private val ring = Array(2 * reach + 2) { BooleanArray(n) }
    private val window = IntArray(n)
    private var filled = -1

    /** Keeps, per lattice point, how many of the samples within the slack window are deadly. */
    private fun slideWindow(layer: Int) {
        while (filled < layer + 1 + reach) {
            filled++
            val row = ring[filled % ring.size]
            for (p in 0 until n) if (row[p]) window[p]--
            markNear(filled * STEP, near)
            val t = filled * STEP * DT
            for (p in 0 until n) {
                row[p] = near[p] != 0L && touches(near[p], wx(p), wy(p), t)
                if (row[p]) window[p]++
            }
        }
    }

    private val near = LongArray(n)

    private fun touches(bits: Long, x: Double, y: Double, t: Double): Boolean {
        val hz = level.hazards
        for (i in hz.indices) if (bits shr i and 1L == 1L && hz[i].hits(t, x, y, HIT_HALF, margin)) return true
        for (i in level.crushers.indices) {
            if (bits shr (hz.size + i) and 1L == 1L && level.crushers[i].overlaps(t, x, y, BODY_HALF + margin)) return true
        }
        return false
    }

    private fun isFree(x: Double, y: Double, keys: Set<Int>): Boolean {
        val e = BODY_HALF - 0.02
        for (cy in doubleArrayOf(y - e, y + e)) for (cx in doubleArrayOf(x - e, x + e)) {
            val tx = Math.floor(cx / TILE).toInt()
            val ty = Math.floor(cy / TILE).toInt()
            if (level.isSolid(tx, ty)) return false
            if (level.doors.any { it.tx == tx && it.ty == ty && it.color !in keys }) return false
        }
        return true
    }

    /** Flags, per lattice point, which hazards come close enough during this layer to need an exact check. */
    private fun markNear(t0: Int, near: LongArray) {
        near.fill(0L)
        val out = DoubleArray(2)
        val mid = (t0 + STEP / 2.0) * DT
        val span = (slack + STEP) * DT
        level.hazards.forEachIndexed { i, h ->
            when (h) {
                is Drone -> {
                    h.locate(mid, out)
                    val r = h.radius + margin + HIT_HALF + G + h.speed * span + 2
                    flag(near, i, out[0] - r, out[1] - r, out[0] + r, out[1] + r)
                }
                is Orbiter -> {
                    val r = h.radii.last() + h.radius + margin + HIT_HALF + G + 2
                    flag(near, i, h.cx - r, h.cy - r, h.cx + r, h.cy + r)
                }
                is Beam -> {
                    val r = Beam.THICKNESS + margin + HIT_HALF + G + 2
                    flag(
                        near, i,
                        minOf(h.x1, h.x1 + h.sweepX) - r, minOf(h.y1, h.y1 + h.sweepY) - r,
                        maxOf(h.x2, h.x2 + h.sweepX) + r, maxOf(h.y2, h.y2 + h.sweepY) + r,
                    )
                }
            }
        }
        level.crushers.forEachIndexed { k, c ->
            val r = margin + BODY_HALF + G + 2
            flag(
                near, level.hazards.size + k,
                minOf(c.x, c.x + c.dx) - r, minOf(c.y, c.y + c.dy) - r,
                maxOf(c.x, c.x + c.dx) + c.w + r, maxOf(c.y, c.y + c.dy) + c.h + r,
            )
        }
    }

    private fun flag(near: LongArray, bit: Int, l: Double, t: Double, r: Double, b: Double) {
        val ax = ((l - x0) / G).toInt().coerceIn(0, nx - 1)
        val bx = ((r - x0) / G).toInt().coerceIn(0, nx - 1)
        val ay = ((t - y0) / G).toInt().coerceIn(0, ny - 1)
        val by = ((b - y0) / G).toInt().coerceIn(0, ny - 1)
        for (y in ay..by) for (x in ax..bx) near[y * nx + x] = near[y * nx + x] or (1L shl bit)
    }

    private fun safeEdge(p: Int, m: Int, q: Int, t0: Int, near: LongArray, padHit: IntArray): Boolean {
        val bits = near[p] or near[q]
        if (padHit[q] >= 0 && padHit[p] != padHit[q]) {
            val d = level.pads[level.pads[padHit[q]].partner]
            for (k in 3..STEP) if (hit(-1L, d.x, d.y, t0 + k)) return false
        }
        if (bits == 0L) return true
        for (k in 1..STEP) {
            val x = wx(p) + DX[m] * PLAYER_STEP * k
            val y = wy(p) + DY[m] * PLAYER_STEP * k
            if (hit(bits, x, y, t0 + k)) return false
        }
        return true
    }

    private fun hit(bits: Long, x: Double, y: Double, tick: Int): Boolean {
        for (s in -slack..slack step 4) if (touches(bits, x, y, (tick + s) * DT)) return true
        return false
    }

    private fun trace(layers: List<ByteArray>, end: Int, padHit: IntArray, count: Int): Route {
        val moves = IntArray(layers.size - 1)
        val teleported = BooleanArray(layers.size - 1)
        var at = end
        for (l in layers.size - 1 downTo 1) {
            val code = layers[l][at].toInt() - 1
            val m = code % 5
            val tele = code / 5 % 2
            val st = at / n - code / 10
            var p = at % n
            if (tele == 1) {
                val pad = level.pads[level.pads[padHit[p]].partner]
                val prev = layers[l - 1]
                p = (0 until n).first { q ->
                    val r = q + DX[m] + DY[m] * nx
                    prev[st * n + q] != 0.toByte() && r in 0 until n && padHit[r] >= 0 && padHit[q] != padHit[r] &&
                        level.pads[padHit[r]] === pad && safeEdgeAgain(q, m, r, (l - 1) * STEP, padHit)
                }
            } else {
                p -= DX[m] + DY[m] * nx
            }
            moves[l - 1] = m
            teleported[l - 1] = tele == 1
            at = st * n + p
        }
        val dx = ByteArray(moves.size * STEP)
        val dy = ByteArray(moves.size * STEP)
        for (i in moves.indices) for (k in 0 until STEP) {
            // The fourth tick lands on a pad; hold still for the fifth to stay on the lattice.
            if (teleported[i] && k == STEP - 1) continue
            dx[i * STEP + k] = DX[moves[i]].toByte()
            dy[i * STEP + k] = DY[moves[i]].toByte()
        }
        return Route(dx, dy, count)
    }

    private val nearAll = LongArray(n)
    private fun safeEdgeAgain(p: Int, m: Int, q: Int, t0: Int, padHit: IntArray): Boolean {
        if (quick) return true
        markNear(t0, nearAll)
        return safeEdge(p, m, q, t0, nearAll, padHit)
    }

    companion object {
        /** Extra units added around every hazard: 15% of a tile, a quarter of the ember. */
        const val MARGIN = 6.0

        /** Timing slack in ticks either way: 100 ms early or late. Sampled every 4 ticks. */
        const val SLACK = 12

        /** Lattice pitch in units. */
        private const val G = 8.0

        /** Ticks per search layer; the ember covers one lattice step in this time. */
        const val STEP = 5
        private const val PATIENCE = 24 * 12

        /** Layers spent waiting in the start bay, so routes can also be replayed early. */
        const val LEAD_IN = 3
        private val DX = intArrayOf(0, 1, -1, 0, 0)
        private val DY = intArrayOf(0, 0, 0, 1, -1)

        /** Replays a route through the real engine. Positive [delay] starts late, negative starts early. */
        fun replay(level: Level, route: Route, inflate: Double, delay: Int = 0): World {
            val w = World(level, inflate)
            repeat(maxOf(0, delay)) { w.step(0.0, 0.0) }
            for (i in maxOf(0, -delay) until route.ticks) {
                w.step(route.dx[i].toDouble(), route.dy[i].toDouble())
                if (w.state != World.State.ALIVE) break
            }
            return w
        }
    }
}
