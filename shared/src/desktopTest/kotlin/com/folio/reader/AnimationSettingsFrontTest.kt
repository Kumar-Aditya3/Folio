package com.folio.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.components.*
import com.folio.reader.ui.settings.AnimationsSettingsPanel
import com.folio.reader.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class,InternalComposeUiApi::class)
class AnimationSettingsFrontTest {
    @Test fun animationChoiceIsVisibleBeforePaceAndAdvancedControlsAndStillSaves() = SwingUtilities.invokeAndWait {
        UiFonts.install(File(requireNotNull(javaClass.classLoader.getResource("fonts/fraunces_variable.ttf")).toURI()).parentFile)
        for(palette in listOf(AppPalette.LIGHT,AppPalette.MAGENTA)) for(fontScale in listOf(1f,1.4f)) {
            val settings=mutableStateOf(ReaderSettings(fontSize=23f,dailyGoalMinutes=45,
                fieldOverrides=mapOf(FOLIO_FIELD_GLOBAL_KEY to "Metaballs"),
                motion=MotionPreferences(reduceMotion=ReduceMotionMode.REDUCED)))
            val scene=ImageComposeScene(393,850,density=Density(1f,fontScale)) {
                FolioTheme.AppTheme(palette,daylight=FolioDaylight.Neutral,motion=settings.value.motion) {
                    FolioGlassRoot(GlassCapabilities.None) {
                        Column(Modifier.fillMaxSize().background(FolioTheme.colors.background)
                            .verticalScroll(rememberScrollState()).padding(20.dp)) {
                            AnimationsSettingsPanel(settings.value,{settings.value=it})
                        }
                    }
                }
            }
            var frame=0L
            fun settle() { repeat(12) { Snapshot.sendApplyNotifications();scene.render(frame++*100_000_000L).close() } }
            fun nodes()=scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled=true) }
            fun label(text:String)=nodes().single { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text==text } }
            try {
                settle()
                val header=label("Background animation").boundsInRoot
                val current=label("Current: Metaballs").boundsInRoot
                val pace=label("Choose a pace").boundsInRoot
                assertTrue(header.top<40f)
                assertTrue(current.top<pace.top)
                val selected=nodes().single { it.config.getOrNull(SemanticsProperties.Role)==Role.RadioButton &&
                    it.config.getOrNull(SemanticsProperties.Selected)==true &&
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == "Metaballs" } }
                assertTrue(selected.boundsInRoot.bottom<650f,"Animation type must be visible without expanding Fine-tune")
                assertTrue(selected.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text=="Metaballs" })
                val next=nodes().single { it.config.getOrNull(SemanticsProperties.Role)==Role.RadioButton &&
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text=="Voronoi" } }
                assertTrue(next.config[SemanticsActions.OnClick].action!!.invoke())
                settle()
                assertEquals("Voronoi",settings.value.fieldOverrides[FOLIO_FIELD_GLOBAL_KEY])
                assertEquals(23f,settings.value.fontSize)
                assertEquals(45,settings.value.dailyGoalMinutes)
                label("Current: Voronoi")
                val output=File("build/visual-review/animation-settings").apply { mkdirs() }
                scene.render(frame++*100_000_000L).use { image ->image.encodeToData(EncodedImageFormat.PNG)!!.use {
                    File(output,"${palette.id}-$fontScale.png").writeBytes(it.bytes)
                } }
            } finally {scene.close()}
        }
    }
}
