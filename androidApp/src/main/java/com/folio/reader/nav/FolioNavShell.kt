package com.folio.reader.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.folio.reader.ui.components.FolioTabReselect
import com.folio.reader.ui.components.FolioContentMaterial
import com.folio.reader.ui.components.glassBlurred
import com.folio.reader.ui.theme.FolioHaptic
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalFolioBarInset
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.rememberFolioHaptics
import com.folio.reader.ui.theme.rememberMotionEnabled
import com.folio.reader.narration.narrationSwipeToDismiss

/**
 * A floating navigation control, with selection carried by its inset and edge marker.
 *
 * Why this is the right call here:
 *  - the page's atmosphere runs around it, so the app reads as one continuous
 *    environment instead of content-plus-toolbar;
 *  - navigation can sample the page even when the page itself is matte;
 *  - fixed, named targets surround a moving inset, so selection is legible
 *    without moving the controls under the reader's hand.
 *
 * The capsule is anchored over the destination rather than occupying a layout
 * row, and the destination keeps its full height: the page passes *behind* the
 * glass. The runway it needs is published as [LocalFolioBarInset] so scrolling
 * surfaces can add it to their own `contentPadding`; padding the whole
 * destination instead left a dead band the capsule sat on, which is the opposite
 * of floating.
 *
 * `content()` stays at a single stable slot across bar↔non-bar transitions:
 * rendering the NavHost in two branches recreated it on every push and wiped each
 * destination's `rememberSaveable` state.
 */
@Composable
fun FolioNavShell(
    navController: NavHostController,
    showBottomBar: Boolean,
    modifier: Modifier = Modifier,
    // §16 predictive back: 0 at rest, 1 at a fully-swiped back gesture. Drives
    // the capsule's recede; inert below API 33.
    backProgress: Float = 0f,
    content: @Composable () -> Unit
) {
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route ?: ""
    val motion = rememberMotionEnabled() && !LocalMotion.current.reduced
    val narration = com.folio.reader.narration.LocalNarrationController.current
    val narrationState = narration?.state?.collectAsState()?.value
    val density = LocalDensity.current
    var navigationHeight by remember { mutableStateOf(FolioTokens.navFloatHeight) }
    var narrationHeight by remember { mutableStateOf(76.dp) }
    val readerSurface = currentRoute in setOf(FolioRoutes.READER, FolioRoutes.MANGA_READER, FolioRoutes.DOCUMENT_READER)
    val showNarration = narrationState?.hasBook == true && !readerSurface &&
        navController.currentBackStackEntry?.arguments?.getString("category") != "narration"
    // The runway the capsule needs: the OS gesture/nav inset, the capsule itself
    // and the air on both sides of it. Reserved once here so no screen has to
    // know a floating bar exists.
    val systemBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentBottomInset =
        systemBottomInset + navigationHeight + FolioTokens.navFloatInset * 2

    // Route tracking for the glass "stale backdrop" window on pushes (detail/reader): the incoming
    // screen's hazeSource registers a frame after the outgoing layer drops, so the capsule would
    // blur the previous screen for that gap. Short, capsule-only window; tab↔tab is left alone.
    val tabRoutes = remember { folioNavBarItems.map { it.route }.toSet() }
    fun isTabSurface(route: String) = route in tabRoutes || route.startsWith("settings/")
    var suppressBlur by remember { mutableStateOf(false) }
    var previousRoute by remember { mutableStateOf(currentRoute) }
    val navigationBackdrop = showBottomBar && glassBlurred()
    LaunchedEffect(currentRoute, navigationBackdrop) {
        val from = previousRoute
        previousRoute = currentRoute
        suppressBlur = navigationBackdrop && from != currentRoute && !(isTabSurface(from) && isTabSurface(currentRoute))
        if (suppressBlur) {
            kotlinx.coroutines.delay(120)
            suppressBlur = false
        }
    }

    // The room is last-writer-wins by design and a screen's declaration deliberately
    // survives its own dispose (see FolioAmbientTint) — so a book or manga detail's
    // preview tint kept colouring whichever tab came next, and More's bar read as
    // "whatever I visited last". Re-declaring the room's standing colour on every route
    // change puts every non-featuring destination (Stats, More, the books shelf) back
    // into the anchor's colour, while a screen that declares its own re-declares right
    // after this and still wins while it is visited. Null holder (ambient colour off,
    // desktop) makes this a no-op.
    val ambientTint = com.folio.reader.ui.theme.LocalFolioAmbientTint.current
    LaunchedEffect(currentRoute, ambientTint) {
        ambientTint?.to(ambientTint.canonical)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val rail = showBottomBar && com.folio.reader.ui.components.useNavigationRail(maxWidth.value, maxHeight.value, density.fontScale)
        val railWidth = (104f * density.fontScale.coerceIn(1f, 1.5f) + 24f).dp
        val bottomBarVisible = showBottomBar && !rail
        // §16 liquid glass: the backdrop registry is provided by the host
        // (MainActivity) so the status banner — a sibling of this shell — sees it
        // too. Screens attach the source itself to their scrolling child
        // (folioBackdropSource), never to an ancestor of the chrome: the
        // mastheads must sample the page, not themselves. A screen that never
        // attaches a source (the EPUB reader, over a native WebView surface)
        // leaves the registry empty and the glass falls back to specular + grain.
        // One stable slot for the destination, at full height. The capsule is a
        // sibling overlay *over* it, so the page runs behind the glass instead of
        // stopping at a reserved band — that band is what made the capsule read
        // as a bar with a margin, and it sliced shelves off mid-cover.
        //
        // The runway is published instead of imposed: scrolling surfaces add
        // LocalFolioBarInset to their own contentPadding, so their last row still
        // clears the glass while everything above it passes underneath.
        CompositionLocalProvider(
            LocalFolioBarInset provides (if (bottomBarVisible) contentBottomInset else if (showNarration) systemBottomInset + 8.dp else 0.dp) +
                if (showNarration) narrationHeight else 0.dp,
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(start = if (rail) railWidth else 0.dp)) {
                val opticalPage = currentRoute == FolioRoutes.MANGA_READER || currentRoute == FolioRoutes.DOCUMENT_READER
                FolioContentMaterial(keepNavigationBackdrop = showBottomBar || opticalPage, content = content)
            }
        }

        if (showNarration && narration != null) {
            com.folio.reader.ui.components.FolioGlassPanel(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp)
                .padding(start = if (rail) railWidth else 0.dp)
                .padding(bottom = if (bottomBarVisible) contentBottomInset else systemBottomInset + 8.dp)
                .narrationSwipeToDismiss(narrationState?.bookId, narration::stop),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), blurEnabled = false) {
                com.folio.reader.narration.NarrationTransport(narration, {
                    narrationState?.bookId?.let { id -> navController.navigate(FolioDestination.reader(id,
                        spine = narrationState.position?.spineIndex, locator = narrationState.position?.contentLocator)) { launchSingleTop = true } }
                }, modifier = Modifier.onSizeChanged { size -> narrationHeight = with(density) { size.height.toDp() + 12.dp } })
            }
        }
        if (rail) {
            val selected = folioNavBarItems.indexOfFirst { currentRoute == it.route ||
                (it.route == FolioRoutes.MORE && currentRoute.startsWith("settings/")) }
            val haptics = rememberFolioHaptics()
            com.folio.reader.ui.components.FolioNavigationRail(folioNavBarItems, selected, { index ->
                val item = folioNavBarItems[index]
                if (index == selected) { haptics.play(FolioHaptic.ScrubTick); FolioTabReselect.select(item.route) }
                else haptics.play(FolioHaptic.Commit)
                navController.goToTopLevelTab(item.route)
            }, Modifier.align(Alignment.CenterStart).padding(12.dp).navigationBarsPadding()
                .heightIn(max = maxHeight - 24.dp), suppressBlur)
        }
        if (bottomBarVisible) {
            val selectedIndex = folioNavBarItems.indexOfFirst { item ->
                currentRoute == item.route ||
                    (item.route == FolioRoutes.MORE && currentRoute.startsWith("settings/"))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // §16 predictive back: the capsule recedes as the back
                    // gesture grows — the chrome folding out of the way of the
                    // page the reader is heading back to.
                    .graphicsLayer {
                        val progress = if (motion && backProgress.isFinite()) backProgress.coerceIn(0f, 1f) else 0f
                        alpha = 1f - progress * 0.6f
                        val scale = 1f - progress * 0.10f
                        scaleX = scale
                        scaleY = scale
                    }
                    // The keyboard pushes the capsule up instead of covering it
                    // (edge-to-edge + adjustResize alone left it under the IME).
                    .imePadding()
                    // Bottom: OS gesture bar. Sides: display cutouts in landscape,
                    // then the app's own inset so the capsule never touches an edge.
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(
                        horizontal = FolioTokens.space3,
                        vertical = FolioTokens.navFloatInset,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val navHaptics = rememberFolioHaptics()
                com.folio.reader.ui.components.FolioNavigationCapsule(
                    modifier = Modifier.onSizeChanged { size ->
                        navigationHeight = with(density) { size.height.toDp() }
                    },
                    items = folioNavBarItems,
                    selectedIndex = selectedIndex,
                    suppressBlur = suppressBlur,
                    onSelect = { index ->
                        val item = folioNavBarItems[index]
                        if (index == selectedIndex) {
                            navHaptics.play(FolioHaptic.ScrubTick)
                            FolioTabReselect.select(item.route)
                        } else {
                            navHaptics.play(FolioHaptic.Commit)
                        }
                        navController.goToTopLevelTab(item.route)
                    },
                )
            }
        }
    }
}

/** Jumps to a top-level tab with the same save/restore semantics as a bar tap. */
fun NavHostController.goToTopLevelTab(route: String) {
    // See the bar-tap handler: Home is the start destination and is never
    // popped, so restoring a saved state for it can swallow the navigation.
    // Keep restore for every other tab.
    val goingHome = route == FolioRoutes.HOME
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = !goingHome
    }
}
