package com.folio.reader

import com.folio.reader.manga.*
import com.folio.reader.ui.manga.BrowseViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class MangaGlobalSearchStateTest {
    @Test fun concurrentSourceCompletionsCannotOverwriteEachOther() {
        val vm = BrowseViewModel(MangaReaderProgressTest.FakeBackend(emptyMap()), MangaReaderProgressTest.FakeMangaRepo())
        val workers = Executors.newFixedThreadPool(2)
        val bothReadSnapshot = CyclicBarrier(2)
        val updateResult = BrowseViewModel::class.java.getDeclaredMethod(
            "setGlobalResult", Long::class.javaPrimitiveType!!, Function1::class.java,
        ).apply { isAccessible = true }
        vm.globalResults.value = listOf(1L, 2L).map {
            BrowseViewModel.GlobalSourceResult(MangaSourceInfo(it, "Source $it", "en"))
        }
        try {
            val writes = listOf(1L, 2L).map { id ->
                workers.submit {
                    var initialAttempt = true
                    val complete: (BrowseViewModel.GlobalSourceResult) -> BrowseViewModel.GlobalSourceResult = { row ->
                        // Both calls have read the same snapshot before either can publish.
                        // A CAS retry must not wait for another barrier participant.
                        if (initialAttempt) {
                            initialAttempt = false
                            bothReadSnapshot.await(3, TimeUnit.SECONDS)
                        }
                        row.copy(loading = false, error = if (id == 2L) "Source unavailable" else null)
                    }
                    updateResult.invoke(vm, id, complete)
                }
            }
            writes.forEach { it.get(3, TimeUnit.SECONDS) }
            val results = vm.globalResults.value
            assertEquals(listOf(1L, 2L), results.map { it.source.id })
            assertTrue(results.none { it.loading }, "A concurrent completion must not restore another source's loading flag")
            assertNull(results[0].error)
            assertEquals("Source unavailable", results[1].error)
        } finally { workers.shutdownNow(); vm.scope.cancel() }
    }

    @Test fun successfulEmptySourcesAreNotFailuresAndLateSourcesDoNotReorderRows() = runBlocking {
        val first = MangaSourceInfo(1, "First", "en")
        val second = MangaSourceInfo(2, "Second", "en")
        val third = MangaSourceInfo(3, "Third", "en")
        val releaseFirst = CompletableDeferred<Unit>()
        val sources = MutableStateFlow(listOf(first, second, third))
        val backend = object : MangaBackend by MangaReaderProgressTest.FakeBackend(emptyMap()) {
            override fun observeSources() = sources
            override suspend fun fetchBrowse(sourceId: Long, page: Int, mode: BrowseMode, query: String,
                filters: List<MangaFilter>?): MangaBrowsePage {
                if (sourceId == first.id) releaseFirst.await()
                if (sourceId == third.id) error("Source unavailable")
                return MangaBrowsePage(if (sourceId == first.id) listOf(MangaBrowseItem("/one", "Query")) else emptyList(), false)
            }
        }
        val vm = BrowseViewModel(backend, MangaReaderProgressTest.FakeMangaRepo())
        try {
            vm.globalSearch("Query")
            withTimeout(3_000) { vm.globalResults.first { it.size == 3 && !it[1].loading && !it[2].loading } }
            assertEquals(listOf(1L, 2L, 3L), vm.globalResultsOrdered.value.map { it.source.id })
            assertNull(vm.globalResults.value[1].error)
            assertNotNull(vm.globalResults.value[2].error)
            releaseFirst.complete(Unit)
            withTimeout(3_000) { vm.globalResults.first { it.isNotEmpty() && it.none { row -> row.loading } } }
            assertEquals(listOf(1L, 2L, 3L), vm.globalResultsOrdered.value.map { it.source.id })
        } finally { releaseFirst.complete(Unit); vm.scope.cancel() }
    }

    @Test fun retryKeepsSuccessfulSectionsAndOnlyQueriesFailedSources() = runBlocking {
        val good = MangaSourceInfo(1, "Good", "en")
        val bad = MangaSourceInfo(2, "Bad", "en")
        val sources = MutableStateFlow(listOf(good, bad))
        var goodCalls = 0
        var badCalls = 0
        val releaseRetry = CompletableDeferred<Unit>()
        val backend = object : MangaBackend by MangaReaderProgressTest.FakeBackend(emptyMap()) {
            override fun observeSources() = sources
            override suspend fun fetchBrowse(sourceId: Long, page: Int, mode: BrowseMode, query: String,
                filters: List<MangaFilter>?): MangaBrowsePage {
                if (sourceId == good.id) goodCalls++
                else {
                    badCalls++
                    if (badCalls == 1) error("Temporary failure")
                    releaseRetry.await()
                }
                return MangaBrowsePage(listOf(MangaBrowseItem("/$sourceId", "Query")), false)
            }
        }
        val vm = BrowseViewModel(backend, MangaReaderProgressTest.FakeMangaRepo())
        try {
            vm.globalSearch("Query")
            withTimeout(3_000) { vm.globalResults.first { it.size == 2 && it.none { row -> row.loading } } }
            vm.retryGlobalSearch()
            assertEquals(1, vm.globalResults.value.first().items.size)
            assertFalse(vm.globalResults.value.first().loading)
            releaseRetry.complete(Unit)
            withTimeout(3_000) { vm.globalResults.first { it.size == 2 && it.none { row -> row.loading || row.error != null } } }
            assertEquals(1, goodCalls)
            assertEquals(2, badCalls)
        } finally { releaseRetry.complete(Unit); vm.scope.cancel() }
    }
    @Test fun strongestLateSourceRisesWithItsHeadingAndTiesStayInSourceOrder() = runBlocking {
        val vm = BrowseViewModel(MangaReaderProgressTest.FakeBackend(emptyMap()), MangaReaderProgressTest.FakeMangaRepo())
        fun row(id: Long, score: Int) = BrowseViewModel.GlobalSourceResult(
            MangaSourceInfo(id, "Extension $id", "en"), listOf(MangaBrowseItem("/$id", "Match $id")), false, bestScore = score)
        try {
            vm.globalResults.value = listOf(row(1, 40), row(2, 85), row(3, 85))
            val initial = withTimeout(3_000) { vm.globalResultsOrdered.first { it.size == 3 } }
            assertEquals(listOf(2L, 3L, 1L), initial.map { it.source.id })
            vm.globalResults.value = vm.globalResults.value + row(4, 100)
            val updated = withTimeout(3_000) { vm.globalResultsOrdered.first { it.size == 4 } }
            assertEquals(listOf(4L, 2L, 3L, 1L), updated.map { it.source.id })
            assertEquals("Extension 4", updated.first().source.name)
            assertEquals("/4", updated.first().items.single().url)
        } finally { vm.scope.cancel() }
    }

    @Test fun lastBrowsedSourceIsSavedAndRestoredAfterRestart() = runBlocking {
        val settings = MangaReaderProgressTest.FakeSettingsRepo()
        val backend = MangaReaderProgressTest.FakeBackend(emptyMap())
        val repo = MangaReaderProgressTest.FakeMangaRepo()
        val vm = BrowseViewModel(backend, repo, settings)
        try {
            vm.recordSourceVisit(42)
            assertEquals(42L, vm.lastBrowsedSourceId.value)
            withTimeout(3_000) {
                while (settings.getRaw("manga.lastBrowsedSource") != "42") kotlinx.coroutines.yield()
            }
            val restored = BrowseViewModel(backend, repo, settings)
            try {
                assertEquals(42L, withTimeout(3_000) { restored.lastBrowsedSourceId.first { it != null } })
                restored.recordSourceVisit(77)
                assertEquals(77L, restored.lastBrowsedSourceId.value)
            } finally { restored.scope.cancel() }
        } finally { vm.scope.cancel() }
    }

}
