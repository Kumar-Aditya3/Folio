package com.folio.reader

import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaNote
import com.folio.reader.model.Book
import com.folio.reader.model.ReaderPassageTarget
import com.folio.reader.model.RevisitItem
import com.folio.reader.model.RevisitType
import com.folio.reader.ui.revisit.RevisitDisplayItem
import com.folio.reader.ui.revisit.RevisitItemsViewModel
import com.folio.reader.ui.revisit.RevisitResolutionStatus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RevisitCompletionTest {
    private val book = Book("book", "A Book", epubHash = "hash", epubFileSize = 1)

    private fun marker(id: String, time: Long) = RevisitItem(id, book.id, "chapter", RevisitType.NOTE,
        "source-$id", note = "Return to $id", createdAt = Instant.fromEpochMilliseconds(time), deviceId = "test")

    private fun viewModel(store: MutableStateFlow<List<RevisitItem>>, resolve: suspend (String) -> Unit) =
        RevisitItemsViewModel(
            getUnresolvedRevisitItems = { store },
            resolveRevisitItem = resolve,
            getBook = { book },
            getChaptersForBook = { emptyList() },
            getHighlight = { null },
            getBookmark = { null },
            getNote = { null },
        )

    @Test
    fun completionRetainsTheRowAndOrderWhenTheStoreRemovesIt() = runBlocking {
        val first = marker("first", 2_000)
        val second = marker("second", 1_000)
        val store = MutableStateFlow(listOf(first, second))
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val writes = AtomicInteger()
        val vm = viewModel(store) {
            writes.incrementAndGet()
            started.complete(Unit)
            finish.await()
        }
        try {
            val item = withTimeout(5_000) { vm.unresolvedItems().first().first() }
            vm.resolveItem(item)
            vm.resolveItem(item)
            withTimeout(5_000) { started.await() }
            store.value = listOf(second)

            val saving = withTimeout(5_000) { vm.unresolvedItems().first() }
            assertEquals(listOf("first", "second"), saving.map { it.revisitItem.id })
            assertEquals(RevisitResolutionStatus.Saving, vm.resolutions.value[first.id]?.status)
            assertEquals(1, writes.get(), "Repeated taps must not enqueue duplicate completion writes")

            finish.complete(Unit)
            withTimeout(5_000) { vm.resolutions.first { it[first.id]?.status == RevisitResolutionStatus.Done } }
            val done = withTimeout(5_000) { vm.unresolvedItems().first() }
            assertEquals(listOf("first", "second"), done.map { it.revisitItem.id })
            assertEquals(first.note, done.first().note)
            assertTrue(withTimeout(5_000) { vm.unresolvedItems(RevisitType.CHAPTER).first() }.isEmpty(),
                "Retained rows still respect the marker filter")
        } finally { vm.close() }
    }

    @Test
    fun failedCompletionStaysUnresolvedAndCanBeRetried() = runBlocking {
        val marker = marker("retry", 1_000)
        val store = MutableStateFlow(listOf(marker))
        val fail = AtomicBoolean(true)
        val vm = viewModel(store) {
            if (fail.getAndSet(false)) error("Storage unavailable")
            store.value = emptyList()
        }
        try {
            val item = withTimeout(5_000) { vm.unresolvedItems().first().single() }
            vm.resolveItem(item)
            val failed = withTimeout(5_000) { vm.resolutions.first { it[marker.id]?.status == RevisitResolutionStatus.Failed } }
            assertEquals("Storage unavailable", failed[marker.id]?.error)
            assertEquals(marker.id, withTimeout(5_000) { vm.unresolvedItems().first().single().revisitItem.id })

            vm.resolveItem(item)
            val done = withTimeout(5_000) { vm.resolutions.first { it[marker.id]?.status == RevisitResolutionStatus.Done } }
            assertNull(done[marker.id]?.error)
            assertTrue(store.value.isEmpty())
        } finally { vm.close() }
    }

    @Test
    fun defaultDestinationLabelsDontPromiseAnUnwiredMangaPageJump() {
        val base = RevisitDisplayItem(marker("label", 1_000), book, chapter = null,
            sourceSnippet = "A note", note = null, readerTarget = ReaderPassageTarget(book.id, 2, "saved"))
        assertEquals("Open saved passage", base.openLabel)
        assertEquals("Open chapter", base.copy(readerTarget = ReaderPassageTarget(book.id, 2)).openLabel)
        assertEquals("Open reader", base.copy(readerTarget = ReaderPassageTarget(book.id)).openLabel)
        val manga = MangaEntry("manga", 1L, "Source", "manga", "A Series")
        assertEquals("Open series details", base.copy(book = null, manga = manga, readerTarget = null,
            locationLabel = "Chapter 2 - Page 17").openLabel)
    }

    @Test
    fun mangaNoteRetainsItsExactChapterAndZeroBasedPage() = runBlocking<Unit> {
        val manga = MangaEntry("manga", 1L, "Source", "manga", "A Series")
        val note = MangaNote("saved", manga.id, "chapter", 16, "A saved thought")
        val item = marker("manga-note", 1_000).copy(bookId = manga.id, chapterId = note.chapterId, sourceId = note.id)
        val vm = RevisitItemsViewModel(
            getUnresolvedRevisitItems = { MutableStateFlow(listOf(item)) },
            resolveRevisitItem = {}, getBook = { null }, getChaptersForBook = { emptyList() },
            getHighlight = { null }, getBookmark = { null }, getNote = { null }, getManga = { manga },
            getMangaChapters = { listOf(MangaChapter("chapter", manga.id, "/2", "Chapter 2", lastPageRead = 4)) },
            getMangaNote = { note },
        )
        try {
            val target = withTimeout(5_000) { vm.unresolvedItems().first().single() }
            assertEquals("chapter", target.mangaChapterId)
            assertEquals(16, target.mangaPageIndex)
            assertEquals("Chapter 2 \u00B7 Page 17", target.locationLabel)
        } finally { vm.close() }
    }
}
