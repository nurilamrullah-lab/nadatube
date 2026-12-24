package com.nadatube.app.playback

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Karaoke vocal remover on interleaved stereo float samples (-1..1), the classic mid/side trick:
 * lead vocals are usually mixed dead centre, so they live in mid = (L+R)/2 while wide instruments
 * also live in side = (L-R)/2. The mid channel is removed above ~[BASS_HZ] (bass and kick are
 * centred too and are kept), leaving side plus low mid.
 *
 * Guards:
 * - Near-mono material (side much quieter than mid) cannot be separated; removal fades out so such
 *   songs stay audible instead of going silent.
 * - Makeup gain (at most [MAX_MAKEUP]) brings the thinner result back towards the original loudness,
 *   followed by a peak limiter so it never clips.
 * - Switching on/off ramps over [RAMP_S]; once fully off, [isBypassed] is true and callers can pass the
 *   original samples through untouched.
 */
class VocalRemoverDsp(sampleRateHz: Int) {
    /** Target state; the audible change ramps in/out smoothly. */
    @Volatile var enabled = false

    private val rate = sampleRateHz.coerceAtLeast(8_000).toFloat()
    private val bassCoef = onePole(rate, BASS_HZ)
    private val envCoef = timeConstant(rate, ENVELOPE_S)
    private val removalCoef = timeConstant(rate, REMOVAL_S)
    private val makeupCoef = timeConstant(rate, MAKEUP_S)
    private val releaseCoef = timeConstant(rate, LIMITER_RELEASE_S)
    private val wetStep = 1f / (RAMP_S * rate)

    private var wet = 0f
    private var bass1 = 0f
    private var bass2 = 0f
    private var midPow = 0f
    private var sidePow = 0f
    private var inPow = 0f
    private var outPow = 0f
    private var removal = 0f
    private var makeup = 1f
    private var limiter = 1f

    /** Fully off: output would equal input, so the processor may skip [process]. */
    val isBypassed: Boolean get() = !enabled && wet == 0f

    /** Current removal amount (0 = untouched, 1 = centre fully removed); for tests and diagnostics. */
    val removalAmount: Float get() = removal

    /**
     * Discontinuity (seek, next song): drops filter memory but keeps the learned removal/makeup, so
     * vocals don't leak back in for a moment after every seek.
     */
    fun flush() {
        bass1 = 0f; bass2 = 0f
        limiter = 1f
    }

    /** Processes [frames] stereo frames of [samples] (L, R, L, R…) in place. */
    fun process(samples: FloatArray, frames: Int) {
        val target = if (enabled) 1f else 0f
        for (f in 0 until frames) {
            val li = f * 2
            val l = samples[li]
            val r = samples[li + 1]
            val mid = 0.5f * (l + r)
            val side = 0.5f * (l - r)

            // Two cascaded one-pole low-passes: the centred bass that is kept.
            bass1 += bassCoef * (mid - bass1)
            bass2 += bassCoef * (bass1 - bass2)

            midPow += envCoef * (mid * mid - midPow)
            sidePow += envCoef * (side * side - sidePow)
            inPow += envCoef * (0.5f * (l * l + r * r) - inPow)

            // Hold the estimate through silence so it doesn't fall back to "mono" between songs/sections.
            if (midPow + sidePow > SILENCE_POW) {
                val width = sqrt(sidePow / (midPow + EPS))
                val targetRemoval = ((width - MONO_WIDTH) / (STEREO_WIDTH - MONO_WIDTH)).coerceIn(0f, 1f)
                removal += removalCoef * (targetRemoval - removal)
            }

            val keptMid = bass2 + (1f - removal) * (mid - bass2)
            var pl = keptMid + side
            var pr = keptMid - side

            outPow += envCoef * (0.5f * (pl * pl + pr * pr) - outPow)
            val targetMakeup = if (outPow > SILENCE_POW) sqrt(inPow / (outPow + EPS)).coerceIn(1f, MAX_MAKEUP) else makeup
            makeup += makeupCoef * (targetMakeup - makeup)
            pl *= makeup
            pr *= makeup

            var ol = l + wet * (pl - l)
            var or = r + wet * (pr - r)

            val peak = maxOf(abs(ol), abs(or))
            if (peak * limiter > CEILING) limiter = CEILING / peak else limiter += releaseCoef * (1f - limiter)
            ol = (ol * limiter).coerceIn(-1f, 1f)
            or = (or * limiter).coerceIn(-1f, 1f)

            samples[li] = ol
            samples[li + 1] = or

            if (wet != target) wet = if (wet < target) minOf(target, wet + wetStep) else maxOf(target, wet - wetStep)
        }
    }

    companion object {
        /** Centre content below this stays (bass, kick). */
        const val BASS_HZ = 120f

        /** side/mid RMS ratio at or below which a song is treated as mono (no removal). */
        const val MONO_WIDTH = 0.03f

        /** side/mid RMS ratio from which the centre is removed fully. */
        const val STEREO_WIDTH = 0.10f

        /** Most loudness makeup applied to the thinner karaoke mix (~+8 dB). */
        const val MAX_MAKEUP = 2.5f

        /** Peak ceiling of the limiter. */
        const val CEILING = 0.97f

        const val RAMP_S = 0.08f
        private const val ENVELOPE_S = 0.3f
        private const val REMOVAL_S = 0.15f
        private const val MAKEUP_S = 1.0f
        private const val LIMITER_RELEASE_S = 0.25f
        private const val SILENCE_POW = 1e-6f // about -60 dBFS
        private const val EPS = 1e-12f

        private fun onePole(rate: Float, hz: Float) = (1.0 - exp(-2.0 * Math.PI * hz / rate)).toFloat()
        private fun timeConstant(rate: Float, seconds: Float) = (1.0 - exp(-1.0 / (seconds * rate))).toFloat()
    }
}
