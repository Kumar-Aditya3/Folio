package com.folio.reader

import android.content.ClipData
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.nav.FolioRoutes
import com.folio.reader.ui.library.LibraryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class ContentImportFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun cancellingSystemPickerLeavesWelcomeAndBrowseOpensManga() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("folio_setup", 0)
        val prior = prefs.all
        val settings = (context.applicationContext as FolioApplication).graph.settingsRepository
        val priorLibraryMode = FolioTestBase.db { settings.getRaw("library.mode") }
        prefs.edit().putBoolean("started", true).remove("completed").putInt("step", 0).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitText("Welcome to Folio")
                compose.onNodeWithText("Add a book or document").performClick()
                val device = FolioTestBase.device
                device.waitForIdle()
                device.pressBack()
                awaitText("Welcome to Folio")
                compose.onNodeWithText("Import results").assertDoesNotExist()
                assertFalse(prefs.getBoolean("completed", false))

                compose.onNodeWithText("Browse comics").performClick()
                compose.waitUntil(timeoutMillis = 15_000) {
                    var browse = false
                    scenario.onActivity { activity ->
                        browse = activity.navModel.navController?.currentDestination?.route == FolioRoutes.MANGA_BROWSE
                    }
                    browse
                }
                scenario.onActivity {
                    assertEquals(LibraryMode.MANGA, it.navModel.libraryMode)
                    it.navModel.navController?.popBackStack()
                    assertEquals(FolioRoutes.LIBRARY, it.navModel.navController?.currentDestination?.route)
                }
            }
        } finally {
            val edit = prefs.edit()
            listOf("started", "completed", "introduced").forEach { key ->
                (prior[key] as? Boolean)?.let { edit.putBoolean(key, it) } ?: edit.remove(key)
            }
            (prior["step"] as? Int)?.let { edit.putInt("step", it) } ?: edit.remove("step")
            edit.commit()
            FolioTestBase.db { settings.setRaw("library.mode", priorLibraryMode.orEmpty()) }
        }
    }

    @Test fun mixedReceiptSurvivesRecreationAndDoneDoesNotOpenTheDocument() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val graph = (context.applicationContext as FolioApplication).graph
        val prefs = context.getSharedPreferences("folio_setup", 0)
        val priorCompletion = prefs.getBoolean("completed", false).takeIf { prefs.contains("completed") }
        val folder = File(context.cacheDir, "import-receipt-${UUID.randomUUID()}").apply { mkdirs() }
        val note = File(folder, "selected note.txt").apply { writeText("Import receipt: ${folder.name}") }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", note)
        val missing = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(folder, "missing.txt"))
        val hash = FolioTestBase.db { graph.platform.hasher.sha256File(note.absolutePath) }
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).setClass(context, MainActivity::class.java)
            .setType("text/plain").putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri, missing))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
                clipData = ClipData.newRawUri("Selected files", uri).apply { addItem(ClipData.Item(missing)) }
            }
        prefs.edit().putBoolean("completed", true).commit()
        try {
            ActivityScenario.launch<MainActivity>(send).use { scenario ->
                try {
                    awaitText("Import results")
                    compose.onNodeWithText("Added").assertIsDisplayed()
                    compose.onNodeWithText("Could not add").assertIsDisplayed()
                    compose.onNodeWithText("missing.txt").assertExists()
                    compose.onNodeWithText("The selected file could not be found or opened.").assertExists()
                    compose.onNodeWithContentDescription("Open missing.txt").assertDoesNotExist()
                    scenario.recreate()
                    awaitText("Import results")
                    compose.onNodeWithText("Done").performClick()
                    compose.onNodeWithText("Import results").assertDoesNotExist()
                    scenario.onActivity { assertEquals(FolioRoutes.HOME, it.navModel.navController?.currentDestination?.route) }
                    val added = FolioTestBase.db { checkNotNull(graph.documentRepository.getDocumentByHash(hash)) }
                    assertNull(added.lastOpenedAt)

                    scenario.onActivity {
                        it.startActivity(Intent(Intent.ACTION_VIEW).setClass(context, MainActivity::class.java)
                            .setDataAndType(uri, "text/plain").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                    awaitText("Already in library")
                    compose.onNodeWithText("Added").assertDoesNotExist()
                    assertNull(FolioTestBase.db { graph.documentRepository.getDocument(added.id)?.lastOpenedAt })
                    compose.onNodeWithContentDescription("Open ${note.name}").performClick()
                    FolioTestBase.poll { graph.documentRepository.getDocument(added.id)?.lastOpenedAt }
                    scenario.onActivity {
                        assertEquals(FolioRoutes.DOCUMENT_READER, it.navModel.navController?.currentDestination?.route)
                        it.navModel.navController?.popBackStack()
                    }
                } finally {
                    FolioTestBase.db {
                        graph.documentRepository.getDocumentByHash(hash)?.let { graph.documentDeletionService.delete(it.id) }
                    }
                }
            }
        } finally {
            folder.deleteRecursively()
            val edit = prefs.edit()
            priorCompletion?.let { edit.putBoolean("completed", it) } ?: edit.remove("completed")
            edit.commit()
        }
    }

    private fun awaitText(text: String) = compose.waitUntil(timeoutMillis = 15_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }
}
