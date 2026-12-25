package app.myr.extension

data class SourceDefinition(
    val id: String, val baseUrl: String, val searchPath: String? = null,
    val detailsPath: String? = null, val chaptersPath: String? = null,
    val pagesPath: String? = null, val latestPath: String? = null
)

data class HttpRequestDefinition(
    val method: String = "GET", val path: String, val query: Map<String, String> = emptyMap()
)
