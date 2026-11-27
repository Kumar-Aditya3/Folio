package com.folio.reader.ui.manga

import com.folio.reader.manga.ChapterNumberParser
import com.folio.reader.manga.MangaBackend
import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaChapterRepository
import com.folio.reader.manga.MangaDownload
import com.folio.reader.manga.MangaDownloadManager
import com.folio.reader.manga.MangaDownloadStatus
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaHistoryRepository
import com.folio.reader.manga.MangaRepository
import com.folio.reader.manga.MangaStatus
import com.folio.reader.manga.chapterId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

// ---------- Manga detail ----------

class MangaDetailViewModel(
    private val backend: MangaBackend,
    private val mangaRepo: MangaRepository,
    private val chapterRepo: MangaChapterRepository,
    private val historyRepo: MangaHistoryRepository,
    private val downloadManager: MangaDownloadManager?,
    private val downloadRepo: com.folio.reader.manga.MangaDownloadRepository?,
    private val categoryRepo: com.folio.reader.manga.MangaCategoryRepository,
    private val settingsRepo: com.folio.reader.database.SettingsRepository,
    private val sessionRepo: com.folio.reader.database.ReadingSessionRepository? = null,
    private val tagRepo: com.folio.reader.database.TagRepository? = null,
    private val cycleRepo: com.folio.reader.database.ReadingCycleRepository? = null,
) {
    val scope = mangaVmScope()

    val manga = MutableStateFlow<MangaEntry?>(null)
    val chapters = MutableStateFlow<List<MangaChapter>>(emptyList())
    val sessions = MutableStateFlow<List<com.folio.reader.model.ReadingSession>>(emptyList())
    val tags = MutableStateFlow<List<com.folio.reader.model.Tag>>(emptyList())
    val allTags = MutableStateFlow<List<com.folio.reader.model.Tag>>(emptyList())

    /** §11.5 item 5: completed re-read passes (cycles minus the first full read). */
    val reReads = MutableStateFlow(0)
    val refreshing = MutableStateFlow(false)
    val refreshNotice = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)
    val sortAscending = MutableStateFlow(false)
    val chapterFilter = MutableStateFlow(ChapterFilter.ALL)

    /** Live download state per chapter id (queued / downloading with progress / done). */
    val downloadStates: kotlinx.coroutines.flow.StateFlow<Map<String, com.folio.reader.manga.MangaDownload>> =
        downloadRepo?.observeQueue()
            ?.combine(manga) { list, current ->
                list.filter { it.mangaId == current?.id }.associateBy { it.chapterId }
            }
            ?.stateIn(scope, SharingStarted.Lazily, emptyMap())
            ?: MutableStateFlow(emptyMap())

    fun applyFilter(list: List<MangaChapter>): List<MangaChapter> =
        filterChapters(list, chapterFilter.value)

    fun setChapterFilter(f: ChapterFilter) {
        if (chapterFilter.value != f) clearChapterSelection()
        chapterFilter.value = f
        val id = manga.value?.id ?: return
        scope.launch { settingsRepo.setRaw("$KEY_CHAPTER_FILTER.$id", f.name) }
    }

    fun toggleSort() {
        sortAscending.value = !sortAscending.value
        val id = manga.value?.id ?: return
        scope.launch { settingsRepo.setRaw("$KEY_CHAPTER_SORT.$id", if (sortAscending.value) "ASC" else "DESC") }
    }

    /**
     * Reconciles re-read cycles after a read-state change (bootstrap only — detail
     * actions never close a pass) and refreshes the surfaced count.
     */
    private fun refreshCycles(mangaId: String) {
        val repo = cycleRepo ?: return
        scope.launch {
            runCatching { reconcileMangaReadingCycle(mangaId, chapterRepo, repo) }
            runCatching {
                reReads.value = (repo.getCyclesForBook(mangaId).count { it.isCompleted } - 1)
                    .coerceAtLeast(0)
            }
        }
    }

    fun open(mangaId: String) {
        scope.launch {
            manga.value = mangaRepo.get(mangaId)
            chapters.value = chapterRepo.getChapters(mangaId)
            refreshCycles(mangaId)
            // The chapter filter is per-manga only: this manga's saved choice, or all
            // chapters. It is deliberately NOT driven by the library-wide "Downloaded"
            // quick-filter — that coupling forced every opened manga (including a
            // source-browse result with nothing downloaded) into an empty
            // "Downloaded only" list and overrode the user's own per-manga choice.
            val savedFilter = settingsRepo.getRaw("$KEY_CHAPTER_FILTER.$mangaId")
            chapterFilter.value = savedFilter
                ?.let { name -> ChapterFilter.entries.firstOrNull { it.name == name } }
                ?: ChapterFilter.ALL
            val savedSort = settingsRepo.getRaw("$KEY_CHAPTER_SORT.$mangaId")
            sortAscending.value = savedSort == "ASC"
            if (manga.value?.initialized != true || chapters.value.isEmpty()) {
                refresh()
            }
        }
        scope.launch { categoryRepo.observeCategoriesFor(mangaId).collect { myCategoryIds.value = it } }
        scope.launch {
            val repo = sessionRepo ?: return@launch
            repo.getSessionsForBook(mangaId).collect { sessions.value = it }
        }
        scope.launch {
            val repo = tagRepo ?: return@launch
            repo.getAllTags().collect { allTags.value = it }
        }
        scope.launch {
            val repo = tagRepo ?: return@launch
            tags.value = repo.getTagsForManga(mangaId)
        }
    }

    val allCategories = categoryRepo.observeCategories()
        .stateIn(scope, SharingStarted.Lazily, emptyList())
    val myCategoryIds = MutableStateFlow<Set<String>?>(null)

    suspend fun setCategories(ids: Set<String>, addToLibrary: Boolean = false) {
        val id = requireNotNull(manga.value) { "Comic is not loaded." }.id
        val target = ids.ifEmpty {
            setOf(requireNotNull(categoryRepo.defaultCategory()) { "No default category is available." }.id)
        }
        categoryRepo.assign(id, target, addToLibrary = addToLibrary)
        manga.value = mangaRepo.get(id)
        myCategoryIds.value = categoryRepo.categoriesFor(id)
    }

    suspend fun createCategory(name: String): String? =
        categoryRepo.getCategoryByName(name)?.id ?: categoryRepo.create(name).id

    /** Diffs the picker's selection against current links, mirroring the book detail flow. */
    fun updateMangaTags(selected: Set<String>) {
        val id = manga.value?.id ?: return
        val repo = tagRepo ?: return
        scope.launch {
            val current = repo.getTagsForManga(id).map { it.id }.toSet()
            (current - selected).forEach { repo.removeTagFromManga(id, it) }
            (selected - current).forEach { repo.addTagToManga(id, it) }
            tags.value = repo.getTagsForManga(id)
        }
    }

    fun refresh() {
        scope.launch {
            val m = manga.value ?: return@launch
            refreshing.value = true
            error.value = null
            refreshNotice.value = null
            val oldIds = chapters.value.map { it.id }.toSet()
            try {
                backend.restoreMangaMetadata(m)
                // Metadata and chapters may come from different endpoints. A failed
                // description/cover request must not hide otherwise readable chapters.
                val detailResult = try {
                    Result.success(backend.fetchMangaDetail(m.sourceId, m.url))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                val refs = backend.fetchChapterList(m.sourceId, m.url)
                if (refs.isEmpty()) {
                    detailResult.exceptionOrNull()?.let { throw it }
                    if (chapters.value.isNotEmpty()) {
                        throw IllegalStateException("The source returned no chapters")
                    }
                }
                val detail = detailResult.getOrNull() ?: com.folio.reader.manga.MangaDetail(
                    url = m.url, title = m.title,
                )
                val mapped = refs.mapIndexed { index, ref ->
                    MangaChapter(
                        id = chapterId(m.id, ref.url),
                        mangaId = m.id,
                        url = ref.url,
                        name = ref.name,
                        scanlator = ref.scanlator,
                        chapterNumber =
                            if (ref.chapterNumber >= 0f) ref.chapterNumber
                            else ChapterNumberParser.parse(ref.name),
                        dateUpload = ref.dateUpload,
                        sortOrder = index,
                        sourceMemo = ref.sourceMemo,
                    )
                }
                chapterRepo.replaceChapters(m.id, mapped)
                val updated = m.copy(
                    title = detail.title.ifBlank { m.title },
                    author = detail.author ?: m.author,
                    artist = detail.artist ?: m.artist,
                    description = detail.description ?: m.description,
                    genres = detail.genres.ifEmpty { m.genres },
                    status = if (detail.status == MangaStatus.UNKNOWN) m.status else detail.status,
                    thumbnailUrl = detail.thumbnailUrl ?: m.thumbnailUrl,
                    sourceMemo = if (detailResult.isSuccess) detail.sourceMemo else m.sourceMemo,
                    initialized = detailResult.isSuccess,
                    updatedAt = Clock.System.now(),
                )
                mangaRepo.upsert(updated, preserveLibraryState = true)
                manga.value = mangaRepo.get(m.id)
                chapters.value = chapterRepo.getChapters(m.id)
                val newCount = chapters.value.count { it.id !in oldIds }
                refreshNotice.value = if (detailResult.isFailure) {
                    "Chapters loaded. Comic details could not refresh: ${detailResult.exceptionOrNull()?.message}"
                } else if (newCount > 0) "$newCount new chapters" else "Already up to date"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("MangaDetail refresh failed: " + e.stackTraceToString())
                if (chapters.value.isEmpty()) {
                    error.value = e.message ?: "Failed to load this comic"
                } else {
                    refreshNotice.value = "Could not refresh: ${e.message ?: "source unavailable"}. Showing saved chapters."
                }
            } finally {
                refreshing.value = false
            }
        }
    }

    fun toggleInLibrary() {
        scope.launch {
            val m = manga.value ?: return@launch
            mangaRepo.setInLibrary(m.id, !m.inLibrary)
            val updated = mangaRepo.get(m.id) ?: return@launch
            manga.value = updated
            // Adding to the library always lands on a real shelf (Main by default).
            if (updated.inLibrary) categoryRepo.ensureMembership(updated.id)
        }
    }

    fun reflectRemovedFromLibrary() {
        manga.value = manga.value?.copy(inLibrary = false, updatedAt = Clock.System.now())
    }

    fun toggleRead(chapter: MangaChapter) {
        scope.launch {
            chapterRepo.markRead(listOf(chapter.id), !chapter.read)
            chapters.value = chapterRepo.getChapters(chapter.mangaId)
            refreshCycles(chapter.mangaId)
        }
    }

    /** Marks the whole series read or unread in one action (detail overflow menu). */
    fun markAllRead(read: Boolean) {
        scope.launch {
            val id = manga.value?.id ?: return@launch
            chapterRepo.markAllReadForManga(id, read)
            chapters.value = chapterRepo.getChapters(id)
            refreshCycles(id)
        }
    }

    fun selectShownChapters(shown: List<MangaChapter>) {
        selectedChapterIds.value = shown.mapTo(mutableSetOf()) { it.id }
        chapterSelectionMode.value = selectedChapterIds.value.isNotEmpty()
    }

    fun markPreviousAsRead(chapter: MangaChapter) {
        scope.launch {
            val all = chapterRepo.getChapters(chapter.mangaId)
            // "Previous" is story order (chapter numbers, recovered from titles when
            // the source leaves them unset); the display sort only arranges the list.
            val previous = all.filter { STORY_ORDER.compare(it, chapter) < 0 }
            chapterRepo.markRead(previous.map { it.id }, true)
            chapters.value = chapterRepo.getChapters(chapter.mangaId)
            refreshCycles(chapter.mangaId)
        }
    }

    fun toggleBookmark(chapter: MangaChapter) {
        scope.launch {
            chapterRepo.setBookmarked(chapter.id, !chapter.bookmarked)
            chapters.value = chapterRepo.getChapters(chapter.mangaId)
        }
    }

    fun download(chapter: MangaChapter) {
        val manager = downloadManager ?: return
        scope.launch { manager.queueChapter(chapter.mangaId, chapter) }
    }

    fun retryDownload(chapter: MangaChapter) {
        val repo = downloadRepo ?: return
        scope.launch {
            val failed = repo.observeQueue().first().firstOrNull { it.chapterId == chapter.id }
            if (failed?.status == MangaDownloadStatus.ERROR) repo.update(failed.copy(status = MangaDownloadStatus.QUEUED, error = null))
        }
    }

    /** Removes confirmed queue entries and partial files, never a completed copy. */
    fun cancelDownloads(confirmedIds: Set<String>) {
        val manager = downloadManager ?: return
        val id = manga.value?.id ?: return
        scope.launch {
            downloadRepo?.observeQueue()?.first().orEmpty()
                .filter { it.id in confirmedIds && it.mangaId == id && it.status != MangaDownloadStatus.DOWNLOADED }
                .forEach { manager.cancel(it.id) }
        }
    }

    // ---------- Chapter multi-select bulk actions ----------

    val selectedChapterIds = MutableStateFlow<Set<String>>(emptySet())
    val chapterSelectionMode = MutableStateFlow(false)

    fun toggleChapterSelection(chapterId: String) {
        val next = if (chapterId in selectedChapterIds.value) selectedChapterIds.value - chapterId else selectedChapterIds.value + chapterId
        selectedChapterIds.value = next
        chapterSelectionMode.value = next.isNotEmpty()
    }

    fun clearChapterSelection() {
        selectedChapterIds.value = emptySet()
        chapterSelectionMode.value = false
    }

    fun bulkMarkRead(read: Boolean, shownSelection: Set<String>) {
        val ids = shownSelection.toList()
        val mangaId = manga.value?.id ?: return
        scope.launch {
            chapterRepo.markRead(ids, read)
            chapters.value = chapterRepo.getChapters(mangaId)
            refreshCycles(mangaId)
            clearChapterSelection()
        }
    }

    fun bulkDownload(shownSelection: Set<String>) {
        val manager = downloadManager ?: return
        val sel = chapters.value.filter { it.id in shownSelection }
        scope.launch {
            sel.sortedWith(STORY_ORDER).forEach {
                manager.queueChapter(it.mangaId, it)
            }
            clearChapterSelection()
        }
    }

    fun deleteDownloads(confirmedIds: Set<String>) {
        val manager = downloadManager ?: return
        val m = manga.value?.takeUnless { it.isLocal } ?: return
        val sel = chapters.value.filter { it.mangaId == m.id && it.id in confirmedIds }
        if (sel.isEmpty()) return
        scope.launch {
            try {
                val queue = downloadRepo?.observeQueue()?.first().orEmpty().associateBy { it.chapterId }
                sel.filter { it.hasOfflineCopy(queue[it.id]) }.forEach { chapter ->
                    manager.deleteChapterDownload(m.id, chapter.id)
                    chapterRepo.setDownloadedPages(chapter.id, 0)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                refreshNotice.value = "Could not remove all requested offline files."
            } finally {
                chapters.value = chapterRepo.getChapters(m.id)
                clearChapterSelection()
            }
        }
    }

    fun downloadUnread() {
        val manager = downloadManager ?: return
        scope.launch {
            chapters.value
                .filter { !it.read }
                .sortedWith(STORY_ORDER)
                .forEach { chapter ->
                    manager.queueChapter(chapter.mangaId, chapter)
                }
        }
    }

    /**
     * Continue = the first unread chapter in STORY order across the whole series,
     * regardless of list filters; else the first chapter. Story order comes from chapter numbers
     * (recovered from titles when the source leaves them unset), so it holds even
     * for sources that list chapters newest-first; the display sort toggle only
     * arranges the chapter list and never changes which chapter comes next.
     */
    suspend fun nextChapterToRead(): MangaChapter? {
        val id = manga.value?.id ?: return null
        val all = chapterRepo.getChapters(id)
        if (all.isEmpty()) return null
        val pool = all.sortedWith(STORY_ORDER)
        return pool.firstOrNull { !it.read } ?: pool.firstOrNull()
    }

    fun recordHistory(chapterId: String?) {
        val m = manga.value ?: return
        scope.launch {
            val name = chapterId?.let { chapterRepo.getChapter(it)?.name }
            historyRepo.record(
                mangaId = m.id,
                chapterId = chapterId,
                title = m.title,
                coverUrl = m.thumbnailUrl,
                coverPath = m.coverPath,
                sourceName = m.sourceName,
                chapterName = name,
            )
        }
    }
}

/** Finished copies are removable; an active transfer has its own cancel action. */
internal fun MangaChapter.hasOfflineCopy(download: MangaDownload?): Boolean = when (download?.status) {
    MangaDownloadStatus.DOWNLOADED -> true
    MangaDownloadStatus.QUEUED, MangaDownloadStatus.DOWNLOADING, MangaDownloadStatus.ERROR -> false
    null -> downloadedPages > 0
}
