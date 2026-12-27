package com.microute.android.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DumpsysExcerptsTest {

    @Test
    fun extractAudio_keepsRoutingLinesAndDropsNoise() {
        val raw = """
            unrelated line
            - Actual mode = MODE_NORMAL
            capturePreset:1 devices:[AudioDeviceAttributes: role:input type:mic addr:bottom]
            noise 2
            12-28 00:38:32:659 setPreferredDevicesForCapturePreset source:1
        """.trimIndent()
        val out = DumpsysExcerpts.extractAudio(raw)
        assertTrue(out.contains("Actual mode = MODE_NORMAL"))
        assertTrue(out.contains("capturePreset:1"))
        assertFalse(out.contains("unrelated line"))
    }

    @Test
    fun extractAudioPolicy_keepsInputsBlock() {
        val raw = """
            header noise
             Phone state: AUDIO_MODE_NORMAL
             Inputs (1):
              1. Port ID: 100
                 Devices: AUDIO_DEVICE_IN_BUILTIN_MIC, @:bottom
        """.trimIndent()
        val out = DumpsysExcerpts.extractAudioPolicy(raw)
        assertTrue(out.contains("Phone state: AUDIO_MODE_NORMAL"))
        assertTrue(out.contains("AUDIO_DEVICE_IN_BUILTIN_MIC"))
        assertFalse(out.contains("header noise"))
    }
}
