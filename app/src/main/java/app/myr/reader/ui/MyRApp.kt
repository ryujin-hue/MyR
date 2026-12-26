package app.myr.reader.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.myr.extension.ChapterItem
import app.myr.extension.SourceItem
import app.myr.reader.BuildConfig
import app.myr.reader.data.Bookmark
import app.myr.reader.data.HistoryItem
import app.myr.reader.data.LibraryItem
import app.myr.reader.net.ImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MyRColors = lightColorScheme(
    primary = Color(0xFF1F2937),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E7EB),
    onPrimaryContainer = Color(0xFF111827),
    background = Color.White,
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFF3F4F6),
    onSurfaceVariant = Color(0xFF4B5563),
    outline = Color(0xFFD1D5DB),
    error = Color(0xFFB91C1C)
)

private val DividerColor = Color(0xFFE5E7EB)
private val RowBackground = Color(0xFFF9FAFB)
private val sharedImageLoader = ImageLoader()

@Composable
fun MyRApp(controller: AppController, onCheckUpdate: () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        controller.loadInstalled()
        controller.refreshLibrary()
    }
    BackHandler(enabled = controller.stack.size > 1) { controller.back() }
    MaterialTheme(colorScheme = MyRColors) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(bottomBar = {
                if (controller.stack.size == 1) {
                    NavigationBar(containerColor = Color.White) {
                        val tabs = listOf(
                            "Home" to Screen.Home,
                            "Explore" to Screen.Explore,
                            "Library" to Screen.Library,
                            "Extensions" to Screen.Extensions,
                            "Settings" to Screen.Settings
                        )
                        tabs.forEach { (label, screen) ->
                            NavigationBarItem(
                                selected = controller.current == screen,
                                onClick = { controller.selectTab(screen) },
                                icon = { Text(label.take(1)) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }) { padding ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    if (controller.stack.size > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { controller.back() }) { Text("Back") }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = screenTitle(controller.current),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                        when (controller.current) {
                            Screen.Home -> HomeScreen(controller, scope)
                            Screen.Explore -> ExploreScreen(controller, scope)
                            Screen.Library -> LibraryScreen(controller, scope)
                            Screen.Extensions -> ExtensionsScreen(controller, scope)
                            Screen.Settings -> SettingsScreen(controller, onCheckUpdate)
                            is Screen.SourceDetail -> SourceDetailScreen(controller, scope)
                            is Screen.Details -> DetailsScreen(controller, scope)
                            is Screen.Reader -> ReaderScreen(controller, scope)
                        }
                    }
                }
            }
        }
    }
}

private fun screenTitle(screen: Screen): String = when (screen) {
    is Screen.SourceDetail -> "Source"
    is Screen.Details -> "Details"
    is Screen.Reader -> "Reader"
    else -> ""
}

@Composable
private fun HomeScreen(controller: AppController, scope: CoroutineScope) {
    val snapshot = controller.librarySnapshot
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Text("MyR", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Your reading space",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
        }
        controller.libraryError?.let { message ->
            item { ErrorText(message) }
        }
        item {
            Text("Continue reading", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
        }
        if (snapshot.history.isEmpty()) {
            item {
                EmptyText("Nothing in progress yet. Search a source in Explore to start reading.")
            }
        } else {
            items(snapshot.history.take(8), key = { "${it.sourceId}:${it.mangaId}" }) { item ->
                val progress = controller.findProgress(item.sourceId, item.mangaId)
                val subtitle = if (progress != null && progress.chapterId == item.chapterId) {
                    "${item.chapterTitle} · page ${progress.pageIndex + 1}"
                } else {
                    item.chapterTitle
                }
                ListRow(item.mangaTitle, subtitle) { openHistory(controller, scope, item) }
            }
        }
    }
}

private fun openHistory(controller: AppController, scope: CoroutineScope, item: HistoryItem) {
    val startPage = controller.startPage(item.sourceId, item.mangaId, item.chapterId)
    controller.openReader(
        scope, item.sourceId, item.mangaId, item.mangaTitle, item.chapterId, item.chapterTitle, startPage
    )
}

@Composable
private fun ExploreScreen(controller: AppController, scope: CoroutineScope) {
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Text("Explore", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
        }
        controller.installedError?.let { item { ErrorText(it) } }
        if (controller.installed.isEmpty()) {
            item {
                EmptyText("No extensions installed. Install a verified extension from the Extensions tab to search sources.")
                Spacer(Modifier.height(8.dp))
                Button(onClick = { controller.selectTab(Screen.Extensions) }) { Text("Open Extensions") }
            }
        } else {
            items(controller.installed, key = { it.id }) { ext ->
                ListRow(ext.manifest.name, "v${ext.manifest.version} · ${ext.manifest.description}") {
                    controller.openSource(ext.id)
                }
            }
        }
    }
}

@Composable
private fun SourceDetailScreen(controller: AppController, scope: CoroutineScope) {
    val screen = controller.current as? Screen.SourceDetail ?: return
    val ext = controller.installedById(screen.sourceId)
    if (ext == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            ErrorText("This source is not installed.")
        }
        return
    }
    val canSearch = ext.manifest.capabilities.contains("search")
    val canLatest = ext.manifest.capabilities.contains("latest")
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(ext.manifest.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "v${ext.manifest.version} · ${ext.manifest.id}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(ext.manifest.description, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Capabilities: ${ext.manifest.capabilities.sorted().joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
        }
        if (canSearch) {
            item {
                OutlinedTextField(
                    value = controller.searchQuery,
                    onValueChange = { controller.searchQuery = it },
                    label = { Text("Search this source") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        controller.search(scope, screen.sourceId, controller.searchQuery)
                    })
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { controller.search(scope, screen.sourceId, controller.searchQuery) }) {
                    Text("Search")
                }
            }
        }
        if (canLatest) {
            item {
                OutlinedButton(onClick = { controller.loadLatest(scope, screen.sourceId) }) {
                    Text("Load latest")
                }
            }
        }
        if (controller.searchLoading || controller.latestLoading) {
            item { LoadingRow("Loading...") }
        }
        controller.searchError?.let { item { ErrorText(it) } }
        controller.latestError?.let { item { ErrorText(it) } }
        if (controller.searchPerformed && !controller.searchLoading && controller.searchError == null && controller.searchItems.isEmpty()) {
            item { EmptyText("No search results.") }
        }
        if (controller.latestPerformed && !controller.latestLoading && controller.latestError == null && controller.latestItems.isEmpty()) {
            item { EmptyText("No latest entries.") }
        }
        if (controller.searchItems.isNotEmpty()) {
            item {
                Text("Search results", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            items(controller.searchItems, key = { "search:${it.id}" }) { item ->
                ResultRow(controller, scope, screen.sourceId, item)
            }
        }
        if (controller.latestItems.isNotEmpty()) {
            item {
                Text("Latest", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            items(controller.latestItems, key = { "latest:${it.id}" }) { item ->
                ResultRow(controller, scope, screen.sourceId, item)
            }
        }
    }
}

@Composable
private fun ResultRow(controller: AppController, scope: CoroutineScope, sourceId: String, item: SourceItem) {
    val host = controller.installedById(sourceId)?.baseHost
    Row(
        modifier = Modifier.fillMaxWidth().clickable {
            controller.openDetails(scope, sourceId, item.id, item)
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.coverUrl != null && host != null) {
            RemoteImage(item.coverUrl, host, Modifier.width(56.dp).height(76.dp).clip(RoundedCornerShape(4.dp)))
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            if (!item.author.isNullOrBlank()) {
                Text(item.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Divider()
}

@Composable
private fun DetailsScreen(controller: AppController, scope: CoroutineScope) {
    val screen = controller.current as? Screen.Details ?: return
    val ext = controller.installedById(screen.sourceId)
    val item = controller.detailsItem
    val host = ext?.baseHost
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (item != null) {
            item {
                Row(verticalAlignment = Alignment.Top) {
                    if (item.coverUrl != null && host != null) {
                        RemoteImage(item.coverUrl, host, Modifier.width(96.dp).height(132.dp).clip(RoundedCornerShape(4.dp)))
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        if (!item.author.isNullOrBlank()) {
                            Text(item.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!item.description.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(item.description, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (ext != null) {
                    val inLibrary = controller.isInLibrary(screen.sourceId, screen.mangaId)
                    OutlinedButton(onClick = { controller.toggleLibrary(scope) }) {
                        Text(if (inLibrary) "Remove from library" else "Add to library")
                    }
                }
            }
        }
        if (controller.detailsLoading) item { LoadingRow("Loading details...") }
        controller.detailsError?.let { item { ErrorText(it) } }
        controller.libraryError?.let { item { ErrorText(it) } }
        if (ext == null) {
            item { ErrorText("This source is not installed.") }
            return@LazyColumn
        }
        item {
            Text("Chapters", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (!ext.manifest.capabilities.contains("chapters")) {
            item { EmptyText("This source does not provide chapter lists.") }
        } else if (controller.chaptersLoading) {
            item { LoadingRow("Loading chapters...") }
        } else if (controller.chaptersError != null) {
            item { ErrorText(controller.chaptersError ?: "") }
        } else if (controller.chapters.isEmpty()) {
            item { EmptyText("No chapters available.") }
        } else {
            items(controller.chapters, key = { it.id }) { chapter ->
                val title = controller.detailsItem?.title ?: screen.initial?.title ?: screen.mangaId
                ListRow(chapter.title, chapterSubtitle(chapter)) {
                    val startPage = controller.startPage(screen.sourceId, screen.mangaId, chapter.id)
                    controller.openReader(
                        scope, screen.sourceId, screen.mangaId, title, chapter.id, chapter.title, startPage
                    )
                }
            }
        }
    }
}

private fun chapterSubtitle(chapter: ChapterItem): String? {
    val parts = listOfNotNull(
        chapter.number?.let { "No. $it" },
        chapter.date
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun ReaderScreen(controller: AppController, scope: CoroutineScope) {
    val reader = controller.current as? Screen.Reader ?: return
    val host = controller.installedById(reader.sourceId)?.baseHost
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(reader.mangaTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            reader.chapterTitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        when {
            controller.pagesLoading -> {
                LoadingRow("Loading pages...")
            }
            controller.pagesError != null -> {
                ErrorText(controller.pagesError ?: "")
                OutlinedButton(onClick = { controller.retryPages(scope) }) { Text("Retry") }
            }
            controller.pages.isEmpty() -> {
                EmptyText("No pages found for this chapter.")
            }
            else -> {
                val pageCount = controller.pages.size
                val pageIndex = controller.currentPage.coerceIn(0, pageCount - 1)
                Text(
                    "Page ${pageIndex + 1} / $pageCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (host == null) {
                    ErrorText("This source is not installed.")
                } else {
                    RemoteImage(
                        url = controller.pages[pageIndex],
                        host = host,
                        modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(4.dp))
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { controller.setPage(scope, pageIndex - 1) },
                        enabled = pageIndex > 0,
                        modifier = Modifier.weight(1f)
                    ) { Text("Previous") }
                    OutlinedButton(
                        onClick = { controller.setPage(scope, pageIndex + 1) },
                        enabled = pageIndex < pageCount - 1,
                        modifier = Modifier.weight(1f)
                    ) { Text("Next") }
                }
                OutlinedButton(onClick = { controller.toggleBookmark(scope) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (controller.isBookmarked()) "Remove bookmark" else "Bookmark this page")
                }
                controller.readerMessage?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall)
                }
                controller.libraryError?.let { ErrorText(it) }
            }
        }
    }
}

@Composable
private fun LibraryScreen(controller: AppController, scope: CoroutineScope) {
    val snapshot = controller.librarySnapshot
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Text("Library", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
        }
        controller.libraryError?.let { item { ErrorText(it) } }
        if (snapshot.library.isEmpty() && snapshot.history.isEmpty() && snapshot.bookmarks.isEmpty()) {
            item { EmptyText("Your library is empty. Add titles from a source, or start reading to create history.") }
            return@LazyColumn
        }
        if (snapshot.bookmarks.isNotEmpty()) {
            item { SectionTitle("Bookmarks") }
            items(snapshot.bookmarks, key = { "b:${it.sourceId}:${it.mangaId}:${it.chapterId}:${it.pageIndex}" }) { bookmark ->
                BookmarkRow(controller, scope, bookmark)
            }
        }
        if (snapshot.history.isNotEmpty()) {
            item { SectionTitle("History") }
            items(snapshot.history, key = { "h:${it.sourceId}:${it.mangaId}" }) { entry ->
                ListRow(entry.mangaTitle, entry.chapterTitle) { openHistory(controller, scope, entry) }
            }
        }
        if (snapshot.library.isNotEmpty()) {
            item { SectionTitle("Saved titles") }
            items(snapshot.library, key = { "l:${it.sourceId}:${it.mangaId}" }) { entry ->
                LibraryRow(controller, scope, entry)
            }
        }
    }
}

@Composable
private fun BookmarkRow(controller: AppController, scope: CoroutineScope, bookmark: Bookmark) {
    ListRow(
        bookmark.mangaTitle,
        "${bookmark.chapterTitle} · page ${bookmark.pageIndex + 1}"
    ) {
        val startPage = controller.startPage(bookmark.sourceId, bookmark.mangaId, bookmark.chapterId)
        val page = if (startPage > 0) startPage else bookmark.pageIndex
        controller.openReader(
            scope, bookmark.sourceId, bookmark.mangaId, bookmark.mangaTitle,
            bookmark.chapterId, bookmark.chapterTitle, page
        )
    }
}

@Composable
private fun LibraryRow(controller: AppController, scope: CoroutineScope, entry: LibraryItem) {
    ListRow(entry.title, entry.author) {
        controller.openDetails(
            scope, entry.sourceId, entry.mangaId,
            SourceItem(entry.mangaId, entry.title, entry.coverUrl, null, entry.author)
        )
    }
}

@Composable
private fun ExtensionsScreen(controller: AppController, scope: CoroutineScope) {
    LaunchedEffect(Unit) {
        if (!controller.catalogLoaded && !controller.catalogLoading) controller.refreshCatalog()
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Extensions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Extensions are declarative JSON definitions. Installing requires a signed catalog and matching SHA-256 hashes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
        controller.installedError?.let { item { ErrorText(it) } }
        item { SectionTitle("Installed") }
        if (controller.installed.isEmpty()) {
            item { EmptyText("No extensions installed.") }
        } else {
            items(controller.installed, key = { "installed:${it.id}" }) { ext ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ext.manifest.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "v${ext.manifest.version} · ${ext.id} · ${ext.manifest.capabilities.sorted().joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { controller.uninstall(scope, ext.id) },
                        enabled = controller.installingId == null
                    ) {
                        Text(if (controller.installingId == ext.id && ext.entry == null) "Working..." else "Remove")
                    }
                }
                Divider()
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            SectionTitle("Catalog")
            OutlinedButton(
                onClick = { scope.launch { controller.refreshCatalog() } },
                enabled = !controller.catalogLoading
            ) { Text(if (controller.catalogLoading) "Checking..." else "Refresh catalog") }
        }
        if (controller.catalogLoading) item { LoadingRow("Fetching and verifying catalog...") }
        controller.catalogError?.let { item { ErrorText(it) } }
        controller.extensionMessage?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
        if (controller.catalogLoaded && controller.catalogError == null) {
            item {
                Text(
                    "Verified catalog entries: ${controller.catalog.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(controller.catalog, key = { "catalog:${it.id}" }) { entry ->
                val isInstalled = controller.installed.any { it.id == entry.id }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "v${entry.version} · ${entry.id}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { controller.install(scope, entry) },
                        enabled = controller.installingId == null
                    ) {
                        Text(
                            when {
                                controller.installingId == entry.id -> "Installing..."
                                isInstalled -> "Reinstall"
                                else -> "Install"
                            }
                        )
                    }
                }
                Divider()
            }
        }
    }
}

@Composable
private fun SettingsScreen(controller: AppController, onCheckUpdate: () -> Unit) {
    val signingKeyConfigured = BuildConfig.EXTENSION_PUBLIC_KEY.isNotBlank()
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("MyR ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodyLarge)
        Text(
            "Application ID: ${BuildConfig.APPLICATION_ID}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Divider()
        Text("Updates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Checks GitHub Releases for a newer signed APK. Android asks for your approval before installing. Installation is never silent.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onCheckUpdate, enabled = !controller.updateBusy) {
            Text(if (controller.updateBusy) "Checking..." else "Check for updates")
        }
        if (controller.updateStatus.isNotBlank()) {
            Text(controller.updateStatus, style = MaterialTheme.typography.bodySmall)
        }
        Divider()
        Text("Extension security", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            if (signingKeyConfigured) "Extension catalog signing key: configured."
            else "Extension catalog signing key: not configured in this build. Extension installation is disabled.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            "Source requests allow only HTTPS GET to the declared host. Non-public network addresses, invalid redirects, oversized responses, and unverified extensions are rejected.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RemoteImage(url: String, host: String, modifier: Modifier = Modifier) {
    var loading by remember(url) { mutableStateOf(true) }
    var failed by remember(url) { mutableStateOf(false) }
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        loading = true
        failed = false
        val loaded = withContext(Dispatchers.IO) { sharedImageLoader.load(url, setOf(host)) }
        bitmap = loaded
        failed = loaded == null
        loading = false
    }
    Box(
        modifier = modifier.background(RowBackground),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        when {
            loading -> CircularProgressIndicator()
            image != null -> Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
            failed -> Text(
                "Image unavailable",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ListRow(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Divider()
}

@Composable
private fun Divider() {
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(DividerColor))
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
private fun ErrorText(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun EmptyText(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@Composable
private fun LoadingRow(message: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
        CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(message, style = MaterialTheme.typography.bodySmall)
    }
}
