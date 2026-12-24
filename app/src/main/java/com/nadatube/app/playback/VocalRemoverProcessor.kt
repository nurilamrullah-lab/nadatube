package com.nadatube.app.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * ExoPlayer stage running [VocalRemoverDsp] on decoded stereo PCM. It stays configured for every
 * stereo 16-bit/float stream so [enabled] can flip mid-song without rebuilding the audio sink; while
 * off (after the fade-out) buffers are copied byte for byte, so playback is exactly as without it.
 * Other layouts (mono, multichannel) are left to the sink untouched.
 */
class VocalRemoverProcessor : BaseAudioProcessor() {
    /** Written from the main thread, read on the playback thread. */
    @Volatile var enabled = false

    private var dsp: VocalRemoverDsp? = null
    private var currentRate = 0
    private var scratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val supported = inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        return if (supported) inputAudioFormat else AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val d = dsp
        if (d == null) {
            out.put(inputBuffer).flip()
            return
        }
        d.enabled = enabled
        if (d.isBypassed) {
            out.put(inputBuffer).flip()
            return
        }
        val src = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            val count = size / 4
            val s = samples(count)
            for (i in 0 until count) s[i] = src.getFloat()
            d.process(s, count / 2)
            for (i in 0 until count) out.putFloat(s[i])
        } else {
            val count = size / 2
            val s = samples(count)
            for (i in 0 until count) s[i] = src.getShort() / 32768f
            d.process(s, count / 2)
            for (i in 0 until count) out.putShort(toPcm16(s[i]))
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    override fun onFlush() {
        val format = inputAudioFormat
        val current = dsp
        dsp = when {
            !isActive -> null
            current != null && format.sampleRate == currentRate -> current.also { it.flush() }
            else -> VocalRemoverDsp(format.sampleRate).also { currentRate = format.sampleRate }
        }
    }

    override fun onReset() {
        dsp = null
        currentRate = 0
        scratch = FloatArray(0)
    }

    private fun samples(count: Int): FloatArray {
        if (scratch.size < count) scratch = FloatArray(count)
        return scratch
    }

    companion object {
        fun toPcm16(v: Float): Short = (v * 32767f).let { if (it >= 0) it + 0.5f else it - 0.5f }.toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}
