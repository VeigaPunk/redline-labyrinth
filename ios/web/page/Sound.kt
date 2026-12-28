/** The page's audio output, in place of Android's AudioTrack and SoundPool. */
package web

object Sound {
    const val RATE = 44100

    /** Runs at the rate the games synthesise at, so that buffers played back to back join without a click. */
    val context: dynamic by lazy { make() }
    /** Everything goes through here. */
    val out: dynamic by lazy {
        val gain = context.createGain()
        gain.connect(context.destination)
        gain
    }

    private fun make(): dynamic {
        val options = js("({ latencyHint: 'interactive' })")
        options.sampleRate = RATE
        val type = window.AudioContext
        return js("new type(options)")
    }

    /** iOS starts a page's sound at the latest with the first touch. */
    fun unlock() {
        if (context.state != "running") context.resume()
    }

    fun suspend() { context.suspend() }
    fun resume() { context.resume() }

    val now: Double get() = context.currentTime.unsafeCast<Double>()

    /** [context] time that is being heard at [ms] of the page's clock. */
    fun heardAt(ms: Double): Double {
        val stamp = context.getOutputTimestamp?.call(context)
        if (stamp != undefined && stamp.performanceTime > 0) {
            val at = stamp.contextTime.unsafeCast<Double>() + (ms - stamp.performanceTime.unsafeCast<Double>()) / 1000
            if (at > now - 1 && at < now + 1) return at
        }
        val delay = context.outputLatency ?: context.baseLatency ?: 0.03
        return now - delay.unsafeCast<Double>() + (ms - window.performance.now().unsafeCast<Double>()) / 1000
    }

    fun mono(pcm: FloatArray, rate: Int = RATE): dynamic {
        val buffer = context.createBuffer(1, pcm.size, rate)
        buffer.copyToChannel(pcm, 0)
        return buffer
    }

    fun mono(pcm: ShortArray, rate: Int = RATE): dynamic = mono(FloatArray(pcm.size) { pcm[it] / 32768f }, rate)

    /** A stereo buffer from interleaved samples. */
    fun stereo(pcm: ShortArray): dynamic {
        val frames = pcm.size / 2
        val buffer = context.createBuffer(2, frames, RATE)
        val left = buffer.getChannelData(0).unsafeCast<FloatArray>()
        val right = buffer.getChannelData(1).unsafeCast<FloatArray>()
        for (i in 0 until frames) {
            left[i] = pcm[i * 2] / 32768f
            right[i] = pcm[i * 2 + 1] / 32768f
        }
        return buffer
    }

    fun gain(level: Float, to: dynamic = out): dynamic {
        val gain = context.createGain()
        gain.gain.value = level
        gain.connect(to)
        return gain
    }

    /** Plays [buffer] once, now. */
    fun play(buffer: dynamic, left: Float, right: Float = left, rate: Float = 1f) {
        if (context.state != "running") return
        val source = context.createBufferSource()
        source.buffer = buffer
        source.playbackRate.value = rate
        if (left == right) source.connect(gain(left)) else {
            val merge = context.createChannelMerger(2)
            merge.connect(out)
            for ((side, level) in arrayOf(0 to left, 1 to right)) {
                val gain = context.createGain()
                gain.gain.value = level
                gain.connect(merge, 0, side)
                source.connect(gain)
            }
        }
        source.start()
    }
}

/**
 * An endless synthesised score: [fill] writes the next frames of left and right, and is called as long as [wanted].
 * A quarter of a second is kept queued.
 */
class Stream(private val wanted: () -> Boolean, private val fill: (left: FloatArray, right: FloatArray) -> Unit) {
    private var until = 0.0

    init {
        window.setInterval({ pump() }, 40)
    }

    private fun pump() {
        if (Sound.context.state != "running") return
        if (until < Sound.now) until = Sound.now + 0.03
        while (until < Sound.now + 0.25 && wanted()) {
            val buffer = Sound.context.createBuffer(2, FRAMES, Sound.RATE)
            fill(buffer.getChannelData(0).unsafeCast<FloatArray>(), buffer.getChannelData(1).unsafeCast<FloatArray>())
            val source = Sound.context.createBufferSource()
            source.buffer = buffer
            source.connect(Sound.out)
            source.start(until)
            until += FRAMES.toDouble() / Sound.RATE
        }
    }

    companion object { const val FRAMES = 2048 }
}
