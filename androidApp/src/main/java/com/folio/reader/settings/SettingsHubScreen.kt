package com.folio.reader.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.folio.reader.experience.LocalReadingEnvironment
import com.folio.reader.ui.components.FolioBackHandler
import com.folio.reader.ui.components.FolioHubHeading
import com.folio.reader.ui.components.FolioRule
import com.folio.reader.ui.components.FolioTabReselect
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.components.rememberFolioHeaderState
import com.folio.reader.ui.library.FolioSearchField
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalFolioBarInset
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.folioBarTopInset
import kotlinx.coroutines.flow.drop

@Composable
fun SettingsHubScreen(
    onOpenSettings: (String) -> Unit,
    onOpenTags: () -> Unit,
    onOpenQuotes: () -> Unit,
    onOpenRevisit: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val sable = LocalReadingEnvironment.current?.pica
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var requestSearchFocus by remember { mutableStateOf(false) }
    var searchRailHeight by remember { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val closeSearch: () -> Unit = {
        searchOpen = false
        query = ""
        focus.clearFocus()
        keyboard?.hide()
    }
    FolioBackHandler(enabled = searchOpen, onBack = closeSearch)
    val headerState = rememberFolioHeaderState()
    val browseState = rememberLazyListState()
    val searchState = rememberLazyListState()
    val reducedMotion = LocalMotion.current.reduced
    LaunchedEffect(browseState, searchState, searchOpen, reducedMotion) {
        FolioTabReselect.events.collect { (route, _) ->
            if (route == "more") {
                val list = if (searchOpen) searchState else browseState
                if (reducedMotion) list.scrollToItem(0) else list.animateScrollToItem(0)
            }
        }
    }
    LaunchedEffect(searchOpen) {
        headerState.reset()
        if (searchOpen && requestSearchFocus) {
            withFrameNanos { }
            focusRequester.requestFocus()
            requestSearchFocus = false
        }
    }
    LaunchedEffect(searchState) { snapshotFlow { query }.drop(1).collect { searchState.requestScrollToItem(0) } }

    val sections = remember(sable != null) {
        settingsSearchEntries.filter { it.route != "@sable" || sable != null }.groupBy { it.section }
    }
    val matches = remember(query, sable != null) {
        searchSettings(query).filter { it.route != "@sable" || sable != null }
    }
    fun open(entry: SettingsSearchEntry) {
        focus.clearFocus()
        keyboard?.hide()
        when (entry.route) {
            "@sable" -> sable?.let { it.selectedGame = null; it.open = true }
            "@tags" -> onOpenTags()
            "@quotes" -> onOpenQuotes()
            "@revisit" -> onOpenRevisit()
            "@extensions" -> onOpenExtensions()
            "@downloads" -> onOpenDownloads()
            "@history" -> onOpenHistory()
            else -> onOpenSettings(entry.route)
        }
    }
    val topInset = folioBarTopInset(if (searchOpen) with(LocalDensity.current) { searchRailHeight.toDp() } else 0.dp)
    val colors = FolioTheme.colors
    val sectionAccent = mapOf(
        "Saved work" to colors.accentAnnotation,
        "Reading" to colors.accentProgress,
        "Appearance" to colors.accentDiscovery,
        "Sync & backup" to colors.accentStreak,
    )

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = if (searchOpen) searchState else browseState,
            modifier = Modifier.fillMaxSize()
                .then(if (searchOpen) Modifier.imePadding() else Modifier)
                .nestedScroll(headerState.nestedScrollConnection).folioBackdropSource().folioPageWash(),
            contentPadding = PaddingValues(
                start = FolioTokens.gutter,
                end = FolioTokens.gutter,
                top = topInset + FolioTokens.space2,
                bottom = FolioTokens.spaceMovement + LocalFolioBarInset.current,
            ),
        ) {
            if (searchOpen) {
                item(key = "search-caption") {
                    Text(when {
                        query.none(Char::isLetterOrDigit) -> "Find saved work or a setting. Try comic notes, voice or widget privacy."
                        matches.isEmpty() -> "No results. Try another word such as passages, font or opacity."
                        matches.size == 1 -> "1 result"
                        else -> "${matches.size} results"
                    }, style = FolioTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp))
                }
                items(matches, key = { "result:${it.route}" }) { entry ->
                    MoreRow(entry, sectionAccent[entry.section] ?: colors.tertiary,
                        showSection = true, onClick = { open(entry) })
                }
            } else {
                sections.forEach { (section, entries) ->
                    val accent = sectionAccent[section] ?: colors.tertiary
                    item(key = "heading:$section") {
                        FolioHubHeading(section, accent, Modifier
                            .padding(top = if (section == "Saved work") 8.dp else FolioTokens.spaceBeat, bottom = 6.dp)
                            .semantics { heading() })
                    }
                    items(entries, key = { "entry:${it.route}" }) { entry ->
                        MoreRow(entry, accent, onClick = { open(entry) })
                    }
                }
            }
        }
        FolioTopBar(
            title = "More",
            collapse = if (searchOpen) 0f else headerState.collapse,
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                IconButton(onClick = {
                    if (searchOpen) closeSearch() else {
                        requestSearchFocus = true
                        searchOpen = true
                    }
                }) {
                    Icon(if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                        if (searchOpen) "Close search" else "Search More")
                }
            },
            rail = if (searchOpen) ({
                Box(Modifier.fillMaxWidth().onSizeChanged { searchRailHeight = it.height }
                    .padding(horizontal = FolioTokens.gutter, vertical = 12.dp)) {
                    FolioSearchField(query, { query = it }, "Search saved work and settings",
                        Modifier.fillMaxWidth().focusRequester(focusRequester))
                }
            }) else null,
        )
    }
}

@Composable
private fun MoreRow(entry: SettingsSearchEntry, accent: Color, showSection: Boolean = false, onClick: () -> Unit) {
    val colors = FolioTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(FolioShapes.inset).background(accent.copy(alpha = .10f)),
            contentAlignment = Alignment.Center) {
            Icon(settingsSearchIcon(entry.route), null, Modifier.size(19.dp), tint = accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = FolioTheme.typography.titleSmall, color = colors.onSurface)
            Text(if (showSection) "${entry.section} \u00B7 ${entry.summary}" else entry.summary,
                style = FolioTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp),
            tint = colors.onSurfaceVariant)
    }
    FolioRule()
}

private fun settingsSearchIcon(route: String): ImageVector = when (route) {
    FolioSettingsCategory.TEXT_AND_PAGE -> Icons.Filled.TextFields
    FolioSettingsCategory.TRANSPARENCY -> Icons.Filled.Opacity
    FolioSettingsCategory.THEMES -> Icons.Filled.Palette
    FolioSettingsCategory.CUSTOM_THEME -> Icons.Filled.Colorize
    FolioSettingsCategory.ANIMATIONS -> Icons.Filled.Animation
    FolioSettingsCategory.CLOUD_SYNC -> Icons.Filled.Sync
    FolioSettingsCategory.STORAGE -> Icons.Filled.Storage
    FolioSettingsCategory.ADVANCED -> Icons.Filled.Backup
    FolioSettingsCategory.DOCUMENTS -> Icons.Filled.Description
    FolioSettingsCategory.NARRATION -> Icons.Filled.Headphones
    "@tags" -> Icons.AutoMirrored.Filled.Label
    "@quotes" -> Icons.Filled.FormatQuote
    "@revisit", "@history" -> Icons.Filled.History
    "@extensions" -> Icons.Filled.Extension
    "@downloads" -> Icons.Filled.Download
    "@sable", FolioSettingsCategory.READING -> Icons.AutoMirrored.Filled.MenuBook
    FolioSettingsCategory.MANGA, FolioSettingsCategory.READING_SURFACES -> Icons.Filled.Notifications
    FolioSettingsCategory.DISCOVER, FolioSettingsCategory.SEMANTIC_SEARCH, FolioSettingsCategory.LIBRARY_SCAN -> Icons.Filled.Search
    else -> Icons.Filled.Equalizer
}
