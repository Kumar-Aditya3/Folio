package com.folio.reader.surfaces

import android.graphics.Bitmap
import android.graphics.Canvas
import android.app.NotificationManager
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.R
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadingWidgetRenderTest {
    @Test fun widgetDataLoadsFromTheActualLibraryAndStatisticsPipeline() = kotlinx.coroutines.runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val graph = (context.applicationContext as com.folio.reader.FolioApplication).graph
        val snapshot = kotlinx.coroutines.withTimeout(30_000) { graph.readingSurfaceSnapshot() }
        assertEquals(graph.settingsRepository.getGlobalSettings().dailyGoalMinutes, snapshot.goal)
        assertEquals(graph.settingsRepository.getGlobalSettings().widgetOpacity.coerceIn(.1f, 1f), snapshot.glassOpacity, .001f)
        assertEquals(7, snapshot.week.size)
        assertTrue(snapshot.minutes >= 0)
        snapshot.entry?.let { entry ->
            when (entry.kind) {
                "book" -> assertNotNull(graph.bookRepository.getBook(entry.id))
                "document" -> assertNotNull(graph.documentRepository.getDocument(entry.id))
                "manga" -> assertNotNull(graph.mangaRepository.get(entry.id))
                else -> fail("Unknown reading destination")
            }
        }
        snapshot.listening?.let {
            assertNotNull(graph.bookRepository.getBook(it.id))
            assertTrue(it.progress in 0..100)
        }
    }

    @Test fun notificationsUseDistinctChannelsPrivateContentAndDirectActions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        org.junit.Assume.assumeTrue("Enable notifications in the test profile to exercise delivery", ReadingNotifications.allowed(context))
        val manager = context.getSystemService(NotificationManager::class.java)
        try {
            val data = ReadingSurfaceSnapshot(null, 24, 60, emptyList(), 0xFFB3C6D5.toInt(), 0xFF1B2029.toInt(), 0xFFF1EFE8.toInt())
            assertTrue(ReadingNotifications.remind(context, data))
            com.folio.reader.work.MangaUpdateNotifier.showUpdateSummary(context, 3, 1, listOf("A story · 3 waiting"), "fixture")
            com.folio.reader.work.MangaUpdateNotifier.showUpdateSummary(context, 4, 1, listOf("A story · 4 waiting"), "fixture")
            ReadingNotifications.downloadsFinished(context, 2, 1)
            var active = manager.activeNotifications.filter { it.id in setOf(4711, 4714, 4715) }
            repeat(20) {
                if (active.size < 3) {
                    Thread.sleep(50)
                    active = manager.activeNotifications.filter { it.id in setOf(4711, 4714, 4715) }
                }
            }
            assertEquals(3, active.size)
            assertEquals("Open comic", active.single { it.id == 4711 }.notification.actions.single().title.toString())
            assertEquals("Open Library", active.single { it.id == 4714 }.notification.actions.single().title.toString())
            active.forEach {
                assertEquals(android.app.Notification.VISIBILITY_PRIVATE, it.notification.visibility)
                assertNotNull(it.notification.contentIntent)
                assertTrue(it.notification.actions.isNotEmpty())
            }
            if (Build.VERSION.SDK_INT >= 26) {
                assertEquals(3, active.map { it.notification.channelId }.toSet().size)
                assertEquals("Comic updates", manager.getNotificationChannel("manga_updates").name.toString())
                assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("reading_ritual").importance)
                assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("download_results").importance)
            }
        } finally {
            listOf(4711, 4714, 4715).forEach { manager.cancel(it) }
        }
    }

    @Test fun realLauncherLayoutsInflateAndRenderInLightDarkAndCompactSizes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val folder = File(context.getExternalFilesDir(null) ?: context.filesDir, "widget-modern-review").apply { mkdirs() }
        val coverFile = File(folder, "specimen-cover.png")
        val cover = Bitmap.createBitmap(144, 208, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        Canvas(cover).apply {
            drawColor(0xFF202F39.toInt())
            paint.color = 0xFFB9C7B9.toInt(); drawCircle(112f, 56f, 54f, paint)
            paint.color = 0xFF304752.toInt(); drawCircle(131f, 40f, 52f, paint)
            paint.color = 0xFFE5D5B7.toInt(); paint.textSize = 16f; paint.typeface = android.graphics.Typeface.create("serif", 0)
            drawText("THE SHAPE", 12f, 135f, paint); drawText("OF QUIET", 12f, 157f, paint); drawText("THINGS", 12f, 179f, paint)
        }
        coverFile.outputStream().use { cover.compress(Bitmap.CompressFormat.PNG, 100, it) }; cover.recycle()
        instrumentation.runOnMainSync {
            for (light in listOf(false, true)) for (scale in listOf(1f, 1.35f)) for (kind in FolioWidgetKind.entries) for (width in listOf(180, 340)) for (height in if (kind == FolioWidgetKind.Audiobook) listOf(112, 132, 184, 220) else listOf(156, 184)) {
                val themed = context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply { fontScale = scale })
                val data = ReadingSurfaceSnapshot(ResumeEntry("book", "fixture", "The Shape of Quiet Things", "A place to return to", coverFile.absolutePath, 42, 1),
                    24, 60, listOf(12, 25, 0, 18, 40, 9, 24), if (light) 0xFF48645D.toInt() else 0xFFB3C6D5.toInt(),
                    if (light) 0xFFF3EFE7.toInt() else 0xFF1B2029.toInt(), if (light) 0xFF202B28.toInt() else 0xFFF1EFE8.toInt(),
                    ListeningEntry("fixture", "The Shape of Quiet Things", "A place to return to", coverFile.absolutePath,
                        "Chapter 7 · A quieter place", 42, 1.25f, com.folio.reader.narration.NarrationPhase.Paused, true))
                val parent = FrameLayout(themed)
                val view = WidgetRefreshWorker.views(themed, data, kind, width, height).apply(themed, parent)
                parent.addView(view)
                val density = context.resources.displayMetrics.density
                val w = (width * density).toInt(); val h = (height * density).toInt()
                parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                parent.layout(0, 0, w, h)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                parent.draw(Canvas(bitmap))
                File(folder, "${kind.name.lowercase()}-${if (light) "light" else "dark"}-$width-$height-$scale.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
                assertEquals(scale, view.resources.configuration.fontScale, .01f)
                assertEquals(if (kind == FolioWidgetKind.Goal) "24" else data.entry!!.title, view.findViewById<TextView>(R.id.widget_title).text.toString())
                val title = view.findViewById<TextView>(R.id.widget_title)
                val subtitle = view.findViewById<TextView>(R.id.widget_subtitle)
                assertTrue("$kind $width × $height, text $scale: title height ${title.height}, line ${title.lineHeight}", title.height >= title.lineHeight)
                assertTrue("$kind $width × $height, text $scale: subtitle height ${subtitle.height}, line ${subtitle.lineHeight}", subtitle.height >= subtitle.lineHeight)
                for (child in listOf(title, subtitle)) {
                    val rect = android.graphics.Rect(0, 0, child.width, child.height)
                    parent.offsetDescendantRectToMyCoords(child, rect)
                    assertTrue("$kind $width × $height, text $scale: text must fit the widget", rect.top >= 0 && rect.bottom <= h && child.width > 0)
                }
                if (kind == FolioWidgetKind.Reading) {
                    assertEquals("FOLIO", view.findViewById<TextView>(R.id.widget_eyebrow).text.toString())
                    assertEquals("Continue reading", view.findViewById<TextView>(R.id.widget_action).text.toString())
                    assertTrue(view.contentDescription.toString().contains("42%"))
                    val action = view.findViewById<TextView>(R.id.widget_action)
                    val actionRect = android.graphics.Rect(0, 0, action.width, action.height)
                    parent.offsetDescendantRectToMyCoords(action, actionRect)
                    assertTrue("The reading action must fit the widget", actionRect.bottom <= h && action.width > 0)
                    val coverId = if (width < 240 || height < 176) R.id.widget_cover_compact else R.id.widget_cover
                    assertEquals("Covers remain visible in the default compact widget", View.VISIBLE, view.findViewById<View>(coverId).visibility)
                }
                if (kind == FolioWidgetKind.Audiobook) {
                    assertEquals("Resume narration", view.findViewById<View>(R.id.widget_audio_toggle).contentDescription.toString())
                    for (id in listOf(R.id.widget_audio_previous, R.id.widget_audio_toggle, R.id.widget_audio_next)) {
                        val button = view.findViewById<View>(id)
                        assertTrue(button.isEnabled && button.hasOnClickListeners())
                        assertTrue(button.width >= (48 * density).toInt() && button.height >= (48 * density).toInt())
                        assertTrue("Playback targets must fit without clipping", button.left >= 0 && button.right <= (button.parent as View).width)
                        val buttonRect = android.graphics.Rect(0, 0, button.width, button.height)
                        parent.offsetDescendantRectToMyCoords(button, buttonRect)
                        assertTrue("$width × $height, text $scale: playback targets must fit vertically", buttonRect.top >= 0 && buttonRect.bottom <= h)
                    }
                }
            }
        }
        assertNotEquals(ReadingSurfaceIntents.pending(context, "book", "same-id"), ReadingSurfaceIntents.pending(context, "document", "same-id"))
        assertNotEquals(WidgetRefreshWorker.audioPending(context, "play", "first"), WidgetRefreshWorker.audioPending(context, "pause", "first"))
        assertNotEquals(WidgetRefreshWorker.audioPending(context, "play", "first"), WidgetRefreshWorker.audioPending(context, "play", "second"))
    }

    @Test fun privacyReappliesGenericTextAndClearsArtworkFromExistingLauncherViews() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val title = "Private Title"
        val author = "Private Author"
        val chapter = "Private Chapter"
        val data = ReadingSurfaceSnapshot(ResumeEntry("book", "fixture", title, author, null, 42, 1),
            24, 60, emptyList(), 0xFFB3C6D5.toInt(), 0xFF1B2029.toInt(), 0xFFF1EFE8.toInt(),
            ListeningEntry("fixture", title, author, null, chapter, 42, 1.25f,
                com.folio.reader.narration.NarrationPhase.Paused, true))
        instrumentation.runOnMainSync {
            for (width in listOf(180, 340)) {
                val parent = FrameLayout(context)
                val reading = WidgetRefreshWorker.views(context, data, FolioWidgetKind.Reading, width, 220).apply(context, parent)
                val coverId = if (width == 180) R.id.widget_cover_compact else R.id.widget_cover
                assertNotNull(reading.findViewById<ImageView>(coverId).drawable)
                WidgetRefreshWorker.views(context, data, FolioWidgetKind.Reading, width, 220, hideTitlesAndCovers = true).reapply(context, reading)
                assertEquals("Your current read", reading.findViewById<TextView>(R.id.widget_title).text.toString())
                assertEquals("Your place is saved", reading.findViewById<TextView>(R.id.widget_subtitle).text.toString())
                assertEquals(View.GONE, reading.findViewById<ImageView>(coverId).visibility)
                assertNull(reading.findViewById<ImageView>(coverId).drawable)
                assertFalse(reading.contentDescription.toString().contains("Private"))
                assertTrue(reading.hasOnClickListeners())

                val audio = WidgetRefreshWorker.views(context, data, FolioWidgetKind.Audiobook, width, 220).apply(context, parent)
                WidgetRefreshWorker.views(context, data, FolioWidgetKind.Audiobook, width, 220, hideTitlesAndCovers = true).reapply(context, audio)
                assertEquals("Your audiobook", audio.findViewById<TextView>(R.id.widget_title).text.toString())
                val attribution = audio.findViewById<TextView>(R.id.widget_audio_chapter)
                assertEquals(View.GONE, attribution.visibility)
                assertEquals("", attribution.text.toString())
                assertTrue(audio.findViewById<View>(R.id.widget_audio_toggle).hasOnClickListeners())
            }
        }
    }

    @Test fun readingWidgetLabelsComics() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val data = ReadingSurfaceSnapshot(ResumeEntry("manga", "fixture", "A story", "A. Artist", null, 42, 1),
            24, 60, emptyList(), 0xFFB3C6D5.toInt(), 0xFF1B2029.toInt(), 0xFFF1EFE8.toInt())
        instrumentation.runOnMainSync {
            val view = WidgetRefreshWorker.views(context, data, FolioWidgetKind.Reading, 340, 220)
                .apply(context, FrameLayout(context))
            assertEquals("COMICS", view.findViewById<TextView>(R.id.widget_format).text.toString())
            assertEquals("Open comic", view.findViewById<TextView>(R.id.widget_action).text.toString())
        }
    }

    @Test fun paintedWidgetPanelLetsWallpaperShowThroughAndHonorsSolidOpacity() {
        for (surface in listOf(0xFF1B2029.toInt(), 0xFFF3EFE7.toInt())) {
            val glass = WidgetArtwork.paintedPanel(0xFF799E98.toInt(), surface, 340, 124)
            val solid = WidgetArtwork.paintedPanel(0xFF799E98.toInt(), surface, 340, 124, opacity = 1f)
            try {
                assertEquals("Rounded corners must stay clear", 0, android.graphics.Color.alpha(glass.getPixel(0, 0)))
                val centerAlpha = android.graphics.Color.alpha(glass.getPixel(glass.width / 2, glass.height / 2))
                assertTrue("Translucent paint should allow wallpaper to show", centerAlpha in 170..200)
                assertEquals("Maximum opacity must remain solid", 255,
                    android.graphics.Color.alpha(solid.getPixel(solid.width / 2, solid.height / 2)))
            } finally {
                glass.recycle()
                solid.recycle()
            }
        }
    }
}
