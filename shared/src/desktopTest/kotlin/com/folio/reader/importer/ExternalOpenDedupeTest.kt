package com.folio.reader.importer

import com.folio.reader.database.Database
import com.folio.reader.database.JdbcBookRepository
import com.folio.reader.database.JdbcDocumentCategoryRepository
import com.folio.reader.database.JdbcDocumentRepository
import com.folio.reader.database.JdbcReadingPositionRepository
import com.folio.reader.database.JdbcSearchRepository
import com.folio.reader.epub.EpubParser
import com.folio.reader.platform.DesktopPlatform
import com.folio.reader.platform.renderDesktopDocumentThumbnail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Guards the "open a file that is already in the library" contract: the second open of the same
 * content must hand back the existing row and change nothing, because the app layer keys its
 * import UX (shelf prompt, cloud-progress adopt, backfill, "Imported n of n" banner) off
 * [IncomingContentResult.isNewImport] versus [IncomingContentResult.isAlreadyInLibrary].
 */
class ExternalOpenDedupeTest {
    private lateinit var root: File
    private lateinit var platform: DesktopPlatform
    private lateinit var database: Database
    private lateinit var bookRepository: JdbcBookRepository
    private lateinit var documentRepository: JdbcDocumentRepository
    private lateinit var coordinator: IncomingContentCoordinator

    private val corpusDir = File("testbooks").absoluteFile.takeIf { it.isDirectory }
        ?: File("..", "testbooks")

    @BeforeTest
    fun setUp() {
        root = kotlin.io.path.createTempDirectory("folio-external-open-").toFile()
        platform = DesktopPlatform(root)
        database = Database(platform.fileSystem.getDatabasePath())
        bookRepository = JdbcBookRepository(database)
        documentRepository = JdbcDocumentRepository(database)
        coordinator = IncomingContentCoordinator(
            DocumentFormatDetector(),
            BookImporter(
                platform = platform,
                epubParser = EpubParser(platform),
                bookRepository = bookRepository,
                positionRepository = JdbcReadingPositionRepository(database),
                searchIndexer = SearchIndexer(JdbcSearchRepository(database)),
                hashUtil = platform.hasher
            ),
            DocumentImporter(
                platform,
                documentRepository,
                JdbcDocumentCategoryRepository(database),
                ::renderDesktopDocumentThumbnail
            )
        )
    }

    @AfterTest
    fun tearDown() {
        runCatching { database.close() }
        root.deleteRecursively()
    }

    @Test
    fun `reopening an imported epub adds no second copy and rewrites nothing`() = runBlocking {
        val source = checkNotNull(
            corpusDir.listFiles { file -> file.extension.equals("epub", ignoreCase = true) }
                ?.minByOrNull { it.length() }
        ) { "corpus required" }

        val first = coordinator.import(source.absolutePath, source.name)
        val book = assertIs<IncomingContentResult.ImportedBook>(first).book
        assertTrue(first.isNewImport)
        assertFalse(first.isAlreadyInLibrary)

        // Reading state recorded after the first open must survive the second one.
        bookRepository.updateNormalizedProgress(book.id, 0.4)
        val storedBefore = assertNotNull(bookRepository.getBook(book.id))

        val second = coordinator.import(source.absolutePath, source.name)
        val duplicate = assertIs<IncomingContentResult.DuplicateBook>(second)
        assertTrue(second.isAlreadyInLibrary)
        assertFalse(second.isNewImport)
        assertEquals(book.id, duplicate.book.id)

        val storedAfter = assertNotNull(bookRepository.getBook(book.id))
        assertEquals(storedBefore, storedAfter)
        assertEquals(0.4, storedAfter.normalizedProgress, 1e-9)
        assertEquals(listOf(book.id), bookRepository.getAllBooks().first().map { it.id })
        assertEquals(
            1,
            assertNotNull(platform.fileSystem.libraryBooksDir.listFiles()).count { it.isDirectory },
            "the second open must not write a second library copy"
        )
    }

    @Test
    fun `reopening an imported document returns the existing row`() = runBlocking {
        val note = File(root, "note.txt").apply { writeText("already in the library") }
        val first = assertIs<IncomingContentResult.ImportedDocument>(
            coordinator.import(note.absolutePath, note.name)
        )
        assertTrue(first.isNewImport)

        // Stood in for a second tap on the same file reached through a different path.
        val copy = File(root, "note copy.txt").apply { note.copyTo(this, overwrite = true) }
        val second = coordinator.import(copy.absolutePath, copy.name)

        val duplicate = assertIs<IncomingContentResult.DuplicateDocument>(second)
        assertTrue(second.isAlreadyInLibrary)
        assertEquals(first.document.id, duplicate.document.id)
        assertEquals(1, documentRepository.observeDocuments().first().size)
    }

    @Test
    fun `a mixed batch reports the selected files without opening either document`() = runBlocking {
        val original = File(root, "original.txt").apply { writeText("A previously read document.") }
        val existing = assertIs<IncomingContentResult.ImportedDocument>(coordinator.import(original.absolutePath)).document
        documentRepository.markOpened(existing.id)
        val openedAt = assertNotNull(documentRepository.getDocument(existing.id)?.lastOpenedAt)

        val copy = File(root, "stage-1.txt").apply { writeBytes(original.readBytes()) }
        val fresh = File(root, "stage-2.txt").apply { writeText("A new document.") }
        val broken = File(root, "stage-3.pdf").apply { writeText("Not a PDF.") }
        val results = coordinator.importManyWithDetails(listOf(
            IncomingContent(copy.absolutePath, "selected copy.txt"),
            IncomingContent(fresh.absolutePath, "new notes.txt"),
            IncomingContent(broken.absolutePath, "broken pages.pdf"),
        ))

        assertEquals(listOf("selected copy.txt", "new notes.txt", "broken pages.pdf"), results.map { it.filename })
        assertEquals(existing.id, assertIs<IncomingContentResult.DuplicateDocument>(results[0].result).document.id)
        assertEquals(existing.title, results[0].libraryTitle)
        val added = assertIs<IncomingContentResult.ImportedDocument>(results[1].result).document
        assertIs<IncomingContentResult.Corrupt>(results[2].result)
        assertEquals("Missing required PDF content signature", results[2].failureReason)
        assertNull(results[2].libraryTitle)
        assertNull(documentRepository.getDocument(added.id)?.lastOpenedAt)
        assertEquals(openedAt, documentRepository.getDocument(existing.id)?.lastOpenedAt)
    }

    @Test
    fun `a pre hashed reopen copies nothing into document storage`() = runBlocking {
        val note = File(root, "report.txt").apply { writeText("already in the library, cheaply") }
        val imported = assertIs<IncomingContentResult.ImportedDocument>(
            coordinator.import(note.absolutePath, note.name)
        )

        // A second copy under a different name: same bytes, so the caller's digest is enough to
        // settle it. Staging is what the expensive part used to be — it copies every byte.
        val reopened = File(root, "report (1).txt").apply { writeBytes(note.readBytes()) }
        val result = coordinator.import(
            reopened.absolutePath,
            reopened.name,
            sourceSha256 = platform.hasher.sha256File(reopened.absolutePath)
        )
        assertEquals(imported.document.id, assertIs<IncomingContentResult.DuplicateDocument>(result).document.id)

        val entries = assertNotNull(platform.fileSystem.libraryDocumentsDir.list()).toList()
        assertEquals(listOf(imported.document.id), entries, "no staging directory may be created")
    }

    @Test
    fun `racing pre hashed reopens still settle on one document`() = runBlocking {
        val bytes = "four taps on the same file".toByteArray()
        val files = (1..4).map { index ->
            File(root, "race-$index.txt").apply { writeBytes(bytes) }
        }
        val hash = platform.hasher.sha256File(files.first().absolutePath)

        val results = coordinator.importMany(
            files.map { file -> IncomingContent(file.absolutePath, file.name, sha256 = hash) }
        )

        assertEquals(1, results.count { it is IncomingContentResult.ImportedDocument })
        val duplicates = results.filterIsInstance<IncomingContentResult.DuplicateDocument>()
        assertEquals(3, duplicates.size)
        assertEquals(1, documentRepository.observeDocuments().first().size)
        val winner = assertIs<IncomingContentResult.ImportedDocument>(
            results.first { it is IncomingContentResult.ImportedDocument }
        ).document
        assertTrue(duplicates.all { it.document.id == winner.id })
    }
}
