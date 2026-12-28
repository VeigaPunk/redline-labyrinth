package com.veigapunk.redline.game

import android.graphics.Canvas
import com.veigapunk.redline.core.Level
import com.veigapunk.redline.core.Rooms
import com.veigapunk.redline.core.TICKS_PER_SECOND
import com.veigapunk.redline.core.World
import kotlin.math.floor
import kotlin.math.min

/** A recorded clean run that plays on the title screen. */
class Demo {
    private val level: Level = Rooms.load(ROOM)
    private var world = World(level)
    private var renderer: RoomRenderer? = null
    private var lag = 0f
    private var tick = 0
    private var rest = 0f
    private var ox = 0f
    private var oy = 0f
    private val run = decode(ROUTE)

    /** Where the room sits on the title, in design units; the wordmark's line runs into its start bay. */
    var left = 0f
        private set
    var startY = 0f
        private set

    fun resize(g: Game) {
        val space = titleDemoWidth(g) * g.unit
        val tile = floor(min(space / level.w, 560f * g.unit / level.h)).toInt().coerceAtLeast(6)
        val r = RoomRenderer(level, tile, Sprites(tile / 40f))
        r.begin(world)
        renderer = r
        ox = floor((g.right - 70f) * g.unit - r.widthPx)
        oy = floor(LINE_Y * g.unit - (level.bays[0].cy / 40.0).toFloat() * tile)
        left = ox / g.unit
        startY = LINE_Y
    }

    fun restart() {
        world = World(level)
        renderer?.begin(world)
        lag = 0f
        tick = 0
        rest = 0f
    }

    fun update(dt: Float) {
        val r = renderer ?: return
        if (world.state == World.State.ALIVE) {
            lag += dt * TICKS_PER_SECOND
            while (lag >= 1f && world.state == World.State.ALIVE) {
                lag -= 1f
                val m = if (tick < run.size) run[tick].toInt() else 0
                tick++
                world.step(DX[m], DY[m])
                r.afterStep(world, calm = true)
            }
            if (world.state != World.State.ALIVE) lag = 1f
        } else {
            rest += dt
            if (rest > 1.2f) restart()
        }
        r.update(dt, world)
    }

    fun draw(c: Canvas) {
        renderer?.draw(c, ox, oy, world, lag.coerceIn(0f, 1f), false)
    }

    companion object {
        const val ROOM = 19
        const val LINE_Y = 372f

        /** Run-length moves in 5-tick units: Stay, Right, Left, Down, Up. */
        const val ROUTE = "S2R1D17R2D3L6D25U1R33D2R15U1R3U14R1U25R3U7R28D2R4U1R24L4D16L2D4R2D20"

        private val DX = doubleArrayOf(0.0, 1.0, -1.0, 0.0, 0.0)
        private val DY = doubleArrayOf(0.0, 0.0, 0.0, 1.0, -1.0)

        fun titleDemoWidth(g: Game) = (g.right - g.left) * 0.40f

        /** One move code per simulation tick. */
        fun decode(route: String): ByteArray {
            val out = ArrayList<Byte>()
            var i = 0
            while (i < route.length) {
                val m = "SRLDU".indexOf(route[i++])
                var n = 0
                while (i < route.length && route[i].isDigit()) n = n * 10 + (route[i++] - '0')
                repeat(n * 5) { out += m.toByte() }
            }
            return out.toByteArray()
        }
    }
}
