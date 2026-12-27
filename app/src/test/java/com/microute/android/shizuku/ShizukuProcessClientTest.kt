package com.microute.android.shizuku

import com.microute.android.model.CapturePresets
import com.microute.android.service.MicRouteUserService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuProcessClientTest {

    @Test
    fun parseCliOutput_parsesSuccessCodeAndPresetReadback() {
        val stdout = """
            CODE|0
            PRESET|1|15|bottom|A001
            PRESET|7|15|bottom|A001
        """.trimIndent()

        val result = ShizukuProcessClient.parseCliOutput(stdout, "", 0)

        assertEquals(MicRouteUserService.AUDIO_SYSTEM_SUCCESS, result.code)
        assertEquals("", result.error)
        assertEquals(2, result.presets.size)
        assertEquals(CapturePresets.MIC, result.presets[0].preset)
        assertEquals(15, result.presets[0].deviceType)
        assertEquals("bottom", result.presets[0].address)
    }

    @Test
    fun parseCliOutput_parsesResetClearedPresets() {
        val stdout = """
            CODE|0
            PRESET|1|NONE||
            PRESET|7|NONE||
        """.trimIndent()

        val result = ShizukuProcessClient.parseCliOutput(stdout, "", 0)

        assertEquals(0, result.code)
        assertEquals(2, result.presets.size)
        assertFalse(result.presets[0].isSet)
        assertFalse(result.presets[1].isSet)
    }

    @Test
    fun parseCliOutput_surfacesErrorCodeAndMessage() {
        val stdout = """
            CODE|-103
            ERR|SecurityException: missing MODIFY_AUDIO_ROUTING
        """.trimIndent()

        val result = ShizukuProcessClient.parseCliOutput(stdout, "", 1)

        assertEquals(MicRouteUserService.ERR_PERMISSION_DENIED, result.code)
        assertTrue(result.error.contains("MODIFY_AUDIO_ROUTING"))
    }

    @Test
    fun parseCliOutput_handlesMissingCodeUsingStderr() {
        val result = ShizukuProcessClient.parseCliOutput("", "ClassNotFoundException", 1)

        assertEquals(MicRouteUserService.ERR_UNEXPECTED, result.code)
        assertTrue(result.error.contains("ClassNotFoundException"))
    }

    @Test
    fun parseCliOutput_parsesBtHfpDevicesScoAndPinnedOutput() {
        val stdout = """
            CODE|0
            BT_HFP|AA:BB:CC:DD:C5:89|CMF Buds 2a|true|12
            BT_HFP|11:22:33:44:55:66|Headset B|false|10
            SCO|true|12
            OUT|5|USB_HEADSET:card=0;device=0
            PRESET|1|7|AA:BB:CC:DD:C5:89|CMF Buds 2a
        """.trimIndent()

        val result = ShizukuProcessClient.parseCliOutput(stdout, "", 0)

        assertEquals(0, result.code)
        assertEquals(2, result.btHfpDevices.size)
        assertEquals("AA:BB:CC:DD:C5:89", result.btHfpDevices[0].address)
        assertEquals("CMF Buds 2a", result.btHfpDevices[0].name)
        assertTrue(result.btHfpDevices[0].isActive)
        assertEquals(12, result.btHfpDevices[0].audioState)
        assertFalse(result.btHfpDevices[1].isActive)
        assertEquals(10, result.btHfpDevices[1].audioState)
        assertTrue(result.scoStarted)
        assertEquals(12, result.scoAudioState)
        assertEquals("USB_HEADSET:card=0;device=0", result.pinnedOutput)
        assertEquals(1, result.presets.size)
        assertEquals(7, result.presets[0].deviceType)
    }
}
