package app.myr.reader.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LibraryItem(
    val sourceId: String,
    val mangaId: String,
    val title: String,
    val coverUrl: String?,
    val author: String?,
    val addedAt: Long
)

data class HistoryItem(
    val sourceId: String,
    val mangaId: String,
    val chapterId: String,
    val mangaTitle: String,
    val chapterTitle: String,
    val updatedAt: Long
)

data class ReadingProgress(
    val sourceId: String,
    val mangaId: String,
    val chapterId: String,
    val pageIndex: Int,
    val updatedAt: Long
)

data class Bookmark(
    val sourceId: String,
    val mangaId: String,
    val mangaTitle: String,
    val chapterId: String,
    val chapterTitle: String,
    val pageIndex: Int,
    val createdAt: Long
)

data class LibrarySnapshot(
    val library: List<LibraryItem> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val progress: List<ReadingProgress> = emptyList()
)

/**
 * File-backed local persistence. Writes are atomic (temp file + rename), all input is bounded, and
 * corrupt data fails closed: reads return empty data and mutations are rejected until the file is repaired.
 */
class LibraryStore(private val file: File) {
    private val lock = Any()
    private var library = ArrayList<LibraryItem>()
    private var history = ArrayList<HistoryItem>()
    private var progress = ArrayList<ReadingProgress>()
    private var bookmarks = ArrayList<Bookmark>()
    private var loadErrorValue: String? = null
    val loadError: String? get() = synchronized(lock) {
        ensureLoaded()
        loadErrorValue
    }
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        runCatching { load() }.onFailure { failure ->
            library = ArrayList()
            history = ArrayList()
            progress = ArrayList()
            bookmarks = ArrayList()
            loadErrorValue = "Library data could not be read: ${failure.message ?: "invalid data"}"
        }
    }

    private fun load() {
        require(file.length() in 2..MAX_FILE_BYTES) { "file size is not valid" }
        val text = file.readText(Charsets.UTF_8)
        val root = JSONObject(text)
        require(root.optInt("version") == 1) { "unsupported data version" }
        val libraryArray = root.getJSONArray("library")
        require(libraryArray.length() <= MAX_LIBRARY) { "library limit exceeded" }
        for (i in 0 until libraryArray.length()) {
            val item = libraryArray.getJSONObject(i)
            library.add(
                LibraryItem(
                    sourceId = item.requireId("sourceId"),
                    mangaId = item.requireId("mangaId"),
                    title = item.requireText("title", 512),
                    coverUrl = item.optionalText("cover", 2048),
                    author = item.optionalText("author", 512),
                    addedAt = item.getLong("addedAt")
                )
            )
        }
        val historyArray = root.getJSONArray("history")
        require(historyArray.length() <= MAX_HISTORY) { "history limit exceeded" }
        for (i in 0 until historyArray.length()) {
            val item = historyArray.getJSONObject(i)
            history.add(
                HistoryItem(
                    sourceId = item.requireId("sourceId"),
                    mangaId = item.requireId("mangaId"),
                    chapterId = item.requireId("chapterId"),
                    mangaTitle = item.requireText("mangaTitle", 512),
                    chapterTitle = item.requireText("chapterTitle", 512),
                    updatedAt = item.getLong("updatedAt")
                )
            )
        }
        val progressArray = root.getJSONArray("progress")
        require(progressArray.length() <= MAX_PROGRESS) { "progress limit exceeded" }
        for (i in 0 until progressArray.length()) {
            val item = progressArray.getJSONObject(i)
            progress.add(
                ReadingProgress(
                    sourceId = item.requireId("sourceId"),
                    mangaId = item.requireId("mangaId"),
                    chapterId = item.requireId("chapterId"),
                    pageIndex = item.getInt("pageIndex").also { require(it >= 0) { "invalid page index" } },
                    updatedAt = item.getLong("updatedAt")
                )
            )
        }
        val bookmarkArray = root.getJSONArray("bookmarks")
        require(bookmarkArray.length() <= MAX_BOOKMARKS) { "bookmark limit exceeded" }
        for (i in 0 until bookmarkArray.length()) {
            val item = bookmarkArray.getJSONObject(i)
            bookmarks.add(
                Bookmark(
                    sourceId = item.requireId("sourceId"),
                    mangaId = item.requireId("mangaId"),
                    mangaTitle = item.requireText("mangaTitle", 512),
                    chapterId = item.requireId("chapterId"),
                    chapterTitle = item.requireText("chapterTitle", 512),
                    pageIndex = item.getInt("pageIndex").also { require(it >= 0) { "invalid page index" } },
                    createdAt = item.getLong("createdAt")
                )
            )
        }
    }

    fun snapshot(): LibrarySnapshot = synchronized(lock) {
        ensureLoaded()
        LibrarySnapshot(library.toList(), history.toList(), bookmarks.toList(), progress.toList())
    }

    fun progress(sourceId: String, mangaId: String): ReadingProgress? = synchronized(lock) {
        ensureLoaded()
        progress.firstOrNull { it.sourceId == sourceId && it.mangaId == mangaId }
    }

    fun addToLibrary(item: LibraryItem): LibrarySnapshot = synchronized(lock) {
        ensureLoaded()
        requireWritable()
        library.removeAll { it.sourceId == item.sourceId && it.mangaId == item.mangaId }
        library.add(0, item)
        while (library.size > MAX_LIBRARY) library.removeAt(library.size - 1)
        persist()
        LibrarySnapshot(library.toList(), history.toList(), bookmarks.toList(), progress.toList())
    }

    fun removeFromLibrary(sourceId: String, mangaId: String): LibrarySnapshot = synchronized(lock) {
        ensureLoaded()
        requireWritable()
        library.removeAll { it.sourceId == sourceId && it.mangaId == mangaId }
        persist()
        LibrarySnapshot(library.toList(), history.toList(), bookmarks.toList(), progress.toList())
    }

    fun recordHistory(item: HistoryItem): LibrarySnapshot = synchronized(lock) {
        ensureLoaded()
        requireWritable()
        history.removeAll { it.sourceId == item.sourceId && it.mangaId == item.mangaId }
        history.add(0, item)
        while (history.size > MAX_HISTORY) history.removeAt(history.size - 1)
        persist()
        LibrarySnapshot(library.toList(), history.toList(), bookmarks.toList(), progress.toList())
    }

    fun saveProgress(item: ReadingProgress): ReadingProgress = synchronized(lock) {
        ensureLoaded()
        requireWritable()
        require(item.pageIndex >= 0) { "Invalid page index" }
        progress.removeAll { it.sourceId == item.sourceId && it.mangaId == item.mangaId }
        progress.add(0, item)
        while (progress.size > MAX_PROGRESS) progress.removeAt(progress.size - 1)
        persist()
        item
    }

    /** Returns true when the bookmark is now present. */
    fun toggleBookmark(bookmark: Bookmark): Pair<Boolean, LibrarySnapshot> = synchronized(lock) {
        ensureLoaded()
        requireWritable()
        require(bookmark.pageIndex >= 0) { "Invalid page index" }
        val existing = bookmarks.firstOrNull {
            it.sourceId == bookmark.sourceId && it.mangaId == bookmark.mangaId &&
                it.chapterId == bookmark.chapterId && it.pageIndex == bookmark.pageIndex
        }
        val added: Boolean
        if (existing != null) {
            bookmarks.remove(existing)
            added = false
        } else {
            bookmarks.add(0, bookmark)
            while (bookmarks.size > MAX_BOOKMARKS) bookmarks.removeAt(bookmarks.size - 1)
            added = true
        }
        persist()
        added to LibrarySnapshot(library.toList(), history.toList(), bookmarks.toList(), progress.toList())
    }

    fun removeBookmark(bookmark: Bookmark): LibrarySnapshot = synchronized(lock) {
        ensureLoaded()
        requireWritable()
        bookmarks.removeAll {
            it.sourceId == bookmark.sourceId && it.mangaId == bookmark.mangaId &&
                it.chapterId == bookmark.chapterId && it.pageIndex == bookmark.pageIndex
        }
        persist()
        LibrarySnapshot(library.toList(), history.toList(), bookmarks.toList(), progress.toList())
    }

    private fun requireWritable() {
        require(loadErrorValue == null) { "Library data is unreadable; changes are disabled" }
    }

    private fun persist() {
        val root = JSONObject()
        root.put("version", 1)
        root.put("library", JSONArray().apply { library.forEach { put(encodeLibrary(it)) } })
        root.put("history", JSONArray().apply { history.forEach { put(encodeHistory(it)) } })
        root.put("progress", JSONArray().apply { progress.forEach { put(encodeProgress(it)) } })
        root.put("bookmarks", JSONArray().apply { bookmarks.forEach { put(encodeBookmark(it)) } })
        val bytes = root.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_FILE_BYTES) { "Library data exceeds the size limit" }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(bytes)
        if (file.exists() && !file.delete()) {
            temp.delete()
            throw IllegalStateException("Unable to replace library data")
        }
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IllegalStateException("Unable to store library data")
        }
    }

    private fun encodeLibrary(item: LibraryItem) = JSONObject().apply {
        put("sourceId", item.sourceId)
        put("mangaId", item.mangaId)
        put("title", item.title)
        item.coverUrl?.let { put("cover", it) }
        item.author?.let { put("author", it) }
        put("addedAt", item.addedAt)
    }

    private fun encodeHistory(item: HistoryItem) = JSONObject().apply {
        put("sourceId", item.sourceId)
        put("mangaId", item.mangaId)
        put("chapterId", item.chapterId)
        put("mangaTitle", item.mangaTitle)
        put("chapterTitle", item.chapterTitle)
        put("updatedAt", item.updatedAt)
    }

    private fun encodeProgress(item: ReadingProgress) = JSONObject().apply {
        put("sourceId", item.sourceId)
        put("mangaId", item.mangaId)
        put("chapterId", item.chapterId)
        put("pageIndex", item.pageIndex)
        put("updatedAt", item.updatedAt)
    }

    private fun encodeBookmark(item: Bookmark) = JSONObject().apply {
        put("sourceId", item.sourceId)
        put("mangaId", item.mangaId)
        put("mangaTitle", item.mangaTitle)
        put("chapterId", item.chapterId)
        put("chapterTitle", item.chapterTitle)
        put("pageIndex", item.pageIndex)
        put("createdAt", item.createdAt)
    }

    private fun JSONObject.requireId(key: String): String {
        val value = getString(key)
        require(value.isNotBlank() && value.length <= 256) { "Invalid $key" }
        return value
    }

    private fun JSONObject.requireText(key: String, maxLength: Int): String {
        val value = getString(key)
        require(value.length <= maxLength) { "Invalid $key" }
        return value
    }

    private fun JSONObject.optionalText(key: String, maxLength: Int): String? {
        if (!has(key) || isNull(key)) return null
        val value = getString(key)
        require(value.length <= maxLength) { "Invalid $key" }
        return value
    }

    companion object {
        const val MAX_FILE_BYTES = 4 * 1024 * 1024
        private const val MAX_LIBRARY = 1000
        private const val MAX_HISTORY = 200
        private const val MAX_PROGRESS = 1000
        private const val MAX_BOOKMARKS = 500
    }
}
