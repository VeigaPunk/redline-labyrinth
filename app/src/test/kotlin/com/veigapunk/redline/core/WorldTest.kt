package com.veigapunk.redline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldTest {
    private fun level(map: String, fill: RoomBuilder.() -> Unit = {}) = RoomBuilder(0, 0, "Test", map).apply(fill).build()

    private fun World.walk(dx: Int, dy: Int, ticks: Int) = repeat(ticks) { step(dx.toDouble(), dy.toDouble()) }

    private fun World.saw(kind: Int) = (0 until eventCount).any { eventKind(it) == kind }

    @Test
    fun movesAtFullSpeedInAnyDirectionAndStopsAtWalls() {
        val w = World(level("########\n#S....E#\n########"))
        val x = w.x
        w.step(0.2, 0.0)
        assertEquals(PLAYER_STEP, w.x - x, 1e-9)
        w.walk(-1, 0, 120)
        assertEquals(TILE + BODY_HALF, w.x, 0.02)
        w.walk(0, -1, 60)
        assertEquals(TILE + BODY_HALF, w.y, 0.02)
        assertFalse(w.started && w.timerTicks == 0)
    }

    @Test
    fun slidesAlongWallsAndSlipsAroundCorners() {
        // The opening above column 3 is one tile wide; approach it a few units off centre.
        val w = World(level("######\n###.##\n###E##\n#S...#\n######"))
        w.walk(1, 0, 42)
        assertTrue("setup: should be off centre, at ${w.x}", w.x < 3 * TILE + BODY_HALF && w.x > 2 * TILE + BODY_HALF)
        w.walk(0, -1, 60)
        assertEquals(World.State.WON, w.state)
    }

    @Test
    fun timerWaitsForTheFirstMove() {
        val w = World(level("######\n#S..E#\n######"))
        w.walk(0, 0, 50)
        assertEquals(0, w.timerTicks)
        assertEquals(50, w.tick)
        w.walk(1, 0, 12)
        assertEquals(12, w.timerTicks)
        assertEquals(100, w.timerMs)
    }

    @Test
    fun deathReturnsToBayAndOnlyLosesUnbankedCells() {
        val l = level("###########\n#S.o.R.o.E#\n###########") { col(8, 1, 1, 0.0001) }
        val w = World(l)
        var opened = false
        while (w.bay == 0) w.walk(1, 0, 1)
        assertTrue(w.cellBanked(0))
        while (w.state == World.State.ALIVE) {
            w.walk(1, 0, 1)
            opened = opened || w.saw(Event.GATE_OPEN)
        }
        assertTrue(opened)
        assertEquals(World.State.DEAD, w.state)
        assertEquals(1, w.deaths)
        val clock = w.timerTicks
        w.walk(1, 0, World.RESPAWN_TICKS)
        assertEquals(World.State.ALIVE, w.state)
        assertEquals("clock keeps running through a death", clock + World.RESPAWN_TICKS, w.timerTicks)
        assertEquals(l.bays[1].cx, w.x, 1e-9)
        assertTrue(w.cellTaken(0))
        assertFalse(w.cellTaken(1))
        assertEquals(1, w.cellsHeld)
        assertFalse(w.gateOpen)
    }

    @Test
    fun lockedGateDoesNotEndTheRoom() {
        val w = World(level("########\n#S.E..o#\n########"))
        var nudged = false
        while (w.cellsHeld == 0) {
            w.walk(1, 0, 1)
            nudged = nudged || w.saw(Event.GATE_LOCKED)
        }
        assertTrue(nudged)
        assertEquals(World.State.ALIVE, w.state)
        w.walk(-1, 0, 200)
        assertEquals(World.State.WON, w.state)
    }

    @Test
    fun keycardsOpenMatchingDoorsOnly() {
        val w = World(level("##########\n#Sa.A.B.E#\n########b#\n##########"))
        w.walk(1, 0, 25)
        assertTrue(w.doorOpen(0))
        assertFalse(w.doorOpen(1))
        w.walk(1, 0, 200)
        assertTrue("stopped by the second door", w.x < 6 * TILE)
    }

    @Test
    fun padsLinkBothWaysWithoutBouncing() {
        val l = level("##########\n#S.1##1.E#\n##########")
        val w = World(l)
        var jumps = 0
        repeat(95) {
            w.walk(1, 0, 1)
            if (w.saw(Event.TELEPORT)) jumps++
        }
        assertEquals(1, jumps)
        assertEquals(World.State.WON, w.state)
    }

    @Test
    fun pressesPushAndPin() {
        // Open space beyond: only a shove.
        val push = World(level("##########\n#S......E#\n##########") { crusher(2, 1, 1, 1, 2, 0, slam = 0.5, rest = 0.5) })
        push.walk(1, 0, 8)
        while (push.time < 1.0) push.walk(0, 0, 1)
        assertEquals(World.State.ALIVE, push.state)
        // The bay sits left of the press, so step around by starting on the far side instead.
        val pinned = World(level("######\n#S...#\n####.#\n####E#\n######") { crusher(2, 1, 1, 1, 1, 0, slam = 0.5, rest = 2.0) })
        pinned.walk(1, 0, 60)
        assertTrue("a resting press is a wall", pinned.x < 2 * TILE)
        val shoved = World(level("#######\n#..S..#\n#.....#\n#....E#\n#######") { crusher(1, 1, 1, 1, 1, 0, slam = 0.4, hold = 5.0, rest = 0.5) })
        shoved.walk(-1, 0, 30)
        assertEquals(2 * TILE + BODY_HALF, shoved.x, 0.05)
        shoved.walk(0, 0, 90)
        assertEquals("shoved one tile, unharmed", World.State.ALIVE, shoved.state)
        assertEquals(3 * TILE + BODY_HALF, shoved.x, 0.05)
        val crushed = World(level("######\n#..S.#\n####E#\n######") { crusher(1, 1, 1, 1, 3, 0, slam = 0.4, hold = 5.0, rest = 0.5) })
        crushed.walk(0, 0, 110)
        assertEquals("pinned against the wall", 1, crushed.deaths)
    }

    @Test
    fun beamsWarnBeforeFiring() {
        val b = level("#####\n#S.E#\n#...#\n#####") { beamV(2, 1, 1.0, 1.5) }.hazards[0] as Beam
        assertTrue(b.isLit(0.1))
        assertFalse(b.isLit(1.2))
        assertEquals(0.0, b.charge(1.2), 0.0)
        assertTrue(b.charge(2.4) > 0.7)
    }

    @Test
    fun simulationIsDeterministic() {
        val a = World(Rooms.load(57))
        val b = World(Rooms.load(57))
        for (i in 0 until 4000) {
            val dx = Math.sin(i * 0.011)
            val dy = Math.cos(i * 0.017)
            a.step(dx, dy); b.step(dx, dy)
        }
        assertEquals(a.x, b.x, 0.0)
        assertEquals(a.y, b.y, 0.0)
        assertEquals(a.deaths, b.deaths)
    }

    @Test
    fun steppingAllocatesNothing() {
        // By reflection, because tests compile against the Android class library.
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val read = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val me = Thread.currentThread().id
        fun allocated() = read.invoke(bean, me) as Long
        for (room in intArrayOf(19, 29, 39, 49, 58, 59)) {
            val w = World(Rooms.load(room))
            repeat(20_000) { w.step(Math.sin(it * 0.01), Math.cos(it * 0.013)) }
            val before = allocated()
            repeat(20_000) { w.step(Math.sin(it * 0.01), Math.cos(it * 0.013)) }
            val used = allocated() - before
            assertTrue("room ${room + 1} allocated $used bytes over 20000 steps", used < 20_000)
        }
    }

    /** Wild input in every room: never inside a wall, never stuck dead, never off the map. */
    @Test
    fun randomPlayNeverEscapesTheFloor() {
        val rnd = java.util.Random(7)
        for (i in 0 until Rooms.count) {
            val w = World(Rooms.load(i))
            var dx = 0.0
            var dy = 0.0
            for (t in 0 until 120 * 40) {
                if (t % 9 == 0) {
                    val a = rnd.nextDouble() * 6.283
                    dx = Math.cos(a); dy = Math.sin(a)
                }
                w.step(dx, dy)
                if (w.state == World.State.WON) break
                for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                    val tx = Math.floor((w.x + sx * (BODY_HALF - 0.1)) / TILE).toInt()
                    val ty = Math.floor((w.y + sy * (BODY_HALF - 0.1)) / TILE).toInt()
                    if (w.state == World.State.ALIVE) assertFalse("room ${i + 1}: inside wall at $tx,$ty", w.level.isSolid(tx, ty))
                }
            }
        }
    }
}
