package com.folio.reader.importer

import com.folio.reader.model.Book
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentFormat
import kotlin.test.Test
import kotlin.test.assertEquals

class ImportResultSummaryTest {
    private val book = Book(id = "book", title = "Book", epubHash = "hash", epubFileSize = 1024)
    private val document = Document(
        id = "document", title = "Document", originalFilename = "notes.pdf",
        format = DocumentFormat.PDF, mimeType = "application/pdf", contentHash = "document-hash", byteSize = 1024,
    )

    @Test
    fun mixedBatchReportsTypesDuplicatesAndAllFailures() {
        assertEquals(
            "Books: 1 added. Documents: 1 added. Already in library: 2. Could not import: 3",
            importResultSummary(listOf(
                IncomingContentResult.ImportedBook(book), IncomingContentResult.ImportedDocument(document),
                IncomingContentResult.DuplicateBook(book), IncomingContentResult.DuplicateDocument(document),
                IncomingContentResult.Unsupported("Unsupported type"), IncomingContentResult.Corrupt("Damaged file"),
            ), unreadableFiles = 1),
        )
    }

    @Test
    fun duplicatesAreNeverReportedAsNewImports() {
        assertEquals("Already in library: 1", importResultSummary(listOf(IncomingContentResult.DuplicateBook(book))))
        assertEquals("Already in library: 1", importResultSummary(listOf(IncomingContentResult.DuplicateDocument(document))))
    }

    @Test
    fun unreadableAndEmptyBatchesHaveHonestOutcomes() {
        assertEquals("Could not import: 2", importResultSummary(emptyList(), unreadableFiles = 2))
        assertEquals("No files imported", importResultSummary(emptyList()))
    }
}
