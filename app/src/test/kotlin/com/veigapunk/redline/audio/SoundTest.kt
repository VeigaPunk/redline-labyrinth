package com.veigapunk.redline.audio

import com.veigapunk.redline.game.Sfx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class SoundTest {
    private val rate = 48000

    @Test
    fun effectsAreAudibleCleanAndDistinct() {
        val all = Synth.renderAll(rate)
        assertEquals(Sfx.COUNT + Synth.CELL_STEPS, all.size)
        val report = StringBuilder()
        all.forEachIndexed { i, b ->
            val peak = b.maxOf { abs(it) }
            report.append("sfx $i  ${b.size * 1000 / rate} ms  peak %.2f  rms %.3f\n".format(peak, rms(b)))
            assertTrue("sfx $i silent", peak > 0.08f)
            assertTrue("sfx $i too hot: $peak", peak < 1f)
            assertTrue("sfx $i ends with a click", abs(b.last()) < 0.01f)
        }
        val gap = FloatArray(rate / 4)
        wav("sfx", all.fold(FloatArray(0)) { a, b -> a + b + gap }, 1)
        File("build/reports/sound.txt").writeText(report.toString())
    }

    @Test
    fun everyChapterScoreStaysQuietAndSteady() {
        val levels = ArrayList<Float>()
        for (ch in 0 until 6) {
            val s = Score(rate)
            s.select(ch, 1f)
            val out = FloatArray(rate * 2 * 20)
            val block = FloatArray(512)
            var at = 0
            while (at + 512 <= out.size) {
                block.fill(0f)
                s.mix(block, 256, 1f)
                block.copyInto(out, at)
                at += 512
            }
            assertTrue(out.all { it.isFinite() })
            val peak = out.maxOf { abs(it) }
            assertTrue("chapter ${ch + 1} peak $peak", peak in 0.08f..0.75f)
            levels += rms(out.copyOfRange(rate * 6, out.size))
            wav("score-${ch + 1}", out, 2)
        }
        File("build/reports").mkdirs()
        File("build/reports/score.txt").writeText(levels.joinToString("\n") { "rms %.4f".format(it) })
        assertTrue("chapters should be equally loud: $levels", levels.max() < levels.min() * 2f)
    }

    private fun rms(b: FloatArray) = sqrt(b.sumOf { (it * it).toDouble() } / b.size).toFloat()

    private fun wav(name: String, data: FloatArray, channels: Int) {
        val bytes = ByteArrayOutputStream()
        val d = DataOutputStream(bytes)
        fun i32(v: Int) = d.writeInt(Integer.reverseBytes(v))
        fun i16(v: Int) = d.writeShort(java.lang.Short.reverseBytes(v.toShort()).toInt())
        d.writeBytes("RIFF"); i32(36 + data.size * 2); d.writeBytes("WAVEfmt "); i32(16)
        i16(1); i16(channels); i32(rate); i32(rate * channels * 2); i16(channels * 2); i16(16)
        d.writeBytes("data"); i32(data.size * 2)
        for (v in data) i16((v.coerceIn(-1f, 1f) * 32000).toInt())
        File("build/audio").mkdirs()
        File("build/audio/$name.wav").writeBytes(bytes.toByteArray())
    }
}
