package app.myr.reader.ext

import app.myr.extension.CatalogContract
import app.myr.extension.CatalogEntry
import app.myr.extension.DeclarativeSource
import app.myr.extension.ExtensionManifest
import app.myr.extension.ExtensionManifestValidator
import app.myr.extension.JsonGuard
import app.myr.extension.SourceContract
import app.myr.reader.net.Fetcher
import org.json.JSONObject
import java.io.File
import java.net.URI

data class InstalledExtension(
    val entry: CatalogEntry?,
    val manifest: ExtensionManifest,
    val source: DeclarativeSource
) {
    val id: String get() = manifest.id
    val baseHost: String get() = URI(manifest.baseUrl).host
}

/**
 * Installs and loads declarative extensions. Nothing is trusted until the repository index passes
 * Ed25519 verification and each artifact matches its catalog SHA-256 hash.
 */
class ExtensionRepository(
    private val filesDir: File,
    private val fetcher: Fetcher,
    private val publicKeyBase64: String
) {
    private val extensionsDir = File(filesDir, "extensions")

    @Synchronized
    fun fetchCatalog(): List<CatalogEntry> {
        val key = CatalogContract.parsePublicKey(publicKeyBase64)
        val bytes = fetcher.get(CATALOG_URL, ALLOWED_HOSTS, CatalogContract.MAX_INDEX_BYTES)
        return CatalogContract.verifyIndex(bytes, key)
    }

    @Synchronized
    fun install(entry: CatalogEntry): InstalledExtension {
        val manifestBytes = fetcher.get(entry.manifestUrl, ALLOWED_HOSTS, MAX_FILE_BYTES)
        CatalogContract.verifyArtifact(manifestBytes, entry.manifestSha256, MAX_FILE_BYTES, "extension manifest")
        val manifestText = manifestBytes.toString(Charsets.UTF_8)
        JsonGuard.requireBoundedJson(manifestText, MAX_FILE_BYTES)
        val manifest = SourceContract.parseManifest(JSONObject(manifestText))
        require(manifest.id == entry.id && manifest.name == entry.name && manifest.version == entry.version) {
            "Extension manifest does not match the catalog entry"
        }
        val sourceUrl = CatalogContract.sourceUrlFor(entry)
        val sourceBytes = fetcher.get(sourceUrl, ALLOWED_HOSTS, MAX_FILE_BYTES)
        CatalogContract.verifyArtifact(sourceBytes, entry.sourceSha256, MAX_FILE_BYTES, "extension source")
        val sourceText = sourceBytes.toString(Charsets.UTF_8)
        JsonGuard.requireBoundedJson(sourceText, MAX_FILE_BYTES)
        val source = SourceContract.parseSource(JSONObject(sourceText), manifest)

        val targetDir = File(extensionsDir, manifest.id)
        require(targetDir.canonicalPath.startsWith(extensionsDir.canonicalPath + File.separator)) {
            "Invalid extension storage path"
        }
        require(targetDir.mkdirs() || targetDir.isDirectory) { "Unable to create extension directory" }
        writeAtomic(File(targetDir, "manifest.json"), manifestBytes)
        writeAtomic(File(targetDir, "source.json"), sourceBytes)
        return InstalledExtension(entry, manifest, source)
    }

    @Synchronized
    fun installed(): List<InstalledExtension> {
        if (!extensionsDir.isDirectory) return emptyList()
        val dirs = extensionsDir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir -> runCatching { loadInstalled(dir) }.getOrNull() }
            .sortedBy { it.manifest.name.lowercase() }
    }

    @Synchronized
    fun find(id: String): InstalledExtension? = installed().firstOrNull { it.id == id }

    @Synchronized
    fun uninstall(id: String) {
        require(ExtensionManifestValidator.validateId(id)) { "Invalid extension id" }
        val dir = File(extensionsDir, id)
        if (!dir.exists()) return
        require(dir.canonicalPath.startsWith(extensionsDir.canonicalPath + File.separator)) {
            "Invalid extension storage path"
        }
        check(dir.deleteRecursively()) { "Unable to remove extension" }
    }

    private fun loadInstalled(dir: File): InstalledExtension {
        val id = dir.name
        require(ExtensionManifestValidator.validateId(id)) { "Invalid extension directory name" }
        val manifestFile = File(dir, "manifest.json")
        val sourceFile = File(dir, "source.json")
        require(manifestFile.isFile && sourceFile.isFile) { "Extension files are missing" }
        require(manifestFile.length() in 2..MAX_FILE_BYTES && sourceFile.length() in 2..MAX_FILE_BYTES) {
            "Extension file exceeds size limit"
        }
        val manifestText = manifestFile.readText(Charsets.UTF_8)
        val sourceText = sourceFile.readText(Charsets.UTF_8)
        JsonGuard.requireBoundedJson(manifestText, MAX_FILE_BYTES)
        JsonGuard.requireBoundedJson(sourceText, MAX_FILE_BYTES)
        val manifest = SourceContract.parseManifest(JSONObject(manifestText))
        require(manifest.id == id) { "Extension directory does not match manifest id" }
        val source = SourceContract.parseSource(JSONObject(sourceText), manifest)
        return InstalledExtension(null, manifest, source)
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeBytes(bytes)
        if (target.exists() && !target.delete()) {
            temp.delete()
            throw IllegalStateException("Unable to replace extension file")
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IllegalStateException("Unable to store extension file")
        }
    }

    companion object {
        const val CATALOG_URL = "https://raw.githubusercontent.com/ryujin-hue/MyR-Extensions/main/index.json"
        const val MAX_FILE_BYTES = 512 * 1024
        private val ALLOWED_HOSTS = setOf("raw.githubusercontent.com")
    }
}
