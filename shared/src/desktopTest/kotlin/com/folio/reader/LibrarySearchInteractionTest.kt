package com.folio.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.folio.reader.ui.components.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.folio.reader.database.Database
import com.folio.reader.database.JdbcBookRepository
import com.folio.reader.database.JdbcBookmarkRepository
import com.folio.reader.database.JdbcCollectionRepository
import com.folio.reader.database.JdbcHighlightRepository
import com.folio.reader.database.JdbcNoteRepository
import com.folio.reader.database.JdbcSearchRepository
import com.folio.reader.database.JdbcSeriesRepository
import com.folio.reader.model.Book
import com.folio.reader.ui.library.FolioSearchField
import com.folio.reader.ui.library.LibrarySearchRail
import com.folio.reader.ui.library.LibraryMode
import com.folio.reader.ui.library.LibraryModeSwitch
import com.folio.reader.ui.library.LibraryScreen
import com.folio.reader.ui.library.LibraryViewModel
import com.folio.reader.ui.search.BookSearchController
import com.folio.reader.settings.MaterialPreferences
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.theme.LocalMaterialPreferences
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import com.folio.reader.ui.theme.AppPalette
import com.folio.reader.ui.theme.LocalFolioAndroidAppearance
import com.folio.reader.ui.theme.LocalFolioBarInset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.UiFonts
import java.io.File
import java.awt.Toolkit
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LibrarySearchInteractionTest {
    @Test fun androidFormatTabsStayAboveAReclaimableCategorySidebar() {
        val root = kotlin.io.path.createTempDirectory("folio-library-category-sidebar-").toFile()
        val db = Database(File(root, "library.db").path)
        try {
            val book = Book("fixture", "Small Worlds", epubHash = "fixture", epubFileSize = 1)
            val fixtures = listOf(book) + (1..18).map { Book("fixture-$it", "Volume $it", epubHash = "fixture-$it", epubFileSize = 1) }
            val books = JdbcBookRepository(db)
            val collections = JdbcCollectionRepository(db)
            runBlocking {
                collections.ensureSeeded()
                for (fixture in fixtures) {
                    books.insertBook(fixture, emitSyncEvent = false)
                    collections.ensureMembership(fixture.id)
                }
            }
            val vm = LibraryViewModel(books, collections, JdbcSeriesRepository(db))
            val lastCategory = runBlocking {
                val extra = (listOf("Later", "Nonfiction", "Translations", "Short stories", "To annotate") +
                    (1..8).map { "Reading list $it" } + "Science fiction")
                    .map { collections.createCollection(it) }.last()
                collections.addBookToCollection(fixtures.first().id, extra.id)
                extra
            }
            vm.keepVisible().use {
                runBlocking {
                    withTimeout(5_000) { vm.shelfReady.first { it } }
                }
            }
            val knownBooks = MutableStateFlow(fixtures)
            SwingUtilities.invokeAndWait {
                val font = requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf"))
                UiFonts.install(File(font.toURI()).parentFile)
                for ((width, scale) in listOf(393 to 1f, 320 to 2f, 900 to 1f)) for (dark in listOf(false, true)) {
                    val rtl = width == 900 && !dark
                    val checkInput = width == 393 && !dark
                    val height = 620
                    val bottomInset = 64.dp
                    val imeBottom = mutableStateOf(0)
                    val insets = object : PlatformWindowInsets {
                        override val navigationBars = PlatformInsets(getBottom = { 24 })
                        override val ime = PlatformInsets(getBottom = { imeBottom.value })
                    }
                    val searching = mutableStateOf(false)
                    val mode = mutableStateOf(LibraryMode.BOOKS)
                    val search = BookSearchController(JdbcSearchRepository(db), JdbcHighlightRepository(db),
                        JdbcNoteRepository(db), JdbcBookmarkRepository(db))
                    var frame = 0L
                    var imports = 0
                    var switches = 0
                    var opened: Book? = null
                    val overlays = FolioOverlayController()
                    val scene = ImageComposeScene(width, height, density = Density(1f, scale)) {
                        CompositionLocalProvider(LocalFolioAndroidAppearance provides true, LocalFolioBarInset provides bottomInset,
                            LocalPlatformWindowInsets provides insets, LocalFolioOverlay provides overlays,
                            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            FolioTheme.AppTheme(if (dark) AppPalette.PAPER_INK_NIGHT else AppPalette.PAPER_INK,
                                motion = MotionPreferences(reduceMotion = if (checkInput) ReduceMotionMode.REDUCED else ReduceMotionMode.FULL)) {
                                Box(Modifier.fillMaxSize().background(FolioTheme.colors.background)) {
                                    LibraryScreen(onBookClick = {}, onBookDetailClick = { opened = it }, onImportClick = { imports++ },
                                        onSearchClick = { searching.value = !searching.value }, onSettingsClick = {},
                                        viewModel = vm, knownBooks = knownBooks, showSettingsAction = false,
                                        libraryMode = mode.value, onLibraryModeChange = { switches++; mode.value = it },
                                        bookSearchActive = searching.value, onBookSearchActiveChange = { searching.value = it },
                                        bookSearchController = search, mangaContent = {})
                                    FolioOverlayHost()
                                }
                            }
                        }
                    }
                    fun renderFrame() { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() }
                    fun render() { repeat(12) { renderFrame() } }
                    fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                    fun label(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull()
                        ?: node.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text
                    val formats = listOf("Books", "Comics", "Documents")
                    fun tabs() = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab && label(it) in formats }
                        .sortedBy { formats.indexOf(label(it)) }
                    fun pane(name: String) = nodes().single { it.config.getOrNull(SemanticsProperties.PaneTitle) == name }
                    fun action(name: String) = nodes().single {
                        name in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() && it.config.contains(SemanticsActions.OnClick)
                    }
                    fun click(node: SemanticsNode) { assertTrue(assertNotNull(node.config[SemanticsActions.OnClick].action).invoke()) }
                    fun tap(point: Offset) {
                        scene.sendPointerEvent(PointerEventType.Press, point)
                        scene.sendPointerEvent(PointerEventType.Release, point)
                    }
                    fun grid() = nodes().first { it.boundsInRoot.width > width / 2f &&
                        it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                    fun leadingEdge(bounds: androidx.compose.ui.geometry.Rect) = if (rtl) width - bounds.right else bounds.left
                    fun panePresent(name: String) = nodes().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == name }
                    fun firstCoverStart() = nodes().filter { it.config.contains(SemanticsActions.OnLongClick) &&
                        it.boundsInRoot.height > 60f }.minOf { leadingEdge(it.boundsInRoot) }
                    fun capture(suffix: String = ""): java.awt.image.BufferedImage {
                        val out = File("build/visual-review/library-category-sidebar").apply { mkdirs() }
                        val file = File(out, "library-${if (dark) "dark" else "light"}-$width${if (rtl) "-rtl" else ""}$suffix.png")
                        scene.render(frame++ * 50_000_000L).use { image ->
                            image.encodeToData(EncodedImageFormat.PNG)!!.use {
                                file.writeBytes(it.bytes)
                            }
                        }
                        return ImageIO.read(file)
                    }
                    try {
                        val deadline = System.nanoTime() + 5_000_000_000L
                        do {
                            render()
                        } while (nodes().none { it.config.contains(SemanticsActions.OnLongClick) } && System.nanoTime() < deadline)
                        assertTrue(nodes().any { it.config.contains(SemanticsActions.OnLongClick) }, "Books did not load at $width dp")
                        val mast = pane("Library").boundsInRoot
                        assertEquals(FolioTokens.barHeight.value, mast.height)
                        assertTrue(action("Search").boundsInRoot.bottom <= mast.bottom)
                        val header = pane("Library formats").boundsInRoot
                        val tools = action("Shelf tools").boundsInRoot
                        assertTrue(tools.top >= mast.bottom && header.top >= mast.bottom)
                        assertEquals(formats, tabs().map(::label))
                        assertTrue(tabs().all { it.size.width >= 48 && it.size.height >= 48 })
                        if (scale == 1f) {
                            assertTrue(tabs().zipWithNext().all { (a, b) -> leadingEdge(a.boundsInRoot) < leadingEdge(b.boundsInRoot) })
                            assertTrue(tabs().all { it.boundsInRoot.center.y == header.center.y })
                        }
                        val bounds = tabs().map { it.boundsInRoot }
                        assertEquals(listOf(true, false, false), tabs().map { it.config.getOrNull(SemanticsProperties.Selected) })
                        val viewport = grid().boundsInRoot
                        assertTrue(viewport.top >= header.bottom)
                        assertEquals(0f, leadingEdge(viewport))
                        assertFalse(panePresent("Library categories"))
                        assertEquals(20f, firstCoverStart())
                        val toggle = action("Show categories").boundsInRoot
                        assertEquals(0f, leadingEdge(toggle))
                        assertEquals(48f, toggle.width)
                        capture("-tucked")
                        click(action("Show categories"))
                        val expandedOffsets = List(12) { renderFrame(); leadingEdge(grid().boundsInRoot) }
                        val sidebar = pane("Library categories").boundsInRoot
                        assertEquals(0f, leadingEdge(sidebar))
                        assertEquals(height - bottomInset.value, sidebar.bottom)
                        assertEquals(grid().boundsInRoot.top, sidebar.top)
                        assertEquals(sidebar.width, expandedOffsets.last())
                        assertEquals(sidebar.width, firstCoverStart())
                        assertEquals(!checkInput, expandedOffsets.any { it > 0f && it < sidebar.width }, "$width dp: $expandedOffsets")
                        assertEquals(toggle, action("Hide categories").boundsInRoot)
                        assertEquals(tools, action("Shelf tools").boundsInRoot)
                        assertEquals(bounds, tabs().map { it.boundsInRoot })
                        assertTrue(pane("Library categories").config.contains(SemanticsProperties.VerticalScrollAxisRange))
                        if (width == 320 && scale == 2f) {
                            val heading = nodes().single { label(it) == "ON THE SHELF" }.boundsInRoot
                            val count = nodes().single { label(it) == "${fixtures.size} titles" }.boundsInRoot
                            assertTrue(count.top >= heading.bottom && count.height in 1f..50f)
                        }
                        val before = capture()
                        click(action("Hide categories"))
                        val tuckedOffsets = List(12) { renderFrame(); leadingEdge(grid().boundsInRoot) }
                        assertEquals(!checkInput, tuckedOffsets.any { it > 0f && it < sidebar.width }, "$width dp: $tuckedOffsets")
                        assertFalse(panePresent("Library categories"))
                        assertEquals(20f, firstCoverStart())
                        assertEquals(viewport, grid().boundsInRoot)
                        click(action("Show categories"))
                        render()
                        assertEquals(sidebar, pane("Library categories").boundsInRoot)
                        if (checkInput) {
                            val first = nodes().first { it.config.contains(SemanticsActions.OnLongClick) &&
                                it.boundsInRoot.left == sidebar.right && it.boundsInRoot.height > 60f }
                            val y = first.boundsInRoot.top + 16f
                            tap(Offset(sidebar.right - 1f, sidebar.bottom + 1f))
                            assertNull(opened)
                            val inside = Offset(sidebar.right + 1f, y)
                            tap(inside)
                            assertNotNull(opened)
                            scene.sendPointerEvent(PointerEventType.Press, inside, type = PointerType.Touch)
                            val loop = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
                            Timer(650) { loop.exit() }.apply { isRepeats = false; start() }
                            loop.enter()
                            render()
                            scene.sendPointerEvent(PointerEventType.Release, inside, type = PointerType.Touch)
                            render()
                            val menu = overlays.entries.single()
                            assertTrue(nodes().any { label(it) == "Select" && it.config.contains(SemanticsActions.OnClick) })
                            overlays.dismiss(menu.token)
                            render()
                            imeBottom.value = 270
                            render()
                            assertEquals(310f, pane("Library categories").boundsInRoot.bottom)
                            assertEquals(bounds, tabs().map { it.boundsInRoot })
                            imeBottom.value = 0
                            render()
                        }
                        scene.sendPointerEvent(PointerEventType.Scroll, Offset(width * .68f, 330f), scrollDelta = Offset(0f, 520f))
                        render()
                        val scroll = grid().config[SemanticsProperties.VerticalScrollAxisRange].value()
                        assertTrue(scroll > 0f, "The shelf must scroll at $width dp")
                        assertEquals(bounds, tabs().map { it.boundsInRoot })
                        assertEquals(sidebar.width, leadingEdge(grid().boundsInRoot))
                        val after = capture("-scrolled")
                        for (y in listOf(mast.bottom.toInt() + 1, header.bottom.toInt() - 1)) {
                            for (x in 0 until width) assertEquals(before.getRGB(x, y), after.getRGB(x, y), "Tools changed at $x,$y")
                        }
                        for (y in sidebar.top.toInt() until sidebar.bottom.toInt()) {
                            val x = if (rtl) sidebar.left.toInt() else sidebar.right.toInt() - 1
                            assertEquals(before.getRGB(x, y), after.getRGB(x, y), "Shelf paint crossed the lane at $x,$y")
                        }
                        click(action("Import"))
                        assertEquals(1, imports)
                        tap(tools.center)
                        render()
                        assertEquals(1, overlays.entries.size)
                        assertTrue(nodes().any { label(it) == "Filters" && it.config.contains(SemanticsActions.OnClick) })
                        assertTrue(nodes().any { label(it) == "Display and sort" && it.config.contains(SemanticsActions.OnClick) })
                        assertEquals(3, tabs().size)
                        overlays.dismiss(overlays.entries.single().token)
                        render()
                        assertTrue(overlays.entries.isEmpty())
                        click(action("Search"))
                        render()
                        val field = nodes().single { it.config.contains(SemanticsActions.SetText) }
                        assertTrue(field.boundsInRoot.top >= header.bottom)
                        assertEquals(bounds, tabs().map { it.boundsInRoot })
                        assertFalse(panePresent("Library categories"))
                        assertEquals(0f, leadingEdge(grid().boundsInRoot))
                        assertEquals(mast, pane("Library").boundsInRoot)
                        click(action("Close search"))
                        vm.toggleSelection(book.id)
                        render()
                        assertTrue(grid().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f, "Scroll lost while changing controls at $width dp")
                        assertNotNull(action("Add to collections"))
                        assertEquals(bounds, tabs().map { it.boundsInRoot })
                        assertTrue(tabs().all { it.config.contains(SemanticsProperties.Disabled) })
                        tap(tabs()[1].boundsInRoot.center)
                        assertEquals(LibraryMode.BOOKS, mode.value)
                        click(action("Clear selection"))
                        render()
                        assertTrue(panePresent("Library categories"), "Leaving bulk selection should restore the sidebar")
                        tap(tabs()[0].boundsInRoot.center)
                        assertEquals(0, switches)
                        tap(tabs()[1].boundsInRoot.center)
                        render()
                        assertEquals(LibraryMode.MANGA, mode.value)
                        assertEquals(listOf(false, true, false), tabs().map { it.config.getOrNull(SemanticsProperties.Selected) })
                        if (scale == 1f) assertEquals(bounds, tabs().map { it.boundsInRoot })
                        if (width == 393) capture("-comics")
                        click(tabs().last())
                        render()
                        assertEquals(LibraryMode.DOCUMENTS, mode.value)
                        assertTrue(tabs().last().boundsInRoot.width >= 48f)
                        assertEquals(listOf(false, false, true), tabs().map { it.config.getOrNull(SemanticsProperties.Selected) })
                        capture("-documents")
                        click(tabs().first())
                        render()
                        assertTrue(grid().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f, "Books lost their scroll position at $width dp dark=$dark rtl=$rtl")
                        if (width == 393 && dark) {
                            val main = vm.selectedCollectionId.value
                            assertTrue(nodes().none { label(it) == lastCategory.name && it.boundsInRoot.height > 0f })
                            val scrollBy = pane("Library categories").config[SemanticsActions.ScrollBy].action!!
                            assertTrue(scrollBy(0f, 2_000f))
                            render()
                            val category = nodes().single { label(it) == lastCategory.name && it.config.contains(SemanticsActions.OnClick) }
                            tap(category.boundsInRoot.center)
                            render()
                            assertTrue(overlays.entries.isEmpty(), "Selecting a category must not open a popup")
                            assertEquals(lastCategory.id, vm.selectedCollectionId.value)
                            assertEquals(true, nodes().single { label(it) == lastCategory.name }.config.getOrNull(SemanticsProperties.Selected))
                            assertEquals(sidebar.width, leadingEdge(grid().boundsInRoot))
                            click(action("Hide categories"))
                            render()
                            assertEquals(lastCategory.id, vm.selectedCollectionId.value)
                            assertEquals(lastCategory.name, action("Show categories").config.getOrNull(SemanticsProperties.StateDescription))
                            vm.selectCollection(assertNotNull(main))
                        }
                    } finally {
                        vm.clearSelection()
                        scene.close()
                    }
                }
            }
        } finally {
            db.close()
            root.deleteRecursively()
        }
    }

    @Test fun formatTabsStayInPlaceWhenTheControlBelowChangesToSearch() {
        SwingUtilities.invokeAndWait {
            val resource = requireNotNull(javaClass.classLoader.getResource("fonts/inter_variable.ttf"))
            UiFonts.install(File(resource.toURI()).parentFile)
            val searching = mutableStateOf(false)
            val mode = mutableStateOf(LibraryMode.BOOKS)
            var frame = 0L
            val scene = ImageComposeScene(320, 380) {
                FolioTheme.MaterialTheme(darkTheme = false) {
                    Column {
                        LibraryModeSwitch(mode.value, { mode.value = it })
                        if (searching.value) LibrarySearchRail(query = "", onQueryChange = {},
                            placeholder = "Search titles", onClose = { searching.value = false })
                        else Text("Shelves and filters")
                    }
                }
            }
            fun render() { repeat(8) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_666_667L).close() } }
            fun tabs() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }.sortedBy { it.boundsInRoot.left }
            try {
                render()
                val baseline = tabs().map { it.boundsInRoot }
                assertEquals(listOf("Books", "Comics", "Documents"), tabs().map {
                    it.config.getOrNull(SemanticsProperties.Text)?.single()?.text
                })
                assertTrue(baseline.all { it.height >= 48f })
                assertNotNull(tabs()[2].config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
                searching.value = true
                render()
                assertEquals(LibraryMode.DOCUMENTS, mode.value)
                assertEquals(listOf(false, false, true), tabs().map { it.config.getOrNull(SemanticsProperties.Selected) })
                assertEquals(baseline, tabs().map { it.boundsInRoot })
            } finally { scene.close() }
        }
    }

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
