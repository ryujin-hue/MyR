package app.myr.extension

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class CatalogContractTest {
    private fun keyPair(): Pair<ByteArray, java.security.PrivateKey> {
        val generator = KeyPairGenerator.getInstance("Ed25519")
        val pair = generator.generateKeyPair()
        val publicKey = pair.public.encoded.takeLast(32).toByteArray()
        return publicKey to pair.private
    }

    private fun sign(privateKey: java.security.PrivateKey, payload: ByteArray): String {
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(privateKey)
        signer.update(payload)
        return Base64.getEncoder().encodeToString(signer.sign())
    }

    private fun entry(
        id: String = "org.example.source",
        manifestUrl: String = "https://raw.githubusercontent.com/ryujin-hue/MyR-Extensions/main/extensions/$id/manifest.json"
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", "Example Source")
        put("version", "1.0.0")
        put("manifestUrl", manifestUrl)
        put("manifestSha256", "a".repeat(64))
        put("sourceSha256", "b".repeat(64))
    }

    private fun signedIndex(privateKey: java.security.PrivateKey, entries: JSONArray): ByteArray {
        val unsigned = JSONObject().apply {
            put("schemaVersion", 1)
            put("repository", "MyR-Extensions")
            put("generatedAt", JSONObject.NULL)
            put("extensions", entries)
        }
        val signature = sign(privateKey, CanonicalJson.canonicalize(unsigned).toByteArray(Charsets.UTF_8))
        val signed = JSONObject(unsigned.toString())
        signed.put("signature", signature)
        return signed.toString().toByteArray(Charsets.UTF_8)
    }

    @Test
    fun verifiesSignedIndexAndParsesEntries() {
        val (publicKey, privateKey) = keyPair()
        val index = signedIndex(privateKey, JSONArray().put(entry()))
        val entries = CatalogContract.verifyIndex(index, publicKey)
        assertEquals(1, entries.size)
        assertEquals("org.example.source", entries[0].id)
        assertEquals(
            "https://raw.githubusercontent.com/ryujin-hue/MyR-Extensions/main/extensions/org.example.source/source.json",
            CatalogContract.sourceUrlFor(entries[0])
        )
    }

    @Test
    fun rejectsTamperedOrUnsignedIndex() {
        val (publicKey, privateKey) = keyPair()
        val valid = signedIndex(privateKey, JSONArray().put(entry())).toString(Charsets.UTF_8)
        val tampered = valid.replace("Example Source", "Evil Source")
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(tampered.toByteArray(Charsets.UTF_8), publicKey)
        }
        val unsigned = JSONObject(valid).apply { put("signature", JSONObject.NULL) }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(unsigned.toString().toByteArray(Charsets.UTF_8), publicKey)
        }
        val other = keyPair().first
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(valid.toByteArray(Charsets.UTF_8), other)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex("not json".toByteArray(Charsets.UTF_8), publicKey)
        }
    }

    @Test
    fun rejectsInvalidCatalogEntries() {
        val (publicKey, privateKey) = keyPair()
        val duplicate = signedIndex(privateKey, JSONArray().put(entry()).put(entry()))
        assertThrows(IllegalArgumentException::class.java) { CatalogContract.verifyIndex(duplicate, publicKey) }

        val badHash = entry().apply { put("manifestSha256", "xyz") }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(signedIndex(privateKey, JSONArray().put(badHash)), publicKey)
        }

        val badUrl = entry(id = "org.example.source").apply {
            put("manifestUrl", "https://evil.example/extensions/org.example.source/manifest.json")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(signedIndex(privateKey, JSONArray().put(badUrl)), publicKey)
        }

        val traversal = entry(
            manifestUrl = "https://raw.githubusercontent.com/ryujin-hue/MyR-Extensions/main/extensions/org.example.source/../../evil/manifest.json"
        )
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(signedIndex(privateKey, JSONArray().put(traversal)), publicKey)
        }

        val missingHash = entry().apply { remove("sourceSha256") }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyIndex(signedIndex(privateKey, JSONArray().put(missingHash)), publicKey)
        }
    }

    @Test
    fun verifiesArtifactsBySha256() {
        val bytes = "hello".toByteArray()
        CatalogContract.verifyArtifact(bytes, Hashing.sha256Hex(bytes), 100, "file")
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyArtifact(bytes, "0".repeat(64), 100, "file")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.verifyArtifact(bytes, Hashing.sha256Hex(bytes), 2, "file")
        }
    }

    @Test
    fun parsesPublicKeyStrictly() {
        val key = ByteArray(32) { it.toByte() }
        assertEquals(32, CatalogContract.parsePublicKey(Base64.getEncoder().encodeToString(key)).size)
        assertThrows(IllegalArgumentException::class.java) { CatalogContract.parsePublicKey("") }
        assertThrows(IllegalArgumentException::class.java) { CatalogContract.parsePublicKey("not base64!") }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogContract.parsePublicKey(Base64.getEncoder().encodeToString(ByteArray(31)))
        }
    }
}
