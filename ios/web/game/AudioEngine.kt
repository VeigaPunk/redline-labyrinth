package com.veigapunk.redline.audio

import com.veigapunk.redline.game.AudioPort
import com.veigapunk.redline.game.Sfx
import web.Sound
import web.Stream
import web.window

/** Same sounds and same mix as the Android class of this name; the page plays them. */
class AudioEngine(private val otherAudio: () -> Boolean = { false }) : AudioPort {
    private var buffers: Array<dynamic>? = null
    private val score = Score(Sound.RATE)
    private var sfxGain = 0.8f
    private var musicGain = 0.6f
    private var yieldMusic = otherAudio()
    private var musicNow = 0f
    private val mix = FloatArray(Stream.FRAMES * 2)

    init {
        // Gentle saturation instead of hard clipping when sounds pile up. The curve spans -1.5 to 1.5.
        val shaper = Sound.context.createWaveShaper()
        shaper.curve = FloatArray(1025) { val x = (it - 512) / 512f * 1.5f; (x - x * x * x * 0.148f) * 32000f / 32768f }
        shaper.connect(Sound.context.destination)
        Sound.out.disconnect()
        Sound.out.gain.value = 1 / 1.5
        Sound.out.connect(shaper)
        // After the first frames, so that the title screen shows at once.
        window.setTimeout({ buffers = Synth.renderAll(Sound.RATE).map { Sound.mono(it) }.toTypedArray() }, 50)
        Stream({ musicGain > 0f || musicNow > 0f }, ::fill)
    }

    override fun play(sfx: Int, step: Int) {
        if (sfxGain <= 0f) return
        val index = if (sfx == Sfx.CELL) Sfx.COUNT + step.coerceIn(0, Synth.CELL_STEPS - 1) else sfx
        Sound.play(buffers?.get(index) ?: return, sfxGain)
    }

    override fun score(chapter: Int, intensity: Float) = score.select(chapter, intensity)

    override fun volumes(sfx: Float, music: Float) {
        sfxGain = sfx * sfx
        musicGain = music * music
    }

    private fun fill(left: FloatArray, right: FloatArray) {
        mix.fill(0f)
        score.mix(mix, left.size, 1f)
        yieldMusic = otherAudio()
        val to = if (yieldMusic) 0f else musicGain * 1.5f
        for (i in left.indices) {
            val g = musicNow + (to - musicNow) * i / left.size
            left[i] = mix[i * 2] * g
            right[i] = mix[i * 2 + 1] * g
        }
        musicNow = to
    }
}
