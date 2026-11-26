package com.folio.reader

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class OpticalFieldVisibilityTest {
    private val kinds = FolioFieldKind.entries.filter { it.isOpticalField() }

    private fun render(palette: AppPalette, kind: FolioFieldKind, emphasis: Float,
        intensity: Float, width: Int, height: Int, preview: Boolean = false): BufferedImage {
        val scene = ImageComposeScene(width, height) {
            FolioTheme.AppTheme(palette, daylight = FolioDaylight.Neutral,
                motion = MotionPreferences(fieldIntensity = intensity, reduceMotion = ReduceMotionMode.REDUCED)) {
                Box(Modifier.fillMaxSize()) {
                    val atmosphere = FolioTheme.atmosphere
                    FolioOpticalField(kind, atmosphere.fieldTop, atmosphere.fieldBottom, atmosphere.pools,
                        animate = false, emphasis = emphasis, modifier = Modifier.fillMaxSize(), preview = preview)
                    Box(Modifier.matchParentSize().folioRoomScrim())
                }
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 100_000_000L).close() }
            return scene.render(500_000_000L).use { image ->
                image.encodeToData(EncodedImageFormat.PNG)!!.use { ImageIO.read(ByteArrayInputStream(it.bytes)) }
            }
        } finally { scene.close() }
    }

    private fun visibleFraction(base: BufferedImage, field: BufferedImage): Float {
        var visible = 0
        for (y in 0 until base.height) for (x in 0 until base.width) {
            val a = base.getRGB(x,y); val b = field.getRGB(x,y)
            if (listOf(0,8,16).maxOf { abs((a shr it and 255) - (b shr it and 255)) } >= 8) visible++
        }
        return visible.toFloat() / (base.width * base.height)
    }

    @Test fun lowColorIntensityMustNotTurnSelectedPatternsIntoPlain() = SwingUtilities.invokeAndWait {
        val failures = mutableListOf<String>()
        val output = File("build/visual-review/field-visibility").apply { mkdirs() }
        for (palette in AppPalette.entries) for (kind in kinds) {
            val base = render(palette, kind, 0f, 0f, 180, 360)
            val field = render(palette, kind, .55f, 0f, 180, 360)
            val fraction = visibleFraction(base, field)
            if (fraction < .02f) failures += "${palette.id}/$kind: $fraction"
            val ink = folioRenderedColors(palette.colors).onSurface.luminance()
            for (y in 0 until field.height step 4) for (x in 0 until field.width step 4) {
                val ground = Color(field.getRGB(x,y)).luminance()
                val ratio = (maxOf(ink, ground) + .05f) / (minOf(ink, ground) + .05f)
                assertTrue(ratio >= 4.5f, "${palette.id}/$kind body ink falls to $ratio at $x/$y")
            }
            ImageIO.write(field, "png", File(output,"${palette.id}-${kind.name}.png"))
        }
        assertTrue(failures.isEmpty(), "Selected backgrounds disappeared at low color intensity:\n${failures.joinToString("\n")}")
    }

    @Test fun patternsMustRemainVisibleAtSettingsPreviewSize() = SwingUtilities.invokeAndWait {
        val failures = mutableListOf<String>()
        for (palette in AppPalette.entries) for (kind in kinds) {
            val base = render(palette, kind, 0f, 0f, 150, 56, preview = true)
            val field = render(palette, kind, 1f, 0f, 150, 56, preview = true)
            val fraction = visibleFraction(base, field)
            if (fraction < .02f) failures += "${palette.id}/$kind: $fraction"
        }
        assertTrue(failures.isEmpty(), "Preview patterns were effectively blank:\n${failures.joinToString("\n")}")
    }

    @Test fun zeroPigmentStillAnimatesButReducedMotionAndHiddenWindowsStopTheClock() = runBlocking {
        for ((kind, preview) in kinds.flatMap { kind -> listOf(kind to false, kind to true) }) {
            val reduced = mutableStateOf(false)
            val visible = mutableStateOf(true)
            lateinit var scene: ImageComposeScene
            SwingUtilities.invokeAndWait {
                scene = ImageComposeScene(if (preview) 150 else 180, if (preview) 56 else 360) {
                    FolioTheme.AppTheme(AppPalette.DARK, daylight = FolioDaylight.Neutral,
                        windowVisible = visible.value,
                        motion = MotionPreferences(fieldIntensity = 0f, reduceMotion =
                            if (reduced.value) ReduceMotionMode.REDUCED else ReduceMotionMode.FULL)) {
                        val atmosphere = FolioTheme.atmosphere
                        FolioOpticalField(kind, atmosphere.fieldTop, atmosphere.fieldBottom, atmosphere.pools,
                            animate = true, emphasis = .55f, modifier = Modifier.fillMaxSize(), preview = preview)
                    }
                }
            }
            var frame = 0L
            fun snapshot(): ByteArray {
                lateinit var bytes: ByteArray
                SwingUtilities.invokeAndWait {
                    repeat(4) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 50_000_000L).close() }
                    scene.render(frame++ * 50_000_000L).use { image ->
                        image.encodeToData(EncodedImageFormat.PNG)!!.use { bytes = it.bytes }
                    }
                }
                return bytes
            }
            try {
                val initial = snapshot()
                delay(350)
                assertTrue(!initial.contentEquals(snapshot()), "$kind stopped moving with zero pigment")
                reduced.value = true
                snapshot(); delay(100)
                val still = snapshot(); delay(200)
                assertTrue(still.contentEquals(snapshot()), "$kind ignored reduced motion")
                reduced.value = false; visible.value = false
                snapshot(); delay(100)
                val hidden = snapshot(); delay(200)
                assertTrue(hidden.contentEquals(snapshot()), "$kind kept ticking while hidden")
            } finally { SwingUtilities.invokeAndWait { scene.close() } }
        }
    }
}
