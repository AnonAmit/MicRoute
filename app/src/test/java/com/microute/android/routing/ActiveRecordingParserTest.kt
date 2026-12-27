package com.microute.android.routing

import com.microute.android.model.MicDeviceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ActiveRecordingParserTest {

    private val sampleAudioDump = """
        RecordActivityMonitor dump time: 21:29:10
        riid 168095; active? true
          session:196641 -- source client=MIC, dev=1ch 16000Hz ENCODING_PCM_16BIT -- uid:10559 -- patch:24751 -- pack:com.pubg.imobile -- format client=1ch 16000Hz ENCODING_PCM_16BIT, dev=1ch 16000Hz ENCODING_PCM_16BIT -- silenced:false -- effects client=, dev=
    """.trimIndent()

    private val samplePolicyBuiltIn = """
         Inputs (1):
          1. Port ID: 24749; 0x0001 (AUDIO_INPUT_FLAG_FAST); I/O handle: 9446
             AUDIO_FORMAT_PCM_16_BIT; 16000; Channel mask: 0x10
             Devices: AUDIO_DEVICE_IN_BUILTIN_MIC, @:bottom
             AudioRecord Clients (1):
              1. Port ID: 24750; Session ID: 196641; uid 10559; State: Active
                 Attributes: { Content type: AUDIO_CONTENT_TYPE_UNKNOWN Usage: AUDIO_USAGE_UNKNOWN Source: AUDIO_SOURCE_MIC Flags: 0x0 Tags:  }
         Total Effects CPU: 0.000000 MIPS
    """.trimIndent()

    private val samplePolicyUsb = samplePolicyBuiltIn
        .replace("AUDIO_DEVICE_IN_BUILTIN_MIC, @:bottom", "AUDIO_DEVICE_IN_USB_HEADSET, @:card=1;device=0")

    @Test
    fun parseActiveRecordings_matchesBgmiBuiltInMic() {
        val list = ActiveRecordingParser.parseActiveRecordings(sampleAudioDump, samplePolicyBuiltIn)
        assertEquals(1, list.size)
        val rec = list[0]
        assertEquals("com.pubg.imobile", rec.packageName)
        assertEquals("MIC", rec.source)
        assertEquals(15, rec.deviceType)
        assertEquals("bottom", rec.deviceAddress)
        assertEquals(false, rec.silenced)

        val matched = ActiveRecordingParser.findMatchingRecording(list, MicDeviceKey(15, "bottom"))
        assertNotNull(matched)
        assertEquals("com.pubg.imobile", matched?.packageName)
        assertNull(ActiveRecordingParser.findMatchingRecording(list, MicDeviceKey(15, "back")))
    }

    @Test
    fun findMatchingRecording_returnsNullWhenOnUsbHeadset() {
        val list = ActiveRecordingParser.parseActiveRecordings(sampleAudioDump, samplePolicyUsb)
        assertEquals(22, list[0].deviceType)
        assertNull(ActiveRecordingParser.findMatchingRecording(list, MicDeviceKey(15, "bottom")))
    }
}
