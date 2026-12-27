package com.microute.android.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure math utilities for the in-memory Mic Test screen (level meter, waveform, silence check).
 */
object AudioMath {
    const val MIN_DBFS = -60f
    const val SILENCE_RMS_THRESHOLD = 0.008f
    const val SILENCE_TRIGGER_MS = 1_500L

    data class FrameMetrics(
        val rms: Float,
        val peak: Float,
        val peakDbfs: Float,
        val normalizedLevel: Float,
    )

    fun analyzePcm16(samples: ShortArray, count: Int): FrameMetrics {
        if (count <= 0) {
            return FrameMetrics(rms = 0f, peak = 0f, peakDbfs = -96f, normalizedLevel = 0f)
        }
        var sumSq = 0.0
        var maxAbs = 0
        val limit = minOf(count, samples.size)
        for (i in 0 until limit) {
            val s = samples[i].toInt()
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
            val n = s / 32768.0
            sumSq += n * n
        }
        val rms = sqrt(sumSq / limit).toFloat().coerceIn(0f, 1f)
        val peak = (maxAbs / 32768.0f).coerceIn(0f, 1f)
        val peakDbfs = if (peak <= 0.000016f) -96f else (20.0 * log10(peak.toDouble())).toFloat()
        val normalized = ((peakDbfs - MIN_DBFS) / -MIN_DBFS).coerceIn(0f, 1f)
        return FrameMetrics(
            rms = rms,
            peak = peak,
            peakDbfs = max(-96f, peakDbfs),
            normalizedLevel = normalized,
        )
    }

    fun appendWaveformPoint(
        existing: List<Float>,
        value: Float,
        maxPoints: Int = 64,
    ): List<Float> {
        val clamped = value.coerceIn(0f, 1f)
        if (existing.size < maxPoints) {
            return existing + clamped
        }
        return existing.drop(existing.size - maxPoints + 1) + clamped
    }

    fun shouldShowSilenceWarning(
        rms: Float,
        consecutiveSilentMs: Long,
        threshold: Float = SILENCE_RMS_THRESHOLD,
        triggerMs: Long = SILENCE_TRIGGER_MS,
    ): Boolean {
        return rms < threshold && consecutiveSilentMs >= triggerMs
    }
}
