package com.folio.reader

import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaDownload
import com.folio.reader.manga.MangaDownloadManager
import com.folio.reader.manga.MangaDownloadRepository
import com.folio.reader.manga.MangaDownloadStatus
import com.folio.reader.manga.MangaDownloadStorage
import com.folio.reader.manga.MangaEntry
import com.folio.reader.ui.manga.ChapterFilter
import com.folio.reader.ui.manga.MangaDetailViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MangaDetailActionsTest {
    private val manga = MangaEntry("1:current", 1, "Test source", "/current", "Current series", initialized = true)
    private val chapters = MangaReaderProgressTest.FakeChapterRepo()

    @Test
    fun cancelDownloadsOnlyAffectsCurrentSeriesAndKeepsCompleted() = runBlocking {
        val rows = MangaDownloadStatus.entries.flatMap { status ->
            listOf(
                MangaDownload("current-${status.name}", manga.id, "current-${status.name}", status),
                MangaDownload("other-${status.name}", "1:other", "other-${status.name}", status),
            )
        }
        val queue = QueueRepo(rows)
        val storage = RecordingStorage()
        val vm = viewModel(queue, storage)
        try {
            vm.manga.value = manga
            // No downloadStates collector: cancellation must use the repository, not a stale UI snapshot.
            vm.cancelAllDownloads()
            withTimeout(3_000) { storage.deleted.first { it.size == 3 } }
            withTimeout(3_000) { queue.rows.first { it.size == 5 } }

            assertEquals(rows.filter { it.mangaId != manga.id || it.status == MangaDownloadStatus.DOWNLOADED }, queue.rows.value)
            assertTrue(storage.deleted.value.all { it.startsWith("1_current/") })
        } finally {
            vm.scope.cancel()
        }
    }

    @Test
    fun downloadBadgesFollowSeriesWithoutNeedingAnotherQueueEmission() = runBlocking {
        val queue = QueueRepo(listOf(
            MangaDownload("current", manga.id, "current"),
            MangaDownload("other", "1:other", "other"),
        ))
        val vm = viewModel(queue)
        try {
            vm.manga.value = manga
            withTimeout(3_000) { vm.downloadStates.first { it.keys == setOf("current") } }
            vm.manga.value = manga.copy(id = "1:other")
            val other = withTimeout(3_000) { vm.downloadStates.first { it.keys == setOf("other") } }
            assertEquals("1:other", other.getValue("other").mangaId)
        } finally {
            vm.scope.cancel()
        }
    }

    @Test
    fun continueIgnoresEmptyDownloadedAndNonemptyBookmarkFilters() = runBlocking {
        val first = MangaChapter("c1", manga.id, "/c1", "Chapter 1", chapterNumber = 1f, read = true)
        val next = MangaChapter("c2", manga.id, "/c2", "Chapter 2", chapterNumber = 2f)
        val bookmarked = MangaChapter("c3", manga.id, "/c3", "Chapter 3", chapterNumber = 3f, bookmarked = true)
        listOf(bookmarked, next, first).forEach { chapters.chapters[it.id] = it }
        val vm = viewModel()
        try {
            vm.manga.value = manga
            vm.chapters.value = chapters.getChapters(manga.id)
            vm.chapterFilter.value = ChapterFilter.DOWNLOADED
            assertTrue(vm.applyFilter(vm.chapters.value).isEmpty())
            assertEquals(next.id, vm.nextChapterToRead()?.id)
            vm.chapterFilter.value = ChapterFilter.BOOKMARKED
            assertEquals(listOf(bookmarked), vm.applyFilter(vm.chapters.value))
            assertEquals(next.id, vm.nextChapterToRead()?.id)
        } finally {
            vm.scope.cancel()
        }
    }

    private fun viewModel(queue: QueueRepo = QueueRepo(emptyList()), storage: RecordingStorage = RecordingStorage()): MangaDetailViewModel {
        val backend = MangaReaderProgressTest.FakeBackend(emptyMap())
        return MangaDetailViewModel(
            backend, MangaReaderProgressTest.FakeMangaRepo(), chapters,
            MangaReaderProgressTest.FakeHistoryRepo(), MangaDownloadManager(backend, queue, chapters, storage), queue,
            MangaReaderProgressTest.FakeCategoryRepo(), MangaReaderProgressTest.FakeSettingsRepo(),
        )
    }

    private class QueueRepo(initial: List<MangaDownload>) : MangaDownloadRepository {
        val rows = MutableStateFlow(initial)
        override fun observeQueue() = rows
        override suspend fun enqueue(download: MangaDownload) { rows.update { it + download } }
        override suspend fun update(download: MangaDownload) { rows.update { list -> list.map { if (it.id == download.id) download else it } } }
        override suspend fun remove(id: String) { rows.update { list -> list.filterNot { it.id == id } } }
        override suspend fun clearFinished() { rows.update { list -> list.filter { it.status == MangaDownloadStatus.QUEUED || it.status == MangaDownloadStatus.DOWNLOADING } } }
        override suspend fun isChapterDownloaded(chapterId: String) = rows.value.any { it.chapterId == chapterId && it.status == MangaDownloadStatus.DOWNLOADED }
    }

    private class RecordingStorage : MangaDownloadStorage {
        val deleted = MutableStateFlow<List<String>>(emptyList())
        override fun ensureDir(relativePath: String) = true
        override fun write(relativePath: String, fileName: String, bytes: ByteArray) = true
        override fun readFirst(relativePath: String, fileNamePrefix: String): ByteArray? = null
        override fun listFiles(relativePath: String) = emptyList<String>()
        override fun listSubDirs(relativePath: String) = emptyList<String>()
        override fun deleteDir(relativePath: String) { deleted.update { it + relativePath } }
        override fun describe() = "Test storage"
    }
}
