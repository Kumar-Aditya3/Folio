package com.folio.reader.ui.manga

import com.folio.reader.manga.BrowseMode
import com.folio.reader.manga.ExtensionEntry
import com.folio.reader.manga.ExtensionInstallStep
import com.folio.reader.manga.MangaBackend
import com.folio.reader.manga.MangaBrowseItem
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaFilter
import com.folio.reader.manga.MangaRepoInfo
import com.folio.reader.manga.MangaRepository
import com.folio.reader.manga.MangaSourceInfo
import com.folio.reader.manga.mangaId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock

// ---------- Browse / extensions ----------

/**
 * Languages a fresh install browses: English plus whatever the device is set to.
 *
 * Mihon's default and for the same reason — an extension like Webtoons publishes a
 * separate source for every language it supports, so browsing all of them shows the
 * same site ten times and hides the sources the reader can actually read.
 */
internal fun defaultSourceLanguages(): Set<String> =
    setOf("en", java.util.Locale.getDefault().language.lowercase()).filter { it.isNotBlank() }.toSet()

/**
 * Applies the language filter. The local source always survives (it has no
 * language), and a `all`-language source — the multi-language catalogues — is never
 * filtered out.
 *
 * A filter that would hide every remote source is treated as a mistake rather than a
 * preference: the unfiltered list comes back, so a reader who installs one
 * French-only extension still sees it.
 */
internal fun filterSourcesByLanguage(
    sources: List<MangaSourceInfo>,
    languages: Set<String>,
): List<MangaSourceInfo> {
    if (languages.isEmpty()) return sources
    val kept = sources.filter { source ->
        source.isLocal || source.lang.lowercase() in languages || source.lang.equals("all", ignoreCase = true)
    }
    val remoteKept = kept.any { !it.isLocal }
    val remoteExists = sources.any { !it.isLocal }
    return if (remoteKept || !remoteExists) kept else sources
}

/** Language-filtered and not-yet-initialized rows are not load failures. */
internal fun unavailableBrowseExtensions(
    extensions: List<ExtensionEntry>,
    allSources: List<MangaSourceInfo>,
): List<ExtensionEntry> {
    if (allSources.isEmpty()) return emptyList()
    val usablePackages = allSources.filterNot { it.isLocal }.mapNotNull { it.extensionPkg }.toSet()
    return extensions.filter {
        it.isUntrusted || (it.isInstalled && it.pkgName !in usablePackages)
    }.distinctBy { it.pkgName }
}

/**
 * "TH" → "Thai". A row that says which language it is stops reading as a duplicate
 * of the row above it; the raw code did not.
 */
fun languageLabel(lang: String): String {
    if (lang.isBlank()) return ""
    if (lang.equals("all", ignoreCase = true)) return "All languages"
    val display = runCatching {
        java.util.Locale.forLanguageTag(lang).getDisplayName(java.util.Locale.ENGLISH)
    }.getOrNull()
    return if (display.isNullOrBlank() || display.equals(lang, ignoreCase = true)) {
        lang.uppercase()
    } else {
        display
    }
}

class BrowseViewModel(
    val backend: MangaBackend,
    private val mangaRepo: MangaRepository,
    private val settingsRepo: com.folio.reader.database.SettingsRepository? = null,
) {
    val scope = mangaVmScope()

    val lastBrowsedSourceId = MutableStateFlow<Long?>(null)
    private var sourceVisitSave: kotlinx.coroutines.Job? = null

    fun recordSourceVisit(sourceId: Long) {
        lastBrowsedSourceId.value = sourceId
        sourceVisitSave?.cancel()
        sourceVisitSave = scope.launch { settingsRepo?.setRaw("manga.lastBrowsedSource", sourceId.toString()) }
    }

    val supportsExtensions = backend.supportsExtensions

    val sources: StateFlow<List<MangaSourceInfo>> = backend.observeSources()
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    /**
     * Languages the browse list shows, as lowercase ISO codes.
     *
     * One extension publishes one source per language, so "Webtoons.com" arrives
     * ten times over and reads as duplicated rows. Filtering by language is the
     * same answer Mihon reached: the user picks what they can read, and the list
     * goes back to one row per site.
     */
    val sourceLanguages = MutableStateFlow(defaultSourceLanguages())

    /** Every language the installed sources offer, in display order. */
    val availableLanguages: StateFlow<List<String>> = sources
        .map { list -> list.filterNot { it.isLocal }.map { it.lang.lowercase() }.distinct().sorted() }
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    /** [sources] after the language filter — what the browse list and search use. */
    val visibleSources: StateFlow<List<MangaSourceInfo>> =
        combine(sources, sourceLanguages) { list, langs -> filterSourcesByLanguage(list, langs) }
            .stateIn(scope, SharingStarted.Lazily, emptyList())

    fun setSourceLanguages(languages: Set<String>) {
        val normalised = languages.map { it.lowercase() }.toSet()
        sourceLanguages.value = normalised
        heldGlobalQuery = null
        if (globalQuery.value.isNotBlank()) globalSearch(globalQuery.value)
        scope.launch { backend.setSourceLanguages(normalised) }
    }

    fun toggleSourceLanguage(lang: String) {
        val code = lang.lowercase()
        val current = sourceLanguages.value
        setSourceLanguages(if (code in current) current - code else current + code)
    }

    val extensions: StateFlow<List<ExtensionEntry>> = backend.observeExtensions()
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    /** Per-repo failures from the last index refresh ("Keiyoushi: HTTP 500") — empty when all repos answered. */
    val extensionRepoErrors: StateFlow<List<String>> = backend.observeExtensionRepoErrors()
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    /** Installed-but-unloadable extensions ("Name (pkg): reason") — Android-only, empty elsewhere. */
    val extensionLoadErrors: StateFlow<List<String>> = backend.observeExtensionLoadErrors()
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    val repos = MutableStateFlow<List<MangaRepoInfo>>(emptyList())
    val refreshingIndex = MutableStateFlow(false)
    val installStates = MutableStateFlow<Map<String, ExtensionInstallStep>>(emptyMap())
    val nsfw = MutableStateFlow(false)
    val trustError = MutableStateFlow<String?>(null)

    // ---------- Global search across all sources ----------

    data class GlobalSourceResult(
        val source: MangaSourceInfo,
        val items: List<MangaBrowseItem> = emptyList(),
        val loading: Boolean = true,
        val error: String? = null,
        /** Relevance of the section's strongest match; the source row itself stays in place. */
        val bestScore: Int = 0,
    )

    val globalQuery = MutableStateFlow("")
    val globalResults = MutableStateFlow<List<GlobalSourceResult>>(emptyList())
    val searchActive = MutableStateFlow(false)
    /** True while the installed-source list is still resolving before a search can fan out. */
    val preparingSources = MutableStateFlow(false)
    private var globalJob: kotlinx.coroutines.Job? = null
    private var globalRequest = 0
    private val searchGate = kotlinx.coroutines.sync.Semaphore(5)
    /** Query whose results are currently held — streaming or complete. Set the moment
     *  the fan-out starts, so re-entering composition with the same query never restarts
     *  the network round-trip even while slow sources are still answering. Cleared only
     *  when the search is explicitly closed or blanked. */
    private var heldGlobalQuery: String? = null

    companion object {
        /**
         * Generous safety-net bound on how long a global search waits for the
         * installed-source list to resolve. This is NOT a performance budget: on a
         * cold start, extensions unpack and sources initialize, which can legitimately
         * take several seconds, so real source init should finish well within this
         * window. The timeout only triggers when sources will never load - no extension
         * installed, a stalled source init, or a language filter that empties the list -
         * cases where [visibleSources] never emits a non-empty snapshot and, without
         * this bound, the await (and the "preparing sources" spinner) would hang forever.
         */
        private const val SOURCE_WAIT_TIMEOUT_MS = 30_000L
    }

    var globalListScrollIndex: Int = 0
    var globalListScrollOffset: Int = 0

    /** Keep each source heading with its matches as stronger answers arrive. Ties keep source order. */
    val globalResultsOrdered: StateFlow<List<GlobalSourceResult>> = globalResults
        .map { rows -> rows.sortedWith(compareByDescending<GlobalSourceResult> { it.items.isNotEmpty() }
            .thenByDescending { it.bestScore }.thenBy { it.error != null }) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun toggleSearch() {
        val next = !searchActive.value
        searchActive.value = next
        if (!next) {
            // Closing the search bar stops the fan-out but keeps the query text, so
            // reopening resumes where the user left off.
            globalJob?.cancel()
            globalRequest++
            globalResults.value = emptyList()
            preparingSources.value = false
            heldGlobalQuery = null
        }
    }

    fun exitSearch() {
        searchActive.value = false
        globalJob?.cancel()
        globalRequest++
        globalResults.value = emptyList()
        preparingSources.value = false
        heldGlobalQuery = null
    }

    fun retryGlobalSearch() = globalSearch(globalQuery.value, retryFailed = true)

    fun globalSearch(query: String, retryFailed: Boolean = false) {
        globalQuery.value = query
        // Skip re-search when results for this exact query are already held — or
        // still streaming in. This is what prevents LaunchedEffect(searchingSources, query)
        // from re-firing the network fan-out every time the screen re-enters composition;
        // gating on completion alone re-searched whenever a slow source was still answering.
        if (!retryFailed && query == heldGlobalQuery && (globalResults.value.isNotEmpty() || globalJob?.isActive == true)) return
        val retained = if (retryFailed && query == heldGlobalQuery) globalResults.value else emptyList()
        val request = ++globalRequest
        globalJob?.cancel()
        if (query.isBlank()) {
            globalResults.value = emptyList()
            preparingSources.value = false
            heldGlobalQuery = null
            return
        }
        heldGlobalQuery = query
        globalResults.value = retained.map { if (it.error != null || it.loading) it.copy(loading = true, error = null) else it }
        preparingSources.value = retained.isEmpty()
        globalJob = scope.launch {
            // Sources load asynchronously as extensions unpack; an empty snapshot would
            // silently search nothing. Await the first non-empty list instead. The
            // language filter applies here too: searching forty per-language copies of
            // the same site is slower and no more useful than searching the ones the
            // reader can read.
            val targets = if (retained.isNotEmpty()) {
                retained.map { it.source }
            } else if (sources.value.isNotEmpty()) {
                filterSourcesByLanguage(sources.value, sourceLanguages.value)
            } else {
                // Bounded wait: an unbounded first { it.isNotEmpty() } strands the search
                // (and the spinner) forever when no non-empty source list ever arrives: no
                // extension installed, a stalled source init, or a language filter that
                // empties the list. Time out and fall through to the empty-targets path.
                withTimeoutOrNull(SOURCE_WAIT_TIMEOUT_MS) {
                    sources.first { it.isNotEmpty() }.let { filterSourcesByLanguage(it, sourceLanguages.value) }
                }
            }
            if (request != globalRequest) return@launch
            if (targets.isNullOrEmpty()) {
                // Timed out (null) or resolved empty: nothing to search. Clear any stale
                // results and drop the spinner so the UI never sticks on "preparing sources".
                globalResults.value = emptyList()
                preparingSources.value = false
                return@launch
            }
            val successful = retained.filter { !it.loading && it.error == null }.associateBy { it.source.id }
            globalResults.value = targets.map { successful[it.id] ?: GlobalSourceResult(it) }
            preparingSources.value = false
            targets.filterNot { it.id in successful }.map { source ->
                launch {
                    searchGate.withPermit {
                        try {
                            val page = backend.fetchBrowse(source.id, 1, BrowseMode.POPULAR, query, null)
                            if (request != globalRequest) return@withPermit
                            // Sources answer in their own order; rank what they return so a
                            // stronger title match is never buried below a weak one. The sort
                            // is stable, so equal scores keep the source's own ordering.
                            val ranked = MangaSearchRanker.rank(page.items, query)
                            setGlobalResult(source.id) {
                                it.copy(
                                    items = ranked,
                                    loading = false,
                                    error = null,
                                    bestScore = ranked.firstOrNull()
                                        ?.let { item -> MangaSearchRanker.score(query, item.title) }
                                        ?: 0,
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (request != globalRequest) return@withPermit
                            setGlobalResult(source.id) {
                                it.copy(loading = false, error = e.message ?: "Search failed")
                            }
                        }
                    }
                }
            }.forEach { it.join() }
        }
    }

    private fun setGlobalResult(sourceId: Long, transform: (GlobalSourceResult) -> GlobalSourceResult) {
        globalResults.update { rows -> rows.map { if (it.source.id == sourceId) transform(it) else it } }
    }

    /** Opens a search result: persists it for the detail screen without adding to library. */
    suspend fun ensureEntry(source: MangaSourceInfo, item: MangaBrowseItem): MangaEntry {
        mangaRepo.findBySourceUrl(source.id, item.url)?.let { existing ->
            if (item.sourceMemo != "{}" && item.sourceMemo != existing.sourceMemo) {
                val updated = existing.copy(sourceMemo = item.sourceMemo)
                mangaRepo.upsert(updated, preserveLibraryState = true)
                return updated
            }
            return existing
        }
        val entry = MangaEntry(
            id = mangaId(source.id, item.url),
            sourceId = source.id,
            sourceName = source.name,
            url = item.url,
            title = item.title,
            thumbnailUrl = item.thumbnailUrl,
            sourceMemo = item.sourceMemo,
            inLibrary = false,
            addedAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
        )
        mangaRepo.upsert(entry)
        return entry
    }

    init {
        scope.launch {
            val restored = settingsRepo?.getRaw("manga.lastBrowsedSource")?.toLongOrNull()
            // A live visit wins over a slow settings read during startup.
            lastBrowsedSourceId.compareAndSet(null, restored)
        }
        scope.launch { repos.value = backend.getRepos() }
        scope.launch { nsfw.value = backend.getShowNsfwSources() }
        scope.launch {
            // Nothing stored yet keeps the device default; the set is only ever
            // written when the reader picks languages themselves.
            backend.getSourceLanguages().takeIf { it.isNotEmpty() }?.let { sourceLanguages.value = it }
        }
    }

    fun setNsfw(enabled: Boolean) {
        nsfw.value = enabled
        scope.launch { backend.setShowNsfwSources(enabled) }
    }

    fun refreshIndex() {
        scope.launch {
            refreshingIndex.value = true
            try {
                backend.refreshExtensionIndex()
            } finally {
                refreshingIndex.value = false
            }
        }
    }

    fun saveRepos(newRepos: List<MangaRepoInfo>) {
        scope.launch {
            backend.setRepos(newRepos)
            repos.value = backend.getRepos()
        }
    }

    fun install(pkgName: String) {
        val entry = extensions.value.firstOrNull { it.pkgName == pkgName }
        if (entry != null && entry.isNsfw && !nsfw.value) {
            setNsfw(true)
        }
        scope.launch {
            backend.installExtension(pkgName).collect { step ->
                installStates.value = installStates.value + (pkgName to step)
            }
        }
    }

    fun update(pkgName: String) {
        scope.launch {
            backend.updateExtension(pkgName).collect { step ->
                installStates.value = installStates.value + (pkgName to step)
            }
        }
    }

    fun uninstall(pkgName: String) {
        backend.uninstallExtension(pkgName)
    }

    fun trust(entry: ExtensionEntry) {
        scope.launch {
            trustError.value = null
            try {
                backend.trustExtension(entry.pkgName, entry.versionCode, entry.signatureHash)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                trustError.value = "Could not trust ${entry.name}: ${error.message ?: "approval was not saved"}"
            }
        }
    }
}

// ---------- Source browse / search ----------

class SourceBrowseViewModel(
    val backend: MangaBackend,
    val source: MangaSourceInfo,
    private val mangaRepo: MangaRepository,
    private val categoryRepo: com.folio.reader.manga.MangaCategoryRepository,
    initialQuery: String = "",
    private val onAddedToLibrary: (suspend (mangaId: String) -> Unit)? = null,
) {
    val scope = mangaVmScope()

    data class BrowseState(
        val items: List<MangaBrowseItem> = emptyList(),
        val page: Int = 1,
        val hasNextPage: Boolean = false,
        val loading: Boolean = false,
        val loadingNext: Boolean = false,
        val error: String? = null,
        val mode: BrowseMode = BrowseMode.POPULAR,
        val query: String = "",
        val filters: List<MangaFilter>? = null,
    )

    val state = MutableStateFlow(BrowseState(query = initialQuery))
    val filterTemplate = MutableStateFlow<List<MangaFilter>>(emptyList())
    val libraryUrls: StateFlow<Set<String>> = mangaRepo.observeAll()
        .map { entries -> entries.filter { it.sourceId == source.id && it.inLibrary }.mapTo(mutableSetOf()) { it.url } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptySet())

    var gridScrollIndex: Int = 0
    var gridScrollOffset: Int = 0
    private var browseJob: kotlinx.coroutines.Job? = null
    private var nextPageJob: kotlinx.coroutines.Job? = null

    private data class CacheKey(val sourceId: Long, val query: String, val mode: BrowseMode)
    companion object {
        private const val CACHE_MAX = 8
        private val resultCache = mutableListOf<Pair<CacheKey, BrowseState>>()
        private fun getCached(key: CacheKey): BrowseState? = synchronized(resultCache) {
            val idx = resultCache.indexOfFirst { it.first == key }
            if (idx < 0) return@synchronized null
            val entry = resultCache.removeAt(idx)
            resultCache.add(entry)
            entry.second
        }
        private fun putCached(key: CacheKey, value: BrowseState) {
            synchronized(resultCache) {
                val idx = resultCache.indexOfFirst { it.first == key }
                if (idx >= 0) resultCache.removeAt(idx)
                resultCache.add(key to value)
                while (resultCache.size > CACHE_MAX) resultCache.removeAt(0)
            }
        }
    }

    init {
        scope.launch { filterTemplate.value = backend.getFilterTemplate(source.id) }
        val key = CacheKey(source.id, initialQuery, BrowseMode.POPULAR)
        val cached = getCached(key)
        if (cached != null && cached.items.isNotEmpty()) {
            state.value = cached.copy(loading = false, loadingNext = false)
        } else {
            reload(BrowseMode.POPULAR, initialQuery, null)
        }
    }

    fun reload(mode: BrowseMode, query: String, filters: List<MangaFilter>?) {
        browseJob?.cancel()
        nextPageJob?.cancel()
        browseJob = scope.launch {
            val cacheKey = CacheKey(source.id, query, mode)
            val cached = getCached(cacheKey)
            if (cached != null && cached.items.isNotEmpty() && filters == null) {
                state.value = cached.copy(loading = false, loadingNext = false)
                return@launch
            }
            state.value = BrowseState(mode = mode, query = query, filters = filters, loading = true)
            try {
                val result = backend.fetchBrowse(source.id, 1, mode, query, filters)
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) return@launch
                val newState = state.value.copy(
                    items = MangaSearchRanker.rank(result.items, query),
                    page = 1,
                    hasNextPage = result.hasNextPage,
                    loading = false,
                    error = null,
                )
                state.value = newState
                if (filters == null) {
                    putCached(cacheKey, newState)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) return@launch
                state.value = state.value.copy(loading = false, error = e.message ?: "Failed to load")
            }
        }
    }

    fun loadNextPage() {
        val current = state.value
        if (current.loading || current.loadingNext || nextPageJob?.isActive == true || !current.hasNextPage) return
        nextPageJob = scope.launch {
            state.value = current.copy(loadingNext = true)
            try {
                val result = backend.fetchBrowse(
                    source.id,
                    current.page + 1,
                    current.mode,
                    current.query,
                    current.filters,
                )
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) return@launch
                state.value = state.value.copy(
                    items = (state.value.items + MangaSearchRanker.rank(result.items, current.query)).distinctBy { it.url },
                    page = current.page + 1,
                    hasNextPage = result.hasNextPage,
                    loadingNext = false,
                    error = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) return@launch
                state.value = state.value.copy(loadingNext = false, error = e.message ?: "Failed to load")
            }
        }
    }

    suspend fun isInLibrary(item: MangaBrowseItem): Boolean =
        mangaRepo.findBySourceUrl(source.id, item.url)?.inLibrary == true

    /** Persists a tapped result so the detail screen can open it, without adding to library. */
    suspend fun ensureEntry(item: MangaBrowseItem): MangaEntry {
        mangaRepo.findBySourceUrl(source.id, item.url)?.let { existing ->
            if (item.sourceMemo != "{}" && item.sourceMemo != existing.sourceMemo) {
                val updated = existing.copy(sourceMemo = item.sourceMemo)
                mangaRepo.upsert(updated, preserveLibraryState = true)
                return updated
            }
            return existing
        }
        val entry = MangaEntry(
            id = mangaId(source.id, item.url),
            sourceId = source.id,
            sourceName = source.name,
            url = item.url,
            title = item.title,
            thumbnailUrl = item.thumbnailUrl,
            sourceMemo = item.sourceMemo,
            inLibrary = false,
            addedAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
        )
        mangaRepo.upsert(entry)
        return entry
    }

    /** Adds a browse result to the library (long-press / explicit add). */
    suspend fun addToLibrary(item: MangaBrowseItem, categoryIds: Set<String>): MangaEntry {
        val entry = ensureEntry(item)
        val target = categoryIds.ifEmpty {
            setOf(requireNotNull(categoryRepo.defaultCategory()) { "No default category is available." }.id)
        }
        categoryRepo.assign(entry.id, target, addToLibrary = true)
        notifyAddedToLibrary(entry.id)
        return requireNotNull(mangaRepo.get(entry.id))
    }

    private fun notifyAddedToLibrary(mangaId: String) {
        val hook = onAddedToLibrary ?: return
        scope.launch { runCatching { hook(mangaId) } }
    }

    suspend fun removeFromLibrary(item: MangaBrowseItem) {
        mangaRepo.findBySourceUrl(source.id, item.url)?.let { mangaRepo.setInLibrary(it.id, false) }
    }

    // ---------- Category prompt on add-to-library ----------

    val allCategories = categoryRepo.observeCategories()
        .stateIn(scope, SharingStarted.Lazily, emptyList())

    suspend fun categoriesFor(mangaId: String): Set<String> = categoryRepo.categoriesFor(mangaId)

    suspend fun createCategoryNamed(name: String): String? =
        categoryRepo.getCategoryByName(name)?.id ?: categoryRepo.create(name).id
}
