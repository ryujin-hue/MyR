package app.myr.extension

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder

/**
 * Declarative extension contract (v1). Extensions supply only JSON maps: request templates and
 * optional response field mappings. No expression language, script, or executable code is accepted.
 */
object SourceContract {
    val CAPABILITIES = setOf("search", "details", "chapters", "pages", "latest")
    private val PATH_PATTERN = Regex("^(?!/|.*://)[A-Za-z0-9._~/{}-]+$")
    private val PLACEHOLDER = Regex("\\{([A-Za-z0-9_-]{1,40})}")
    private val PARAM_KEY = Regex("[A-Za-z0-9_-]{1,40}")
    private val FIELD_PATH = Regex("\\.[A-Za-z0-9_-]+")
    private val QUERY_KEY = Regex("[A-Za-z0-9_.-]{1,40}")
    private val QUERY_PLACEHOLDER = Regex("\\{([A-Za-z0-9_-]{1,40})}")
    private val MAX_VALUE_LENGTH = 512
    private val MAX_TEMPLATE_LENGTH = 512

    private val ALLOWED_FIELDS = mapOf(
        "search" to setOf("id", "title", "cover", "description", "author"),
        "details" to setOf("id", "title", "cover", "description", "author"),
        "latest" to setOf("id", "title", "cover", "description", "author"),
        "chapters" to setOf("id", "title", "number", "date"),
        "pages" to setOf("url")
    )
    private val REQUIRED_FIELDS = mapOf(
        "search" to setOf("id", "title"),
        "details" to setOf("title"),
        "latest" to setOf("id", "title"),
        "chapters" to setOf("id", "title"),
        "pages" to setOf("url")
    )

    fun parseManifest(raw: JSONObject): ExtensionManifest {
        val keys = raw.keys().asSequence().toSet()
        require(keys == ExtensionManifest.REQUIRED_FIELDS) { "Manifest has missing or unknown fields" }
        val capabilities = stringSet(raw.getJSONArray("capabilities"), "capabilities")
        val permissions = stringSet(raw.getJSONArray("permissions"), "permissions")
        val manifest = ExtensionManifest(
            schemaVersion = raw.requireInt("schemaVersion"),
            id = raw.getString("id"),
            name = raw.getString("name"),
            version = raw.getString("version"),
            apiVersion = raw.requireInt("apiVersion"),
            language = raw.getString("language"),
            description = raw.getString("description"),
            baseUrl = raw.getString("baseUrl"),
            capabilities = capabilities,
            permissions = permissions,
            entry = raw.getString("entry")
        )
        require(ExtensionManifestValidator.validate(manifest)) { "Manifest failed validation" }
        return manifest
    }

    fun parseSource(raw: JSONObject, manifest: ExtensionManifest): DeclarativeSource {
        val keys = raw.keys().asSequence().toSet()
        require(keys == setOf("id", "baseUrl", "requests")) { "Source has missing or unknown fields" }
        require(raw.getString("id") == manifest.id) { "Source id does not match manifest" }
        val baseUrl = raw.getString("baseUrl")
        require(baseUrl == manifest.baseUrl.trimEnd('/')) { "Source baseUrl does not match manifest" }
        val requestsObject = raw.getJSONObject("requests")
        val requestKeys = requestsObject.keys().asSequence().toSet()
        require(requestKeys == manifest.capabilities) { "Source requests must match manifest capabilities" }
        val requests = requestKeys.associateWith { capability ->
            parseRequest(capability, requestsObject.getJSONObject(capability))
        }
        return DeclarativeSource(manifest.id, baseUrl, requests)
    }

    private fun parseRequest(capability: String, raw: JSONObject): HttpRequestDefinition {
        val keys = raw.keys().asSequence().toSet()
        require(keys.containsAll(setOf("method", "path"))) { "Request is missing method or path" }
        require(keys.all { it in setOf("method", "path", "query", "response") }) { "Request has unknown fields" }
        require(raw.getString("method") == "GET") { "Only GET requests are permitted" }
        val path = raw.getString("path")
        validateTemplatePath(path, "request path")
        val query = if (raw.has("query")) parseQuery(raw.getJSONObject("query")) else emptyMap()
        val response = if (raw.has("response")) parseResponse(capability, raw.getJSONObject("response")) else null
        return HttpRequestDefinition("GET", path, query, response)
    }

    private fun parseQuery(raw: JSONObject): Map<String, String> {
        require(raw.length() <= 32) { "Too many query parameters" }
        val result = LinkedHashMap<String, String>()
        for (key in raw.keys()) {
            require(QUERY_KEY.matches(key)) { "Invalid query key" }
            val value = raw.get(key)
            require(value is String && value.length <= MAX_TEMPLATE_LENGTH) { "Query values must be short strings" }
            validateTemplateText(value, "query value")
            result[key] = value
        }
        return result
    }

    private fun parseResponse(capability: String, raw: JSONObject): ResponseMapping {
        val keys = raw.keys().asSequence().toSet()
        require(keys.isNotEmpty() && keys.all { it in setOf("list", "fields") }) { "Invalid response mapping" }
        val listPath = if (raw.has("list")) {
            val list = raw.get("list")
            require(list is String && isValidFieldPath(list)) { "Invalid response list path" }
            list
        } else null
        require(capability != "pages" || listPath != null) { "Pages response mapping requires a list path" }
        val fieldsObject = raw.getJSONObject("fields")
        require(fieldsObject.length() in 1..16) { "Invalid response fields" }
        val allowed = ALLOWED_FIELDS.getValue(capability)
        val fields = LinkedHashMap<String, String>()
        for (name in fieldsObject.keys()) {
            require(name in allowed) { "Unsupported response field '$name'" }
            val path = fieldsObject.get(name)
            require(path is String && isValidFieldPath(path)) { "Invalid field path" }
            fields[name] = path
        }
        require(fields.keys.containsAll(REQUIRED_FIELDS.getValue(capability))) { "Response mapping is missing required fields" }
        return ResponseMapping(listPath, fields)
    }

    private fun validateTemplatePath(path: String, label: String) {
        require(path.isNotBlank() && path.length <= MAX_TEMPLATE_LENGTH) { "Invalid $label" }
        require(PATH_PATTERN.matches(path)) { "Invalid $label" }
        require(".." !in path.split("/")) { "Invalid $label" }
        validateTemplateText(path, label)
    }

    private fun validateTemplateText(text: String, label: String) {
        require(text.length <= MAX_TEMPLATE_LENGTH) { "Invalid $label" }
        val remainder = PLACEHOLDER.replace(text, "")
        require('{' !in remainder && '}' !in remainder) { "Invalid placeholder syntax in $label" }
    }

    private fun isValidFieldPath(path: String): Boolean {
        if (path == ".") return true
        if (path.isEmpty() || path.length > 200 || path.startsWith(".") || path.endsWith(".")) return false
        return path.split('.').all { FIELD_PATH.matches(".$it") }
    }

    fun buildUrl(source: DeclarativeSource, capability: String, values: Map<String, String> = emptyMap()): String {
        val request = source.requests[capability] ?: throw IllegalArgumentException("Capability unavailable")
        require(values.size <= 16) { "Too many request parameters" }
        for ((key, value) in values) {
            require(PARAM_KEY.matches(key)) { "Invalid parameter name" }
            require(value.length <= MAX_VALUE_LENGTH) { "Parameter value is too long" }
        }
        val path = substitute(request.path, values, encodeEach = true)
        require(
            path.isNotBlank() && !path.startsWith("/") && "://" !in path &&
                ".." !in path.split("/") && '?' !in path && '#' !in path && '{' !in path && '}' !in path &&
                path.none { it.isWhitespace() || it.isISOControl() }
        ) { "Invalid resolved request path" }
        val base = URI(source.baseUrl.trimEnd('/') + "/")
        val target = base.resolve(path)
        require(UrlPolicy.isAllowed(target, setOf(URI(source.baseUrl).host))) { "Resolved URL is not permitted" }
        require(target.rawFragment == null) { "URL fragments are not permitted" }
        if (request.query.isEmpty()) return target.toString()
        val query = request.query.entries.joinToString("&") { (key, template) ->
            val substituted = substitute(template, values, encodeEach = false)
            "${encode(key)}=${encode(substituted)}"
        }
        val full = target.toString() + "?" + query
        UrlPolicy.requireAllowedHttps(full, setOf(URI(source.baseUrl).host))
        return full
    }

    private fun substitute(template: String, values: Map<String, String>, encodeEach: Boolean): String {
        val names = PLACEHOLDER.findAll(template).map { it.groupValues[1] }.toList()
        for (name in names) {
            require(values.containsKey(name)) { "Missing request parameter '$name'" }
        }
        return PLACEHOLDER.replace(template) { match ->
            val value = values.getValue(match.groupValues[1])
            if (encodeEach) encode(value) else value
        }
    }

    fun parseSearch(source: DeclarativeSource, capability: String, body: String): List<SourceItem> {
        require(capability == "search" || capability == "latest") { "Unsupported list capability" }
        val mapping = source.requests[capability]?.response ?: throw IllegalArgumentException("Extension does not define a response mapping for $capability")
        val root = parseBody(body)
        val list = resolveList(root, mapping.listPath)
        require(list.length() <= 500) { "Result list limit exceeded" }
        return (0 until list.length()).map { index ->
            val item = list.opt(index) as? JSONObject ?: throw IllegalArgumentException("Result item is not an object")
            parseSourceItem(source, item, mapping, null)
        }
    }

    fun parseDetails(source: DeclarativeSource, body: String, fallbackId: String): SourceItem {
        val mapping = source.requests["details"]?.response ?: throw IllegalArgumentException("Extension does not define a response mapping for details")
        val root = parseBody(body)
        val item = if (mapping.listPath == null) root else lookup(root, mapping.listPath) as? JSONObject
        require(item != null) { "Details response does not contain an object" }
        return parseSourceItem(source, item, mapping, fallbackId)
    }

    fun parseChapters(source: DeclarativeSource, body: String): List<ChapterItem> {
        val mapping = source.requests["chapters"]?.response ?: throw IllegalArgumentException("Extension does not define a response mapping for chapters")
        val list = resolveList(parseBody(body), mapping.listPath)
        require(list.length() <= 1000) { "Chapter list limit exceeded" }
        return (0 until list.length()).map { index ->
            val item = list.opt(index) as? JSONObject ?: throw IllegalArgumentException("Chapter item is not an object")
            ChapterItem(
                id = requireId(item, mapping.fields.getValue("id")),
                title = requireText(item, mapping.fields.getValue("title")),
                number = optionalText(item, mapping.fields["number"]),
                date = optionalText(item, mapping.fields["date"])
            )
        }
    }

    fun parsePages(source: DeclarativeSource, body: String): List<String> {
        val mapping = source.requests["pages"]?.response ?: throw IllegalArgumentException("Extension does not define a response mapping for pages")
        val list = resolveList(parseBody(body), mapping.listPath)
        require(list.length() in 1..500) { "Page list is empty or exceeds the limit" }
        val baseHost = URI(source.baseUrl).host
        return (0 until list.length()).map { index ->
            val element = list.opt(index)
            val url = when (element) {
                is String -> element
                is JSONObject -> requireText(element, mapping.fields.getValue("url"))
                else -> throw IllegalArgumentException("Page item is not a valid URL entry")
            }
            require(url.length <= 2048 && UrlPolicy.isAllowedHttps(url, setOf(baseHost))) {
                "Page URL is not permitted by the extension host policy"
            }
            url
        }
    }

    private fun parseSourceItem(
        source: DeclarativeSource,
        item: JSONObject,
        mapping: ResponseMapping,
        fallbackId: String?
    ): SourceItem {
        val id = if (mapping.fields.containsKey("id")) requireId(item, mapping.fields.getValue("id"))
        else fallbackId ?: throw IllegalArgumentException("Response mapping is missing id")
        val title = requireText(item, mapping.fields.getValue("title"))
        val cover = optionalText(item, mapping.fields["cover"])?.also { url ->
            require(url.length <= 2048 && UrlPolicy.isAllowedHttps(url, setOf(URI(source.baseUrl).host))) {
                "Cover URL is not permitted by the extension host policy"
            }
        }
        val description = optionalText(item, mapping.fields["description"])
        val author = optionalText(item, mapping.fields["author"])
        return SourceItem(id, title, cover, description, author)
    }

    private fun parseBody(body: String): JSONObject {
        JsonGuard.requireBoundedJson(body, 1_048_576)
        return JSONObject(body)
    }

    private fun resolveList(root: JSONObject, listPath: String?): JSONArray {
        val value = if (listPath == null || listPath == ".") root else lookup(root, listPath)
        return value as? JSONArray ?: throw IllegalArgumentException("Response list not found")
    }

    fun lookup(root: Any?, path: String): Any? {
        if (path == ".") return root
        var current: Any? = root
        for (segment in path.split('.')) {
            current = when (current) {
                is JSONObject -> if (current.has(segment)) current.opt(segment) else null
                is JSONArray -> segment.toIntOrNull()?.let { if (it in 0 until current.length()) current.opt(it) else null }
                else -> null
            }
            if (current == null || current == JSONObject.NULL) return null
        }
        return current
    }

    private fun requireId(item: JSONObject, path: String): String {
        val value = lookup(item, path) ?: throw IllegalArgumentException("Missing required response field")
        val text = when (value) {
            is String -> value
            is Number -> value.toString()
            else -> throw IllegalArgumentException("Invalid id value")
        }
        require(text.isNotBlank() && text.length <= 256) { "Invalid id value" }
        return text
    }

    private fun requireText(item: JSONObject, path: String): String {
        val value = lookup(item, path) as? String ?: throw IllegalArgumentException("Missing required response field")
        require(value.length <= 4096) { "Response field is too long" }
        return value
    }

    private fun optionalText(item: JSONObject, path: String?): String? {
        if (path == null) return null
        val value = lookup(item, path) ?: return null
        val text = when (value) {
            is String -> value
            is Number -> value.toString()
            else -> throw IllegalArgumentException("Invalid optional response field")
        }
        require(text.length <= 4096) { "Response field is too long" }
        return text.takeIf { it.isNotBlank() }
    }

    private fun stringSet(array: JSONArray, label: String): Set<String> {
        require(array.length() <= 16) { "Too many $label" }
        val values = (0 until array.length()).map { index ->
            array.opt(index) as? String ?: throw IllegalArgumentException("Invalid $label entry")
        }
        require(values.toSet().size == values.size) { "Duplicate $label entries" }
        return values.toSet()
    }

    private fun JSONObject.requireInt(key: String): Int {
        val value = opt(key)
        require(value is Int) { "Field '$key' must be an integer" }
        return value
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
