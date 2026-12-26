package app.myr.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.myr.extension.ChapterItem
import app.myr.extension.SourceContract
import app.myr.extension.SourceItem
import app.myr.reader.BuildConfig
import app.myr.reader.data.Bookmark
import app.myr.reader.data.HistoryItem
import app.myr.reader.data.LibraryItem
import app.myr.reader.data.LibrarySnapshot
import app.myr.reader.data.LibraryStore
import app.myr.reader.data.ReadingProgress
import app.myr.reader.ext.ExtensionRepository
import app.myr.reader.ext.InstalledExtension
import app.myr.extension.CatalogEntry
import app.myr.reader.net.Fetcher
import app.myr.reader.net.HttpsFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object Home : Screen
    data object Explore : Screen
    data object Library : Screen
    data object Extensions : Screen
    data object Settings : Screen
    data class SourceDetail(val sourceId: String) : Screen
    data class Details(val sourceId: String, val mangaId: String, val initial: SourceItem?) : Screen
    data class Reader(
        val sourceId: String,
        val mangaId: String,
        val mangaTitle: String,
        val chapterId: String,
        val chapterTitle: String,
        val startPage: Int
    ) : Screen
}

class AppController(context: Context) {
    private val fetcher = HttpsFetcher()
    private val extensionRepository = ExtensionRepository(context.filesDir, fetcher, BuildConfig.EXTENSION_PUBLIC_KEY)
    private val store = LibraryStore(File(context.filesDir, "library.json"))

    var stack by mutableStateOf<List<Screen>>(listOf(Screen.Home))
        private set
    val current: Screen get() = stack.last()

    var installed by mutableStateOf<List<InstalledExtension>>(emptyList())
        private set
    var installedError by mutableStateOf<String?>(null)
        private set

    var catalog by mutableStateOf<List<CatalogEntry>>(emptyList())
        private set
    var catalogLoading by mutableStateOf(false)
        private set
    var catalogLoaded by mutableStateOf(false)
        private set
    var catalogError by mutableStateOf<String?>(null)
        private set
    var extensionMessage by mutableStateOf<String?>(null)
        private set
    var installingId by mutableStateOf<String?>(null)
        private set

    var librarySnapshot by mutableStateOf(LibrarySnapshot())
        private set
    var libraryError by mutableStateOf<String?>(null)
        private set

    var searchQuery by mutableStateOf("")
    var searchItems by mutableStateOf<List<SourceItem>>(emptyList())
        private set
    var searchLoading by mutableStateOf(false)
        private set
    var searchError by mutableStateOf<String?>(null)
        private set
    var searchPerformed by mutableStateOf(false)
        private set

    var latestItems by mutableStateOf<List<SourceItem>>(emptyList())
        private set
    var latestLoading by mutableStateOf(false)
        private set
    var latestError by mutableStateOf<String?>(null)
        private set
    var latestPerformed by mutableStateOf(false)
        private set

    var detailsItem by mutableStateOf<SourceItem?>(null)
        private set
    var detailsLoading by mutableStateOf(false)
        private set
    var detailsError by mutableStateOf<String?>(null)
        private set
    var chapters by mutableStateOf<List<ChapterItem>>(emptyList())
        private set
    var chaptersLoading by mutableStateOf(false)
        private set
    var chaptersError by mutableStateOf<String?>(null)
        private set

    var pages by mutableStateOf<List<String>>(emptyList())
        private set
    var pagesLoading by mutableStateOf(false)
        private set
    var pagesError by mutableStateOf<String?>(null)
        private set
    var currentPage by mutableIntStateOf(0)
        private set
    var readerMessage by mutableStateOf<String?>(null)
        private set

    var updateBusy by mutableStateOf(false)
    var updateStatus by mutableStateOf("")

    fun installedById(id: String): InstalledExtension? = installed.firstOrNull { it.id == id }

    fun selectTab(screen: Screen) {
        stack = listOf(screen)
        extensionMessage = null
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack = stack.dropLast(1)
        if (current !is Screen.SourceDetail && current !is Screen.Details && current !is Screen.Reader) {
            resetReadingState()
        }
        return true
    }

    private fun resetReadingState() {
        searchItems = emptyList()
        searchError = null
        searchPerformed = false
        latestItems = emptyList()
        latestError = null
        latestPerformed = false
        detailsItem = null
        detailsError = null
        chapters = emptyList()
        chaptersError = null
        pages = emptyList()
        pagesError = null
        readerMessage = null
    }

    suspend fun loadInstalled() {
        runCatching { withContext(Dispatchers.IO) { extensionRepository.installed() } }
            .onSuccess { installed = it; installedError = null }
            .onFailure { installedError = "Installed extensions could not be read: ${it.display()}" }
    }

    suspend fun refreshLibrary() {
        val result = runCatching { withContext(Dispatchers.IO) { store.snapshot() } }
        result.onSuccess { librarySnapshot = it; libraryError = store.loadError }
            .onFailure { libraryError = "Library data could not be read: ${it.display()}" }
    }

    suspend fun refreshCatalog() {
        catalogLoading = true
        catalogError = null
        runCatching { withContext(Dispatchers.IO) { extensionRepository.fetchCatalog() } }
            .onSuccess { entries ->
                catalog = entries
                catalogLoaded = true
                extensionMessage = if (entries.isEmpty()) {
                    "Catalog verified. No extensions are published yet."
                } else {
                    "Catalog verified: ${entries.size} extension(s)."
                }
            }
            .onFailure {
                catalogError = "Catalog could not be verified: ${it.display()}"
            }
        catalogLoading = false
    }

    fun install(scope: CoroutineScope, entry: CatalogEntry) {
        if (installingId != null) return
        installingId = entry.id
        extensionMessage = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { extensionRepository.install(entry) } }
                .onSuccess {
                    extensionMessage = "Installed ${entry.name} v${entry.version}."
                    installed = withContext(Dispatchers.IO) { extensionRepository.installed() }
                    installedError = null
                }
                .onFailure { extensionMessage = "Install failed: ${it.display()}" }
            installingId = null
        }
    }

    fun uninstall(scope: CoroutineScope, id: String) {
        if (installingId != null) return
        installingId = id
        extensionMessage = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { extensionRepository.uninstall(id) } }
                .onSuccess {
                    extensionMessage = "Extension removed."
                    installed = withContext(Dispatchers.IO) { extensionRepository.installed() }
                    installedError = null
                }
                .onFailure { extensionMessage = "Remove failed: ${it.display()}" }
            installingId = null
        }
    }

    fun openSource(sourceId: String) {
        searchQuery = ""
        searchItems = emptyList()
        searchError = null
        searchPerformed = false
        latestItems = emptyList()
        latestError = null
        latestPerformed = false
        stack = stack + Screen.SourceDetail(sourceId)
    }

    fun search(scope: CoroutineScope, sourceId: String, query: String) {
        if (query.isBlank()) {
            searchError = "Enter a search term."
            return
        }
        searchQuery = query
        searchLoading = true
        searchError = null
        searchPerformed = true
        scope.launch {
            val ext = withContext(Dispatchers.IO) { extensionRepository.find(sourceId) }
            if (ext == null) {
                searchItems = emptyList()
                searchError = "This source is not installed."
                searchLoading = false
                return@launch
            }
            runCatching {
                require(ext.manifest.capabilities.contains("search")) { "This source does not support search." }
                SourceContract.parseSearch(ext.source, "search", fetchText(ext, "search", mapOf("query" to query)))
            }.onSuccess { searchItems = it; searchError = null }
                .onFailure { searchItems = emptyList(); searchError = "Search failed: ${it.display()}" }
            searchLoading = false
        }
    }

    fun loadLatest(scope: CoroutineScope, sourceId: String) {
        latestLoading = true
        latestError = null
        latestPerformed = true
        scope.launch {
            val ext = withContext(Dispatchers.IO) { extensionRepository.find(sourceId) }
            if (ext == null) {
                latestItems = emptyList()
                latestError = "This source is not installed."
                latestLoading = false
                return@launch
            }
            runCatching {
                require(ext.manifest.capabilities.contains("latest")) { "This source does not support latest updates." }
                SourceContract.parseSearch(ext.source, "latest", fetchText(ext, "latest", emptyMap()))
            }.onSuccess { latestItems = it; latestError = null }
                .onFailure { latestItems = emptyList(); latestError = "Latest failed: ${it.display()}" }
            latestLoading = false
        }
    }

    fun openDetails(scope: CoroutineScope, sourceId: String, mangaId: String, initial: SourceItem?) {
        detailsItem = initial
        detailsError = null
        chapters = emptyList()
        chaptersError = null
        stack = stack + Screen.Details(sourceId, mangaId, initial)
        scope.launch { loadDetails(sourceId, mangaId, initial) }
    }

    private suspend fun loadDetails(sourceId: String, mangaId: String, initial: SourceItem?) {
        val ext = withContext(Dispatchers.IO) { extensionRepository.find(sourceId) }
        if (ext == null) {
            detailsError = "This source is not installed."
            return
        }
        if (ext.manifest.capabilities.contains("details")) {
            detailsLoading = true
            runCatching {
                SourceContract.parseDetails(ext.source, fetchText(ext, "details", mapOf("id" to mangaId)), mangaId)
            }.onSuccess { detailsItem = it; detailsError = null }
                .onFailure {
                    if (detailsItem == null) detailsItem = initial
                    detailsError = "Details failed: ${it.display()}"
                }
            detailsLoading = false
        }
        if (ext.manifest.capabilities.contains("chapters")) {
            chaptersLoading = true
            runCatching {
                SourceContract.parseChapters(ext.source, fetchText(ext, "chapters", mapOf("id" to mangaId)))
            }.onSuccess { chapters = it; chaptersError = null }
                .onFailure { chapters = emptyList(); chaptersError = "Chapters failed: ${it.display()}" }
            chaptersLoading = false
        }
    }

    fun openReader(
        scope: CoroutineScope,
        sourceId: String,
        mangaId: String,
        mangaTitle: String,
        chapterId: String,
        chapterTitle: String,
        startPage: Int
    ) {
        pages = emptyList()
        pagesError = null
        pagesLoading = true
        readerMessage = null
        currentPage = startPage.coerceAtLeast(0)
        val screen = Screen.Reader(sourceId, mangaId, mangaTitle, chapterId, chapterTitle, startPage.coerceAtLeast(0))
        stack = stack + screen
        scope.launch { loadPages(screen) }
    }

    fun retryPages(scope: CoroutineScope) {
        val reader = current as? Screen.Reader ?: return
        pages = emptyList()
        pagesError = null
        pagesLoading = true
        readerMessage = null
        scope.launch { loadPages(reader) }
    }

    private suspend fun loadPages(reader: Screen.Reader) {
        val ext = runCatching { withContext(Dispatchers.IO) { extensionRepository.find(reader.sourceId) } }.getOrNull()
        if (ext == null) {
            pagesError = "This source is not installed."
            pagesLoading = false
            return
        }
        runCatching {
            require(ext.manifest.capabilities.contains("pages")) { "This source does not support page images." }
            SourceContract.parsePages(ext.source, fetchText(ext, "pages", mapOf("id" to reader.chapterId)))
        }.onSuccess { list ->
            pages = list
            currentPage = reader.startPage.coerceIn(0, list.lastIndex)
            pagesError = null
            persistProgress(reader, currentPage)
        }.onFailure {
            pages = emptyList()
            pagesError = "Could not load pages: ${it.display()}"
        }
        pagesLoading = false
    }

    fun setPage(scope: CoroutineScope, page: Int) {
        val reader = current as? Screen.Reader ?: return
        if (pages.isEmpty()) return
        val clamped = page.coerceIn(0, pages.lastIndex)
        if (clamped == currentPage) return
        currentPage = clamped
        scope.launch { persistProgress(reader, clamped) }
    }

    fun toggleBookmark(scope: CoroutineScope) {
        val reader = current as? Screen.Reader ?: return
        if (pages.isEmpty()) return
        val bookmark = Bookmark(
            sourceId = reader.sourceId,
            mangaId = reader.mangaId,
            mangaTitle = reader.mangaTitle,
            chapterId = reader.chapterId,
            chapterTitle = reader.chapterTitle,
            pageIndex = currentPage,
            createdAt = System.currentTimeMillis()
        )
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { store.toggleBookmark(bookmark) } }
                .onSuccess { (added, snapshot) ->
                    librarySnapshot = snapshot
                    libraryError = null
                    readerMessage = if (added) "Bookmark saved on page ${currentPage + 1}." else "Bookmark removed."
                }
                .onFailure { readerMessage = "Bookmark failed: ${it.display()}" }
        }
    }

    fun isBookmarked(): Boolean {
        val reader = current as? Screen.Reader ?: return false
        return librarySnapshot.bookmarks.any {
            it.sourceId == reader.sourceId && it.mangaId == reader.mangaId &&
                it.chapterId == reader.chapterId && it.pageIndex == currentPage
        }
    }

    fun isInLibrary(sourceId: String, mangaId: String): Boolean =
        librarySnapshot.library.any { it.sourceId == sourceId && it.mangaId == mangaId }

    fun toggleLibrary(scope: CoroutineScope) {
        val screen = current as? Screen.Details ?: return
        val item = detailsItem
        scope.launch {
            val exists = withContext(Dispatchers.IO) {
                store.snapshot().library.any { it.sourceId == screen.sourceId && it.mangaId == screen.mangaId }
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    if (exists) {
                        store.removeFromLibrary(screen.sourceId, screen.mangaId)
                    } else {
                        store.addToLibrary(
                            LibraryItem(
                                sourceId = screen.sourceId,
                                mangaId = screen.mangaId,
                                title = item?.title ?: screen.mangaId,
                                coverUrl = item?.coverUrl,
                                author = item?.author,
                                addedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }.onSuccess { librarySnapshot = it; libraryError = null }
                .onFailure { libraryError = "Library update failed: ${it.display()}" }
        }
    }

    fun startPage(sourceId: String, mangaId: String, chapterId: String): Int {
        val progress = librarySnapshot.progress.firstOrNull { it.sourceId == sourceId && it.mangaId == mangaId }
        return if (progress != null && progress.chapterId == chapterId) progress.pageIndex else 0
    }

    fun findProgress(sourceId: String, mangaId: String): ReadingProgress? =
        librarySnapshot.progress.firstOrNull { it.sourceId == sourceId && it.mangaId == mangaId }

    private suspend fun persistProgress(reader: Screen.Reader, page: Int) {
        val now = System.currentTimeMillis()
        runCatching {
            withContext(Dispatchers.IO) {
                store.saveProgress(ReadingProgress(reader.sourceId, reader.mangaId, reader.chapterId, page, now))
                store.recordHistory(
                    HistoryItem(
                        sourceId = reader.sourceId,
                        mangaId = reader.mangaId,
                        chapterId = reader.chapterId,
                        mangaTitle = reader.mangaTitle,
                        chapterTitle = reader.chapterTitle,
                        updatedAt = now
                    )
                )
                store.snapshot()
            }
        }.onSuccess { librarySnapshot = it; libraryError = null }
            .onFailure { libraryError = "Progress could not be saved: ${it.display()}" }
    }

    private suspend fun fetchText(ext: InstalledExtension, capability: String, values: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val url = SourceContract.buildUrl(ext.source, capability, values)
            val bytes = fetcher.get(url, setOf(ext.baseHost), Fetcher.DEFAULT_MAX_BYTES)
            bytes.toString(Charsets.UTF_8)
        }

    private fun Throwable.display(): String = message ?: javaClass.simpleName
}
