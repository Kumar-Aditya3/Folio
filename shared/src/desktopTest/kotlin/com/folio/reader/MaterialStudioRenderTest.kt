package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.folio.reader.settings.*
import com.folio.reader.ui.components.*
import com.folio.reader.ui.settings.MaterialStudioPreview
import com.folio.reader.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
class MaterialStudioRenderTest {
    private val backgrounds = MaterialBackground.entries.filter { it != MaterialBackground.EXISTING }

    @Test fun productionClocksMoveAndRespectReducedMotionHiddenWindowsAndZeroSpeed() = runBlocking {
        for (kind in backgrounds) {
            val reduced = mutableStateOf(false)
            val visible = mutableStateOf(true)
            val stopped = mutableStateOf(false)
            lateinit var scene: ImageComposeScene
            SwingUtilities.invokeAndWait {
                scene = ImageComposeScene(180, 360) {
                    FolioTheme.AppTheme(AppPalette.DARK, daylight = FolioDaylight.Neutral,
                        fieldOverrides = mapOf(FOLIO_FIELD_GLOBAL_KEY to requireNotNull(kind.fieldToken)), windowVisible = visible.value,
                        motion = MotionPreferences(fieldIntensity = 0f, fieldMotion = if (stopped.value) 0f else 1f,
                            reduceMotion = if (reduced.value) ReduceMotionMode.REDUCED else ReduceMotionMode.FULL)) {
                        FolioThemeBackground(Modifier.fillMaxSize())
                    }
                }
            }
            var frame = 0L
            fun snapshot(): ByteArray {
                lateinit var bytes: ByteArray
                SwingUtilities.invokeAndWait {
                    repeat(4) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() }
                    scene.render(frame++ * 50_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use { bytes = it.bytes } }
                }
                return bytes
            }
            try {
                val first = snapshot(); delay(350)
                assertFalse(first.contentEquals(snapshot()), "$kind clock did not animate")
                reduced.value = true; snapshot(); delay(100)
                val still = snapshot(); delay(200); assertTrue(still.contentEquals(snapshot()), "$kind ignored reduced motion")
                reduced.value = false; visible.value = false; snapshot(); delay(100)
                val hidden = snapshot(); delay(200); assertTrue(hidden.contentEquals(snapshot()), "$kind ignored window visibility")
                visible.value = true; stopped.value = true; snapshot(); delay(100)
                val zero = snapshot(); delay(200); assertTrue(zero.contentEquals(snapshot()), "$kind ignored zero speed")
            } finally { SwingUtilities.invokeAndWait { scene.close() } }
        }
    }

    @Test fun allFourBackgroundsMoveVisiblyInOneSecondAtPhoneAndPreviewSize() = SwingUtilities.invokeAndWait {
        val failures = mutableListOf<String>()
        for (palette in listOf(AppPalette.LIGHT, AppPalette.DARK, AppPalette.MAGENTA)) {
            for (kind in backgrounds) for (small in listOf(false, true)) for (intensity in listOf(0f, 1f)) {
                val seconds = mutableFloatStateOf(0f)
                val scene = ImageComposeScene(if (small) 160 else 240, if (small) 72 else 480) {
                    FolioTheme.AppTheme(palette, daylight = FolioDaylight.Neutral,
                        materials = MaterialPreferences(enabled = true, color = 1f)) {
                        val atmo = FolioTheme.atmosphere
                        val paint = studioFieldPaint(FolioTheme.colors, atmo.fieldTop, atmo.fieldBottom, atmo.pools, intensity)
                        Box(Modifier.fillMaxSize()) {
                            StudioFieldArtwork(kind, paint, { seconds.floatValue }, 1f, FolioLight.Default,
                                emphasis = if (small) 1f else .55f, modifier = Modifier.fillMaxSize())
                            if (!small) Box(Modifier.matchParentSize().folioRoomScrim())
                        }
                    }
                }
                var frame = 0L
                fun capture(): BufferedImage {
                    repeat(4) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
                    return scene.render(frame++ * 100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                        ImageIO.read(ByteArrayInputStream(it.bytes))
                    } }
                }
                try {
                    val first = capture(); seconds.floatValue = 1f; val second = capture()
                    var changed = 0
                    for (y in 0 until first.height) for (x in 0 until first.width) {
                        val a = first.getRGB(x, y); val b = second.getRGB(x, y)
                        if (listOf(0, 8, 16).maxOf { abs((a shr it and 255) - (b shr it and 255)) } >= 6) changed++
                        assertEquals(255, a ushr 24)
                    }
                    val share = changed.toFloat() / (first.width * first.height)
                    if (share < .04f) failures += "${palette.id}/$kind/small=$small/intensity=$intensity: $share"
                } finally { scene.close() }
            }
        }
        assertTrue(failures.isEmpty(), "Imperceptible one-second motion:\n${failures.joinToString("\n")}")
    }

    @Test fun exportMovingProductionBackgrounds() = SwingUtilities.invokeAndWait {
        fonts()
        for (palette in listOf(AppPalette.LIGHT, AppPalette.MAGENTA)) {
            val out = File("build/visual-review/material-studio/fields/${palette.id}").apply { mkdirs() }
            val seconds = mutableFloatStateOf(0f)
            val scene = ImageComposeScene(720, 420) {
                FolioTheme.AppTheme(palette, daylight = FolioDaylight.Neutral, materials = MaterialPreferences(enabled = true)) {
                    val atmo = FolioTheme.atmosphere
                    val paint = studioFieldPaint(FolioTheme.colors, atmo.fieldTop, atmo.fieldBottom, atmo.pools, 1f)
                    Row(Modifier.fillMaxSize().background(FolioTheme.colors.background)) {
                        backgrounds.forEach { kind -> Column(Modifier.weight(1f).fillMaxHeight()) {
                            Text(kind.label, style = FolioTheme.typography.labelMedium,
                                modifier = Modifier.height(42.dp).padding(8.dp))
                            StudioFieldArtwork(kind, paint, { seconds.floatValue }, 1f, FolioLight.Default,
                                modifier = Modifier.weight(1f).fillMaxWidth())
                        } }
                    }
                }
            }
            var frame = 0L
            try {
                repeat(48) { index ->
                    seconds.floatValue = index / 8f
                    repeat(3) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() }
                    scene.render(frame++ * 100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                        File(out, "frame-${index.toString().padStart(3, '0')}.png").writeBytes(it.bytes)
                    } }
                }
            } finally { scene.close() }
        }
    }

    @Test fun exportActualMaterialFinishesOverRegisteredArtwork() = SwingUtilities.invokeAndWait {
        fonts()
        for (palette in listOf(AppPalette.LIGHT, AppPalette.MAGENTA)) for (finish in MaterialFinish.entries) {
            val settings = ReaderSettings(appThemeId = palette.id,
                materials = MaterialPreferences(enabled = true, background = MaterialBackground.EXISTING).recipe(finish),
                motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED))
            val scene = ImageComposeScene(393, 660) {
                FolioTheme.AppTheme(palette, materials = settings.materials, motion = settings.motion) {
                    FolioGlassRoot(GlassCapabilities(true, true, true)) {
                        Column(Modifier.fillMaxSize().background(FolioTheme.colors.background).padding(16.dp)) {
                            MaterialStudioPreview(settings)
                        }
                    }
                }
            }
            try {
                repeat(20) { Snapshot.sendApplyNotifications(); scene.render(it * 100_000_000L).close() }
                val out = File("build/visual-review/material-studio").apply { mkdirs() }
                scene.render(2_100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                    File(out, "${palette.id}-${finish.name.lowercase()}.png").writeBytes(it.bytes)
                } }
            } finally { scene.close() }
        }
    }

    private fun fonts() = UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
}
