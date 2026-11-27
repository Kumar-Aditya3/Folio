package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.folio.reader.database.Database
import com.folio.reader.database.JdbcSettingsRepository
import com.folio.reader.platform.DesktopPlatform
import com.folio.reader.settings.*
import com.folio.reader.ui.components.*
import com.folio.reader.ui.settings.AnimationsSettingsPanel
import com.folio.reader.ui.settings.MaterialStudioSettings
import com.folio.reader.ui.settings.TransparencySettingsPanel
import com.folio.reader.ui.theme.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class AnimationControlOwnershipTest {
    private val backgrounds = MaterialBackground.entries.filter { it.fieldToken != null }
    private val still = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)

    @Test fun legacyBackgroundMigrationPreservesImplicitDefaultExplicitMyAnimationAndScopes() {
        val json = Json { ignoreUnknownKeys = true }
        fun decode(body: String) = json.decodeFromString(ReaderSettings.serializer(), body).migrateMaterialBackground()
        val implicit = decode("""{"materials":{"enabled":true},"fontSize":23}""")
        assertEquals("PrismaticLight", implicit.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
        assertEquals(23f, implicit.fontSize)
        assertEquals(1, implicit.materials.animationSettingsVersion)
        assertEquals(MaterialBackground.EXISTING, implicit.materials.background)
        assertEquals(implicit, implicit.migrateMaterialBackground())
        val existing = decode("""{"materials":{"enabled":true,"background":"EXISTING"},"fieldOverrides":{"__global_field__":"Swirl"}}""")
        assertEquals("Swirl", existing.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
        val eclipse = decode("""{"materials":{"enabled":true,"background":"ECLIPSE"},"fieldOverrides":{"__global_field__":"Swirl","paper":"PLAIN"}}""")
        assertEquals("Eclipse", eclipse.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
        assertEquals("PLAIN", eclipse.fieldOverrides["paper"])
        assertEquals(FolioFieldChoice.Plain, folioFieldChoiceFor("paper", eclipse.fieldOverrides))
        val disabled = decode("""{"materials":{"enabled":false,"background":"ECLIPSE"},"fieldOverrides":{"__global_field__":"Swirl"}}""")
        assertEquals("Swirl", disabled.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
        val current = ReaderSettings(materials = MaterialPreferences(enabled = true, animationSettingsVersion = 1),
            fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to FOLIO_FIELD_PLAIN))
        assertEquals(current, current.migrateMaterialBackground())
    }

    @Test fun databaseReadsWritesAndMergeUseTheCanonicalAnimationSetting() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("folio-animation-owner-").toFile()
        val database = Database(DesktopPlatform(root).fileSystem.getDatabasePath())
        try {
            val repo = JdbcSettingsRepository(database)
            val installDefaults = ReaderSettings(appThemeId = ThemePack.PAPER_INK.lightAppPaletteId, minimalLiquidGlass = true)
            val androidRepo = JdbcSettingsRepository(database, installDefaults)
            assertEquals(installDefaults, androidRepo.getGlobalSettings())
            assertEquals(ReaderSettings(), repo.getGlobalSettings())
            val initialEdit = androidRepo.mergeGlobalSettings { it.copy(dailyGoalMinutes = 25) }
            assertEquals(installDefaults.copy(dailyGoalMinutes = 25), initialEdit)
            repo.setRaw("global_reader_settings", """{"materials":{"enabled":true,"background":"ECLIPSE"},"dailyGoalMinutes":45}""")
            val restored = repo.getGlobalSettings()
            assertEquals(restored, androidRepo.getGlobalSettings(), "Use legacy defaults for omitted fields in saved rows")
            assertEquals("Eclipse", restored.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
            val edited = repo.mergeGlobalSettings { it.copy(materials = it.materials.copy(color = .2f)) }
            assertEquals(45, edited.dailyGoalMinutes)
            val reopened = JdbcSettingsRepository(database).getGlobalSettings()
            assertEquals(edited, reopened)
            assertEquals(1, reopened.materials.animationSettingsVersion)
            assertEquals(MaterialBackground.EXISTING, reopened.materials.background)
            val plain = repo.mergeGlobalSettings { it.copy(fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to FOLIO_FIELD_PLAIN)) }
            assertEquals(FolioFieldChoice.Plain, folioFieldChoiceFor("paper", plain.fieldOverrides))
            assertEquals(plain, repo.getGlobalSettings())
        } finally {
            database.close()
            val target = root.canonicalFile
            check(target.parentFile == File(System.getProperty("java.io.tmpdir")).canonicalFile && target.name.startsWith("folio-animation-owner-"))
            target.deleteRecursively()
        }
    }

    @Test fun allNewFieldsResolveThroughTheNormalGlobalAndPerThemeChoices() {
        for (background in backgrounds) for (pack in ThemePack.ALL) {
            val token = requireNotNull(background.fieldToken)
            val kind = FolioFieldKind.valueOf(token)
            assertEquals(background, kind.materialBackground())
            assertEquals(FolioFieldChoice.Animated(kind), folioFieldChoiceFor(pack.id, mapOf(FOLIO_FIELD_GLOBAL_KEY to token)))
            assertEquals(FolioFieldChoice.Animated(FolioFieldKind.Swirl), folioFieldChoiceFor(pack.id,
                mapOf(FOLIO_FIELD_GLOBAL_KEY to token, pack.id to "Swirl")))
        }
    }

    @Test fun changingGlassTintNeverChangesTheThemePaletteOrOutsideBackgroundPixels() = SwingUtilities.invokeAndWait {
        fonts()
        for (palette in listOf(AppPalette.LIGHT, AppPalette.MAGENTA)) {
            val prefs = mutableStateOf(MaterialPreferences(enabled = true, color = 0f, animationSettingsVersion = 1))
            var colors: FolioColors? = null
            val scene = ImageComposeScene(320, 420) {
                FolioTheme.AppTheme(palette, materials = prefs.value, motion = still, daylight = FolioDaylight.Neutral,
                    fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to "PrismaticLight")) {
                    colors = FolioTheme.colors
                    FolioGlassRoot(GlassCapabilities(true, false, true)) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.matchParentSize().folioRoomSource()) { FolioThemeBackground(Modifier.fillMaxSize()) }
                            Box(Modifier.offset(45.dp, 145.dp).size(230.dp, 105.dp)
                                .folioVeil(RoundedCornerShape(24.dp), castShadow = false))
                        }
                    }
                }
            }
            val capture = Capture(scene)
            try {
                val first = capture.image()
                assertEquals(folioRenderedColors(palette.colors), colors)
                prefs.value = prefs.value.copy(color = 1f, pigment = MaterialPigment.JADE)
                val second = capture.image()
                assertEquals(folioRenderedColors(palette.colors), colors)
                var glassChanges = 0
                for (y in 0 until first.height) for (x in 0 until first.width) {
                    if (x !in 45 until 275 || y !in 145 until 250) assertEquals(first.getRGB(x,y), second.getRGB(x,y), "Theme/background changed at $x/$y")
                    else if (first.getRGB(x,y) != second.getRGB(x,y)) glassChanges++
                }
                assertTrue(glassChanges > 50, "Glass tint must still visibly affect glass")
            } finally { scene.close() }
        }
    }

    @Test fun navigationCapsuleAndRailDoNotGainAColoredOutlineFromGlassTint() = SwingUtilities.invokeAndWait {
        fonts()
        val items = listOf(FolioNavigationItem("home", Icons.Filled.Home, "Home"),
            FolioNavigationItem("library", Icons.Filled.Book, "Library"), FolioNavigationItem("settings", Icons.Filled.Settings, "Settings"))
        for (rail in listOf(false, true)) for (optical in listOf(false, true)) {
            val prefs = mutableStateOf(MaterialPreferences(enabled = true, color = 0f, animationSettingsVersion = 1))
            val scene = ImageComposeScene(if (rail) 180 else 380, if (rail) 420 else 140) {
                FolioTheme.AppTheme(AppPalette.MAGENTA, materials = prefs.value, motion = still, daylight = FolioDaylight.Neutral) {
                    FolioGlassRoot(GlassCapabilities(optical, false, true)) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.matchParentSize().folioRoomSource().background(FolioTheme.colors.background))
                            Box(Modifier.fillMaxSize().padding(16.dp)) {
                                if (rail) FolioNavigationRail(items, 1, {}) else FolioNavigationCapsule(items, 1, {})
                            }
                        }
                    }
                }
            }
            val capture = Capture(scene)
            try {
                val first = capture.image()
                prefs.value = prefs.value.copy(color = 1f, pigment = MaterialPigment.PLUM)
                val second = capture.image()
                for (y in 0 until first.height) for (x in 0 until first.width) assertEquals(first.getRGB(x,y), second.getRGB(x,y), "Navigation tint border at $x/$y")
                capture.save((if (rail) "rail-neutral-edge" else "nav-neutral-edge") + "-$optical")
            } finally { scene.close() }
        }
    }

    @Test fun animationPickerShowsAndSavesTheNewFieldsWithOpticalMaterialsOff() = SwingUtilities.invokeAndWait {
        fonts()
        for (background in backgrounds) {
            val kind = FolioFieldKind.valueOf(requireNotNull(background.fieldToken))
            val settings = mutableStateOf(ReaderSettings(motion = still,
                fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to kind.name)))
            val scene = ImageComposeScene(393, 850) {
                FolioTheme.AppTheme(AppPalette.LIGHT, motion = still, materials = settings.value.materials, daylight = FolioDaylight.Neutral) {
                    FolioGlassRoot(GlassCapabilities.None) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                            AnimationsSettingsPanel(settings.value, { settings.value = it })
                        }
                    }
                }
            }
            val capture = Capture(scene)
            try {
                capture.image()
                val nodes = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                val selected = nodes.single { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                    it.config.getOrNull(SemanticsProperties.Selected) == true &&
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == kind.displayName() } }
                assertTrue(selected.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == kind.displayName() })
                assertTrue(selected.boundsInRoot.bottom < 650f)
                val next = nodes.first { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                    it.config.getOrNull(SemanticsProperties.Selected) == false &&
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text ->
                        text.text == "Default" || text.text == "Plain" || FolioFieldKind.entries.any { it.displayName() == text.text }
                    } }
                assertTrue(next.config[SemanticsActions.OnClick].action!!.invoke())
                capture.image()
                assertNotEquals(kind.name, settings.value.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
                assertFalse(settings.value.materials.enabled)
                capture.save("picker-${kind.name}")
            } finally { scene.close() }
        }
    }

    @Test fun androidMaterialAndMotionChoicesRemainIndependentAtLargeType() = SwingUtilities.invokeAndWait {
        fonts()
        val initial = ReaderSettings(appThemeId = AppPalette.PAPER_INK.id, minimalLiquidGlass = true,
            fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to "DotOrbit"))
        val prefs = mutableStateOf(initial)
        val scene = ImageComposeScene(360, 850, density = androidx.compose.ui.unit.Density(1f, 1.6f)) {
            CompositionLocalProvider(LocalFolioAndroidAppearance provides true) {
                FolioTheme.AppTheme(AppPalette.PAPER_INK, motion = prefs.value.motion, daylight = FolioDaylight.Neutral) {
                    FolioGlassRoot(GlassCapabilities.None, inFlowGlass = !prefs.value.minimalLiquidGlass) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                            TransparencySettingsPanel(prefs.value, { prefs.value = it })
                        }
                    }
                }
            }
        }
        val capture = Capture(scene)
        fun choice(label: String) = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }.single {
            it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
        try {
            capture.image()
            assertTrue(choice("Controls only").config[SemanticsProperties.Selected])
            assertTrue(choice("Follow system").config[SemanticsProperties.Selected])
            assertTrue(choice("Matte").config[SemanticsActions.OnClick].action!!.invoke())
            capture.image()
            assertTrue(choice("Reduced").config[SemanticsActions.OnClick].action!!.invoke())
            capture.image()
            assertTrue(choice("Matte").config[SemanticsProperties.Selected])
            assertTrue(choice("Reduced").config[SemanticsProperties.Selected])
            assertEquals(initial.copy(liquidGlassEffects = false, minimalLiquidGlass = false, motion = still), prefs.value)
        } finally {
            scene.close()
        }
    }

    private fun fonts() = UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
    private class Capture(val scene: ImageComposeScene) {
        var frame = 0L
        private fun bytes(): ByteArray {
            repeat(12) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
            return scene.render(frame++ * 100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use { it.bytes } }
        }
        fun image(): BufferedImage = ImageIO.read(ByteArrayInputStream(bytes()))
        fun save(name: String) { val out = File("build/visual-review/animation-ownership").apply { mkdirs() }; File(out, "$name.png").writeBytes(bytes()) }
    }
}
