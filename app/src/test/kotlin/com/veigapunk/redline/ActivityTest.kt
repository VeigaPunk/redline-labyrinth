package com.veigapunk.redline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** The real activity through the lifecycle, including being killed in the middle of a room. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h360dp-land-xxhdpi")
class ActivityTest {
    /** The frame loop reposts itself forever; let the test decide when time passes. */
    @Before
    fun holdFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    @Test
    fun survivesPauseResumeAndProcessDeath() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = c.get()
        assertFalse(a.isFinishing)
        ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS)
        c.pause().resume().pause().stop().start().resume()
        c.windowFocusChanged(false).windowFocusChanged(true)
        val state = Bundle()
        c.pause().stop().saveInstanceState(state).destroy()

        state.putInt("room", 6)
        val again = Robolectric.buildActivity(MainActivity::class.java).setup(state)
        val out = Bundle()
        again.saveInstanceState(out)
        assertEquals(6, out.getInt("room"))
        val root = again.get().window.decorView
        root.draw(Canvas(Bitmap.createBitmap(2400, 1080, Bitmap.Config.ARGB_8888)))
        root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_R))
        root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_R))
        again.pause().stop().destroy()
    }

    @Test
    fun launcherIconRenders() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val bmp = Bitmap.createBitmap(1296, 432, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        fun put(id: Int, x: Int) = a.getDrawable(id)!!.apply { setBounds(x, 0, x + 432, 432) }.draw(c)
        put(R.drawable.ic_launcher_background, 0)
        put(R.drawable.ic_launcher_foreground, 0)
        put(R.mipmap.ic_launcher, 432)
        c.drawRect(864f, 0f, 1296f, 432f, android.graphics.Paint().apply { color = 0xFF335577.toInt() })
        put(R.drawable.ic_launcher_monochrome, 864)
        assertTrue(bmp.getPixel(276, 216) != bmp.getPixel(5, 5))
        File("build/shots").mkdirs()
        FileOutputStream("build/shots/icon.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
