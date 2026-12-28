package com.veigapunk.redline

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.veigapunk.redline.audio.AudioEngine
import com.veigapunk.redline.game.Game

class MainActivity : Activity() {
    private lateinit var audio: AudioEngine
    private lateinit var game: Game
    private lateinit var view: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audio = AudioEngine(applicationContext)
        game = Game(PrefsStore(applicationContext), audio, Haptics(applicationContext))
        view = GameView(this, game)
        setContentView(view)
        view.requestFocus()
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        preferFastestRefresh()
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, OnBackInvokedCallback { goBack() },
            )
        }
        // Killed in the background mid-room: come back to that room, paused, not to the title.
        val room = savedInstanceState?.getInt(KEY_ROOM, -1) ?: -1
        if (room in 0 until game.progress.rooms) {
            game.startRoom(room)
            game.pause()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ROOM, if (game.screen == Game.Screen.PLAY && game.overlay != Game.Overlay.CLEAR) game.room else -1)
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        audio.resume()
        view.start()
    }

    override fun onPause() {
        view.stop()
        game.suspend()
        audio.pause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars() else game.suspend()
    }

    // Android 13 and later go through the back dispatcher registered in onCreate.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Used below Android 13; newer versions use the back dispatcher.")
    override fun onBackPressed() = goBack()

    private fun goBack() {
        if (!game.back()) finish()
    }

    private fun hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    /** Asks for the highest refresh rate the panel offers at its current resolution. */
    private fun preferFastestRefresh() {
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay ?: return
        val now = display.mode ?: return
        val best = display.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.refreshRate > now.refreshRate + 1f) window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    private companion object {
        const val KEY_ROOM = "room"
    }
}
