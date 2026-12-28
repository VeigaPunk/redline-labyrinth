package com.veigapunk.redline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.stream.IntStream

/** Fairness gate: no room ships unless a clean route with generous margins survives the real engine. */
class RoomsTest {
    @Test
    fun everyRoomIsBeatableWithMargin() {
        val only = System.getProperty("rooms")?.split(",")?.map { it.toInt() }
        val lines = arrayOfNulls<String>(Rooms.count)
        val tuning = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val bad = java.util.concurrent.ConcurrentLinkedQueue<String>()
        IntStream.range(0, Rooms.count).parallel().forEach { i ->
            if (only != null && i / Rooms.PER_CHAPTER + 1 !in only) return@forEach
            val tag = "${i / Rooms.PER_CHAPTER + 1}-${i % Rooms.PER_CHAPTER + 1}"
            val level = try {
                Rooms.load(i)
            } catch (e: Exception) {
                bad += "$tag ${e.message}"
                return@forEach
            }
            val solver = Solver(level)
            val route = solver.solve()
            if (route == null) {
                bad += "$tag ${level.name}: ${solver.failure}"
                return@forEach
            }
            // Late and early replays prove the timing slack; the inflated engine proves the spatial margin.
            for (delay in intArrayOf(0, Solver.SLACK, -Solver.SLACK)) {
                val w = Solver.replay(level, route, Solver.MARGIN * 0.99, delay)
                if (w.state != World.State.WON || w.deaths != 0) {
                    bad += "$tag ${level.name}: replay with delay $delay ended ${w.state} at tick ${w.tick}/${route.ticks} (${w.x / TILE}, ${w.y / TILE})"
                }
            }
            if (System.getProperty("tune") != null) tuning += "%-5s %-18s ".format(tag, level.name) + doubleArrayOf(0.7, 0.8, 0.9, 1.0, 1.15, 1.3, 1.5, 1.7).joinToString("  ") { f ->
                "%.2f:%.2f".format(f, comfort(Rooms.load(i, f)))
            }
            lines[i] = "%-5s %-20s %2dx%-2d route %5.1fs  hazards %2d  crushers %d  items %d  comfort x%.2f".format(
                tag, level.name, level.w, level.h, route.seconds, level.hazards.size, level.crushers.size, route.items, comfort(level),
            )
        }
        File("build/reports").mkdirs()
        if (tuning.isNotEmpty()) File("build/reports/tuning.txt").writeText(tuning.sorted().joinToString("\n"))
        File("build/reports/rooms.txt").writeText((lines.filterNotNull() + bad.sorted().map { "FAIL $it" }).joinToString("\n"))
        if (bad.isNotEmpty()) fail(bad.sorted().joinToString("\n"))
    }

    /** How much wider than the shipping margin a clean route could be: a difficulty reading for tuning the ramp. */
    private fun comfort(level: Level): Double {
        var best = 0.0
        for (k in doubleArrayOf(1.0, 1.15, 1.3, 1.5, 1.75, 2.0, 2.5, 3.0)) {
            if (Solver(level, Solver.MARGIN * k, (Solver.SLACK * k).toInt(), quick = true).solve(45.0) == null) break
            best = k
        }
        return best
    }

    @Test
    fun integrity() {
        val bad = ArrayList<String>()
        for (i in 0 until Rooms.count) {
            val tag = "${i / Rooms.PER_CHAPTER + 1}-${i % Rooms.PER_CHAPTER + 1}"
            try {
                bad += check(Rooms.load(i)).map { "$tag $it" }
            } catch (e: LevelFormatException) {
                bad += "$tag ${e.message}"
            }
        }
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }

    private fun check(l: Level): Set<String> {
        val out = LinkedHashSet<String>()
        if (l.w > 26 || l.h > 13) out += "too large ${l.w}x${l.h}"
        for (x in 0 until l.w) if (!l.isSolid(x, 0) || !l.isSolid(x, l.h - 1)) out += "open border at column $x"
        for (y in 0 until l.h) if (!l.isSolid(0, y) || !l.isSolid(l.w - 1, y)) out += "open border at row $y"
        for (d in l.doors) if (l.keys.none { it.color == d.color }) out += "door ${d.color} has no keycard"
        for (k in l.keys) if (l.doors.none { it.color == k.color }) out += "keycard ${k.color} has no door"
        val zones = l.bays + l.exit
        val crowd = l.hazards.sumOf { (if (it is Orbiter) it.arms * it.radii.size else 1).toInt() }
        if (l.hazards.size + l.crushers.size > 60) out += "too many hazards for the solver"
        if (crowd > 90) out += "too many hazard bodies ($crowd)"
        val p = DoubleArray(2)
        fun body(what: String, x: Double, y: Double, r: Double) {
            val tx = Math.floor(x / TILE).toInt()
            val ty = Math.floor(y / TILE).toInt()
            if (l.isSolid(tx, ty)) out += "$what inside wall at tile $tx,$ty"
            if (l.doors.any { it.tx == tx && it.ty == ty }) out += "$what crosses door at $tx,$ty"
            for (z in l.bays) if (circleTouches(x, y, r, z)) out += "$what overlaps bay ${z.tx},${z.ty}"
        }
        var t = 0.0
        while (t < 24.0) {
            for ((i, h) in l.hazards.withIndex()) when (h) {
                is Drone -> {
                    h.locate(t, p)
                    body("drone #$i", p[0], p[1], h.radius)
                }
                is Orbiter -> for (a in 0 until h.arms) for (r in h.radii) {
                    val ang = h.armAngle(t, a)
                    body("orbiter #$i r${r / TILE}", h.cx + Math.cos(ang) * r, h.cy + Math.sin(ang) * r, h.radius)
                }
                is Beam -> {
                    val s = h.slide(t)
                    for (k in 0..40) {
                        val f = 0.001 + 0.998 * k / 40
                        body(
                            "beam #$i", h.x1 + (h.x2 - h.x1) * f + h.sweepX * s, h.y1 + (h.y2 - h.y1) * f + h.sweepY * s,
                            Beam.THICKNESS,
                        )
                    }
                }
            }
            for ((i, c) in l.crushers.withIndex()) {
                val lft = c.left(t)
                val top = c.top(t)
                for (z in zones) {
                    if (lft < z.right && lft + c.w > z.left && top < z.bottom && top + c.h > z.top) out += "crusher #$i overlaps zone ${z.tx},${z.ty}"
                }
                var yy = top + 1
                while (yy < top + c.h) {
                    var xx = lft + 1
                    while (xx < lft + c.w) {
                        if (l.isSolid((xx / TILE).toInt(), (yy / TILE).toInt())) out += "crusher #$i inside wall at ${(xx / TILE).toInt()},${(yy / TILE).toInt()}"
                        xx += TILE / 2 - 1
                    }
                    yy += TILE / 2 - 1
                }
            }
            t += 1.0 / 30
        }
        return out
    }

    private fun circleTouches(x: Double, y: Double, r: Double, z: Zone): Boolean {
        val dx = maxOf(z.left - x, 0.0, x - z.right)
        val dy = maxOf(z.top - y, 0.0, y - z.bottom)
        return dx * dx + dy * dy < r * r - 1e-6
    }

    @Test
    fun namesAndHintsAreFilledIn() {
        assertEquals(Rooms.count, (0 until Rooms.count).map { Rooms.name(it) }.toSet().size)
        assertEquals(Rooms.count, Rooms.chapters.size * Rooms.PER_CHAPTER)
        assertTrue(Rooms.count >= 42)
    }
}
