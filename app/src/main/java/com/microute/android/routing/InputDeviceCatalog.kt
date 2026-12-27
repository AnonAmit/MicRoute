package com.microute.android.routing

import com.microute.android.model.CapturePresets
import com.microute.android.model.InputMicDevice
import com.microute.android.model.MicDeviceKey
import com.microute.android.model.PresetRoute

data class RawInputDevice(
    val id: Int,
    val type: Int,
    val address: String,
    val productName: String,
    val isSource: Boolean,
)

/**
 * Pure Kotlin helpers for filtering connected microphones, building stable labels,
 * and serializing/validating capture preset readbacks.
 */
object InputDeviceCatalog {
    // Values match android.media.AudioDeviceInfo constants (verified against API 36 SDK).
    const val TYPE_WIRED_HEADSET = 3
    const val TYPE_LINE_ANALOG = 5
    const val TYPE_LINE_DIGITAL = 6
    const val TYPE_BLUETOOTH_SCO = 7
    const val TYPE_HDMI = 9
    const val TYPE_USB_DEVICE = 11
    const val TYPE_USB_ACCESSORY = 12
    const val TYPE_BUILTIN_MIC = 15
    const val TYPE_USB_HEADSET = 22
    const val TYPE_BLE_HEADSET = 26

    private val SELECTABLE_TYPES = setOf(
        TYPE_BUILTIN_MIC,
        TYPE_WIRED_HEADSET,
        TYPE_USB_HEADSET,
        TYPE_USB_DEVICE,
        TYPE_USB_ACCESSORY,
        TYPE_BLUETOOTH_SCO,
        TYPE_BLE_HEADSET,
        TYPE_LINE_ANALOG,
        TYPE_LINE_DIGITAL,
        TYPE_HDMI,
    )

    private const val NONE_TOKEN = "NONE"

    fun isSelectableInput(raw: RawInputDevice): Boolean {
        return raw.isSource && raw.type in SELECTABLE_TYPES
    }

    fun filterAndSort(rawDevices: List<RawInputDevice>): List<InputMicDevice> {
        return rawDevices
            .filter(::isSelectableInput)
            .map { raw ->
                InputMicDevice(
                    id = raw.id,
                    type = raw.type,
                    address = raw.address,
                    productName = raw.productName,
                    label = buildLabel(raw.type, raw.address, raw.productName),
                    typeLabel = typeLabel(raw.type),
                )
            }
            .sortedWith(
                compareBy<InputMicDevice>(
                    { sortPriority(it) },
                    { it.label.lowercase() },
                    { it.address.lowercase() },
                    { it.id },
                ),
            )
    }

    private fun sortPriority(device: InputMicDevice): Int = when {
        device.type == TYPE_BUILTIN_MIC && device.address == "bottom" -> 0
        device.type == TYPE_BUILTIN_MIC -> 1
        device.type == TYPE_USB_HEADSET || device.type == TYPE_WIRED_HEADSET -> 2
        device.type == TYPE_USB_DEVICE || device.type == TYPE_USB_ACCESSORY -> 3
        else -> 4
    }

    fun pickDefaultSelection(
        devices: List<InputMicDevice>,
        previousKey: MicDeviceKey?,
    ): MicDeviceKey? {
        if (previousKey != null && devices.any { it.key == previousKey }) {
            return previousKey
        }
        val bottomMic = devices.firstOrNull {
            it.type == TYPE_BUILTIN_MIC && it.address == "bottom"
        }
        if (bottomMic != null) return bottomMic.key
        val anyBuiltIn = devices.firstOrNull { it.type == TYPE_BUILTIN_MIC }
        if (anyBuiltIn != null) return anyBuiltIn.key
        return devices.firstOrNull()?.key
    }

    fun typeLabel(type: Int): String = when (type) {
        TYPE_BUILTIN_MIC -> "Built-in mic"
        TYPE_WIRED_HEADSET -> "Wired headset mic"
        TYPE_USB_HEADSET -> "USB headset mic"
        TYPE_USB_DEVICE -> "USB audio input"
        TYPE_USB_ACCESSORY -> "USB accessory input"
        TYPE_BLUETOOTH_SCO -> "Bluetooth SCO mic"
        TYPE_BLE_HEADSET -> "Bluetooth LE mic"
        TYPE_LINE_ANALOG -> "Line-in (analog)"
        TYPE_LINE_DIGITAL -> "Line-in (digital)"
        TYPE_HDMI -> "HDMI input"
        else -> "Input ($type)"
    }

    fun buildLabel(type: Int, address: String, productName: String): String {
        val base = typeLabel(type)
        return when {
            type == TYPE_BUILTIN_MIC && address.isNotBlank() -> "$base ($address)"
            productName.isNotBlank() && type in setOf(TYPE_USB_HEADSET, TYPE_USB_DEVICE, TYPE_BLUETOOTH_SCO, TYPE_BLE_HEADSET) ->
                "$base · $productName"
            address.isNotBlank() -> "$base ($address)"
            else -> base
        }
    }

    fun formatPresetEntry(preset: Int, type: Int?, address: String?, name: String?): String {
        val cleanAddress = (address ?: "").replace('|', ' ')
        val cleanName = (name ?: "").replace('|', ' ')
        val typeToken = type?.toString() ?: NONE_TOKEN
        return "$preset|$typeToken|$cleanAddress|$cleanName"
    }

    fun parsePresetEntries(rawEntries: Array<String>): List<PresetRoute> {
        return rawEntries.mapNotNull { entry ->
            val parts = entry.split('|', limit = 4)
            if (parts.size < 2) return@mapNotNull null
            val preset = parts[0].toIntOrNull() ?: return@mapNotNull null
            val typeToken = parts[1]
            if (typeToken == NONE_TOKEN || typeToken.isBlank()) {
                PresetRoute(preset = preset, deviceType = null, address = null, name = null)
            } else {
                val deviceType = typeToken.toIntOrNull() ?: return@mapNotNull null
                val address = parts.getOrNull(2).orEmpty()
                val name = parts.getOrNull(3).orEmpty()
                PresetRoute(
                    preset = preset,
                    deviceType = deviceType,
                    address = address,
                    name = name,
                )
            }
        }
    }

    fun allPresetsMatch(
        presets: List<PresetRoute>,
        target: MicDeviceKey,
        expectedPresetIds: IntArray = CapturePresets.TARGET,
    ): Boolean {
        val byPreset = presets.associateBy { it.preset }
        return expectedPresetIds.all { presetId ->
            val route = byPreset[presetId] ?: return@all false
            route.deviceType == target.type && (route.address ?: "") == target.address
        }
    }

    fun allPresetsCleared(
        presets: List<PresetRoute>,
        expectedPresetIds: IntArray = CapturePresets.TARGET,
    ): Boolean {
        val byPreset = presets.associateBy { it.preset }
        return expectedPresetIds.all { presetId ->
            val route = byPreset[presetId] ?: return@all false
            !route.isSet
        }
    }
}
