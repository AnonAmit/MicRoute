package com.microute.android.data

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.microute.android.model.InputMicDevice
import com.microute.android.routing.InputDeviceCatalog
import com.microute.android.routing.RawInputDevice
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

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

    fun findDeviceInfo(type: Int, address: String): AudioDeviceInfo? {
        val manager = audioManager ?: return null
        val devices = manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val exact = devices.firstOrNull { it.isSource && it.type == type && it.address.orEmpty() == address }
        if (exact != null) return exact
        if (address.isEmpty()) {
            return devices.firstOrNull { it.isSource && it.type == type }
        }
        return null
    }
}
