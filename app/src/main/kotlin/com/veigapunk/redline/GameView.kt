package com.veigapunk.redline

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.veigapunk.redline.game.Game
import kotlin.math.abs

/** Hosts the game: one Choreographer callback per display refresh, one hardware-accelerated draw. */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val game: Game) : View(context), Choreographer.FrameCallback {
    private var running = false
    private var last = 0L

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        keepScreenOn = false
        contentDescription = context.getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    }

    fun start() {
        if (running) return
        running = true
        last = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(now: Long) {
        if (!running) return
        if (last != 0L) game.update((now - last) / 1e9f)
        last = now
        val awake = game.screen == Game.Screen.PLAY && game.overlay == Game.Overlay.NONE
        if (keepScreenOn != awake) keepScreenOn = awake
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) = game.draw(canvas)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = relayout()

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        relayout()
        return super.onApplyWindowInsets(insets)
    }

    private var lastLayout = ""

    private fun relayout() {
        var l = 0
        var t = 0
        var r = 0
        var b = 0
        if (Build.VERSION.SDK_INT >= 28) rootWindowInsets?.displayCutout?.let {
            l = it.safeInsetLeft
            t = it.safeInsetTop
            r = it.safeInsetRight
            b = it.safeInsetBottom
        }
        val density = resources.displayMetrics.density
        val key = "$width,$height,$l,$t,$r,$b,$density"
        if (width == 0 || height == 0 || key == lastLayout) return
        lastLayout = key
        game.resize(width, height, l, t, r, b, density)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                game.pointerDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) game.pointerMove(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                game.pointerUp(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_CANCEL -> game.pointerCancel()
        }
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_JOYSTICK) && e.action == MotionEvent.ACTION_MOVE) {
            val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val hat = abs(hx) > 0.5f || abs(hy) > 0.5f
            game.axes(if (hat) hx else e.getAxisValue(MotionEvent.AXIS_X), if (hat) hy else e.getAxisValue(MotionEvent.AXIS_Y))
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (e.repeatCount > 0 && game.key(code, true)) return true
        return if (e.repeatCount == 0 && game.key(code, true)) true else super.onKeyDown(code, e)
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean = game.key(code, false) || super.onKeyUp(code, e)
}
