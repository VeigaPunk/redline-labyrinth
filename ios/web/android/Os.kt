@file:Suppress("unused")

package android.os

import android.content.host

object Build {
    object VERSION { const val SDK_INT = 26 }
    object VERSION_CODES { const val O = 26; const val S = 31 }
}

/** An iPhone has taps of three weights and two notices rather than lengths and strengths. */
class Vibrator {
    fun hasVibrator() = host != undefined
    fun hasAmplitudeControl() = true

    fun vibrate(effect: VibrationEffect) {
        host.haptic(effect.kind)
    }

    @Suppress("UNUSED_PARAMETER")
    fun vibrate(milliseconds: Long) = Unit
}

class VibratorManager { val defaultVibrator = Vibrator() }

class VibrationEffect private constructor(internal val kind: String) {
    companion object {
        const val DEFAULT_AMPLITUDE = -1
        const val EFFECT_TICK = 2

        fun createOneShot(milliseconds: Long, strength: Int) = VibrationEffect(
            if (strength >= 180 || milliseconds >= 60) "heavy" else if (strength >= 100) "medium" else "light")

        fun createPredefined(effect: Int) = VibrationEffect(if (effect == EFFECT_TICK) "light" else "medium")

        /** The games use patterns only for a death (it starts at full strength) and for a win. */
        @Suppress("UNUSED_PARAMETER")
        fun createWaveform(timings: LongArray, strengths: IntArray, repeat: Int) =
            VibrationEffect(if (strengths.first { it > 0 } >= 180) "death" else "victory")
    }
}
