package com.veigapunk.redline.core

import kotlin.math.abs
import kotlin.math.sqrt

/** Things that happened during a step; the shell turns them into sound, haptics and particles. */
object Event {
    const val CELL = 1
    const val KEY = 2
    const val DOOR = 3
    const val TELEPORT = 4
    const val RELAY = 5
    const val GATE_OPEN = 6
    const val GATE_LOCKED = 7
    const val DEATH = 8
    const val RESPAWN = 9
    const val WIN = 10
}

/** The whole simulation of one room at a fixed timestep. No clocks, no randomness, no allocation per step. */
class World(val level: Level, private val hazardInflate: Double = 0.0) {
    enum class State { ALIVE, DEAD, WON }

    var state = State.ALIVE
        private set

    /** Ticks since the room was entered; drives every hazard and never resets on death. */
    var tick = 0
        private set
    val time: Double get() = tick * DT

    var x = level.bays[0].cx
        private set
    var y = level.bays[0].cy
        private set
    var prevX = x
        private set
    var prevY = y
        private set

    var deaths = 0
        private set

    /** Ticks on the player's clock. Starts with the first move, keeps running through deaths. */
    var timerTicks = 0
        private set
    var started = false
        private set
    val timerMs: Int get() = (timerTicks * 1000L / TICKS_PER_SECOND).toInt()

    var bay = 0
        private set
    var deadTicks = 0
        private set

    /** 0 lying on the floor, 1 carried since the last bay, 2 banked. */
    private val cellState = ByteArray(level.cells.size)
    private val keyState = ByteArray(level.keys.size)
    var cellsHeld = 0
        private set

    /** Cells picked up without dying or banking, for the rising pickup tone. */
    var cellStreak = 0
        private set
    val gateOpen: Boolean get() = cellsHeld == level.cells.size
    private var insideLockedGate = false

    private val eventKind = IntArray(16)
    private val eventArg = IntArray(16)
    var eventCount = 0
        private set

    fun eventKind(i: Int) = eventKind[i]
    fun eventArg(i: Int) = eventArg[i]
    fun cellTaken(i: Int) = cellState[i] != 0.toByte()
    fun cellBanked(i: Int) = cellState[i] == 2.toByte()
    fun keyTaken(i: Int) = keyState[i] != 0.toByte()
    fun doorOpen(color: Int): Boolean {
        for (i in level.keys.indices) if (level.keys[i].color == color && keyTaken(i)) return true
        return false
    }

    private fun emit(kind: Int, arg: Int = 0) {
        if (eventCount < eventKind.size) {
            eventKind[eventCount] = kind
            eventArg[eventCount] = arg
            eventCount++
        }
    }

    /** Advances one tick. ([ix],[iy]) is the steering direction; any non-zero length means full speed. */
    fun step(ix: Double, iy: Double) {
        eventCount = 0
        prevX = x
        prevY = y
        if (state == State.WON) return
        if (state == State.DEAD) {
            tick++
            timerTicks++
            deadTicks++
            if (deadTicks >= RESPAWN_TICKS) respawn()
            return
        }
        val len = sqrt(ix * ix + iy * iy)
        val moving = len > 1e-3
        if (moving) started = true
        if (moving) move(ix / len * PLAYER_STEP, iy / len * PLAYER_STEP)
        tick++
        if (started) timerTicks++
        if (!ridePush()) {
            die()
            return
        }
        usePads()
        collect()
        if (state != State.ALIVE) return
        val t = time
        val hz = level.hazards
        for (i in hz.indices) {
            if (hz[i].hits(t, x, y, HIT_HALF, hazardInflate)) {
                die()
                return
            }
        }
    }

    // --- movement -----------------------------------------------------------------------------

    private fun blockedByTiles(px: Double, py: Double): Boolean {
        val e = BODY_HALF - SKIN
        val x0 = Math.floor((px - e) / TILE).toInt()
        val x1 = Math.floor((px + e) / TILE).toInt()
        val y0 = Math.floor((py - e) / TILE).toInt()
        val y1 = Math.floor((py + e) / TILE).toInt()
        for (ty in y0..y1) for (tx in x0..x1) if (level.isSolid(tx, ty)) return true
        val doors = level.doors
        for (i in doors.indices) {
            val d = doors[i]
            if (d.tx in x0..x1 && d.ty in y0..y1 && !doorOpen(d.color)) return true
        }
        return false
    }

    private fun blockedByCrushers(px: Double, py: Double, except: Int): Boolean {
        val cr = level.crushers
        for (i in cr.indices) if (i != except && cr[i].overlaps(time, px, py, BODY_HALF - SKIN)) return true
        return false
    }

    private fun blocked(px: Double, py: Double) = blockedByTiles(px, py) || blockedByCrushers(px, py, -1)

    private fun move(dx: Double, dy: Double) {
        val blockedX = abs(dx) > 1e-9 && !slideX(dx)
        val blockedY = abs(dy) > 1e-9 && !slideY(dy)
        // Corner assist: pushing into a wall a hair beside an opening eases the ember around the corner.
        if (blockedX && abs(dy) < abs(dx) * 0.6) {
            val n = opening(dx, alongX = true)
            if (n != 0.0) slideY(n.coerceIn(-PLAYER_STEP, PLAYER_STEP))
        } else if (blockedY && abs(dx) < abs(dy) * 0.6) {
            val n = opening(dy, alongX = false)
            if (n != 0.0) slideX(n.coerceIn(-PLAYER_STEP, PLAYER_STEP))
        }
    }

    /** Signed sideways distance to the nearest gap within reach, or 0 when there is none. */
    private fun opening(d: Double, alongX: Boolean): Double {
        val ahead = if (d > 0) 2.0 else -2.0
        var k = 1.0
        while (k <= CORNER_ASSIST) {
            if (alongX) {
                if (!blocked(x + ahead, y - k) && !blocked(x, y - k)) return -k
                if (!blocked(x + ahead, y + k) && !blocked(x, y + k)) return k
            } else {
                if (!blocked(x - k, y + ahead) && !blocked(x - k, y)) return -k
                if (!blocked(x + k, y + ahead) && !blocked(x + k, y)) return k
            }
            k += 1.0
        }
        return 0.0
    }

    private fun slideX(d: Double): Boolean {
        if (!blocked(x + d, y)) {
            x += d
            return true
        }
        var lo = 0.0
        var hi = d
        repeat(10) {
            val mid = (lo + hi) / 2
            if (blocked(x + mid, y)) hi = mid else lo = mid
        }
        x += lo
        return false
    }

    private fun slideY(d: Double): Boolean {
        if (!blocked(x, y + d)) {
            y += d
            return true
        }
        var lo = 0.0
        var hi = d
        repeat(10) {
            val mid = (lo + hi) / 2
            if (blocked(x, y + mid)) hi = mid else lo = mid
        }
        y += lo
        return false
    }

    /** Lets crushers shove the ember after they moved this tick. Returns false when it is pinned. */
    private fun ridePush(): Boolean {
        val cr = level.crushers
        for (i in cr.indices) {
            val c = cr[i]
            if (!c.overlaps(time, x, y, BODY_HALF - SKIN)) continue
            val forward = c.stroke(time) >= c.stroke(time - DT)
            if (c.dx != 0.0) {
                val right = (c.dx > 0) == forward
                x = if (right) c.left(time) + c.w + BODY_HALF else c.left(time) - BODY_HALF
            } else {
                val down = (c.dy > 0) == forward
                y = if (down) c.top(time) + c.h + BODY_HALF else c.top(time) - BODY_HALF
            }
            if (!blockedByTiles(x, y) && !blockedByCrushers(x, y, i)) continue
            // Squeezed, but a small sidestep would free it: be kind.
            var k = 1.0
            var free = false
            while (k <= PIN_FORGIVENESS && !free) {
                val sx = if (c.dx != 0.0) 0.0 else k
                val sy = if (c.dx != 0.0) k else 0.0
                if (!blockedByTiles(x + sx, y + sy) && !blockedByCrushers(x + sx, y + sy, i)) {
                    x += sx; y += sy; free = true
                } else if (!blockedByTiles(x - sx, y - sy) && !blockedByCrushers(x - sx, y - sy, i)) {
                    x -= sx; y -= sy; free = true
                }
                k += 1.0
            }
            if (!free) return false
        }
        return true
    }

    // --- things on the floor --------------------------------------------------------------------

    private fun onPad(p: Pad, px: Double, py: Double) = abs(px - p.x) < PAD_REACH && abs(py - p.y) < PAD_REACH

    /** Pads fire on entry only, so arriving on the partner pad never bounces straight back. */
    private fun usePads() {
        val pads = level.pads
        for (i in pads.indices) {
            val p = pads[i]
            if (onPad(p, x, y) && !onPad(p, prevX, prevY)) {
                val q = pads[p.partner]
                x = q.x
                y = q.y
                prevX = x
                prevY = y
                emit(Event.TELEPORT, i)
                return
            }
        }
    }

    private fun collect() {
        val cells = level.cells
        for (i in cells.indices) {
            if (cellState[i] == 0.toByte() && circleHitsBox(cells[i].x, cells[i].y, PICKUP_REACH, x, y, BODY_HALF)) {
                cellState[i] = 1
                cellsHeld++
                emit(Event.CELL, cellStreak)
                cellStreak++
                if (gateOpen) emit(Event.GATE_OPEN)
            }
        }
        val keys = level.keys
        for (i in keys.indices) {
            if (keyState[i] == 0.toByte() && circleHitsBox(keys[i].x, keys[i].y, PICKUP_REACH, x, y, BODY_HALF)) {
                val wasOpen = doorOpen(keys[i].color)
                keyState[i] = 1
                emit(Event.KEY, keys[i].color)
                if (!wasOpen) emit(Event.DOOR, keys[i].color)
            }
        }
        val bays = level.bays
        for (i in bays.indices) {
            if (!bays[i].contains(x, y)) continue
            var banked = false
            for (k in cellState.indices) if (cellState[k] == 1.toByte()) {
                cellState[k] = 2; banked = true
            }
            for (k in keyState.indices) if (keyState[k] == 1.toByte()) {
                keyState[k] = 2; banked = true
            }
            if (i != bay || banked) emit(Event.RELAY, i)
            if (banked) cellStreak = 0
            bay = i
        }
        val inGate = level.exit.contains(x, y)
        if (inGate && gateOpen) {
            state = State.WON
            emit(Event.WIN)
        } else if (inGate && !insideLockedGate) {
            emit(Event.GATE_LOCKED)
        }
        insideLockedGate = inGate
    }

    private fun die() {
        state = State.DEAD
        deadTicks = 0
        deaths++
        emit(Event.DEATH)
    }

    private fun respawn() {
        for (k in cellState.indices) if (cellState[k] == 1.toByte()) {
            cellState[k] = 0; cellsHeld--
        }
        for (k in keyState.indices) if (keyState[k] == 1.toByte()) keyState[k] = 0
        cellStreak = 0
        x = level.bays[bay].cx
        y = level.bays[bay].cy
        prevX = x
        prevY = y
        insideLockedGate = false
        state = State.ALIVE
        emit(Event.RESPAWN)
    }

    companion object {
        /** About 0.38 s between dying and moving again. */
        const val RESPAWN_TICKS = 45
        const val CORNER_ASSIST = 9.0
        const val PIN_FORGIVENESS = 9.0
        const val PICKUP_REACH = 11.0
        const val PAD_REACH = 11.0
        private const val SKIN = 0.01
    }
}
