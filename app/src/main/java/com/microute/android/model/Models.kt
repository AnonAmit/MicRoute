package com.microute.android.model

object CapturePresets {
    // Verified against MediaRecorder.AudioSource on Android 16 (API 36) in Phase 0/1 dumpsys.
    const val MIC: Int = 1                 // BGMI (com.pubg.imobile)
    const val VOICE_RECOGNITION: Int = 6   // YouTube (com.google.android.youtube), Google AS
    const val VOICE_COMMUNICATION: Int = 7 // Discord, Free Fire

    val TARGET: IntArray = intArrayOf(MIC, VOICE_COMMUNICATION, VOICE_RECOGNITION)

    fun label(preset: Int): String = when (preset) {
        0 -> "DEFAULT"
        MIC -> "MIC"
        5 -> "CAMCORDER"
        VOICE_RECOGNITION -> "VOICE_RECOGNITION"
        VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
        9 -> "UNPROCESSED"
        else -> "SOURCE_$preset"
    }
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
) {
    val key: MicDeviceKey
        get() = MicDeviceKey(type = type, address = address)
}

data class PresetRoute(
    val preset: Int,
    val deviceType: Int?,
    val address: String?,
    val name: String?,
) {
    val isSet: Boolean
        get() = deviceType != null
}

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
    data class RequestedUnverified(
        val deviceLabel: String,
        val key: MicDeviceKey,
        val presets: List<PresetRoute>,
    ) : RouteStatus
    data class ResetComplete(
        val presets: List<PresetRoute>,
    ) : RouteStatus
    data class PermissionDenied(val message: String) : RouteStatus
    data class Unsupported(val message: String) : RouteStatus
    data class Failed(val message: String) : RouteStatus
}
