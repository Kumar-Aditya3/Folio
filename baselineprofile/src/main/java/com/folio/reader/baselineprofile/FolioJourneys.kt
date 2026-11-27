package com.folio.reader.baselineprofile

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exercises actual import, shelves, stats and the HTML reader; no production test entrypoint. */
object FolioJourneys {
    const val PACKAGE = "com.folio.reader"
    const val TITLE = "Folio Profile Journey"
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun enterReader(title: String = TITLE) {
        if (device.findObject(By.clazz("android.webkit.WebView")) == null) {
            // The dock's accessibility label includes the title; its visible label
            // changes after the first reading session.
            val read = device.wait(Until.findObject(By.descContains("reading $title")),15_000)
            checkNotNull(read) { "The book's reading action was not found" }.click()
        }
        check(device.wait(Until.hasObject(By.clazz("android.webkit.WebView")),30_000)) {
            "The actual HTML reader did not open"
        }
    }
    fun importFixture() {
        val context = InstrumentationRegistry.getInstrumentation().context
        val uris = (0 until 16).map { index ->
        val title = if (index == 0) TITLE else "$TITLE $index"
        val book = File(context.cacheDir,"profiles/journey-$index.epub").apply { parentFile!!.mkdirs() }
        ZipOutputStream(book.outputStream()).use { zip ->
            fun entry(path: String, text: String) {
                val bytes = text.toByteArray()
                val item = ZipEntry(path).apply {
                    time = 0L
                    if (path == "mimetype") {
                        method = ZipEntry.STORED; size = bytes.size.toLong()
                        crc = java.util.zip.CRC32().apply { update(bytes) }.value
                    }
                }
                zip.putNextEntry(item); zip.write(bytes); zip.closeEntry()
            }
            entry("mimetype","application/epub+zip")
            entry("META-INF/container.xml","""<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            entry("content.opf","""<package version="3.0" unique-identifier="id" xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">folio-profile-v1-$index</dc:identifier><dc:title>$title</dc:title><dc:creator>Folio</dc:creator><dc:language>en</dc:language></metadata><manifest><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="chapter"/></spine></package>""")
            zip.putNextEntry(ZipEntry("cover.png").apply { time = 0L }); context.assets.open("profile-cover.png").use { it.copyTo(zip) }; zip.closeEntry()
            entry("chapter.xhtml","<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>$title</title></head><body><h1>$title</h1>" +
                (1..100).joinToString("") { "<p>The garden path turned beneath the trees. We walked slowly, watching the first light cross the old stone wall. Beyond it, the morning opened into fields.</p>" } + "</body></html>")
        }
        FileProvider.getUriForFile(context,"com.folio.reader.baselineprofile.fixture",book)
        }
        val incoming = Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/epub+zip").setPackage(PACKAGE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM,ArrayList(uris))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        incoming.clipData = android.content.ClipData.newRawUri("Folio fixtures",uris.first()).apply {
            uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
        }
        context.startActivity(incoming)
        check(device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)),30_000)) { "Folio did not open" }
        check(device.wait(Until.hasObject(By.text("Import results")),30_000)) { "Fixture import did not complete" }
        val open = device.wait(Until.findObject(By.descContains("Open journey-0.epub")), 10_000)
        checkNotNull(open) { "Imported book was not listed in the receipt" }.click()
        enterReader()
        prepareDesk()
        tab("Library")
        val next = device.wait(Until.findObject(By.desc(TITLE + " 1")), 10_000)
        checkNotNull(next) { "Second fixture could not be opened" }.click()
        enterReader(TITLE + " 1")
    }

    private fun target(label: String) = device.findObject(By.desc(label)) ?: device.findObject(By.text(label))

    private fun tab(label: String) {
        val item = device.wait(Until.findObject(By.desc(label)), 5000) ?: target(label)
        checkNotNull(item) { "Navigation item $label not found" }.click()
        device.waitForIdle()
    }

    fun prepareDesk() {
        repeat(4) {
            if (target("Home") != null && target("Library") != null) {
                tab("Home")
                return
            }
            device.pressBack()
            device.waitForIdle()
        }
        error("Could not return to the Android navigation shell")
    }

    fun deskAndReaderControls() {
        val w = device.displayWidth
        val h = device.displayHeight
        val coverArrow = device.wait(Until.findObject(By.desc("Next cover")), 5_000)
            ?: device.wait(Until.findObject(By.desc("Previous cover")), 5_000)
        val y = checkNotNull(coverArrow) { "The desk needs two reading items for a shelf fling" }.visibleBounds.centerY()
        device.swipe(w * 3 / 4, y, w / 4, y, 12)
        device.swipe(w / 4, y, w * 3 / 4, y, 12)
        tab("Library")
        repeat(3) { device.swipe(w / 2, h * 3 / 4, w / 2, h / 3, 14) }
        repeat(3) { device.swipe(w / 2, h / 3, w / 2, h * 3 / 4, 14) }
        checkNotNull(device.wait(Until.findObject(By.desc(TITLE)), 10_000)).click()
        enterReader()
        val tools = device.wait(Until.findObject(By.desc("Reader tools")), 1500) ?: run {
            device.click(w / 2, h / 2)
            device.wait(Until.findObject(By.desc("Reader tools")), 5000)
        }
        checkNotNull(tools) { "Actual reader-tools control was not available" }.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
        cancelPredictiveBackIfAvailable(w, h)
    }

    /** Run the edge gesture only when the test device uses gesture navigation. */
    private fun cancelPredictiveBackIfAvailable(width: Int, height: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resources = instrumentation.context.resources
        val modeId = resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
        if (Build.VERSION.SDK_INT < 34 || modeId == 0 || resources.getInteger(modeId) != 2) return
        val started = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float) {
            val input = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action, x, height / 2f, 0)
            try {
                input.source = InputDevice.SOURCE_TOUCHSCREEN
                check(instrumentation.uiAutomation.injectInputEvent(input, true))
            } finally {
                input.recycle()
            }
        }
        send(MotionEvent.ACTION_DOWN, 1f)
        repeat(8) { step ->
            SystemClock.sleep(16)
            send(MotionEvent.ACTION_MOVE, width * (step + 1) / 54f)
        }
        send(MotionEvent.ACTION_CANCEL, width * 8f / 54f)
        device.waitForIdle()
        check(device.hasObject(By.clazz("android.webkit.WebView"))) { "Canceling Back left the reader" }
    }
    fun navigationAndReader() {
        // Return through the real reader/detail stack to the navigation shell.
        repeat(3) {
            if (device.findObject(By.desc("Library")) == null && device.findObject(By.text("Library")) == null) device.pressBack()
        }
        tab("Stats"); tab("Home"); tab("Library")
        repeat(4) { device.swipe(device.displayWidth/2,device.displayHeight*3/4,device.displayWidth/2,device.displayHeight/3,20) }
        repeat(4) { device.swipe(device.displayWidth/2,device.displayHeight/3,device.displayWidth/2,device.displayHeight*3/4,20) }
        val title = device.wait(Until.findObject(By.desc(TITLE)),10_000)
        checkNotNull(title) { "Fixture book is missing from the library" }.click()
        device.waitForIdle()
        enterReader()
        repeat(6) { device.swipe(device.displayWidth/2,device.displayHeight*3/4,device.displayWidth/2,device.displayHeight/3,24) }
    }
}
