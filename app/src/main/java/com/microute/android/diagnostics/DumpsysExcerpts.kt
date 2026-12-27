package com.microute.android.diagnostics

/**
 * Extracts routing-relevant excerpts from raw dumpsys outputs so the Diagnostics screen
 * and exported TXT/JSON stay readable and bounded.
 */
object DumpsysExcerpts {

    fun extractAudio(raw: String, maxLines: Int = 80): String = extractLines(
        raw = raw,
        maxLines = maxLines,
        includeLine = { line ->
            line.contains("Requested mode") ||
                line.contains("Actual mode") ||
                line.contains("Mode owner") ||
                line.contains("Audio mode:") ||
                line.contains("mAudioModeOwner") ||
                line.contains("communication device:", ignoreCase = true) ||
                line.contains("Preferred devices for capture preset") ||
                line.contains("capturePreset:") ||
                line.contains("preset:") ||
                line.contains("RecordActivityMonitor") ||
                line.contains("riid ") ||
                line.contains("session:") ||
                line.contains("rec update") ||
                line.contains("rec start") ||
                line.contains("rec stop") ||
                line.contains("setPreferredDevicesForCapturePreset") ||
                line.contains("clearPreferredDevicesForCapturePreset") ||
                line.contains("mMicrophoneMute")
        },
    )

    fun extractAudioPolicy(raw: String, maxLines: Int = 100): String {
        val lines = raw.lines()
        val picked = mutableListOf<String>()
        var keepBlockLines = 0
        for (line in lines) {
            val trimmed = line.trim()
            val startsBlock = trimmed.startsWith("Phone state:") ||
                trimmed.startsWith("Force use for") ||
                trimmed.startsWith("Available input devices") ||
                trimmed.startsWith("Available output devices") ||
                trimmed.startsWith("Inputs (") ||
                trimmed.startsWith("Audio Patches (")
            if (startsBlock) {
                picked.add(line)
                keepBlockLines = when {
                    trimmed.startsWith("Inputs (") -> 18
                    trimmed.startsWith("Audio Patches (") -> 24
                    trimmed.startsWith("Available input devices") -> 2
                    else -> 0
                }
                continue
            }
            if (keepBlockLines > 0) {
                picked.add(line)
                keepBlockLines--
                continue
            }
            if (line.contains("AUDIO_DEVICE_IN_") || line.contains("AUDIO_DEVICE_OUT_USB") ||
                line.contains("AUDIO_DEVICE_OUT_WIRED") || line.contains("Source: AUDIO_SOURCE_")
            ) {
                picked.add(line)
            }
            if (picked.size >= maxLines) break
        }
        return picked.take(maxLines).joinToString("\n")
    }

    fun extractAudioFlinger(raw: String, maxLines: Int = 80): String = extractLines(
        raw = raw,
        maxLines = maxLines,
        includeLine = { line ->
            val trimmed = line.trim()
            trimmed.startsWith("Input thread ") ||
                trimmed.startsWith("Output thread ") ||
                trimmed.startsWith("I/O handle:") ||
                trimmed.startsWith("Input device:") ||
                trimmed.startsWith("Output devices:") ||
                line.contains("CFG_EVENT_CREATE_AUDIO_PATCH") ||
                line.contains("AUDIO_DEVICE_IN_")
        },
    )

    private fun extractLines(
        raw: String,
        maxLines: Int,
        includeLine: (String) -> Boolean,
    ): String {
        if (raw.isBlank()) return ""
        val matches = raw.lineSequence().filter(includeLine).toList()
        if (matches.size <= maxLines) return matches.joinToString("\n")
        return matches.takeLast(maxLines).joinToString("\n")
    }
}
