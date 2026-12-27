package com.microute.android.routing

import com.microute.android.model.ActiveRecordingInfo
import com.microute.android.model.MicDeviceKey

/**
 * Parses active recordings from `dumpsys audio` (RecordActivityMonitor) and
 * `dumpsys media.audio_policy` (Inputs) as observed on Android 16 (API 36).
 */
object ActiveRecordingParser {

    private val AUDIO_SESSION_REGEX = Regex(
        """session:(\d+)\s+--\s+source client=([A-Z0-9_]+).*?-- uid:(\d+).*?-- pack:([^\s]+).*?-- silenced:(true|false)""",
    )

    private val POLICY_DEVICES_REGEX = Regex(
        """^\s*Devices:\s*(AUDIO_DEVICE_IN_[A-Z0-9_]+)(?:,\s*@:(.*))?$""",
    )

    private val POLICY_CLIENT_REGEX = Regex(
        """Session ID:\s*(\d+);\s*uid\s*(\d+);\s*State:\s*Active""",
    )

    fun parseActiveRecordings(
        dumpsysAudio: String,
        dumpsysAudioPolicy: String,
    ): List<ActiveRecordingInfo> {
        val sessions = mutableMapOf<Int, AudioSessionMeta>()
        for (line in dumpsysAudio.lineSequence()) {
            val match = AUDIO_SESSION_REGEX.find(line) ?: continue
            val sessionId = match.groupValues[1].toIntOrNull() ?: continue
            sessions[sessionId] = AudioSessionMeta(
                source = match.groupValues[2],
                uid = match.groupValues[3].toIntOrNull() ?: -1,
                packageName = match.groupValues[4],
                silenced = match.groupValues[5].equals("true", ignoreCase = true),
            )
        }

        val results = mutableListOf<ActiveRecordingInfo>()
        var inInputsSection = false
        var currentDeviceName = ""
        var currentAddress = ""

        for (rawLine in dumpsysAudioPolicy.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("Inputs (")) {
                inInputsSection = true
                currentDeviceName = ""
                currentAddress = ""
                continue
            }
            if (!inInputsSection) continue

            if (trimmed.startsWith("Total Effects") ||
                trimmed.startsWith("Audio Patches") ||
                trimmed.startsWith("Audio Policy Mix") ||
                trimmed.startsWith("Policy Engine dump")
            ) {
                break
            }

            val devMatch = POLICY_DEVICES_REGEX.find(rawLine)
            if (devMatch != null) {
                currentDeviceName = devMatch.groupValues[1]
                currentAddress = devMatch.groupValues[2].trim()
                continue
            }

            val clientMatch = POLICY_CLIENT_REGEX.find(rawLine)
            if (clientMatch != null && currentDeviceName.isNotEmpty()) {
                val sessionId = clientMatch.groupValues[1].toIntOrNull() ?: continue
                val uid = clientMatch.groupValues[2].toIntOrNull() ?: -1
                val meta = sessions[sessionId]
                val pkg = meta?.packageName ?: "uid:$uid"
                val src = meta?.source ?: "UNKNOWN"
                val silenced = meta?.silenced ?: false
                results.add(
                    ActiveRecordingInfo(
                        packageName = pkg,
                        uid = uid,
                        sessionId = sessionId,
                        source = src,
                        deviceTypeName = currentDeviceName,
                        deviceType = mapNativeInputTypeToDeviceInfoType(currentDeviceName),
                        deviceAddress = currentAddress,
                        silenced = silenced,
                    ),
                )
            }
        }
        return results
    }

    /**
     * Maps native AUDIO_DEVICE_IN_* names to android.media.AudioDeviceInfo.TYPE_* values.
     * Note: both BUILTIN_MIC and BACK_MIC report TYPE_BUILTIN_MIC (15) in AudioDeviceInfo.
     */
    fun mapNativeInputTypeToDeviceInfoType(nativeName: String): Int? = when (nativeName) {
        "AUDIO_DEVICE_IN_BUILTIN_MIC",
        "AUDIO_DEVICE_IN_BACK_MIC",
        -> InputDeviceCatalog.TYPE_BUILTIN_MIC
        "AUDIO_DEVICE_IN_WIRED_HEADSET" -> InputDeviceCatalog.TYPE_WIRED_HEADSET
        "AUDIO_DEVICE_IN_USB_HEADSET" -> InputDeviceCatalog.TYPE_USB_HEADSET
        "AUDIO_DEVICE_IN_USB_DEVICE" -> InputDeviceCatalog.TYPE_USB_DEVICE
        "AUDIO_DEVICE_IN_USB_ACCESSORY" -> InputDeviceCatalog.TYPE_USB_ACCESSORY
        "AUDIO_DEVICE_IN_BLUETOOTH_SCO_HEADSET" -> InputDeviceCatalog.TYPE_BLUETOOTH_SCO
        "AUDIO_DEVICE_IN_BLE_HEADSET" -> InputDeviceCatalog.TYPE_BLE_HEADSET
        "AUDIO_DEVICE_IN_LINE" -> InputDeviceCatalog.TYPE_LINE_ANALOG
        "AUDIO_DEVICE_IN_HDMI" -> InputDeviceCatalog.TYPE_HDMI
        else -> null
    }

    fun findMatchingRecording(
        recordings: List<ActiveRecordingInfo>,
        requested: MicDeviceKey,
        preferredPackage: String = "com.pubg.imobile",
    ): ActiveRecordingInfo? {
        val matches = recordings.filter { rec ->
            val addrOk = rec.deviceAddress == requested.address ||
                ((requested.type == InputDeviceCatalog.TYPE_BLUETOOTH_SCO ||
                    requested.type == InputDeviceCatalog.TYPE_BLE_HEADSET) &&
                    BtAddressMatcher.matches(requested.address, rec.deviceAddress))
            !rec.silenced &&
                rec.deviceType == requested.type &&
                addrOk
        }
        return matches.firstOrNull { it.packageName == preferredPackage } ?: matches.firstOrNull()
    }

    private data class AudioSessionMeta(
        val source: String,
        val uid: Int,
        val packageName: String,
        val silenced: Boolean,
    )
}
