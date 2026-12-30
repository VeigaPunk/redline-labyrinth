package com.veigapunk.redline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.veigapunk.redline.core.Beam
import com.veigapunk.redline.core.Crusher
import com.veigapunk.redline.core.DT
import com.veigapunk.redline.core.Drone
import com.veigapunk.redline.core.Event
import com.veigapunk.redline.core.Level
import com.veigapunk.redline.core.Orbiter
import com.veigapunk.redline.core.TILE
import com.veigapunk.redline.core.World
import com.veigapunk.redline.core.Zone
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val T = TILE.toFloat()

/** Paints one room. Walls, floor and rails are baked into a bitmap; only moving parts are drawn per frame. */
class RoomRenderer(val level: Level, tilePx: Int, private val sprites: Sprites, val trail: Trail = Trail()) {
    val k = tilePx / T
    val widthPx = level.w * tilePx
    val heightPx = level.h * tilePx
    private val backdrop: Bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val particles = Particles()
    private val doorOpen = FloatArray(3)
    private var gateGlow = 0f
    private var bayGlow = 0f
    private var shake = 0f
    private var clock = 0f
    private var spawnPop = 1f
    private var sampleTick = 0

    private val fill = Theme.fill()
    private val line = Theme.stroke(Theme.WHITE, 2f)
    private val src = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private val pos = DoubleArray(2)
    private val chevron = Path()

    init {
        bake(Canvas(backdrop))
        backdrop.prepareToDraw()
    }

    fun begin(world: World, clearTrail: Boolean = true) {
        if (clearTrail) {
            trail.clearGhost()
            trail.reset(world.x.toFloat(), world.y.toFloat())
        }
        particles.clear()
        doorOpen.fill(0f)
        gateGlow = if (world.gateOpen) 1f else 0f
        shake = 0f
        spawnPop = 0f
        bayGlow = 1f
        sampleTick = 0
    }

    // --- reactions to the simulation -------------------------------------------------------------

    /** Call after every simulation step. */
    fun afterStep(world: World, calm: Boolean) {
        for (i in 0 until world.eventCount) {
            val x = world.x.toFloat()
            val y = world.y.toFloat()
            when (world.eventKind(i)) {
                Event.CELL -> {
                    particles.ring(x, y, 34f, Theme.AMBER)
                    particles.burst(x, y, 8, Theme.AMBER, 130f, 2f)
                }
                Event.KEY -> particles.ring(x, y, 44f, Theme.KEYS[world.eventArg(i)])
                Event.TELEPORT -> {
                    val from = level.pads[world.eventArg(i)]
                    particles.ring(from.x.toFloat(), from.y.toFloat(), 36f, Theme.PAD)
                    particles.ring(x, y, 36f, Theme.PAD)
                    trail.sample(x, y, true)
                }
                Event.RELAY -> {
                    bayGlow = 1f
                    val z = level.bays[world.bay]
                    particles.ring(z.cx.toFloat(), z.cy.toFloat(), 60f, Theme.INDIGO)
                }
                Event.GATE_OPEN -> particles.ring(level.exit.cx.toFloat(), level.exit.cy.toFloat(), 110f, Theme.WHITE)
                Event.DEATH -> {
                    trail.toGhost(x, y)
                    particles.burst(x, y, 26, Theme.RED, 330f, 3.4f)
                    particles.ring(x, y, 60f, Theme.RED)
                    if (!calm) shake = 1f
                }
                Event.RESPAWN -> {
                    trail.reset(x, y)
                    spawnPop = 0f
                }
                Event.WIN -> {
                    particles.burst(x, y, 30, Theme.WHITE, 260f, 2.6f)
                    particles.ring(x, y, 160f, Theme.WHITE)
                }
            }
        }
        if (world.state == World.State.ALIVE && ++sampleTick % 3 == 0) {
            trail.sample(world.x.toFloat(), world.y.toFloat(), false)
        }
    }

    fun update(dt: Float, world: World) {
        clock += dt
        particles.update(dt)
        shake = max(0f, shake - dt * 3.6f)
        spawnPop = min(1f, spawnPop + dt * 6f)
        bayGlow = max(0f, bayGlow - dt * 1.6f)
        gateGlow = approach(gateGlow, if (world.gateOpen) 1f else 0f, dt * 3f)
        for (i in 0..2) doorOpen[i] = approach(doorOpen[i], if (world.doorOpen(i)) 1f else 0f, dt * 4.5f)
    }

    private fun approach(v: Float, to: Float, by: Float) = if (v < to) min(to, v + by) else max(to, v - by)

    // --- per-frame drawing -------------------------------------------------------------------------

    /** Draws the room with its top-left corner at ([ox],[oy]). [lead] is the unsimulated part of a tick. */
    fun draw(c: Canvas, ox: Float, oy: Float, world: World, lead: Float, showGhost: Boolean) {
        val s = shake * shake * 7f
        c.save()
        c.translate(ox + sin(clock * 71f) * s * k, oy + cos(clock * 83f) * s * k)
        c.drawBitmap(backdrop, 0f, 0f, src)
        c.scale(k, k)
        val t = max(0.0, (world.tick - 1 + lead) * DT)
        drawGate(c, world)
        drawActiveBay(c, world)
        drawPads(c)
        drawPickups(c, world)
        if (showGhost) trail.drawGhost(c)
        val alive = world.state == World.State.ALIVE
        val px = (world.prevX + (world.x - world.prevX) * lead).toFloat()
        val py = (world.prevY + (world.y - world.prevY) * lead).toFloat()
        if (world.state != World.State.DEAD) trail.draw(c, px, py, alive)
        drawDoors(c)
        val crushers = level.crushers
        for (i in crushers.indices) drawCrusher(c, crushers[i], t)
        if (alive) {
            val pop = 1f - (1f - spawnPop) * (1f - spawnPop)
            sprites.draw(c, sprites.redGlow, px, py, 0.95f)
            sprites.draw(c, sprites.ember, px, py, 1f, 0.4f + 0.6f * pop)
        }
        drawHazards(c, t)
        particles.draw(c)
        c.restore()
    }

    private fun drawGate(c: Canvas, world: World) {
        val z = level.exit
        val cx = z.cx.toFloat()
        val cy = z.cy.toFloat()
        val l = z.left.toFloat() + 5f
        val t = z.top.toFloat() + 5f
        val r = z.right.toFloat() - 5f
        val b = z.bottom.toFloat() - 5f
        val beat = 0.5f + 0.5f * sin(clock * 3.6f)
        rect.set(l, t, r, b)
        fill.color = Theme.mix(0xFF1B212B.toInt(), 0xFFEFF3FA.toInt(), gateGlow * (0.72f + 0.2f * beat))
        if (gateGlow > 0f) sprites.draw(c, sprites.whiteGlow, cx, cy, gateGlow * (0.55f + 0.3f * beat), 1.2f + 0.12f * beat)
        c.drawRoundRect(rect, 6f, 6f, fill)
        line.color = Theme.mix(0xFF566274.toInt(), Theme.WHITE, gateGlow)
        line.strokeWidth = 2f
        c.drawRoundRect(rect, 6f, 6f, line)
        // Shutter slats slide apart as the gate powers up.
        val slats = 1f - gateGlow
        if (slats > 0.01f) {
            fill.color = 0xFF3A4453.toInt()
            val vertical = z.th >= z.tw
            val n = 4
            for (i in 0 until n) {
                val f = (i + 0.5f) / n
                if (vertical) {
                    val y = t + (b - t) * f
                    c.drawRect(l + 6f, y - 2.2f, l + 6f + (r - l - 12f) * slats, y + 2.2f, fill)
                } else {
                    val x = l + (r - l) * f
                    c.drawRect(x - 2.2f, t + 6f, x + 2.2f, t + 6f + (b - t - 12f) * slats, fill)
                }
            }
            val total = level.cells.size
            if (total > 0) {
                // One pip per missing cell, so a closed gate explains itself.
                val left = total - world.cellsHeld
                fill.color = Theme.alpha(Theme.AMBER, slats)
                for (i in 0 until left) {
                    val row = i / 4
                    val inRow = min(4, left - row * 4)
                    val x = cx + (i % 4 - (inRow - 1) / 2f) * 9f
                    val y = cy + (row - (left - 1) / 4 / 2f) * 11f
                    c.drawRoundRect(x - 2.6f, y - 4f, x + 2.6f, y + 4f, 1.4f, 1.4f, fill)
                }
            }
        } else {
            line.color = 0xFF39424F.toInt()
            line.strokeWidth = 2.6f
            val w = 6f + 3f * beat
            chevron.rewind()
            chevron.moveTo(cx - w, cy); chevron.lineTo(cx, cy - w); chevron.lineTo(cx + w, cy); chevron.lineTo(cx, cy + w); chevron.close()
            c.drawPath(chevron, line)
        }
    }

    private fun drawActiveBay(c: Canvas, world: World) {
        val z = level.bays[world.bay]
        rect.set(z.left.toFloat() + 4f, z.top.toFloat() + 4f, z.right.toFloat() - 4f, z.bottom.toFloat() - 4f)
        fill.color = Theme.alpha(Theme.INDIGO, 0.12f + 0.35f * bayGlow)
        c.drawRoundRect(rect, 6f, 6f, fill)
        line.color = Theme.alpha(0xFF9AA2FF.toInt(), 0.55f + 0.2f * sin(clock * 2.4f) + 0.25f * bayGlow)
        line.strokeWidth = 2f
        c.drawRoundRect(rect, 6f, 6f, line)
    }

    private fun drawPads(c: Canvas) {
        val pads = level.pads
        for (i in pads.indices) {
            val p = pads[i]
            val x = p.x.toFloat()
            val y = p.y.toFloat()
            sprites.draw(c, sprites.padGlow, x, y, 0.7f + 0.2f * sin(clock * 2.2f + p.link))
            sprites.draw(c, sprites.pads[p.link], x, y)
        }
    }

    private fun drawPickups(c: Canvas, world: World) {
        val cells = level.cells
        for (i in cells.indices) {
            if (world.cellTaken(i)) continue
            val x = cells[i].x.toFloat()
            val y = cells[i].y.toFloat()
            val bob = sin(clock * 2.6f + i * 1.3f)
            sprites.draw(c, sprites.amberGlow, x, y, 0.75f + 0.2f * bob)
            sprites.draw(c, sprites.cell, x, y + bob * 1.4f)
        }
        val keys = level.keys
        for (i in keys.indices) {
            if (world.keyTaken(i)) continue
            val x = keys[i].x.toFloat()
            val y = keys[i].y.toFloat()
            val bob = sin(clock * 2.3f + i)
            sprites.draw(c, sprites.keyGlow[keys[i].color], x, y, 0.8f + 0.2f * bob)
            sprites.draw(c, sprites.keys[keys[i].color], x, y + bob * 1.4f)
        }
    }

    private fun drawDoors(c: Canvas) {
        val doors = level.doors
        for (i in doors.indices) {
            val d = doors[i]
            val open = doorOpen[d.color]
            val x = d.tx * T
            val y = d.ty * T
            val color = Theme.KEYS[d.color]
            if (open >= 1f) {
                line.color = Theme.alpha(color, 0.16f)
                line.strokeWidth = 1.4f
                c.drawRoundRect(x + 4f, y + 4f, x + T - 4f, y + T - 4f, 4f, 4f, line)
                continue
            }
            val pad = open * T * 0.42f
            fill.color = Theme.mix(0xFF1A202A.toInt(), color, 0.2f)
            c.drawRoundRect(x + 1.5f + pad, y + 1.5f + pad, x + T - 1.5f - pad, y + T - 1.5f - pad, 5f, 5f, fill)
            line.color = Theme.alpha(color, 1f - open * 0.5f)
            line.strokeWidth = 2.4f
            c.drawRoundRect(x + 2.6f + pad, y + 2.6f + pad, x + T - 2.6f - pad, y + T - 2.6f - pad, 4.5f, 4.5f, line)
            if (open < 0.4f) drawMark(c, d.color, x + T / 2, y + T / 2, 8.5f, color)
        }
    }

    /** Allocation-free version of the keycard shapes. */
    private fun drawMark(c: Canvas, i: Int, x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        when (i) {
            0 -> {
                chevron.rewind()
                chevron.moveTo(x, y - r); chevron.lineTo(x + r * 0.95f, y + r * 0.75f); chevron.lineTo(x - r * 0.95f, y + r * 0.75f)
                chevron.close()
                c.drawPath(chevron, fill)
            }
            1 -> {
                chevron.rewind()
                chevron.moveTo(x, y - r * 1.1f); chevron.lineTo(x + r * 0.9f, y); chevron.lineTo(x, y + r * 1.1f); chevron.lineTo(x - r * 0.9f, y)
                chevron.close()
                c.drawPath(chevron, fill)
            }
            else -> {
                line.color = color
                line.strokeWidth = r * 0.5f
                c.drawCircle(x, y, r * 0.7f, line)
            }
        }
    }

    private fun drawCrusher(c: Canvas, cr: Crusher, t: Double) {
        val l = cr.left(t).toFloat()
        val tp = cr.top(t).toFloat()
        val w = cr.w.toFloat()
        val h = cr.h.toFloat()
        val dx = cr.dx.toFloat()
        val dy = cr.dy.toFloat()
        val stroke = cr.stroke(t).toFloat()
        // Piston rod back to where the block rests.
        if (stroke > 0.02f) {
            fill.color = 0xFF1B222D.toInt()
            line.color = 0xFF4A5A6E.toInt()
            line.strokeWidth = 1.4f
            val cx = l + w / 2
            val cy = tp + h / 2
            val rod = min(9f, (if (dx != 0f) h else w) * 0.16f)
            if (dx != 0f) rect.set(min(cr.x.toFloat() + (if (dx > 0) 0f else w), cx), cy - rod, max(cr.x.toFloat() + (if (dx > 0) 0f else w), cx), cy + rod)
            else rect.set(cx - rod, min(cr.y.toFloat() + (if (dy > 0) 0f else h), cy), cx + rod, max(cr.y.toFloat() + (if (dy > 0) 0f else h), cy))
            c.drawRect(rect, fill)
            c.drawRect(rect, line)
        }
        fill.color = 0x66000000
        c.drawRoundRect(l + 1f, tp + 4f, l + w + 1f, tp + h + 5f, 6f, 6f, fill)
        fill.color = 0xFF33404F.toInt()
        c.drawRoundRect(l + 1f, tp + 1f, l + w - 1f, tp + h - 1f, 6f, 6f, fill)
        fill.color = 0xFF222B37.toInt()
        c.drawRoundRect(l + 5f, tp + 5f, l + w - 5f, tp + h - 5f, 4f, 4f, fill)
        line.color = 0xFF7F95AC.toInt()
        line.strokeWidth = 1.5f
        c.drawRoundRect(l + 1.4f, tp + 1.4f, l + w - 1.4f, tp + h - 1.4f, 6f, 6f, line)
        // Striking face, brightening before the slam.
        val charge = cr.charge(t).toFloat()
        val hot = max(charge, if (stroke > 0f && cr.stroke(t + 0.008) > stroke) 1f else 0f)
        fill.color = Theme.mix(0xFF8FB6CC.toInt(), Theme.WHITE, hot)
        val e = 4.5f + 1.5f * hot
        when {
            dx > 0 -> rect.set(l + w - e - 1f, tp + 4f, l + w - 1f, tp + h - 4f)
            dx < 0 -> rect.set(l + 1f, tp + 4f, l + 1f + e, tp + h - 4f)
            dy > 0 -> rect.set(l + 4f, tp + h - e - 1f, l + w - 4f, tp + h - 1f)
            else -> rect.set(l + 4f, tp + 1f, l + w - 4f, tp + 1f + e)
        }
        c.drawRoundRect(rect, 2f, 2f, fill)
        // Arrow showing the direction of travel.
        val ux = if (dx > 0) 1f else if (dx < 0) -1f else 0f
        val uy = if (dy > 0) 1f else if (dy < 0) -1f else 0f
        val cx = l + w / 2
        val cy = tp + h / 2
        val a = min(9f, min(w, h) * 0.2f)
        line.color = Theme.alpha(Theme.CYAN, 0.55f + 0.45f * hot)
        line.strokeWidth = 3f
        chevron.rewind()
        for (i in 0..1) {
            val o = (i - 0.5f) * a * 1.1f
            val mx = cx + ux * o
            val my = cy + uy * o
            chevron.moveTo(mx - ux * a * 0.5f - uy * a, my - uy * a * 0.5f - ux * a)
            chevron.lineTo(mx + ux * a * 0.5f, my + uy * a * 0.5f)
            chevron.lineTo(mx - ux * a * 0.5f + uy * a, my - uy * a * 0.5f + ux * a)
        }
        c.drawPath(chevron, line)
    }

    private fun drawHazards(c: Canvas, t: Double) {
        val hz = level.hazards
        for (i in hz.indices) {
            val h = hz[i]
            if (h is Beam) drawBeam(c, h, t)
        }
        for (i in hz.indices) {
            when (val h = hz[i]) {
                is Drone -> {
                    h.locate(t, pos)
                    val x = pos[0].toFloat()
                    val y = pos[1].toFloat()
                    sprites.draw(c, sprites.iceGlow, x, y, 0.8f)
                    c.save()
                    c.rotate(clock * 150f + i * 17f, x, y)
                    sprites.draw(c, sprites.drone, x, y)
                    c.restore()
                }
                is Orbiter -> drawOrbiter(c, h, t)
                is Beam -> Unit
            }
        }
    }

    private fun drawOrbiter(c: Canvas, h: Orbiter, t: Double) {
        val cx = h.cx.toFloat()
        val cy = h.cy.toFloat()
        val inner = if (h.hubRadius > 0) 0.0 else h.radii[0]
        val outer = h.radii[h.radii.size - 1]
        line.strokeWidth = 4f
        for (a in 0 until h.arms) {
            val ang = h.armAngle(t, a)
            val co = cos(ang)
            val si = sin(ang)
            line.color = 0x669FD8EC
            c.drawLine(
                (h.cx + co * inner).toFloat(), (h.cy + si * inner).toFloat(),
                (h.cx + co * outer).toFloat(), (h.cy + si * outer).toFloat(), line,
            )
            for (r in h.radii) {
                val x = (h.cx + co * r).toFloat()
                val y = (h.cy + si * r).toFloat()
                sprites.draw(c, sprites.iceGlow, x, y, 0.5f, 0.85f)
                sprites.draw(c, sprites.bead, x, y)
            }
        }
        if (h.hubRadius > 0) {
            sprites.draw(c, sprites.iceGlow, cx, cy, 0.7f)
            c.save()
            c.rotate((h.armAngle(t, 0) * 57.2958).toFloat(), cx, cy)
            sprites.draw(c, sprites.hub, cx, cy)
            c.restore()
        }
    }

    private fun drawBeam(c: Canvas, h: Beam, t: Double) {
        val s = h.slide(t)
        val x1 = (h.x1 + h.sweepX * s).toFloat()
        val y1 = (h.y1 + h.sweepY * s).toFloat()
        val x2 = (h.x2 + h.sweepX * s).toFloat()
        val y2 = (h.y2 + h.sweepY * s).toFloat()
        val lit = h.isLit(t)
        val charge = h.charge(t).toFloat()
        val v = h.vertical
        if (lit) {
            val g = 13f + sin(clock * 40f) * 0.7f
            if (v) sprites.drawBar(c, true, x1 - g, y1, x1 + g, y2, 1f)
            else sprites.drawBar(c, false, x1, y1 - g, x2, y1 + g, 1f)
        } else {
            // A thread of light marks the line at all times and thickens while charging.
            line.color = Theme.alpha(Theme.CYAN, 0.14f + 0.66f * charge)
            line.strokeWidth = 1f + 2f * charge
            c.drawLine(x1, y1, x2, y2, line)
        }
        val heat = if (lit) 1f else charge
        emitter(c, x1, y1, v, heat)
        emitter(c, x2, y2, v, heat)
        if (heat > 0f) {
            sprites.draw(c, sprites.iceGlow, x1, y1, heat, 0.5f + 0.5f * heat)
            sprites.draw(c, sprites.iceGlow, x2, y2, heat, 0.5f + 0.5f * heat)
        }
    }

    private fun emitter(c: Canvas, x: Float, y: Float, vertical: Boolean, heat: Float) {
        val a = if (vertical) 9f else 5f
        val b = if (vertical) 5f else 9f
        fill.color = 0xFF3B4859.toInt()
        c.drawRoundRect(x - a, y - b, x + a, y + b, 2.6f, 2.6f, fill)
        fill.color = Theme.mix(0xFF1A2A36.toInt(), Theme.ICE, heat)
        c.drawRoundRect(x - a * 0.56f, y - b * 0.56f, x + a * 0.56f, y + b * 0.56f, 1.6f, 1.6f, fill)
    }

    // --- baked background -----------------------------------------------------------------------------

    private fun bake(c: Canvas) {
        c.scale(k, k)
        val w = level.w * T
        val h = level.h * T
        val floor = Path()
        val run = Path()
        for (y in 0 until level.h) {
            var x = 0
            while (x < level.w) {
                if (level.isSolid(x, y)) {
                    x++
                    continue
                }
                var e = x
                while (e < level.w && !level.isSolid(e, y)) e++
                run.rewind()
                run.addRect(x * T, y * T, e * T, (y + 1) * T, Path.Direction.CW)
                floor.op(run, Path.Op.UNION)
                x = e
            }
        }
        // One path with rounded corners, inside and out. Pillars are holes, hence even-odd.
        val shape = Path()
        Paint(Paint.ANTI_ALIAS_FLAG).apply { pathEffect = CornerPathEffect(8f) }.getFillPath(floor, shape)
        shape.fillType = Path.FillType.EVEN_ODD

        // Wall mass hugging the floor plan.
        val hull = Theme.stroke(tint(0xFF39455A.toInt(), 0.16f), T * 1.66f)
        c.drawPath(shape, hull)
        hull.strokeWidth = T * 1.58f
        hull.shader = LinearGradient(0f, 0f, 0f, h, tint(Theme.WALL, 0.13f), tint(Theme.WALL_LOW, 0.13f), Shader.TileMode.CLAMP)
        c.drawPath(shape, hull)
        // Free-standing blocks are solid all the way through.
        val outside = outsideTiles()
        hull.style = Paint.Style.FILL
        for (y in 0 until level.h) for (x in 0 until level.w) {
            if (level.isSolid(x, y) && !outside[y * level.w + x]) c.drawRect(x * T, y * T, (x + 1) * T, (y + 1) * T, hull)
        }

        // Lit upper edge of walls below the floor, dark front face of walls above it.
        val p = Theme.fill()
        c.save(); c.translate(0f, 2.4f)
        p.color = tint(Theme.WALL_LIT, 0.22f)
        c.drawPath(shape, p)
        c.restore()
        c.save(); c.translate(0f, -7f)
        p.color = Theme.WALL_FACE
        c.drawPath(shape, p)
        c.drawPath(shape, Theme.stroke(tint(0xFF465368.toInt(), 0.2f), 1f))
        c.restore()

        p.shader = LinearGradient(0f, 0f, 0f, h, tint(Theme.FLOOR, 0.05f), tint(Theme.FLOOR_LOW, 0.05f), Shader.TileMode.CLAMP)
        c.drawPath(shape, p)
        p.shader = null

        c.save()
        c.clipPath(shape)
        bakeFloor(c, w, h)
        bakeZones(c)
        bakeRails(c)
        // Soft shadow the walls throw onto the floor, deeper along upper edges.
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = BLACK }
        c.save()
        c.translate(0f, 4f)
        for (i in 1..9) {
            shade.strokeWidth = i * 3.2f
            shade.alpha = 17
            c.drawPath(shape, shade)
        }
        c.restore()
        c.restore()

        bakeHints(c)
    }

    /** Leans a structural colour toward the chapter's accent, so each chapter has its own cast. */
    private fun tint(color: Int, amount: Float): Int {
        val accent = Theme.CHAPTER_TINT[level.chapter % Theme.CHAPTER_TINT.size]
        return if (accent == 0) color else Theme.mix(color, accent, amount)
    }

    /** Wall tiles connected to the edge of the map, as opposed to pillars standing inside the room. */
    private fun outsideTiles(): BooleanArray {
        val w = level.w
        val out = BooleanArray(w * level.h)
        val todo = ArrayDeque<Int>()
        for (i in out.indices) {
            val x = i % w
            val y = i / w
            if (x == 0 || y == 0 || x == w - 1 || y == level.h - 1) todo += i
        }
        while (todo.isNotEmpty()) {
            val i = todo.removeLast()
            val x = i % w
            val y = i / w
            if (out[i] || !level.isSolid(x, y)) continue
            out[i] = true
            if (x > 0) todo += i - 1
            if (x < w - 1) todo += i + 1
            if (y > 0) todo += i - w
            if (y < level.h - 1) todo += i + w
        }
        return out
    }

    private fun bakeFloor(c: Canvas, w: Float, h: Float) {
        // Large panels with a slightly different finish, laid like machine decking.
        val p = Theme.fill()
        for (y in 0 until level.h step 3) for (x in 0 until level.w step 4) {
            val n = (x * 7 + y * 13 + level.index * 5) % 5
            p.color = Theme.alpha(Theme.WHITE, 0.004f + 0.0045f * n)
            c.drawRect(x * T, y * T, (x + 4) * T, (y + 3) * T, p)
        }
        val g = Paint().apply { color = Theme.WHITE; alpha = 11; strokeWidth = 0.8f }
        for (x in 0..level.w) c.drawLine(x * T, 0f, x * T, h, g)
        for (y in 0..level.h) c.drawLine(0f, y * T, w, y * T, g)
        g.alpha = 16
        for (x in 0..level.w step 4) c.drawLine(x * T, 0f, x * T, h, g)
        for (y in 0..level.h step 3) c.drawLine(0f, y * T, w, y * T, g)
        p.color = Theme.alpha(Theme.WHITE, 0.09f)
        for (x in 0..level.w step 4) for (y in 0..level.h step 3) c.drawCircle(x * T, y * T, 1.6f, p)
        val r = max(w, h) * 0.62f
        p.shader = RadialGradient(w / 2, h / 2, r, intArrayOf(0, 0, 0x70000000), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun bakeZones(c: Canvas) {
        for ((i, z) in level.bays.withIndex()) {
            val r = RectF(z.left.toFloat() + 4f, z.top.toFloat() + 4f, z.right.toFloat() - 4f, z.bottom.toFloat() - 4f)
            c.drawRoundRect(r, 6f, 6f, Theme.fill(Theme.INDIGO_DIM))
            val dash = Theme.stroke(Theme.alpha(Theme.INDIGO, 0.8f), 1.8f)
            dash.pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
            c.drawRoundRect(r, 6f, 6f, dash)
            val mark = Theme.stroke(Theme.alpha(Theme.INDIGO, 0.75f), 2.4f)
            val x = z.cx.toFloat()
            val y = z.cy.toFloat()
            if (i == 0) {
                c.drawCircle(x, y, 9f, mark)
                c.drawCircle(x, y, 2.4f, Theme.fill(Theme.alpha(Theme.INDIGO, 0.75f)))
            } else relayMark(c, x, y, mark)
        }
    }

    private fun relayMark(c: Canvas, x: Float, y: Float, mark: Paint) {
        val path = Path()
        for (d in intArrayOf(-1, 1)) {
            path.moveTo(x + d * 4f, y - 9f)
            path.lineTo(x + d * 12f, y)
            path.lineTo(x + d * 4f, y + 9f)
        }
        c.drawPath(path, mark)
        c.drawCircle(x, y, 2.4f, Theme.fill(mark.color))
    }

    /** Faint guide lines along every machine's route: the pattern, for those who read. */
    private fun bakeRails(c: Canvas) {
        val rail = Theme.stroke(Theme.alpha(Theme.CYAN, 0.17f), 1.6f)
        val stop = Theme.fill(Theme.alpha(Theme.CYAN, 0.2f))
        val path = Path()
        // Drones sharing a route share one line.
        val seen = HashSet<String>()
        for (h in level.hazards) when (h) {
            is Drone -> if (seen.add((0 until h.points).joinToString { "${h.pointX(it)},${h.pointY(it)}" })) {
                path.rewind()
                path.moveTo(h.pointX(0).toFloat(), h.pointY(0).toFloat())
                for (i in 1 until h.points) path.lineTo(h.pointX(i).toFloat(), h.pointY(i).toFloat())
                if (h.loop) path.close()
                c.drawPath(path, rail)
                if (!h.loop) for (i in intArrayOf(0, h.points - 1)) c.drawCircle(h.pointX(i).toFloat(), h.pointY(i).toFloat(), 2.6f, stop)
            }
            is Orbiter -> {
                c.drawCircle(h.cx.toFloat(), h.cy.toFloat(), h.radii.last().toFloat(), rail)
                if (h.hubRadius <= 0) c.drawCircle(h.cx.toFloat(), h.cy.toFloat(), h.radii.first().toFloat(), rail)
            }
            is Beam -> if (h.sweepPeriod > 0) {
                val sx = h.sweepX.toFloat()
                val sy = h.sweepY.toFloat()
                c.drawLine(h.x1.toFloat(), h.y1.toFloat(), h.x1.toFloat() + sx, h.y1.toFloat() + sy, rail)
                c.drawLine(h.x2.toFloat(), h.y2.toFloat(), h.x2.toFloat() + sx, h.y2.toFloat() + sy, rail)
            }
        }
        // Hatched strike zones under presses.
        val hatch = Theme.stroke(Theme.alpha(Theme.CYAN, 0.1f), 2.4f)
        for (cr in level.crushers) {
            val l = min(cr.x, cr.x + cr.dx).toFloat()
            val t = min(cr.y, cr.y + cr.dy).toFloat()
            val r = (max(cr.x, cr.x + cr.dx) + cr.w).toFloat()
            val b = (max(cr.y, cr.y + cr.dy) + cr.h).toFloat()
            c.save()
            c.clipRect(l + 2f, t + 2f, r - 2f, b - 2f)
            var x = l - (b - t)
            while (x < r) {
                c.drawLine(x, b, x + (b - t), t, hatch)
                x += 13f
            }
            c.restore()
        }
    }

    private fun bakeHints(c: Canvas) {
        val p = Theme.text(Theme.label, 0xFFB7C1D1.toInt(), 0.14f).apply {
            textSize = 15f
            textAlign = Paint.Align.CENTER
        }
        for (h in level.hints) c.drawText(h.text, h.x.toFloat(), h.y.toFloat() + 5.4f, p)
    }

    companion object {
        private const val BLACK = 0xFF000000.toInt()

        /** Small plan of a room for the room list: walls dark, floor light, goal and start marked. */
        fun thumbnail(level: Level, widthPx: Int, heightPx: Int, dimmed: Boolean): Bitmap {
            val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, heightPx), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val s = min(widthPx.toFloat() / level.w, heightPx.toFloat() / level.h)
            c.translate((widthPx - s * level.w) / 2, (heightPx - s * level.h) / 2)
            c.scale(s, s)
            val p = Theme.fill(if (dimmed) 0xFF1B212B.toInt() else 0xFF343F50.toInt())
            for (y in 0 until level.h) for (x in 0 until level.w) {
                if (!level.isSolid(x, y)) c.drawRect(x - 0.02f, y - 0.02f, x + 1.02f, y + 1.02f, p)
            }
            if (!dimmed) {
                fun zone(z: Zone, color: Int) {
                    p.color = color
                    c.drawRect(z.tx.toFloat(), z.ty.toFloat(), (z.tx + z.tw).toFloat(), (z.ty + z.th).toFloat(), p)
                }
                zone(level.bays[0], Theme.RED)
                for (i in 1 until level.bays.size) zone(level.bays[i], Theme.INDIGO)
                zone(level.exit, Theme.WHITE)
                p.color = Theme.AMBER
                for (q in level.cells) c.drawCircle((q.x / TILE).toFloat(), (q.y / TILE).toFloat(), 0.42f, p)
                for (q in level.keys) {
                    p.color = Theme.KEYS[q.color]
                    c.drawCircle((q.x / TILE).toFloat(), (q.y / TILE).toFloat(), 0.45f, p)
                }
                for (d in level.doors) {
                    p.color = Theme.alpha(Theme.KEYS[d.color], 0.7f)
                    c.drawRect(d.tx.toFloat(), d.ty.toFloat(), d.tx + 1f, d.ty + 1f, p)
                }
            }
            return bmp
        }

    }
}
