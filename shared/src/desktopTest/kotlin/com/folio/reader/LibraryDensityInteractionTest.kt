package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.folio.reader.database.Database
import com.folio.reader.database.JdbcBookRepository
import com.folio.reader.database.JdbcBookmarkRepository
import com.folio.reader.database.JdbcCollectionRepository
import com.folio.reader.database.JdbcDocumentCategoryRepository
import com.folio.reader.database.JdbcDocumentRepository
import com.folio.reader.database.JdbcHighlightRepository
import com.folio.reader.database.JdbcNoteRepository
import com.folio.reader.database.JdbcSearchRepository
import com.folio.reader.database.JdbcSeriesRepository
import com.folio.reader.manga.*
import com.folio.reader.model.Book
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentFormat
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.library.*
import com.folio.reader.ui.manga.*
import com.folio.reader.ui.search.BookHit
import com.folio.reader.ui.search.BookSearchController
import com.folio.reader.ui.search.SearchScope
import com.folio.reader.ui.theme.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.swing.SwingUtilities
import kotlin.math.roundToInt
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LibraryDensityInteractionTest {
    @Test fun liveDensityChangesReflowRealBooksWithoutLosingTheirTitlesOrActions() = SwingUtilities.invokeAndWait {
        UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
        val size = mutableFloatStateOf(88f)
        val books = (1..6).map { Book(id = "$it", title = "Book $it", epubHash = "hash-$it", epubFileSize = 1024L) }
        val sidebarOpen = mutableStateOf(false)
        for ((width, scale, variants) in listOf(
            Triple(393, 1f, listOf(88f to (3 to 2), 176f to (2 to 1), 106f to (3 to 2), 107f to (3 to 2))),
            Triple(386, 1f, listOf(106f to (2 to 2))),
            Triple(320, 1f, listOf(106f to (2 to 1), 176f to (1 to 1))),
            Triple(393, 2f, listOf(106f to (2 to 1))),
            Triple(320, 2f, listOf(106f to (1 to 1))),
        )) {
            val sidebar = libraryCategoryWidth(width.dp)
            val clicks = mutableListOf<String>()
            val scene = ImageComposeScene(width, 3300, density = Density(1f, scale)) {
                FolioTheme.AppTheme(AppPalette.LIGHT, daylight = FolioDaylight.Neutral,
                    motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                    Box(Modifier.fillMaxSize().padding(start = if (sidebarOpen.value) sidebar else 0.dp)) {
                        CompositionLocalProvider(LocalLibraryCategoryReveal provides if (sidebarOpen.value) 1f else 0f) {
                            BookGrid(books, { clicks += it.id }, {}, {}, emptySet(), false, coverSize = size.floatValue)
                        }
                    }
                }
            }
            var frame = 0L
            try {
                for (open in listOf(false, true)) for ((value, columnsByState) in variants) {
                    sidebarOpen.value = open
                    size.floatValue = value
                    repeat(16) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
                    val current = scene.findNodes().filter { it.config.contains(SemanticsActions.OnClick) &&
                        it.texts().any { text -> text.startsWith("Book ") } }
                    val columns = if (open) columnsByState.second else columnsByState.first
                    assertEquals(6, current.size)
                    assertEquals(columns, current.map { it.boundsInRoot.left.toInt() }.distinct().size,
                        "$width dp / ${scale}x, cover $value, sidebar open $open")
                    assertEquals(if (open) sidebar.value.roundToInt().toFloat() else 20f, current.minOf { it.boundsInRoot.left })
                    assertEquals(width - 20f, current.maxOf { it.boundsInRoot.right })
                    current.forEach { assertTrue(it.boundsInRoot.width >= 48 && it.boundsInRoot.height >= 48) }
                    val last = current.single { "Book 6" in it.texts() }
                    assertTrue(last.config[SemanticsActions.OnClick].action!!.invoke())
                    assertEquals("6", clicks.last())
                }
                assertEquals(variants.size * 2, clicks.size)
            } finally { scene.close() }
        }
    }

    @Test fun sidebarCoexistsWithRealListsGridsAndComicSourceResults() {
        val root = kotlin.io.path.createTempDirectory("folio-category-shelves-").toFile()
        val db = Database(File(root, "library.db").path)
        val books = JdbcBookRepository(db)
        val collections = JdbcCollectionRepository(db)
        val docs = JdbcDocumentRepository(db)
        val docCategories = JdbcDocumentCategoryRepository(db)
        val settings = MangaReaderProgressTest.FakeSettingsRepo()
        val book = Book("book", "A book", epubHash = "hash-book", epubFileSize = 1024)
        val document = Document("doc", "The document", "the-document.txt", DocumentFormat.TXT, "text/plain", "hash-doc", 1024)
        val source = MangaSourceInfo(14, "Test Catalog", "en")
        val comic = MangaEntry("comic", source.id, source.name, "/comic", "The comic", inLibrary = true)
        val catalogResult = MangaBrowseItem("/another-comic", "Catalog comic")
        val entries = MutableStateFlow(listOf(comic))
        val mangaRepo = object : MangaRepository by MangaReaderProgressTest.FakeMangaRepo() {
            override fun observeLibrary() = entries
        }
        val backend = object : MangaBackend by MangaReaderProgressTest.FakeBackend(emptyMap()) {
            override fun observeSources() = MutableStateFlow(listOf(source))
            override suspend fun fetchBrowse(sourceId: Long, page: Int, mode: BrowseMode, query: String,
                filters: List<MangaFilter>?) = MangaBrowsePage(listOf(catalogResult), false)
        }
        val docVm = DocumentLibraryViewModel(docs, docCategories, settings)
        val comicVm = MangaLibraryViewModel(backend, mangaRepo, MangaReaderProgressTest.FakeCategoryRepo(),
            MangaReaderProgressTest.FakeChapterRepo(), settings)
        val browseVm = BrowseViewModel(backend, mangaRepo)
        try {
            runBlocking {
                books.insertBook(book, emitSyncEvent = false)
                collections.ensureSeeded()
                collections.ensureMembership(book.id)
                docs.upsertDocument(document)
                docCategories.ensureSeeded()
            }
            val bookVm = LibraryViewModel(books, collections, JdbcSeriesRepository(db))
            bookVm.keepVisible().use {
                runBlocking {
                    withTimeout(5_000) { bookVm.shelfReady.first { it } }
                }
            }
            val knownBooks = MutableStateFlow(listOf(book))
            SwingUtilities.invokeAndWait {
                UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf")).toURI()).parentFile)
                val mode = mutableStateOf(LibraryMode.BOOKS)
                val bookView = mutableStateOf(LibraryViewModel.ViewMode.GRID)
                val comicView = mutableStateOf(MangaViewMode.GRID)
                val bookSearch = mutableStateOf(false)
                val comicSearch = mutableStateOf(false)
                val bookSearchController = BookSearchController(JdbcSearchRepository(db), JdbcHighlightRepository(db),
                    JdbcNoteRepository(db), JdbcBookmarkRepository(db))
                val width = 393
                val sidebar = libraryCategoryWidth(width.dp).value.roundToInt().toFloat()
                val scene = ImageComposeScene(width, 640) {
                    CompositionLocalProvider(LocalFolioAndroidAppearance provides true, LocalFolioBarInset provides 64.dp) {
                        FolioTheme.AppTheme(AppPalette.PAPER_INK, daylight = FolioDaylight.Neutral,
                            motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                            Box(Modifier.fillMaxSize().background(FolioTheme.colors.background)) {
                                LibraryScreen(onBookClick = {}, onBookDetailClick = {}, onImportClick = {}, onSearchClick = {},
                                    onSettingsClick = {}, viewModel = bookVm, knownBooks = knownBooks,
                                    libraryMode = mode.value, onLibraryModeChange = { mode.value = it }, booksViewMode = bookView.value,
                                    bookSearchActive = bookSearch.value, bookSearchController = bookSearchController,
                                    documentLibraryViewModel = docVm, mangaLibraryViewModel = comicVm,
                                    mangaSearchActive = comicSearch.value, mangaSourcesAvailable = true,
                                    mangaContent = {
                                        MangaLibraryScreen(comicVm, backend, false, {}, {}, {}, {},
                                            viewMode = comicView.value, searchActive = comicSearch.value, browseViewModel = browseVm)
                                    })
                            }
                        }
                    }
                }
                var frame = 0L
                fun render() { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() }
                fun await(description: String, ready: () -> Boolean) {
                    val until = System.nanoTime() + 5_000_000_000L
                    do { repeat(3) { render() }; if (ready()) return } while (System.nanoTime() < until)
                    fail("Missing $description (${mode.value}/${bookView.value}/${comicView.value}); " +
                        "visible text: ${scene.findNodes().flatMap { it.texts() }}")
                }
                fun viewportTop() = scene.findNodes().single { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Library formats" }.boundsInRoot.bottom
                fun text(label: String) = scene.findNodes(merged = false).firstOrNull { label in it.texts() }
                fun item(label: String, textLeft: Float? = null) {
                    await("positioned item $label") {
                        scene.findNodes().any { it.config.contains(SemanticsActions.OnClick) &&
                             label in it.texts() && it.boundsInRoot.left == sidebar && it.boundsInRoot.top >= viewportTop() } &&
                            (textLeft == null || text(label)?.boundsInRoot?.left == textLeft)
                    }
                }
                fun empty(label: String, start: Float = sidebar) {
                    await(label) { text(label) != null }
                    assertEquals((start + width) / 2, text(label)!!.boundsInRoot.center.x, 1f, "$label must be centered in the shelf")
                }
                fun capture(name: String) {
                    val directory = File("build/visual-review/library-category-sidebar").apply { mkdirs() }
                    repeat(6) { render() }
                    scene.render(frame++ * 50_000_000L).use { image ->
                        image.encodeToData(EncodedImageFormat.PNG)!!.use { File(directory, "$name.png").writeBytes(it.bytes) }
                    }
                }
                try {
                    render()
                    val show = scene.findNodes().single { "Show categories" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                    assertTrue(show.config[SemanticsActions.OnClick].action!!.invoke())
                    for (view in LibraryViewModel.ViewMode.entries) {
                        bookView.value = view
                        item(book.title, when (view) {
                            LibraryViewModel.ViewMode.GRID -> null
                            LibraryViewModel.ViewMode.LIST -> sidebar + FolioTokens.coverInline.value + FolioTokens.space3.value
                            LibraryViewModel.ViewMode.COMPACT -> sidebar + 30f + FolioTokens.space3.value
                        })
                    }
                    bookSearchController.query = "signal"
                    bookSearchController.resultQuery = "signal"
                    bookSearchController.scope = SearchScope.CONTENT
                    bookSearchController.resultScope = SearchScope.CONTENT
                    bookSearchController.results = listOf(BookHit(book, 0, "Chapter one", "A quiet signal"))
                    bookSearch.value = true
                    await("book search results") { text("Book passages")?.boundsInRoot?.left == FolioTokens.gutter.value }
                    bookSearchController.results = emptyList()
                    empty("No word matches for \"signal\"", start = 0f)
                    bookSearch.value = false

                    mode.value = LibraryMode.MANGA
                    for (view in MangaViewMode.entries) {
                        comicView.value = view
                        item(comic.title, when (view) {
                            MangaViewMode.GRID -> null
                            MangaViewMode.LIST -> sidebar + FolioTokens.coverInline.value + FolioTokens.space3.value
                            MangaViewMode.COMPACT -> sidebar + 32f + 16f
                        })
                        if (view == MangaViewMode.GRID) capture("comics-library-393")
                    }
                    comicVm.searchScope.value = MangaSearchScope.SOURCES
                    comicVm.query.value = "Catalog"
                    comicVm.submitSourceSearch()
                    comicSearch.value = true
                    await("comic source results") { text(catalogResult.title) != null }
                    assertEquals(FolioTokens.space3.value, text("Results for \"Catalog\"")?.boundsInRoot?.left)
                    assertTrue(text("Results for \"Catalog\"")!!.boundsInRoot.top >= viewportTop())
                    assertEquals(2 * FolioTokens.space3.value, text(catalogResult.title)?.boundsInRoot?.left)
                    capture("comics-search-393")
                    comicSearch.value = false
                    entries.value = emptyList()
                    empty("Your Comics shelf is empty")

                    mode.value = LibraryMode.DOCUMENTS
                    for (view in DocumentViewMode.entries) {
                        docVm.setViewMode(view)
                        item(document.title, if (view == DocumentViewMode.LIST) sidebar + 48f + FolioTokens.space3.value else null)
                        if (view == DocumentViewMode.GRID) capture("documents-library-393")
                    }
                    docVm.setFormatFilter(DocumentFormat.PDF)
                    empty("No matching documents")

                    mode.value = LibraryMode.BOOKS
                    knownBooks.value = emptyList()
                    runBlocking { books.deleteBook(book.id, emitSyncEvent = false) }
                    empty("No books in library")
                } finally { scene.close() }
            }
        } finally {
            docVm.close()
            comicVm.scope.cancel()
            browseVm.scope.cancel()
            db.close()
            root.deleteRecursively()
        }
    }

    private fun ImageComposeScene.findNodes(merged: Boolean = true) =
        semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = merged) }

    private fun SemanticsNode.texts() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
}
