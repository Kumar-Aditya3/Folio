package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.components.*
import com.folio.reader.ui.library.*
import com.folio.reader.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class OpticalDesignTest {
    private val kinds = FolioFieldKind.entries.filter { it.isOpticalField() }
    private fun fonts() = UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)

    @Test fun materialStockKeepsLightnessWhileGlassRetainsTheThemeFamily() {
        for (palette in AppPalette.entries) {
            val c = folioRenderedColors(palette.colors)
            val e = elementColorsFor(c)
            assertTrue(abs(luminanceOf(e.paper) - luminanceOf(c.paperSurface)) < .02f, palette.id)
            assertTrue(oklabChroma(e.paper) <= oklabChroma(c.paperSurface) + .001f, palette.id)
            assertTrue(abs(luminanceOf(e.chrome) - luminanceOf(c.chromeSurface)) < .02f, palette.id)
            assertEquals(c.primary, e.action, "The theme's main action stays recognizable")
        }
        assertTrue(opticalRecipe(OpticalProfile.ARTWORK).diffusion < opticalRecipe(OpticalProfile.PANEL).diffusion)
        val right = opticalLightAlignment(FolioLight.Default.copy(sourceX = .9f, sourceY = .2f))
        assertEquals(right.align(IntSize(10,10), IntSize(100,100), LayoutDirection.Ltr),
            right.align(IntSize(10,10), IntSize(100,100), LayoutDirection.Rtl))
        assertTrue(right.align(IntSize(10,10), IntSize(100,100), LayoutDirection.Ltr).x > 70)
    }

    @Test fun coverSizesAndRailBreakpointsHandleNarrowLargeTypeAndWideWindows() {
        assertEquals(DEFAULT_COVER_SIZE, normalizedCoverSize(Float.NaN))
        assertEquals(88f, normalizedCoverSize(-100f))
        assertEquals(176f, normalizedCoverSize(999f))
        assertEquals(3, shelfColumnCount(353f, 88f, 12f, 1f))
        assertEquals(2, shelfColumnCount(353f, 176f, 12f, 1f))
        assertEquals(1, shelfColumnCount(260f, 176f, 12f, 1.6f))
        assertTrue(shelfColumnCount(1000f, 100f, 12f, 1f) > 3)
        assertEquals(1, shelfColumnCount(Float.NaN, 110f, 12f, 1f))
        assertFalse(useNavigationRail(393f, 850f))
        assertFalse(useNavigationRail(900f, 260f))
        assertFalse(useNavigationRail(720f, 800f, 2f))
        assertTrue(useNavigationRail(900f, 700f, 2f))
    }

    @Test fun paperAndInkFacesKeepReadableTextAndReaderLayersStayDense() {
        fun passes(ink: Color, stock: Color): Boolean {
            val a = ink.luminance()
            val b = stock.luminance()
            return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f) >= 4.5f
        }
        val paper = ThemePack.PAPER_INK
        assertFalse(paper in ThemePack.ALL, "The desktop's existing picker does not gain a new default")
        val initial = ReaderSettings(appThemeId = paper.lightAppPaletteId, themeId = paper.lightReaderThemeId)
        assertEquals(initial.copy(appThemeId = paper.darkAppPaletteId, themeId = paper.darkReaderThemeId), flipThemeMode(initial))
        assertEquals(initial, flipThemeMode(flipThemeMode(initial)))
        for (palette in listOf(AppPalette.PAPER_INK, AppPalette.PAPER_INK_NIGHT)) {
            assertEquals(paper, ThemePack.forPalette(palette))
            val colors = folioRenderedColors(palette.colors)
            val roles = elementColorsFor(colors)
            assertTrue(passes(colors.onBackground, colors.background), palette.id)
            assertTrue(passes(roles.mutedInk, roles.reference), palette.id)
            assertTrue(passes(roles.ink, roles.chrome), palette.id)
        }
        assertTrue(denseReaderFill(0f) >= .88f)
        assertTrue(denseReaderFill(.6f) > denseReaderFill(.3f))
        assertEquals(1f, denseReaderFill(1f), .0001f)
        assertEquals(1f, denseReaderFill(Float.NaN))
    }

    @Test fun fourBackgroundChoicesPersistThroughTheExistingThemeResolver() {
        assertEquals(4, kinds.size)
        for (kind in kinds) for (pack in ThemePack.ALL) {
            assertEquals(FolioFieldChoice.Animated(kind), folioFieldChoiceFor(pack.id,
                mapOf(FOLIO_FIELD_GLOBAL_KEY to kind.name)))
            assertEquals(FolioFieldChoice.Animated(kind), folioFieldChoiceFor(pack.id,
                mapOf(FOLIO_FIELD_GLOBAL_KEY to "Swirl", pack.id to kind.name)))
        }
        assertEquals(FolioFieldKind.DotOrbit, FOLIO_FIELD_UNIFIED)
    }

    @Test fun staticFieldsAreDistinctOpaqueAndStableAcrossFramesAndBookChanges() = SwingUtilities.invokeAndWait {
        val output = File("build/visual-review/optical-design").apply { mkdirs() }
        for (palette in listOf(AppPalette.LIGHT, AppPalette.MAGENTA)) {
            val pictures = mutableListOf<ByteArray>()
            for (kind in kinds) {
                FolioFieldScene.select("book:one")
                val scene = ImageComposeScene(280, 480) {
                    FolioTheme.AppTheme(palette, daylight = FolioDaylight.Neutral) {
                        val atmosphere = FolioTheme.atmosphere
                        FolioOpticalField(kind, atmosphere.fieldTop, atmosphere.fieldBottom, atmosphere.pools,
                            animate = false, emphasis = 1f, modifier = Modifier.fillMaxSize())
                    }
                }
                var frame = 0L
                fun render(): ByteArray {
                    repeat(8) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
                    return scene.render(frame++ * 100_000_000L).use { image ->
                        image.encodeToData(EncodedImageFormat.PNG)!!.use { it.bytes }
                    }
                }
                try {
                    val first = render()
                    assertContentEquals(first, render(), "$kind must have no idle change when paused")
                    File(output, "${palette.id}-${kind.name}.png").writeBytes(first)
                    pictures += first
                    if (kind == FolioFieldKind.Chladni) {
                        FolioFieldScene.select("book:three")
                        val second = render()
                        assertFalse(first.contentEquals(second), "Changing books should select a different nodal pattern")
                        assertContentEquals(second, render(), "The nodal pattern must settle")
                    }
                } finally { scene.close() }
            }
            assertEquals(4, pictures.map { it.contentHashCode() }.distinct().size, "Background choices must differ")
        }
    }

    @Test fun wideNavigationKeepsItsContentMountedAndTabsUsableWithLargeTypeInRtl() = SwingUtilities.invokeAndWait {
        fonts()
        for (direction in LayoutDirection.entries) {
            val width = mutableStateOf(900.dp)
            val visible = mutableStateOf(true)
            val selected = mutableIntStateOf(0)
            var mounts = 0
            val items = listOf("Home", "Library", "Statistics", "More").map { FolioNavigationItem(it, Icons.Filled.Home, it) }
            val scene = ImageComposeScene(900, 700, density = Density(1f, 1.5f), layoutDirection = direction) {
                FolioTheme.AppTheme(AppPalette.MAGENTA, daylight = FolioDaylight.Neutral,
                    motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                    Box(Modifier.fillMaxSize()) {
                        FolioWideNavigation(items, selected.intValue, { selected.intValue = it }, visible.value,
                            modifier = Modifier.width(width.value)) {
                            DisposableEffect(Unit) { mounts++; onDispose {} }
                            Box(Modifier.fillMaxSize().testTag("page")) { Text("My library") }
                        }
                    }
                }
            }
            var frame = 0L
            fun render() { repeat(12) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() } }
            fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            try {
                render()
                val tabs = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                assertEquals(4, tabs.size)
                for ((index, tab) in tabs.withIndex()) {
                    assertTrue(tab.boundsInRoot.width >= 48 && tab.boundsInRoot.height >= 48)
                    assertTrue(tab.boundsInRoot.left >= 0 && tab.boundsInRoot.right <= 900)
                    assertTrue(tab.config[SemanticsActions.OnClick].action!!.invoke())
                    render(); assertEquals(index, selected.intValue)
                }
                val page = nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "page" }
                if (direction == LayoutDirection.Ltr) assertTrue(page.boundsInRoot.left >= 180)
                else assertTrue(page.boundsInRoot.right <= 720)
                width.value = 393.dp; render()
                assertEquals(0, nodes().count { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab })
                width.value = 900.dp; render()
                assertEquals(4, nodes().count { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab })
                visible.value = false; render()
                assertEquals(0, nodes().count { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab })
                assertEquals(1, mounts, "Resizing and entering a reader must retain the page")
            } finally { scene.close() }
        }
    }

    @Test fun expandingMaterialStartsAtTheTriggerWithoutResizingTheContents() = SwingUtilities.invokeAndWait {
        val phase = mutableFloatStateOf(0f)
        val scene = ImageComposeScene(400, 700) {
            Box(Modifier.fillMaxSize()) {
                FolioExpandingPane(Rect(30f, 20f, 78f, 68f), phase.floatValue,
                    Modifier.background(Color.Blue).testTag("glass"),
                    Modifier.offset(50.dp, 100.dp)) {
                    Box(Modifier.size(240.dp, 320.dp).testTag("contents"))
                }
            }
        }
        var frame = 0L
        fun bounds(tag: String): Rect {
            repeat(5) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
            return scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .single { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.boundsInRoot
        }
        try {
            assertEquals(Rect(30f,20f,78f,68f), bounds("glass"))
            val content = bounds("contents")
            phase.floatValue = .5f
            assertEquals(144f, bounds("glass").width)
            assertEquals(content, bounds("contents"))
            phase.floatValue = 1f
            assertEquals(Rect(50f,100f,290f,420f), bounds("glass"))
            assertEquals(content, bounds("contents"))
        } finally { scene.close() }
    }

    @Test fun hostedMenusStayInsideTheWindowAndDismissAfterOpeningFromEitherEdge() = SwingUtilities.invokeAndWait {
        fonts()
        for (mode in listOf(ReduceMotionMode.FULL, ReduceMotionMode.REDUCED)) {
            val controller = FolioOverlayController()
            val scene = ImageComposeScene(400, 700, density = Density(1f, 1.4f)) {
                FolioTheme.AppTheme(AppPalette.LIGHT, daylight = FolioDaylight.Neutral,
                    motion = MotionPreferences(reduceMotion = mode)) {
                    FolioGlassRoot(GlassCapabilities.None) {
                        CompositionLocalProvider(LocalFolioOverlay provides controller) {
                            Box(Modifier.fillMaxSize()) { FolioOverlayHost() }
                        }
                    }
                }
            }
            var frame = 0L
            fun render() { repeat(20) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() } }
            try {
                render()
                for (anchor in listOf(Rect(0f,0f,48f,48f), Rect(350f,610f,398f,658f))) {
                    controller.showMenu(anchor, onDismiss = {}) {
                        FolioMenuItem(text = { Text("Open book") }, onClick = {})
                        repeat(16) { FolioMenuItem(text = { Text("Other action $it") }, onClick = {}) }
                    }
                    render()
                    val first = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                        .single { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Open book" } }
                    assertTrue(first.boundsInRoot.left >= 0 && first.boundsInRoot.right <= 400)
                    assertTrue(first.boundsInRoot.top >= 0 && first.boundsInRoot.bottom <= 700)
                    scene.sendPointerEvent(PointerEventType.Press, androidx.compose.ui.geometry.Offset(5f,690f))
                    scene.sendPointerEvent(PointerEventType.Release, androidx.compose.ui.geometry.Offset(5f,690f))
                    render()
                    assertTrue(controller.entries.isEmpty(), "Outside taps must dismiss $mode menus")
                }
            } finally { scene.close() }
        }
    }

    @Test fun renderTheMaterialHierarchyWithTheNewFieldsAndAdaptiveNavigation() = SwingUtilities.invokeAndWait {
        fonts()
        val output = File("build/visual-review/optical-design").apply { mkdirs() }
        for (width in listOf(393,900)) for (palette in listOf(AppPalette.LIGHT, AppPalette.MAGENTA)) {
            val items = listOf("Home", "Library", "Statistics", "More").map { FolioNavigationItem(it, Icons.Filled.Home, it) }
            val scene = ImageComposeScene(width, 850, density = Density(1f, if(width == 393) 1.2f else 1f)) {
                FolioTheme.AppTheme(palette, daylight = FolioDaylight.Neutral,
                    fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to "FlutedGlass"),
                    motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                    FolioGlassRoot(GlassCapabilities.None) {
                        Box(Modifier.fillMaxSize()) {
                            FolioThemeBackground(Modifier.fillMaxSize().folioRoomSource())
                            FolioWideNavigation(items, 1, {}) {
                                Column(Modifier.fillMaxSize()) {
                                    FolioTopBar("Library")
                                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                        FolioActionDock("Continue reading", "The Architecture of Quiet", {})
                                        FolioReferencePanel {
                                            Text("Your reading life", style = FolioTheme.typography.titleMedium)
                                            Text("A quiet place for books, ideas and unfinished chapters.", style = FolioTheme.typography.bodyMedium)
                                        }
                                        Box(Modifier.fillMaxWidth().folioPaper().padding(20.dp)) {
                                            Text("Notes on a slower afternoon", style = FolioTheme.typography.bodyLarge)
                                        }
                                    }
                                }
                            }
                            if (width < 720) FolioNavigationCapsule(items, 1, {},
                                Modifier.align(Alignment.BottomCenter).padding(16.dp))
                        }
                    }
                }
            }
            try {
                repeat(20) { Snapshot.sendApplyNotifications(); scene.render(it * 100_000_000L).close() }
                scene.render(3_000_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                    File(output,"hierarchy-${palette.id}-$width.png").writeBytes(it.bytes)
                } }
            } finally { scene.close() }
        }
    }
}
