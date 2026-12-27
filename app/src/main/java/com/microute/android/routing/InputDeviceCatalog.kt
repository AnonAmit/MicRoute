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
                    helperNote = buildHelperNote(raw.type, raw.address, requiresBtSplit = false),
                    requiresBtSplit = false,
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

    fun buildFriendlyLabel(type: Int, address: String, productName: String): String = when {
        type == TYPE_BUILTIN_MIC && address == "bottom" -> "Phone bottom mic"
        type == TYPE_BUILTIN_MIC && address == "back" -> "Phone top/back mic"
        type == TYPE_BUILTIN_MIC -> "Phone built-in mic"
        type == TYPE_USB_HEADSET -> productName.takeIf { it.isNotBlank() && it != "USB Audio" }
            ?.let { "Wired headset mic · $it" } ?: "Wired headset mic"
        type == TYPE_WIRED_HEADSET -> "Wired headset mic"
        type == TYPE_BLUETOOTH_SCO -> productName.takeIf { it.isNotBlank() }
            ?.let { "Earbuds mic · $it" } ?: "Bluetooth earbuds mic"
        type == TYPE_BLE_HEADSET -> productName.takeIf { it.isNotBlank() }
            ?.let { "Bluetooth LE mic · $it" } ?: "Bluetooth LE mic"
        else -> buildLabel(type, address, productName)
    }

    fun buildHelperNote(type: Int, address: String, requiresBtSplit: Boolean): String = when {
        requiresBtSplit -> "Split mode: earbuds mic + wired headphones for games/media"
        type == TYPE_BUILTIN_MIC && address == "bottom" -> "Best for voice chat & games"
        type == TYPE_BUILTIN_MIC && address == "back" -> "Secondary mic near the camera"
        type == TYPE_USB_HEADSET || type == TYPE_WIRED_HEADSET -> "Uses the mic on your wired headset"
        type == TYPE_BLUETOOTH_SCO || type == TYPE_BLE_HEADSET -> "Uses Bluetooth earbuds mic (opens SCO link)"
        else -> typeLabel(type)
    }

    fun allPresetsMatch(
        presets: List<PresetRoute>,
        target: MicDeviceKey,
        expectedPresetIds: IntArray = CapturePresets.TARGET,
    ): Boolean {
        val byPreset = presets.associateBy { it.preset }
        return expectedPresetIds.all { presetId ->
            val route = byPreset[presetId] ?: return@all false
            if (route.deviceType != target.type) return@all false
            val routeAddr = route.address.orEmpty()
            routeAddr == target.address ||
                (target.type == TYPE_BLUETOOTH_SCO && BtAddressMatcher.matches(target.address, routeAddr)) ||
                (target.type == TYPE_BLE_HEADSET && BtAddressMatcher.matches(target.address, routeAddr))
        }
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
        if (previousKey != null) {
            val exact = devices.firstOrNull { it.key == previousKey }
            if (exact != null) return exact.key
            if (previousKey.type == TYPE_BLUETOOTH_SCO || previousKey.type == TYPE_BLE_HEADSET) {
                val fuzzy = devices.firstOrNull {
                    it.type == previousKey.type && BtAddressMatcher.matches(previousKey.address, it.address)
                }
                if (fuzzy != null) return fuzzy.key
            }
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
