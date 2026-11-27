package com.folio.reader.importer

import com.folio.reader.model.Book
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentFormat

const val MAX_SOURCE_BYTES: Long = 512L * 1024 * 1024
const val MAX_OFFICE_BYTES: Long = 100L * 1024 * 1024
const val MAX_GENERATED_HTML_BYTES: Long = 50L * 1024 * 1024
const val MAX_ARCHIVE_BYTES: Long = 512L * 1024 * 1024
const val MAX_ARCHIVE_ENTRY_BYTES: Long = 128L * 1024 * 1024
const val MAX_ARCHIVE_ENTRIES = 10_000
const val MAX_COMPRESSION_RATIO = 100L
const val MAX_PDF_PAGES = 20_000

enum class IncomingFormat(val canonicalExtension: String, val mimeType: String, val documentFormat: DocumentFormat?) {
    EPUB("epub", "application/epub+zip", null),
    PDF("pdf", "application/pdf", DocumentFormat.PDF),
    TXT("txt", "text/plain", DocumentFormat.TXT),
    HTML("html", "text/html", DocumentFormat.HTML),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", DocumentFormat.DOCX),
    ODT("odt", "application/vnd.oasis.opendocument.text", DocumentFormat.ODT)
}

data class DetectedContent(val format: IncomingFormat, val contentEvidence: Boolean)

sealed class IncomingContentResult {
    data class ImportedBook(val book: Book) : IncomingContentResult()
    data class ImportedDocument(val document: Document) : IncomingContentResult()
    data class DuplicateBook(val book: Book) : IncomingContentResult()
    data class DuplicateDocument(val document: Document) : IncomingContentResult()
    data class Unsupported(val reason: String) : IncomingContentResult()
    data class Unsafe(val reason: String) : IncomingContentResult()
    data class Corrupt(val reason: String) : IncomingContentResult()
    data class Encrypted(val reason: String) : IncomingContentResult()
    data class TooLarge(val reason: String) : IncomingContentResult()
    data class IoError(val reason: String, val cause: Throwable? = null) : IncomingContentResult()
}

/** True when the item was already in the library, without changing the existing item. */
val IncomingContentResult.isAlreadyInLibrary: Boolean
    get() = this is IncomingContentResult.DuplicateBook ||
        this is IncomingContentResult.DuplicateDocument

/** True when the item was freshly imported (not a duplicate, not an error). */
val IncomingContentResult.isNewImport: Boolean
    get() = this is IncomingContentResult.ImportedBook ||
        this is IncomingContentResult.ImportedDocument

/** The selected file's name can differ from its library title or from the existing copy's name. */
data class IncomingFileResult(val filename: String, val result: IncomingContentResult) {
    val libraryTitle: String? get() = when (result) {
        is IncomingContentResult.ImportedBook -> result.book.title
        is IncomingContentResult.DuplicateBook -> result.book.title
        is IncomingContentResult.ImportedDocument -> result.document.title
        is IncomingContentResult.DuplicateDocument -> result.document.title
        else -> null
    }

    val failureReason: String? get() = when (result) {
        is IncomingContentResult.Unsupported -> result.reason
        is IncomingContentResult.Unsafe -> result.reason
        is IncomingContentResult.Corrupt -> result.reason
        is IncomingContentResult.Encrypted -> result.reason
        is IncomingContentResult.TooLarge -> result.reason
        is IncomingContentResult.IoError -> result.reason
        else -> null
    }
}

/** Includes files that could not be copied into the import batch. */
fun importResultSummary(results: List<IncomingContentResult>, unreadableFiles: Int = 0): String {
    val books = results.count { it is IncomingContentResult.ImportedBook }
    val documents = results.count { it is IncomingContentResult.ImportedDocument }
    val duplicates = results.count { it.isAlreadyInLibrary }
    val failures = results.size - books - documents - duplicates + unreadableFiles.coerceAtLeast(0)
    return buildList {
        if (books > 0) add("Books: $books added")
        if (documents > 0) add("Documents: $documents added")
        if (duplicates > 0) add("Already in library: $duplicates")
        if (failures > 0) add("Could not import: $failures")
    }.joinToString(". ").ifEmpty { "No files imported" }
}

typealias ImportResult = IncomingContentResult

internal open class ImportFailure(message: String) : Exception(message)
internal class UnsupportedContent(message: String) : ImportFailure(message)
internal class UnsafeContent(message: String) : ImportFailure(message)
internal class CorruptContent(message: String) : ImportFailure(message)
internal class EncryptedContent(message: String) : ImportFailure(message)
internal class ContentTooLarge(message: String) : ImportFailure(message)
internal class DuplicateDocument(val document: Document) : ImportFailure("Document is already imported")

data class ProcessedDocument(
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val pageCount: Int? = null,
    val sectionCount: Int? = null,
    val generatedHtml: String? = null,
    val assets: Map<String, ByteArray> = emptyMap()
)
