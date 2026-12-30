package com.veigapunk.redline.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.util.Log
import com.veigapunk.redline.game.AudioPort
import com.veigapunk.redline.game.Sfx
import java.util.concurrent.atomic.AtomicInteger

/**
 * Software mixer on its own thread: sound effect voices plus the generated score, streamed through one
 * AudioTrack. Runs only while the app is in the foreground, and fails silent if audio is unavailable.
 */
class AudioEngine(context: Context) : AudioPort {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val rate = (manager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000).coerceIn(22050, 48000)

    @Volatile
    private var buffers: Array<FloatArray>? = null
    private val score = Score(rate)

    @Volatile
    private var sfxGain = 0.8f

    @Volatile
    private var musicGain = 0.6f

    /** Lowered or silenced by the system through audio focus. */
    @Volatile
    private var focusGain = 1f

    /** Another app's music was already playing: keep ours out of the way. */
    @Volatile
    private var yieldMusic = false

    private val queue = IntArray(QUEUE)
    private val written = AtomicInteger(0)
    private var worker: Worker? = null
    private var focusRequest: AudioFocusRequest? = null
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var hasFocus = false
    private var active = false

    override fun play(sfx: Int, step: Int) {
        if (!active || sfxGain <= 0f) return
        val index = if (sfx == Sfx.CELL) Sfx.COUNT + step.coerceIn(0, Synth.CELL_STEPS - 1) else sfx
        // Single producer: only the UI thread enqueues.
        val w = written.get()
        queue[w and (QUEUE - 1)] = index
        written.set(w + 1)
    }

    override fun score(chapter: Int, intensity: Float) = score.select(chapter, intensity)

    override fun volumes(sfx: Float, music: Float) {
        val musicWasOff = musicGain <= 0f
        sfxGain = sfx * sfx
        musicGain = music * music
        // Turning Music back on is an explicit request to play over other music.
        if (music > 0f && musicWasOff) yieldMusic = false
        if (active) updateFocus()
    }

    fun resume() {
        if (active) return
        active = true
        focusGain = 1f
        yieldMusic = otherMusicPlaying()
        if (Build.VERSION.SDK_INT >= 26) {
            val cb = object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                    if (!active || !yieldMusic || otherMusicPlaying(configs)) return
                    yieldMusic = false
                    updateFocus()
                }
            }
            playbackCallback = cb
            manager?.registerAudioPlaybackCallback(cb, null)
        }
        updateFocus()
        worker = Worker().also { it.start() }
    }

    fun pause() {
        if (!active) return
        active = false
        if (Build.VERSION.SDK_INT >= 26) playbackCallback?.let { manager?.unregisterAudioPlaybackCallback(it) }
        playbackCallback = null
        worker?.live = false
        worker = null
        dropFocus()
    }

    // --- audio focus -----------------------------------------------------------------------------------

    private fun otherMusicPlaying(configs: List<AudioPlaybackConfiguration>? = null): Boolean {
        val m = manager ?: return false
        if (Build.VERSION.SDK_INT >= 26) {
            val list = configs ?: m.activePlaybackConfigurations
            return list.any {
                val a = it.audioAttributes
                // The list holds only players that are playing now.
                !(a.usage == AudioAttributes.USAGE_GAME && a.contentType == AudioAttributes.CONTENT_TYPE_SONIFICATION) &&
                    (a.usage == AudioAttributes.USAGE_MEDIA || a.contentType == AudioAttributes.CONTENT_TYPE_MUSIC)
            }
        }
        @Suppress("DEPRECATION")
        return m.isMusicActive
    }

    private val onFocus = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                focusGain = 1f
                yieldMusic = false
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> focusGain = 0.25f
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> focusGain = 0f
            AudioManager.AUDIOFOCUS_LOSS -> {
                focusGain = 0f
                hasFocus = false
            }
        }
    }

    private fun updateFocus() {
        val want = musicGain > 0f && !yieldMusic
        if (want && !hasFocus) takeFocus() else if (!want && hasFocus) dropFocus()
        if (!want) focusGain = 1f
    }

    private fun attributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun takeFocus() {
        val m = manager ?: return
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val r = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes())
                .setOnAudioFocusChangeListener(onFocus)
                .build().also { focusRequest = it }
            m.requestAudioFocus(r)
        } else {
            @Suppress("DEPRECATION")
            m.requestAudioFocus(onFocus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        // Denied, for example during a call: stay quiet rather than talk over it.
        focusGain = if (hasFocus) 1f else 0f
    }

    private fun dropFocus() {
        val m = manager ?: return
        if (!hasFocus) return
        hasFocus = false
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { m.abandonAudioFocusRequest(it) }
        else {
            @Suppress("DEPRECATION")
            m.abandonAudioFocus(onFocus)
        }
    }

    // --- mixer --------------------------------------------------------------------------------------------

    private inner class Worker : Thread("redline-audio") {
        @Volatile
        var live = true

        private val mix = FloatArray(FRAMES * 2)
        private val pcm = ShortArray(FRAMES * 2)
        private val voice = arrayOfNulls<FloatArray>(VOICES)
        private val at = IntArray(VOICES)
        private var nextVoice = 0
        private var read = written.get()
        private var sfxNow = 0f
        private var musicNow = 0f

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            var track: AudioTrack? = null
            try {
                val sounds = buffers ?: Synth.renderAll(rate).also { buffers = it }
                if (!live) return
                track = open()
                track.play()
                while (live) {
                    fill(sounds)
                    if (track.write(pcm, 0, pcm.size) < 0) break
                }
                // Short fade so leaving the app never clicks.
                fadeOut()
                fill(sounds)
                track.write(pcm, 0, pcm.size)
                track.stop()
            } catch (e: Exception) {
                Log.w("Redline", "Audio unavailable", e)
            } finally {
                try {
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }

        private var closing = false
        private fun fadeOut() {
            closing = true
        }

        private fun open(): AudioTrack {
            val format = AudioFormat.Builder()
                .setSampleRate(rate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()
            val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val size = maxOf(least, FRAMES * 4 * 3)
            if (Build.VERSION.SDK_INT < 26) {
                return AudioTrack(attributes(), format, size, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE)
            }
            return AudioTrack.Builder()
                .setAudioAttributes(attributes())
                .setAudioFormat(format)
                .setBufferSizeInBytes(size)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        }

        private fun fill(sounds: Array<FloatArray>) {
            val end = written.get()
            // After a stall, skip stale requests instead of playing them all at once.
            if (end - read > VOICES) read = end - VOICES
            while (read != end) {
                voice[nextVoice] = sounds[queue[read and (QUEUE - 1)]]
                at[nextVoice] = 0
                nextVoice = (nextVoice + 1) % VOICES
                read++
            }
            mix.fill(0f)
            val f = if (closing) 0f else focusGain
            val musicTo = if (yieldMusic) 0f else musicGain * f * 1.5f
            val musicFrom = musicNow
            if (musicFrom > 0.0005f || musicTo > 0.0005f) {
                // A worker that is fading out can overlap its successor for one buffer.
                synchronized(score) { score.mix(mix, FRAMES, 1f) }
                for (i in 0 until FRAMES) {
                    val g = musicFrom + (musicTo - musicFrom) * i / FRAMES
                    mix[i * 2] *= g
                    mix[i * 2 + 1] *= g
                }
            }
            musicNow = musicTo
            val sfxTo = sfxGain * f
            for (v in 0 until VOICES) {
                val b = voice[v] ?: continue
                val from = at[v]
                val n = minOf(FRAMES, b.size - from)
                for (i in 0 until n) {
                    val s = b[from + i] * (sfxNow + (sfxTo - sfxNow) * i / FRAMES)
                    mix[i * 2] += s
                    mix[i * 2 + 1] += s
                }
                at[v] = from + n
                if (at[v] >= b.size) voice[v] = null
            }
            sfxNow = sfxTo
            for (i in mix.indices) {
                // Gentle saturation instead of hard clipping when sounds pile up.
                val x = mix[i].coerceIn(-1.5f, 1.5f)
                pcm[i] = ((x - x * x * x * 0.148f) * 32000f).toInt().toShort()
            }
        }
    }

    companion object {
        private const val FRAMES = 256
        private const val VOICES = 12
        private const val QUEUE = 64
    }
}
