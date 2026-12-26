package app.myr.extension

import org.json.JSONObject
import java.net.URI

data class CatalogEntry(
    val id: String,
    val name: String,
    val version: String,
    val manifestUrl: String,
    val manifestSha256: String,
    val sourceSha256: String
)

object CatalogContract {
    const val MAX_INDEX_BYTES = 512 * 1024
    const val MAX_ENTRIES = 200
    private const val REPOSITORY_PREFIX = "/ryujin-hue/MyR-Extensions/"
    private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
    private val VERSION_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,39}")

    fun parsePublicKey(base64: String): ByteArray {
        require(base64.isNotBlank()) { "Extension signing public key is not configured" }
        val key = Hashing.decodeBase64OrNull(base64.trim()) ?: throw IllegalArgumentException("Invalid signing public key encoding")
        require(key.size == 32) { "Signing public key must be 32 bytes" }
        return key
    }

    fun verifyIndex(indexBytes: ByteArray, publicKey: ByteArray): List<CatalogEntry> {
        require(indexBytes.size in 2..MAX_INDEX_BYTES) { "Extension index exceeds the size limit" }
        val text = indexBytes.toString(Charsets.UTF_8)
        JsonGuard.requireBoundedJson(text, MAX_INDEX_BYTES)
        val index = runCatching { JSONObject(text) }.getOrElse { throw IllegalArgumentException("Extension index is not valid JSON") }
        require(index.opt("schemaVersion") == 1) { "Unsupported extension index schema" }
        val signatureValue = index.opt("signature") as? String
            ?: throw IllegalArgumentException("Extension index is not signed")
        val signature = Hashing.decodeBase64OrNull(signatureValue)
            ?: throw IllegalArgumentException("Extension index signature is not valid base64")
        require(signature.size == 64) { "Extension index signature has an invalid length" }
        val unsigned = JSONObject(index.toString())
        unsigned.remove("signature")
        val payload = CanonicalJson.canonicalize(unsigned).toByteArray(Charsets.UTF_8)
        require(Ed25519.verify(publicKey, payload, signature)) { "Extension index signature verification failed" }

        val entriesArray = index.optJSONArray("extensions") ?: throw IllegalArgumentException("Extension index has no extensions list")
        require(entriesArray.length() <= MAX_ENTRIES) { "Extension index entry limit exceeded" }
        val seen = HashSet<String>()
        val entries = ArrayList<CatalogEntry>()
        for (i in 0 until entriesArray.length()) {
            val item = entriesArray.opt(i) as? JSONObject ?: throw IllegalArgumentException("Invalid extension index entry")
            val allowedKeys = setOf("id", "name", "version", "manifestUrl", "manifestSha256", "sourceSha256")
            require(item.keys().asSequence().toSet() == allowedKeys) { "Extension index entry has missing or unknown fields" }
            val id = item.getString("id")
            val name = item.getString("name")
            val version = item.getString("version")
            val manifestUrl = item.getString("manifestUrl")
            val manifestSha256 = item.getString("manifestSha256")
            val sourceSha256 = item.getString("sourceSha256")
            require(ExtensionManifest.ID_PATTERN.matches(id)) { "Invalid extension id in index" }
            require(seen.add(id)) { "Duplicate extension id in index" }
            require(name.isNotBlank() && name.length <= 80) { "Invalid extension name in index" }
            require(VERSION_PATTERN.matches(version)) { "Invalid extension version in index" }
            require(SHA256_PATTERN.matches(manifestSha256) && SHA256_PATTERN.matches(sourceSha256)) {
                "Invalid artifact hash in index"
            }
            validateManifestUrl(manifestUrl, id)
            entries.add(CatalogEntry(id, name, version, manifestUrl, manifestSha256, sourceSha256))
        }
        return entries
    }

    fun verifyArtifact(bytes: ByteArray, expectedSha256: String, maxBytes: Int, label: String) {
        require(bytes.size <= maxBytes) { "$label exceeds the size limit" }
        require(SHA256_PATTERN.matches(expectedSha256)) { "Invalid hash for $label" }
        val actual = Hashing.sha256Hex(bytes)
        require(Hashing.constantTimeEquals(actual.toByteArray(), expectedSha256.toByteArray())) {
            "SHA-256 mismatch for $label"
        }
    }

    fun sourceUrlFor(entry: CatalogEntry): String {
        val manifestUrl = entry.manifestUrl
        validateManifestUrl(manifestUrl, entry.id)
        val resolved = URI(manifestUrl).resolve("source.json")
        require(UrlPolicy.isAllowed(resolved, setOf("raw.githubusercontent.com"))) { "Source URL is not permitted" }
        require(resolved.path == "/ryujin-hue/MyR-Extensions/main/extensions/${entry.id}/source.json" || resolved.path.endsWith("/extensions/${entry.id}/source.json")) {
            "Source URL path is not permitted"
        }
        return resolved.toString()
    }

    private fun validateManifestUrl(raw: String, id: String) {
        val uri = runCatching { URI(raw) }.getOrElse { throw IllegalArgumentException("Invalid manifest URL") }
        require(UrlPolicy.isAllowed(uri, setOf("raw.githubusercontent.com"))) { "Manifest URL is not permitted" }
        require(raw.length <= 512) { "Manifest URL is too long" }
        val path = uri.path ?: ""
        require(path.startsWith(REPOSITORY_PREFIX) && path.endsWith("/extensions/$id/manifest.json")) {
            "Manifest URL is not in the extension repository layout"
        }
        require(".." !in path.split("/")) { "Invalid manifest URL path" }
    }
}
