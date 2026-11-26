package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.*
import com.folio.reader.settings.*
import com.folio.reader.ui.components.*
import com.folio.reader.ui.library.FolioSearchField
import com.folio.reader.ui.reader.ReaderNavigationPreview
import com.folio.reader.ui.settings.MaterialStudioSettings
import com.folio.reader.ui.theme.*
import kotlinx.serialization.json.Json
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MaterialStudioTest {
    @Test fun oldSettingsAndBookOverridesKeepTheFeatureOffAndGlobalEditsPreserveOtherData() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(ReaderSettings.serializer(), "{\"fontSize\":23,\"dailyGoalMinutes\":45}")
        assertFalse(old.materials.enabled)
        val enabled = old.copy(materials = MaterialPreferences(enabled = true).recipe(MaterialFinish.OPAL),
            fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to "Metaballs"))
        val roundTrip = json.decodeFromString(ReaderSettings.serializer(), json.encodeToString(ReaderSettings.serializer(), enabled))
        assertEquals(enabled, roundTrip)
        assertEquals(enabled.materials, enabled.copyWith(old.toBookSettings()).materials)
        val changed = enabled.copy(materials = enabled.materials.copy(enabled = false))
        assertEquals(setOf("materials"), enabled.diffFields(changed))
        val concurrent = enabled.copy(fontSize = 27f, dailyGoalMinutes = 75)
        val merged = concurrent.withFieldsFrom(enabled.diffFields(changed), changed)
        assertEquals(27f, merged.fontSize); assertEquals(75, merged.dailyGoalMinutes)
        assertEquals(enabled.fieldOverrides, merged.fieldOverrides)
        assertEquals(enabled.materials.copy(enabled = false), merged.materials)
        assertEquals(MaterialPreferences().normalized(), MaterialPreferences(color = Float.NaN,
            clarity = Float.POSITIVE_INFINITY, depth = Float.NaN).normalized())
    }

    @Test fun glassDyesAndRecipesKeepTheirContrastAndRemainIndependentOfThemeColors() {
        fun ratio(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + .05f) /
            (minOf(a.luminance(), b.luminance()) + .05f)
        for (palette in AppPalette.entries) for (pigment in MaterialPigment.entries) {
            val preferences = MaterialPreferences(enabled = true, pigment = pigment, color = 1f)
            val colors = folioRenderedColors(palette.colors)
            assertEquals(studioPigment(colors, preferences), studioGlassPigment(colors, preferences))
            val elements = elementColorsFor(colors)
            for (surface in listOf(elements.paper, elements.reference, elements.chrome, elements.inset)) {
                assertTrue(ratio(elements.ink, surface) >= 4.49f, "${palette.id}/$pigment ink contrast")
            }
        }
        val off = MaterialPreferences()
        assertEquals(opticalRecipe(OpticalProfile.CONTROL), opticalRecipe(OpticalProfile.CONTROL, off))
        val clear = off.copy(enabled = true).recipe(MaterialFinish.CRYSTAL)
        val opal = clear.recipe(MaterialFinish.OPAL)
        assertTrue(opticalRecipe(OpticalProfile.CONTROL, clear).diffusion < opticalRecipe(OpticalProfile.CONTROL, opal).diffusion)
        assertTrue(materialEdgeAbsorption(.9f, .8f) > materialEdgeAbsorption(.1f, .8f))
        assertEquals(0f, materialEdgeAbsorption(.8f, 0f))
        assertTrue(materialAdaptiveVeil(.9f, .8f) > materialAdaptiveVeil(.1f, .8f))
        assertEquals(16f, materialInsetCorner(28f, 12f))
        assertEquals(110, materialMotionDuration(220, 2f))
        assertEquals(440, materialMotionDuration(220, .5f))
        assertEquals(0, materialMotionDuration(220, 0f))
        val base = folioRenderedColors(AppPalette.DARK.colors)
        val jade = studioGlassPigment(base, MaterialPreferences(enabled = true, pigment = MaterialPigment.JADE, color = 1f))
        val plum = studioGlassPigment(base, MaterialPreferences(enabled = true, pigment = MaterialPigment.PLUM, color = 1f))
        assertNotEquals(jade, plum)
    }

    @Test fun coverQuadrantsProduceLocalReflectionsAndDetailWithoutGlobalColorBleed() {
        val red = 0xffff0000.toInt(); val blue = 0xff0000ff.toInt()
        val green = 0xff00ff00.toInt(); val white = 0xffffffff.toInt()
        val light = requireNotNull(sampleCoverLight(intArrayOf(red, blue, green, white), 2, 2))
        assertEquals(Color.Red, light.topLeft); assertEquals(Color.Blue, light.topRight)
        assertEquals(Color.Green, light.bottomLeft); assertEquals(Color.White, light.bottomRight)
        val flat = requireNotNull(sampleCoverLight(IntArray(16) { red }, 4, 4))
        assertEquals(0f, flat.detail, .0001f); assertTrue(light.detail > .2f)
        val scene = MaterialLightScene()
        scene.emitters["cover"] = MaterialEmitter(Rect(0f, 0f, 100f, 200f), light)
        val local = scene.illumination(Rect(0f, 0f, 100f, 200f), Color.Gray)
        assertTrue(local.corners[0].red > local.corners[0].blue)
        assertTrue(local.corners[1].blue > local.corners[1].red)
        assertTrue(local.detail > 0f && local.strength > 0f)
        val distant = scene.illumination(Rect(5000f, 5000f, 5100f, 5200f), Color.Gray)
        assertEquals(List(4) { Color.Gray }, distant.corners)
        assertEquals(0f, distant.strength)
        scene.emitters.clear()
        assertEquals(0f, scene.illumination(Rect(0f, 0f, 100f, 100f), Color.Gray).strength)
    }

    @Test fun continuousPanelsStayInsideTheirBoundsAtSmallSizesAndInBothDirections() {
        for (width in listOf(12f, 48f, 320f)) for (direction in LayoutDirection.entries) {
            val original = FolioSoftShape(34.dp, 20.dp, 8.dp, 16.dp)
            val outline = StudioContinuousShape(original).createOutline(androidx.compose.ui.geometry.Size(width, 54f), direction, Density(1f))
            assertTrue(outline is androidx.compose.ui.graphics.Outline.Generic)
            val bounds = outline.path.getBounds()
            assertTrue(bounds.left >= -.01f && bounds.top >= -.01f)
            assertTrue(bounds.right <= width + .01f && bounds.bottom <= 54.01f)
        }
    }

    @Test fun coverSourcesUpdateWithoutRelayoutAndAreRemovedWhenHiddenOrDisabled() = SwingUtilities.invokeAndWait {
        val enabled = mutableStateOf(true)
        val shown = mutableStateOf(true)
        val light = mutableStateOf(CoverLight(Color.Red, .5f, .5f, .5f))
        var sourceScene: MaterialLightScene? = null
        val scene = ImageComposeScene(200, 240) {
            FolioTheme.AppTheme(AppPalette.LIGHT, materials = MaterialPreferences(enabled = enabled.value)) {
                LocalMaterialLightScene.current?.let { sourceScene = it }
                if (shown.value) Box(Modifier.size(100.dp, 160.dp).studioLightSource(light.value))
            }
        }
        val harness = Harness(scene)
        try {
            harness.settle(); val registry = requireNotNull(sourceScene)
            assertEquals(1, registry.emitters.size)
            light.value = light.value.copy(topRight = Color.Blue)
            harness.settle(); assertEquals(Color.Blue, registry.emitters.values.single().light.topRight)
            shown.value = false; harness.settle(); assertTrue(registry.emitters.isEmpty())
            shown.value = true; harness.settle(); assertEquals(1, registry.emitters.size)
            enabled.value = false; harness.settle(); assertTrue(registry.emitters.isEmpty())
        } finally { scene.close() }
    }

    @Test fun switchAndWorkbenchAreUsableAtPhoneWidthsAndLargeTextAndRestoreSavedChoices() = SwingUtilities.invokeAndWait {
        fonts()
        for (width in listOf(320, 393)) for (scale in listOf(1f, 1.4f)) {
            val original = ReaderSettings(fontSize = 23f, dailyGoalMinutes = 45,
                fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to "Metaballs"),
                motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED))
            val settings = mutableStateOf(original)
            val scene = ImageComposeScene(width, 1000, density = Density(1f, scale)) {
                FolioTheme.AppTheme(AppPalette.LIGHT, motion = settings.value.motion, materials = settings.value.materials) {
                    FolioGlassRoot(GlassCapabilities(false, false, true)) {
                        Column(Modifier.fillMaxSize().background(FolioTheme.colors.background)
                            .verticalScroll(rememberScrollState()).padding(16.dp)) {
                            MaterialStudioSettings(settings.value, { settings.value = it })
                        }
                    }
                }
            }
            val harness = Harness(scene)
            try {
                harness.settle()
                fun switch() = harness.nodes().single { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }
                assertTrue(switch().boundsInRoot.top < 40f)
                click(switch()); harness.settle()
                assertTrue(settings.value.materials.enabled)
                harness.text("Appearance workbench")
                click(harness.text("Paper & opal")); harness.settle()
                assertEquals(MaterialFinish.OPAL, settings.value.materials.finish)
                click(harness.text("Library")); harness.settle()
                harness.save("workbench-$width-$scale")
                for (node in harness.nodes()) {
                    val bounds = node.boundsInRoot
                    if (bounds.width > 0 && bounds.height > 0) assertTrue(bounds.left >= -.5f && bounds.right <= width + .5f,
                        "Control overflows $width/$scale: ${node.config}")
                }
                click(switch()); harness.settle()
                assertFalse(settings.value.materials.enabled)
                assertEquals(MaterialFinish.OPAL, settings.value.materials.finish)
                assertEquals(original.fontSize, settings.value.fontSize)
                assertEquals(original.fieldOverrides, settings.value.fieldOverrides)
                assertEquals(original.dailyGoalMinutes, settings.value.dailyGoalMinutes)
            } finally { scene.close() }
        }
    }

    @Test fun searchExpandsIntoAnEditableFieldAndClosesCleanlyWithReducedMotion() = SwingUtilities.invokeAndWait {
        fonts()
        val query = mutableStateOf("")
        val scene = ImageComposeScene(393, 260) {
            FolioTheme.AppTheme(AppPalette.LIGHT, materials = MaterialPreferences(enabled = true),
                motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                FolioGlassRoot(GlassCapabilities.None) {
                    Box(Modifier.fillMaxSize().padding(16.dp)) { FolioSearchField(query.value, { query.value = it }, "Search books", Modifier.fillMaxWidth()) }
                }
            }
        }
        val harness = Harness(scene)
        try {
            harness.settle(); click(harness.text("Search books")); harness.settle()
            val field = harness.nodes().single { it.config.getOrNull(SemanticsProperties.EditableText) != null }
            assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("sea")))
            harness.settle(); assertEquals("sea", query.value)
            val close = harness.nodes().single { "Close search" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            click(close); harness.settle(); assertEquals("", query.value)
            harness.text("Search books")
        } finally { scene.close() }
    }

    @Test fun readerLensAddsPositionWithoutReplacingTheRealPassageOrReleaseAction() = SwingUtilities.invokeAndWait {
        fonts()
        for (enabled in listOf(false, true)) {
            val scene = ImageComposeScene(393, 420) {
                FolioTheme.AppTheme(AppPalette.MAGENTA, materials = MaterialPreferences(enabled = enabled),
                    motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                    FolioGlassRoot(GlassCapabilities(false, false, true)) {
                        Box(Modifier.fillMaxSize().padding(20.dp)) {
                            ReaderNavigationPreview("A chapter title", "3 / 8 · 44%", passage = "The actual passage preview.", fraction = .44f)
                        }
                    }
                }
            }
            val harness = Harness(scene)
            try {
                harness.settle()
                harness.text("The actual passage preview."); harness.text("Release to go there")
                assertEquals(enabled, harness.nodes().any { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Chapter lens" } })
                if (enabled) assertTrue(harness.nodes().any { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current == .44f })
                harness.save("chapter-lens-$enabled")
            } finally { scene.close() }
        }
    }

    private fun fonts() = UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
    private fun click(node: SemanticsNode) { assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke()) }
    private class Harness(val scene: ImageComposeScene) {
        var frame = 0L
        fun settle() { repeat(12) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() } }
        fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        fun text(value: String) = nodes().single { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == value } }
        fun save(name: String) { val out = File("build/visual-review/material-studio").apply { mkdirs() }
            scene.render(frame++ * 100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                File(out, "$name.png").writeBytes(it.bytes)
            } }
        }
    }
}
