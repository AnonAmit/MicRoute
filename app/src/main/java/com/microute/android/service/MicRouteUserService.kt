package com.microute.android.service

import android.media.AudioDeviceInfo
import android.os.IBinder
import androidx.annotation.Keep
import com.microute.android.IMicRouteUserService
import com.microute.android.routing.InputDeviceCatalog
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.Collections
import kotlin.system.exitProcess

/**
 * Shizuku UserService executing under shell UID (holding MODIFY_AUDIO_ROUTING).
 * Mirrors the exact Phase 0 calls verified on Android 16 (API 36), touches only
 * capture-preset routing, never records audio, and exits immediately on destroy().
 */
@Keep
class MicRouteUserService : IMicRouteUserService.Stub() {

    @Volatile
    private var lastErrorMessage: String = ""

    override fun destroy() {
        exitProcess(0)
    }

    override fun applyPreferredInput(
        deviceType: Int,
        address: String?,
        capturePresets: IntArray?,
    ): Int {
        lastErrorMessage = ""
        val presets = capturePresets ?: return fail(ERR_INVALID_ARGS, "capturePresets was null")
        if (presets.isEmpty()) return fail(ERR_INVALID_ARGS, "capturePresets was empty")
        val targetAddr = address.orEmpty()

        return try {
            val audioService = getAudioService()
            val devices = getConnectedInputDevices()
            val targetInfo = findTargetDevice(devices, deviceType, targetAddr)
                ?: return fail(
                    ERR_DEVICE_NOT_FOUND,
                    "Input device type=$deviceType address=\"$targetAddr\" is not connected",
                )

            val attrClass = Class.forName("android.media.AudioDeviceAttributes")
            val ctor: Constructor<*> = attrClass.getConstructor(AudioDeviceInfo::class.java)
            val attr = ctor.newInstance(targetInfo)
            val role = attrClass.getMethod("getRole").invoke(attr) as Int
            if (role != ROLE_INPUT) {
                return fail(ERR_UNSUPPORTED, "Selected device did not have ROLE_INPUT (got $role)")
            }

            val setPreferred: Method = audioService.javaClass.getMethod(
                "setPreferredDevicesForCapturePreset",
                Int::class.javaPrimitiveType,
                List::class.java,
            )
            val singleton = Collections.singletonList(attr)
            for (preset in presets) {
                val rc = setPreferred.invoke(audioService, preset, singleton) as Int
                if (rc != AUDIO_SYSTEM_SUCCESS) {
                    return fail(
                        rc,
                        "setPreferredDevicesForCapturePreset(preset=$preset) returned $rc",
                    )
                }
            }
            AUDIO_SYSTEM_SUCCESS
        } catch (t: Throwable) {
            classifyException(t)
        }
    }

    override fun clearPreferredInputs(capturePresets: IntArray?): Int {
        lastErrorMessage = ""
        val presets = capturePresets ?: return fail(ERR_INVALID_ARGS, "capturePresets was null")
        if (presets.isEmpty()) return fail(ERR_INVALID_ARGS, "capturePresets was empty")

        return try {
            val audioService = getAudioService()
            val clearPreferred: Method = audioService.javaClass.getMethod(
                "clearPreferredDevicesForCapturePreset",
                Int::class.javaPrimitiveType,
            )
            for (preset in presets) {
                val rc = clearPreferred.invoke(audioService, preset) as Int
                if (rc != AUDIO_SYSTEM_SUCCESS) {
                    return fail(
                        rc,
                        "clearPreferredDevicesForCapturePreset(preset=$preset) returned $rc",
                    )
                }
            }
            AUDIO_SYSTEM_SUCCESS
        } catch (t: Throwable) {
            classifyException(t)
        }
    }

    override fun getPreferredPresets(capturePresets: IntArray?): Array<String> {
        lastErrorMessage = ""
        val presets = capturePresets ?: return emptyArray()
        return try {
            val audioService = getAudioService()
            val getPreferred: Method = audioService.javaClass.getMethod(
                "getPreferredDevicesForCapturePreset",
                Int::class.javaPrimitiveType,
            )
            val attrClass = Class.forName("android.media.AudioDeviceAttributes")
            val getType = attrClass.getMethod("getType")
            val getAddress = attrClass.getMethod("getAddress")
            val getName = attrClass.getMethod("getName")

            Array(presets.size) { index ->
                val preset = presets[index]
                val list = getPreferred.invoke(audioService, preset) as? List<*>
                val first = list?.firstOrNull()
                if (first == null) {
                    InputDeviceCatalog.formatPresetEntry(preset, null, null, null)
                } else {
                    val type = getType.invoke(first) as Int
                    val addr = getAddress.invoke(first) as? String
                    val name = getName.invoke(first) as? String
                    InputDeviceCatalog.formatPresetEntry(preset, type, addr, name)
                }
            }
        } catch (t: Throwable) {
            classifyException(t)
            emptyArray()
        }
    }

    override fun getLastError(): String = lastErrorMessage

    private fun findTargetDevice(
        devices: Array<AudioDeviceInfo>,
        deviceType: Int,
        address: String,
    ): AudioDeviceInfo? {
        val exact = devices.firstOrNull { it.type == deviceType && it.address == address }
        if (exact != null) return exact
        if (address.isEmpty()) {
            return devices.firstOrNull { it.type == deviceType }
        }
        return null
    }

    private fun getAudioService(): Any {
        val sm = Class.forName("android.os.ServiceManager")
        val binder = sm.getMethod("getService", String::class.java).invoke(null, "audio") as? IBinder
            ?: throw IllegalStateException("ServiceManager.getService(\"audio\") returned null")
        val stub = Class.forName("android.media.IAudioService\$Stub")
        return stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            ?: throw IllegalStateException("IAudioService.Stub.asInterface returned null")
    }

    private fun getConnectedInputDevices(): Array<AudioDeviceInfo> {
        val am = Class.forName("android.media.AudioManager")
        @Suppress("UNCHECKED_CAST")
        val devices = am.getMethod("getDevicesStatic", Int::class.javaPrimitiveType)
            .invoke(null, GET_DEVICES_INPUTS) as? Array<AudioDeviceInfo>
        return devices ?: emptyArray()
    }

    private fun classifyException(raw: Throwable): Int {
        val cause = (raw as? java.lang.reflect.InvocationTargetException)?.targetException ?: raw
        return when (cause) {
            is SecurityException -> fail(ERR_PERMISSION_DENIED, cause.message ?: "SecurityException")
            is ClassNotFoundException,
            is NoSuchMethodException,
            is UnsupportedOperationException,
            -> fail(ERR_UNSUPPORTED, "${cause.javaClass.simpleName}: ${cause.message.orEmpty()}")
            else -> fail(ERR_UNEXPECTED, "${cause.javaClass.simpleName}: ${cause.message.orEmpty()}")
        }
    }

    private fun fail(code: Int, message: String): Int {
        lastErrorMessage = message
        return code
    }

    companion object {
        const val AUDIO_SYSTEM_SUCCESS = 0
        const val ERR_DEVICE_NOT_FOUND = -102
        const val ERR_PERMISSION_DENIED = -103
        const val ERR_UNSUPPORTED = -104
        const val ERR_UNEXPECTED = -105
        const val ERR_INVALID_ARGS = -106

        private const val GET_DEVICES_INPUTS = 1
        private const val ROLE_INPUT = 1
    }
}
