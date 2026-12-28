package com.veigapunk.redline

import com.veigapunk.redline.core.Rooms
import com.veigapunk.redline.core.Solver
import com.veigapunk.redline.core.World
import com.veigapunk.redline.game.Demo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The title screen replays a recorded run; it must stay in step with the room it was recorded in. */
class DemoTest {
    @Test
    fun recordedRunStillWins() {
        val level = Rooms.load(Demo.ROOM)
        val route = Solver(level).solve()!!
        // Written out so the recording can be refreshed when the room changes.
        val sb = StringBuilder()
        var i = 0
        while (i < route.ticks) {
            val m = code(route, i)
            var n = 0
            while (i < route.ticks && code(route, i) == m) {
                n++; i += Solver.STEP
            }
            sb.append("SRLDU"[m]).append(n)
        }
        File("build/reports").mkdirs()
        File("build/reports/demo.txt").writeText(sb.toString())

        val w = World(level)
        for (m in Demo.decode(Demo.ROUTE)) {
            w.step(doubleArrayOf(0.0, 1.0, -1.0, 0.0, 0.0)[m.toInt()], doubleArrayOf(0.0, 0.0, 0.0, 1.0, -1.0)[m.toInt()])
        }
        assertEquals(World.State.WON, w.state)
        assertEquals(0, w.deaths)
    }

    private fun code(r: Solver.Route, i: Int) = when {
        r.dx[i] > 0 -> 1
        r.dx[i] < 0 -> 2
        r.dy[i] > 0 -> 3
        r.dy[i] < 0 -> 4
        else -> 0
    }
}
