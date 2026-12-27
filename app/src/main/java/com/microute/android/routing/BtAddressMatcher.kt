package com.microute.android.routing

/**
 * Matches Bluetooth device addresses across redacted app-process strings ("XX:XX:XX:XX:C5:89")
 * and unredacted shell-process strings ("AA:BB:CC:DD:C5:89").
 */
object BtAddressMatcher {
    private val REDACTED_PREFIX = Regex("^(?:[xX]{2}:)+")

    fun isRedacted(address: String): Boolean =
        address.startsWith("XX:", ignoreCase = true)

    fun matches(requestedAddress: String, candidateAddress: String): Boolean {
        val req = requestedAddress.trim()
        val cand = candidateAddress.trim()
        if (req.equals(cand, ignoreCase = true)) return true
        if (req.isEmpty() || cand.isEmpty()) return false

        val reqSuffix = extractVisibleSuffix(req)
        val candSuffix = extractVisibleSuffix(cand)
        if ((isRedacted(req) || isRedacted(cand)) && reqSuffix.length >= 5 && candSuffix.length >= 5) {
            return cand.endsWith(reqSuffix, ignoreCase = true) ||
                req.endsWith(candSuffix, ignoreCase = true)
        }
        return false
    }

    fun extractVisibleSuffix(address: String): String {
        return address.trim().replace(REDACTED_PREFIX, "")
    }
}
