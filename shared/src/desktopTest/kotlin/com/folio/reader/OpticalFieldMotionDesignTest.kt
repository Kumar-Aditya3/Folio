package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class OpticalFieldMotionDesignTest {
    private val kinds = FolioFieldKind.entries.filter { it.isOpticalField() }

    @Test fun eachFieldHasPerceptibleMovementWithinOneSecondIncludingAtPreviewSize() = SwingUtilities.invokeAndWait {
        val failures = mutableListOf<String>()
        for (palette in listOf(AppPalette.LIGHT,AppPalette.DARK,AppPalette.MAGENTA)) {
            for (kind in kinds) for (preview in listOf(false,true)) for (intensity in listOf(0f,1f)) {
                val phase = mutableFloatStateOf(0f)
                val scene = ImageComposeScene(if(preview) 150 else 240,if(preview) 56 else 480) {
                    FolioTheme.AppTheme(palette,daylight=FolioDaylight.Neutral) {
                        val atmosphere = FolioTheme.atmosphere
                        val paint = opticalFieldPaint(FolioTheme.colors,atmosphere.fieldTop,atmosphere.fieldBottom,atmosphere.pools,intensity)
                        Box(Modifier.fillMaxSize()) {
                            OpticalFieldArtwork(kind,paint,{phase.floatValue},{2.5f},.55f,1f,FolioLight.Default,preview,Modifier.fillMaxSize())
                            Box(Modifier.matchParentSize().folioRoomScrim())
                        }
                    }
                }
                var frame=0L
                fun capture(): BufferedImage {
                    repeat(4) { Snapshot.sendApplyNotifications(); scene.render(frame++*100_000_000L).close() }
                    return scene.render(frame++*100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                        ImageIO.read(ByteArrayInputStream(it.bytes))
                    } }
                }
                try {
                    val first=capture()
                    phase.floatValue=1f
                    val next=capture()
                    var changed=0
                    for(y in 0 until first.height) for(x in 0 until first.width) {
                        val a=first.getRGB(x,y);val b=next.getRGB(x,y)
                        if(listOf(0,8,16).maxOf { abs((a shr it and 255)-(b shr it and 255)) }>=6) changed++
                    }
                    val fraction=changed.toFloat()/(first.width*first.height)
                    if(fraction<.04f) failures += "${palette.id}/$kind/preview=$preview/intensity=$intensity changed $fraction"
                } finally { scene.close() }
            }
        }
        assertTrue(failures.isEmpty(),"Motion was imperceptible after one second:\n${failures.joinToString("\n")}")
    }

    @Test fun artworkStaysInsideItsViewport() = SwingUtilities.invokeAndWait {
        for (kind in kinds) {
            val scene = ImageComposeScene(240,150) {
                FolioTheme.AppTheme(AppPalette.MAGENTA,daylight=FolioDaylight.Neutral) {
                    val atmo=FolioTheme.atmosphere
                    val paint=opticalFieldPaint(FolioTheme.colors,atmo.fieldTop,atmo.fieldBottom,atmo.pools,1f)
                    Box(Modifier.fillMaxSize().background(Color.Red)) {
                        OpticalFieldArtwork(kind,paint,{1.5f},{2f},1f,1f,FolioLight.Default,true,
                            Modifier.offset(30.dp,40.dp).size(150.dp,56.dp))
                    }
                }
            }
            try {
                repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it*100_000_000L).close() }
                scene.render(500_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                    val bitmap=ImageIO.read(ByteArrayInputStream(it.bytes))
                    for(y in 0 until bitmap.height) for(x in 0 until bitmap.width) {
                        if(x !in 30 until 180 || y !in 40 until 96)
                            assertTrue(bitmap.getRGB(x,y)==0xffff0000.toInt(),"$kind escaped its viewport at $x/$y")
                    }
                } }
            } finally { scene.close() }
        }
    }

    @Test fun exportProductionArtworkAsMovingContactSheets() = SwingUtilities.invokeAndWait {
        UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
        for(palette in listOf(AppPalette.LIGHT,AppPalette.MAGENTA)) {
            val output=File("build/visual-review/living-fields/${palette.id}").apply { mkdirs() }
            val phase=mutableFloatStateOf(0f)
            val scene=ImageComposeScene(720,400) {
                FolioTheme.AppTheme(palette,daylight=FolioDaylight.Neutral) {
                    Row(Modifier.fillMaxSize().background(FolioTheme.colors.background)) {
                        kinds.forEach { kind ->
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                Text(kind.displayName(),style=FolioTheme.typography.labelMedium,
                                    modifier=Modifier.padding(8.dp).height(28.dp),color=FolioTheme.colors.onSurface)
                                val atmosphere=FolioTheme.atmosphere
                                val paint=opticalFieldPaint(FolioTheme.colors,atmosphere.fieldTop,atmosphere.fieldBottom,atmosphere.pools,1f)
                                OpticalFieldArtwork(kind,paint,{phase.floatValue},{2.5f},1f,1f,FolioLight.Default,false,
                                    Modifier.fillMaxWidth().weight(1f))
                            }
                        }
                    }
                }
            }
            var frame=0L
            try {
                repeat(80) { index ->
                    phase.floatValue=index/10f
                    repeat(2) { Snapshot.sendApplyNotifications(); scene.render(frame++*100_000_000L).close() }
                    scene.render(frame++*100_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)!!.use {
                        File(output,"frame-${index.toString().padStart(3,'0')}.png").writeBytes(it.bytes)
                    } }
                }
            } finally { scene.close() }
        }
    }
}
