package com.folio.reader

import com.folio.reader.manga.BrowseMode
import com.folio.reader.manga.MangaBackend
import com.folio.reader.manga.MangaBrowseItem
import com.folio.reader.manga.MangaBrowsePage
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaFilter
import com.folio.reader.manga.MangaRepository
import com.folio.reader.manga.MangaSourceInfo
import com.folio.reader.ui.manga.SourceBrowseViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

class MangaSourceBrowseStateTest {
    @Test
    fun membershipReflectsRepositoryChangesAndOnlyThisSource() = runBlocking {
        val source = MangaSourceInfo(7_031, "Membership test", "en")
        val current = MangaEntry("current", source.id, source.name, "/current", "Current", inLibrary = true)
        val other = MangaEntry("other", 9_999, "Other source", "/other", "Other", inLibrary = true)
        val rows = MutableStateFlow(listOf(current, other))
        val repository = object : MangaRepository by MangaReaderProgressTest.FakeMangaRepo() {
            override fun observeAll() = rows
        }
        val vm = SourceBrowseViewModel(MangaReaderProgressTest.FakeBackend(emptyMap()), source,
            repository, MangaReaderProgressTest.FakeCategoryRepo())
        try {
            val initial = withTimeout(3_000) { vm.libraryUrls.first { it.isNotEmpty() } }
            assertEquals(setOf(current.url), initial)
            rows.value = listOf(current.copy(inLibrary = false), other)
            withTimeout(3_000) { vm.libraryUrls.first { it.isEmpty() } }
            assertEquals(emptySet(), vm.libraryUrls.value)
        } finally {
            vm.scope.cancel()
        }
    }

    @Test
    fun lateSourceResponseCannotReplaceNewQueryResults() = runBlocking {
        val oldStarted = CompletableDeferred<Job>()
        val releaseOld = CompletableDeferred<Unit>()
        val backend = object : MangaBackend by MangaReaderProgressTest.FakeBackend(emptyMap()) {
            override suspend fun fetchBrowse(sourceId: Long, page: Int, mode: BrowseMode, query: String,
                filters: List<MangaFilter>?): MangaBrowsePage {
                if (query == "old") {
                    oldStarted.complete(requireNotNull(currentCoroutineContext()[Job]))
                    withContext(NonCancellable) { releaseOld.await() }
                }
                return MangaBrowsePage(listOf(MangaBrowseItem("/$query", query)), false)
            }
        }
        val vm = SourceBrowseViewModel(backend, MangaSourceInfo(7_032, "Cancellation test", "en"),
            MangaReaderProgressTest.FakeMangaRepo(), MangaReaderProgressTest.FakeCategoryRepo(), initialQuery = "old")
        try {
            val oldJob = withTimeout(3_000) { oldStarted.await() }
            vm.reload(BrowseMode.POPULAR, "new", null)
            withTimeout(3_000) { vm.state.first { it.query == "new" && !it.loading && it.items.isNotEmpty() } }
            releaseOld.complete(Unit)
            withTimeout(3_000) { oldJob.join() }
            assertEquals("new", vm.state.value.query)
            assertEquals(listOf("new"), vm.state.value.items.map { it.title })
        } finally {
            releaseOld.complete(Unit)
            vm.scope.cancel()
        }
    }
}
