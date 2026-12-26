package app.myr.extension

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ed25519Test {
    private fun hex(value: String): ByteArray =
        value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun verifiesRfc8032Vector1() {
        val publicKey = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
        val signature = hex(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
        )
        assertTrue(Ed25519.verify(publicKey, ByteArray(0), signature))
        assertFalse(Ed25519.verify(publicKey, byteArrayOf(1), signature))
    }

    @Test
    fun verifiesRfc8032Vector2() {
        val publicKey = hex("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c")
        val signature = hex(
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da" +
                "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00"
        )
        assertTrue(Ed25519.verify(publicKey, byteArrayOf(0x72), signature))
        assertFalse(Ed25519.verify(publicKey, byteArrayOf(0x73), signature))
    }

    @Test
    fun rejectsMalformedInputs() {
        val publicKey = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
        assertFalse(Ed25519.verify(ByteArray(31), ByteArray(0), ByteArray(64)))
        assertFalse(Ed25519.verify(publicKey, ByteArray(0), ByteArray(63)))
        assertFalse(Ed25519.verify(publicKey, ByteArray(0), ByteArray(64)))
    }

    @Test
    fun hashingProducesExpectedDigest() {
        org.junit.Assert.assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Hashing.sha256Hex(ByteArray(0))
        )
        org.junit.Assert.assertNull(Hashing.decodeHexOrNull("abc"))
        org.junit.Assert.assertNotNull(Hashing.decodeHexOrNull("00ff"))
    }
}
