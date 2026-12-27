package com.microute.android.diagnostics

import com.microute.android.model.CapturePresets
import com.microute.android.model.DiagnosticsSnapshot
import com.microute.android.routing.InputDeviceCatalog

/**
 * Pure Kotlin TXT and RFC 8259 JSON formatters for diagnostics export.
 */
object DiagnosticsFormatter {

    fun toPlainText(snapshot: DiagnosticsSnapshot): String = buildString {
        appendLine("MicRoute Diagnostics")
        appendLine("====================")
        appendLine("Captured: ${snapshot.capturedAtIso}")
        appendLine("Device: ${snapshot.manufacturer} ${snapshot.model} (${snapshot.device})")
        appendLine("Android: ${snapshot.androidRelease} (SDK ${snapshot.sdkInt}) / ${snapshot.buildDisplay}")
        appendLine("Shizuku: ${snapshot.shizukuStatus} (${snapshot.shizukuVersion.ifBlank { "unknown" }})")
        appendLine("RECORD_AUDIO: ${if (snapshot.recordAudioGranted) "granted" else "denied"}")
        appendLine("Audio mode: ${snapshot.audioMode}")
        appendLine("Mic muted: ${snapshot.micMuted}")
        appendLine("Communication device: ${snapshot.communicationDevice}")
        appendLine("Requested route: ${snapshot.requestedRoute}")
        appendLine("Actual route: ${snapshot.actualRoute}")
        appendLine()
        appendLine("Preferred Capture Presets:")
        if (snapshot.preferredPresets.isEmpty()) {
            appendLine("  (none read)")
        } else {
            snapshot.preferredPresets.forEach { preset ->
                val target = if (preset.isSet) {
                    "${InputDeviceCatalog.typeLabel(preset.deviceType ?: 0)} (${preset.address.orEmpty().ifBlank { "default" }})"
                } else {
                    "System default"
                }
                appendLine("  ${CapturePresets.label(preset.preset)}: $target")
            }
        }
        appendLine()
        appendLine("Active Recordings:")
        if (snapshot.activeRecordings.isEmpty()) {
            appendLine("  (none detected)")
        } else {
            snapshot.activeRecordings.forEach { rec ->
                appendLine("  ${rec.packageName} (uid=${rec.uid}, session=${rec.sessionId}, src=${rec.source}, silenced=${rec.silenced}) -> ${rec.deviceTypeName} @:${rec.deviceAddress}")
            }
        }
        appendLine()
        appendLine("Connected Audio Devices:")
        if (snapshot.devices.isEmpty()) {
            appendLine("  (none)")
        } else {
            snapshot.devices.forEach { dev ->
                appendLine("  [${dev.direction}] id=${dev.id} type=${dev.type} (${dev.typeLabel}) addr=\"${dev.address}\" name=\"${dev.productName}\"")
            }
        }
        if (snapshot.errors.isNotEmpty()) {
            appendLine()
            appendLine("Errors:")
            snapshot.errors.forEach { appendLine("  - $it") }
        }
        if (snapshot.dumpsysAudioExcerpt.isNotBlank()) {
            appendLine()
            appendLine("--- dumpsys audio ---")
            appendLine(snapshot.dumpsysAudioExcerpt)
        }
        if (snapshot.dumpsysAudioPolicyExcerpt.isNotBlank()) {
            appendLine()
            appendLine("--- dumpsys media.audio_policy ---")
            appendLine(snapshot.dumpsysAudioPolicyExcerpt)
        }
        if (snapshot.dumpsysAudioFlingerExcerpt.isNotBlank()) {
            appendLine()
            appendLine("--- dumpsys media.audio_flinger ---")
            appendLine(snapshot.dumpsysAudioFlingerExcerpt)
        }
    }

    fun toJson(snapshot: DiagnosticsSnapshot): String = buildString {
        append("{\n")
        field("capturedAt", snapshot.capturedAtIso)
        field("manufacturer", snapshot.manufacturer)
        field("model", snapshot.model)
        field("device", snapshot.device)
        field("androidRelease", snapshot.androidRelease)
        fieldInt("sdkInt", snapshot.sdkInt)
        field("buildDisplay", snapshot.buildDisplay)
        field("shizukuStatus", snapshot.shizukuStatus)
        field("shizukuVersion", snapshot.shizukuVersion)
        fieldBool("recordAudioGranted", snapshot.recordAudioGranted)
        field("audioMode", snapshot.audioMode)
        fieldBool("micMuted", snapshot.micMuted)
        field("communicationDevice", snapshot.communicationDevice)
        field("requestedRoute", snapshot.requestedRoute)
        field("actualRoute", snapshot.actualRoute)

        append("  \"preferredPresets\": [\n")
        snapshot.preferredPresets.forEachIndexed { idx, p ->
            append("    {\"preset\": ${p.preset}, \"label\": ${q(CapturePresets.label(p.preset))}, ")
            append("\"deviceType\": ${p.deviceType ?: "null"}, \"address\": ${p.address?.let(::q) ?: "null"}, \"name\": ${p.name?.let(::q) ?: "null"}}")
            if (idx < snapshot.preferredPresets.lastIndex) append(",")
            append("\n")
        }
        append("  ],\n")

        append("  \"activeRecordings\": [\n")
        snapshot.activeRecordings.forEachIndexed { idx, r ->
            append("    {\"packageName\": ${q(r.packageName)}, \"uid\": ${r.uid}, \"sessionId\": ${r.sessionId}, ")
            append("\"source\": ${q(r.source)}, \"deviceTypeName\": ${q(r.deviceTypeName)}, ")
            append("\"deviceType\": ${r.deviceType ?: "null"}, \"deviceAddress\": ${q(r.deviceAddress)}, \"silenced\": ${r.silenced}}")
            if (idx < snapshot.activeRecordings.lastIndex) append(",")
            append("\n")
        }
        append("  ],\n")

        append("  \"devices\": [\n")
        snapshot.devices.forEachIndexed { idx, d ->
            append("    {\"id\": ${d.id}, \"direction\": ${q(d.direction)}, \"type\": ${d.type}, ")
            append("\"typeLabel\": ${q(d.typeLabel)}, \"address\": ${q(d.address)}, \"productName\": ${q(d.productName)}}")
            if (idx < snapshot.devices.lastIndex) append(",")
            append("\n")
        }
        append("  ],\n")

        append("  \"errors\": [")
        snapshot.errors.forEachIndexed { idx, e ->
            append(q(e))
            if (idx < snapshot.errors.lastIndex) append(", ")
        }
        append("],\n")

        field("dumpsysAudio", snapshot.dumpsysAudioExcerpt)
        field("dumpsysAudioPolicy", snapshot.dumpsysAudioPolicyExcerpt)
        append("  \"dumpsysAudioFlinger\": ${q(snapshot.dumpsysAudioFlingerExcerpt)}\n")
        append("}\n")
    }

    private fun StringBuilder.field(key: String, value: String) {
        append("  \"$key\": ${q(value)},\n")
    }

    private fun StringBuilder.fieldInt(key: String, value: Int) {
        append("  \"$key\": $value,\n")
    }

    private fun StringBuilder.fieldBool(key: String, value: Boolean) {
        append("  \"$key\": $value,\n")
    }

    private fun q(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (c < ' ') {
                        append(String.format("\\u%04x", c.code))
                    } else {
                        append(c)
                    }
                }
            }
        }
        append('"')
    }
}
