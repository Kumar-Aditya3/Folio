package com.folio.reader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.*
import com.folio.reader.experience.ExperienceDialog
import com.folio.reader.ml.EchoHit
import com.folio.reader.model.Highlight
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.components.*
import com.folio.reader.ui.manga.MangaReaderMode
import com.folio.reader.ui.manga.MangaReadingInspector
import com.folio.reader.ui.reader.*
import com.folio.reader.ui.theme.*
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ReaderToolRedesignTest {
    private var frame = 0L

    @Test fun phoneHandleDismissesDownwardWithoutStealingBodyOrSideDrags() = onUi {
        var active by mutableStateOf<ReaderTool?>(ReaderTool.Contents)
        val scene = workspaceScene(393, 852, { active }, { active = null })
        try {
            render(scene)
            val pane = pane(scene)
            drag(scene, Offset(pane.center.x, pane.top + 150), Offset(pane.center.x, pane.top + 450))
            assertNotNull(active, "A body scroll dismissed the workspace")
            val handle = Offset(pane.center.x, pane.top + 12)
            drag(scene, handle, handle + Offset(180f, 0f))
            assertNotNull(active, "A phone handle dismissed horizontally")
            drag(scene, handle, handle + Offset(0f, 60f))
            assertNotNull(active)
            assertEquals(pane.top, pane(scene).top, .5f, "Reduced motion did not settle a cancelled drag immediately")
            drag(scene, handle, handle + Offset(0f, pane.height * .55f))
            assertNull(active)
        } finally { scene.close() }
    }

    @Test fun dockHandleDismissesTowardsItsOwnEndEdgeInBothDirections() = onUi {
        for (rtl in listOf(false, true)) {
            var active by mutableStateOf<ReaderTool?>(ReaderTool.Contents)
            val scene = workspaceScene(1200, 852, { active }, { active = null }, rtl)
            try {
                render(scene)
                val pane = pane(scene)
                val handle = Offset(pane.center.x, pane.top + 12)
                drag(scene, handle, handle + Offset(0f, 260f))
                assertNotNull(active)
                drag(scene, handle, handle + Offset(pane.width * .48f * if (rtl) -1f else 1f, 0f))
                assertNull(active, "Dock ignored its end edge: rtl=$rtl")
            } finally { scene.close() }
        }
    }

    @Test fun userDismissOnlyPopsTheTopLayerAndBusyEditorsStayOpen() {
        val controller = FolioOverlayController()
        val events = mutableListOf<String>()
        val editor = controller.showDialog(maxWidth = 620.dp, dismissEnabled = false, onDismiss = { events += "editor" }) {}
        val menu = controller.showMenu(Rect.Zero, onDismiss = { events += "menu" }) {}
        controller.requestDismiss(editor)
        assertEquals(2, controller.entries.size)
        controller.requestDismiss(menu)
        assertEquals(listOf("menu"), events)
        controller.requestDismiss(editor)
        assertTrue(controller.isOpen)
        controller.updateDismissEnabled(editor, true)
        controller.requestDismiss(editor)
        assertEquals(listOf("menu", "editor"), events)
        assertFalse(controller.isOpen)
    }

    @Test fun ownerSaveDoesNotInvokeRetainOrRemoveAReplacementDialog() {
        val controller = FolioOverlayController()
        var retains = 0
        val source = controller.showDialog(onDismiss = { retains++ }) {}
        val export = controller.showDialog(maxWidth = 620.dp, onDismiss = {}) {}
        controller.retireDialog(source)
        assertEquals(0, retains, "Owner completion was mistaken for retaining a draft")
        assertEquals(listOf(export), controller.entries.map { it.token })
        assertEquals(620.dp, controller.entries.single().maxWidth)
    }

    @Test fun exportUsesTheSharedHostWithoutShrinkingToACommandSheet() = onUi {
        val controller = FolioOverlayController()
        val scene = hostedScene(controller, 900, 800) {
            ExperienceDialog("Export quote", {}, wide = true) { Text("Export editor") }
        }
        try {
            render(scene)
            assertEquals(620.dp, controller.entries.single().maxWidth)
            assertTrue(controller.entries.single().readerMaterial)
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Close Export quote") == true })
        } finally { scene.close() }
    }

    @Test fun selectionKeepsNoteAndCopyPrimaryWhileExportIsSecondary() = onUi {
        val controller = FolioOverlayController()
        val scene = hostedScene(controller) {
            ReaderSelectionBar("A passage", {}, {}, {}, {}, {}, {})
        }
        try {
            render(scene)
            for (label in listOf("Keep passage", "Note", "Copy")) assertTrue(hasText(scene, label))
            assertFalse(hasText(scene, "Export"))
            click(scene, "More selection actions")
            assertTrue(hasText(scene, "Export"))
            assertTrue(hasText(scene, "Find echoes"))
            assertTrue(hasText(scene, "Listen from here"))
        } finally { scene.close() }
    }

    @Test fun noteDraftSurvivesToolSwitchesUntilExplicitDiscard() = onUi {
        val controller = FolioOverlayController()
        var active by mutableStateOf<ReaderTool?>(ReaderTool.Saved)
        var saves = 0
        val highlight = Highlight("h", "book", "chapter", 0, "/1:0", "/1:5", "Source passage", deviceId = "test")
        val scene = hostedScene(controller) {
            ReaderWorkspace(active, listOf(ReaderTool.Contents, ReaderTool.Saved), "Chapter", { active = it }, { active = null }) { tool ->
                if (tool == ReaderTool.Saved) AnnotationsSidebar(emptyList(), listOf(highlight), emptyList(), {}, {}, {}, {},
                    onSetHighlightNote = { _, _ -> saves++ })
                else Text("Contents body")
            }
        }
        try {
            render(scene)
            click(scene, "Add note")
            val edit = nodes(scene).first { it.config.contains(SemanticsActions.SetText) }
            assertNotNull(edit.config.getOrNull(SemanticsActions.SetText)?.action).invoke(AnnotatedString("My unfinished thought"))
            render(scene)
            click(scene, "Keep draft")
            click(scene, "Contents")
            click(scene, "Saved")
            click(scene, "Resume draft")
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "My unfinished thought" })
            click(scene, "Discard draft")
            assertFalse(hasText(scene, "Resume draft"))
            assertEquals(0, saves)
        } finally { scene.close() }
    }

    @Test fun echoInspectionDoesNotNavigateUntilReadInBook() = onUi {
        val controller = FolioOverlayController()
        val opens = mutableListOf<String>()
        val hit = EchoHit("other", "Another book", null, "chapter", 2, 30, .4f, "A related excerpt", .6f, "chunk")
        val scene = hostedScene(controller) {
            EchoesPanel(EchoesState.Results(listOf(hit), "Pinned source"), {}, { id, _, _ -> opens += id })
        }
        try {
            render(scene)
            click(scene, "Inspect passage")
            assertTrue(opens.isEmpty())
            assertTrue(hasText(scene, "Read in book"))
            click(scene, "Back to echoes")
            assertTrue(hasText(scene, "Pinned source"))
            click(scene, "Inspect passage")
            click(scene, "Read in book")
            assertEquals(listOf("other"), opens)
        } finally { scene.close() }
    }

    @Test fun typographyIsDailyAndMangaFitHasAnExplicitAction() = onUi {
        val settingsScene = hostedScene(FolioOverlayController(), 393, 1600) { ReaderSettingsPanel(ReaderSettings(), {}, {}, {}) }
        try {
            render(settingsScene)
            assertTrue(hasText(settingsScene, "Text size"))
            assertTrue(hasText(settingsScene, "Line spacing"))
            assertFalse(hasText(settingsScene, "Weight"))
            click(settingsScene, "Advanced typography")
            assertTrue(hasText(settingsScene, "Weight"))
        } finally { settingsScene.close() }
        var resets = 0
        val mangaScene = hostedScene(FolioOverlayController()) { MangaReadingInspector(MangaReaderMode.WEBTOON, {}, 2f, { resets++ }) }
        try {
            render(mangaScene)
            click(mangaScene, "Fit to width")
            assertEquals(1, resets)
        } finally { mangaScene.close() }
    }

    private fun workspaceScene(width: Int, height: Int, active: () -> ReaderTool?, dismiss: () -> Unit, rtl: Boolean = false) =
        ImageComposeScene(width, height) {
            FolioTheme.AppTheme(AppPalette.TEAL, motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    ReaderWorkspace(active(), listOf(ReaderTool.Contents), "Chapter", {}, dismiss) { Text("Body text") }
                }
            }
        }

    private fun hostedScene(controller: FolioOverlayController, width: Int = 393, height: Int = 852,
        content: @Composable () -> Unit) = ImageComposeScene(width, height) {
        FolioTheme.AppTheme(AppPalette.TEAL, motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
            CompositionLocalProvider(LocalFolioOverlay provides controller) {
                Box(Modifier.fillMaxSize()) { content(); FolioOverlayHost() }
            }
        }
    }

    private fun nodes(scene: ImageComposeScene) = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
    private fun pane(scene: ImageComposeScene): Rect = nodes(scene).first { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Contents reader tool" }.boundsInRoot
    private fun hasText(scene: ImageComposeScene, label: String) = nodes(scene).any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
    private fun click(scene: ImageComposeScene, label: String) {
        val node = nodes(scene).first {
            it.config.contains(SemanticsActions.OnClick) && (it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true ||
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
        }
        assertNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
        render(scene)
    }
    private fun drag(scene: ImageComposeScene, from: Offset, to: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, from); render(scene, 1)
        scene.sendPointerEvent(PointerEventType.Move, from + (to - from) * .25f); render(scene, 1)
        scene.sendPointerEvent(PointerEventType.Move, to); render(scene, 1)
        scene.sendPointerEvent(PointerEventType.Release, to); render(scene, 2)
    }
    private fun render(scene: ImageComposeScene, count: Int = 10) {
        repeat(count) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_666_667L).close() }
    }
    private fun onUi(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
}
