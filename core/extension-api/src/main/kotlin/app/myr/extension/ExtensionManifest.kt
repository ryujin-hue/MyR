package app.myr.extension

data class ExtensionManifest(
    val schemaVersion: Int, val id: String, val name: String, val version: String,
    val apiVersion: Int, val language: String, val description: String, val baseUrl: String,
    val capabilities: Set<String>, val permissions: Set<String>, val entry: String
)

object ExtensionManifestValidator {
    private val allowed = setOf("search", "details", "chapters", "pages", "latest")
    fun validate(value: ExtensionManifest): Boolean {
        val uri = runCatching { java.net.URI(value.baseUrl) }.getOrNull()
        return value.schemaVersion == 1 && value.apiVersion == 1 &&
            value.id.matches(Regex("[a-z0-9][a-z0-9._-]{2,63}")) &&
            value.name.isNotBlank() && value.version.isNotBlank() &&
            value.entry == "source.json" && value.capabilities.isNotEmpty() &&
            value.capabilities.all { it in allowed } && value.permissions == setOf("network") &&
            uri?.scheme == "https" && uri.host != null && uri.userInfo == null
    }
}
