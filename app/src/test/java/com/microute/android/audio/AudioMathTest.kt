package com.microute.android.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioMathTest {

    @Test
    fun analyzePcm16_silenceReturnsFloorAndZeroNormalized() {
        val m = AudioMath.analyzePcm16(ShortArray(512), 512)
        assertEquals(0f, m.rms, 0.0001f)
        assertEquals(0f, m.peak, 0.0001f)
        assertEquals(-96f, m.peakDbfs, 0.01f)
        assertEquals(0f, m.normalizedLevel, 0.0001f)
    }

    @Test
    fun analyzePcm16_fullScaleReturnsHighLevel() {
        val buf = ShortArray(256) { if (it % 2 == 0) 32767 else -32767 }
        val m = AudioMath.analyzePcm16(buf, buf.size)
        assertTrue(m.rms > 0.99f)
        assertTrue(m.peakDbfs > -0.1f)
        assertEquals(1f, m.normalizedLevel, 0.001f)
    }

    @Test
    fun appendWaveformPoint_capsAtMaxPointsAndKeepsRecent() {
        val start = (1..64).map { it / 64f }
        val next = AudioMath.appendWaveformPoint(start, 0.5f, maxPoints = 64)
        assertEquals(64, next.size)
        assertEquals(0.5f, next.last(), 0.0001f)
        assertEquals(2f / 64f, next.first(), 0.0001f)
    }

    @Test
    fun shouldShowSilenceWarning_requiresThresholdAndDuration() {
        assertFalse(AudioMath.shouldShowSilenceWarning(rms = 0.001f, consecutiveSilentMs = 1_000L))
        assertTrue(AudioMath.shouldShowSilenceWarning(rms = 0.001f, consecutiveSilentMs = 1_500L))
        assertFalse(AudioMath.shouldShowSilenceWarning(rms = 0.05f, consecutiveSilentMs = 3_000L))
    }
}
