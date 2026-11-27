package com.folio.reader.ui.search

import com.folio.reader.database.*
import com.folio.reader.ml.SearchMode
import com.folio.reader.model.Book
import com.folio.reader.model.Bookmark
import com.folio.reader.model.Highlight
import com.folio.reader.model.Note
import com.folio.reader.ui.library.libraryTitleMatches
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.test.*

class BookSearchStateTest {
    private lateinit var directory: File
    private lateinit var db: Database
    private lateinit var search: JdbcSearchRepository
    private val book = Book("book", "The Book", epubHash = "hash", epubFileSize = 1)

    @BeforeTest fun setup() {
        directory = kotlin.io.path.createTempDirectory("folio-search-state-").toFile()
        db = Database(File(directory, "test.db").absolutePath)
        search = JdbcSearchRepository(db)
    }

    @AfterTest fun cleanup() { db.close(); directory.deleteRecursively() }

    private fun controller(repository: SearchRepository = search, state: SearchUiState = SearchUiState()) =
        BookSearchController(repository, JdbcHighlightRepository(db), JdbcNoteRepository(db), JdbcBookmarkRepository(db), state = state)
            .apply { mode = SearchMode.FULL_TEXT }

    @Test fun wordsMeaningAndCombinedDescribeRealScopes() {
        assertEquals(listOf("Words", "Meaning", "Combined"), SearchMode.entries.map { it.label })
        val shelf = bookSearchScopeDescription(SearchScope.TITLES, "Fiction", listOf("unread"))
        assertTrue(shelf.contains("in Fiction"))
        assertTrue(shelf.contains("unread"))
        val passages = bookSearchScopeDescription(SearchScope.CONTENT, "Fiction", listOf("unread"))
        assertTrue(passages.contains("across all books"))
        assertTrue(passages.contains("filters do not limit"))
    }

    @Test fun allBooksTitleFallbackIgnoresShelfOnlyForAnActiveQuery() {
        val outside = book.copy(id = "outside", title = "Outside the shelf", authors = listOf("Ada Lim"))
        val shelf = listOf(book)
        val library = shelf + outside
        assertEquals(emptyList(), libraryTitleMatches(shelf, library, "ada lim", acrossLibrary = false))
        assertEquals(listOf(outside), libraryTitleMatches(shelf, library, " Ada Lim ", acrossLibrary = true))
        assertEquals(shelf, libraryTitleMatches(shelf, library, "", acrossLibrary = true))
        assertNull(libraryTitleMatches(null, library, "ada lim", acrossLibrary = false))
        assertTrue(bookSearchScopeDescription(SearchScope.TITLES, "Fiction", listOf("unread"),
            titlesAcrossLibrary = true).contains("across all books"))
    }

    @Test fun noCloseMeaningMatchIsVisibleAndDifferentFromWorkingAndFailure() {
        val empty = bookSearchEmptyMessage("nothing", SearchScope.CONTENT, false, false, true, null, SearchMode.SEMANTIC)
        assertEquals("No close meaning matches", empty?.first)
        assertNull(bookSearchEmptyMessage("nothing", SearchScope.CONTENT, true, false, true, null, SearchMode.SEMANTIC))
        assertEquals("Search could not finish", bookSearchEmptyMessage("nothing", SearchScope.CONTENT,
            false, false, false, "Try again", SearchMode.FULL_TEXT)?.first)
        assertTrue(bookSearchEmptyMessage("", SearchScope.CONTENT, false, false, false, null, SearchMode.FULL_TEXT) != null)
    }

    @Test fun debounceKeepsResultsAttachedToTheirOriginalQueryAndRetainsReturnState() = runBlocking {
        val repository = object : SearchRepository by search {
            override fun searchInBook(bookId: String, query: String) = flowOf(listOf(SearchResult(bookId, "chapter", 0, "Chapter", query)))
        }
        val controller = controller(repository)
        controller.runSearch("old", SearchScope.CONTENT, listOf(book), this)
        withTimeout(3_000) { controller.searchJob!!.join() }
        controller.state.expandedKeyState.value = "hit:book:chapter:"
        controller.cancelSearch()
        val reopened = this@BookSearchStateTest.controller(repository, controller.state)
        assertEquals("old", reopened.query)
        assertEquals("hit:book:chapter:", reopened.state.expandedKeyState.value)
        assertSame(controller.state.listState, reopened.state.listState)
        reopened.runSearch("new", SearchScope.CONTENT, listOf(book), this)
        assertTrue(reopened.searching, "Debounce is working, not an empty answer")
        assertEquals("old", reopened.resultQuery)
        assertEquals("old", reopened.results.single().context)
        withTimeout(3_000) { reopened.searchJob!!.join() }
        assertEquals("new", reopened.resultQuery)
        assertEquals("new", reopened.results.single().context)
        assertNull(reopened.state.expandedKeyState.value)
    }

    @Test fun supersededNonCancellableResponseCannotClearTheNewWorkingState() = runBlocking {
        val oldStarted = CompletableDeferred<Unit>()
        val releaseOld = CompletableDeferred<Unit>()
        val releaseNew = CompletableDeferred<Unit>()
        val repository = object : SearchRepository by search {
            override fun searchInBook(bookId: String, query: String) = flow {
                if (query == "old") { oldStarted.complete(Unit); withContext(NonCancellable) { releaseOld.await() } }
                else releaseNew.await()
                emit(listOf(SearchResult(bookId, "chapter", 0, "Chapter", query)))
            }
        }
        val controller = controller(repository)
        try {
            controller.runSearch("old", SearchScope.CONTENT, listOf(book), this)
            withTimeout(3_000) { oldStarted.await() }
            val old = controller.searchJob!!
            controller.runSearch("new", SearchScope.CONTENT, listOf(book), this)
            releaseOld.complete(Unit)
            withTimeout(3_000) { old.join() }
            assertTrue(controller.searching)
            releaseNew.complete(Unit)
            withTimeout(3_000) { controller.searchJob!!.join() }
            assertEquals("new", controller.results.single().context)
            assertFalse(controller.searching)
        } finally { releaseOld.complete(Unit); releaseNew.complete(Unit); controller.cancelSearch() }
    }

    @Test fun repositoryFailureIsNotReportedAsNoWordMatches() = runBlocking {
        val repository = object : SearchRepository by search {
            override fun searchInBook(bookId: String, query: String) = flow<List<SearchResult>> { error("offline index") }
        }
        val controller = controller(repository)
        controller.runSearch("word", SearchScope.CONTENT, listOf(book), this)
        withTimeout(3_000) { controller.searchJob!!.join() }
        assertNotNull(controller.failure)
        assertFalse(controller.noStrongMatch)
        assertFalse(controller.searching)
    }

    @Test fun annotationsKeepSourceIdsLocatorsAndFullPreviewText() = runBlocking {
        val text = "saved text ".repeat(40)
        val highlights = object : HighlightRepository by JdbcHighlightRepository(db) {
            override fun getHighlightsForBook(bookId: String) = flowOf(listOf(
                Highlight("h1", bookId, "chapter", 7, "/7/12:3", "/7/12:20", text, deviceId = "test"),
                Highlight("h2", bookId, "chapter", 7, "/7/18:3", "/7/18:20", text, deviceId = "test")))
        }
        val notes = object : NoteRepository by JdbcNoteRepository(db) {
            override fun getNotesForBook(bookId: String) = flowOf(listOf(Note("n1", bookId, "chapter", 7, "/7/f450", text, deviceId = "test")))
        }
        val bookmarks = object : BookmarkRepository by JdbcBookmarkRepository(db) {
            override fun getBookmarksForBook(bookId: String) = flowOf(listOf(Bookmark("b1", bookId, "chapter", 7, "/7/24:0", "saved", deviceId = "test")))
        }
        suspend fun run(scope: SearchScope) = executeBookSearch("saved", scope, listOf(book), null, search, highlights, notes, bookmarks).annotationResults
        val hits = run(SearchScope.HIGHLIGHTS)
        assertEquals(listOf("h1", "h2"), hits.map { it.sourceId })
        assertEquals(text, hits.first().snippet)
        assertEquals("/7/12:3", hits.first().asBookHit().locator)
        assertEquals("h1", hits.first().asBookHit().highlightId)
        assertEquals("/7/f450", run(SearchScope.NOTES).single().asBookHit().locator)
        assertEquals("/7/24:0", run(SearchScope.BOOKMARKS).single().asBookHit().locator)
        assertEquals("Open saved passage", hits.first().asBookHit().actionLabel)
        assertEquals("Open chapter", BookHit(book, 7, "Chapter", "word").actionLabel)
        assertEquals("Open chapter", BookHit(book, 7, "Chapter", "word", locator = "").actionLabel)
        assertEquals("Open near passage", BookHit(book, 7, "Chapter", "meaning", .5f).actionLabel)
    }
}
