package com.folio.reader.narration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.runtime.snapshots.Snapshot
import com.folio.reader.model.ReadingPosition
import com.folio.reader.settings.MotionPreferences
import com.folio.reader.settings.ReduceMotionMode
import com.folio.reader.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

class NarrationRenderTest {
    private class Preview(phase: VoicePackPhase, playing: Boolean, model: NarrationModel) : NarrationController {
        override val configuration = MutableStateFlow(NarrationConfiguration(model))
        override val options = MutableStateFlow(NarrationOptions(audioCache = true,prepareWhileCharging = true))
        override val storage = MutableStateFlow(NarrationStorageState(bytes = 12_000_000))
        override val pack = MutableStateFlow(VoicePackState(phase,32_000_000,model.downloadBytes))
        override val state = MutableStateFlow(if (playing) NarrationState(phase=NarrationPhase.Playing,
            bookId="fixture", title="The Secret Garden",chapterTitle="Chapter Four",passage="The path led through the garden, where the trees were beginning to turn gold.",
            position=ReadingPosition("fixture","device","chapter",0,""),followText=true) else NarrationState())
        var requestedWifiOnly: Boolean? = null
        override fun download(wifiOnly:Boolean) { requestedWifiOnly = wifiOnly }
        override fun cancelDownload() = Unit
        override fun removePack() = Unit
        override fun start(position:ReadingPosition) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun stop() = Unit
        override fun skip(forward:Boolean) = Unit
        override fun setSpeed(speed:Float) = Unit
        override fun setFollowText(follow:Boolean) = Unit
        override fun setSleepTimer(minutes:Int?,endOfChapter:Boolean) = Unit
        override fun visualActivity(bookId:String) = Unit
    }

    @OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
    @Test fun firstUseOffersTheSizedRecommendedDownloadBeforeOptionalModels() = SwingUtilities.invokeAndWait {
        val controller = Preview(VoicePackPhase.NotInstalled, false, NarrationModel.Phonon31M)
        val scene = ImageComposeScene(393, 852) {
            FolioTheme.AppTheme(AppPalette.TEAL, motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                NarrationPanel(controller, position = null)
            }
        }
        var frame = 0L
        fun render() { repeat(8) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() } }
        fun node(text: String) = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            .firstOrNull { it.config.getOrNull(SemanticsProperties.Text)?.any { label -> label.text == text } == true }
        try {
            render()
            val download = assertNotNull(node("Download recommended English voice \u00B7 65.1 MB"))
            assertTrue(node("Voice model") == null)
            assertNotNull(download.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            assertTrue(controller.requestedWifiOnly == true)
            assertNotNull(assertNotNull(node("Other voices (optional)")).config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            render()
            assertNotNull(node("Voice model"))
        } finally { scene.close() }
    }

    @OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
    @Test fun installedNarrationStartsWithTransportAndDefersModelManagement() = SwingUtilities.invokeAndWait {
        val controller = Preview(VoicePackPhase.Installed, true, NarrationModel.Phonon31M)
        val scene = ImageComposeScene(393, 852) {
            FolioTheme.AppTheme(AppPalette.TEAL, motion = MotionPreferences(reduceMotion = ReduceMotionMode.REDUCED)) {
                NarrationPanel(controller, ReadingPosition("fixture", "device", "chapter", 0, ""))
            }
        }
        var frame = 0L
        fun render() { repeat(10) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 100_000_000L).close() } }
        fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        try {
            render()
            assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Pause narration") == true })
            assertFalse(nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Voice model" } == true })
            assertFalse(nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Delivery" } == true })
            val setup = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Voice & model settings" } == true }
            assertNotNull(setup.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            render()
            assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Voice model" } == true })
        } finally { scene.close() }
    }
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun narrationFitsExistingThemeAtNarrowAndLargeTextSizes() {
        var failure:Throwable? = null
        SwingUtilities.invokeAndWait {
            try {
                val output=File("build/visual-review/narration").apply { mkdirs() }
                for (dark in listOf(false,true)) for (width in listOf(320,393))
                    for (model in NarrationModel.entries)
                    for (phase in listOf(VoicePackPhase.NotInstalled,VoicePackPhase.Downloading,VoicePackPhase.Installed)) {
                        val controller=Preview(phase,phase==VoicePackPhase.Installed,model)
                        val scene=ImageComposeScene(width,if(width==320) 4200 else 2200,density=Density(1f,if(width==320) 2f else 1f)) {
                            FolioTheme.AppTheme(palette=if(dark) AppPalette.DARK else AppPalette.LIGHT) {
                                Box(Modifier.fillMaxSize().background(FolioTheme.colors.background)) {
                                    NarrationPanel(controller,ReadingPosition("fixture","device","chapter",0,""))
                                }
                            }
                        }
                        try {
                            repeat(3) { scene.render(it*250_000_000L).close() }
                            scene.render(1_000_000_000L).use {
                                File(output,"${model.name}-${if(dark) "dark" else "light"}-$width-$phase.png").writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                            }
                            if (phase == VoicePackPhase.Installed) {
                                scene.sendPointerEvent(PointerEventType.Scroll,Offset(width/2f,500f),scrollDelta = Offset(0f,10_000f))
                                repeat(10) { scene.render(1_100_000_000L+it*100_000_000L).close() }
                                scene.render(2_200_000_000L).use {
                                    File(output,"${model.name}-${if(dark) "dark" else "light"}-$width-settings.png").writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                                }
                            }
                        } finally { scene.close() }
                    }
            } catch(error:Throwable) { failure=error }
        }
        failure?.let { throw it }
    }
}
