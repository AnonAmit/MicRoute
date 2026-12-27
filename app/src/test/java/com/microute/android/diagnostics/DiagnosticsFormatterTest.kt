package com.microute.android.diagnostics

import com.microute.android.model.ActiveRecordingInfo
import com.microute.android.model.AudioEndpointSummary
import com.microute.android.model.CapturePresets
import com.microute.android.model.DiagnosticsSnapshot
import com.microute.android.model.PresetRoute
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsFormatterTest {

    private val snapshot = DiagnosticsSnapshot(
        capturedAtIso = "2026-12-28T00:50:00Z",
        manufacturer = "Nothing",
        model = "A001",
        device = "Galaga",
        androidRelease = "16",
        sdkInt = 36,
        buildDisplay = "B4.1-260928-1137",
        shizukuStatus = "Ready",
        shizukuVersion = "13.6.0 · API 13",
        recordAudioGranted = true,
        audioMode = "MODE_NORMAL",
        micMuted = false,
        communicationDevice = "None",
        requestedRoute = "Built-in mic (bottom)",
        actualRoute = "AUDIO_DEVICE_IN_BUILTIN_MIC @:bottom (com.pubg.imobile, MIC)",
        activeRecordings = listOf(
            ActiveRecordingInfo("com.pubg.imobile", 10559, 196641, "MIC", "AUDIO_DEVICE_IN_BUILTIN_MIC", 15, "bottom", false),
        ),
        devices = listOf(
            AudioEndpointSummary(16, "input", 15, "Built-in mic", "bottom", "A001"),
        ),
        preferredPresets = listOf(
            PresetRoute(CapturePresets.MIC, 15, "bottom", "A001"),
        ),
        errors = listOf("quote \"test\"\nline2"),
        dumpsysAudioExcerpt = "capturePreset:1",
        dumpsysAudioPolicyExcerpt = "Devices: AUDIO_DEVICE_IN_BUILTIN_MIC, @:bottom",
        dumpsysAudioFlingerExcerpt = "Input device: 0x80000004",
    )

    @Test
    fun toPlainText_includesAllRequiredFields() {
        val txt = DiagnosticsFormatter.toPlainText(snapshot)
        assertTrue(txt.contains("Nothing A001 (Galaga)"))
        assertTrue(txt.contains("MODE_NORMAL"))
        assertTrue(txt.contains("com.pubg.imobile"))
        assertTrue(txt.contains("dumpsys media.audio_policy"))
        assertTrue(txt.contains("dumpsys media.audio_flinger"))
    }

    @Test
    fun toJson_escapesQuotesAndNewlinesCleanly() {
        val json = DiagnosticsFormatter.toJson(snapshot)
        assertTrue(json.startsWith("{"))
        assertTrue(json.trimEnd().endsWith("}"))
        assertTrue(json.contains("\"sdkInt\": 36"))
        assertTrue(json.contains("\"recordAudioGranted\": true"))
        assertTrue(json.contains("quote \\\"test\\\"\\nline2"))
        assertTrue(json.contains("\"dumpsysAudioFlinger\": \"Input device: 0x80000004\""))
    }
}
