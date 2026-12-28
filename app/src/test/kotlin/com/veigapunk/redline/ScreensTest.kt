package com.veigapunk.redline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import com.veigapunk.redline.core.MemoryStore
import com.veigapunk.redline.core.Progress
import com.veigapunk.redline.core.Rooms
import com.veigapunk.redline.core.Solver
import com.veigapunk.redline.core.TICKS_PER_SECOND
import com.veigapunk.redline.core.World
import com.veigapunk.redline.game.Game
import com.veigapunk.redline.game.Id
import com.veigapunk.redline.game.Silent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Drives the real game object through its screens and writes what it draws to build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ScreensTest {
    private val store = MemoryStore()

    private fun game(w: Int = 2400, h: Int = 1080, inset: Int = 90) =
        Game(store, Silent, Silent).also { it.resize(w, h, inset, 0, 0, 0) }

    private fun shoot(g: Game, name: String, w: Int = 2400, h: Int = 1080): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        g.draw(Canvas(bmp))
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    private fun Game.run(seconds: Float) = repeat((seconds * 60).toInt()) { update(1 / 60f) }

    private fun Game.tap(id: Int) {
        val w = widgets.first { it.id == id }
        pointerDown(0, w.cx * unit, w.cy * unit)
        update(1 / 60f)
        pointerUp(0, w.cx * unit, w.cy * unit)
    }

    /** Plays the solver's route for the current room, stopping after [part] of it. */
    private fun Game.playRoute(part: Double) {
        val route = Solver(world!!.level).solve()!!
        val n = (route.ticks * part).toInt()
        for (i in 0 until n) {
            axes(route.dx[i].toFloat(), route.dy[i].toFloat())
            update(1f / TICKS_PER_SECOND)
        }
    }

    private fun seedProgress() {
        val p = Progress(store, Rooms.count, Rooms.PER_CHAPTER)
        for (i in 0 until 14) p.clear(i, 4200 + i * 1730, intArrayOf(0, 2, 0, 5, 1, 0, 9)[i % 7])
        p.enter(14)
    }

    @Test
    fun menus() {
        val fresh = game()
        fresh.run(1.5f)
        shoot(fresh, "title-first-run")
        seedProgress()
        val g = game()
        g.run(7f)
        val title = shoot(g, "title")
        assertTrue("title should not be blank", title.getPixel(1200, 372) != title.getPixel(5, 1070))
        g.tap(Id.ROOMS); g.run(1f)
        assertEquals(Game.Screen.ROOMS, g.screen)
        shoot(g, "rooms")
        g.tap(Id.TAB + 4); g.run(0.3f)
        shoot(g, "rooms-locked")
        assertTrue(g.back()); g.run(1f)
        g.tap(Id.SETTINGS); g.run(1f)
        shoot(g, "settings")
        g.tap(Id.DPAD)
        assertTrue(g.settings.dpad)
        g.back(); g.run(1f)
        g.tap(Id.HOWTO); g.run(1.2f)
        shoot(g, "how-to-play")
        g.back(); g.run(1f)
        assertEquals(Game.Screen.TITLE, g.screen)
        assertFalse("back on the title closes the app", g.back())
        val small = game(1600, 900, 0)
        small.run(3f)
        shoot(small, "title-1600x900", 1600, 900)
        small.tap(Id.SETTINGS); small.run(1f)
        shoot(small, "settings-1600x900", 1600, 900)
        small.tap(Id.STICK)
    }

    /** Tablets, folding phones and split-screen windows: nothing may fall off or pile up. */
    @Test
    fun otherShapes() {
        seedProgress()
        for ((w, h) in listOf(2048 to 1536, 2176 to 1812, 1280 to 720, 1080 to 2400)) {
            val tag = "${w}x$h"
            val g = game(w, h, 0)
            g.run(3f)
            shoot(g, "shape-title-$tag", w, h)
            g.tap(Id.ROOMS); g.run(1f)
            shoot(g, "shape-rooms-$tag", w, h)
            g.back(); g.run(1f)
            g.tap(Id.SETTINGS); g.run(1f)
            shoot(g, "shape-settings-$tag", w, h)
            g.back(); g.run(1f)
            g.startRoom(29)
            g.playRoute(0.6)
            shoot(g, "shape-room-$tag", w, h)
            g.pause(); g.run(0.6f)
            shoot(g, "shape-pause-$tag", w, h)
        }
    }

    @Test
    fun roomsMidPlay() {
        val picks = listOf(0 to 0.45, 4 to 0.5, 9 to 0.55, 13 to 0.6, 19 to 0.55, 21 to 0.6, 26 to 0.6, 29 to 0.6, 31 to 0.7, 37 to 0.5, 39 to 0.7, 41 to 0.6, 45 to 0.6, 49 to 0.5, 50 to 0.7, 52 to 0.6, 55 to 0.5, 59 to 0.55)
        for ((room, part) in picks) {
            val g = game()
            g.startRoom(room)
            g.playRoute(part)
            assertEquals(World.State.ALIVE, g.world!!.state)
            shoot(g, "room-${room / 10 + 1}-${room % 10 + 1}")
        }
        val g = game(1600, 900, 0)
        g.startRoom(23)
        g.playRoute(0.6)
        shoot(g, "room-3-4-1600x900", 1600, 900)
    }

    /** Every room on one sheet per half, a second and a half in. */
    @Test
    fun contactSheets() {
        for (half in 0..1) {
            val sheet = Bitmap.createBitmap(5 * 960, 6 * 432, Bitmap.Config.ARGB_8888)
            val c = Canvas(sheet)
            for (i in 0 until 30) {
                val g = game(960, 432, 0)
                g.startRoom(half * 30 + i)
                g.run(1.5f)
                c.save()
                c.translate(i % 5 * 960f, i / 5 * 432f)
                c.clipRect(0, 0, 960, 432)
                g.draw(c)
                c.restore()
            }
            FileOutputStream(File(File("build/shots").apply { mkdirs() }, "all-rooms-${half + 1}.png")).use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun flowThroughARoom() {
        val g = game()
        g.startRoom(0)
        g.run(1f)
        shoot(g, "onboarding")
        // Run blindly to the right until a drone ends it, then keep going to see the ghost line.
        g.startRoom(2)
        var guard = 0
        while (g.world!!.deaths == 0 && guard++ < 2000) {
            g.axes(1f, 0f); g.update(1f / TICKS_PER_SECOND)
        }
        assertEquals(1, g.world!!.deaths)
        repeat(14) { g.axes(0f, 0f); g.update(1f / TICKS_PER_SECOND) }
        shoot(g, "death")
        g.run(0.8f)
        repeat(50) { g.axes(0.6f, -0.8f); g.update(1f / TICKS_PER_SECOND) }
        shoot(g, "ghost")
        g.axes(0f, 0f)
        assertTrue(g.back())
        assertEquals(Game.Overlay.PAUSE, g.overlay)
        g.run(0.5f)
        val frozen = g.world!!.tick
        g.run(0.5f)
        assertEquals("pause must stop the clock", frozen, g.world!!.tick)
        shoot(g, "pause")
        g.tap(Id.SETTINGS); g.run(1f)
        assertEquals(Game.Screen.SETTINGS, g.screen)
        g.back(); g.run(1f)
        assertEquals(Game.Overlay.PAUSE, g.overlay)
        g.tap(Id.RETRY)
        assertEquals(0, g.world!!.tick)

        g.playRoute(1.0)
        g.axes(0f, 0f)
        assertEquals(World.State.WON, g.world!!.state)
        g.run(1.5f)
        assertEquals(Game.Overlay.CLEAR, g.overlay)
        shoot(g, "room-clear")
        g.tap(Id.NEXT); g.run(1f)
        assertEquals(3, g.room)
        assertEquals(Game.Screen.PLAY, g.screen)

        // Finish the chapter's last open room for the chapter variant and the chapter card.
        val p = Progress(store, Rooms.count, Rooms.PER_CHAPTER)
        for (i in 0 until 9) p.clear(i, 9000, 0)
        val h = game()
        h.startRoom(9)
        h.playRoute(1.0)
        h.axes(0f, 0f)
        h.run(1.5f)
        assertTrue(h.lastClear!!.chapterComplete)
        shoot(h, "chapter-complete")
        h.tap(Id.NEXT); h.run(0.8f)
        shoot(h, "chapter-card")
        h.run(2.5f)
        assertEquals(10, h.room)
    }

    @Test
    fun dpadAndTouchSteering() {
        val g = game()
        g.startRoom(0)
        val x0 = g.world!!.x
        g.pointerDown(3, 600f, 700f)
        g.pointerMove(3, 700f, 705f)
        g.pointerDown(5, 1500f, 300f) // a second finger must not take over
        g.pointerMove(5, 1200f, 300f)
        repeat(30) { g.update(1f / TICKS_PER_SECOND) }
        assertTrue(g.world!!.x > x0 + 30)
        g.pointerUp(5, 1200f, 300f)
        val x1 = g.world!!.x
        repeat(10) { g.update(1f / TICKS_PER_SECOND) }
        assertTrue(g.world!!.x > x1)
        g.pointerUp(3, 700f, 705f)
        val x2 = g.world!!.x
        repeat(10) { g.update(1f / TICKS_PER_SECOND) }
        assertEquals(x2, g.world!!.x, 1e-9)

        g.settings.dpad = true
        g.settings.save()
        val d = game()
        d.startRoom(3)
        d.pointerDown(0, 90 + 60f + 200f + 150f, 1080f - 56f - 200f)
        repeat(40) { d.update(1f / TICKS_PER_SECOND) }
        assertTrue(d.world!!.x > d.world!!.level.bays[0].cx + 40)
        shoot(d, "dpad")
        // The pause button still works with a second finger down.
        val pause = d.widgets.first { it.id == Id.PAUSE }
        d.pointerDown(1, pause.cx * d.unit, pause.cy * d.unit)
        d.pointerUp(1, pause.cx * d.unit, pause.cy * d.unit)
        assertEquals(Game.Overlay.PAUSE, d.overlay)
        store.putInt("s.dpad", 0)
    }

    @Test
    fun keyboardReachesEveryMenu() {
        val g = game()
        g.run(0.5f)
        g.key(KeyEvent.KEYCODE_DPAD_RIGHT, true)
        g.key(KeyEvent.KEYCODE_DPAD_RIGHT, true)
        assertEquals(Id.ROOMS, g.widgets[g.focus].id)
        g.key(KeyEvent.KEYCODE_ENTER, true); g.run(1f)
        assertEquals(Game.Screen.ROOMS, g.screen)
        g.key(KeyEvent.KEYCODE_ESCAPE, true); g.run(1f)
        assertEquals(Game.Screen.TITLE, g.screen)
        g.key(KeyEvent.KEYCODE_ENTER, true); g.run(3f)
        assertEquals(Game.Screen.PLAY, g.screen)
        g.key(KeyEvent.KEYCODE_D, true)
        g.run(0.2f)
        assertTrue(g.world!!.started)
        g.key(KeyEvent.KEYCODE_D, false)
        g.key(KeyEvent.KEYCODE_R, true)
        assertFalse(g.world!!.started)
        g.key(KeyEvent.KEYCODE_ESCAPE, true)
        assertEquals(Game.Overlay.PAUSE, g.overlay)
    }

    @Test
    fun restoringBeforeLayoutBuildsTheRoomLater() {
        val g = Game(store, Silent, Silent)
        g.startRoom(12)
        g.pause()
        g.update(0.1f)
        g.draw(Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)))
        g.resize(2400, 1080, 0, 0, 0, 0)
        assertEquals(12, g.world!!.level.index)
        assertEquals(Game.Overlay.PAUSE, g.overlay)
        g.resize(1080, 2400, 0, 0, 0, 0)
        g.draw(Canvas(Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)))
        g.suspend()
    }
}
