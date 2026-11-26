package com.folio.reader

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import com.folio.reader.model.Book
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.library.BookGrid
import com.folio.reader.ui.theme.*
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LibraryDensityInteractionTest {
    @Test fun liveDensityChangesReflowRealBooksWithoutLosingTheirTitlesOrActions() = SwingUtilities.invokeAndWait {
        UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
        val size = mutableFloatStateOf(88f)
        val books = (1..6).map { Book(id = "$it", title = "Book $it", epubHash = "hash-$it", epubFileSize = 1024L) }
        val clicks = mutableListOf<String>()
        val scene = ImageComposeScene(393, 1500) {
            FolioTheme.AppTheme(AppPalette.LIGHT, daylight = FolioDaylight.Neutral,
                motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                BookGrid(books, { clicks += it.id }, {}, {}, emptySet(), false, coverSize = size.floatValue)
            }
        }
        var frame = 0L
        fun render() { repeat(16) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() } }
        fun cells() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            .filter { it.config.contains(SemanticsActions.OnClick) &&
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text.startsWith("Book ") } }
        try {
            for ((value, columns) in listOf(88f to 3, 176f to 2, 106f to 3)) {
                size.floatValue = value; render()
                val current = cells()
                assertEquals(6, current.size)
                assertEquals(columns, current.map { it.boundsInRoot.left.toInt() }.distinct().size)
                assertEquals(books.map { it.title }.toSet(), current.flatMap {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().filter { it.text.startsWith("Book ") }.map { it.text }
                }.toSet())
                current.forEach { assertTrue(it.boundsInRoot.width >= 48 && it.boundsInRoot.height >= 48) }
                val last = current.single { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == "Book 6" } }
                assertTrue(last.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals("6", clicks.last())
            }
            assertEquals(listOf("6", "6", "6"), clicks)
        } finally { scene.close() }
    }
}
