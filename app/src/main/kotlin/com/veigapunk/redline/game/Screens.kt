package com.veigapunk.redline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.veigapunk.redline.core.Medal
import com.veigapunk.redline.core.Rooms
import com.veigapunk.redline.core.World
import com.veigapunk.redline.core.formatTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Layout and drawing for every screen, in design units. */
class Screens(private val g: Game) {
    private val ui get() = g.ui
    private val W get() = g.width
    private val H get() = g.height
    private val rect = RectF()

    /** Side margin that clears cutouts. */
    private val ml get() = g.left + 84f
    private val mr get() = g.right - 84f

    // --- widgets -------------------------------------------------------------------------------------------

    fun build(out: MutableList<Widget>) {
        when (g.screen) {
            Game.Screen.TITLE -> buildTitle(out)
            Game.Screen.ROOMS -> buildRooms(out)
            Game.Screen.SETTINGS -> buildSettings(out)
            Game.Screen.HOWTO -> back(out)
            Game.Screen.PLAY -> when (g.overlay) {
                Game.Overlay.NONE -> out += Widget(Id.PAUSE, Widget.Kind.PAUSE, g.right - 124f, g.top + 2f, g.right - 28f, g.top + 90f, "Pause")
                Game.Overlay.PAUSE -> buildPause(out)
                Game.Overlay.CLEAR -> buildClear(out)
            }
        }
    }

    private fun back(out: MutableList<Widget>) {
        out += Widget(Id.BACK, Widget.Kind.BACK, ml - 40f, g.top + 44f, ml + 60f, g.top + 144f, "Back")
    }

    private fun buildTitle(out: MutableList<Widget>) {
        val y = H - 270f + min(0f, g.bottom - H)
        var x = ml
        fun add(id: Int, kind: Widget.Kind, w: Float, label: String) {
            out += Widget(id, kind, x, y, x + w, y + 132f, label)
            x += w + 26f
        }
        val cont = g.progress.hasPlayed
        val r = g.progress.continueRoom()
        add(Id.PLAY, Widget.Kind.PRIMARY, 430f, if (cont) "CONTINUE  ${tag(r)}" else "PLAY")
        add(Id.ROOMS, Widget.Kind.SECONDARY, 250f, "ROOMS")
        add(Id.HOWTO, Widget.Kind.SECONDARY, 340f, "HOW TO PLAY")
        add(Id.SETTINGS, Widget.Kind.SECONDARY, 290f, "SETTINGS")
        tally = g.medalTally
        solved = "${g.progress.solvedCount()} / ${Rooms.count} ROOMS"
    }

    private var tally = IntArray(3)
    private var solved = ""

    private fun buildRooms(out: MutableList<Widget>) {
        back(out)
        tally = g.medalTally
        solved = "${g.progress.solvedCount()} / ${Rooms.count}"
        val top = g.top + 176f
        val gap = 14f
        val rowH = (g.bottom - 48f - top - gap * 5) / 6
        for (i in Rooms.chapters.indices) {
            val y = top + i * (rowH + gap)
            out += Widget(Id.TAB + i, Widget.Kind.TAB, ml, y, ml + TAB_W, y + rowH, Rooms.chapters[i].name.uppercase()).also { it.on = i == g.chapterTab }
        }
        val gx = ml + TAB_W + 36f
        val cw = (mr - gx - 4 * 20f) / 5
        val ch = (g.bottom - 48f - top - 20f) / 2
        for (i in 0 until Rooms.PER_CHAPTER) {
            val room = g.chapterTab * Rooms.PER_CHAPTER + i
            val x = gx + (i % 5) * (cw + 20f)
            val y = top + (i / 5) * (ch + 20f)
            out += Widget(Id.CARD + room, Widget.Kind.CARD, x, y, x + cw, y + ch, Rooms.name(room).uppercase(), g.progress.unlocked(room))
        }
        thumbs(cw - 40f, ch * 0.42f)
    }

    private var thumbKey = ""
    private val thumb = arrayOfNulls<Bitmap>(Rooms.PER_CHAPTER)

    private fun thumbs(w: Float, h: Float) {
        val range = g.progress.chapterRange(g.chapterTab)
        val key = "${g.chapterTab}/${(w * g.unit).toInt()}x${(h * g.unit).toInt()}/" + range.joinToString("") { if (g.progress.unlocked(it)) "1" else "0" }
        if (key == thumbKey) return
        thumbKey = key
        for (i in thumb.indices) {
            val room = range.first + i
            thumb[i] = RoomRenderer.thumbnail(Rooms.load(room), (w * g.unit).toInt(), (h * g.unit).toInt(), !g.progress.unlocked(room))
        }
    }

    private fun buildSettings(out: MutableList<Widget>) {
        back(out)
        val s = g.settings
        val cw = (mr - ml - 120f) / 2
        val x1 = ml
        val x2 = ml + cw + 120f
        val y0 = g.top + 262f
        fun toggle(id: Int, x: Float, y: Float, label: String, on: Boolean) {
            out += Widget(id, Widget.Kind.TOGGLE, x, y - 48f, x + cw, y + 48f, label).also { it.on = on }
        }

        fun slider(id: Int, x: Float, y: Float, v: Int, enabled: Boolean, label: String) {
            out += Widget(id, Widget.Kind.SLIDER, x + 6f, y - 40f, x + cw - 6f, y + 40f, label, enabled).also { it.value = v / 100f }
        }
        toggle(Id.SFX, x1, y0, "SOUND EFFECTS", s.sfx)
        slider(Id.SFX_VOL, x1, y0 + 92f, s.sfxVolume, s.sfx, "SFX VOLUME")
        toggle(Id.MUSIC, x1, y0 + 224f, "MUSIC", s.music)
        slider(Id.MUSIC_VOL, x1, y0 + 316f, s.musicVolume, s.music, "MUSIC VOLUME")
        toggle(Id.HAPTICS, x1, y0 + 448f, "VIBRATION", s.haptics)

        fun segment(id: Int, x: Float, y: Float, w: Float, label: String, on: Boolean) {
            out += Widget(id, Widget.Kind.SEGMENT, x, y, x + w, y + 104f, label).also { it.on = on }
        }
        val half = (cw - 20f) / 2
        segment(Id.STICK, x2, y0 + 20f, half, "FLOATING STICK", !s.dpad)
        segment(Id.DPAD, x2 + half + 20f, y0 + 20f, half, "D-PAD", s.dpad)
        segment(Id.SIDE_LEFT, x2, y0 + 196f, half, "LEFT", !s.padOnRight)
        segment(Id.SIDE_RIGHT, x2 + half + 20f, y0 + 196f, half, "RIGHT", s.padOnRight)
        toggle(Id.GHOST, x2, y0 + 372f, "SHOW LAST ATTEMPT", s.ghost)
        toggle(Id.CALM, x2, y0 + 478f, "REDUCE SHAKE AND FLASHES", s.calm)
    }

    private fun buildPause(out: MutableList<Widget>) {
        val w = 520f
        val x = W / 2 - w / 2
        val y = H / 2 - 170f
        val step = 134f
        out += Widget(Id.RESUME, Widget.Kind.PRIMARY, x, y, x + w, y + 114f, "RESUME")
        out += Widget(Id.RETRY, Widget.Kind.SECONDARY, x, y + step, x + w, y + step + 114f, "RESTART ROOM")
        out += Widget(Id.ROOMS, Widget.Kind.SECONDARY, x, y + step * 2, x + w, y + step * 2 + 114f, "ROOMS")
        out += Widget(Id.SETTINGS, Widget.Kind.SECONDARY, x, y + step * 3, x + w, y + step * 3 + 114f, "SETTINGS")
    }

    private fun nextLabel(more: Boolean): String {
        val r = g.lastClear
        return when {
            !more -> "ALL ROOMS"
            r != null && r.chapterComplete && g.nextRoom() == r.room + 1 -> "NEXT CHAPTER"
            else -> "NEXT ROOM"
        }
    }

    private fun buildClear(out: MutableList<Widget>) {
        val y = H / 2 + 214f
        val total = 1240f
        var x = W / 2 - total / 2
        val more = g.nextRoom() >= 0
        out += Widget(Id.NEXT, Widget.Kind.PRIMARY, x, y, x + 520f, y + 124f, nextLabel(more))
        x += 540f
        out += Widget(Id.RETRY, Widget.Kind.SECONDARY, x, y, x + 340f, y + 124f, "PLAY AGAIN")
        x += 360f
        out += Widget(Id.ROOMS, Widget.Kind.SECONDARY, x, y, x + 340f, y + 124f, "ROOMS")
    }

    // --- dispatch -----------------------------------------------------------------------------------------------

    fun draw(c: Canvas) {
        when (g.screen) {
            Game.Screen.TITLE -> title(c)
            Game.Screen.ROOMS -> rooms(c)
            Game.Screen.SETTINGS -> settings(c)
            Game.Screen.HOWTO -> howTo(c)
            Game.Screen.PLAY -> {
                hud(c)
                when (g.overlay) {
                    Game.Overlay.PAUSE -> pause(c)
                    Game.Overlay.CLEAR -> clear(c)
                    Game.Overlay.NONE -> Unit
                }
            }
        }
        for (i in g.widgets.indices) ui.button(c, g.widgets[i], i == g.focus && g.widgets[i].kind != Widget.Kind.CARD && g.widgets[i].kind != Widget.Kind.TAB)
    }

    private fun tag(room: Int) = "${room / Rooms.PER_CHAPTER + 1}-${room % Rooms.PER_CHAPTER + 1}"

    /** Quiet deck grid behind the menus. */
    private fun deck(c: Canvas) {
        val l = ui.line
        l.strokeWidth = 1.5f
        l.color = 0x0AFFFFFF
        var x = 0f
        while (x < W) {
            c.drawLine(x, 0f, x, H, l)
            x += 120f
        }
        var y = 0f
        while (y < H) {
            c.drawLine(0f, y, W, y, l)
            y += 120f
        }
    }

    private fun header(c: Canvas, text: String) {
        ui.text(c, ui.display, text, ml + 84f, g.top + 118f, 76f, Theme.TEXT)
    }

    // --- title --------------------------------------------------------------------------------------------------

    private var markUnit = 0f
    private var mark = Path()
    private val markPaint = Theme.stroke(Theme.WHITE, 1f).apply { strokeCap = Paint.Cap.SQUARE; strokeJoin = Paint.Join.MITER }
    private val redGlow = Theme.stroke(Theme.RED, 1f)
    private val redCore = Theme.stroke(Theme.RED, 1f)

    private fun title(c: Canvas) {
        deck(c)
        val demoL = g.demo.left
        val u = min(38f, (demoL - ml - 90f) / (Wordmark.WIDTH + 1.2f))
        if (u != markUnit) {
            markUnit = u
            mark = Wordmark.build(u)
        }
        val lineY = Demo.LINE_Y
        val x0 = ml + u * 0.6f
        val y0 = lineY - 3f * u
        val end = x0 + Wordmark.WIDTH * u
        c.save()
        c.translate(x0, y0)
        markPaint.strokeWidth = u * 1.16f
        markPaint.color = 0xFF000000.toInt()
        c.save()
        c.translate(0f, 7f)
        c.clipRect(-u, -0.58f * u, 40f * u, 6.58f * u)
        c.drawPath(mark, markPaint)
        c.restore()
        markPaint.color = Theme.WHITE
        // Flat tops and feet, also on the diagonals.
        c.clipRect(-u, -0.58f * u, 40f * u, 6.58f * u)
        c.drawPath(mark, markPaint)
        c.restore()

        // The redline runs in from the edge, cuts the word and carries on into the room.
        val f = min(1f, g.clock / 0.9f)
        val ease = 1f - (1f - f) * (1f - f)
        val tip = demoL + 30f
        val x = tip * ease
        redCore.color = Theme.INK
        redCore.strokeWidth = u * 0.92f
        redCore.strokeCap = Paint.Cap.BUTT
        c.drawLine(x0 - u, lineY, min(x, end + u), lineY, redCore)
        redGlow.color = Theme.alpha(Theme.RED, 0.16f)
        redGlow.strokeWidth = u * 1.1f
        c.drawLine(-40f, lineY, x, lineY, redGlow)
        redGlow.strokeWidth = u * 0.62f
        c.drawLine(-40f, lineY, x, lineY, redGlow)
        redCore.color = Theme.RED
        redCore.strokeWidth = u * 0.3f
        c.drawLine(-40f, lineY, x, lineY, redCore)

        // LABYRINTH spaced to the width of the word above it.
        val word = "LABYRINTH"
        val p = ui.label
        p.textSize = u * 1.75f
        val sp = p.letterSpacing
        p.letterSpacing = 0f
        val from = x0 - u * 0.5f
        val to = end + u * 0.55f
        val base = y0 + 6f * u + u * 3.1f
        for (i in word.indices) {
            val w = p.measureText(word, i, i + 1)
            val cx = from + (to - from - w) * i / (word.length - 1)
            p.color = Theme.TEXT
            p.textAlign = Paint.Align.LEFT
            c.drawText(word, i, i + 1, cx, base, p)
        }
        p.letterSpacing = sp
        ui.text(c, ui.body, "Read the pattern. Take the opening.", from, base + 86f, 40f, Theme.MUTED)

        c.save()
        c.scale(1 / g.unit, 1 / g.unit)
        g.demo.draw(c)
        c.restore()

        val y = H - 270f + min(0f, g.bottom - H)
        tallyRow(c, mr, y + 198f, ml)
    }

    /** Solved count and medals, right-aligned. Medals never cross [left]; the count is left out first when it would cross [solvedLeft]. Returns the left edge used. */
    private fun tallyRow(c: Canvas, right: Float, baseline: Float, left: Float = 0f, solvedLeft: Float = left): Float {
        val d = ui.display
        var groupsW = 0f
        for (i in 2 downTo 0) groupsW += measure(d, NUM[tally[i]], 40f) + 34f + 56f
        val groupsLeft = right - groupsW
        if (groupsLeft < left) return right

        val solvedW = measure(ui.label, solved, 30f)
        val showSolved = groupsLeft - solvedW >= maxOf(left, solvedLeft)
        var x = right
        for (i in 2 downTo 0) {
            val s = NUM[tally[i]]
            ui.text(c, d, s, x, baseline, 40f, Theme.TEXT, Paint.Align.RIGHT)
            x -= d.measureText(s) + 34f
            ui.medal(c, MEDALS[i], x, baseline - 14f, 24f)
            x -= 56f
        }
        if (showSolved) {
            ui.text(c, ui.label, solved, x, baseline - 1f, 30f, Theme.MUTED, Paint.Align.RIGHT)
            return x - solvedW
        }
        return groupsLeft
    }

    private fun measure(p: Paint, s: String, size: Float): Float {
        val old = p.textSize
        p.textSize = size
        val w = p.measureText(s)
        p.textSize = old
        return w
    }

    // --- room list ----------------------------------------------------------------------------------------------

    private val copy = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun rooms(c: Canvas) {
        deck(c)
        header(c, "ROOMS")
        val line = Rooms.chapters[g.chapterTab].line
        val tagX = ml + TAB_W + 36f
        val tagGuard = minOf(measure(ui.body, line, 34f), 360f) + 24f
        val tallyLeft = tallyRow(c, mr, g.top + 108f, tagX, tagX + tagGuard)
        val tagMaxW = tallyLeft - 24f - tagX
        if (tagMaxW > 0f) ui.fit(c, ui.body, line, tagX, g.top + 116f, 34f, tagMaxW, Theme.MUTED)
        for (i in g.widgets.indices) {
            val w = g.widgets[i]
            if (w.kind == Widget.Kind.TAB) tab(c, w, i == g.focus)
            if (w.kind == Widget.Kind.CARD) card(c, w, w.id - Id.CARD, i == g.focus)
        }
    }

    private fun tab(c: Canvas, w: Widget, focused: Boolean) {
        val i = w.id - Id.TAB
        ui.box(c, w.l, w.t, w.r, w.b, 12f, if (w.on) Theme.PANEL_HIGH else Theme.mix(Theme.INK_SOFT, Theme.PANEL, w.press))
        if (w.on) ui.box(c, w.l, w.t + 18f, w.l + 7f, w.b - 18f, 3f, Theme.RED)
        ui.text(c, ui.display, NUM[i + 1], w.l + 34f, w.cy + 21f, 60f, if (w.on) Theme.RED else Theme.FAINT)
        ui.fit(c, ui.label, w.label, w.l + 92f, w.cy - 4f, 32f, w.r - w.l - 112f, if (w.on) Theme.WHITE else Theme.TEXT)
        // One tick per room, coloured by medal.
        val range = g.progress.chapterRange(i)
        val step = (w.r - w.l - 116f) / Rooms.PER_CHAPTER
        for (r in range) {
            val x = w.l + 92f + (r - range.first) * step
            ui.box(c, x, w.cy + 20f, x + step - 7f, w.cy + 28f, 3f, medalColor(g.progress.medal(r)))
        }
        if (focused) ui.focus(c, w)
    }

    private fun card(c: Canvas, w: Widget, room: Int, focused: Boolean) {
        val p = g.progress
        val open = w.enabled
        val m = p.medal(room)
        val s = 1f - 0.03f * w.press
        c.save()
        c.scale(s, s, w.cx, w.cy)
        ui.box(c, w.l, w.t, w.r, w.b, 14f, if (open) Theme.PANEL else Theme.INK_SOFT)
        val next = open && room == p.continueRoom()
        ui.frame(c, w.l, w.t, w.r, w.b, 14f, if (next) Theme.RED else if (open) Theme.LINE else 0xFF1A202A.toInt(), if (next) 3.5f else 2.5f)
        ui.text(c, ui.display, NUM[room % Rooms.PER_CHAPTER + 1], w.l + 22f, w.t + 62f, 52f, if (open) Theme.TEXT else Theme.FAINT)
        if (open) ui.medal(c, m, w.r - 44f, w.t + 46f, 25f) else ui.lock(c, w.r - 42f, w.t + 50f, 24f, Theme.FAINT)
        thumb[room % Rooms.PER_CHAPTER]?.let { b ->
            val bw = b.width / g.unit
            val bh = b.height / g.unit
            val ty = w.t + 84f
            rect.set(w.cx - bw / 2, ty, w.cx + bw / 2, ty + bh)
            c.drawBitmap(b, null, rect, copy)
        }
        ui.fit(c, ui.label, w.label, w.l + 22f, w.b - 62f, 27f, w.r - w.l - 40f, if (open) Theme.TEXT else Theme.FAINT)
        val sub = if (p.solved(room)) best(room) else if (open) "NOT CLEARED" else "LOCKED"
        ui.text(c, ui.label, sub, w.l + 22f, w.b - 24f, 24f, if (p.solved(room)) medalColor(m) else Theme.FAINT)
        if (focused) ui.focus(c, w)
        c.restore()
    }

    private val bestText = arrayOfNulls<String>(Rooms.count)
    private val bestMs = IntArray(Rooms.count)

    private fun best(room: Int): String {
        val ms = g.progress.bestMs(room)
        val cached = bestText[room]
        if (cached != null && bestMs[room] == ms) return cached
        bestMs[room] = ms
        return formatTime(ms).also { bestText[room] = it }
    }

    private fun medalColor(m: Medal) = when (m) {
        Medal.GOLD -> Theme.GOLD
        Medal.SILVER -> Theme.SILVER
        Medal.BRONZE -> Theme.BRONZE
        Medal.NONE -> Theme.LINE
    }

    // --- settings -------------------------------------------------------------------------------------------------

    private fun settings(c: Canvas) {
        deck(c)
        header(c, "SETTINGS")
        val cw = (mr - ml - 120f) / 2
        val x2 = ml + cw + 120f
        val y0 = g.top + 262f
        ui.text(c, ui.label, "STEERING", x2, y0 - 8f, 28f, Theme.MUTED)
        ui.text(c, ui.label, if (g.settings.dpad) "D-PAD SIDE" else "D-PAD SIDE (STICK WORKS ANYWHERE)", x2, y0 + 172f, 28f, Theme.MUTED)
        ui.text(c, ui.body, "Keyboard and game controllers work too: arrows or left stick to move, R to restart.", ml, g.bottom - 92f, 30f, Theme.MUTED)
        ui.text(c, ui.body, "Version 1.0.1. Plays offline. No ads, no tracking.", ml, g.bottom - 46f, 30f, Theme.MUTED)
    }

    // --- how to play ------------------------------------------------------------------------------------------------

    private var artK = 0f
    private var art: Sprites? = null

    private fun howTo(c: Canvas) {
        deck(c)
        header(c, "HOW TO PLAY")
        val sc = 2.1f
        if (art == null || artK != sc * g.unit) {
            artK = sc * g.unit
            art = Sprites(artK)
        }
        val sp = art ?: return
        val top = g.top + 176f
        val gap = 22f
        val cw = (mr - ml - gap * 3) / 4
        val ch = (g.bottom - 48f - top - gap) / 2
        for (i in 0 until 8) {
            val x = ml + (i % 4) * (cw + gap)
            val y = top + (i / 4) * (ch + gap)
            ui.box(c, x, y, x + cw, y + ch, 14f, Theme.PANEL)
            c.save()
            c.translate(x + cw / 2, y + ch * 0.32f)
            c.scale(sc, sc)
            illustrate(c, sp, i)
            c.restore()
            ui.fit(c, ui.label, HOW[i * 3], x + 28f, y + ch - 134f, 32f, cw - 56f, Theme.TEXT)
            ui.fit(c, ui.body, HOW[i * 3 + 1], x + 28f, y + ch - 82f, 31f, cw - 50f, Theme.MUTED)
            ui.fit(c, ui.body, HOW[i * 3 + 2], x + 28f, y + ch - 40f, 31f, cw - 50f, Theme.MUTED)
        }
    }

    private fun illustrate(c: Canvas, sp: Sprites, i: Int) {
        val t = g.clock
        val fill = ui.fill
        val line = ui.line
        when (i) {
            0 -> {
                line.color = Theme.alpha(Theme.RED, 0.25f)
                line.strokeWidth = 9f
                c.drawLine(-58f, 0f, 22f, 0f, line)
                line.color = 0xFFFF6B58.toInt()
                line.strokeWidth = 3f
                c.drawLine(-58f, 0f, 22f, 0f, line)
                sp.draw(c, sp.redGlow, 26f, 0f)
                sp.draw(c, sp.ember, 26f, 0f)
            }
            1 -> {
                val y = sin(t * 2.4f) * 14f
                spin(c, sp, sp.drone, -44f, y, t * 150f)
                line.color = 0x669FD8EC
                line.strokeWidth = 4f
                c.save()
                c.rotate(t * 40f, 30f, 0f)
                c.drawLine(4f, 0f, 56f, 0f, line)
                sp.draw(c, sp.bead, 6f, 0f)
                sp.draw(c, sp.bead, 54f, 0f)
                sp.draw(c, sp.hub, 30f, 0f)
                c.restore()
            }
            2 -> {
                val phase = (t * 0.45f) % 1f
                val charge = ((phase - 0.3f) / 0.25f).coerceIn(0f, 1f)
                if (phase > 0.55f) sp.drawBar(c, false, -52f, -13f, 52f, 13f, 1f) else {
                    line.color = Theme.alpha(Theme.CYAN, 0.16f + 0.66f * charge)
                    line.strokeWidth = 1f + 2f * charge
                    c.drawLine(-52f, 0f, 52f, 0f, line)
                }
                for (s in SIDES) {
                    fill.color = 0xFF3B4859.toInt()
                    c.drawRoundRect(s * 56f - 6f, -10f, s * 56f + 6f, 10f, 3f, 3f, fill)
                    fill.color = Theme.mix(0xFF1A2A36.toInt(), Theme.ICE, charge)
                    c.drawRoundRect(s * 56f - 3f, -5.5f, s * 56f + 3f, 5.5f, 2f, 2f, fill)
                }
            }
            3 -> {
                val phase = (t * 0.5f) % 1f
                val down = if (phase < 0.5f) 0f else if (phase < 0.62f) (phase - 0.5f) / 0.12f else if (phase < 0.72f) 1f else 1f - (phase - 0.72f) / 0.28f
                val y = -22f + down * 18f
                fill.color = Theme.WALL
                c.drawRoundRect(-48f, 26f, 48f, 34f, 2f, 2f, fill)
                fill.color = 0xFF1B222D.toInt()
                c.drawRect(-6f, -36f, 6f, y, fill)
                fill.color = 0xFF33404F.toInt()
                c.drawRoundRect(-30f, y - 14f, 30f, y + 16f, 5f, 5f, fill)
                fill.color = 0xFF222B37.toInt()
                c.drawRoundRect(-25f, y - 9f, 25f, y + 10f, 3f, 3f, fill)
                fill.color = Theme.ICE
                c.drawRoundRect(-26f, y + 11f, 26f, y + 16f, 2f, 2f, fill)
            }
            4 -> {
                sp.draw(c, sp.amberGlow, -32f, 0f)
                sp.draw(c, sp.cell, -32f, sin(t * 2.6f) * 1.4f)
                sp.draw(c, sp.whiteGlow, 32f, 0f, 0.8f + 0.2f * sin(t * 3.6f), 0.8f)
                fill.color = 0xFFDDE3EC.toInt()
                c.drawRoundRect(14f, -18f, 50f, 18f, 5f, 5f, fill)
                line.color = 0xFF39424F.toInt()
                line.strokeWidth = 2.6f
                c.save()
                c.rotate(45f, 32f, 0f)
                c.drawRect(26f, -6f, 38f, 6f, line)
                c.restore()
            }
            5 -> {
                ui.box(c, -46f, -20f, 46f, 20f, 6f, Theme.INDIGO_DIM)
                ui.frame(c, -46f, -20f, 46f, 20f, 6f, Theme.INDIGO, 2f)
                line.color = Theme.INDIGO
                line.strokeWidth = 2.4f
                for (s in SIDES) {
                    c.drawLine(s * 5f, -9f, s * 13f, 0f, line)
                    c.drawLine(s * 13f, 0f, s * 5f, 9f, line)
                }
                fill.color = Theme.INDIGO
                c.drawCircle(0f, 0f, 2.6f, fill)
            }
            6 -> {
                sp.draw(c, sp.keyGlow[0], -32f, 0f)
                sp.draw(c, sp.keys[0], -32f, sin(t * 2.3f) * 1.4f)
                fill.color = Theme.mix(0xFF1A202A.toInt(), Theme.KEYS[0], 0.2f)
                c.drawRoundRect(14f, -18f, 50f, 18f, 5f, 5f, fill)
                ui.frame(c, 14f, -18f, 50f, 18f, 5f, Theme.KEYS[0], 2.4f)
                Sprites.mark(c, 0, 32f, 0f, 8.5f, Theme.KEYS[0])
            }
            7 -> {
                for (s in SIDES) {
                    sp.draw(c, sp.padGlow, s * 34f, 0f, 0.7f + 0.2f * sin(t * 2.2f))
                    sp.draw(c, sp.pads[1], s * 34f, 0f)
                }
                line.color = Theme.alpha(Theme.PAD, 0.5f)
                line.strokeWidth = 2f
                for (k in -1..1) c.drawLine(k * 8f - 2f, 0f, k * 8f + 2f, 0f, line)
            }
        }
    }

    private fun spin(c: Canvas, sp: Sprites, s: Sprites.Sprite, x: Float, y: Float, deg: Float) {
        sp.draw(c, sp.iceGlow, x, y, 0.8f)
        c.save()
        c.rotate(deg, x, y)
        sp.draw(c, s, x, y)
        c.restore()
    }

    // --- in-room display ---------------------------------------------------------------------------------------------

    private var roomTag = ""
    private var roomName = ""
    private var deathText = "0"
    private var deathShown = 0
    private var nudge = 0f
    private val time = CharArray(10)
    private var timeLen = 0
    private var timeShown = -1

    fun roomChanged() {
        roomTag = tag(g.room)
        roomName = Rooms.name(g.room).uppercase()
        timeShown = -1
        deathShown = 0
        deathText = "0"
    }

    fun nudgeCells() {
        nudge = 1f
    }

    fun updateHud(dt: Float, w: World) {
        nudge = max(0f, nudge - dt * 1.8f)
        if (w.deaths != deathShown) {
            deathShown = w.deaths
            deathText = w.deaths.toString()
        }
        val tenths = w.timerMs / 100
        if (tenths != timeShown) {
            timeShown = tenths
            formatInto(tenths)
        }
    }

    private fun formatInto(tenths: Int) {
        var n = 0
        val m = min(999, tenths / 600)
        if (m >= 100) time[n++] = '0' + m / 100
        if (m >= 10) time[n++] = '0' + m / 10 % 10
        time[n++] = '0' + m % 10
        time[n++] = ':'
        val s = tenths / 10 % 60
        time[n++] = '0' + s / 10
        time[n++] = '0' + s % 10
        time[n++] = '.'
        time[n++] = '0' + tenths % 10
        timeLen = n
    }

    private fun hud(c: Canvas) {
        val w = g.world ?: return
        val base = g.top + 60f
        val x = g.left + 48f
        ui.text(c, ui.display, roomTag, x, base + 3f, 48f, Theme.RED)
        ui.text(c, ui.label, roomName, x + ui.display.measureText(roomTag) + 22f, base, 30f, Theme.MUTED)

        // Clock and deaths sit left of the pause button.
        val rx = g.right - 164f
        val d = ui.display
        d.textSize = 44f
        d.color = Theme.TEXT
        d.textAlign = Paint.Align.LEFT
        // Fixed left edge keeps the digits from jittering.
        val clockX = rx - 142f
        c.drawText(time, 0, timeLen, clockX, base + 2f, d)
        val dx = clockX - 64f
        ui.text(c, d, deathText, dx, base + 2f, 44f, Theme.TEXT, Paint.Align.RIGHT)
        ui.cross(c, dx - d.measureText(deathText) - 30f, base - 14f, 11f, Theme.MUTED)

        val total = w.level.cells.size
        if (total > 0) {
            val gap = 34f
            val shakeX = sin(nudge * 38f) * nudge * 14f
            var cx = (g.left + g.right) / 2 - (total - 1) * gap / 2 + shakeX
            for (i in 0 until total) {
                val got = i < w.cellsHeld
                val color = if (got) Theme.AMBER else if (nudge > 0f) Theme.mix(Theme.FAINT, Theme.AMBER, nudge) else Theme.FAINT
                if (got) ui.box(c, cx - 9f, base - 32f, cx + 9f, base + 4f, 5f, color) else ui.frame(c, cx - 9f, base - 32f, cx + 9f, base + 4f, 5f, color, 3f)
                cx += gap
            }
        }
        if (g.overlay == Game.Overlay.NONE) {
            g.steering.draw(c)
            if (!w.started && g.room == 0) coach(c)
        }
    }

    /** First room, before the first move: shows the drag gesture. */
    private fun coach(c: Canvas) {
        if (g.settings.dpad) return
        val f = (g.clock * 0.55f) % 1f
        val x0 = g.left + 210f
        val y = g.bottom - 190f
        val e = min(1f, f / 0.55f)
        val ease = 1f - (1f - e) * (1f - e)
        val a = if (f < 0.12f) f / 0.12f else if (f > 0.8f) (1f - f) / 0.2f else 1f
        ui.line.color = Theme.alpha(Theme.WHITE, 0.3f * a)
        ui.line.strokeWidth = 3f
        c.drawCircle(x0, y, 78f, ui.line)
        ui.line.color = Theme.alpha(Theme.RED, 0.7f * a)
        ui.line.strokeWidth = 8f
        c.drawLine(x0, y, x0 + 110f * ease, y, ui.line)
        ui.fill.color = Theme.alpha(Theme.WHITE, 0.85f * a)
        c.drawCircle(x0 + 110f * ease, y, 27f, ui.fill)
    }

    // --- overlays ----------------------------------------------------------------------------------------------------

    private fun veil(c: Canvas, strength: Float): Float {
        val e = 1f - (1f - g.overlayIn) * (1f - g.overlayIn)
        ui.fill.color = Theme.alpha(Theme.INK, strength * e)
        c.drawRect(0f, 0f, W, H, ui.fill)
        return e
    }

    private fun pause(c: Canvas) {
        veil(c, 0.9f)
        val y = H / 2 - 238f
        ui.text(c, ui.display, "PAUSED", W / 2, y - 62f, 96f, Theme.WHITE, Paint.Align.CENTER)
        ui.fit(c, ui.label, "$roomTag  $roomName", W / 2, y - 6f, 32f, 1100f, Theme.MUTED, Paint.Align.CENTER)
    }

    private var clearTitle = ""
    private var clearSub = ""
    private var clearTime = ""
    private var clearBest = ""
    private var clearDeaths = ""
    private var clearNote = ""

    fun clearChanged() {
        val r = g.lastClear ?: return
        val ch = Rooms.chapters[r.room / Rooms.PER_CHAPTER]
        clearTitle = when {
            r.gameComplete -> "LABYRINTH COMPLETE"
            r.chapterComplete -> "CHAPTER COMPLETE"
            else -> "ROOM CLEAR"
        }
        clearSub = when {
            r.gameComplete -> "All ${Rooms.count} rooms. ${g.progress.totalDeaths} deaths. You made it home."
            r.chapterComplete -> "${ch.name}: ${g.progress.chapterGold(r.room / Rooms.PER_CHAPTER)} of ${Rooms.PER_CHAPTER} gold"
            else -> "$roomTag  $roomName"
        }
        clearTime = formatTime(r.timeMs)
        clearBest = formatTime(r.bestMs)
        clearDeaths = r.deaths.toString()
        clearNote = when {
            r.newBestMedal -> "BETTER MEDAL"
            r.newBestTime -> "NEW BEST TIME"
            r.medal == Medal.GOLD -> "FLAWLESS"
            r.medal == Medal.SILVER -> "GOLD NEEDS 0 DEATHS"
            else -> "SILVER NEEDS 3 DEATHS OR FEWER"
        }
    }

    private fun clear(c: Canvas) {
        val r = g.lastClear ?: return
        val e = veil(c, 0.94f)
        val rise = (1f - e) * 40f
        c.save()
        c.translate(0f, rise)
        val cy = H / 2 - 30f
        val lx = W / 2 - 620f
        val pop = min(1f, g.overlayIn * 1.0f)
        val big = r.gameComplete || r.chapterComplete
        ui.medal(c, r.medal, lx + 170f, cy, 190f * (0.7f + 0.3f * pop))
        val tx = lx + 420f
        ui.fit(c, ui.display, clearTitle, tx, cy - 108f, 104f, 820f, if (big) Theme.GOLD else Theme.WHITE)
        ui.fit(c, if (big) ui.body else ui.label, clearSub, tx, cy - 48f, if (big) 38f else 32f, 820f, Theme.MUTED)
        stat(c, tx, cy + 48f, "TIME", clearTime)
        stat(c, tx + 280f, cy + 48f, "DEATHS", clearDeaths)
        stat(c, tx + 560f, cy + 48f, "BEST TIME", clearBest)
        ui.text(c, ui.label, clearNote, tx, cy + 178f, 30f, if (r.medal == Medal.GOLD || r.newBestTime || r.newBestMedal) Theme.AMBER else Theme.MUTED)
        c.restore()
    }

    private fun stat(c: Canvas, x: Float, y: Float, name: String, value: String) {
        ui.text(c, ui.label, name, x, y, 26f, Theme.MUTED)
        ui.text(c, ui.display, value, x, y + 72f, 74f, Theme.TEXT)
    }

    // --- transitions -----------------------------------------------------------------------------------------------------

    private val curtain = Paint()
    private var curtainW = 0f

    /** Ink sweeps across behind a red leading edge, then lifts the same way. [card] shows a chapter title. */
    fun drawWipe(c: Canvas, t: Float, card: Int) {
        val calm = g.settings.calm
        if (calm) {
            ui.fill.color = Theme.alpha(Theme.INK, if (t < 1f) t else 2f - t)
            c.drawRect(0f, 0f, W, H, ui.fill)
        } else {
            val e = if (t < 1f) t * t * (3 - 2 * t) else (t - 1f).let { it * it * (3 - 2 * it) }
            val x = (W + 80f) * e - 40f
            ui.fill.color = Theme.INK
            if (t < 1f) c.drawRect(0f, 0f, x, H, ui.fill) else c.drawRect(x, 0f, W, H, ui.fill)
            if (curtainW != 120f) {
                curtainW = 120f
                curtain.shader = LinearGradient(0f, 0f, 120f, 0f, 0x00FF3B30, 0x40FF3B30, Shader.TileMode.CLAMP)
            }
            c.save()
            c.translate(x - 120f, 0f)
            c.drawRect(0f, 0f, 120f, H, curtain)
            c.restore()
            ui.fill.color = Theme.RED
            c.drawRect(x - 5f, 0f, x + 3f, H, ui.fill)
        }
        if (card >= 0) {
            ui.fill.color = Theme.INK
            c.drawRect(0f, 0f, W, H, ui.fill)
            val ch = Rooms.chapters[card]
            val y = H / 2
            ui.text(c, ui.label, CHAPTER[card], W / 2, y - 100f, 34f, Theme.RED, Paint.Align.CENTER)
            ui.text(c, ui.display, chapterNames[card], W / 2, y + 26f, 140f, Theme.WHITE, Paint.Align.CENTER)
            ui.text(c, ui.body, ch.line, W / 2, y + 104f, 40f, Theme.MUTED, Paint.Align.CENTER)
        }
    }

    private val chapterNames = Array(Rooms.chapters.size) { Rooms.chapters[it].name.uppercase() }

    companion object {
        private const val TAB_W = 430f
        private val NUM = Array(101) { it.toString() }
        private val CHAPTER = Array(6) { "CHAPTER ${it + 1}" }
        private val MEDALS = arrayOf(Medal.GOLD, Medal.SILVER, Medal.BRONZE)
        private val SIDES = floatArrayOf(-1f, 1f)
        private val HOW = arrayOf(
            "YOU ARE THE EMBER", "Drag anywhere to steer.", "The redline shows your path.",
            "MACHINES KILL", "One touch ends the attempt.", "Their paths never change.",
            "BEAMS", "A line that thickens is charging.", "Cross once it goes dark.",
            "PRESSES", "They push you around.", "Never get pinned to a wall.",
            "POWER CELLS", "Collect every cell", "to open the gate.",
            "RELAY BAYS", "Safe ground. Cells and cards", "you bring here stay yours.",
            "KEYCARDS", "Open every door that", "carries the same mark.",
            "PADS", "Two pads with the same mark", "are the same place.",
        )
    }
}
