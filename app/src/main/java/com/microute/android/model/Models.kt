package com.microute.android.model

data class PresetOption(
    val id: Int,
    val title: String,
    val subtitle: String,
    val technicalName: String,
)

object CapturePresets {
    // Verified against MediaRecorder.AudioSource on Android 16 (API 36) in Phase 0/1 dumpsys.
    const val DEFAULT: Int = 0
    const val MIC: Int = 1                 // BGMI (com.pubg.imobile)
    const val CAMCORDER: Int = 5
    const val VOICE_RECOGNITION: Int = 6   // YouTube (com.google.android.youtube), Google AS
    const val VOICE_COMMUNICATION: Int = 7 // Discord, Free Fire
    const val UNPROCESSED: Int = 9

    val TARGET: IntArray = intArrayOf(MIC, VOICE_COMMUNICATION, VOICE_RECOGNITION)
    val DEFAULT_ENABLED: Set<Int> = setOf(MIC, VOICE_COMMUNICATION, VOICE_RECOGNITION)
    val ALL: Set<Int> = setOf(MIC, VOICE_COMMUNICATION, VOICE_RECOGNITION, CAMCORDER, UNPROCESSED, DEFAULT)
    val ALL_ARRAY: IntArray = intArrayOf(DEFAULT, MIC, CAMCORDER, VOICE_RECOGNITION, VOICE_COMMUNICATION, UNPROCESSED)

    val OPTIONS: List<PresetOption> = listOf(
        PresetOption(MIC, "Games", "BGMI and most apps", "MIC"),
        PresetOption(VOICE_COMMUNICATION, "Voice chat", "Discord, Free Fire, calls", "VOICE_COMMUNICATION"),
        PresetOption(VOICE_RECOGNITION, "Search & typing", "YouTube, voice typing", "VOICE_RECOGNITION"),
        PresetOption(CAMCORDER, "Camera & video", "Video recording apps", "CAMCORDER"),
        PresetOption(UNPROCESSED, "Raw audio", "Pro recorder apps", "UNPROCESSED"),
        PresetOption(DEFAULT, "Other apps", "System default source", "DEFAULT"),
    )

    fun label(preset: Int): String = when (preset) {
        DEFAULT -> "DEFAULT"
        MIC -> "MIC"
        CAMCORDER -> "CAMCORDER"
        VOICE_RECOGNITION -> "VOICE_RECOGNITION"
        VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
        UNPROCESSED -> "UNPROCESSED"
        else -> "SOURCE_$preset"
    }

    fun friendlyLabel(preset: Int): String =
        OPTIONS.firstOrNull { it.id == preset }?.title ?: label(preset)
}

enum class AppTab(val label: String) {
    HOME("Home"),
    MIC_TEST("Mic Test"),
    DIAGNOSTICS("Diagnostics"),
}

data class MicDeviceKey(
    val type: Int,
    val address: String,
)

data class InputMicDevice(
    val id: Int,
    val type: Int,
    val address: String,
    val productName: String,
    val label: String,
    val typeLabel: String,
    val helperNote: String = "",
    val requiresBtSplit: Boolean = false,
) {
    val key: MicDeviceKey
        get() = MicDeviceKey(type = type, address = address)
}

data class AudioEndpointSummary(
    val id: Int,
    val direction: String, // "input" or "output"
    val type: Int,
    val typeLabel: String,
    val address: String,
    val productName: String,
)

data class PresetRoute(
    val preset: Int,
    val deviceType: Int?,
    val address: String?,
    val name: String?,
) {
    val isSet: Boolean
        get() = deviceType != null
}

data class ActiveRecordingInfo(
    val packageName: String,
    val uid: Int,
    val sessionId: Int,
    val source: String,
    val deviceTypeName: String,
    val deviceType: Int?,
    val deviceAddress: String,
    val silenced: Boolean,
)

sealed interface ShizukuState {
    data object NotInstalled : ShizukuState
    data object NotRunning : ShizukuState
    data class Unsupported(val reason: String) : ShizukuState
    data class PermissionDenied(val shouldShowRationale: Boolean) : ShizukuState
    data object Ready : ShizukuState
}

sealed interface RouteStatus {
    data object Idle : RouteStatus
    data object Applying : RouteStatus
    data object Resetting : RouteStatus
    data class Verified(
        val deviceLabel: String,
        val key: MicDeviceKey,
        val checkedApp: String,
        val source: String,
        val presets: List<PresetRoute>,
    ) : RouteStatus
    data class RequestedUnverified(
        val deviceLabel: String,
        val key: MicDeviceKey,
        val presets: List<PresetRoute>,
        val detail: String = "No active recording matched yet. Run Mic Test or check Diagnostics with voice chat live.",
    ) : RouteStatus
    data class ResetComplete(
        val presets: List<PresetRoute>,
    ) : RouteStatus
    data class PermissionDenied(val message: String) : RouteStatus
    data class Unsupported(val message: String) : RouteStatus
    data class Failed(val message: String) : RouteStatus
}

enum class MicTestPhase {
    IDLE,
    MONITORING,
    RECORDING,
    RECORDED,
    PLAYING,
}

data class MicTestUiState(
    val phase: MicTestPhase = MicTestPhase.IDLE,
    val hasRecordPermission: Boolean = false,
    val consentAccepted: Boolean = false,
    val normalizedLevel: Float = 0f,
    val peakDbfs: Float = -96f,
    val waveformSamples: List<Float> = emptyList(),
    val routedDeviceLabel: String? = null,
    val routedDeviceKey: MicDeviceKey? = null,
    val silenceWarning: Boolean = false,
    val hasRecording: Boolean = false,
    val recordedDurationMs: Long = 0L,
    val recordingElapsedMs: Long = 0L,
    val playbackProgress: Float = 0f,
    val errorMessage: String? = null,
)

data class DiagnosticsSnapshot(
    val capturedAtIso: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val device: String = "",
    val androidRelease: String = "",
    val sdkInt: Int = 0,
    val buildDisplay: String = "",
    val shizukuStatus: String = "",
    val shizukuVersion: String = "",
    val recordAudioGranted: Boolean = false,
    val audioMode: String = "",
    val micMuted: Boolean = false,
    val communicationDevice: String = "None",
    val requestedRoute: String = "None",
    val actualRoute: String = "Unknown",
    val activeRecordings: List<ActiveRecordingInfo> = emptyList(),
    val devices: List<AudioEndpointSummary> = emptyList(),
    val preferredPresets: List<PresetRoute> = emptyList(),
    val errors: List<String> = emptyList(),
    val dumpsysAudioExcerpt: String = "",
    val dumpsysAudioPolicyExcerpt: String = "",
    val dumpsysAudioFlingerExcerpt: String = "",
)
