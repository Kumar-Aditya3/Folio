package com.folio.reader.nav

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.folio.reader.ui.components.FolioBackdropScope
import com.folio.reader.ui.components.FolioSharedElementProvider
import com.folio.reader.ui.components.FolioSharedElementScope
import com.folio.reader.ui.theme.FolioSection
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.rememberMotionAnimation
import com.folio.reader.ui.theme.rememberMotionEnabled
import com.folio.reader.ui.theme.rememberMotionSpec

/**
 * The four bottom-bar destinations — the set the §17 tab dissolve applies to.
 * A switch *between* these is a change of page in place, not travel down a
 * stack, so it dissolves where it stands instead of sliding like a push does.
 */
private val topLevelRoutes = setOf(
    FolioRoutes.HOME,
    FolioRoutes.LIBRARY,
    FolioRoutes.STATS,
    FolioRoutes.MORE,
)

/**
 * True when both the page being left and the page being entered are top-level
 * tabs. A push (library → book detail) keeps the slide; a return (detail →
 * library) keeps the reverse slide; only tab↔tab dissolves in place.
 */
private fun androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.isTabMorph(): Boolean =
    initialState.destination.route in topLevelRoutes &&
        targetState.destination.route in topLevelRoutes

/**
 * Pops the reader — and anything pushed on top of it — back to [route].
 *
 * ### Why the reader's back cannot just pop
 *
 * The reader is reachable from Home *and* from the Library, so "pop the reader" is only
 * half an answer: the destination it pops to is whichever tab was underneath when it was
 * opened, and when that tab is Home the reader's back lands on Home. The reader's report is
 * exactly that — *"a physical back should bring me back to library, not home"* — and it was
 * measured press by press on the device: search → back → reader (correct), reader → back →
 * Home (wrong).
 *
 * ### What this does
 *
 * A route-based pop down to the tab. `popBackStack(route, inclusive = false)` removes every
 * entry above the Library *wherever it sits in the stack*, so one call covers both entry
 * paths: when the reader came from the Library, that is the entry directly beneath it; when
 * it came from Home, the Library is still below it, because the bottom bar navigates with
 * `saveState`/`restoreState` and keeps every tab it has visited. No special case per path.
 *
 * It replaces popping exactly one destination (`popBackStack()`), which is what produced the
 * bug: that pops to *whatever* is underneath, and from Home that is Home.
 *
 * Where a destination's back leads is a property of the graph, so the pop *target* lives
 * here rather than being duplicated per screen. The route-based pop is origin-agnostic: it
 * pops to the Library wherever it sits, so a screen-level handler need not see the tab
 * beneath it - it only has to invoke this same `onBack`. The reader route does exactly
 * that: it installs a `BackHandler` that calls `viewModel.closeBook { onBackPress() }`, the
 * identical callback its chrome back arrow uses, so physical/gesture back and the arrow run
 * the same logic and both land on the Library. That handler is the deepest active
 * interceptor while the reader is on screen, so it claims the press first and the host's own
 * back walk (`MainActivity.onBackWalked` -> `navController.popBackStack()`) never runs for
 * the reader; the two do not fight because only one ever fires.
 *
 * Deliberately *not* asserted to succeed: if the Library is somehow not on the stack,
 * popping the reader is still the right fallback, and the return value is not worth a crash.
 */
private fun NavHostController.popToTab(route: String) {
    // Try to return to the tab; if it isn't on this stack (e.g. the reader was opened
    // from Stats, which has no Library entry beneath it), fall back to popping the
    // reader itself so back always does *something* instead of dead-ending on the page.
    if (!popBackStack(route, inclusive = false)) popBackStack()
}

/**
 * Wires routes to screen composables (§3.2 FOLIO_IMPLEMENTATION_SPEC).
 *
 * Phase 1 step 1: wraps the *existing* screen composables unchanged. Routes are
 * registered here; [FolioNavShell] hosts this inside the bottom-bar scaffold.
 * Callbacks that need the activity (pickers, dialogs) come in via [callbacks].
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun FolioNavHost(
    navController: NavHostController,
    navModel: FolioNavModel,
    callbacks: FolioNavCallbacks,
    modifier: Modifier = Modifier
) {
    val graph = navModel.graph
    val readingEnvironment=com.folio.reader.experience.LocalReadingEnvironment.current
    androidx.compose.runtime.DisposableEffect(readingEnvironment,navController) {
        readingEnvironment?.pica?.onContinue={id->navController.navigate(FolioDestination.reader(id)) {launchSingleTop=true}}
        onDispose {readingEnvironment?.pica?.onContinue=null}
    }

    // A tab↔tab dissolve is in flight exactly when two top-level bar destinations are visible at
    // once (the outgoing tab stays composed for its exit while the incoming one enters). A push
    // (Home→Reader) only ever has one top-level route visible, so this stays false and the
    // shelf→detail/reader cover morph is untouched. Fed to the shared-element provider so the tab
    // switch can keep its cover flight but drop the floaty contentSize resize + text flight.
    val visibleEntries by navController.visibleEntries.collectAsState()
    val tabMorphActive = visibleEntries.count { it.destination.route in topLevelRoutes } >= 2

    // §17 tab↔tab flies the covers. A book on the Home hero and the same book in
    // the Library grid publish the same cover key, so switching tabs morphs the
    // cover from where it sat to where it lands. The incoming tab is drawn on top,
    // so its background must not fade *in* — while it was transparent the outgoing
    // tab's masthead/hero showed through behind the new one's Books/Manga/Docs
    // masthead. Instead it enters at full opacity (initialAlpha = 1) over the tab
    // morph's own duration: the field reads as swapped on the first frame, yet the
    // transition stays *live* for that whole window so the shared-element covers can
    // still travel. (A hard cut — EnterTransition.None — collapses the transition to
    // zero and the covers snap; holding the content opaque for the duration keeps the
    // morph without the crossfade.) Pushes (shelf → detail/reader) keep their
    // fade+slide below.
    val traceRepository = androidx.compose.runtime.remember(graph) {
        com.folio.reader.database.ReadingTraceRepository(graph.database)
    }
    com.folio.reader.ui.components.FolioReadingTraceProvider(traceRepository.traces,
        onOpenPassage = { bookId, passage ->
            navController.navigate(FolioDestination.reader(bookId, highlightId = passage.id))
        }) {
    SharedTransitionLayout(modifier = modifier) {
        // §17 shared elements: one transition scope spans every destination, so a
        // cover tapped on a shelf is the same object that lands on the detail page.
        FolioSharedElementProvider(sharedTransitionScope = this, tabMorphActive = tabMorphActive) {
            // The navigation transitions' rows in the motion table, hoisted out of the NavHost's
            // lambdas because those lambdas are not composable and cannot read the table. This is
            // also what closes the file's reduce-motion gap: navigation used to animate the same
            // whether or not the reader had asked for less motion.
            val navPushSpec = rememberMotionAnimation<Float>(MotionKey.NavPush)
            // The slides are offsets, not alphas, so they take their own spec instance.
            val navSlide = rememberMotionAnimation<IntOffset>(MotionKey.NavPush)
            val navPopSlide = rememberMotionAnimation<IntOffset>(MotionKey.NavPop)
            val spatialMotion = rememberMotionEnabled() && !LocalMotion.current.reduced
            val navPopSpec = rememberMotionAnimation<Float>(MotionKey.NavPop)
            val tabMorphSpec = rememberMotionAnimation<Float>(MotionKey.TabDissolve)
            val tabMorphMs = rememberMotionSpec(MotionKey.TabDissolve).durationMs.toInt()
            NavHost(
                navController = navController,
                // Home is the first of the four bar items and the app's opening
                // surface. It was starting on Library, which put the shelf — and
                // its cover decodes — in the reader's path on every launch and
                // left the Home tab unvisited until tapped.
                startDestination = FolioRoutes.HOME,
                modifier = Modifier.fillMaxSize(),
                // §17 morphing tabs: a switch between the bar's destinations is the same
                // page changing its mind, not travel down a stack. The incoming tab holds
                // full opacity (so the background swaps at once and the old tab never shows
                // through) while the shared-element covers fly; a push keeps its fade+slide
                // travel, so opening a book reads as moving *into* it and back as returning.
                enterTransition = {
                    // Tab↔tab: opaque from frame 0 (initialAlpha = 1) so the background/masthead
                    // swaps instantly, but the transition stays live for the morph window so the
                    // cover still flies (clipped below the masthead — see sharedElementOrNoop). The
                    // outgoing tab is invisible from frame 0 (exit below), so nothing bleeds.
                    if (isTabMorph()) fadeIn(tabMorphSpec, initialAlpha = 1f)
                    else fadeIn(navPushSpec) + slideInHorizontally(navSlide) { if (spatialMotion) it / 24 else 0 }
                },
                exitTransition = {
                    // Outgoing tab drops to fully transparent on the *first* frame and stays there
                    // for the morph window (keyframes: 0 at 0), kept composed only so the flying
                    // cover still has a source. None of the old tab is ever painted behind the bar.
                    if (isTabMorph()) {
                        fadeOut(keyframes { durationMillis = tabMorphMs; 0f at 0 })
                    } else {
                        // The outgoing screen leaves on the *exit* row, not on a hand-rolled
                        // `motionFast + 60` — that sum was recomputed in this file and in
                        // DesignSystemTest, and is now one value in the motion table.
                        fadeOut(navPopSpec) + slideOutHorizontally(navPopSlide) { if (spatialMotion) -it / 40 else 0 }
                    }
                },
                popEnterTransition = {
                    if (isTabMorph()) fadeIn(tabMorphSpec, initialAlpha = 1f)
                    else fadeIn(navPushSpec) + slideInHorizontally(navSlide) { if (spatialMotion) -it / 40 else 0 }
                },
                popExitTransition = {
                    if (isTabMorph()) {
                        fadeOut(keyframes { durationMillis = tabMorphMs; 0f at 0 })
                    } else {
                        fadeOut(navPopSpec) + slideOutHorizontally(navPopSlide) { if (spatialMotion) it / 24 else 0 }
                    }
                }
            ) {
                // ── Bottom-bar destinations ─────────────────────────────────────────
                composable(FolioRoutes.HOME) {
                    FolioSharedElementScope(this) {
                        navModel.homeContent()
                    }
                }

                composable(FolioRoutes.LIBRARY) {
                    FolioSharedElementScope(this) {
                        navModel.libraryContent(
                            onOpenReader = { bookId -> navController.navigate(FolioDestination.reader(bookId)) },
                            onOpenReaderAt = { hit -> navController.navigate(FolioDestination.reader(hit)) },
                            onOpenDocument = { documentId ->
                                navController.navigate(FolioDestination.documentReader(documentId))
                            },
                            onOpenBookDetail = { bookId -> navController.navigate(FolioDestination.bookDetail(bookId)) },
                            onOpenSearch = { navController.navigate(FolioRoutes.SEARCH) },
                            onOpenSettings = { navController.goToTopLevelTab(FolioRoutes.MORE) },
                            onOpenTags = { navController.navigate(FolioRoutes.TAGS) },
                            onOpenQuotes = { navController.navigate(FolioRoutes.QUOTES) },
                            onOpenRevisit = { navController.navigate(FolioRoutes.REVISIT) },
                            onOpenMangaBrowse = { navController.navigate(FolioRoutes.MANGA_BROWSE) },
                            onOpenMangaExtensions = { navController.navigate(FolioRoutes.EXTENSIONS) },
                            onOpenMangaHistory = { navController.navigate(FolioRoutes.MANGA_HISTORY) },
                            onOpenMangaDetail = { mangaId -> navController.navigate(FolioDestination.mangaDetail(mangaId)) },
                            onOpenMangaDownloads = { navController.navigate(FolioRoutes.MANGA_DOWNLOADS) },
                            onOpenMangaSource = { sourceId, query ->
                                navController.navigate(FolioDestination.mangaSourceBrowse(sourceId, query))
                            }
                        )
                    }
                }

                composable(FolioRoutes.STATS) {
                    FolioSharedElementScope(this) {
                        FolioSection(FolioTheme.colors.accentProgress) {
                            navModel.statsContent(
                                onOpenBookDetail = { bookId -> navController.navigate(FolioDestination.bookDetail(bookId)) }
                            )
                        }
                    }
                }

                composable(FolioRoutes.MORE) {
                    // Not a morph route, so it carries no shared-element scope — which is
                    // also what used to leave it feeding the shared blur backdrop while it
                    // left. Pushing into a settings category then stacked the hub and the
                    // category into the masthead's one blur pane, and the bar read opaque
                    // until the hub was disposed. See FolioBackdropScope.
                    FolioBackdropScope(this) {
                        FolioSection(FolioTheme.colors.tertiary) {
                            navModel.moreContent(
                                onOpenSettings = { category -> navController.navigate(FolioDestination.settings(category)) },
                                onOpenTags = { navController.navigate(FolioRoutes.TAGS) },
                                onOpenQuotes = { navController.navigate(FolioRoutes.QUOTES) },
                                onOpenRevisit = { navController.navigate(FolioRoutes.REVISIT) },
                                onOpenExtensions = { navController.navigate(FolioRoutes.EXTENSIONS) },
                                onOpenDownloads = { navController.navigate(FolioRoutes.MANGA_DOWNLOADS) },
                                onOpenHistory = { navController.navigate(FolioRoutes.MANGA_HISTORY) }
                            )
                        }
                    }
                }

                // ── Pushed destinations (bar hidden) ────────────────────────────────
                composable(
                    route = FolioRoutes.READER,
                    arguments = listOf(
                        navArgument(FolioNavArgs.BOOK_ID) { type = NavType.StringType },
                        navArgument(FolioNavArgs.SPINE) { type = NavType.IntType; defaultValue = -1 },
                        navArgument(FolioNavArgs.FRAC) { type = NavType.IntType; defaultValue = -1 },
                        navArgument(FolioNavArgs.HL) { type = NavType.StringType; defaultValue = "" },
                        navArgument(FolioNavArgs.LOC) { type = NavType.StringType; defaultValue = "" }
                    ),
                    deepLinks = listOf(navDeepLink { uriPattern = "folio://reader/{${FolioNavArgs.BOOK_ID}}" })
                ) { entry ->
                    val bookId = entry.arguments?.getString(FolioNavArgs.BOOK_ID) ?: return@composable
                    val spine = entry.arguments?.getInt(FolioNavArgs.SPINE)?.takeIf { it >= 0 }
                    // Per-mille back to a fraction; -1 (the default) means "no intra-chapter target".
                    val targetFraction = entry.arguments?.getInt(FolioNavArgs.FRAC)
                        ?.takeIf { it in 0..1000 }?.let { it / 1000f }
                    val targetHighlightId = entry.arguments?.getString(FolioNavArgs.HL)?.takeIf { it.isNotBlank() }
                    val targetLocator = entry.arguments?.getString(FolioNavArgs.LOC)?.takeIf { it.isNotBlank() }
                    val returnToSource = remember(entry) {
                        navController.previousBackStackEntry != null
                    }
                    // §17: the reader is a morph destination too. A cover tapped on a
                    // shelf lands here as the plate the first chapter starts under, so
                    // opening a book reads as the cover flying to where you will read
                    // it rather than a page replacing a page. Gated per-platform by the
                    // caller — see ReaderContent's landing flag.
                    FolioSharedElementScope(this) {
                        navModel.readerContent(
                            bookId = bookId,
                            targetSpineIndex = spine,
                            targetFraction = targetFraction,
                            targetHighlightId = targetHighlightId,
                            targetLocator = targetLocator,
                            // Preserve the actual source, including its search/filter state.
                            // A cold deep link without a source falls back to Library.
                            onBack = {
                                if (navController.currentBackStackEntry == entry) {
                                    if (!returnToSource || !navController.popBackStack()) navController.popToTab(FolioRoutes.LIBRARY)
                                }
                            },
                            // Search from the reader goes to its own destination so search's
                            // own back can return here instead of to the Library. The book
                            // rides on the route so the visit opens on *this* book's content —
                            // which is also what keeps the vector index scoped to one book
                            // instead of being rebuilt for the whole library on entry.
                            onOpenSearch = {
                                navController.navigate(FolioDestination.searchFromReader(bookId))
                            },
                            onOpenSettings = { navController.goToTopLevelTab(FolioRoutes.MORE) },
                            // An echo opens another book's reader at the resonant passage. Push a
                            // fresh reader so back returns to the book the reader was reading from.
                            onOpenEcho = { echoBookId, echoSpine, echoFrac ->
                                navController.navigate(
                                    FolioDestination.reader(echoBookId, echoSpine, echoFrac?.let { (it * 1000).toInt() })
                                )
                            }
                        )
                    }
                }

                composable(
                    route = FolioRoutes.DOCUMENT_READER,
                    arguments = listOf(
                        navArgument(FolioNavArgs.DOCUMENT_ID) { type = NavType.StringType }
                    )
                ) { entry ->
                    val documentId =
                        entry.arguments?.getString(FolioNavArgs.DOCUMENT_ID)
                            ?: return@composable
                    FolioSharedElementScope(this) {
                        navModel.documentReaderContent(
                            documentId = documentId,
                            onBack = { navController.popBackStack() },
                            onOpenSettings = {
                                navController.navigate(
                                    FolioDestination.settings(
                                        com.folio.reader.settings.FolioSettingsCategory.DOCUMENTS
                                    )
                                )
                            }
                        )
                    }
                }

                composable(
                    route = FolioRoutes.BOOK_DETAIL,
                    arguments = listOf(navArgument(FolioNavArgs.BOOK_ID) { type = NavType.StringType }),
                    deepLinks = listOf(navDeepLink { uriPattern = "folio://book/{${FolioNavArgs.BOOK_ID}}" })
                ) { entry ->
                    val bookId = entry.arguments?.getString(FolioNavArgs.BOOK_ID) ?: return@composable
                    FolioSharedElementScope(this) {
                        FolioSection(FolioTheme.colors.secondary) {
                            navModel.bookDetailContent(
                                bookId = bookId,
                                onBack = { navController.popBackStack() },
                                onStartReading = { navController.navigate(FolioDestination.reader(bookId)) },
                                onOpenTags = { navController.navigate(FolioRoutes.TAGS) },
                                onOpenPassage = { target -> navController.navigate(FolioDestination.reader(target)) },
                            )
                        }
                    }
                }

                composable(FolioRoutes.SEARCH) {
                    FolioSection(FolioTheme.colors.accentDiscovery) {
                        navModel.searchContent(
                            onBack = { navController.popBackStack() },
                            onOpenReader = { hit -> navController.navigate(FolioDestination.reader(hit)) },
                        )
                    }
                }

                // Search opened from the reader chrome. Same screen, same state holder — the
                // only difference is what its back means, and that is a property of the stack
                // rather than of the screen. Because this destination is pushed *on top of*
                // the reader, its back is an ordinary pop and returns to the reader; the
                // Library's search ([FolioRoutes.SEARCH]) pops to the Library because that is
                // what sits under it. Splitting the route is what lets both be right without
                // a screen-level handler guessing which one it is.
                //
                // Opening a result pushes the reader again rather than reusing the one below,
                // so backing out of it returns here — to the results the reader was reading —
                // instead of dropping them.
                composable(
                    FolioRoutes.SEARCH_FROM_READER,
                    arguments = listOf(
                        navArgument(FolioNavArgs.BOOK_ID) { type = NavType.StringType }
                    )
                ) { entry ->
                    FolioSection(FolioTheme.colors.accentDiscovery) {
                        navModel.searchContent(
                            onBack = { navController.popBackStack() },
                            onOpenReader = { hit -> navController.navigate(FolioDestination.reader(hit)) },
                            contentBookId = entry.arguments?.getString(FolioNavArgs.BOOK_ID),
                        )
                    }
                }

                composable(
                    route = FolioRoutes.SETTINGS,
                    arguments = listOf(navArgument(FolioNavArgs.CATEGORY) { type = NavType.StringType })
                ) { entry ->
                    val category = entry.arguments?.getString(FolioNavArgs.CATEGORY) ?: "general"
                    FolioBackdropScope(this) {
                        FolioSection(FolioTheme.colors.tertiary) {
                            navModel.settingsContent(
                                category = category,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }

                composable(FolioRoutes.TAGS) {
                    FolioBackdropScope(this) {
                        FolioSection(FolioTheme.colors.accentDiscovery) {
                            navModel.tagsContent(
                                onBack = { navController.popBackStack() },
                                onOpenBookDetail = { bookId -> navController.navigate(FolioDestination.bookDetail(bookId)) },
                                onOpenReader = { target -> navController.navigate(FolioDestination.reader(target)) }
                            )
                        }
                    }
                }

                composable(FolioRoutes.QUOTES) {
                    FolioBackdropScope(this) {
                        FolioSection(FolioTheme.colors.accentAnnotation) {
                            navModel.quotesContent(
                                onBack = { navController.popBackStack() },
                                onOpenReader = { target -> navController.navigate(FolioDestination.reader(target)) },
                                onOpenMangaDetail = { mangaId -> navController.navigate(FolioDestination.mangaDetail(mangaId)) }
                            )
                        }
                    }
                }

                composable(FolioRoutes.REVISIT) {
                    FolioBackdropScope(this) {
                        FolioSection(FolioTheme.colors.accentStreak) {
                            navModel.revisitContent(
                                onBack = { navController.popBackStack() },
                                onOpenReader = { target -> navController.navigate(FolioDestination.reader(target)) },
                                onOpenMangaDetail = { mangaId -> navController.navigate(FolioDestination.mangaDetail(mangaId)) }
                            )
                        }
                    }
                }

                composable(
                    route = FolioRoutes.MANGA_DETAIL,
                    arguments = listOf(navArgument(FolioNavArgs.MANGA_ID) { type = NavType.StringType })
                ) { entry ->
                    val mangaId = entry.arguments?.getString(FolioNavArgs.MANGA_ID) ?: return@composable
                    FolioSharedElementScope(this) {
                        FolioSection(FolioTheme.colors.secondary) {
                            navModel.mangaDetailContent(
                                mangaId = mangaId,
                                onBack = { navController.popBackStack() },
                                onRead = { chapterId ->
                                    navController.navigate(FolioDestination.mangaReader(mangaId, chapterId))
                                }
                            )
                        }
                    }
                }

                composable(
                    route = FolioRoutes.MANGA_READER,
                    arguments = listOf(
                        navArgument(FolioNavArgs.MANGA_ID) { type = NavType.StringType },
                        navArgument(FolioNavArgs.CHAPTER_ID) { type = NavType.StringType },
                        navArgument(FolioNavArgs.PAGE) { type = NavType.IntType; defaultValue = -1 }
                    )
                ) { entry ->
                    val mangaId = entry.arguments?.getString(FolioNavArgs.MANGA_ID) ?: return@composable
                    val chapterId = entry.arguments?.getString(FolioNavArgs.CHAPTER_ID) ?: return@composable
                    FolioSharedElementScope(this) {
                        navModel.mangaReaderContent(
                            mangaId = mangaId,
                            chapterId = chapterId,
                            initialPage = entry.arguments?.getInt(FolioNavArgs.PAGE)?.takeIf { it >= 0 },
                            onBack = { navController.popBackStack() },
                            onNextChapter = { next ->
                                navController.navigate(FolioDestination.mangaReader(mangaId, next))
                            }
                        )
                    }
                }

                composable(
                    route = FolioRoutes.MANGA_SOURCE_BROWSE,
                    arguments = listOf(
                        navArgument(FolioNavArgs.SOURCE_ID) { type = NavType.LongType },
                        navArgument(FolioNavArgs.QUERY) {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { entry ->
                    val sourceId = entry.arguments?.getLong(FolioNavArgs.SOURCE_ID) ?: return@composable
                    val query = entry.arguments?.getString(FolioNavArgs.QUERY).orEmpty()
                    FolioSection(FolioTheme.colors.secondary) {
                        navModel.mangaSourceBrowseContent(
                            sourceId = sourceId,
                            query = query,
                            onBack = { navController.popBackStack() },
                            onOpenManga = { mangaId -> navController.navigate(FolioDestination.mangaDetail(mangaId)) }
                        )
                    }
                }

                composable(FolioRoutes.MANGA_BROWSE) {
                    FolioSection(FolioTheme.colors.secondary) {
                        navModel.mangaBrowseContent(
                            onBack = { navController.popBackStack() },
                            onOpenSource = { sourceId, query ->
                                navController.navigate(FolioDestination.mangaSourceBrowse(sourceId, query))
                            },
                            onOpenExtensions = { navController.navigate(FolioRoutes.EXTENSIONS) },
                            onOpenManga = { mangaId -> navController.navigate(FolioDestination.mangaDetail(mangaId)) }
                        )
                    }
                }

                composable(FolioRoutes.EXTENSIONS) {
                    FolioSection(FolioTheme.colors.secondary) {
                        navModel.extensionsContent(onBack = { navController.popBackStack() })
                    }
                }

                composable(FolioRoutes.MANGA_DOWNLOADS) {
                    FolioSection(FolioTheme.colors.secondary) {
                        navModel.mangaDownloadsContent(onBack = { navController.popBackStack() })
                    }
                }

                composable(FolioRoutes.MANGA_HISTORY) {
                    FolioSharedElementScope(this) {
                        FolioSection(FolioTheme.colors.secondary) {
                            navModel.mangaHistoryContent(
                                onBack = { navController.popBackStack() },
                                onOpenManga = { mangaId -> navController.navigate(FolioDestination.mangaDetail(mangaId)) }
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
