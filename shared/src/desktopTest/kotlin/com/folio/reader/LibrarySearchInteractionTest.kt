package com.folio.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.folio.reader.ui.components.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import com.folio.reader.ui.library.FolioSearchField
import com.folio.reader.ui.library.LibrarySearchRail
import com.folio.reader.settings.MaterialPreferences
import com.folio.reader.ui.theme.LocalMaterialPreferences
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import org.jetbrains.skia.EncodedImageFormat
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.UiFonts
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LibrarySearchInteractionTest {
    @Test fun activeLibrarySearchKeepsOneFieldAndStableGeometryAcrossThemesAndScopes() {
        SwingUtilities.invokeAndWait {
            val resource = requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf"))
            UiFonts.install(File(resource.toURI()).parentFile)
            for (width in listOf(393, 900)) for (material in listOf(false, true)) for (dark in listOf(false, true)) {
                val query = mutableStateOf("")
                val submit = mutableStateOf(false)
                val scopes = mutableStateOf(emptyList<String>())
                var closes = 0
                var frame = 0L
                val scene = ImageComposeScene(width, 220) {
                    FolioTheme.MaterialTheme(darkTheme = dark) {
                        CompositionLocalProvider(LocalMaterialPreferences provides MaterialPreferences(enabled = material)) {
                            Box(Modifier.fillMaxSize().background(FolioTheme.colors.background)) {
                            LibrarySearchRail(
                                switch = { Text("Books   Manga   Documents") },
                                query = query.value, onQueryChange = { query.value = it },
                                placeholder = "Search your library", onClose = { closes++ },
                                modifier = Modifier.fillMaxWidth(), scopeOptions = scopes.value,
                                onScopeSelect = {}, scopeSummary = null,
                                onSubmit = if (submit.value) ({}) else null,
                            )
                            }
                        }
                    }
                }
                fun render() { repeat(8) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() } }
                fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                fun field() = nodes().single { it.config.contains(SemanticsActions.SetText) }
                fun fieldBounds() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .single { it.config.getOrNull(SemanticsProperties.TestTag) == "library_search_field" }.boundsInRoot
                try {
                    render()
                    assertEquals(true, field().config.getOrNull(SemanticsProperties.Focused),
                        "Search must be immediately editable, including in material themes")
                    val bounds = fieldBounds()
                    val diagnostic = File("build/visual-review/library-search").apply { mkdirs() }
                    scene.render(frame++ * 50_000_000L).use { image ->
                        image.encodeToData(EncodedImageFormat.PNG)!!.use {
                            File(diagnostic, "initial-rail-$width-material-$material-dark-$dark.png").writeBytes(it.bytes)
                        }
                    }
                    assertTrue(bounds.height >= 48f, "Library search must remain a full touch target: $bounds")
                    if (width == 393) assertEquals(20f, bounds.left)
                    for (inSources in listOf(false, true)) for (text in listOf("", "Kakegurui")) {
                        scopes.value = listOf("In library", "All sources")
                        submit.value = inSources
                        query.value = text
                        render()
                        assertEquals(bounds, fieldBounds(), "Search geometry changed for sources=$inSources query=$text")
                        val close = nodes().single {
                            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Close search") == true
                        }
                        assertNotNull(close.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
                    }
                    assertEquals(4, closes)
                    val out = File("build/visual-review/library-search").apply { mkdirs() }
                    scene.render(frame++ * 50_000_000L).use { image ->
                        image.encodeToData(EncodedImageFormat.PNG)!!.use {
                            File(out, "rail-$width-material-$material-dark-$dark.png").writeBytes(it.bytes)
                        }
                    }
                } finally { scene.close() }
            }
        }
    }

    @Test fun submittingCommitsOnceAndDismissesFocusWithoutClearingTheTitle() {
        SwingUtilities.invokeAndWait {
            val resource = requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf"))
            UiFonts.install(File(resource.toURI()).parentFile)
            val query = mutableStateOf("")
            var submitted = ""
            var submissions = 0
            var frame = 0L
            val scene = ImageComposeScene(393, 300) {
                FolioTheme.MaterialTheme(darkTheme = true) {
                    FolioSearchField(query.value, { query.value = it }, "Enter a title, then search",
                        onSubmit = { submitted = query.value; submissions++ })
                }
            }
            fun render() { repeat(8) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close() } }
            fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            fun field() = nodes().single { it.config.contains(SemanticsActions.SetText) }
            try {
                render()
                assertNotNull(field().config.getOrNull(SemanticsActions.RequestFocus)?.action).invoke()
                assertNotNull(field().config.getOrNull(SemanticsActions.SetText)?.action).invoke(AnnotatedString("Kakegurui"))
                render()
                assertEquals(0, submissions)
                assertEquals(true, field().config.getOrNull(SemanticsProperties.Focused))
                val button = nodes().single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Search") == true }
                assertNotNull(button.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
                render()
                assertEquals(1, submissions)
                assertEquals("Kakegurui", submitted)
                assertEquals("Kakegurui", query.value)
                assertEquals(false, field().config.getOrNull(SemanticsProperties.Focused))
            } finally { scene.close() }
        }
    }
    @Test fun scopeSelectionAndTypingDismissTheDropdown() {
        SwingUtilities.invokeAndWait {
            val resource = requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf"))
            UiFonts.install(File(resource.toURI()).parentFile)
            val query = mutableStateOf("")
            val selected = mutableStateOf(0)
            val controller = FolioOverlayController()
            var frame = 0L
            val scene = ImageComposeScene(393, 500) {
                FolioTheme.MaterialTheme(darkTheme = true) {
                    FolioGlassRoot(GlassCapabilities.None) {
                        CompositionLocalProvider(LocalFolioOverlay provides controller) {
                            Box(Modifier.fillMaxSize()) {
                                FolioSearchField(query.value, { query.value = it }, "Search",
                                    scopeOptions = listOf("In library", "All sources"),
                                    scopeSelected = selected.value, onScopeSelect = { selected.value = it })
                                FolioOverlayHost()
                            }
                        }
                    }
                }
            }
            fun render() { repeat(16) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() } }
            fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            fun click(label: String) {
                val node = nodes().first { it.config.contains(SemanticsActions.OnClick) &&
                    (it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
                        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true) }
                assertNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
                render()
            }
            try {
                render()
                click("Search scope: In library")
                assertEquals(1, controller.entries.size)
                click("All sources")
                assertEquals(1, selected.value)
                assertTrue(controller.entries.isEmpty())
                click("Search scope: All sources")
                assertEquals(1, controller.entries.size)
                val field = nodes().single { it.config.contains(SemanticsActions.SetText) }
                assertNotNull(field.config.getOrNull(SemanticsActions.SetText)?.action).invoke(AnnotatedString("Kakegurui"))
                render()
                assertTrue(controller.entries.isEmpty())
                assertEquals("Kakegurui", query.value)
            } finally { scene.close() }
        }
    }

    @Test fun detailSourceNameOpensThatSourcesCatalog() {
        SwingUtilities.invokeAndWait {
            val resource = requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf"))
            UiFonts.install(File(resource.toURI()).parentFile)
            var opened: Long? = null
            val scene = ImageComposeScene(393, 150) {
                FolioTheme.MaterialTheme(darkTheme = true) {
                    com.folio.reader.ui.manga.MangaSourceLink("My extension", 123) { opened = it }
                }
            }
            try {
                repeat(8) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
                val node = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                    .single { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Browse My extension" }
                assertNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
                assertEquals(123L, opened)
            } finally { scene.close() }
        }
    }

}
