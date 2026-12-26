package app.myr.extension

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceContractTest {
    private fun manifestJson(
        capabilities: String = """["search","details","chapters","pages","latest"]""",
        baseUrl: String = "https://source.example"
    ): JSONObject = JSONObject(
        """
        {
          "schemaVersion": 1,
          "id": "org.example.source",
          "name": "Example Source",
          "version": "1.0.0",
          "apiVersion": 1,
          "language": "en",
          "description": "Test source",
          "baseUrl": "$baseUrl",
          "capabilities": $capabilities,
          "permissions": ["network"],
          "entry": "source.json"
        }
        """.trimIndent()
    )

    private fun sourceJson(capabilities: String = """["search","details","chapters","pages","latest"]"""): JSONObject = JSONObject(
        """
        {
          "id": "org.example.source",
          "baseUrl": "https://source.example",
          "requests": {
            "search": {
              "method": "GET",
              "path": "search/{query}",
              "query": {"page": "1", "lang": "en"},
              "response": {"list": "data.results", "fields": {"id": "id", "title": "title", "cover": "cover", "author": "author"}}
            },
            "details": {
              "method": "GET",
              "path": "manga/{id}",
              "response": {"list": "data.manga", "fields": {"id": "id", "title": "title", "description": "desc"}}
            },
            "chapters": {
              "method": "GET",
              "path": "chapters/{id}",
              "response": {"list": "chapters", "fields": {"id": "id", "title": "title", "number": "num"}}
            },
            "pages": {
              "method": "GET",
              "path": "pages/{id}",
              "response": {"list": "images", "fields": {"url": "url"}}
            },
            "latest": {
              "method": "GET",
              "path": "latest",
              "response": {"list": "data", "fields": {"id": "id", "title": "title"}}
            }
          }
        }
        """.trimIndent()
    )

    @Test
    fun parsesValidManifestAndSource() {
        val manifest = SourceContract.parseManifest(manifestJson())
        assertTrue(ExtensionManifestValidator.validate(manifest))
        val source = SourceContract.parseSource(sourceJson(), manifest)
        assertEquals(setOf("search", "details", "chapters", "pages", "latest"), source.requests.keys)
        assertEquals("https://source.example", source.baseUrl)
    }

    @Test
    fun rejectsInvalidManifestValues() {
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(baseUrl = "http://source.example")))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(baseUrl = "https://user:pass@source.example")))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(baseUrl = "https://source.example:8443")))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(id = "Bad ID")))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(permissions = setOf("network", "storage"))))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(entry = "other.json")))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(capabilities = setOf("search", "admin"))))
        assertFalse(ExtensionManifestValidator.validate(SourceContract.parseManifest(manifestJson()).copy(description = "x".repeat(501))))
        assertFalse(ExtensionManifestValidator.validateId("ab"))
    }

    @Test
    fun rejectsMalformedManifestJson() {
        val extra = manifestJson().put("extra", true)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseManifest(extra) }
        val missing = manifestJson().apply { remove("name") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseManifest(missing) }
        val wrongSchema = manifestJson().put("schemaVersion", 2)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseManifest(wrongSchema) }
        val duplicateCapabilities = manifestJson(capabilities = """["search","search"]""")
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseManifest(duplicateCapabilities) }
    }

    @Test
    fun rejectsMismatchedOrUnsafeSource() {
        val manifest = SourceContract.parseManifest(manifestJson())
        val noRequests = sourceJson().apply { getJSONObject("requests").remove("pages") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(noRequests, manifest) }

        val post = sourceJson().apply { getJSONObject("requests").getJSONObject("latest").put("method", "POST") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(post, manifest) }

        val traversal = sourceJson().apply { getJSONObject("requests").getJSONObject("latest").put("path", "../secret") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(traversal, manifest) }

        val absolute = sourceJson().apply { getJSONObject("requests").getJSONObject("latest").put("path", "/latest") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(absolute, manifest) }

        val host = sourceJson().apply { getJSONObject("requests").getJSONObject("latest").put("path", "https://evil.example/x") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(host, manifest) }

        val badField = sourceJson().apply {
            getJSONObject("requests").getJSONObject("search").getJSONObject("response")
                .getJSONObject("fields").put("script", "x")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(badField, manifest) }

        val badPath = sourceJson().apply {
            getJSONObject("requests").getJSONObject("search").put("path", "search/{query}/..")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { SourceContract.parseSource(badPath, manifest) }
    }

    @Test
    fun buildsEncodedUrlsInsideBaseHost() {
        val manifest = SourceContract.parseManifest(manifestJson())
        val source = SourceContract.parseSource(sourceJson(), manifest)
        val url = SourceContract.buildUrl(source, "search", mapOf("query" to "a b/c?d"))
        assertEquals("https://source.example/search/a+b%2Fc%3Fd?page=1&lang=en", url)
        assertEquals("https://source.example/latest", SourceContract.buildUrl(source, "latest"))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.buildUrl(source, "search", emptyMap())
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.buildUrl(source, "unknown", emptyMap())
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.buildUrl(source, "search", mapOf("query" to "x".repeat(600)))
        }
    }

    @Test
    fun parsesSearchDetailsChaptersAndPages() {
        val manifest = SourceContract.parseManifest(manifestJson())
        val source = SourceContract.parseSource(sourceJson(), manifest)

        val results = SourceContract.parseSearch(
            source,
            "search",
            """{"data":{"results":[{"id":1,"title":"Alpha","cover":"https://source.example/c.jpg","author":"A"},{"id":"2","title":"Beta"}]}}"""
        )
        assertEquals(2, results.size)
        assertEquals("1", results[0].id)
        assertEquals("Alpha", results[0].title)
        assertEquals("https://source.example/c.jpg", results[0].coverUrl)
        assertEquals("2", results[1].id)

        val details = SourceContract.parseDetails(source, """{"data":{"manga":{"id":"m1","title":"Manga","desc":"About"}}}""", "fallback")
        assertEquals("Manga", details.title)
        assertEquals("About", details.description)

        val chapters = SourceContract.parseChapters(
            source,
            """{"chapters":[{"id":"c1","title":"Chapter 1","num":1}]}"""
        )
        assertEquals("c1", chapters[0].id)
        assertEquals("1", chapters[0].number)

        val pages = SourceContract.parsePages(
            source,
            """{"images":[{"url":"https://source.example/p1.jpg"},"https://source.example/p2.jpg"]}"""
        )
        assertEquals(listOf("https://source.example/p1.jpg", "https://source.example/p2.jpg"), pages)
    }

    @Test
    fun rejectsUnsafeOrInvalidResponseContent() {
        val manifest = SourceContract.parseManifest(manifestJson())
        val source = SourceContract.parseSource(sourceJson(), manifest)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.parsePages(source, """{"images":[{"url":"http://source.example/p1.jpg"}]}""")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.parsePages(source, """{"images":[{"url":"https://cdn.example/p1.jpg"}]}""")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.parsePages(source, """{"images":[{"url":"https://user:pass@source.example/p1.jpg"}]}""")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.parseSearch(source, "search", """{"data":{"results":[{"title":"Missing id"}]}}""")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.parseSearch(source, "search", """{"data":{"results":[{"id":"1","title":"Bad cover","cover":"https://evil.example/c.jpg"}]}}""")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            SourceContract.parseSearch(source, "search", """{"data":{"results":"not-an-array"}}""")
        }
    }

    @Test
    fun rejectsDeeplyNestedJson() {
        val deep = "[".repeat(40) + "]".repeat(40)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            JsonGuard.requireBoundedJson(deep, 10_000)
        }
    }

    @Test
    fun jsonGuardRejectsOversizedText() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            JsonGuard.requireBoundedJson("{\"a\":\"1234567890\"}", 5)
        }
    }
}
