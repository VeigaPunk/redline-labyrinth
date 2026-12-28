package com.veigapunk.redline.audio

import com.veigapunk.redline.game.Sfx
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Renders every sound effect from scratch into mono float buffers. */
object Synth {
    /** Pitch steps for consecutive cells. */
    const val CELL_STEPS = 10
    private val PENTA = intArrayOf(0, 2, 4, 7, 9)

    fun hz(midi: Double) = 440.0 * 2.0.pow((midi - 69) / 12)

    /** Index: sfx id, except cells, which occupy [Sfx.COUNT] onwards, one buffer per pitch step. */
    fun renderAll(rate: Int): Array<FloatArray> = Array(Sfx.COUNT + CELL_STEPS) { i ->
        if (i >= Sfx.COUNT) cell(rate, i - Sfx.COUNT) else when (i) {
            Sfx.TAP -> tap(rate)
            Sfx.CELL -> cell(rate, 0)
            Sfx.KEY -> key(rate)
            Sfx.DOOR -> door(rate)
            Sfx.TELEPORT -> teleport(rate)
            Sfx.RELAY -> relay(rate)
            Sfx.DEATH -> death(rate)
            Sfx.GATE_OPEN -> gateOpen(rate)
            Sfx.GATE_LOCKED -> gateLocked(rate)
            Sfx.CLEAR -> clear(rate)
            else -> start(rate)
        }
    }

    private inline fun render(rate: Int, seconds: Double, f: (Double) -> Double): FloatArray {
        val n = (rate * seconds).toInt()
        val fade = rate / 200
        return FloatArray(n) { i ->
            val tail = min(1.0, (n - i).toDouble() / fade)
            (f(i.toDouble() / rate) * tail).toFloat()
        }
    }

    /** Struck tone: sine with a decaying second and third partial. */
    private fun bell(t: Double, f: Double, decay: Double): Double {
        if (t < 0) return 0.0
        val attack = min(1.0, t * 400)
        val w = 2 * PI * f * t
        return attack * exp(-t * decay) * (sin(w) + 0.35 * exp(-t * decay * 2) * sin(2.0 * w) + 0.14 * exp(-t * decay * 4) * sin(3.01 * w))
    }

    private class Noise(private var seed: Int = 0x1234567) {
        private var low = 0.0
        fun white(): Double {
            seed = seed xor (seed shl 13)
            seed = seed xor (seed ushr 17)
            seed = seed xor (seed shl 5)
            return seed / 2147483648.0
        }

        /** One-pole low-passed noise; [k] is the filter coefficient, 0 to 1. */
        fun soft(k: Double): Double {
            low += (white() - low) * k
            return low
        }
    }

    private fun tap(r: Int) = render(r, 0.06) { t -> 0.35 * exp(-t * 90) * sin(2 * PI * 1150 * t * (1 - t * 2)) }

    private fun cell(r: Int, step: Int): FloatArray {
        val note = 76.0 + PENTA[step % 5] + 12 * (step / 5)
        return render(r, 0.42) { t -> 0.34 * (bell(t, hz(note), 9.0) + 0.8 * bell(t - 0.055, hz(note + 7), 10.0)) }
    }

    private fun key(r: Int) = render(r, 0.6) { t ->
        0.27 * (bell(t, hz(71.0), 10.0) + bell(t - 0.07, hz(78.0), 9.0) + bell(t - 0.14, hz(83.0), 7.0))
    }

    private fun door(r: Int): FloatArray {
        val n = Noise()
        var phase = 0.0
        return render(r, 0.42) { t ->
            phase += 2 * PI * (58 + 60 * exp(-t * 22)) / r
            val slide = n.soft(0.05 + 0.12 * t) * 1.6 * sin(PI * min(1.0, t / 0.34))
            val thunk = sin(phase) * (exp(-t * 26) + 0.8 * if (t > 0.3) exp(-(t - 0.3) * 40) else 0.0)
            0.5 * slide + 0.55 * thunk
        }
    }

    private fun teleport(r: Int): FloatArray {
        var a = 0.0
        var b = 0.0
        return render(r, 0.38) { t ->
            val f = 320 * 2.0.pow(2.4 * t / 0.38)
            a += 2 * PI * f / r
            b += 2 * PI * f * 1.503 / r
            0.3 * sin(PI * min(1.0, t / 0.36)) * (sin(a) + 0.5 * sin(b + 2 * sin(a * 0.5)))
        }
    }

    private fun relay(r: Int) = render(r, 0.95) { t ->
        0.24 * (bell(t, hz(62.0), 4.5) + bell(t - 0.02, hz(69.0), 4.5) + 0.7 * bell(t - 0.12, hz(74.0), 5.0))
    }

    private fun death(r: Int): FloatArray {
        val n = Noise(77)
        var phase = 0.0
        return render(r, 0.42) { t ->
            phase += 2 * PI * (46 + 260 * exp(-t * 16)) / r
            val crack = n.soft(0.55 * exp(-t * 9) + 0.03) * exp(-t * 11)
            0.6 * crack + 0.5 * exp(-t * 9) * sin(phase + 0.9 * sin(phase * 0.5))
        }
    }

    private fun gateOpen(r: Int) = render(r, 1.15) { t ->
        val swell = min(1.0, t * 7)
        0.2 * swell * (bell(t, hz(67.0), 3.2) + bell(t - 0.06, hz(74.0), 3.2) + bell(t - 0.12, hz(79.0), 3.4) + 0.8 * bell(t - 0.18, hz(86.0), 4.0))
    }

    private fun gateLocked(r: Int) = render(r, 0.26) { t ->
        val on = t < 0.09 || t in 0.13..0.22
        val w = 2 * PI * 118 * t
        if (on) 0.26 * (sin(w) + 0.4 * sin(3 * w) + 0.2 * sin(5 * w)) else 0.0
    }

    private fun clear(r: Int): FloatArray {
        val notes = doubleArrayOf(62.0, 69.0, 74.0, 78.0, 81.0, 86.0)
        return render(r, 1.7) { t ->
            var s = 0.0
            for (i in notes.indices) s += bell(t - i * 0.075, hz(notes[i]), if (i == notes.size - 1) 2.6 else 3.6)
            0.2 * s
        }
    }

    private fun start(r: Int) = render(r, 0.3) { t -> 0.16 * (bell(t, hz(62.0), 14.0) + bell(t - 0.05, hz(69.0), 14.0)) }
}
