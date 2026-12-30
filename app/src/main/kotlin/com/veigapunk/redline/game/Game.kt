package com.veigapunk.redline.game

import android.graphics.Canvas
import android.view.KeyEvent
import com.veigapunk.redline.core.ClearResult
import com.veigapunk.redline.core.Event
import com.veigapunk.redline.core.Medal
import com.veigapunk.redline.core.Progress
import com.veigapunk.redline.core.Rooms
import com.veigapunk.redline.core.Settings
import com.veigapunk.redline.core.Store
import com.veigapunk.redline.core.TICKS_PER_SECOND
import com.veigapunk.redline.core.World
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The whole app minus the platform: screens, input, room lifecycle and the fixed-step loop.
 * Draws onto any Canvas, so tests can render every state.
 *
 * Menus are laid out in design units on a canvas that is 1080 tall on phones ([width] varies).
 */
class Game(store: Store, private val audio: AudioPort, private val haptics: HapticPort) {
    enum class Screen { TITLE, ROOMS, SETTINGS, HOWTO, PLAY }
    enum class Overlay { NONE, PAUSE, CLEAR }

    val settings = Settings(store)
    val progress = Progress(store, Rooms.count, Rooms.PER_CHAPTER)
    val steering = Steering(settings)
    val ui = Ui()
    private val screens = Screens(this)

    var screen = Screen.TITLE
        private set
    var overlay = Overlay.NONE
        private set

    /** 0 to 1 while an overlay slides in. */
    var overlayIn = 0f
        private set
    var chapterTab = progress.continueRoom() / Rooms.PER_CHAPTER
        private set
    private var settingsFromPause = false

    // Viewport, in design units unless noted.
    var unit = 1f
        private set
    var width = 1920f
        private set
    var height = 1080f
        private set
    var left = 0f
        private set
    var right = 1920f
        private set
    var top = 0f
        private set
    var bottom = 1080f
        private set
    private var minTouchUnits = 48f
    private var ready = false

    val widgets = ArrayList<Widget>()
    var focus = -1
        private set
    private var held: Widget? = null
    private var heldPointer = -1

    var room = progress.continueRoom()
        private set
    var world: World? = null
        private set
    var renderer: RoomRenderer? = null
        private set
    private var sprites: Sprites? = null
    private var roomX = 0f
    private var roomY = 0f
    private var lag = 0f
    private var winHold = 0f
    var lastClear: ClearResult? = null
        private set

    /** Seconds since the screen changed; drives small entrance animations. */
    var clock = 0f
        private set
    val demo = Demo()

    // Wipe between screens: 0..1 covers, 1..2 reveals.
    private var wipe = 2f
    private var wipeHold = 0f
    private var pending: (() -> Unit)? = null
    private var pauseAfterTransition = false
    private var chapterCard = -1
    private var stickX = 0f
    private var stickY = 0f

    init {
        applyVolumes()
        audio.score(chapterTab, 0f)
    }

    // --- viewport -----------------------------------------------------------------------------------

    fun resize(pxW: Int, pxH: Int, insetL: Int, insetT: Int, insetR: Int, insetB: Int, density: Float = 1f) {
        if (pxW <= 0 || pxH <= 0) return
        unit = min(pxH / 1080f, pxW / 1920f)
        minTouchUnits = 48f * (if (density > 0f) density else 1f) / unit
        width = pxW / unit
        height = pxH / unit
        left = insetL / unit
        top = insetT / unit
        right = width - insetR / unit
        bottom = height - insetB / unit
        ready = true
        steering.layout(left, right, bottom)
        demo.resize(this)
        if (screen == Screen.PLAY || settingsFromPause) fitRoom(keepWorld = world?.level?.index == room)
        rebuild()
    }

    private fun fitRoom(keepWorld: Boolean) {
        if (!ready) {
            // Restored before the first layout: the room is built as soon as the size is known.
            world = null
            renderer = null
            return
        }
        val lvl = if (keepWorld) world?.level ?: return else Rooms.load(room)
        val availW = (right - left - 40f) * unit
        val availH = (bottom - top - HUD - 24f) * unit
        val tile = floor(min(min(availW / lvl.w, availH / lvl.h), 98f * unit)).toInt().coerceAtLeast(8)
        val k = tile / 40f
        val sp = sprites?.takeIf { it.k == k } ?: Sprites(k).also { sprites = it }
        val trail = if (keepWorld) renderer?.trail else null
        val r = RoomRenderer(lvl, tile, sp, trail ?: Trail())
        val w = if (keepWorld) world!! else World(lvl).also { world = it }
        r.begin(w, clearTrail = trail == null)
        renderer = r
        roomX = floor((left + right) / 2 * unit - r.widthPx / 2f)
        roomY = floor((top + HUD) * unit + (availH - r.heightPx) / 2f)
    }

    // --- navigation -----------------------------------------------------------------------------------

    /** Runs [action] behind a wipe. Input is ignored until the screen is fully covered. */
    private fun go(card: Int = -1, action: () -> Unit) {
        if (pending != null) return
        pending = action
        chapterCard = card
        wipe = 0f
        wipeHold = if (card >= 0) CARD_SECONDS else 0f
        steering.reset()
    }

    val switching: Boolean get() = pending != null

    private fun show(s: Screen) {
        screen = s
        overlay = Overlay.NONE
        clock = 0f
        focus = -1
        if (s != Screen.PLAY) audio.score(chapterTab, 0f)
        if (s == Screen.TITLE) demo.restart()
        rebuild()
    }

    fun openTitle() = go { show(Screen.TITLE) }
    fun openRooms() = go {
        chapterTab = room / Rooms.PER_CHAPTER
        show(Screen.ROOMS)
    }

    fun openRoom(index: Int) {
        val ch = index / Rooms.PER_CHAPTER
        val intro = index % Rooms.PER_CHAPTER == 0 && !progress.solved(index)
        go(if (intro) ch else -1) { startRoom(index) }
    }

    /** Enters a room at once, without a wipe. */
    fun startRoom(index: Int) {
        room = index
        chapterTab = index / Rooms.PER_CHAPTER
        progress.enter(index)
        fitRoom(keepWorld = false)
        lag = 0f
        winHold = 0f
        steering.reset()
        show(Screen.PLAY)
        audio.score(chapterTab, 1f)
        audio.play(Sfx.START)
        screens.roomChanged()
    }

    fun retry() {
        val lvl = world?.level ?: return
        world = World(lvl).also { renderer?.begin(it) }
        lag = 0f
        winHold = 0f
        steering.reset()
        overlay = Overlay.NONE
        focus = -1
        audio.score(chapterTab, 1f)
        rebuild()
    }

    fun pause() {
        if (screen != Screen.PLAY || overlay != Overlay.NONE || winHold > 0f || pending != null) return
        overlay = Overlay.PAUSE
        overlayIn = 0f
        focus = -1
        steering.reset()
        audio.score(chapterTab, 0.25f)
        rebuild()
    }

    private fun resume() {
        overlay = Overlay.NONE
        focus = -1
        steering.axes(stickX, stickY)
        audio.score(chapterTab, 1f)
        rebuild()
    }

    /** Android Back. Returns false when the app should close. */
    fun back(): Boolean {
        if (pending != null) return true
        when (screen) {
            Screen.TITLE -> return false
            Screen.ROOMS, Screen.HOWTO -> openTitle()
            Screen.SETTINGS -> leaveSettings()
            Screen.PLAY -> when (overlay) {
                Overlay.NONE -> pause()
                Overlay.PAUSE -> resume()
                Overlay.CLEAR -> openRooms()
            }
        }
        return true
    }

    private fun leaveSettings() {
        settings.save()
        if (settingsFromPause) go {
            settingsFromPause = false
            show(Screen.PLAY)
            overlay = Overlay.PAUSE
            overlayIn = 1f
            rebuild()
        } else openTitle()
    }

    /** The app lost the foreground. */
    fun suspend() {
        steering.reset()
        stickX = 0f
        stickY = 0f
        held = null
        if (pending != null) pauseAfterTransition = true
        pause()
        settings.save()
    }

    // --- widgets ----------------------------------------------------------------------------------------

    private fun rebuild() {
        widgets.clear()
        held = null
        if (!ready) return
        screens.build(widgets)
        layoutTouch()
        if (focus >= widgets.size) focus = -1
    }

    /** Sizes touch hit bounds up to [minTouchUnits] without moving or overlapping any drawn control. */
    private fun layoutTouch() {
        val n = widgets.size
        if (n == 0) return
        val xEdges = ArrayList<Pair<Int, Int>>()
        val yEdges = ArrayList<Pair<Int, Int>>()
        for (i in 0 until n) {
            val a = widgets[i]
            for (j in i + 1 until n) {
                val b = widgets[j]
                if (a.r <= b.l) xEdges += i to j
                else if (b.r <= a.l) xEdges += j to i
                else if (a.b <= b.t) yEdges += i to j
                else if (b.b <= a.t) yEdges += j to i
                else if (a.t <= b.t) yEdges += i to j
                else yEdges += j to i
            }
        }
        touchAxis(true, xEdges, left, right)
        // Keep the Settings footer text clear.
        touchAxis(false, yEdges, top, if (screen == Screen.SETTINGS) bottom - 130f else bottom)
    }

    private fun touchAxis(horizontal: Boolean, edges: List<Pair<Int, Int>>, safeLo: Float, safeHi: Float) {
        val n = widgets.size
        val minTouch = minTouchUnits
        val gap = 1f
        val cl = FloatArray(n)
        val ch = FloatArray(n)
        for (i in 0 until n) {
            val w = widgets[i]
            if (horizontal) {
                // A slider thumb at 0% or 100% overhangs the track ends.
                cl[i] = w.l - if (w.kind == Widget.Kind.SLIDER) 22f else 0f
                ch[i] = w.r + if (w.kind == Widget.Kind.SLIDER) 22f else 0f
            } else {
                when (w.kind) {
                    Widget.Kind.TOGGLE, Widget.Kind.BACK -> {
                        cl[i] = w.cy - 28f
                        ch[i] = w.cy + 28f
                    }
                    Widget.Kind.SLIDER -> {
                        cl[i] = w.cy - 45f
                        ch[i] = w.cy + 22f
                    }
                    Widget.Kind.PAUSE -> {
                        cl[i] = w.cy - 21f
                        ch[i] = w.cy + 21f
                    }
                    else -> {
                        cl[i] = w.t
                        ch[i] = w.b
                    }
                }
            }
        }

        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var cur = x
            while (parent[cur] != cur) {
                val next = parent[cur]
                parent[cur] = r
                cur = next
            }
            return r
        }
        for (e in edges) {
            val ru = find(e.first)
            val rv = find(e.second)
            if (ru != rv) parent[ru] = rv
        }
        val groups = HashMap<Int, MutableList<Int>>()
        for (i in 0 until n) groups.getOrPut(find(i)) { ArrayList<Int>() }.add(i)

        val idxOf = IntArray(n) { -1 }
        for (members in groups.values) {
            val sub = members.sortedWith(compareBy<Int>({ if (horizontal) widgets[it].l else widgets[it].t }, { it }))
            val m = sub.size
            for (k in 0 until m) idxOf[sub[k]] = k
            val preds = Array(m) { ArrayList<Int>() }
            val succs = Array(m) { ArrayList<Int>() }
            for (e in edges) {
                val pu = idxOf[e.first]
                if (pu >= 0) {
                    val pv = idxOf[e.second]
                    preds[pv].add(pu)
                    succs[pu].add(pv)
                }
            }
            for (i in sub) idxOf[i] = -1

            val cLo = FloatArray(m) { cl[sub[it]] }
            val cHi = FloatArray(m) { ch[sub[it]] }
            val sLo = FloatArray(m) { min(safeLo, cLo[it]) }
            val sHi = FloatArray(m) { max(safeHi, cHi[it]) }
            val ideal = FloatArray(m) { (cLo[it] + cHi[it]) / 2f }
            val minS = FloatArray(m) { cHi[it] - cLo[it] }
            val maxS = FloatArray(m) { max(minS[it], minTouch) }
            val prio = BooleanArray(m) {
                horizontal || widgets[sub[it]].kind == Widget.Kind.SLIDER || widgets[sub[it]].kind == Widget.Kind.PAUSE
            }
            val stS = FloatArray(m)
            val ltS = FloatArray(m)
            val posS = FloatArray(m)

            fun tryPlace(s: FloatArray): Boolean {
                for (k in 0 until m) {
                    var lo = max(cHi[k] - s[k], sLo[k])
                    for (p in preds[k]) lo = max(lo, stS[p] + s[p] + gap)
                    val hi = min(cLo[k], sHi[k] - s[k])
                    if (lo > hi + 0.001f) return false
                    stS[k] = lo
                }
                for (k in m - 1 downTo 0) {
                    var v = min(cLo[k], sHi[k] - s[k])
                    for (u in succs[k]) v = min(v, ltS[u] - s[k] - gap)
                    ltS[k] = v
                }
                for (k in 0 until m) {
                    var lb = sLo[k]
                    for (p in preds[k]) lb = max(lb, posS[p] + s[p] + gap)
                    val latest = ltS[k]
                    if (lb > latest + 0.001f) return false
                    posS[k] = min(max(ideal[k] - s[k] / 2f, lb), latest)
                }
                return true
            }

            fun sizedInto(tp: Float, tn: Float, out: FloatArray) {
                for (k in 0 until m) {
                    val f = if (prio[k]) tp else tn
                    out[k] = minS[k] + (maxS[k] - minS[k]) * f
                }
            }

            val startS = minS.copyOf()
            if (!tryPlace(startS)) continue
            val chosenS = FloatArray(m)
            val chosenSt = FloatArray(m)
            for (k in 0 until m) {
                chosenS[k] = startS[k]
                chosenSt[k] = posS[k]
            }

            // Fit priority controls to the full touch target first, then grow the rest around them.
            val sizedS = FloatArray(m)
            var loT = 0f
            var hiT = 1f
            for (it in 0 until 20) {
                val mid = (loT + hiT) / 2f
                sizedInto(mid, 0f, sizedS)
                if (tryPlace(sizedS)) loT = mid else hiT = mid
            }
            val tp = loT
            loT = 0f
            hiT = 1f
            for (it in 0 until 20) {
                val mid = (loT + hiT) / 2f
                sizedInto(tp, mid, sizedS)
                if (tryPlace(sizedS)) loT = mid else hiT = mid
            }
            val candS = FloatArray(m)
            sizedInto(tp, loT, candS)
            val order = ArrayList<Int>()
            for (k in 0 until m) if (!prio[k]) order.add(k)
            for (k in 0 until m) if (prio[k]) order.add(k)
            val trialS = FloatArray(m)
            for (k in order) {
                val base = candS[k]
                val cap = maxS[k]
                if (cap - base > 0.01f) {
                    var a = 0f
                    var b = 1f
                    for (it in 0 until 14) {
                        val mid = (a + b) / 2f
                        for (j in 0 until m) trialS[j] = candS[j]
                        trialS[k] = base + (cap - base) * mid
                        if (tryPlace(trialS)) a = mid else b = mid
                    }
                    candS[k] = base + (cap - base) * a
                }
            }
            if (tryPlace(candS)) {
                for (k in 0 until m) {
                    chosenS[k] = candS[k]
                    chosenSt[k] = posS[k]
                }
            }
            for (k in 0 until m) {
                val w = widgets[sub[k]]
                if (horizontal) {
                    w.touchL = chosenSt[k]
                    w.touchR = chosenSt[k] + chosenS[k]
                } else {
                    w.touchT = chosenSt[k]
                    w.touchB = chosenSt[k] + chosenS[k]
                }
            }
        }
    }

    private fun applyVolumes() = audio.volumes(
        if (settings.sfx) settings.sfxVolume / 100f else 0f,
        if (settings.music) settings.musicVolume / 100f else 0f,
    )

    private fun activate(w: Widget) {
        if (!w.enabled) {
            audio.play(Sfx.GATE_LOCKED)
            return
        }
        audio.play(Sfx.TAP)
        if (settings.haptics) haptics.tick()
        when (w.id) {
            Id.PLAY -> openRoom(progress.continueRoom())
            Id.ROOMS -> {
                if (screen == Screen.PLAY) openRooms() else go { show(Screen.ROOMS) }
            }
            Id.SETTINGS -> {
                settingsFromPause = screen == Screen.PLAY
                go { show(Screen.SETTINGS) }
            }
            Id.HOWTO -> go { show(Screen.HOWTO) }
            Id.BACK -> back()
            Id.PAUSE -> pause()
            Id.RESUME -> resume()
            Id.RETRY -> retry()
            Id.NEXT -> next()
            Id.SFX -> settings.sfx = !settings.sfx
            Id.MUSIC -> settings.music = !settings.music
            Id.HAPTICS -> settings.haptics = !settings.haptics
            Id.GHOST -> settings.ghost = !settings.ghost
            Id.CALM -> settings.calm = !settings.calm
            Id.STICK -> settings.dpad = false
            Id.DPAD -> settings.dpad = true
            Id.SIDE_LEFT -> settings.padOnRight = false
            Id.SIDE_RIGHT -> settings.padOnRight = true
            in Id.TAB until Id.TAB + Rooms.chapters.size -> {
                chapterTab = w.id - Id.TAB
                rebuild()
            }
            in Id.CARD until Id.CARD + Rooms.count -> openRoom(w.id - Id.CARD)
        }
        if (w.id in Id.SFX..Id.SIDE_RIGHT) {
            settings.save()
            applyVolumes()
            steering.layout(left, right, bottom)
            val f = focus
            rebuild()
            focus = f
        }
    }

    private fun next() {
        val target = nextRoom()
        if (target < 0) openRooms() else openRoom(target)
    }

    /** The room after this one, or the first unsolved one at the end; -1 when everything is solved. */
    fun nextRoom(): Int {
        if (room + 1 < Rooms.count && progress.unlocked(room + 1)) return room + 1
        for (i in 0 until Rooms.count) if (!progress.solved(i)) return i
        return -1
    }

    private fun drag(w: Widget, x: Float) {
        val v = ((x - w.l) / (w.r - w.l)).coerceIn(0f, 1f)
        w.value = v
        val pct = Math.round(v * 20) * 5
        if (w.id == Id.SFX_VOL) settings.sfxVolume = pct else settings.musicVolume = pct
        applyVolumes()
    }

    // --- pointer input, in pixels ---------------------------------------------------------------------------

    fun pointerDown(id: Int, px: Float, py: Float) {
        if (pending != null) {
            // A tap skips the chapter card.
            if (wipe >= 1f) wipeHold = min(wipeHold, 0f)
            return
        }
        val x = px / unit
        val y = py / unit
        focus = -1
        if (held == null) {
            var hit: Widget? = null
            for (i in widgets.indices) if (widgets[i].hit(x, y, 0f)) hit = widgets[i]
            if (hit != null) {
                held = hit
                heldPointer = id
                if (hit.kind == Widget.Kind.SLIDER && hit.enabled) drag(hit, x)
                return
            }
        }
        if (screen == Screen.PLAY && overlay == Overlay.NONE) steering.down(id, x, y)
    }

    fun pointerMove(id: Int, px: Float, py: Float) {
        val x = px / unit
        val y = py / unit
        val h = held
        if (h != null && id == heldPointer) {
            if (h.kind == Widget.Kind.SLIDER) {
                if (h.enabled) drag(h, x)
            } else if (!h.hit(x, y, 40f)) held = null
            return
        }
        steering.move(id, x, y)
    }

    fun pointerUp(id: Int, px: Float, py: Float) {
        val h = held
        if (h != null && id == heldPointer) {
            held = null
            if (h.kind == Widget.Kind.SLIDER) {
                settings.save()
                if (h.id == Id.SFX_VOL) audio.play(Sfx.CELL)
            } else if (pending == null && h.hit(px / unit, py / unit, 40f)) activate(h)
            return
        }
        steering.up(id)
    }

    fun pointerCancel() {
        held = null
        steering.reset()
    }

    fun cancelPointer(id: Int) {
        if (held != null && id == heldPointer) held = null else steering.up(id)
    }

    // --- keyboard and gamepad ----------------------------------------------------------------------------------

    private var axisArmed = true

    fun axes(x: Float, y: Float) {
        stickX = x
        stickY = y
        if (playing()) {
            steering.axes(x, y)
            return
        }
        val big = max(abs(x), abs(y))
        if (big < 0.3f) axisArmed = true
        if (big > 0.6f && axisArmed) {
            axisArmed = false
            if (abs(x) > abs(y)) moveFocus(if (x > 0) 1 else -1, 0) else moveFocus(0, if (y > 0) 1 else -1)
        }
    }

    private fun playing() = screen == Screen.PLAY && overlay == Overlay.NONE && pending == null

    /** Returns true when the key was used. */
    fun key(code: Int, down: Boolean): Boolean {
        if (playing()) {
            if (steering.key(code, down)) return true
            if (!down) return false
            when (code) {
                KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_BUTTON_Y -> retry()
                KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT -> pause()
                else -> return false
            }
            return true
        }
        if (!down) return steering.key(code, false)
        if (pending != null) {
            if (wipe >= 1f) wipeHold = min(wipeHold, 0f)
            return code in CONFIRM
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> moveFocus(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> moveFocus(1, 0)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> moveFocus(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> moveFocus(0, 1)
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> return back()
            KeyEvent.KEYCODE_R -> if (screen == Screen.PLAY) retry() else return false
            KeyEvent.KEYCODE_BUTTON_START -> if (overlay == Overlay.PAUSE) resume() else confirm()
            in CONFIRM -> confirm()
            else -> return false
        }
        return true
    }

    private fun confirm() {
        val w = widgets.getOrNull(focus) ?: widgets.firstOrNull { it.kind == Widget.Kind.PRIMARY } ?: return
        if (w.kind != Widget.Kind.SLIDER) activate(w)
    }

    private fun moveFocus(dx: Int, dy: Int) {
        if (widgets.isEmpty()) return
        val from = widgets.getOrNull(focus)
        if (from == null) {
            focus = widgets.indexOfFirst { it.kind == Widget.Kind.PRIMARY }.coerceAtLeast(0)
            return
        }
        if (from.kind == Widget.Kind.SLIDER && dx != 0) {
            if (from.enabled) drag(from, from.l + (from.r - from.l) * (from.value + dx * 0.1f))
            settings.save()
            return
        }
        var best = -1
        var bestScore = Float.MAX_VALUE
        for (i in widgets.indices) {
            if (i == focus) continue
            val w = widgets[i]
            val ax = (w.cx - from.cx) * dx + (w.cy - from.cy) * dy
            // Distance from edge to edge across the direction of travel, so wide widgets stay reachable.
            val off = if (dx != 0) max(0f, abs(w.cy - from.cy) - (w.b - w.t + from.b - from.t) / 4)
            else max(0f, abs(w.cx - from.cx) - (w.r - w.l + from.r - from.l) / 4)
            if (ax < 10f) continue
            val score = ax + off * 3f
            if (score < bestScore) {
                bestScore = score
                best = i
            }
        }
        if (best >= 0) focus = best
    }

    // --- frame loop -----------------------------------------------------------------------------------------------

    fun update(rawDt: Float) {
        val dt = rawDt.coerceIn(0f, 0.1f)
        clock += dt
        if (pending != null || wipe < 2f) advanceWipe(dt)
        for (i in widgets.indices) {
            val w = widgets[i]
            val to = if (w === held) 1f else 0f
            w.press += (to - w.press) * min(1f, dt * 22f)
        }
        steering.update(dt)
        if (overlay != Overlay.NONE) overlayIn = min(1f, overlayIn + dt * 4.5f)
        if (screen == Screen.TITLE) demo.update(dt)
        val w = world
        val r = renderer
        if (screen == Screen.PLAY && w != null && r != null) {
            if (overlay != Overlay.PAUSE) {
                // Hold the machines while the wipe still hides the room.
                if (pending == null) simulate(w, r, dt)
                r.update(dt, w)
            }
            screens.updateHud(dt, w)
        }
    }

    private fun simulate(w: World, r: RoomRenderer, dt: Float) {
        lag += dt * TICKS_PER_SECOND
        while (lag >= 1f && w.state != World.State.WON) {
            lag -= 1f
            stepOnce(w, r)
        }
        if (w.state == World.State.WON) lag = 1f
        if (winHold > 0f) {
            winHold -= dt
            if (winHold <= 0f) {
                overlay = Overlay.CLEAR
                overlayIn = 0f
                focus = -1
                rebuild()
            }
        }
    }

    private fun stepOnce(w: World, r: RoomRenderer) {
        w.step(steering.x.toDouble(), steering.y.toDouble())
        r.afterStep(w, settings.calm)
        for (i in 0 until w.eventCount) react(w, w.eventKind(i), w.eventArg(i))
    }

    private fun react(w: World, kind: Int, arg: Int) {
        val feel = settings.haptics
        when (kind) {
            Event.CELL -> {
                audio.play(Sfx.CELL, arg)
                if (feel) haptics.tick()
            }
            Event.KEY -> {
                audio.play(Sfx.KEY)
                if (feel) haptics.tick()
            }
            Event.DOOR -> audio.play(Sfx.DOOR)
            Event.TELEPORT -> {
                audio.play(Sfx.TELEPORT)
                if (feel) haptics.tick()
            }
            Event.RELAY -> {
                audio.play(Sfx.RELAY)
                if (feel) haptics.bump()
            }
            Event.GATE_OPEN -> audio.play(Sfx.GATE_OPEN)
            Event.GATE_LOCKED -> {
                audio.play(Sfx.GATE_LOCKED)
                screens.nudgeCells()
            }
            Event.DEATH -> {
                audio.play(Sfx.DEATH)
                if (feel) haptics.thud()
                progress.addDeath()
            }
            Event.WIN -> {
                audio.play(Sfx.CLEAR)
                if (feel) haptics.bump()
                lastClear = progress.clear(room, w.timerMs, w.deaths)
                screens.clearChanged()
                steering.reset()
                winHold = 0.75f
            }
        }
    }

    private fun advanceWipe(dt: Float) {
        if (wipe < 1f) {
            wipe = min(1f, wipe + dt / 0.17f)
        } else if (wipeHold > 0f) {
            wipeHold -= dt
        } else if (pending != null) {
            val act = pending
            pending = null
            chapterCard = -1
            wipe = 1.001f
            act?.invoke()
            if (pauseAfterTransition) {
                pauseAfterTransition = false
                pause()
            }
        } else {
            wipe = min(2f, wipe + dt / 0.22f)
        }
    }

    // --- drawing ----------------------------------------------------------------------------------------------------

    fun draw(c: Canvas) {
        c.drawColor(Theme.INK)
        if (!ready) return
        if (screen == Screen.PLAY) {
            val w = world
            val r = renderer
            if (w != null && r != null) r.draw(c, roomX, roomY, w, lag.coerceIn(0f, 1f), settings.ghost)
        }
        c.save()
        c.scale(unit, unit)
        screens.draw(c)
        if (pending != null || wipe < 2f) screens.drawWipe(c, wipe, if (wipe >= 1f && wipeHold > 0f) chapterCard else -1)
        c.restore()
    }

    val medalTally: IntArray
        get() = intArrayOf(progress.count(Medal.GOLD), progress.count(Medal.SILVER), progress.count(Medal.BRONZE))

    companion object {
        /** Height of the strip above the room, in design units. */
        const val HUD = 92f
        private const val CARD_SECONDS = 1.5f
        private val CONFIRM = intArrayOf(
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A,
        )
    }
}

object Id {
    const val PLAY = 1
    const val ROOMS = 2
    const val SETTINGS = 3
    const val HOWTO = 4
    const val BACK = 5
    const val PAUSE = 6
    const val RESUME = 7
    const val RETRY = 8
    const val NEXT = 9
    const val SFX_VOL = 18
    const val MUSIC_VOL = 19
    const val SFX = 20
    const val MUSIC = 21
    const val HAPTICS = 22
    const val GHOST = 23
    const val CALM = 24
    const val STICK = 25
    const val DPAD = 26
    const val SIDE_LEFT = 27
    const val SIDE_RIGHT = 28
    const val TAB = 40
    const val CARD = 100
}
