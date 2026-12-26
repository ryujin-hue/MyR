package app.myr.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    private fun release(vararg assets: String): String =
        """{"tag_name":"v0.2.0","draft":false,"prerelease":false,"assets":[${assets.joinToString(",")}]}"""

    private fun asset(name: String, url: String = "https://github.com/ryujin-hue/MyR/releases/download/v0.2.0/$name"): String =
        """{"name":"$name","browser_download_url":"$url"}"""

    @Test
    fun findsHigherVersionedApkAsset() {
        val body = release(
            asset("notes.txt"),
            asset("MyR-5.apk"),
            asset("MyR-7.apk")
        )
        val update = UpdatePolicy.parseLatestRelease(body, 4)
        assertEquals(7L, update?.versionCode)
        assertEquals("v0.2.0", update?.versionName)
        assertEquals("https://github.com/ryujin-hue/MyR/releases/download/v0.2.0/MyR-7.apk", update?.downloadUrl)
        assertNull(UpdatePolicy.parseLatestRelease(body, 7))
        assertNull(UpdatePolicy.parseLatestRelease(release(asset("MyR-1.apk")), 4))
    }

    @Test
    fun ignoresUntrustedAssetUrls() {
        val body = release(
            asset("MyR-9.apk", "https://evil.example/ryujin-hue/MyR/releases/download/v0.2.0/MyR-9.apk"),
            asset("MyR-8.apk", "http://github.com/ryujin-hue/MyR/releases/download/v0.2.0/MyR-8.apk"),
            asset("MyR-7.apk", "https://github.com/other/repo/releases/download/v0.2.0/MyR-7.apk"),
            asset("MyR-6.apk", "https://github.com/ryujin-hue/MyR/releases/download/v0.2.0/../MyR-6.apk")
        )
        assertNull(UpdatePolicy.parseLatestRelease(body, 1))
        assertFalse(UpdatePolicy.isAllowedDownloadUrl("https://github.com/ryujin-hue/MyR/releases/download/v1/MyR-1.apk".replace("v1", "../v1")))
        assertTrue(UpdatePolicy.isAllowedDownloadUrl("https://github.com/ryujin-hue/MyR/releases/download/v1/MyR-1.apk"))
    }

    @Test
    fun rejectsDraftAndOversizedOrInvalidMetadata() {
        assertThrows(IllegalArgumentException::class.java) {
            UpdatePolicy.parseLatestRelease("""{"tag_name":"v1","draft":true,"assets":[]}""", 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdatePolicy.parseLatestRelease("not json", 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdatePolicy.parseLatestRelease("{\"pad\":\"" + "x".repeat(UpdatePolicy.MAX_RELEASE_BYTES) + "\"}", 1)
        }
        assertNull(UpdatePolicy.parseLatestRelease("""{"tag_name":"v1","assets":[]}""", 1))
    }
}
