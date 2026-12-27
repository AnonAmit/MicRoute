package com.microute.android.data

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.microute.android.model.AudioEndpointSummary
import com.microute.android.model.InputMicDevice
import com.microute.android.routing.InputDeviceCatalog
import com.microute.android.routing.RawInputDevice
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class SystemAudioState(
    val audioMode: String,
    val micMuted: Boolean,
    val communicationDevice: String,
)

class AndroidInputDeviceSource(
    context: Context,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    fun observeConnectedInputs(): Flow<List<InputMicDevice>> = callbackFlow {
        val emitCurrent = {
            trySend(readConnectedInputs())
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                emitCurrent()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                emitCurrent()
            }
        }
        emitCurrent()
        audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose {
            audioManager?.unregisterAudioDeviceCallback(callback)
        }
    }

    fun readConnectedInputs(): List<InputMicDevice> {
        val manager = audioManager ?: return emptyList()
        val raw = manager.getDevices(AudioManager.GET_DEVICES_INPUTS).map { info ->
            RawInputDevice(
                id = info.id,
                type = info.type,
                address = info.address.orEmpty(),
                productName = info.productName?.toString().orEmpty(),
                isSource = info.isSource,
            )
        }
        return InputDeviceCatalog.filterAndSort(raw)
    }

    fun readAllEndpoints(): List<AudioEndpointSummary> {
        val manager = audioManager ?: return emptyList()
        val inputs = manager.getDevices(AudioManager.GET_DEVICES_INPUTS).map { info ->
            toEndpoint(info, "input")
        }
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { info ->
            toEndpoint(info, "output")
        }
        return inputs + outputs
    }

    fun readPrimaryOutput(): Pair<Int, String>? {
        val manager = audioManager ?: return null
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val priority = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: return null
        return priority.type to priority.address.orEmpty()
    }

    fun readPrimaryOutputFriendlyLabel(): String {
        val manager = audioManager ?: return "System default"
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return when {
            outputs.any { it.type == AudioDeviceInfo.TYPE_USB_HEADSET } -> "USB headphones"
            outputs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES } -> "Wired headphones"
            outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } -> "Bluetooth audio"
            outputs.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } -> "Phone speaker"
            else -> "System default"
        }
    }

    fun readSystemAudioState(): SystemAudioState {
        val manager = audioManager ?: return SystemAudioState("UNKNOWN", false, "Unavailable")
        val mode = when (manager.mode) {
            AudioManager.MODE_NORMAL -> "MODE_NORMAL"
            AudioManager.MODE_RINGTONE -> "MODE_RINGTONE"
            AudioManager.MODE_IN_CALL -> "MODE_IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "MODE_IN_COMMUNICATION"
            AudioManager.MODE_CALL_SCREENING -> "MODE_CALL_SCREENING"
            else -> "MODE_${manager.mode}"
        }
        val comm = manager.communicationDevice
        val commLabel = if (comm == null) {
            "None"
        } else {
            val addr = comm.address.orEmpty().ifBlank { "default" }
            "${outputOrInputTypeLabel(comm.type)} (id ${comm.id}, addr $addr)"
        }
        return SystemAudioState(
            audioMode = mode,
            micMuted = manager.isMicrophoneMute,
            communicationDevice = commLabel,
        )
    }

    private fun toEndpoint(info: AudioDeviceInfo, direction: String): AudioEndpointSummary {
        return AudioEndpointSummary(
            id = info.id,
            direction = direction,
            type = info.type,
            typeLabel = outputOrInputTypeLabel(info.type),
            address = info.address.orEmpty(),
            productName = info.productName?.toString().orEmpty(),
        )
    }

    private fun outputOrInputTypeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Built-in earpiece"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony"
        AudioDeviceInfo.TYPE_FM_TUNER -> "FM tuner"
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "Remote submix"
        28 -> "Echo reference" // AudioDeviceInfo.TYPE_ECHO_REFERENCE (@hide in SDK 36; verified in Phase 0)
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE speaker"
        else -> InputDeviceCatalog.typeLabel(type)
    }
}
