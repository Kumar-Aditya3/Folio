package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.components.*
import com.folio.reader.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class NavigationRibbonTest {
    private val items = listOf(
        FolioNavigationItem("home", Icons.Filled.Home, "Home"),
        FolioNavigationItem("library", Icons.AutoMirrored.Filled.MenuBook, "Library"),
        FolioNavigationItem("stats", Icons.Filled.BarChart, "Stats"),
        FolioNavigationItem("more", Icons.Filled.MoreHoriz, "More"),
    )
    private var frame = 0L
    private val output = File("build/visual-review/navigation-ribbon").apply { mkdirs() }

    @BeforeTest fun fonts() {
        UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/spacegrotesk_variable.ttf")).toURI()).parentFile)
    }

    @Test fun silhouetteKeepsItsCrownInsideTheFootprintInBothDirections() {
        for (width in listOf(1f, 192f, 272f, 346f, 420f)) {
            for (count in listOf(1, 4)) for (direction in LayoutDirection.entries) {
                for (position in listOf(null, 0f, .5f, (count - 1).toFloat())) {
                    val outline = NavigationRibbonShape(position, count)
                        .createOutline(Size(width, 54f), direction, Density(1f)) as Outline.Generic
                    val bounds = outline.path.getBounds()
                    assertTrue(bounds.left >= 0f && bounds.right <= width, "$width / $count / $position")
                    assertTrue(bounds.top >= 0f && bounds.bottom <= 54f)
                    if (position == null) assertEquals(8f, bounds.top)
                }
            }
        }
    }

    @Test fun bookmarkInkKeepsContrastAcrossEveryThemeFace() {
        for (palette in AppPalette.entries) {
            val e = elementColorsFor(folioRenderedColors(palette.colors))
            val plane = navigationRibbonTint(e.action).compositeOver(e.chrome)
            val ink = legibleOn(e.action, plane, e.ink)
            val ratio = (maxOf(ink.luminance(), plane.luminance()) + .05f) /
                (minOf(ink.luminance(), plane.luminance()) + .05f)
            assertTrue(ratio >= 4.49f, "${palette.id}: $ratio")
            assertTrue(navigationRibbonTint(e.action).alpha < .25f, "Selection became an opaque button")
        }
    }

    @Test fun realTapsKeepTargetsFixedAtLargeTypeAndInRtl() = onUi {
        for (fontScale in listOf(1f, 1.4f, 2f)) for (direction in LayoutDirection.entries) {
            var selected by mutableIntStateOf(0)
            var dispatches = 0
            val scene = ImageComposeScene(320, 180, density = Density(1f, fontScale), layoutDirection = direction) {
                FolioTheme.AppTheme(AppPalette.COPPER, daylight = FolioDaylight.Neutral,
                    motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                        FolioNavigationCapsule(items, selected, { selected = it; dispatches++ })
                    }
                }
            }
            try {
                render(scene)
                val initial = tabs(scene).associate { it.config[SemanticsProperties.Text].single().text to it.boundsInRoot }
                for (index in items.indices) {
                    val target = tabs(scene).single { it.config[SemanticsProperties.Text].single().text == items[index].label }
                    val center = target.boundsInRoot.center
                    scene.sendPointerEvent(PointerEventType.Press, center)
                    scene.sendPointerEvent(PointerEventType.Release, center)
                    render(scene)
                    assertEquals(index, selected)
                    assertEquals(index + 1, dispatches)
                    assertEquals(initial, tabs(scene).associate { it.config[SemanticsProperties.Text].single().text to it.boundsInRoot })
                    assertEquals(1, tabs(scene).count { it.config.getOrNull(SemanticsProperties.Selected) == true })
                }
                initial.values.forEach { assertTrue(it.width >= 48f && it.height >= 48f) }
                val labels = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .filter { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text in items.map { item -> item.label } && it.config.getOrNull(SemanticsProperties.Role) == null }
                assertEquals(4, labels.size)
                labels.forEach {
                    assertTrue(it.boundsInRoot.bottom <= initial.values.first().bottom + 1f, "Label clipped at $fontScale")
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(it.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                    val layout = layouts.single()
                    assertTrue((0 until layout.lineCount).none(layout::isLineEllipsized),
                        "Label shortened at $fontScale: ${layout.layoutInput.text}")
                    assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true),
                        "Label lost text at $fontScale: ${layout.layoutInput.text}")
                }
                scene.render(frame++ * 100_000_000L).use {
                    File(output, "large-type-$fontScale-$direction.png").writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                }
            } finally { scene.close() }
        }
    }

    @Test fun invalidSelectionDoesNotInventAnActiveDestination() = onUi {
        var selected by mutableIntStateOf(-1)
        val scene = ImageComposeScene(393, 160) {
            FolioTheme.AppTheme(AppPalette.LIGHT) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FolioNavigationCapsule(items, selected, { selected = it })
                }
            }
        }
        try {
            for (invalid in listOf(-1, 8)) {
                selected = invalid
                render(scene)
                assertEquals(4, tabs(scene).size)
                assertTrue(tabs(scene).none { it.config[SemanticsProperties.Selected] })
            }
        } finally { scene.close() }
    }

    @Test fun glassTransmitsBackdropAndHonorsSolidAndSuppressedModes() = onUi {
        for (blur in listOf(false, true)) for (suppressed in listOf(false, true)) {
            var opacity by mutableFloatStateOf(.9f)
            var ground by mutableStateOf(Color.Red)
            val scene = ImageComposeScene(393, 180) {
                FolioTheme.AppTheme(AppPalette.COPPER, daylight = FolioDaylight.Neutral,
                    opacity = FolioSurfaceOpacity(navBar = opacity),
                    motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                    FolioGlassRoot(GlassCapabilities(blur, blur, blur)) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().folioRoomSource().background(ground))
                            FolioNavigationCapsule(items, 1, {},
                                Modifier.align(Alignment.Center), suppressBlur = suppressed)
                        }
                    }
                }
            }
            fun sample(): Int {
                render(scene)
                val bounds = tabs(scene).first().boundsInRoot
                val image = scene.render(frame++ * 100_000_000L)
                return image.use {
                    val bitmap = ImageIO.read(ByteArrayInputStream(it.encodeToData(EncodedImageFormat.PNG)!!.bytes))
                    bitmap.getRGB((bounds.left + 15).toInt(), (bounds.bottom - 6).toInt())
                }
            }
            fun transmission(alpha: Float): Int {
                opacity = alpha
                ground = Color.Red
                val red = sample()
                ground = Color.Blue
                val blue = sample()
                return listOf(0, 8, 16).sumOf { abs((red shr it and 255) - (blue shr it and 255)) }
            }
            try {
                val normal = transmission(.9f)
                val clear = transmission(.2f)
                val solid = transmission(1f)
                assertTrue(normal > 0, "Default glass became opaque: blur=$blur, suppressed=$suppressed")
                assertTrue(clear > normal, "Opacity control stopped thinning glass: $clear / $normal")
                assertTrue(solid <= 3, "Solid preference transmits backdrop: $solid")
            } finally { scene.close() }
        }
    }

    @Test fun renderShippingRibbonWithBackdropAcrossThemesAndSizes() = onUi {
        for (palette in listOf(AppPalette.LIGHT, AppPalette.COPPER, AppPalette.COOL, AppPalette.DARK)) {
            for (blur in listOf(true, false)) for (selected in items.indices) {
                val scene = ImageComposeScene(393, 310) {
                    FolioTheme.AppTheme(palette, daylight = FolioDaylight.Neutral,
                        motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                        FolioGlassRoot(GlassCapabilities(blur, blur, blur)) {
                            Box(Modifier.fillMaxSize()) {
                                Column(Modifier.fillMaxSize().folioRoomSource().background(FolioTheme.colors.background).padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                    Text("Your library", style = FolioTheme.typography.titleLarge, color = FolioTheme.colors.onSurface)
                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        for ((label, color) in listOf("Assassin’s\nQuest" to Color(0xFF77784D), "A Wizard of\nEarthsea" to Color(0xFF587782), "Piranesi" to Color(0xFF996850))) {
                                            Box(Modifier.weight(1f).height(220.dp).background(color).padding(10.dp)) {
                                                Text(label, color = Color.White, style = FolioTheme.typography.titleSmall)
                                            }
                                        }
                                    }
                                }
                                FolioNavigationCapsule(items, selected, {}, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
                            }
                        }
                    }
                }
                try {
                    render(scene)
                    scene.render(frame++ * 100_000_000L).use {
                        File(output, "${palette.id}-${if (blur) "glass" else "fallback"}-$selected.png")
                            .writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                    }
                } finally { scene.close() }
            }
        }
    }

    private fun render(scene: ImageComposeScene) = repeat(10) {
        Snapshot.sendApplyNotifications()
        scene.render(frame++ * 100_000_000L).close()
    }
    private fun tabs(scene: ImageComposeScene) = scene.semanticsOwners
        .flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
    private fun onUi(block: () -> Unit) {
        var error: Throwable? = null
        SwingUtilities.invokeAndWait { try { block() } catch (failure: Throwable) { error = failure } }
        error?.let { throw it }
    }
}
