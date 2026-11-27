package com.folio.reader.importer

import com.folio.reader.database.DocumentCategoryRepository
import com.folio.reader.database.DocumentRepository
import com.folio.reader.model.Document
import com.folio.reader.platform.FolioPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import java.io.File
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DocumentImporter(
    private val platform: FolioPlatform,
    private val repository: DocumentRepository,
    private val categoryRepository: DocumentCategoryRepository,
    private val thumbnailRenderer: suspend (
        path: String,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) -> ByteArray?
) {
    private val hashLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun importDocument(
        file: File,
        detected: DetectedContent,
        originalFilename: String = file.name,
        /**
         * SHA-256 of [file]'s exact contents when the caller already has it. Enables the
         * duplicate lookup below to run before a single byte is copied, which is what makes
         * re-opening an already-imported document cheap. Null keeps today's staging-then-check
         * order, including hashing during the staging copy.
         */
        sourceSha256: String? = null
    ): Document = withContext(Dispatchers.IO) {
        val format = detected.format
        if (format.documentFormat == null) throw UnsupportedContent("EPUB must use BookImporter")
        val observedSize = file.length()
        if (observedSize > MAX_SOURCE_BYTES) throw ContentTooLarge("Input exceeds 512 MiB")
        if (format in setOf(IncomingFormat.DOCX, IncomingFormat.ODT) && observedSize > MAX_OFFICE_BYTES) {
            throw ContentTooLarge("Office document exceeds 100 MiB")
        }
        // The re-check inside the hash lock further down is what actually serialises concurrent
        // imports of one content hash, so this earlier lookup is a shortcut, not a replacement.
        if (sourceSha256 != null) {
            repository.getDocumentByHash(sourceSha256)?.let { throw DuplicateDocument(it) }
        }
        val fallbackTitle = originalFilename.substringBeforeLast('.').ifBlank { "Untitled" }
        val importToken = UUID.randomUUID().toString()
        var documentId: String? = null
        var databaseWritten = false
        try {
            val maxBytes = if (format in setOf(IncomingFormat.DOCX, IncomingFormat.ODT)) MAX_OFFICE_BYTES else MAX_SOURCE_BYTES
            val staged = try {
                platform.fileSystem.stageDocumentCopy(file, importToken, format.canonicalExtension, maxBytes)
            } catch (_: com.folio.reader.platform.StagedCopyTooLargeException) {
                throw ContentTooLarge("Input exceeds its size limit")
            }
            val lock = hashLocks.computeIfAbsent(staged.sha256) { Mutex() }
            lock.withLock {
                try {
                    val duplicate = repository.getDocumentByHash(staged.sha256)
                    if (duplicate != null) throw DuplicateDocument(duplicate)
                    documentId = UUID.nameUUIDFromBytes("folio_document_${staged.sha256}".toByteArray()).toString()
                    val processed = process(File(staged.path), format, fallbackTitle, file.parentFile)
                    writeGenerated(File(staged.path).parentFile, processed)
                    val localPath = platform.fileSystem.commitStagedDocument(importToken, documentId!!, format.canonicalExtension)
                    val thumbnailPath = generateThumbnail(documentId!!,
                        if (format == IncomingFormat.PDF) localPath
                        else platform.fileSystem.getDocumentGeneratedIndexPath(documentId!!))
                    val now = Clock.System.now()
                    val document = Document(
                        id = documentId!!,
                        title = processed.title,
                        originalFilename = originalFilename,
                        format = format.documentFormat,
                        mimeType = format.mimeType,
                        contentHash = staged.sha256,
                        byteSize = staged.byteSize,
                        localPath = localPath,
                        thumbnailPath = thumbnailPath,
                        author = processed.author,
                        description = processed.description,
                        pageCount = processed.pageCount,
                        sectionCount = processed.sectionCount,
                        importedAt = now,
                        updatedAt = now
                    )
                    repository.upsertDocument(document)
                    databaseWritten = true
                    categoryRepository.ensureMembership(document.id)
                    document
                } finally {
                    hashLocks.remove(staged.sha256, lock)
                }
            }
        } catch (e: Throwable) {
            val failedDocumentId = documentId
            if (databaseWritten && failedDocumentId != null) runCatching { repository.deleteDocument(failedDocumentId) }
            if (failedDocumentId != null) runCatching { platform.fileSystem.deleteDocumentFiles(failedDocumentId) }
            runCatching { platform.fileSystem.deleteDocumentFiles(importToken) }
            throw e
        }
    }

    /** Restore the original bytes, never substitute a different document under saved locators. */
    suspend fun restoreDocument(documentId: String, source: File): Boolean = withContext(Dispatchers.IO) {
        val document = repository.getDocument(documentId) ?: return@withContext false
        val format = IncomingFormat.entries.firstOrNull { it.documentFormat == document.format } ?: return@withContext false
        val limit = if (format == IncomingFormat.DOCX || format == IncomingFormat.ODT) MAX_OFFICE_BYTES else MAX_SOURCE_BYTES
        val token = UUID.randomUUID().toString()
        val fs = platform.fileSystem
        try {
            val staged = fs.stageDocumentCopy(source, token, format.canonicalExtension, limit)
            if (staged.sha256 != document.contentHash) return@withContext false
            val stagedFile = File(staged.path)
            val original = File(fs.getDocumentOriginalPath(documentId, format.canonicalExtension))
            val index = if (format == IncomingFormat.PDF) null else File(fs.getDocumentGeneratedIndexPath(documentId))
            fun installMissing(from: File, to: File) {
                if (to.isFile) return
                to.parentFile?.mkdirs()
                if (!from.renameTo(to) && !to.isFile) throw java.io.IOException("Could not restore the original file")
            }
            if (index != null && !index.isFile) {
                val stageDir = stagedFile.parentFile
                writeGenerated(stageDir, process(stagedFile, format, document.title, null))
                val generated = File(stageDir, "generated")
                File(generated, "assets").listFiles().orEmpty().forEach { asset ->
                    installMissing(asset, File(index.parentFile, "assets/${asset.name}"))
                }
                installMissing(File(generated, "index.html"), index)
            }
            installMissing(stagedFile, original)
            // Reload under the existing ID: classifications, progress, and bookmarks stay put.
            val thumbnail = document.thumbnailPath?.takeIf { File(it).isFile }
                ?: generateThumbnail(documentId, index?.absolutePath ?: original.absolutePath)
            repository.upsertDocument((repository.getDocument(documentId) ?: return@withContext false)
                .copy(localPath = original.absolutePath, thumbnailPath = thumbnail))
            true
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) { fs.deleteDocumentFiles(token) }
        }
    }

    private fun writeGenerated(root: File, processed: ProcessedDocument) {
        processed.generatedHtml?.toByteArray(Charsets.UTF_8)?.let { bytes ->
            if (bytes.size > MAX_GENERATED_HTML_BYTES) throw ContentTooLarge("Generated HTML exceeds 50 MiB")
            File(root, "generated/index.html").apply { parentFile.mkdirs(); writeBytes(bytes) }
        }
        if (processed.assets.isNotEmpty()) {
            val assetsDir = File(root, "generated/assets").apply { mkdirs() }
            processed.assets.forEach { (name, bytes) -> File(assetsDir, name).writeBytes(bytes) }
        }
    }

    /** First-page PDFs or a paper preview of the converted text; shared by import and repair. */
    suspend fun generateThumbnail(documentId: String, sourcePath: String,
        fileName: String = "first-page.png"): String? = withContext(Dispatchers.IO) {
        try {
            val bytes = thumbnailRenderer(sourcePath, 360, 480) ?: return@withContext null
            if (bytes.isEmpty()) return@withContext null
            platform.fileSystem.getDocumentThumbnailsDir(documentId).resolve(fileName)
                .apply { parentFile.mkdirs(); writeBytes(bytes) }.absolutePath
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { null }
    }

    private fun process(file: File, format: IncomingFormat, title: String, sourceDir: File?): ProcessedDocument = when (format) {
        IncomingFormat.PDF -> PdfProcessor.process(file, title)
        IncomingFormat.TXT -> TextProcessor.process(file.readBytes(), title)
        IncomingFormat.HTML -> {
            val html = decodeUtf8(file.readBytes())
            val parsedTitle = org.jsoup.Jsoup.parse(html).title().takeIf(String::isNotBlank) ?: title
            val sanitized = SafeHtml.sanitize(html, parsedTitle, sourceDir)
            if (sanitized.html.toByteArray().size > MAX_GENERATED_HTML_BYTES) throw ContentTooLarge("Generated HTML exceeds 50 MiB")
            ProcessedDocument(parsedTitle, sectionCount = 1, generatedHtml = sanitized.html, assets = sanitized.assets)
        }
        IncomingFormat.DOCX, IncomingFormat.ODT -> OfficeProcessor.process(file, format, title)
        IncomingFormat.EPUB -> throw UnsupportedContent("EPUB must use BookImporter")
    }

    private fun decodeUtf8(bytes: ByteArray): String = try {
        StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } catch (_: Exception) {
        throw CorruptContent("HTML is not valid UTF-8")
    }
}

data class DocumentDeletionResult(val metadataDeleted: Boolean, val filesDeleted: Boolean, val cleanupError: Throwable? = null)

class DocumentDeletionService(
    private val repository: DocumentRepository,
    private val platform: FolioPlatform
) {
    suspend fun delete(documentId: String): DocumentDeletionResult {
        repository.deleteDocument(documentId)
        return try {
            DocumentDeletionResult(true, platform.fileSystem.deleteDocumentFiles(documentId))
        } catch (e: Throwable) {
            DocumentDeletionResult(true, false, e)
        }
    }
}
