package app.myr.reader

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

data class ExtensionSummary(val id: String, val name: String, val version: String, val manifestUrl: String)

class ExtensionRuntime(
    private val catalogUrl: String = "https://raw.githubusercontent.com/ryujin-hue/MyR-Extensions/main/index.json"
) {
    fun discover(): List<ExtensionSummary> {
        val catalog = JSONObject(readHttps(catalogUrl, setOf("raw.githubusercontent.com")))
        require(catalog.optInt("schemaVersion") == 1) { "Unsupported catalog schema" }
        val entries = catalog.optJSONArray("extensions") ?: return emptyList()
        require(entries.length() <= 200) { "Catalog entry limit exceeded" }
        return (0 until entries.length()).map { index ->
            val item = entries.getJSONObject(index)
            val manifestUrl = item.getString("manifestUrl")
            requireHttps(manifestUrl)
            ExtensionSummary(
                id = item.getString("id"),
                name = item.getString("name"),
                version = item.getString("version"),
                manifestUrl = manifestUrl
            )
        }
    }

    fun loadSource(entry: ExtensionSummary): JSONObject {
        val manifest = JSONObject(readHttps(entry.manifestUrl, setOf("raw.githubusercontent.com")))
        require(manifest.optInt("schemaVersion") == 1 && manifest.optInt("apiVersion") == 1)
        require(manifest.optString("id") == entry.id)
        require(manifest.optString("entry") == "source.json")
        require(manifest.optJSONArray("permissions")?.let { it.length() == 1 && it.optString(0) == "network" } == true)
        val capabilities = manifest.optJSONArray("capabilities") ?: error("Missing capabilities")
        val allowed = setOf("search", "details", "chapters", "pages", "latest")
        require(capabilities.length() in 1..allowed.size)
        for (i in 0 until capabilities.length()) require(capabilities.optString(i) in allowed)
        val base = URI(manifest.getString("baseUrl"))
        require(base.scheme == "https" && base.host != null && base.userInfo == null && (base.port == -1 || base.port == 443))
        val sourceUrl = URI(entry.manifestUrl).resolve("source.json").toString()
        val source = JSONObject(readHttps(sourceUrl, setOf("raw.githubusercontent.com")))
        require(source.optString("id") == entry.id)
        require(source.optString("baseUrl") == base.toString().trimEnd('/'))
        return source
    }

    fun request(source: JSONObject, capability: String, values: Map<String, String> = emptyMap()): String {
        val requests = source.getJSONObject("requests")
        val request = requests.optJSONObject(capability) ?: error("Capability unavailable")
        require(request.optString("method") == "GET")
        var path = request.getString("path")
        require(path.isNotBlank() && !path.startsWith("/") && "://" !in path && ".." !in path.split("/"))
        values.forEach { (key, value) ->
            require(key.matches(Regex("[A-Za-z0-9_-]{1,40}")))
            path = path.replace("{$key}", encode(value))
        }
        require(!Regex("\\{[^}]+}").containsMatchIn(path))
        val base = URI(source.getString("baseUrl").trimEnd('/') + "/")
        val target = base.resolve(path)
        require(target.scheme == "https" && target.host == base.host && target.userInfo == null)
        val query = request.optJSONObject("query")
        val queryString = if (query == null) "" else (0 until query.length()).joinToString("&") { i ->
            val key = query.names().getString(i)
            "${encode(key)}=${encode(query.getString(key))}"
        }.let { if (it.isEmpty()) "" else "?$it" }
        return readHttps(target.toString() + queryString, setOf(base.host))
    }

    private fun readHttps(raw: String, allowedHosts: Set<String>): String {
        var current = URI(raw)
        repeat(4) { redirectCount ->
            require(current.scheme == "https" && current.host?.lowercase() in allowedHosts.map { it.lowercase() })
            require(current.userInfo == null && (current.port == -1 || current.port == 443))
            val connection = URL(current.toString()).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("User-Agent", "MyR-Android")
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    require(redirectCount < 3) { "Too many redirects" }
                    val location = connection.getHeaderField("Location") ?: error("Missing redirect location")
                    current = current.resolve(location)
                    return@repeat
                }
                require(code in 200..299) { "HTTP $code" }
                val stream = connection.inputStream
                val output = java.io.ByteArrayOutputStream()
                stream.use { input ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 1_048_576) { "Response exceeds 1 MiB limit" }
                        output.write(buffer, 0, count)
                    }
                }
                return output.toString(Charsets.UTF_8.name())
            } finally {
                connection.disconnect()
            }
        }
        error("Redirect limit exceeded")
    }

    private fun requireHttps(raw: String) {
        val uri = URI(raw)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && (uri.port == -1 || uri.port == 443))
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
