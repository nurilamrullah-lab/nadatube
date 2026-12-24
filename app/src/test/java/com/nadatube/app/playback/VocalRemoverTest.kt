package com.nadatube.app.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class VocalRemoverTest {
    private val rate = 48_000

    /** Interleaved stereo: [center] on both channels, [side] in opposite phase (a wide instrument). */
    private fun signal(seconds: Double, center: (Double) -> Double, side: (Double) -> Double = { 0.0 }): FloatArray {
        val frames = (seconds * rate).toInt()
        return FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / rate
            val c = center(t)
            val s = side(t)
            (if (i % 2 == 0) c + s else c - s).toFloat()
        }
    }

    private fun tone(hz: Double, amp: Double): (Double) -> Double = { t -> amp * sin(2 * PI * hz * t) }

    /** Amplitude of [hz] in [channel] over the last [frames] frames (Goertzel). */
    private fun amplitude(samples: FloatArray, channel: Int, hz: Double, frames: Int = rate / 2): Double {
        val total = samples.size / 2
        val w = 2 * PI * hz / rate
        val k = 2 * cos(w)
        var s1 = 0.0
        var s2 = 0.0
        for (f in total - frames until total) {
            val s0 = samples[f * 2 + channel] + k * s1 - s2
            s2 = s1
            s1 = s0
        }
        val power = s1 * s1 + s2 * s2 - k * s1 * s2
        return 2 * sqrt(power) / frames
    }

    private fun process(samples: FloatArray, enabled: Boolean = true): VocalRemoverDsp {
        val dsp = VocalRemoverDsp(rate).also { it.enabled = enabled }
        dsp.process(samples, samples.size / 2)
        return dsp
    }

    @Test
    fun `pure centre content in a stereo mix is strongly attenuated, the wide part passes`() {
        val s = signal(2.0, center = tone(1_000.0, 0.5), side = tone(3_000.0, 0.3))
        process(s)
        for (ch in 0..1) {
            val vocal = amplitude(s, ch, 1_000.0)
            val wide = amplitude(s, ch, 3_000.0)
            assertTrue("centre tone should be ≥ 26 dB down, was $vocal", vocal < 0.5 * 0.05)
            assertTrue("wide tone should stay at least as loud, was $wide", wide >= 0.3)
        }
    }

    @Test
    fun `centred bass is kept`() {
        val s = signal(2.0, center = { t -> tone(60.0, 0.4)(t) + tone(1_000.0, 0.4)(t) }, side = tone(3_000.0, 0.2))
        process(s)
        assertTrue(amplitude(s, 0, 60.0) > 0.25)
        assertTrue(amplitude(s, 0, 1_000.0) < 0.04)
    }

    @Test
    fun `mono songs stay audible instead of going silent`() {
        val s = signal(2.0, center = tone(1_000.0, 0.5))
        val dsp = process(s)
        assertEquals(0.5, amplitude(s, 0, 1_000.0), 0.03)
        assertEquals(0.5, amplitude(s, 1, 1_000.0), 0.03)
        assertTrue(dsp.removalAmount < 0.05f)
    }

    @Test
    fun `wide-only stereo passes essentially unchanged`() {
        val s = signal(2.0, center = { 0.0 }, side = tone(3_000.0, 0.3))
        process(s)
        assertEquals(0.3, amplitude(s, 0, 3_000.0), 0.02)
        assertEquals(0.3, amplitude(s, 1, 3_000.0), 0.02)
    }

    @Test
    fun `loud material never clips`() {
        // Full-scale wide content: makeup gain would push it past 1 without the limiter.
        val s = signal(2.0, center = tone(1_000.0, 0.45), side = { t -> 0.5 * sin(2 * PI * 220 * t) + 0.05 * sin(2 * PI * 5_000 * t) })
        process(s)
        val peak = s.maxOf { abs(it) }
        assertTrue("peak $peak", peak <= VocalRemoverDsp.CEILING + 1e-4f)
    }

    @Test
    fun `switching off ramps out and then bypasses`() {
        val dsp = VocalRemoverDsp(rate).also { it.enabled = true }
        val s = signal(1.0, center = tone(1_000.0, 0.5), side = tone(3_000.0, 0.3))
        dsp.process(s, s.size / 2)
        assertFalse(dsp.isBypassed)
        dsp.enabled = false
        val tail = signal(0.2, center = tone(1_000.0, 0.5), side = tone(3_000.0, 0.3))
        dsp.process(tail, tail.size / 2)
        assertTrue(dsp.isBypassed) // 80 ms ramp < 200 ms
    }

    // ---------------------------------------------------------------- Media3 processor

    private fun pcm16(samples: FloatArray): ByteBuffer {
        val b = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach { b.putShort(VocalRemoverProcessor.toPcm16(it)) }
        b.flip()
        return b
    }

    private fun bytes(b: ByteBuffer): ByteArray = ByteArray(b.remaining()).also { b.duplicate().get(it) }

    private fun stereoProcessor(): VocalRemoverProcessor = VocalRemoverProcessor().apply {
        configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        flush()
    }

    private fun run(p: VocalRemoverProcessor, input: ByteBuffer): ByteArray {
        p.queueInput(input)
        return bytes(p.output)
    }

    @Test
    fun `processor off is bit-exact pass-through`() {
        val p = stereoProcessor()
        assertTrue(p.isActive) // stays in the chain so it can be switched on mid-song
        val input = pcm16(signal(0.5, center = tone(1_000.0, 0.5), side = tone(3_000.0, 0.3)))
        val expected = bytes(input)
        assertArrayEquals(expected, run(p, input))
        assertEquals(0, input.remaining())
    }

    @Test
    fun `processor can be switched on and off mid-stream without reconfiguring`() {
        val p = stereoProcessor()
        val chunk = { pcm16(signal(0.5, center = tone(1_000.0, 0.5), side = tone(3_000.0, 0.3))) }
        val original = bytes(chunk())
        assertArrayEquals(original, run(p, chunk()))

        p.enabled = true
        repeat(3) { run(p, chunk()) }
        val on = run(p, chunk())
        assertEquals(original.size, on.size)
        assertFalse(original.contentEquals(on))
        val onSamples = ByteBuffer.wrap(on).order(ByteOrder.nativeOrder()).asShortBuffer().let { sb -> FloatArray(sb.remaining()) { sb.get() / 32768f } }
        assertTrue(amplitude(onSamples, 0, 1_000.0, onSamples.size / 2) < 0.03)

        p.enabled = false
        run(p, chunk()) // fade-out
        assertArrayEquals(original, run(p, chunk()))
    }

    @Test
    fun `mono and multichannel streams are left alone`() {
        val mono = VocalRemoverProcessor().apply { configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT)) }
        assertFalse(mono.isActive)
        val surround = VocalRemoverProcessor().apply { configure(AudioProcessor.AudioFormat(rate, 6, C.ENCODING_PCM_16BIT)) }
        assertFalse(surround.isActive)
    }

    @Test
    fun `float stereo is supported too`() {
        val p = VocalRemoverProcessor().apply {
            configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
            flush()
            enabled = true
        }
        val s = signal(2.0, center = tone(1_000.0, 0.5), side = tone(3_000.0, 0.3))
        val input = ByteBuffer.allocateDirect(s.size * 4).order(ByteOrder.nativeOrder())
        s.forEach { input.putFloat(it) }
        input.flip()
        p.queueInput(input)
        val out = p.output.asFloatBuffer().let { fb -> FloatArray(fb.remaining()) { fb.get() } }
        assertTrue(amplitude(out, 0, 1_000.0) < 0.03)
        assertTrue(amplitude(out, 0, 3_000.0) >= 0.3)
    }
}
