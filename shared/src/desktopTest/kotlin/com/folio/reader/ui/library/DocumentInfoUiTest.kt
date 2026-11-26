@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.folio.reader.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentFormat
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.components.FolioOverlayController
import com.folio.reader.ui.components.FolioOverlayHost
import com.folio.reader.ui.components.LocalFolioOverlay
import com.folio.reader.ui.theme.AppPalette
import com.folio.reader.ui.theme.FolioTheme
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.*

class DocumentInfoUiTest {
    private val document = Document(
        id = "reference", title = "Research notes", originalFilename = "research-notes.pdf",
        format = DocumentFormat.PDF, mimeType = "application/pdf", contentHash = "hash",
        byteSize = 2048, pageCount = 12, localPath = "/documents/research-notes.pdf",
    )

    @Test fun informationDoesNotOpenTheDocumentUntilRequested() = SwingUtilities.invokeAndWait {
        var expanded by mutableStateOf(true)
        var opens = 0
        val scene = scene { DocumentInfoSheet(DocumentLibraryItem(document, false), expanded,
            { expanded = false }, { opens++ }, {}, {}) }
        try {
            render(scene)
            assertEquals(0, opens)
            assertTrue(nodes(scene).any { hasText(it, document.originalFilename) })
            capture(scene, "available-320-large")
            val open = nodes(scene).first { hasText(it, "Open document") && it.config.contains(SemanticsActions.OnClick) }
            assertNotNull(open.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            render(scene)
            assertEquals(1, opens)
            assertFalse(expanded)
        } finally { scene.close() }
    }

    @Test fun aMissingFileCannotBeOpenedOrShared() = SwingUtilities.invokeAndWait {
        val scene = scene { DocumentInfoSheet(DocumentLibraryItem(document, true), true,
            {}, { error("Missing document opened") }, {}, { error("Missing document shared") }) }
        try {
            render(scene)
            for (label in listOf("Open document", "Share file")) {
                assertTrue(nodes(scene).first { hasText(it, label) && it.config.contains(SemanticsActions.OnClick) }
                    .config.contains(SemanticsProperties.Disabled), "$label must be disabled")
            }
            capture(scene, "missing-320-large")
        } finally { scene.close() }
    }

    private fun scene(content: @Composable () -> Unit): ImageComposeScene {
        val controller = FolioOverlayController()
        return ImageComposeScene(320, 852, density = Density(1f, 1.45f)) {
            FolioTheme.AppTheme(AppPalette.TEAL,
                motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                CompositionLocalProvider(LocalFolioOverlay provides controller) {
                    Box(Modifier.fillMaxSize()) { content(); FolioOverlayHost() }
                }
            }
        }
    }
    private var frame = 0L
    private fun render(scene: ImageComposeScene) = repeat(12) {
        Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_666_667L).close()
    }
    private fun nodes(scene: ImageComposeScene) = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
    private fun hasText(node: SemanticsNode, label: String) = node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    private fun capture(scene: ImageComposeScene, name: String) {
        val directory = File("build/visual-review/document-info").apply { mkdirs() }
        scene.render(frame++ * 16_666_667L).use { image ->
            image.encodeToData()?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
