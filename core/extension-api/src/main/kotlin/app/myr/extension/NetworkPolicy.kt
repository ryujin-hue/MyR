package app.myr.extension

object IpAddressPolicy {
    /** Returns true only for globally routable unicast addresses. */
    fun isPublicAddress(address: ByteArray): Boolean = when (address.size) {
        4 -> isPublicIpv4(address)
        16 -> isPublicIpv6(address)
        else -> false
    }

    private fun isPublicIpv4(bytes: ByteArray): Boolean {
        val a = bytes[0].toInt() and 0xFF
        val b = bytes[1].toInt() and 0xFF
        val c = bytes[2].toInt() and 0xFF
        if (a == 0 || a == 10 || a == 127) return false
        if (a == 100 && b in 64..127) return false
        if (a == 169 && b == 254) return false
        if (a == 172 && b in 16..31) return false
        if (a == 192 && b == 0 && (c == 0 || c == 2)) return false
        if (a == 192 && b == 168) return false
        if (a == 198 && (b == 18 || b == 19)) return false
        if (a == 198 && b == 51 && c == 100) return false
        if (a == 203 && b == 0 && c == 113) return false
        if (a >= 224) return false
        return true
    }

    private fun isPublicIpv6(bytes: ByteArray): Boolean {
        var firstNonZero = -1
        for (i in bytes.indices) {
            if (bytes[i].toInt() != 0) {
                firstNonZero = i
                break
            }
        }
        if (firstNonZero == -1) return false // ::
        if (firstNonZero == 15 && bytes[15].toInt() == 1) return false // ::1
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        // IPv4-mapped / IPv4-compatible forms.
        if (firstNonZero >= 10) {
            var prefixZero = true
            for (i in 0 until 10) if (bytes[i].toInt() != 0) prefixZero = false
            if (prefixZero) {
                val mapped = (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF
                val compatible = bytes[10].toInt() == 0 && bytes[11].toInt() == 0
                if (mapped || compatible) {
                    return isPublicIpv4(bytes.copyOfRange(12, 16))
                }
            }
        }
        if (b0 and 0xFE == 0xFC) return false // unique local fc00::/7
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false // link local fe80::/10
        if ((b0 and 0xFF) == 0xFF) return false // multicast
        // Only global unicast 2000::/3 is accepted.
        if (b0 !in 0x20..0x3F) return false
        if (b0 == 0x20 && b1 == 0x01 && (bytes[2].toInt() and 0xFF) == 0x0D && (bytes[3].toInt() and 0xFF) == 0xB8) return false // documentation
        return true
    }
}
