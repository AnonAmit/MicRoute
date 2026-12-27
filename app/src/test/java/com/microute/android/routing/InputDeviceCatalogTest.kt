package com.microute.android.routing

import com.microute.android.model.CapturePresets
import com.microute.android.model.MicDeviceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputDeviceCatalogTest {

    @Test
    fun filterAndSort_keepsPhysicalInputsAndDistinguishesBuiltInMics() {
        val raw = listOf(
            RawInputDevice(id = 19, type = 18, address = "", productName = "A001", isSource = true), // telephony
            RawInputDevice(id = 27, type = 25, address = "0", productName = "A001", isSource = true), // remote submix
            RawInputDevice(id = 21, type = 16, address = "", productName = "A001", isSource = true), // fm tuner
            RawInputDevice(id = 22, type = 28, address = "", productName = "A001", isSource = true), // echo ref
            RawInputDevice(id = 24738, type = 22, address = "card=1;device=0", productName = "USB Audio", isSource = true),
            RawInputDevice(id = 17, type = 15, address = "back", productName = "A001", isSource = true),
            RawInputDevice(id = 16, type = 15, address = "bottom", productName = "A001", isSource = true),
            RawInputDevice(id = 99, type = 15, address = "sink", productName = "A001", isSource = false),
        )

        val result = InputDeviceCatalog.filterAndSort(raw)

        assertEquals(3, result.size)
        assertEquals("bottom", result[0].address)
        assertEquals("Built-in mic (bottom)", result[0].label)
        assertEquals("back", result[1].address)
        assertEquals("Built-in mic (back)", result[1].label)
        assertEquals(InputDeviceCatalog.TYPE_USB_HEADSET, result[2].type)
        assertEquals("USB headset mic · USB Audio", result[2].label)
    }

    @Test
    fun pickDefaultSelection_prefersBottomThenPreservesKeyAcrossReplug() {
        val bottom = InputDeviceCatalog.filterAndSort(
            listOf(
                RawInputDevice(id = 17, type = 15, address = "back", productName = "A001", isSource = true),
                RawInputDevice(id = 16, type = 15, address = "bottom", productName = "A001", isSource = true),
                RawInputDevice(id = 24738, type = 22, address = "card=1;device=0", productName = "USB Audio", isSource = true),
            ),
        )

        assertEquals(MicDeviceKey(15, "bottom"), InputDeviceCatalog.pickDefaultSelection(bottom, null))
        assertEquals(
            MicDeviceKey(15, "back"),
            InputDeviceCatalog.pickDefaultSelection(bottom, MicDeviceKey(15, "back")),
        )
        assertEquals(
            MicDeviceKey(15, "bottom"),
            InputDeviceCatalog.pickDefaultSelection(bottom, MicDeviceKey(22, "card=9;device=0")),
        )
        assertNull(InputDeviceCatalog.pickDefaultSelection(emptyList(), MicDeviceKey(15, "bottom")))
    }

    @Test
    fun formatAndParsePresetEntries_handlesPipeCharsAndEmptyValues() {
        val entries = arrayOf(
            InputDeviceCatalog.formatPresetEntry(CapturePresets.MIC, 15, "bottom", "A001|mic"),
            InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_COMMUNICATION, null, null, null),
            "malformed",
        )

        val parsed = InputDeviceCatalog.parsePresetEntries(entries)

        assertEquals(2, parsed.size)
        assertEquals(CapturePresets.MIC, parsed[0].preset)
        assertEquals(15, parsed[0].deviceType)
        assertEquals("bottom", parsed[0].address)
        assertEquals("A001 mic", parsed[0].name)
        assertEquals(CapturePresets.VOICE_COMMUNICATION, parsed[1].preset)
        assertFalse(parsed[1].isSet)
    }

    @Test
    fun allPresetsMatch_andAllPresetsCleared_requireAllTargetPresets() {
        val target = MicDeviceKey(15, "bottom")
        val allMatched = InputDeviceCatalog.parsePresetEntries(
            arrayOf(
                InputDeviceCatalog.formatPresetEntry(CapturePresets.MIC, 15, "bottom", "A001"),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_COMMUNICATION, 15, "bottom", "A001"),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_RECOGNITION, 15, "bottom", "A001"),
            ),
        )
        val missingVoiceRec = InputDeviceCatalog.parsePresetEntries(
            arrayOf(
                InputDeviceCatalog.formatPresetEntry(CapturePresets.MIC, 15, "bottom", "A001"),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_COMMUNICATION, 15, "bottom", "A001"),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_RECOGNITION, null, null, null),
            ),
        )
        val allCleared = InputDeviceCatalog.parsePresetEntries(
            arrayOf(
                InputDeviceCatalog.formatPresetEntry(CapturePresets.MIC, null, null, null),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_COMMUNICATION, null, null, null),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_RECOGNITION, null, null, null),
            ),
        )

        assertTrue(InputDeviceCatalog.allPresetsMatch(allMatched, target))
        assertFalse(InputDeviceCatalog.allPresetsMatch(missingVoiceRec, target))
        assertFalse(InputDeviceCatalog.allPresetsMatch(allMatched, MicDeviceKey(15, "back")))
        assertTrue(InputDeviceCatalog.allPresetsCleared(allCleared))
        assertFalse(InputDeviceCatalog.allPresetsCleared(missingVoiceRec))
    }

    @Test
    fun buildFriendlyLabel_andHelperNote_usePlainEnglish() {
        assertEquals("Phone bottom mic", InputDeviceCatalog.buildFriendlyLabel(15, "bottom", "A001"))
        assertEquals("Phone top/back mic", InputDeviceCatalog.buildFriendlyLabel(15, "back", "A001"))
        assertEquals("Wired headset mic", InputDeviceCatalog.buildFriendlyLabel(22, "card=0;device=0", "USB Audio"))
        assertEquals(
            "Earbuds mic · CMF Buds 2a",
            InputDeviceCatalog.buildFriendlyLabel(7, "XX:XX:XX:XX:C5:89", "CMF Buds 2a"),
        )
        assertTrue(
            InputDeviceCatalog.buildHelperNote(7, "AA:BB:CC:DD:C5:89", requiresBtSplit = true)
                .contains("Split mode"),
        )
    }

    @Test
    fun btRedactedAddress_matchesInAllPresetsMatchAndPickDefaultSelection() {
        val redactedKey = MicDeviceKey(InputDeviceCatalog.TYPE_BLUETOOTH_SCO, "XX:XX:XX:XX:C5:89")
        val presets = InputDeviceCatalog.parsePresetEntries(
            arrayOf(
                InputDeviceCatalog.formatPresetEntry(CapturePresets.MIC, 7, "AA:BB:CC:DD:C5:89", "CMF Buds 2a"),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_COMMUNICATION, 7, "AA:BB:CC:DD:C5:89", "CMF Buds 2a"),
                InputDeviceCatalog.formatPresetEntry(CapturePresets.VOICE_RECOGNITION, 7, "AA:BB:CC:DD:C5:89", "CMF Buds 2a"),
            ),
        )
        assertTrue(InputDeviceCatalog.allPresetsMatch(presets, redactedKey))

        val devices = InputDeviceCatalog.filterAndSort(
            listOf(
                RawInputDevice(id = 16, type = 15, address = "bottom", productName = "A001", isSource = true),
                RawInputDevice(id = 40, type = 7, address = "AA:BB:CC:DD:C5:89", productName = "CMF Buds 2a", isSource = true),
            ),
        )
        assertEquals(
            MicDeviceKey(7, "AA:BB:CC:DD:C5:89"),
            InputDeviceCatalog.pickDefaultSelection(devices, redactedKey),
        )
    }
}
