package com.folio.reader.ui.document

import androidx.compose.ui.graphics.ImageBitmap
import com.folio.reader.database.Database
import com.folio.reader.database.JdbcDocumentRepository
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentBookmark
import com.folio.reader.model.DocumentFormat
import com.folio.reader.model.DocumentLocator
import com.folio.reader.model.DocumentPosition
import com.folio.reader.platform.DesktopPlatform
import com.folio.reader.ui.render.ReaderSection
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class DocumentReaderViewModelTest {
    private lateinit var root: File
    private lateinit var platform: DesktopPlatform
    private lateinit var database: Database
    private lateinit var repository: JdbcDocumentRepository
    private var viewModel: DocumentReaderViewModel? = null

    @BeforeTest
    fun setUp() {
        root = createTempDirectory("folio-document-reader-").toFile()
        platform = DesktopPlatform(root)
        database = Database(platform.fileSystem.getDatabasePath())
        repository = JdbcDocumentRepository(database)
        // Outlives each view model by design, so it must not outlive a test either.
        reflowableContentCache.clear()
    }

    @AfterTest
    fun tearDown() {
        // close() is suspend now; bridge it here since @AfterTest must be non-suspend.
        runBlocking { viewModel?.close() }
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun restoresClampsAndPersistsFixedPageAndBookmarks() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("pdf-doc"), "original.pdf")
            .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
        repository.upsertDocument(document("pdf-doc", DocumentFormat.PDF, original))
        repository.upsertPosition(
            DocumentPosition(
                "pdf-doc",
                DocumentLocator.FixedPage(pageIndex = 9),
                0.9
            )
        )

        val reader = reader().also { it.open("pdf-doc") }
        val restored = awaitReady(reader)
        assertEquals(9, restored.currentPage)
        assertEquals(0.9, restored.normalizedProgress)

        reader.onPdfOpened(3)
        assertEquals(2, reader.state.value.currentPage)
        assertEquals(1.0, reader.state.value.normalizedProgress)
        val persisted = withTimeout(2_000) {
            repository.observePosition("pdf-doc").first {
                (it?.locator as? DocumentLocator.FixedPage)?.pageIndex == 2
            }
        }
        assertEquals(1.0, persisted?.normalizedProgress)

        reader.toggleBookmark()
        val bookmarked = withTimeout(2_000) {
            reader.state.first { it.bookmarks.size == 1 }
        }
        assertTrue(bookmarked.isCurrentPositionBookmarked)
        assertEquals("Page 3", bookmarked.bookmarks.single().label)

        reader.removeBookmark(bookmarked.bookmarks.single().id)
        withTimeout(2_000) { reader.state.first { it.bookmarks.isEmpty() } }
        // Pin the return type to Unit. This is an expression-body runBlocking whose
        // trailing withTimeout yields DocumentReaderState, and JUnit5 silently drops
        // (never runs) test methods that do not return void/Unit.
        Unit
    }

    @Test
    fun switchingFixedPageModePreservesCurrentPage() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("mode-pdf"), "original.pdf")
            .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
        repository.upsertDocument(document("mode-pdf", DocumentFormat.PDF, original))

        val reader = reader().also { it.open("mode-pdf") }
        awaitReady(reader)
        reader.onPdfOpened(12)
        reader.setCurrentPage(7)

        reader.setMode(DocumentReaderMode.CONTINUOUS)
        assertEquals(DocumentReaderMode.CONTINUOUS, reader.state.value.mode)
        assertEquals(7, reader.state.value.currentPage)

        reader.setMode(DocumentReaderMode.SINGLE_PAGE)
        assertEquals(DocumentReaderMode.SINGLE_PAGE, reader.state.value.mode)
        assertEquals(7, reader.state.value.currentPage)

        reader.seekToProgress(0.5f)
        assertEquals(6, reader.state.value.currentPage)
        assertEquals(6.0 / 11.0, reader.state.value.normalizedProgress)
    }

    @Test
    fun restoresAndPersistsReflowableProgressAndBookmark() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("html-doc"), "original.html")
            .apply { parentFile.mkdirs(); writeText("source") }
        platform.fileSystem.getDocumentGeneratedIndexPath("html-doc").let { path ->
            File(path).writeText("<html><body>Document</body></html>")
        }
        repository.upsertDocument(document("html-doc", DocumentFormat.HTML, original))
        val locator = DocumentLocator.Reflowable(
            sectionId = DOCUMENT_REFLOWABLE_SECTION,
            domLocator = "#saved",
            characterOffset = 12
        )
        repository.upsertPosition(DocumentPosition("html-doc", locator, 0.65))

        val reader = reader().also { it.open("html-doc") }
        val restored = awaitReady(reader)
        assertEquals(0.65, restored.normalizedProgress)
        assertEquals(locator, restored.reflowableLocator)
        assertIs<DocumentReaderContent.Reflowable>(
            (restored.loadState as DocumentReaderLoadState.Ready).content
        )

        reader.updateReflowablePage(3, 8)
        assertEquals(3, reader.state.value.currentPage)
        assertEquals(8, reader.state.value.pageCount)

        reader.seekToProgress(0.25f)
        assertEquals(0.25, reader.state.value.normalizedProgress)

        reader.updateReflowableProgress(1.5f, 42)
        val persisted = withTimeout(2_000) {
            repository.observePosition("html-doc").first {
                it?.normalizedProgress == 1.0 &&
                    (it.locator as? DocumentLocator.Reflowable)?.characterOffset == 42
            }
        }
        assertEquals(1.0, persisted?.normalizedProgress)

        reader.toggleBookmark()
        val bookmarked = withTimeout(2_000) {
            reader.state.first { it.bookmarks.size == 1 }
        }
        assertTrue(bookmarked.isCurrentPositionBookmarked)
    }

    @Test
    fun persistedDefaultModeSeedsTheReaderAndModeChangesReportForPersistence() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("mode-default"), "original.pdf")
            .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
        repository.upsertDocument(document("mode-default", DocumentFormat.PDF, original))

        var reported: DocumentReaderMode? = null
        val reader = DocumentReaderViewModel(
            repository = repository,
            fileSystem = platform.fileSystem,
            initialMode = DocumentReaderMode.CONTINUOUS,
            onModeChanged = { reported = it },
            dispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.IO
        ).also { viewModel = it }

        // The persisted default is honored on open — the mode is no longer
        // per-visit memory reset to single-page every time.
        val restored = awaitReady(reader.also { it.open("mode-default") })
        assertEquals(DocumentReaderMode.CONTINUOUS, restored.mode)

        // A mode change reports through, so the host can write it into the
        // reader defaults (and it then syncs like any other setting). The
        // Unconfined dispatcher + non-suspending callback land the report
        // before setMode returns.
        reader.setMode(DocumentReaderMode.SINGLE_PAGE)
        assertEquals(DocumentReaderMode.SINGLE_PAGE, reported)
        assertEquals(DocumentReaderMode.SINGLE_PAGE, reader.state.value.mode)

        // Setting the mode it already holds is a no-op — no spurious writes.
        reported = null
        reader.setMode(DocumentReaderMode.SINGLE_PAGE)
        assertEquals(null, reported)
    }

    @Test
    fun servesAReopenFromTheChunkCacheWithoutReadingTheFile() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("warm-doc"), "original.html")
            .apply { parentFile.mkdirs(); writeText("source") }
        val index = File(platform.fileSystem.getDocumentGeneratedIndexPath("warm-doc"))
            .apply { parentFile.mkdirs(); writeText("<html><body>On disk</body></html>") }
        repository.upsertDocument(document("warm-doc", DocumentFormat.HTML, original))

        // No chunking of that file yields this pair, so reading it back is proof the open never
        // went to disk — which is the whole point: reopening used to re-read and re-parse the
        // entire document on every visit.
        val cached = ReflowableContent(
            html = "<html><body>From cache</body></html>",
            chunks = listOf(
                ReaderSection(
                    spineIndex = 0,
                    chapterId = "document-chunk-0",
                    href = "generated/index.html",
                    html = "<body>From cache</body>"
                )
            )
        )
        reflowableContentCache.put(ReflowableContentKey("warm-doc", "hash-warm-doc", index.length()), cached)

        val reader = reader().also { it.open("warm-doc") }
        val ready = awaitReady(reader)

        assertEquals(cached.html, reflowableHtml(ready))
        assertEquals(cached.chunks, ready.reflowableWindow)
    }

    @Test
    fun regeneratingADocumentsContentReplacesItsCachedChunks() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("regen-doc"), "original.html")
            .apply { parentFile.mkdirs(); writeText("source") }
        val index = File(platform.fileSystem.getDocumentGeneratedIndexPath("regen-doc"))
            .apply { parentFile.mkdirs(); writeText("<html><body>First</body></html>") }
        repository.upsertDocument(document("regen-doc", DocumentFormat.HTML, original))

        val cold = reader().also { it.open("regen-doc") }
        val firstHtml = reflowableHtml(awaitReady(cold))
        assertNotNull(reflowableContentCache[ReflowableContentKey("regen-doc", "hash-regen-doc", index.length())])
        cold.close()

        index.writeText("<html><body>Second, rewritten after a re-import</body></html>")
        val warm = reader().also { it.open("regen-doc") }

        assertTrue(reflowableHtml(awaitReady(warm)) != firstHtml, "a rewritten document must not replay old chunks")
    }

    private fun reflowableHtml(state: DocumentReaderState): String =
        assertIs<DocumentReaderContent.Reflowable>(
            assertIs<DocumentReaderLoadState.Ready>(state.loadState).content
        ).html

    @Test fun pdfPreviewCancelAndReturnPreserveTheRealPageViewport() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("preview-pdf"), "original.pdf")
            .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
        repository.upsertDocument(document("preview-pdf", DocumentFormat.PDF, original))
        val reader = reader().also { it.open("preview-pdf") }
        awaitReady(reader)
        reader.onPdfOpened(12)
        reader.state.value.fixedPageNavigationRequest?.let { reader.onFixedPageNavigationApplied(it.nonce) }
        reader.setCurrentPage(3)
        val locator = DocumentLocator.FixedPage(pageIndex = 3, normalizedX = -.08, normalizedY = .12)
        reader.updateFixedPageViewport(locator, 2f)
        val origin = assertNotNull(reader.state.value.navigationPoint())
        withTimeout(2_000) { repository.observePosition("preview-pdf").first { it?.locator == locator } }

        reader.previewProgress(.8f)
        assertEquals(3, reader.state.value.currentPage)
        assertEquals(locator, repository.observePosition("preview-pdf").first()?.locator)
        reader.cancelPreview()
        assertNull(reader.state.value.preview)
        assertEquals(origin, reader.state.value.navigationPoint())

        reader.previewProgress(.8f)
        reader.commitPreview()
        assertEquals(9, reader.state.value.currentPage)
        assertEquals(origin, reader.state.value.returnPoint)
        reader.state.value.fixedPageNavigationRequest?.let { reader.onFixedPageNavigationApplied(it.nonce) }
        reader.rotateClockwise()
        reader.setMode(DocumentReaderMode.CONTINUOUS)
        reader.returnToOrigin()
        assertEquals(origin, reader.state.value.navigationPoint())
        assertEquals(locator, reader.state.value.fixedPageNavigationRequest?.locator)
        assertEquals(2f, reader.state.value.fixedPageNavigationRequest?.zoom)
        assertNull(reader.state.value.returnPoint)
    }

    @Test fun reflowablePeekDoesNotPersistUntilCommitAndRestoresItsOrigin() = runBlocking {
        val original = File(platform.fileSystem.getDocumentDir("preview-html"), "original.html")
            .apply { parentFile.mkdirs(); writeText("source") }
        File(platform.fileSystem.getDocumentGeneratedIndexPath("preview-html"))
            .writeText("<body>" + (0..30).joinToString("") { "<p>Paragraph $it has a real reading passage.</p>" } + "</body>")
        repository.upsertDocument(document("preview-html", DocumentFormat.HTML, original))
        val reader = reader().also { it.open("preview-html") }
        awaitReady(reader)
        reader.updateReflowableProgress(.25f, 20)
        val origin = assertNotNull(reader.state.value.navigationPoint())
        withTimeout(2_000) { repository.observePosition("preview-html").first { it?.normalizedProgress == origin.normalizedProgress } }
        assertFalse(reader.previewProgress(.8f, fixedPageThumbnail = { null }))
        val preview = withTimeout(2_000) { reader.state.first { it.preview?.loading == false } }.preview
        assertTrue(assertNotNull(preview?.excerpt).contains("Paragraph"))
        assertEquals(origin.normalizedProgress, reader.state.value.normalizedProgress)
        assertEquals(origin.normalizedProgress, repository.observePosition("preview-html").first()?.normalizedProgress)
        reader.cancelPreview()
        assertEquals(origin, reader.state.value.navigationPoint())
        reader.previewProgress(.8f)
        reader.commitPreview()
        assertEquals(.8f.toDouble(), reader.state.value.normalizedProgress)
        assertEquals(origin, reader.state.value.returnPoint)
        reader.returnToOrigin()
        assertEquals(origin.normalizedProgress, reader.state.value.normalizedProgress)
        assertEquals<DocumentLocator?>(origin.locator, reader.state.value.reflowableLocator)
        assertNotNull(reader.state.value.reflowableSeekRequest)
        Unit
    }

    @Test fun fixedPageChoicesWithoutThumbnailsOpenDirectlyAndRestoreTheOrigin() = runBlocking {
        val id = "direct-pdf"
        val original = File(platform.fileSystem.getDocumentDir(id), "original.pdf")
            .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
        repository.upsertDocument(document(id, DocumentFormat.PDF, original))
        val reader = reader().also { it.open(id) }
        awaitReady(reader)
        reader.onPdfOpened(11)
        reader.state.value.fixedPageNavigationRequest?.let { reader.onFixedPageNavigationApplied(it.nonce) }
        reader.setCurrentPage(2)
        val viewport = DocumentLocator.FixedPage(pageIndex = 2, normalizedX = -.08, normalizedY = .12)
        reader.updateFixedPageViewport(viewport, 2f)
        val origin = assertNotNull(reader.state.value.navigationPoint())

        assertTrue(reader.previewProgress(.8f, origin, fixedPageThumbnail = { null }))
        assertEquals(8, reader.state.value.currentPage)
        assertNull(reader.state.value.preview)
        assertEquals(origin, reader.state.value.returnPoint)
        reader.returnToOrigin()
        assertEquals(origin, reader.state.value.navigationPoint())
        assertEquals(viewport, reader.state.value.fixedPageNavigationRequest?.locator)
        assertEquals(2f, reader.state.value.fixedPageNavigationRequest?.zoom)
        assertNull(reader.state.value.returnPoint)

        val bookmark = DocumentBookmark("saved", id, DocumentLocator.FixedPage(pageIndex = 5), "Saved page")
        assertTrue(reader.previewBookmark(bookmark, fixedPageThumbnail = { null }))
        assertEquals(5, reader.state.value.currentPage)
        assertEquals(origin, reader.state.value.returnPoint)
        assertNull(reader.state.value.preview)
        reader.returnToOrigin()

        val thumbnail = ImageBitmap(12, 16)
        assertFalse(reader.previewProgress(0f, fixedPageThumbnail = { page -> thumbnail.takeIf { page == 0 } }))
        assertSame(thumbnail, reader.state.value.preview?.thumbnail)
        assertEquals(origin, reader.state.value.navigationPoint())
        reader.commitPreview()
        assertEquals(0, reader.state.value.currentPage)
        assertEquals(origin, reader.state.value.returnPoint)
    }

    private fun reader() = DocumentReaderViewModel(
        repository = repository,
        fileSystem = platform.fileSystem,
        dispatcher = Dispatchers.Unconfined,
        ioDispatcher = Dispatchers.IO
    ).also { viewModel = it }

    private suspend fun awaitReady(reader: DocumentReaderViewModel): DocumentReaderState =
        withTimeout(2_000) {
            reader.state.first { it.loadState !is DocumentReaderLoadState.Loading }
        }.also { assertIs<DocumentReaderLoadState.Ready>(it.loadState) }

    private fun document(id: String, format: DocumentFormat, original: File) = Document(
        id = id,
        title = id,
        originalFilename = original.name,
        format = format,
        mimeType = if (format == DocumentFormat.PDF) "application/pdf" else "text/html",
        contentHash = "hash-$id",
        byteSize = original.length(),
        localPath = original.absolutePath
    )
}
