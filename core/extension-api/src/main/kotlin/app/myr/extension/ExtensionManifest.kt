package app.myr.extension

import java.net.URI

data class ExtensionManifest(
    val schemaVersion: Int,
    val id: String,
    val name: String,
    val version: String,
    val apiVersion: Int,
    val language: String,
    val description: String,
    val baseUrl: String,
    val capabilities: Set<String>,
    val permissions: Set<String>,
    val entry: String
) {
    companion object {
        val REQUIRED_FIELDS = setOf(
            "schemaVersion", "id", "name", "version", "apiVersion", "language",
            "description", "baseUrl", "capabilities", "permissions", "entry"
        )
        val ALLOWED_CAPABILITIES = setOf("search", "details", "chapters", "pages", "latest")
        val ID_PATTERN = Regex("[a-z0-9][a-z0-9._-]{2,63}")
    }
}

object ExtensionManifestValidator {
    fun validateId(id: String): Boolean = ExtensionManifest.ID_PATTERN.matches(id)

    fun validate(value: ExtensionManifest): Boolean {
        val uri = runCatching { URI(value.baseUrl) }.getOrNull()
        val host = uri?.host
        return value.schemaVersion == 1 && value.apiVersion == 1 &&
            ExtensionManifest.ID_PATTERN.matches(value.id) &&
            value.name.isNotBlank() && value.name.length <= 80 &&
            value.version.isNotBlank() && value.version.length <= 40 &&
            value.language.length >= 2 && value.language.length <= 35 &&
            value.description.length <= 500 &&
            value.entry == "source.json" &&
            value.capabilities.isNotEmpty() &&
            value.capabilities.all { it in ExtensionManifest.ALLOWED_CAPABILITIES } &&
            value.permissions == setOf("network") &&
            uri?.scheme.equals("https", ignoreCase = false) &&
            host != null && host.isNotBlank() && uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) && uri.rawFragment == null
    }
}
