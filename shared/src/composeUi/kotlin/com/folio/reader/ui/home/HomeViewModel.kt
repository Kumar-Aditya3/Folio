package com.folio.reader.ui.home

import com.folio.reader.database.BookRepository
import com.folio.reader.database.CollectionRepository
import com.folio.reader.database.ReadingSessionRepository
import com.folio.reader.settings.AppSettingsStore
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.DiscoverMode
import kotlinx.coroutines.flow.flatMapLatest
import com.folio.reader.database.StatsExclusionRepository
import com.folio.reader.database.TagRepository
import com.folio.reader.manga.BrowseMode
import com.folio.reader.manga.MangaBackend
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaCategoryRepository
import com.folio.reader.manga.MangaChapterRepository
import com.folio.reader.manga.MangaHistoryRepository
import com.folio.reader.manga.MangaNewChapterBadge
import com.folio.reader.manga.MangaRepository
import com.folio.reader.manga.MangaStatisticsRepository
import com.folio.reader.manga.MangaUpdateRepository
import com.folio.reader.model.Book
import com.folio.reader.model.BookStatus
import com.folio.reader.ui.book.hasReadingHistory
import com.folio.reader.model.activityDateTime
import com.folio.reader.model.ReadingSession
import com.folio.reader.statistics.Scope
import com.folio.reader.statistics.StatsScope
import com.folio.reader.statistics.expandExtensionExclusions
import com.folio.reader.ui.components.currentStreak
import com.folio.reader.ui.components.finishEstimate
import com.folio.reader.ui.components.mangaFinishEstimate
import com.folio.reader.ui.components.mangaFinishHorizon
import com.folio.reader.ui.components.mangaPaceChaptersPerDay
import com.folio.reader.ui.statistics.ReadingInProgress
import com.folio.reader.ui.statistics.StatDay
import com.folio.reader.ui.statistics.StatisticsViewModel
import com.folio.reader.ui.statistics.localSessions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Everything the Home surface renders, computed in one pass. */
data class HomeUiState(
    val loaded: Boolean = false,
    val hasBooks: Boolean = false,
    val goalMinutes: Int = 60,
    val todayMinutes: Long = 0,
    val streakDays: Int = 0,
    val week: List<StatDay> = emptyList(),
    val startedThisWeek: Int = 0,
    val finishedThisWeek: Int = 0,
    /** §12.4 hero — most recently opened in-progress book that passes StatsScope. */
    val hero: ReadingInProgress? = null,
    val continueReading: List<ReadingInProgress> = emptyList(),
    val becauseFinishedTitle: String? = null,
    val candidates: List<Book> = emptyList(),
    val becauseFinishedBook: Book? = null,
    val recommendationReasons: Map<String, String> = emptyMap(),
    /** §11.4: library manga with new chapters, newest check first — empty hides the card. */
    val newChapters: List<MangaNewChapterBadge> = emptyList(),
    /** §11.4: manga Continue reading — recently read library manga, cap 3. */
    val mangaContinue: List<MangaContinueItem> = emptyList(),
    /**
     * True once the manga side has answered for this exclusion set. Until then `readingNow` holds
     * books only, so its first entry is a provisional hero — the surface must not paint it.
     */
    val mangaSettled: Boolean = false,
    /**
     * Books **and** manga ranked together by last activity: the anchor is
     * `readingNow.first()` and the shelf behind it is the rest.
     *
     * [hero] and [continueReading] still describe the books-only pipeline (Stats
     * shares those rules), but Home renders this list instead, because "what am I
     * reading?" has never had a format-shaped answer. Manga exclusions apply here
     * exactly as they do on the manga cards.
     */
    val readingNow: List<ReadingNowItem> = emptyList(),
    /** Ranked matches to recent manga reads, cap 6. */
    val discover: List<MangaDiscoverItem> = emptyList(),
    /** True when the manga library is non-empty — Home renders for manga-only users. */
    val hasManga: Boolean = false,
    /** Rule 8: some exclusions are active — Home shows the "review" line. */
    val exclusionsActive: Boolean = false,
    /** §13.3: hero gradient is tinted from the current book's cover (Themes toggle). */
    val coverTint: Boolean = true,
    val readingDesk: Boolean = false,
    /** Whether the room itself is lit from the book being read (Appearance toggle). */
    val ambientColor: Boolean = true,
    /**
     * Days since the last reading sitting (0 = today), or null when there is
     * no session history at all — the reading weather's drought signal. Derived
     * from the same gated sessions as every other number on the page.
     */
    val daysSinceLastRead: Int? = null
)

/** One row of the manga Continue-reading card (§11.4). */
data class MangaContinueItem(
    val mangaId: String,
    val title: String,
    val thumbnailUrl: String?,
    val coverPath: String?,
    val sourceId: Long,
    val sourceName: String,
    /** Last-read chapter — the primary tap opens the reader here, detail when null. */
    val chapterId: String?,
    val caption: String?,
    val progress: Float,
    /** Source web page, when the backend can produce one — drives the overflow item. */
    val webUrl: String?,
    /** When this manga was last read — the key Reading now ranks books and manga by. */
    val lastReadAt: Instant = Instant.DISTANT_PAST,
    /** Long-form backlog projection for the Home anchor; null when the pace is too thin. */
    val estimate: String? = null,
    /** Short-form backlog projection for the shelf: "12 unread · ~4 days". */
    val horizon: String? = null
)

/** Which library a Reading-now card came from. */
enum class HomeItemKind { BOOK, MANGA }

/**
 * One card in Home's Reading now, whichever library it came from.
 *
 * Books and manga were two separate shelves with the same heading, which meant a
 * reader halfway through a manga had to scroll past the books they had abandoned
 * to reach it. One ranked list fixes the order; [kind] is what the UI switches on
 * for the things that genuinely differ — the plate loads from the network for
 * manga, and the primary tap opens a chapter rather than a book.
 */
data class ReadingNowItem(
    val kind: HomeItemKind,
    /** Book id or manga id. */
    val id: String,
    val title: String,
    /** Author for a book, source name for a manga. */
    val subtitle: String,
    val progress: Float,
    /** Long projection, shown by the anchor: "On pace to…". */
    val estimate: String? = null,
    /** Short caption for the shelf; books use their percentage instead. */
    val caption: String? = null,
    val coverPath: String? = null,
    /** Network cover for manga; books always render from [coverPath]. */
    val thumbnailUrl: String? = null,
    val sourceId: Long = 0L,
    val sourceName: String? = null,
    /** Last-read chapter for manga — null sends the tap to the detail screen. */
    val chapterId: String? = null,
    /** Source web page for manga, when the backend can produce one. */
    val webUrl: String? = null,
    /** Last opened (books) or last read (manga) — the ranking key. */
    val lastActivity: Instant = Instant.DISTANT_PAST,
    val hasStarted: Boolean = progress > 0f,
)

/** A manga match, or an explicitly labeled source pick when extensions were chosen manually. */
data class MangaDiscoverItem(
    val sourceId: Long,
    val sourceName: String,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val reason: String = "",
    val personalized: Boolean = false,
    val sourceMemo: String = "{}",
)

/**
 * §5.4/§12.4 Home surface state. Shares the stats window and streak rules so the
 * Home ring and the Stats tab never disagree.
 *
 * §12.9/Rule 18: when a [StatsExclusionRepository] is wired, [StatsScope] gates
 * every content selection — hero, carousel, discovery anchor and candidates, and
 * the session-derived numbers — while `hasBooks` keeps counting the whole library
 * (the library is inventory, not a recommendation). Without the repository the
 * legacy pipeline runs untouched (desktop: numbers byte-identical).
 */
class HomeViewModel(
    private val bookRepository: BookRepository,
    private val sessionRepository: ReadingSessionRepository,
    private val settingsStore: AppSettingsStore? = null,
    private val statsExclusionRepository: StatsExclusionRepository? = null,
    private val tagRepository: TagRepository? = null,
    private val collectionRepository: CollectionRepository? = null,
    private val mangaUpdateRepository: MangaUpdateRepository? = null,
    private val mangaHistoryRepository: MangaHistoryRepository? = null,
    private val mangaRepository: MangaRepository? = null,
    private val mangaChapterRepository: MangaChapterRepository? = null,
    private val mangaCategoryRepository: MangaCategoryRepository? = null,
    private val mangaBackend: MangaBackend? = null,
    /**
     * §11.4: only used for the chapter pace behind manga predictions. Null keeps
     * the manga cards exactly as they were — captions, no projection.
     */
    private val mangaStatisticsRepository: MangaStatisticsRepository? = null
) {
    private val timeZone: TimeZone get() = TimeZone.currentSystemDefault()
    private fun today(): LocalDate = Clock.System.todayIn(timeZone)

    /** Cold so a goal edited on the Stats tab is picked up on the next Home visit. */
    private data class HomeSettings(
        val goalMinutes: Int,
        val coverTint: Boolean,
        val ambientColor: Boolean,
        val readingDesk: Boolean,
    )

    /**
     * The live settings row, narrowed to the fields Home draws with.
     *
     * This used to be `flow { emit(getGlobalSettings()) }` — cold and one-shot, firing
     * once and then never again. A cover-tint, ambient-colour or daily-goal change made
     * in Settings therefore sat unread until this ViewModel was rebuilt, which in
     * practice meant restarting the app. The store carries the same value the app root
     * already keeps live; it is the only way a ViewModel, which cannot read a
     * `mutableStateOf`, finds out anything changed.
     *
     * `distinctUntilChanged` is load-bearing: the store republishes the whole row on
     * a save of *any* field, and without this Home would re-run its entire query set
     * because the reading font changed.
     */
    private val settingsFlow: Flow<HomeSettings> =
        (settingsStore?.state ?: flowOf(ReaderSettings()))
            .map {
                HomeSettings(
                    goalMinutes = it.dailyGoalMinutes,
                    coverTint = it.homeCoverTint,
                    ambientColor = it.ambientColor,
                    // The desk is the only Home. The old `homeReadingDesk` field is retired from
                    // ReaderSettings; hard-coded so a persisted `false` from an older build can
                    // never bring the classic layout back.
                    readingDesk = true,
                )
            }
            .distinctUntilChanged()

    /** One combine emission before exclusion gating, so both pipelines share it. */
    private data class Inputs(
        val books: List<Book>,
        val sessions: List<ReadingSession>,
        val inProgress: List<Book>,
        val finished: List<Book>,
        val settings: HomeSettings
    )

    /**
     * The §11.4 manga cards, resolved separately from the book pipeline.
     *
     * [EMPTY] is what the base emission carries: [HomeUiState.loaded] can go true
     * as soon as the local book/session reads answer, and these three fields fill
     * in on the next emission. Nothing else on Home reads them, so the reading
     * ring, the streak and the Continue-reading shelf are never held behind a
     * manga query.
     */
    private data class MangaSections(
        val newChapters: List<MangaNewChapterBadge>,
        val mangaContinue: List<MangaContinueItem>,
        val hasManga: Boolean,
        /**
         * True once the manga side has actually answered for this exclusion set.
         *
         * The Home hero is `readingNow.first()`, which ranks books against `mangaContinue`. On the
         * base emission that list is empty by design, so the anchor can only be a book — a hero
         * that is about to be replaced. The surface uses this flag to withhold the hero until the
         * answer is real instead of painting the wrong item and flipping.
         */
        val settled: Boolean = false
    ) {
        companion object {
            val EMPTY = MangaSections(emptyList(), emptyList(), false)
        }
    }

    /**
     * The manga sections as their own flow, so they cost nothing on the path that
     * gates [HomeUiState.loaded].
     *
     * Every call here is a suspend query, and [build] used to await them in
     * sequence before it could return — which is why the skeleton stayed up until
     * the manga side had finished, on every cold start. Emitting them separately
     * lets the numbers paint first and the cards arrive after.
     *
     * The extension expansion lives here rather than on the caller's path for the
     * same reason, and it is the more important half of it: `sourcesFlow` is
     * `mangaBackend.observeSources()`, which on Android is
     * `installedExtensionsFlow` — a flow that **emits nothing until
     * `ExtensionManager.initExtensions()` completes** (see
     * `mapExtensionsWhenInitialized`). Awaiting it before the first emission held
     * Home's skeleton for the whole extension load (measured: 7.0s on a device
     * with three extensions installed, against 155ms for every local read Home
     * actually needs). Nothing in the book pipeline needs the source list, so the
     * base emission must never wait on it.
     *
     * Empty when no manga repository is wired (desktop), which is the same shape
     * the old inline code produced.
     */
    private fun mangaSectionsFlow(rawExclusions: Set<Pair<Scope, String>>?): Flow<MangaSections> = flow {
        if (mangaRepository == null && mangaUpdateRepository == null) {
            emit(MangaSections.EMPTY)
            return@flow
        }
        // The one place the extension→source expansion is resolved, and the only
        // thing here that waits on the source list.
        //
        // Guarded on the presence of an EXTENSION row, because `sourcesFlow.first()`
        // is an *argument*: it is awaited before `expandExtensionExclusions` gets the
        // chance to short-circuit on an empty package set. Left unguarded, every Home
        // load waited for extension loading — measured 7.0s with three extensions —
        // and on a backend whose source list never emits, the wait never returned and
        // this flow never reached its emission at all.
        //
        // That was the "home hero shows a book when the last thing read was a manga"
        // report, end to end: [MangaSections.EMPTY] carries no `mangaContinue`, so the
        // base emission ranks books only and the anchor is always a book. The sections
        // were supposed to arrive on the next emission and outrank it; when this wait
        // stalled they never did, so the hero stayed on a book across every cold start.
        val exclusions = rawExclusions?.let { raw ->
            if (raw.any { it.first == Scope.EXTENSION }) {
                expandExtensionExclusions(raw, sourcesFlow.first())
            } else {
                raw
            }
        }
        // Continue-reading first, then the badges — two emissions, for the same reason this whole
        // function is a second emission behind the book pipeline.
        //
        // The Home hero is `readingNow.first()`, which ranks books against `mangaContinue`. While
        // that list is empty the anchor can only be a book, so the hero painted the last-read
        // book and then flipped to the manga once the sections arrived — the "hero takes a while
        // to switch" report. `getNewChapterBadges` is a join over the whole library and feeds
        // none of that, so it must not sit in front of the list the anchor needs.
        val mangaContinue = runCatching { buildMangaContinue(exclusions) }.getOrDefault(emptyList())
        val hasManga = runCatching {
            mangaRepository?.observeLibrary()?.first().orEmpty().isNotEmpty()
        }.getOrDefault(false)
        emit(MangaSections(emptyList(), mangaContinue, hasManga, settled = true))
        val newChapters = runCatching {
            mangaUpdateRepository?.getNewChapterBadges(exclusions ?: emptySet()).orEmpty()
        }.getOrDefault(emptyList())
        if (newChapters.isNotEmpty()) {
            emit(MangaSections(newChapters, mangaContinue, hasManga, settled = true))
        }
    }

    /**
     * The one manga the reader last opened, resolved on its own so Home can paint the hero on the
     * **first** frame.
     *
     * The hero is `readingNow.first()`, which ranks books against `mangaContinue`. The full manga
     * half is deliberately deferred (badges, library read, statistics), so on the base emission
     * that list was empty and the anchor could only be a book — the last-read manga replaced it a
     * beat later, which is the flicker. Rather than withhold the hero or move the whole fan-out
     * onto the critical path, this resolves just the single most recent item: one
     * `observeRecent(1)` row, that manga's own row, and its progress.
     *
     * Nothing needs to be stored for this — the tap already wrote it. `manga_history.updated_at`
     * is the last chapter opened, and it survives restarts, so the same manga wins here on the
     * first frame after a cold start as it did while the app was running.
     *
     * `settled = false` because this is one row, not the section: the full list still replaces it,
     * and the ranking means that replacement does not move the anchor unless the reader has read
     * something else since.
     */
    private suspend fun mangaLastReadItem(
        rawExclusions: Set<Pair<Scope, String>>?,
        /**
         * Whether to resolve EXTENSION rows into MANGA_SOURCE rows, which means awaiting the
         * backend's source list. False on the first emission: that await is the multi-second
         * extension load, and this value is on Home's critical path (the `combine` below waits
         * for it before `loaded = true`). MANGA, CATEGORY and MANGA_SOURCE exclusions are all
         * honoured without it, so the only thing the unexpanded pass can miss is an exclusion
         * set at the extension level — corrected by the expanded pass when one exists.
         */
        expandExtensions: Boolean
    ): MangaContinueItem? {
        val history = mangaHistoryRepository ?: return null
        val mangaRepo = mangaRepository ?: return null
        val last = runCatching { history.observeRecent(1).first().firstOrNull() }.getOrNull()
            ?: return null
        val entry = runCatching { mangaRepo.get(last.mangaId) }.getOrNull() ?: return null
        // The same gates the full section applies, in the same order — a history row may only
        // surface for a title that is in the library and not excluded from statistics. Without
        // the scope gate this path made an excluded title the hero, which is worse than the
        // staleness it exists to fix: the full section hides it, but the hero would still show it.
        if (!entry.inLibrary) return null
        val exclusions = rawExclusions?.let { raw ->
            if (expandExtensions && raw.any { it.first == Scope.EXTENSION }) {
                expandExtensionExclusions(raw, sourcesFlow.first())
            } else {
                raw
            }
        }
        val scope = exclusions?.let(::StatsScope)
        val categories = mangaCategoryRepository?.categoriesFor(entry.id).orEmpty()
        if (scope?.includesManga(entry.id, categories, entry.sourceId) == false) return null
        val progress = runCatching {
            mangaChapterRepository?.observeProgress()?.first()?.get(entry.id)
        }.getOrNull() ?: 0f
        return MangaContinueItem(
            mangaId = entry.id,
            title = entry.title,
            thumbnailUrl = entry.thumbnailUrl,
            coverPath = entry.coverPath,
            sourceId = entry.sourceId,
            sourceName = entry.sourceName,
            chapterId = last.chapterId,
            caption = last.chapterName?.takeIf { it.isNotBlank() },
            progress = progress.coerceIn(0f, 1f),
            webUrl = null,
            lastReadAt = last.readAt,
        )
    }

    /** The source list the extension expansion resolves against; empty without a backend. */
    private val sourcesFlow: Flow<List<com.folio.reader.manga.MangaSourceInfo>>
        get() = mangaBackend?.observeSources() ?: flowOf(emptyList())

    private val inputs: Flow<Inputs> = combine(
        bookRepository.getAllBooks(),
        sessionRepository.observeSessionsSince(
            today().minus(DatePeriod(days = StatisticsViewModel.historyDays)).atStartOfDayIn(timeZone)
        ),
        bookRepository.getCurrentlyReading(),
        bookRepository.getFinishedBooks(),
        settingsFlow
    ) { books, sessions, inProgress, finished, settings ->
        Inputs(books, sessions, inProgress, finished, settings)
    }

    /** Discover starts empty so neither local profile reads nor extension loading gates Home.
     * Cache reuse requires the same library, recent reads, exclusions and preferences. Progress
     * within the same title does not change taste or trigger another network refresh. */
    private data class DiscoverPreferences(val mode: DiscoverMode, val packages: Set<String>)
    private data class DiscoverLibraryKey(val id: String, val sourceId: Long, val url: String,
        val title: String, val author: String?, val artist: String?, val genres: List<String>)
    private data class DiscoverContext(val library: List<MangaEntry>, val recentIds: List<String>,
        val excludedCategoryMembers: Set<String>) {
        val libraryKey get() = library.sortedBy { it.id }.map {
            DiscoverLibraryKey(it.id, it.sourceId, it.url, it.title, it.author, it.artist, it.genres)
        }
    }
    private data class DiscoverSignature(val exclusions: Set<Pair<Scope, String>>, val preferences: DiscoverPreferences,
        val owner: MangaRepository?, val library: List<DiscoverLibraryKey>, val recentIds: List<String>,
        val excludedCategoryMembers: Set<String>)

    private val discoverPreferences = (settingsStore?.state ?: flowOf(ReaderSettings())).map {
        DiscoverPreferences(it.discoverMode,
            if (it.discoverMode == DiscoverMode.SELECTED_EXTENSIONS) it.discoverExtensionPackages.toSet() else emptySet())
    }.distinctUntilChanged()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val discoverFlow: Flow<List<MangaDiscoverItem>> = combine(discoverPreferences,
        statsExclusionRepository?.observeExclusions() ?: flowOf(emptySet())) { preferences, raw ->
        preferences to raw
    }.flatMapLatest { (preferences, raw) ->
        flow {
            // Disable before touching extensions, history, cache or the network. A mode change
            // cancels an in-flight browse; a late result cannot resurrect a hidden shelf.
            if (preferences.mode == DiscoverMode.HIDDEN ||
                (preferences.mode == DiscoverMode.SELECTED_EXTENSIONS && preferences.packages.isEmpty())) {
                emit(emptyList())
                awaitCancellation()
            }
            val context = combine(
                mangaRepository?.observeLibrary() ?: flowOf(emptyList()),
                mangaHistoryRepository?.observeRecent(DISCOVER_CANDIDATE_POOL) ?: flowOf(emptyList())
            ) { library, history ->
                val excludedCategoryMembers = raw.filter { it.first == Scope.MANGA_CATEGORY }.flatMap { (_, id) ->
                    mangaCategoryRepository?.mangaIdsInCategory(id).orEmpty()
                }.toSet()
                DiscoverContext(library, history.distinctBy { it.mangaId }.map { it.mangaId }, excludedCategoryMembers)
            }.distinctUntilChanged { old, new -> old.libraryKey == new.libraryKey && old.recentIds == new.recentIds &&
                old.excludedCategoryMembers == new.excludedCategoryMembers }
            emitAll(context.flatMapLatest { current -> flow {
                val signature = DiscoverSignature(raw.toSet(), preferences, mangaRepository, current.libraryKey,
                    current.recentIds, current.excludedCategoryMembers)
                val cached = discoverCache?.takeIf { it.signature == signature }
                emit(cached?.items.orEmpty())
                val ttl = if (cached?.items.isNullOrEmpty()) DISCOVER_NEGATIVE_TTL else DISCOVER_TTL
                if (cached == null || Clock.System.now() - cached.at >= ttl) {
                    emit(fetchDiscover(raw, preferences, signature, current))
                }
                awaitCancellation()
            } })
        }
    }.onStart { emit(emptyList()) }

    /**
     * The exclusion snapshot Discover fetches under, extension rows expanded to
     * sources. Called only from [fetchDiscover], i.e. after Discover's first
     * emission — awaiting the source list here is what makes the expansion free
     * on the path that gates the surface.
     */
    private suspend fun expandForDiscover(
        raw: Set<Pair<Scope, String>>?
    ): Set<Pair<Scope, String>>? {
        if (raw == null) return null
        val backend = mangaBackend ?: return raw
        return expandExtensionExclusions(raw, backend.observeSources().first())
    }

    /**
     * Home's state. The base pipeline (books, sessions, settings, exclusions)
     * emits as soon as the local database answers, carrying empty manga sections;
     * the §11.4 manga cards ride in on a second emission through
     * [mangaSectionsFlow], and Discover on top of that through [discoverFlow]
     * whenever the network gets there.
     *
     * EXTENSION exclusions are expanded to MANGA_SOURCE rows inside
     * [mangaSectionsFlow] — once, where the backend's source list is available —
     * so the badges, the manga stats and the continue shelf all resolve them
     * through the same source-id path.
     */
    val state: Flow<HomeUiState> = run {
        val exclusionRepo = statsExclusionRepository
        // Emits (exclusions, manga) twice per exclusion set: EMPTY first so the
        // book pipeline is never held, then the resolved sections. Two separate
        // emissions rather than a `combine` because a combine would wait for the
        // manga flow — exactly the dependency this split exists to remove.
        //
        // Driven by `observeExclusions()` rather than a one-shot `.first()`: the
        // reader can toggle a stats exclusion on the Stats tab, and Home must
        // re-gate its manga cards when they come back. A one-shot read would have
        // frozen the set for the process lifetime.
        //
        // The EXTENSION→MANGA_SOURCE expansion happens inside [mangaSectionsFlow],
        // not here: it needs the backend's source list, and on Android that list
        // does not emit until extension loading finishes. Expanding here would
        // put the whole extension load back in front of `loaded = true`, which is
        // exactly the multi-second skeleton this split removed. So the base
        // emission carries the raw rows and the book pipeline gates on those —
        // correct, because an EXTENSION row names an extension package and no
        // book can ever match one.
        val rawExclusions: Flow<Set<Pair<Scope, String>>?> =
            if (exclusionRepo == null) flowOf(null) else exclusionRepo.observeExclusions()
        val sections: Flow<Pair<Set<Pair<Scope, String>>?, MangaSections>> =
            rawExclusions.flatMapConcat { raw ->
                flow {
                    // EMPTY first, so `loaded` never waits on the manga fan-out — that split is
                    // the whole point of this flow and `HomeColdStartTest` asserts it.
                    emit(raw to MangaSections.EMPTY)
                    // `emitAll`, not `.first()`: the sections flow emits twice — the continue
                    // list and then the new-chapter badges. `.first()` silently dropped the
                    // badges.
                    emitAll(mangaSectionsFlow(raw).map { raw to it })
                }
            }
        // The hero's own signal, kept separate from `sections` on purpose.
        //
        // Two things go wrong if the last-read row is folded back into `sections`: the shelf is
        // built from `mangaContinue`, so re-emitting a one-item list would collapse it, and
        // `sections` is keyed on the exclusions flow alone, so a manga read changed nothing it
        // listens to and the hero stayed on the last book until the flow was re-collected — the
        // "only updates when I reopen the app" report.
        //
        // `observeProgress()` maps over `mangaDataRevision`, and a history write bumps it
        // (`JdbcMangaHistoryRepository.record` ends with `bumpMangaData`), so combining with it
        // re-resolves the last-read row on every manga write. `combine` rather than
        // `flatMapLatest` so this needs no experimental opt-in.
        val lastRead: Flow<Pair<Set<Pair<Scope, String>>?, MangaContinueItem?>> =
            combine(
                rawExclusions,
                // No history repository means the fast row is already known to be empty;
                // do not hold book layout behind the first manga progress snapshot. With
                // history wired, mangaLastReadItem still resolves the real row before emit,
                // preserving the last-read manga on the very first hero frame.
                mangaChapterRepository?.observeProgress()?.onStart { emit(emptyMap()) }
                    ?: flowOf(emptyMap<String, Float>())
            ) { raw, _ -> raw }
                .flatMapConcat { raw ->
                    flow {
                        // Cheap pass first. `combine(inputs, sections, lastRead)` waits for this
                        // flow before it emits at all, so anything awaited here is awaited in
                        // front of `loaded = true` — which is why the extension→source expansion
                        // is *not* in this pass. It is the extension load, measured in seconds,
                        // and putting it back on this path made a fresh launch sit on the
                        // skeleton ("taking forever to load home page").
                        emit(raw to mangaLastReadItem(raw, expandExtensions = false))
                        // Expanded pass, only when there is actually an EXTENSION row to resolve.
                        // Lands as an in-place update; the common case never reaches it.
                        if (raw?.any { it.first == Scope.EXTENSION } == true) {
                            emit(raw to mangaLastReadItem(raw, expandExtensions = true))
                        }
                    }
                }
        val base = combine(inputs, sections, lastRead) { value, (raw, manga), (_, last) ->
            value.build(
                exclusions = raw,
                discover = emptyList(),
                manga = manga,
                lastRead = last
            )
        }
        combine(base, discoverFlow) { value, discover ->
            value.copy(discover = discover)
        }
    }

    /** Compute the local Home state independently of network discovery. */
    private suspend fun Inputs.build(
        exclusions: Set<Pair<Scope, String>>?,
        discover: List<MangaDiscoverItem>,
        manga: MangaSections = MangaSections.EMPTY,
        /**
         * The single manga the reader opened most recently, resolved independently of [manga] so
         * it is current even while the sections are not. Feeds the anchor only — the shelf behind
         * the hero still comes from [manga]'s `mangaContinue`.
         */
        lastRead: MangaContinueItem? = null
    ): HomeUiState {
        val coverTint = settings.coverTint
        val today = today()
        val weekStart = today.minus(DatePeriod(days = 6))
        val weekStartInstant = weekStart.atStartOfDayIn(timeZone)

        // §12.9: resolve the scope once per emission and reuse it for every
        // selection. Direct BOOK rows also cover sessions whose book row is gone.
        // Sessions are also gated on the *local* library first (localSessions), so a
        // book deleted on this device leaves Home's numbers without waiting for sync.
        val scope = exclusions?.let(::StatsScope)
        val excluded = if (scope == null) emptySet() else excludedBookIds(books, scope)
        val directBooks = exclusions
            ?.mapNotNull { (kind, id) -> if (kind == Scope.BOOK) id else null }
            ?.toSet()
            ?: emptySet()
        val gatedSessions = localSessions(sessions, books)
            .filterNot { it.bookId in excluded || it.bookId in directBooks }
        val gatedInProgress = inProgress.filterNot { it.id in excluded }
        val gatedFinished = finished.filterNot { it.id in excluded }
        fun passes(book: Book) = book.id !in excluded && book.id !in directBooks

        val minutesByDay = gatedSessions
            .groupBy { it.activityDateTime(timeZone).date }
            .mapValues { (_, group) -> group.sumOf { it.durationMs } / 60_000 }

        val readDays = gatedSessions.mapTo(mutableSetOf()) { it.activityDateTime(timeZone).date }
        // Reading weather: how long since the last sitting, over the same
        // gated sessions every other number here uses. Null = no history yet.
        val lastReadDate = readDays.maxOrNull()
        val daysSinceLastRead = lastReadDate?.let { today.toEpochDays() - it.toEpochDays() }

        // §12.4 hero: the most recently opened in-progress book that passes. When
        // nothing is in progress (fresh library), the most recently added
        // unfinished book stands in with no progress bar. When in-progress books
        // exist but every one of them is excluded, there is deliberately NO
        // fallback to an excluded book — the designed empty shows instead.
        val heroBook = gatedInProgress.maxByOrNull { it.lastOpenedAt ?: it.updatedAt }
            ?: if (inProgress.isEmpty()) {
                books.filter { passes(it) && it.status != BookStatus.FINISHED }
                    .maxByOrNull { it.addedAt }
            } else null

        // Carousel: next in passing line, never the hero, never excluded books.
        val continueReading = gatedInProgress
            .filter { it.id != heroBook?.id }
            .sortedByDescending { it.lastOpenedAt ?: it.updatedAt }
            .take(CONTINUE_CAP)
            .map { book -> book.toReadingInProgress(gatedSessions) }

        // Suggestions come from the most recently finished passing book: same
        // series first, then shared authors — the anchor itself is never suggested.
        val anchor = gatedFinished.maxByOrNull { it.lastOpenedAt ?: it.updatedAt }
        val candidatePool = rankBookRecommendations(anchor, books.filter { passes(it) }, CANDIDATE_CAP)

        val startedThisWeek = gatedSessions
            .groupBy { it.bookId }
            .count { (_, group) -> group.minOf { it.startedAt } >= weekStartInstant }
        val finishedThisWeek = gatedFinished.count { it.updatedAt >= weekStartInstant }

        // §11.4 manga sections. Supplied by [mangaSectionsFlow] rather than
        // resolved here, because this function runs on Home's cold-start path and
        // the manga side is a serial fan-out of roughly a dozen queries. The
        // reading numbers above need none of it, so the base emission ships them
        // with the manga fields empty and the sections land on a later emission —
        // see [state].
        val newChapters = manga.newChapters
        val mangaContinue = manga.mangaContinue
        val hasManga = manga.hasManga
        // One ranked list for the anchor and the shelf behind it.
        // `lastRead` is the freshest row for its own title, so it goes first and `distinctBy`
        // keeps it — the sections' copy of the same manga is stale by however long ago they were
        // resolved. Ranking is by `lastActivity`, so position here only breaks ties.
        val rankedManga = mergeMangaReadingRows(lastRead, mangaContinue)
        val readingNow = buildReadingNow(heroBook, gatedInProgress, gatedSessions, rankedManga)

        return HomeUiState(
            loaded = true,
            hasBooks = books.isNotEmpty(),
            hasManga = hasManga,
            goalMinutes = settings.goalMinutes,
            todayMinutes = minutesByDay[today] ?: 0L,
            streakDays = currentStreak(readDays, today),
            week = (0..6).map { offset ->
                val day = weekStart.plus(DatePeriod(days = offset))
                StatDay(day, minutesByDay[day] ?: 0L)
            },
            startedThisWeek = startedThisWeek,
            finishedThisWeek = finishedThisWeek,
            hero = heroBook?.toReadingInProgress(gatedSessions),
            continueReading = continueReading,
            becauseFinishedTitle = anchor?.displayTitle,
            candidates = candidatePool,
            becauseFinishedBook = anchor,
            recommendationReasons = candidatePool.mapNotNull { candidate ->
                recommendationReason(anchor, candidate)?.let { candidate.id to it }
            }.toMap(),
            newChapters = newChapters,
            mangaContinue = mangaContinue,
            mangaSettled = manga.settled,
            readingNow = readingNow,
            discover = discover,
            exclusionsActive = exclusions?.isNotEmpty() == true,
            coverTint = coverTint,
            readingDesk = settings.readingDesk,
            ambientColor = settings.ambientColor,
            daysSinceLastRead = daysSinceLastRead
        )
    }

    /**
     * §11.4/§12.4: books and manga in one list, newest activity first.
     *
     * The hero book is folded in explicitly because it can be a book that is *not*
     * in progress (the fresh-library fallback), and the merge must not silently
     * drop the one title the page is built around.
     */
    private fun buildReadingNow(
        heroBook: Book?,
        inProgress: List<Book>,
        sessions: List<ReadingSession>,
        manga: List<MangaContinueItem>
    ): List<ReadingNowItem> {
        val books = (listOfNotNull(heroBook) + inProgress)
            .distinctBy { it.id }
            .map { book ->
                ReadingNowItem(
                    kind = HomeItemKind.BOOK,
                    id = book.id,
                    title = book.displayTitle,
                    subtitle = book.displayAuthor,
                    progress = book.normalizedProgress.toFloat(),
                    estimate = finishEstimate(
                        book.totalWords,
                        book.normalizedProgress,
                        sessions.filter { it.bookId == book.id },
                        sessions
                    ),
                    coverPath = book.coverPath,
                    lastActivity = book.lastOpenedAt ?: book.updatedAt,
                    hasStarted = book.hasReadingHistory(),
                )
            }
        val mangaRows = manga.map { item ->
            ReadingNowItem(
                kind = HomeItemKind.MANGA,
                id = item.mangaId,
                title = item.title,
                subtitle = item.sourceName,
                progress = item.progress,
                estimate = item.estimate,
                // The projection is the more useful caption; the chapter name is the
                // fallback for a manga with nothing unread left to project.
                caption = item.horizon ?: item.caption,
                coverPath = item.coverPath,
                thumbnailUrl = item.thumbnailUrl,
                sourceId = item.sourceId,
                sourceName = item.sourceName,
                chapterId = item.chapterId,
                webUrl = item.webUrl,
                lastActivity = item.lastReadAt
            )
        }
        return (books + mangaRows)
            .sortedByDescending { it.lastActivity }
    }

    /**
     * §11.4 manga Continue reading: the most recently read library manga, cap 12,
     * same gating as the badge card — history rows without a library entry and
     * out-of-library reads never surface, and §11.2 manga exclusions hide their
     * titles here too (Rule 18).
     */
    private suspend fun buildMangaContinue(
        exclusions: Set<Pair<Scope, String>>?
    ): List<MangaContinueItem> {
        val history = mangaHistoryRepository ?: return emptyList()
        val mangaRepo = mangaRepository ?: return emptyList()
        val chapterRepo = mangaChapterRepository ?: return emptyList()
        val scope = exclusions?.let(::StatsScope)
        val progress = chapterRepo.observeProgress().first()
        val unread = chapterRepo.observeUnreadCounts().first()
        // §11.4 predictions: chapters/day over the same seven-day window the book
        // pace uses, resolved against the same exclusions so a hidden manga cannot
        // inflate the projection for a visible one. Absent repository or a failed
        // query means no projection — never a guessed one.
        val chaptersPerDay = mangaStatisticsRepository?.let { repo ->
            runCatching {
                mangaPaceChaptersPerDay(repo.getStatistics(exclusions ?: emptySet()).weekReadChapters)
            }.getOrNull()
        }
        val rows = mutableListOf<MangaContinueItem>()
        for (item in history.observeRecent(RECENT_POOL).first().distinctBy { it.mangaId }) {
            if (rows.size >= MANGA_CONTINUE_CAP) break
            val entry = mangaRepo.get(item.mangaId) ?: continue
            if (!entry.inLibrary) continue
            val categories = mangaCategoryRepository?.categoriesFor(entry.id).orEmpty()
            if (scope?.includesManga(entry.id, categories, entry.sourceId) == false) continue
            rows += MangaContinueItem(
                mangaId = entry.id,
                title = entry.title,
                thumbnailUrl = entry.thumbnailUrl,
                coverPath = entry.coverPath,
                sourceId = entry.sourceId,
                sourceName = entry.sourceName,
                chapterId = item.chapterId,
                caption = item.chapterName?.takeIf { it.isNotBlank() }
                    ?: unread[entry.id]?.takeIf { it > 0 }?.let { "$it unread" },
                progress = (progress[entry.id] ?: 0f).coerceIn(0f, 1f),
                webUrl = mangaBackend?.let { backend ->
                    runCatching { backend.sourceWebUrl(entry.sourceId, entry.url) }.getOrNull()
                },
                lastReadAt = item.readAt,
                estimate = mangaFinishEstimate(unread[entry.id] ?: 0, chaptersPerDay),
                horizon = mangaFinishHorizon(unread[entry.id] ?: 0, chaptersPerDay)
            )
        }
        return rows
    }

    /** Browse supplies candidates; creator/genre affinity decides which ones deserve a place.
     * All source and detail work is bounded and stays off Home's first-emission path. */
    private suspend fun fetchDiscover(rawExclusions: Set<Pair<Scope, String>>?, preferences: DiscoverPreferences,
        signature: DiscoverSignature, context: DiscoverContext): List<MangaDiscoverItem> {
        val backend = mangaBackend ?: return emptyList()
        val mangaRepo = mangaRepository ?: return emptyList()
        val now = Clock.System.now()
        // The source list is awaited here, after Discover's first emission has
        // already been handed to the surface — see [discoverFlow]. A backend that
        // never answers the source list costs Discover its live rows, not Home
        // its surface, so the expansion failing is not fatal to this call.
        val exclusions = runCatching { expandForDiscover(rawExclusions) }
            .getOrElse { error ->
                if (error is CancellationException) throw error
                rawExclusions
            }
        val fetched: List<MangaDiscoverItem> = runCatching {
            val scope = exclusions?.let(::StatsScope)
            val library = context.library
            val sources = backend.observeSources().first()
            // A source is banned when any of its library manga fails StatsScope
            // — direct, category, source and (expanded) extension rules all
            // land here, so one excluded title bans its whole extension. Direct
            // MANGA rows are also resolved outside the library, so an excluded
            // manga that was since removed still bans the source it came from.
            val bannedSources: Set<Long> = if (exclusions == null || scope == null) {
                emptySet()
            } else {
                val resolveCategories = scope.hasRules(Scope.MANGA_CATEGORY)
                buildSet {
                    for (manga in library) {
                        val categories = if (resolveCategories) {
                            mangaCategoryRepository?.categoriesFor(manga.id).orEmpty()
                        } else {
                            emptySet()
                        }
                        if (!scope.includesManga(manga.id, categories, manga.sourceId)) {
                            add(manga.sourceId)
                        }
                    }
                    if (scope.hasRules(Scope.MANGA)) {
                        for ((kind, id) in exclusions) {
                            if (kind != Scope.MANGA || library.any { it.id == id }) continue
                            mangaRepo.get(id)?.let { add(it.sourceId) }
                        }
                    }
                }
            }
            val allowed = sources.filter { source ->
                !source.isLocal && source.id !in bannedSources &&
                    (scope?.includesManga("", emptySet(), source.id) != false) &&
                    (preferences.mode != DiscoverMode.SELECTED_EXTENSIONS || source.extensionPkg in preferences.packages)
            }
            // An unselected source may still inform taste, but excluded titles never do.
            val recentReads = context.recentIds.mapNotNull { id -> library.find { it.id == id } }
                .filter { !it.isLocal && it.sourceId !in bannedSources }
                .take(5)
            val readSources = recentReads.mapNotNull { entry -> allowed.find { it.id == entry.sourceId } }.distinctBy { it.id }
            val preferredLanguages = backend.getSourceLanguages().ifEmpty {
                sources.filter { source -> recentReads.any { it.sourceId == source.id } }.map { it.lang }.toSet()
            }
            val selectedSources = if (preferences.mode == DiscoverMode.SELECTED_EXTENSIONS) allowed
                .filter { preferredLanguages.isEmpty() || it.lang in preferredLanguages }
                .sortedWith(compareBy({ it.name.lowercase() }, { it.id })) else emptyList()
            val candidateSources = (readSources + selectedSources).distinctBy { it.id }.take(3)
            if (candidateSources.isEmpty()) return@runCatching emptyList()
            val ownedTitles = library.map { recommendationKey(it.title) }.toSet()
            val ownedUrls = library.map { it.sourceId to it.url.trimEnd('/') }.toSet()
            data class Pick(val item: MangaDiscoverItem, val score: Double)
            val matches = java.util.concurrent.ConcurrentLinkedQueue<Pick>()
            withTimeoutOrNull(DISCOVER_FETCH_TIMEOUT_MS) {
                coroutineScope {
                    val pages = candidateSources.map { source -> async {
                        val page = discoverRequest(2_000) {
                            backend.fetchBrowse(source.id, 1, if (source.supportsLatest) BrowseMode.LATEST else BrowseMode.POPULAR)
                        }
                        source to page?.items.orEmpty().filter {
                            it.url.isNotBlank() && recommendationKey(it.title).isNotBlank() &&
                                recommendationKey(it.title) !in ownedTitles &&
                                com.folio.reader.manga.mangaId(source.id, it.url) !in context.recentIds &&
                                (source.id to it.url.trimEnd('/')) !in ownedUrls
                        }.distinctBy { recommendationKey(it.title) }.take(12)
                    } }.awaitAll()
                    // Interleave sources so a slow catalogue cannot consume the whole detail budget.
                    val candidates = (0 until 12).flatMap { index -> pages.mapNotNull { (source, items) ->
                        items.getOrNull(index)?.let { source to it }
                    } }.take(24)
                    val permits = Semaphore(4)
                    candidates.map { (source, candidate) -> async {
                        permits.withPermit {
                            val detail = discoverRequest(1_500) {
                                backend.restoreMangaMetadata(MangaEntry(
                                    id = com.folio.reader.manga.mangaId(source.id, candidate.url),
                                    sourceId = source.id, sourceName = source.name, url = candidate.url,
                                    title = candidate.title, sourceMemo = candidate.sourceMemo))
                                backend.fetchMangaDetail(source.id, candidate.url)
                            }
                            val affinity = detail?.let { mangaAffinity(it, recentReads) }
                            val reason = affinity?.reason ?: if (preferences.mode == DiscoverMode.SELECTED_EXTENSIONS) {
                                if (source.supportsLatest) "Latest from ${source.name}" else "Popular on ${source.name}"
                            } else return@withPermit null
                            // Detail can expose a canonical title or URL that the browse listing omitted.
                            if (detail != null && (recommendationKey(detail.title) in ownedTitles ||
                                    (source.id to detail.url.trimEnd('/')) in ownedUrls)) return@withPermit null
                            matches.add(Pick(MangaDiscoverItem(source.id, source.name, candidate.url, candidate.title,
                                candidate.thumbnailUrl ?: detail?.thumbnailUrl, reason, personalized = affinity != null,
                                sourceMemo = detail?.sourceMemo?.takeUnless { it.isBlank() || it == "{}" } ?: candidate.sourceMemo),
                                affinity?.score ?: 0.0))
                        }
                    } }.awaitAll()
                }
            }
            if (matches.isEmpty()) return@runCatching discoverCache?.takeIf { it.signature == signature }?.items.orEmpty()
            matches.sortedWith(compareByDescending<Pick> { it.score }
                .thenBy { recommendationKey(it.item.title) }.thenBy { it.item.sourceId }.thenBy { it.item.url })
                .distinctBy { recommendationKey(it.item.title) }.take(DISCOVER_CAP).map { it.item }
        }.getOrElse { error ->
            // runCatching absorbs CancellationException, which would mis-cache a
            // cancelled Home emission as an empty Discover result; rethrow it.
            if (error is CancellationException) throw error
            emptyList()
        }
        discoverCache = DiscoverCacheEntry(now, signature, fetched)
        return fetched
    }

    /** Failure is local to one source/title. Parent cancellation must still cancel the refresh. */
    private suspend fun <T> discoverRequest(timeoutMs: Long, request: suspend () -> T): T? =
        withTimeoutOrNull(timeoutMs) {
            try { request() } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            }
        }

    private fun Book.toReadingInProgress(sessions: List<ReadingSession>) = ReadingInProgress(
        id,
        displayTitle,
        displayAuthor,
        normalizedProgress.toFloat(),
        finishEstimate(totalWords, normalizedProgress, sessions.filter { it.bookId == id }, sessions),
        coverPath
    )

    /**
     * §11.2 one-way resolution — the same pass [StatisticsViewModel] runs, so
     * Home and Stats can never disagree about what counts.
     *
     * The group resolution (tags, collections) is two repository roundtrips per
     * book, which on a large library was the single slowest step of Home's first
     * emission — so it only runs when a BOOK_TAG or BOOK_COLLECTION rule exists
     * to match against. Direct, series and status rules never need it.
     */
    private suspend fun excludedBookIds(books: List<Book>, scope: StatsScope): Set<String> {
        val excluded = HashSet<String>()
        val resolveTags = scope.hasRules(Scope.BOOK_TAG)
        val resolveCollections = scope.hasRules(Scope.BOOK_COLLECTION)
        // Batch the group memberships once (a single scan of book_tags / book_collections) instead
        // of two repository round-trips per book, which was the slow step on a large library.
        val tagsByBook: Map<String, Set<String>> = if (resolveTags) {
            val byBook = HashMap<String, MutableSet<String>>()
            tagRepository?.getBookTagLinks()?.forEach { (tagId, bookIds) ->
                bookIds.forEach { b -> byBook.getOrPut(b) { HashSet() }.add(tagId) }
            }
            byBook
        } else {
            emptyMap()
        }
        val collectionsByBook: Map<String, Set<String>> =
            if (resolveCollections) collectionRepository?.getBookCollectionLinks().orEmpty() else emptyMap()
        for (book in books) {
            val tagIds = if (resolveTags) tagsByBook[book.id].orEmpty() else emptySet()
            val collectionIds = if (resolveCollections) collectionsByBook[book.id].orEmpty() else emptySet()
            if (!scope.includesBook(book.id, tagIds, collectionIds, book.seriesId, book.status)) {
                excluded.add(book.id)
            }
        }
        return excluded
    }

    companion object {
        /** In-progress books surfaced in "Continue reading". */
        private const val CONTINUE_CAP = 12
        /** Books suggested by "Because you finished". */
        private const val CANDIDATE_CAP = 6
        /** Manga surfaced in the manga Continue-reading card (§11.4). */
        private const val MANGA_CONTINUE_CAP = 12
        /** History pool scanned before the cap, so filtered rows don't starve the card. */
        private const val RECENT_POOL = 25
        /** Browse hits surfaced in Discover (§11.4). */
        private const val DISCOVER_CAP = 6
        /**
         * How deep the Discover anchor search walks the reading history: enough
         * to step past every source banned by the stats exclusions.
         */
        private const val DISCOVER_CANDIDATE_POOL = 25
        /**
         * Bound on the live Discover browse call: OkHttp's own call timeout is two
         * minutes, which would otherwise hold Home's loaded=true that long on a bad
         * network. Discover degrades to cache/empty instead of stalling the surface.
         */
        private const val DISCOVER_FETCH_TIMEOUT_MS = 6_000L
        /** Successful Discover results are reused for six hours (§11.4). */
        private val DISCOVER_TTL = 6.hours
        /**
         * Failed/empty/timed-out Discover fetches retry after thirty minutes, not
         * five, so an offline reader does not re-pay the stall on every Home visit.
         */
        private val DISCOVER_NEGATIVE_TTL = 30.minutes

        /**
         * The Discover cache must outlive Home's composition — HomeRoute recreates
         * the view model per visit, so an instance field would re-fetch every time.
         * [signature] records the exclusion set the rows were fetched under; a
         * change is a cache miss so rows from a since-excluded extension never
         * linger (0 = fetched with no exclusions wired).
         */
        private data class DiscoverCacheEntry(
            val at: Instant,
            val signature: DiscoverSignature,
            val items: List<MangaDiscoverItem>
        )

        @Volatile
        private var discoverCache: DiscoverCacheEntry? = null

        internal fun resetDiscoverCache() {
            discoverCache = null
        }
    }
}

/** Keep the fresh identity/progress, without discarding a resolved projection of the same read. */
internal fun mergeMangaReadingRows(lastRead: MangaContinueItem?, sections: List<MangaContinueItem>): List<MangaContinueItem> {
    val fresh = lastRead?.let { latest ->
        val full = sections.firstOrNull { it.mangaId == latest.mangaId && it.chapterId == latest.chapterId &&
            it.lastReadAt == latest.lastReadAt }
        if (full == null) latest else latest.copy(estimate = full.estimate, horizon = full.horizon,
            caption = latest.caption ?: full.caption, webUrl = full.webUrl)
    }
    return (listOfNotNull(fresh) + sections).distinctBy { it.mangaId }
}
