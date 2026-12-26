package app.myr.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store(file: java.io.File) = LibraryStore(file)

    @Test
    fun persistsLibraryHistoryProgressAndBookmarks() {
        val file = folder.newFile("library.json")
        file.delete()
        val store = store(file)
        val item = LibraryItem("org.example.source", "m1", "Manga", "https://source.example/c.jpg", "Author", 1000L)
        store.addToLibrary(item)
        store.recordHistory(HistoryItem("org.example.source", "m1", "c1", "Manga", "Chapter 1", 2000L))
        store.recordHistory(HistoryItem("org.example.source", "m2", "c2", "Manga 2", "Chapter 2", 3000L))
        store.recordHistory(HistoryItem("org.example.source", "m1", "c3", "Manga", "Chapter 3", 4000L))
        store.saveProgress(ReadingProgress("org.example.source", "m1", "c3", 4, 5000L))
        val (added, snapshot) = store.toggleBookmark(
            Bookmark("org.example.source", "m1", "Manga", "c3", "Chapter 3", 4, 6000L)
        )
        assertTrue(added)

        val reloaded = store(file)
        assertNull(reloaded.loadError)
        val loaded = reloaded.snapshot()
        assertEquals(1, loaded.library.size)
        assertEquals("Manga", loaded.library[0].title)
        assertEquals(2, loaded.history.size)
        assertEquals("m1", loaded.history[0].mangaId)
        assertEquals("c3", loaded.history[0].chapterId)
        assertEquals(1, loaded.bookmarks.size)
        assertEquals(4, reloaded.progress("org.example.source", "m1")?.pageIndex)
        assertEquals(1, snapshot.bookmarks.size)
    }

    @Test
    fun togglesBookmarkAndRemovesLibrary() {
        val file = folder.newFile("library.json")
        file.delete()
        val store = store(file)
        store.addToLibrary(LibraryItem("s", "m", "T", null, null, 1L))
        val bookmark = Bookmark("s", "m", "T", "c", "C", 0, 1L)
        assertTrue(store.toggleBookmark(bookmark).first)
        assertFalse(store.toggleBookmark(bookmark).first)
        assertTrue(store.snapshot().bookmarks.isEmpty())
        assertEquals(0, store.removeFromLibrary("s", "m").library.size)
    }

    @Test
    fun rejectsCorruptFileAndDisablesMutations() {
        val file = folder.newFile("library.json")
        file.writeText("not json")
        val store = store(file)
        assertNotNull(store.loadError)
        assertTrue(store.snapshot().library.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            store.addToLibrary(LibraryItem("s", "m", "T", null, null, 1L))
        }
        assertNull(store.snapshot().library.firstOrNull())
    }

    @Test
    fun rejectsUnsupportedVersion() {
        val file = folder.newFile("library.json")
        file.writeText("""{"version":99,"library":[],"history":[],"progress":[],"bookmarks":[]}""")
        val store = store(file)
        assertNotNull(store.loadError)
    }

    @Test
    fun rejectsMalformedEntries() {
        val file = folder.newFile("library.json")
        file.writeText("""{"version":1,"library":[{"sourceId":"s"}],"history":[],"progress":[],"bookmarks":[]}""")
        val store = store(file)
        assertNotNull(store.loadError)
    }
}
