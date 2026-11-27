package com.folio.reader.ui.manga

import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaChapterRepository
import com.folio.reader.manga.MangaDownloadManager
import com.folio.reader.manga.MangaDownloadRepository
import com.folio.reader.manga.MangaDownloadStatus
import com.folio.reader.manga.MangaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ---------- Downloads ----------

class DownloadsViewModel(
    private val downloadRepo: MangaDownloadRepository,
    private val mangaRepo: MangaRepository,
    private val chapterRepo: MangaChapterRepository,
    private val downloadManager: MangaDownloadManager,
) {
    val scope = mangaVmScope()

    val queue = downloadRepo.observeQueue()
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    val storageDescription = MutableStateFlow(downloadManager.storageDescription())

    fun refreshStorageDescription() {
        storageDescription.value = downloadManager.storageDescription()
    }

    val mangaTitles = MutableStateFlow<Map<String, String>>(emptyMap())

    val chapters = MutableStateFlow<Map<String, MangaChapter>>(emptyMap())

    init {
        scope.launch {
            mangaRepo.observeAll().collect { list ->
                mangaTitles.value = list.associate { it.id to it.title }
            }
        }
        scope.launch {
            queue.collect { q ->
                val known = chapters.value
                val ids = q.mapTo(mutableSetOf()) { it.chapterId }
                val resolved = ids.filterNot { it in known }.mapNotNull { chapterRepo.getChapter(it) }
                chapters.value = known.filterKeys { it in ids } + resolved.associateBy { it.id }
            }
        }
    }

    fun cancel(downloadId: String) {
        scope.launch {
            val item = downloadRepo.observeQueue().first().firstOrNull { it.id == downloadId } ?: return@launch
            if (item.status != MangaDownloadStatus.DOWNLOADED) downloadManager.cancel(downloadId)
        }
    }

    /** Retry from the partial files already on disk. */
    fun retry(downloadId: String) {
        scope.launch {
            val item = downloadRepo.observeQueue().first().firstOrNull { it.id == downloadId } ?: return@launch
            if (item.status == MangaDownloadStatus.ERROR) {
                downloadRepo.update(item.copy(status = MangaDownloadStatus.QUEUED, error = null))
            }
        }
    }

    fun clearFinished() {
        scope.launch { downloadRepo.clearFinished() }
    }
}
