package com.veigapunk.redline.audio

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * An endless quiet score: slow pads, a low pulse and a sparse echoing arpeggio picked by a small
 * deterministic generator. Each chapter has its own key, mode, tempo and chord walk.
 */
class Score(private val rate: Int) {
    private class Mood(val root: Int, val scale: IntArray, val chords: IntArray, val bpm: Double, val density: Int, val seed: Int)

    private val moods = arrayOf(
        Mood(45, DORIAN, intArrayOf(0, 0, 3, 4), 84.0, 5, 11),
        Mood(43, LYDIAN, intArrayOf(0, 1, 0, 4), 88.0, 6, 23),
        Mood(48, AEOLIAN, intArrayOf(0, 5, 3, 4), 92.0, 7, 37),
        Mood(41, DORIAN, intArrayOf(0, 2, 5, 3), 80.0, 5, 41),
        Mood(46, PHRYGIAN, intArrayOf(0, 1, 0, 5), 96.0, 7, 59),
        Mood(40, AEOLIAN, intArrayOf(0, 3, 5, 6), 100.0, 8, 71),
    )
    private var mood = moods[0]
    private var target = 0
    private var level = 0f
    private var swap = 1f

    @Volatile
    private var chapter = 0

    @Volatile
    private var wanted = 0f

    fun select(chapter: Int, intensity: Float) {
        this.chapter = chapter.coerceIn(0, moods.size - 1)
        wanted = intensity
    }

    private val table = FloatArray(SIZE + 1) { sin(2 * PI * it / SIZE).toFloat() }
    private fun osc(phase: Float): Float {
        val p = phase * SIZE
        val i = p.toInt()
        return table[i] + (table[i + 1] - table[i]) * (p - i)
    }

    // Pads: three notes, two slightly detuned oscillators each.
    private val padPhase = FloatArray(6)
    private val padInc = FloatArray(6)
    private val padGoal = FloatArray(6)
    private var bassPhase = 0f
    private var bassInc = 0f
    private var bassEnv = 0f
    private var lfo = 0f

    private val plPhase = FloatArray(VOICES)
    private val plInc = FloatArray(VOICES)
    private val plEnv = FloatArray(VOICES)
    private val plPan = FloatArray(VOICES)
    private var plNext = 0
    private var hat = 0f
    private var noise = 991

    private val echoL = FloatArray(rate)
    private val echoR = FloatArray(rate)
    private var echoAt = 0
    private var lowL = 0f
    private var lowR = 0f

    private var untilStep = 0
    private var step = 0
    private var rng = 1
    private val plDecay = 0.5f.pow(1f / (rate * 0.16f))
    private val bassDecay = 0.5f.pow(1f / (rate * 0.34f))
    private val hatDecay = 0.5f.pow(1f / (rate * 0.012f))

    init {
        enter(0)
    }

    private fun random(n: Int): Int {
        rng = rng * 1103515245 + 12345
        return (rng ushr 16 and 0x7FFF) % n
    }

    private fun note(degree: Int, octave: Int): Float {
        val s = mood.scale
        val d = Math.floorMod(degree, 7)
        val o = Math.floorDiv(degree, 7) + octave
        return (Synth.hz((mood.root + s[d] + 12 * o).toDouble()) / rate).toFloat()
    }

    private fun enter(ch: Int) {
        target = ch
        mood = moods[ch]
        rng = mood.seed
        step = 0
        untilStep = 0
        chord()
        for (i in 0 until 6) padInc[i] = padGoal[i]
    }

    private fun chord() {
        val c = mood.chords[step / 32 % mood.chords.size]
        val degrees = intArrayOf(c, c + 2, c + 4)
        for (i in 0 until 3) {
            val f = note(if (i > 0 && c > 3) degrees[i] - 7 else degrees[i], 1)
            padGoal[i * 2] = f * 1.0016f
            padGoal[i * 2 + 1] = f * 0.9984f
        }
        bassInc = note(c, if (c > 3) -1 else 0)
    }

    private fun advance() {
        if (step % 32 == 0) chord()
        val beat = step % 16
        if (beat == 0 || beat == 10 || (beat == 6 && level > 0.6f)) bassEnv = 1f
        // A sparse line: strong beats are likelier, and phrases leave air at the end.
        val chance = (if (beat % 4 == 0) 7 else if (beat % 2 == 0) mood.density else 2) - if (step % 64 >= 48) 3 else 0
        if (random(12) < chance) {
            val c = mood.chords[step / 32 % mood.chords.size]
            val pick = PICKS[random(PICKS.size)]
            plInc[plNext] = note(c + pick, 2)
            plPhase[plNext] = 0f
            plEnv[plNext] = if (beat % 4 == 0) 1f else 0.7f
            plPan[plNext] = 0.25f + random(100) / 200f
            plNext = (plNext + 1) % VOICES
        }
        if (beat % 4 == 2) hat = 1f else if (random(9) == 0) hat = 0.45f
        step++
    }

    /** Adds [frames] stereo frames into [out] (interleaved), scaled by [gain]. */
    fun mix(out: FloatArray, frames: Int, gain: Float) {
        val delay = (60.0 / mood.bpm * 0.75 * rate).toInt().coerceIn(1, rate - 1)
        val slew = 1f / (rate * 1.2f)
        for (i in 0 until frames) {
            // Chapter changes dip to silence, switch key, and come back.
            if (chapter != target) {
                swap -= 1f / (rate * 0.5f)
                if (swap <= 0f) {
                    swap = 0f
                    enter(chapter)
                }
            } else if (swap < 1f) swap = minOf(1f, swap + 1f / (rate * 1.2f))
            level += (wanted - level).coerceIn(-slew, slew)
            if (--untilStep <= 0) {
                advance()
                untilStep = (60.0 / mood.bpm / 4 * rate).toInt()
            }
            lfo += 0.07f / rate
            if (lfo >= 1f) lfo -= 1f
            val breathe = 0.75f + 0.25f * osc(lfo)

            var pl = 0f
            var pr = 0f
            for (v in 0 until 6) {
                padInc[v] += (padGoal[v] - padInc[v]) * 0.0002f
                var p = padPhase[v] + padInc[v]
                if (p >= 1f) p -= 1f
                padPhase[v] = p
                val s = osc(p)
                val w = s * (1f - 0.33f * s * s)
                if (v % 2 == 0) pl += w else pr += w
            }
            bassPhase += bassInc
            if (bassPhase >= 1f) bassPhase -= 1f
            bassEnv *= bassDecay
            val bass = osc(bassPhase) * bassEnv * (0.10f + 0.08f * level)

            var al = 0f
            var ar = 0f
            for (v in 0 until VOICES) {
                val e = plEnv[v]
                if (e < 0.0005f) continue
                var p = plPhase[v] + plInc[v]
                if (p >= 1f) p -= 1f
                plPhase[v] = p
                var p2 = p * 2f
                if (p2 >= 1f) p2 -= 1f
                val s = (osc(p) + 0.3f * e * osc(p2)) * e
                plEnv[v] = e * plDecay
                al += s * (1f - plPan[v])
                ar += s * plPan[v]
            }
            val arp = 0.055f + 0.06f * level
            al *= arp
            ar *= arp

            hat *= hatDecay
            noise = noise xor (noise shl 13); noise = noise xor (noise ushr 17); noise = noise xor (noise shl 5)
            val tick = noise / 2147483648f * hat * 0.018f * level

            var from = echoAt - delay
            if (from < 0) from += rate
            val el = echoL[from]
            val er = echoR[from]
            echoL[echoAt] = al + er * 0.42f
            echoR[echoAt] = ar + el * 0.42f
            if (++echoAt >= rate) echoAt = 0

            val k = 0.10f + 0.05f * level
            lowL += (pl * 0.034f * breathe - lowL) * k
            lowR += (pr * 0.034f * breathe - lowR) * k
            val g = gain * swap
            out[i * 2] += g * (lowL * 1.5f + bass + al + el * 0.6f + tick)
            out[i * 2 + 1] += g * (lowR * 1.5f + bass + ar + er * 0.6f + tick)
        }
    }

    companion object {
        private const val SIZE = 2048
        private const val VOICES = 8
        private val DORIAN = intArrayOf(0, 2, 3, 5, 7, 9, 10)
        private val LYDIAN = intArrayOf(0, 2, 4, 6, 7, 9, 11)
        private val AEOLIAN = intArrayOf(0, 2, 3, 5, 7, 8, 10)
        private val PHRYGIAN = intArrayOf(0, 1, 3, 5, 7, 8, 10)
        private val PICKS = intArrayOf(0, 2, 4, 4, 7, 9, 11, 1)
    }
}
