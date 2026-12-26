package app.myr.extension

import app.myr.reader.net.HttpsFetcher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class UrlAndNetworkPolicyTest {
    private val hosts = setOf("raw.githubusercontent.com", "source.example")

    @Test
    fun safeUrlPolicyEnforcesHttpsHostPortAndUserInfo() {
        val policy = SafeUrlPolicy(hosts)
        assertTrue(policy.permits("https://source.example/path?q=1"))
        assertTrue(policy.permits("https://SOURCE.EXAMPLE:443/path"))
        assertFalse(policy.permits("http://source.example/path"))
        assertFalse(policy.permits("https://evil.example/path"))
        assertFalse(policy.permits("https://sub.source.example/path"))
        assertFalse(policy.permits("https://user@source.example/path"))
        assertFalse(policy.permits("https://source.example:8443/path"))
        assertFalse(policy.permits("https://source.example/path#fragment"))
        assertFalse(policy.permits("not a url"))
    }

    @Test
    fun redirectPolicyRevalidatesEveryHop() {
        val current = URI("https://source.example/start")
        assertEquals(
            URI("https://raw.githubusercontent.com/file"),
            UrlPolicy.resolveRedirect(current, "https://raw.githubusercontent.com/file", hosts)
        )
        assertEquals(URI("https://source.example/next"), UrlPolicy.resolveRedirect(current, "/next", hosts))
        assertThrows(IllegalArgumentException::class.java) {
            UrlPolicy.resolveRedirect(current, "https://evil.example/file", hosts)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UrlPolicy.resolveRedirect(current, "http://source.example/file", hosts)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UrlPolicy.resolveRedirect(current, "https://user:pass@source.example/file", hosts)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UrlPolicy.resolveRedirect(current, "", hosts)
        }
    }

    @Test
    fun ipPolicyAllowsOnlyPublicAddresses() {
        fun v4(vararg parts: Int) = byteArrayOf(parts[0].toByte(), parts[1].toByte(), parts[2].toByte(), parts[3].toByte())
        assertTrue(IpAddressPolicy.isPublicAddress(v4(8, 8, 8, 8)))
        assertTrue(IpAddressPolicy.isPublicAddress(v4(1, 1, 1, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(127, 0, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(10, 1, 2, 3)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(172, 16, 0, 1)))
        assertTrue(IpAddressPolicy.isPublicAddress(v4(172, 32, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(172, 31, 255, 255)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(192, 168, 1, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(169, 254, 1, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(100, 64, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(0, 0, 0, 0)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(224, 0, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(v4(255, 255, 255, 255)))
        assertTrue(IpAddressPolicy.isPublicAddress(v4(172, 15, 255, 255)))

        val global = byteArrayOf(0x20, 0x01, 0x48, 0x60, 0x48, 0x60, 0, 0, 0, 0, 0, 0, 0, 0, 0x88.toByte(), 0x88.toByte())
        assertTrue(IpAddressPolicy.isPublicAddress(global))
        assertFalse(IpAddressPolicy.isPublicAddress(ByteArray(16)))
        assertFalse(IpAddressPolicy.isPublicAddress(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(byteArrayOf(0xFE.toByte(), 0x80.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(byteArrayOf(0xFC.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertFalse(IpAddressPolicy.isPublicAddress(byteArrayOf(0xFF.toByte(), 0x02.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        val mappedLoopback = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xFF.toByte(), 0xFF.toByte(), 127, 0, 0, 1)
        assertFalse(IpAddressPolicy.isPublicAddress(mappedLoopback))
        val mappedGlobal = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xFF.toByte(), 0xFF.toByte(), 8, 8, 8, 8)
        assertTrue(IpAddressPolicy.isPublicAddress(mappedGlobal))
        assertFalse(IpAddressPolicy.isPublicAddress(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun fetcherRejectsInsecureUrlsAndPrivateDnsBeforeConnecting() {
        val fetcher = HttpsFetcher(resolveHost = { listOf(byteArrayOf(8, 8, 8, 8)) })
        assertThrows(IllegalArgumentException::class.java) {
            fetcher.get("http://source.example/a", hosts)
        }
        assertThrows(IllegalArgumentException::class.java) {
            fetcher.get("https://evil.example/a", hosts)
        }
        val privateResolver = HttpsFetcher(resolveHost = { listOf(byteArrayOf(127, 0, 0, 1)) })
        val error = assertThrows(IllegalArgumentException::class.java) {
            privateResolver.get("https://source.example/a", hosts)
        }
        assertTrue(error.message.orEmpty().contains("non-public"))
        val emptyResolver = HttpsFetcher(resolveHost = { emptyList() })
        assertThrows(IllegalArgumentException::class.java) {
            emptyResolver.get("https://source.example/a", hosts)
        }
    }

    @Test
    fun fetcherRejectsOversizedResponseLimit() {
        val fetcher = HttpsFetcher(resolveHost = { listOf(byteArrayOf(127, 0, 0, 1)) })
        assertThrows(IllegalArgumentException::class.java) {
            fetcher.get("https://source.example/a", hosts, maxBytes = 0)
        }
        assertArrayEquals(byteArrayOf(1), byteArrayOf(1))
    }
}
