package com.folio.reader

import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.database.Database
import com.folio.reader.database.JdbcDocumentCategoryRepository
import com.folio.reader.database.JdbcDocumentRepository
import com.folio.reader.database.JdbcSettingsRepository
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentFormat
import com.folio.reader.ui.library.DocumentLibraryViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentRecencyTest {
    @Test
    fun reopeningPreservesFullTimestampAndSortsNewestFirst() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "document-recency-${UUID.randomUUID()}").apply { mkdirs() }
        val database = Database(File(root, "library.db").absolutePath)
        var library: DocumentLibraryViewModel? = null
        try {
            val repository = JdbcDocumentRepository(database)
            val categories = JdbcDocumentCategoryRepository(database)
            categories.ensureSeeded()
            // Cross a signed 32-bit boundary: SQLDroid.getObject used to reverse
            // these two documents even though the database stored the correct values.
            val boundary = (400L * (1L shl 32)) + (1L shl 31)
            val older = document("older", Instant.fromEpochMilliseconds(boundary - 1))
            val newer = document("newer", Instant.fromEpochMilliseconds(boundary + 1))
            repository.upsertDocument(older)
            repository.upsertDocument(newer)
            repository.upsertDocument(document("unopened", null))
            listOf("older", "newer", "unopened").forEach { categories.ensureMembership(it) }
            val model = DocumentLibraryViewModel(repository, categories,
                JdbcSettingsRepository(database), fileExists = { true }).also { library = it }

            assertEquals(older.lastOpenedAt, repository.getDocument(older.id)?.lastOpenedAt)
            assertEquals(newer.lastOpenedAt, repository.getDocument(newer.id)?.lastOpenedAt)
            assertNull(repository.getDocument("unopened")?.lastOpenedAt)
            val initial = withTimeout(5_000) { model.state.first { it.items.size == 3 } }
            assertEquals(listOf("newer", "older", "unopened"), initial.items.map { it.document.id })

            val beforeOpen = Clock.System.now()
            repository.markOpened("unopened")
            val reopened = repository.getDocument("unopened")!!
            assertNotNull(reopened.lastOpenedAt)
            assertTrue(reopened.lastOpenedAt!! >= beforeOpen)
            assertTrue(reopened.lastOpenedAt!! <= Clock.System.now())
            val updated = withTimeout(5_000) {
                model.state.first { it.items.firstOrNull()?.document?.id == "unopened" }
            }
            assertEquals(listOf("unopened", "newer", "older"), updated.items.map { it.document.id })
        } finally {
            library?.close()
            database.close()
            root.deleteRecursively()
        }
        Unit
    }

    private fun document(id: String, opened: Instant?) = Document(
        id = id,
        title = id,
        originalFilename = "$id.txt",
        format = DocumentFormat.TXT,
        mimeType = "text/plain",
        contentHash = "hash-$id",
        byteSize = 1,
        lastOpenedAt = opened,
    )
}
