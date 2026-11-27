package com.folio.reader.ui.document

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentFormat
import com.folio.reader.model.DocumentLocator
import com.folio.reader.settings.DocumentSettings
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.ui.reader.ReaderTool
import com.folio.reader.ui.theme.FolioTheme
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DocumentWorkspaceInteractionTest {
    @Test fun cancelAndReadHereHaveDifferentEffects() {
        var failure: Throwable? = null
        SwingUtilities.invokeAndWait {
            try {
                val origin = DocumentNavigationPoint(DocumentLocator.FixedPage(pageIndex = 0), 0.0)
                val preview = DocumentNavigationPreview(origin,
                    DocumentNavigationPoint(DocumentLocator.FixedPage(pageIndex = 2), .5), "Page 3")
                var state by mutableStateOf(DocumentReaderState(
                    document = Document("doc", "Document", "doc.pdf", DocumentFormat.PDF, "application/pdf", "hash", 10),
                    loadState = DocumentReaderLoadState.Ready(DocumentReaderContent.Pdf("not-decoded")),
                    pageCount = 5, preview = preview))
                var cancels = 0
                var reads = 0
                var workspaceDismisses = 0
                val scene = ImageComposeScene(393, 852) {
                    FolioTheme.MaterialTheme(darkTheme = true) {
                        DocumentReaderWorkspace(ReaderTool.Pages, state, {}, { workspaceDismisses++ }, {}, {},
                            onCancelPreview = { cancels++; state = state.copy(preview = null) },
                            onReadHere = { reads++ }, onRemoveBookmark = {}, settings = DocumentSettings(),
                            onSettingsChange = {}, onOpenFullSettings = {}, globalSettings = ReaderSettings(),
                            onMode = {}, onRotate = {}, onResetZoom = {})
                    }
                }
                try {
                    fun render() { repeat(8) { Snapshot.sendApplyNotifications(); scene.render(it * 100_000_000L).close() } }
                    fun click(label: String) {
                        val node = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }.first {
                            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true &&
                                it.config.contains(SemanticsActions.OnClick)
                        }
                        assertNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
                    }
                    render()
                    click("Cancel")
                    assertEquals(1, cancels)
                    assertEquals(0, reads)
                    assertNull(state.preview)
                    state = state.copy(preview = preview)
                    render()
                    click("Read here")
                    assertEquals(1, reads)
                    assertEquals(1, cancels)
                    state = state.copy(preview = preview)
                    render()
                    scene.sendPointerEvent(PointerEventType.Press, Offset(4f, 4f))
                    scene.sendPointerEvent(PointerEventType.Release, Offset(4f, 4f))
                    render()
                    assertEquals(2, cancels, "Outside dismissal must first cancel the preview")
                    assertEquals(0, workspaceDismisses, "Outside tap unwound two levels")
                    assertEquals(1, reads, "Outside dismissal committed a preview")
                } finally { scene.close() }
            } catch (error: Throwable) { failure = error }
        }
        failure?.let { throw it }
    }

    @Test fun documentToolsExposeOnlyTheirImplementedCapabilities() = SwingUtilities.invokeAndWait {
        for (pdf in listOf(false, true)) {
            val state = DocumentReaderState(document = Document("doc", "Document", if (pdf) "doc.pdf" else "doc.docx",
                if (pdf) DocumentFormat.PDF else DocumentFormat.DOCX, if (pdf) "application/pdf" else "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "hash", 10))
            val scene = ImageComposeScene(393, 852) {
                FolioTheme.MaterialTheme(darkTheme = true) {
                    DocumentReaderWorkspace(ReaderTool.Settings, state, {}, {}, {}, {},
                        onCancelPreview = {}, onReadHere = {}, onRemoveBookmark = {},
                        settings = DocumentSettings(), onSettingsChange = {}, onOpenFullSettings = {},
                        globalSettings = ReaderSettings(), onMode = {}, onRotate = {}, onResetZoom = {})
                }
            }
            try {
                repeat(10) { Snapshot.sendApplyNotifications(); scene.render(it * 100_000_000L).close() }
                val labels = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                    .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                assertEquals(!pdf, "Text size" in labels)
                assertEquals(pdf, "Reset zoom" in labels)
                assertFalse("Highlight" in labels, "Document settings offered a disconnected annotation control")
                assertTrue(labels.any { it.contains("not available") })
            } finally { scene.close() }
        }
    }

    @Test fun pdfPreviewShowsImageOnlyWhenAThumbnailExists() = SwingUtilities.invokeAndWait {
        val origin = DocumentNavigationPoint(DocumentLocator.FixedPage(pageIndex = 2), .5)
        val thumbnail = ImageBitmap(12, 16)
        val target = DocumentNavigationPoint(DocumentLocator.FixedPage(pageIndex = 0), 0.0)
        var state by mutableStateOf(DocumentReaderState(
            document = Document("doc", "Document", "doc.pdf", DocumentFormat.PDF, "application/pdf", "hash", 10),
            loadState = DocumentReaderLoadState.Ready(DocumentReaderContent.Pdf("not-decoded")),
            currentPage = 2, pageCount = 5))
        var selected: Float? = null
        val scene = ImageComposeScene(393, 852) {
            FolioTheme.MaterialTheme(darkTheme = true) {
                DocumentReaderWorkspace(ReaderTool.Pages, state, {}, {}, { selected = it }, {},
                    onCancelPreview = {}, onReadHere = {}, onRemoveBookmark = {}, settings = DocumentSettings(),
                    onSettingsChange = {}, onOpenFullSettings = {}, globalSettings = ReaderSettings(),
                    onMode = {}, onRotate = {}, onResetZoom = {},
                    fixedPageThumbnail = { index -> thumbnail.takeIf { index == 0 } })
            }
        }
        var frame = 0L
        fun render() = repeat(10) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
        fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        try {
            render()
            val direct = nodes().first { node -> node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Read page" } }
            assertNotNull(direct.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            assertNotNull(selected)
            state = state.copy(preview = DocumentNavigationPreview(origin, target, "Page 1", thumbnail = thumbnail))
            render()
            assertTrue(nodes().any { "Page 1 thumbnail" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            assertTrue(nodes().any { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Read here" } })
        } finally { scene.close() }
    }
}
