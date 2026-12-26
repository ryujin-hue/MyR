package app.myr.extension

data class SourceItem(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val description: String? = null,
    val author: String? = null
)

data class ChapterItem(
    val id: String,
    val title: String,
    val number: String? = null,
    val date: String? = null
)

data class HttpRequestDefinition(
    val method: String = "GET",
    val path: String,
    val query: Map<String, String> = emptyMap(),
    val response: ResponseMapping? = null
)

data class ResponseMapping(
    val listPath: String?,
    val fields: Map<String, String>
)

data class DeclarativeSource(
    val id: String,
    val baseUrl: String,
    val requests: Map<String, HttpRequestDefinition>
)
