/** What Android's activity and view do for the game: the canvas, the frame clock, fingers, keys, gamepads, pausing. */
package web

import android.graphics.Canvas
import android.view.KeyEvent

internal val window: dynamic = js("globalThis")

private var otherAudio = window.GameHost != undefined && window.GameHost.otherAudio == true
internal fun otherAudioPlaying() = otherAudio

interface WebGame {
    /** The canvas in device pixels, and how far the notch and the home indicator reach into it. */
    fun resize(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int)
    fun frame(canvas: Canvas, nanos: Long)
    fun down(id: Int, x: Float, y: Float)
    fun move(id: Int, x: Float, y: Float)
    fun up(id: Int, x: Float, y: Float)
    fun cancel()
    fun cancel(id: Int)
    fun key(code: Int, pressed: Boolean, repeat: Boolean): Boolean
    /** A gamepad's stick and D-pad, called when either changes. */
    fun axes(x: Float, y: Float, hatX: Float, hatY: Float)
    fun pause()
    fun resume()
}

/** Device pixels per dp, as `displayMetrics.density`. */
val density: Float get() = window.devicePixelRatio.unsafeCast<Double>().toFloat()

fun keepScreenOn(on: Boolean) {
    if (window.GameHost != undefined) window.GameHost.keepScreenOn(on)
}

/** Starts [make]'s game once the fonts named in index.html are there. */
fun play(make: () -> WebGame) {
    window.GamePage = js("({ pause: function() {}, resume: function() {} })")
    window.GamePage.otherAudio = { on: Boolean -> otherAudio = on }
    val fonts = window.document.fonts
    val loading = js("Array").from(fonts).map { face: dynamic -> face.load() }
    window.Promise.all(loading).catch { why: dynamic -> window.console.error("fonts", why) }.then { Page(make()).open() }
}

private class Page(private val game: WebGame) {
    private val element = window.document.getElementById("game")
    private val canvas = Canvas.of(element)
    private val edges = window.document.getElementById("safe")
    private var layout = ""
    private var scale = 1f
    private var paused = false
    private var drawn = false
    private val held = HashSet<Int>()
    private val buttons = BooleanArray(17)
    private val stick = FloatArray(4)

    fun open() {
        fit()
        window.addEventListener("resize") { fit() }
        // The notch's insets can arrive after the page has its size, and no resize event tells of them.
        val seen: dynamic = { fit() }
        js("new ResizeObserver(seen)").observe(edges, js("({ box: 'border-box' })"))
        for (type in arrayOf("pointerdown", "pointermove", "pointerup", "pointercancel")) {
            element.addEventListener(type) { e: dynamic -> pointer(type, e) }
        }
        element.addEventListener("touchstart", { e: dynamic -> e.preventDefault() }, js("({ passive: false })"))
        window.addEventListener("keydown") { e: dynamic -> key(e, true) }
        window.addEventListener("keyup") { e: dynamic -> key(e, false) }
        window.document.addEventListener("visibilitychange") { if (window.document.hidden.unsafeCast<Boolean>()) pause() else resume() }
        // Called by the iOS shell as the app leaves and returns to the front.
        window.GamePage.pause = { pause() }
        window.GamePage.resume = { resume() }
        window.requestAnimationFrame(::frame)
    }

    private fun fit() {
        val ratio = window.devicePixelRatio.unsafeCast<Double>()
        val w = (window.innerWidth.unsafeCast<Double>() * ratio + 0.5).toInt()
        val h = (window.innerHeight.unsafeCast<Double>() * ratio + 0.5).toInt()
        val s = window.getComputedStyle(edges)
        fun inset(side: String) = (window.parseFloat(s[side]).unsafeCast<Double>() * ratio).toInt()
        val l = inset("paddingLeft")
        val t = inset("paddingTop")
        val r = inset("paddingRight")
        val b = inset("paddingBottom")
        val key = "$w,$h,$l,$t,$r,$b"
        if (w <= 0 || h <= 0 || key == layout) return
        layout = key
        scale = ratio.toFloat()
        // Setting the size clears the canvas, so it is only set when it changes.
        if (element.width != w || element.height != h) {
            element.width = w
            element.height = h
        }
        game.resize(w, h, l, t, r, b)
    }

    private fun frame(ms: Double) {
        window.requestAnimationFrame(::frame)
        if (paused) return
        gamepad()
        game.frame(canvas, (ms * 1e6).toLong())
        if (!drawn) {
            drawn = true
            element.setAttribute("aria-label", "Game screen")
        }
    }

    private fun pointer(type: String, e: dynamic) {
        if (e.pointerType == "mouse" && e.button > 0) return
        val id = e.pointerId.unsafeCast<Int>()
        val x = e.clientX.unsafeCast<Float>() * scale
        val y = e.clientY.unsafeCast<Float>() * scale
        when (type) {
            "pointerdown" -> {
                Sound.unlock()
                element.setPointerCapture(id)
                held.add(id)
                game.down(id, x, y)
            }
            "pointermove" -> if (id in held) game.move(id, x, y)
            "pointerup" -> if (held.remove(id)) game.up(id, x, y)
            else -> if (held.remove(id)) game.cancel(id)
        }
    }

    private fun key(e: dynamic, pressed: Boolean) {
        Sound.unlock()
        val code = when (e.code.unsafeCast<String>()) {
            "ArrowUp" -> KeyEvent.KEYCODE_DPAD_UP
            "ArrowDown" -> KeyEvent.KEYCODE_DPAD_DOWN
            "ArrowLeft" -> KeyEvent.KEYCODE_DPAD_LEFT
            "ArrowRight" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "KeyA" -> KeyEvent.KEYCODE_A
            "KeyD" -> KeyEvent.KEYCODE_D
            "KeyP" -> KeyEvent.KEYCODE_P
            "KeyR" -> KeyEvent.KEYCODE_R
            "KeyS" -> KeyEvent.KEYCODE_S
            "KeyW" -> KeyEvent.KEYCODE_W
            "KeyX" -> KeyEvent.KEYCODE_X
            "KeyZ" -> KeyEvent.KEYCODE_Z
            "ShiftLeft" -> KeyEvent.KEYCODE_SHIFT_LEFT
            "ShiftRight" -> KeyEvent.KEYCODE_SHIFT_RIGHT
            "Space" -> KeyEvent.KEYCODE_SPACE
            "Enter" -> KeyEvent.KEYCODE_ENTER
            "NumpadEnter" -> KeyEvent.KEYCODE_NUMPAD_ENTER
            "Escape" -> KeyEvent.KEYCODE_ESCAPE
            else -> return
        }
        if (game.key(code, pressed, e.repeat.unsafeCast<Boolean>())) e.preventDefault()
    }

    private fun gamepad() {
        val pads = window.navigator.getGamepads?.call(window.navigator)
        if (pads == null || pads == undefined) {
            releaseGamepad()
            return
        }
        var pad: dynamic = null
        for (i in 0 until pads.length.unsafeCast<Int>()) {
            val candidate = pads[i]
            if (candidate != null && candidate.mapping == "standard") { pad = candidate; break }
        }
        if (pad == null) {
            releaseGamepad()
            return
        }
        for (i in buttons.indices) {
            val now = pad.buttons[i]?.pressed == true
            if (now == buttons[i]) continue
            buttons[i] = now
            val code = buttonKey(i)
            if (code != 0) game.key(code, now, false)
        }
        fun hat(plus: Int, minus: Int) = (if (buttons[plus]) 1f else 0f) - (if (buttons[minus]) 1f else 0f)
        val now = floatArrayOf(pad.axes[0].unsafeCast<Float>(), pad.axes[1].unsafeCast<Float>(), hat(15, 14), hat(13, 12))
        if (now.contentEquals(stick)) return
        now.copyInto(stick)
        game.axes(now[0], now[1], now[2], now[3])
    }

    private fun buttonKey(i: Int) = when (i) {
        0 -> KeyEvent.KEYCODE_BUTTON_A
        1 -> KeyEvent.KEYCODE_BUTTON_B
        2 -> KeyEvent.KEYCODE_BUTTON_X
        3 -> KeyEvent.KEYCODE_BUTTON_Y
        5 -> KeyEvent.KEYCODE_BUTTON_R1
        8 -> KeyEvent.KEYCODE_BUTTON_SELECT
        9 -> KeyEvent.KEYCODE_BUTTON_START
        else -> 0
    }

    private fun releaseGamepad() {
        if (buttons.none { it } && stick.all { it == 0f }) return
        for (i in buttons.indices) if (buttons[i]) {
            val code = buttonKey(i)
            if (code != 0) game.key(code, false, false)
        }
        buttons.fill(false)
        stick.fill(0f)
        game.axes(0f, 0f, 0f, 0f)
    }

    private fun pause() {
        if (paused) return
        paused = true
        held.clear()
        stick.fill(Float.NaN)
        game.cancel()
        game.pause()
        Sound.suspend()
    }

    private fun resume() {
        if (!paused) return
        paused = false
        Sound.resume()
        game.resume()
    }
}
