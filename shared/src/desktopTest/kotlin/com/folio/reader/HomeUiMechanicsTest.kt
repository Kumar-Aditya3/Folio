package com.folio.reader

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.home.HomeItemKind
import com.folio.reader.ui.home.HomeScreen
import com.folio.reader.ui.home.HomeUiState
import com.folio.reader.ui.home.ReadingNowItem
import com.folio.reader.ui.theme.AppPalette
import com.folio.reader.ui.theme.FolioDaylight
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.UiFonts
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class HomeUiMechanicsTest {
    @BeforeTest fun fonts() {
        UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf")).toURI()).parentFile)
    }

    @Test fun frontCoverAndResumeOpenTheSameItemWithoutHidingDetailsOrLibrary() = onUi {
        val fixture = Fixture(reduced = true)
        try {
            fixture.render()
            fixture.click(fixture.description("Bring ${fixture.second.title} forward"))
            fixture.render()
            assertTrue(fixture.opened.isEmpty(), "A side cover only changes focus")
            val actions = fixture.nodes().filter {
                "Continue reading ${fixture.second.title}" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() &&
                    it.config.contains(SemanticsActions.OnClick)
            }
            assertEquals(2, actions.size, "Both the front cover and Resume stay reachable")
            val primary = actions.single { it.config.getOrNull(SemanticsProperties.TestTag) == "home-reading-action" }
            assertEquals("20% complete", primary.config.getOrNull(SemanticsProperties.StateDescription))
            assertTrue(primary.boundsInRoot.height >= 48f, "The reading action must keep a full touch target")
            actions.forEach { fixture.click(it) }
            assertEquals(listOf(fixture.second.id, fixture.second.id), fixture.opened)
            fixture.click(fixture.description("Details for ${fixture.second.title}"))
            fixture.click(fixture.textAction("Your library"))
            assertEquals(listOf(fixture.second.id), fixture.details)
            assertEquals(1, fixture.libraryOpens)
            val captions = fixture.nodes(merged = false).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            assertEquals(1, captions.count { it.text == "20% complete" })
            assertFalse(captions.any { it.text == "COMPLETE" })
        } finally { fixture.close() }
    }

    @Test fun selectedCoverSurvivesARankingRefreshAndCaptionHeightDoesNotChange() = onUi {
        val fixture = Fixture(reduced = true, fontScale = 1.4f)
        try {
            fixture.render()
            val caption = fixture.caption().boundsInRoot
            fixture.click(fixture.description("Bring ${fixture.second.title} forward"))
            fixture.render()
            assertEquals(caption, fixture.caption().boundsInRoot, "Short and wrapped captions reserve the same space")
            val newest = (0..2).map { ReadingNowItem(HomeItemKind.BOOK, "new-$it", "Item $it", "", .1f) }
            fixture.state.value = fixture.state.value.copy(readingNow = newest + fixture.first + fixture.second)
            fixture.render()
            val front = fixture.nodes().single { it.config.getOrNull(SemanticsProperties.Selected) == true }
            assertTrue("Continue reading ${fixture.second.title}" in front.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())
            assertEquals(caption, fixture.caption().boundsInRoot)
        } finally { fixture.close() }
    }

    @Test fun captionsAnnounceTheSettledChoiceRatherThanEveryTurnFrame() = onUi {
        val fixture = Fixture(reduced = false)
        try {
            fixture.render()
            val before = fixture.caption().boundsInRoot
            assertEquals(LiveRegionMode.Polite, fixture.caption().config.getOrNull(SemanticsProperties.LiveRegion))
            fixture.click(fixture.description("Next cover"))
            fixture.render(2)
            assertNull(fixture.caption().config.getOrNull(SemanticsProperties.LiveRegion))
            assertEquals(before, fixture.caption().boundsInRoot)
            assertTrue(fixture.nodes(merged = false).any {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == fixture.first.title }
            })
            fixture.render(90)
            assertEquals(LiveRegionMode.Polite, fixture.caption().config.getOrNull(SemanticsProperties.LiveRegion))
            assertEquals(before, fixture.caption().boundsInRoot)
            assertTrue(fixture.nodes(merged = false).any {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == fixture.second.title }
            })
        } finally { fixture.close() }
    }

    @Test fun androidDeskStartsUnreadAndTheLowerShelfResumesWithoutOpeningDetails() = onUi {
        val fixture = Fixture(reduced = true, hasLibraryTab = true)
        try {
            val unread = fixture.first.copy(progress = 0f, hasStarted = false)
            fixture.state.value = fixture.state.value.copy(readingNow = listOf(unread, fixture.second))
            fixture.render()
            val primary = fixture.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "home-reading-action" }
            assertTrue(primary.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                .contains("Start reading ${unread.title}"))
            assertFalse(fixture.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Your library" }
            })
            fixture.click(primary)
            assertEquals(listOf(unread.id), fixture.started)
            val queueCover = fixture.nodes().single {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Continue reading ${fixture.second.title}"
            }
            fixture.click(queueCover)
            assertEquals(listOf(fixture.second.id), fixture.opened)
            assertTrue(fixture.details.isEmpty())
        } finally { fixture.close() }
    }

    @Test fun aDocumentsOnlyDeskRoutesToDocumentsInsteadOfPromotingImport() = onUi {
        val fixture = Fixture(reduced = true, hasLibraryTab = true, hasDocuments = true)
        try {
            fixture.state.value = HomeUiState(loaded = true, readingDesk = true)
            fixture.render()
            fixture.click(fixture.textAction("Open Documents"))
            assertEquals(1, fixture.documentsOpens)
            assertEquals(0, fixture.imports)
        } finally { fixture.close() }
    }

    @Test fun wideAndroidDeskPlacesIdentityBesideTheShelfWithoutASecondTitleLine() = onUi {
        val fixture = Fixture(reduced = true, hasLibraryTab = true, width = 840)
        try {
            val title = fixture.first.copy(subtitle = "A reader")
            fixture.state.value = fixture.state.value.copy(readingNow = listOf(title, fixture.second))
            fixture.render()
            val nodes = fixture.nodes(merged = false)
            val caption = fixture.caption().boundsInRoot
            val cover = nodes.single { it.config.getOrNull(SemanticsProperties.TestTag) == "home-reading-cover" }
            assertTrue(caption.left > cover.boundsInRoot.center.x, "The title should sit to the right of the cover")
            fun captionText(text: String) = nodes.single { node ->
                caption.contains(node.boundsInRoot.center) &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
            }.boundsInRoot
            assertTrue(captionText(title.subtitle).top - captionText(title.title).bottom in 0f..12f,
                "An unwrapped title must not reserve a blank line between title and author")
        } finally { fixture.close() }
    }

    private class Fixture(
        reduced: Boolean,
        fontScale: Float = 1f,
        hasLibraryTab: Boolean = false,
        hasDocuments: Boolean = false,
        width: Int = 320,
    ) {
        val first = ReadingNowItem(HomeItemKind.BOOK, "first", "Item A", "", .1f)
        val second = ReadingNowItem(HomeItemKind.BOOK, "second", "Item B with a longer display title", "Fixture author", .2f)
        val state = mutableStateOf(HomeUiState(loaded = true, hasBooks = true, readingDesk = true,
            readingNow = listOf(first, second), ambientColor = false, coverTint = false))
        val opened = mutableListOf<String>()
        val started = mutableListOf<String>()
        val details = mutableListOf<String>()
        var libraryOpens = 0
        var documentsOpens = 0
        var imports = 0
        private var frame = 0L
        private val scene = ImageComposeScene(width, 1400, density = Density(1f, fontScale)) {
            FolioTheme.AppTheme(AppPalette.LIGHT, daylight = FolioDaylight.Neutral,
                motion = MotionPreferences(reduceMotion = if (reduced) ReduceMotionMode.REDUCED else ReduceMotionMode.FULL)) {
                HomeScreen(state.value, onOpenBook = { opened += it }, onOpenBookDetail = { details += it },
                    onImportClick = { imports++ }, onOpenLibrary = { libraryOpens++ },
                    hasLibraryTab = hasLibraryTab, hasDocuments = hasDocuments, onOpenDocuments = { documentsOpens++ },
                    onStartBook = { started += it })
            }
        }

        fun render(count: Int = 12) {
            repeat(count) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_666_667L).close() }
        }
        fun nodes(merged: Boolean = true): List<SemanticsNode> = scene.semanticsOwners
            .flatMap { it.getAllSemanticsNodes(mergingEnabled = merged) }
        fun description(label: String) = nodes().single {
            label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() &&
                it.config.contains(SemanticsActions.OnClick)
        }
        fun textAction(label: String) = nodes().single {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label } &&
                it.config.contains(SemanticsActions.OnClick)
        }
        fun caption() = nodes(merged = false).single { it.config.getOrNull(SemanticsProperties.TestTag) == "home-shelf-caption" }
        fun click(node: SemanticsNode) { assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke()) }
        fun close() { scene.close() }
    }

    private fun onUi(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeAndWait(block)
    }
}
