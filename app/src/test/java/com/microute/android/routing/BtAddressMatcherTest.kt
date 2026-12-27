package com.microute.android.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BtAddressMatcherTest {

    @Test
    fun isRedacted_detectsMaskedPrefixCaseInsensitive() {
        assertTrue(BtAddressMatcher.isRedacted("XX:XX:XX:XX:C5:89"))
        assertTrue(BtAddressMatcher.isRedacted("xx:xx:xx:xx:c5:89"))
        assertFalse(BtAddressMatcher.isRedacted("AA:BB:CC:DD:C5:89"))
        assertFalse(BtAddressMatcher.isRedacted(""))
    }

    @Test
    fun matches_exactAndRedactedSuffix() {
        assertTrue(BtAddressMatcher.matches("AA:BB:CC:DD:C5:89", "aa:bb:cc:dd:c5:89"))
        assertTrue(BtAddressMatcher.matches("XX:XX:XX:XX:C5:89", "AA:BB:CC:DD:C5:89"))
        assertTrue(BtAddressMatcher.matches("AA:BB:CC:DD:C5:89", "XX:XX:XX:XX:C5:89"))
        assertFalse(BtAddressMatcher.matches("XX:XX:XX:XX:C5:89", "AA:BB:CC:DD:11:22"))
        assertFalse(BtAddressMatcher.matches("AA:BB:CC:DD:C5:89", "11:22:33:44:C5:89"))
        assertFalse(BtAddressMatcher.matches("XX:XX:XX:XX:C5:89", ""))
        assertFalse(BtAddressMatcher.matches("", "AA:BB:CC:DD:C5:89"))
    }

    @Test
    fun extractVisibleSuffix_stripsLeadingMaskedOctets() {
        assertEquals("C5:89", BtAddressMatcher.extractVisibleSuffix("XX:XX:XX:XX:C5:89"))
        assertEquals("AA:BB:CC:DD:C5:89", BtAddressMatcher.extractVisibleSuffix("AA:BB:CC:DD:C5:89"))
    }
}
