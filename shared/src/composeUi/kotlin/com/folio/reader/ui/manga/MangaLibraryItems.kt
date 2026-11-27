@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.folio.reader.ui.manga

import com.folio.reader.ui.components.*
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import com.folio.reader.ui.components.FolioMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.manga.MangaBackend
import com.folio.reader.manga.MangaEntry
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioSharedKeys
import com.folio.reader.ui.components.sharedElementOrNoop
import com.folio.reader.ui.components.sharedTextOrNoop
import com.folio.reader.ui.components.FolioProgressBar
import com.folio.reader.ui.components.rememberCoverAccent
import com.folio.reader.ui.components.rememberCoverHaloStrength
import com.folio.reader.ui.components.folioPressable
import com.folio.reader.ui.components.folioRightClick
import com.folio.reader.ui.components.folioTypeGround
import com.folio.reader.ui.components.LocalFolioScrollVelocity
import com.folio.reader.ui.components.folioThemeRim
import com.folio.reader.ui.components.folioRaised
import com.folio.reader.ui.theme.paneFill
import com.folio.reader.ui.theme.atmosphere
import com.folio.reader.ui.components.rememberFolioInteraction
import com.folio.reader.ui.theme.FolioShapeClass
import com.folio.reader.ui.theme.folioLampSource
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.rememberFolioShape
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.atmosphere

@Composable
internal fun CollectionRow(
    category: com.folio.reader.manga.MangaCategory,
    canDelete: Boolean,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(category.name) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (editing) {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            androidx.compose.material3.TextButton(
                onClick = { if (name.isNotBlank()) onRename(name.trim()); editing = false },
            ) { Text("Save") }
        } else {
            Text(
                category.name,
                style = MaterialTheme.typography.bodyMedium,
                color = FolioTheme.colors.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = { editing = true }) { Text("Rename") }
            androidx.compose.material3.IconButton(onClick = onDelete, enabled = canDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = if (canDelete) "Remove" else "Create another category before removing this one",
                    tint = if (canDelete) FolioTheme.colors.error else FolioTheme.colors.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
    }
}

/** Featured reading jacket: a larger physical cover on a softly lit, defined surface. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FeaturedMangaShelfEntry(
    manga: MangaEntry,
    backend: MangaBackend,
    unreadCount: Int,
    progress: Float,
    fullyRead: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    onMarkRead: (Boolean) -> Unit,
    onCategories: () -> Unit,
) {
    val accent = rememberCoverAccent(manga.coverPath, FolioTheme.colors.accentProgress)
    val haloStrength = rememberCoverHaloStrength(accent != FolioTheme.colors.accentProgress)
    val interaction = rememberFolioInteraction()
    var menuOpen by remember { mutableStateOf(false) }
    val inProgress = progress > 0f && progress < 1f
    FolioArtworkScene(FolioArtwork("manga:${manga.id}", manga.coverPath, manga.sourceId, manga.thumbnailUrl), Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .folioPressable(interaction, scaleTo = 0.985f)
            .folioShelfHero(accent)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = { if (isSelectionMode) onLongClick() else menuOpen = true },
            )
            .folioRightClick { if (!isSelectionMode) menuOpen = true }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCoverPlate(
            backend = backend,
            sourceId = manga.sourceId,
            thumbnailUrl = manga.thumbnailUrl,
            coverPath = manga.coverPath,
            modifier = Modifier
                .sharedElementOrNoop(FolioSharedKeys.mangaCover(manga.id))
                // The shelf's lamp sits behind its featured cover.
                .folioLampSource(),
            width = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 80.dp else 124.dp,
            halo = accent,
            haloStrength = haloStrength,
            elevation = FolioTokens.elevationRaised,
            // Cover art stays full-strength; "finished" is carried by the "Read" label and the
            // muted title colour below, not by washing out the thumbnail.
            dimmed = false,
            overlay = {
                if (isSelected) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(FolioTheme.colors.primary.copy(alpha = 0.32f))
                            .border(2.dp, FolioTheme.colors.primary, FolioShapes.plate)
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(FolioTheme.colors.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = FolioTheme.colors.onPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            },
        )
        Spacer(Modifier.width(FolioTokens.space4))
        Column(modifier = Modifier.weight(1f)) {
            FolioEyebrow("Reading now", accent = accent)
            Spacer(Modifier.height(3.dp))
            Text(
                text = manga.title,
                style = FolioTheme.typography.titleLarge,
                color = FolioTheme.colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = mangaSourceLabel(manga.sourceId, manga.sourceName),
                style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(FolioTokens.space2))
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = FolioTheme.typography.titleMedium,
                    color = FolioTheme.colors.onSurface,
                )
                if (unreadCount > 0) {
                    Text(
                        text = "$unreadCount unread",
                        style = FolioTheme.typography.bodySmall,
                        color = FolioTheme.colors.accentDiscovery,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(FolioTokens.space1))
            if (inProgress) {
                FolioProgressBar(progress = progress, color = accent)
            }
        }
        MangaItemMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            onOpen = onClick,
            onSelect = onLongClick,
            onCategories = onCategories,
            onMarkRead = onMarkRead,
            onRemove = onRemove,
        )
    }
    }
}

/**
 * A manga shelf entry, in the same object language as the books shelf: a plate
 * with a contact shadow and its own colour glowing behind it, type beneath, no
 * card. Read-through titles sit back at 0.86 alpha the way finished books do, so
 * the shelf has depth.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MangaGridItem(
    manga: MangaEntry,
    backend: MangaBackend,
    unreadCount: Int,
    progress: Float,
    fullyRead: Boolean,
    lastRead: com.folio.reader.manga.MangaLastRead?,
    downloadedCount: Int,
    selected: Boolean,
    inSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    onMarkRead: (Boolean) -> Unit,
    onCategories: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val interaction = rememberFolioInteraction()
    val inProgress = progress > 0f && progress < 1f
    // The plate lights its own neighbourhood, exactly as a book shelf cell does —
    // one object language for both shelves. Series whose artwork is a remote
    // thumbnail rather than a local `coverPath` have nothing decoded to sample, so
    // they keep reading as the fallback accent; that is [rememberCoverAccent]'s
    // documented behaviour and it is the honest one, since inventing a colour for
    // an image that has not arrived would be a lie about the artwork.
    val accent = rememberCoverAccent(manga.coverPath, FolioTheme.colors.accentProgress)
    val haloStrength = rememberCoverHaloStrength(accent != FolioTheme.colors.accentProgress)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .folioPressable(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = { if (inSelectionMode) onLongClick() else menuOpen = true },
            )
            .folioRightClick { if (!inSelectionMode) menuOpen = true },
    ) {
        // §17 shared element: the plate the shelf shows is the plate the series'
        // own page shows, so it travels rather than being redrawn there.
        MangaCoverPlate(
            backend = backend,
            sourceId = manga.sourceId,
            thumbnailUrl = manga.thumbnailUrl,
            coverPath = manga.coverPath,
            // A grid cell sizes the plate, not the other way round. Left at the
            // default the plate takes FolioTokens.coverShelf — a fixed width — and
            // stops tracking the adaptive column, which is exactly the case the
            // `width` parameter documents as needing null.
            width = null,
            halo = accent,
            haloStrength = haloStrength,
            // Cover art stays full-strength; "finished" is carried by the "Read" label and the
            // muted title colour below, not by washing out the thumbnail.
            dimmed = false,
            modifier = Modifier.sharedElementOrNoop(FolioSharedKeys.mangaCover(manga.id)),
            overlay = {
                if (selected) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(FolioTheme.colors.primary.copy(alpha = 0.32f))
                            .border(2.dp, FolioTheme.colors.primary, FolioShapes.plate)
                    )
                }
                if (inSelectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) FolioTheme.colors.primary else Color.Black.copy(alpha = 0.45f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (selected) Icons.Filled.Check else Icons.Filled.Close,
                            contentDescription = null,
                            tint = if (selected) FolioTheme.colors.onPrimary else Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                } else {
                    if (unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(FolioTheme.colors.primary, FolioShapes.pill)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = unreadCount.toString(),
                                style = FolioTheme.typography.labelSmall,
                                color = FolioTheme.colors.onPrimary,
                            )
                        }
                    }
                    if (downloadedCount > 0) {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = "Downloaded",
                            tint = Color.White,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(15.dp),
                        )
                    }
                }
                // Progress as a seam on the plate's foot — identical to the books shelf.
                if (inProgress) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.35f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress)
                                .height(3.dp)
                                .background(FolioTheme.colors.accentProgress)
                        )
                    }
                }
            },
        )
        // The same wash the books shelf's cells carry, for the same reason and at the
        // same strength: the Mirage field's blooms move behind this type, so the page's
        // own colour is laid under it at under half strength and dissolved at both ends.
        // One shelf language, so a mixed library cannot read as two.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .folioTypeGround()
                .padding(top = FolioTokens.space2, bottom = FolioTokens.space1),
        ) {
            Text(
                text = manga.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = FolioTheme.typography.labelMedium,
                color = if (fullyRead) FolioTheme.colors.onSurfaceVariant else FolioTheme.colors.onSurface,
                modifier = Modifier.fillMaxWidth()
                    .sharedTextOrNoop(FolioSharedKeys.mangaTitle(manga.id)),
            )
            Text(
                text = mangaSourceLabel(manga.sourceId, manga.sourceName),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = FolioTheme.typography.labelSmall,
                color = FolioTheme.colors.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            // One caption line, matching the books shelf exactly.
            if (inProgress) {
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = FolioTheme.typography.labelSmall,
                    color = FolioTheme.colors.accentProgress,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        MangaItemMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            onOpen = onClick,
            onSelect = onLongClick,
            onCategories = onCategories,
            onMarkRead = onMarkRead,
            onRemove = onRemove,
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MangaListItem(
    manga: MangaEntry,
    backend: MangaBackend,
    unreadCount: Int,
    progress: Float,
    fullyRead: Boolean,
    compact: Boolean,
    selected: Boolean,
    inSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    onMarkRead: (Boolean) -> Unit,
    onCategories: () -> Unit,
) {
    val percent = (progress * 100).toInt()
    val statusLabel = when {
        fullyRead -> "Read"
        progress > 0f -> "Reading · $percent%"
        else -> if (unreadCount > 0) "Unread" else ""
    }
    var menuOpen by remember { mutableStateOf(false) }
    if (compact) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(if (selected) Modifier.background(FolioTheme.colors.primaryContainer, FolioShapes.inset) else Modifier)
                .semantics {
                    if (inSelectionMode) {
                        this.selected = selected
                        stateDescription = if (selected) "Selected" else "Not selected"
                    }
                }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { if (inSelectionMode) onLongClick() else menuOpen = true }
                )
                .folioRightClick { if (!inSelectionMode) menuOpen = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.padding(start = com.folio.reader.ui.library.libraryBodyStartGutter(16.dp))
                .width(32.dp).height(48.dp)) {
                MangaCover(
                    backend = backend,
                    sourceId = manga.sourceId,
                    thumbnailUrl = manga.thumbnailUrl,
                    coverPath = manga.coverPath,
                    modifier = Modifier.fillMaxSize(),
                    // Cover art stays full-strength; "finished" is carried by the "Read" label and the
            // muted title colour below, not by washing out the thumbnail.
            dimmed = false,
                )
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    manga.title,
                    style = FolioTheme.typography.bodyMedium,
                    color = if (fullyRead) FolioTheme.colors.onSurfaceVariant else FolioTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(mangaSourceLabel(manga.sourceId, manga.sourceName), statusLabel).filter { it.isNotBlank() }.joinToString(" · "),
                    style = FolioTheme.typography.bodySmall,
                    color = FolioTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (inSelectionMode) {
                Icon(
                    if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) FolioTheme.colors.primary else FolioTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(end = FolioTokens.space3).size(24.dp),
                )
            }
            MangaItemMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                onOpen = onClick,
                onSelect = onLongClick,
                onCategories = onCategories,
                onMarkRead = onMarkRead,
                onRemove = onRemove,
            )
        }
    } else {
        // A ruled row, not a card: the plate carries the object language and the
        // hairline carries the separation.
        val rowInteraction = rememberFolioInteraction()
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (selected) Modifier.background(FolioTheme.colors.primaryContainer, FolioShapes.inset) else Modifier)
                    .semantics {
                        if (inSelectionMode) {
                            this.selected = selected
                            stateDescription = if (selected) "Selected" else "Not selected"
                        }
                    }
                    .folioPressable(rowInteraction, scaleTo = 0.99f)
                    .combinedClickable(
                        interactionSource = rowInteraction,
                        indication = null,
                        onClick = onClick,
                        onLongClick = { if (inSelectionMode) onLongClick() else menuOpen = true },
                    )
                    .folioRightClick { if (!inSelectionMode) menuOpen = true }
                    .padding(start = com.folio.reader.ui.library.libraryBodyStartGutter(FolioTokens.gutter), end = FolioTokens.gutter)
                    .padding(vertical = FolioTokens.space2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(FolioTokens.coverInline)
                        .height(FolioTokens.coverInline * FolioTokens.coverAspect)
                        // §17: the list shelf hands the same plate to the detail
                        // page the grid does, so both view modes morph.
                        .sharedElementOrNoop(FolioSharedKeys.mangaCover(manga.id))
                        .clip(FolioShapes.plateSmall)
                ) {
                    MangaCover(
                        backend = backend,
                        sourceId = manga.sourceId,
                        thumbnailUrl = manga.thumbnailUrl,
                        coverPath = manga.coverPath,
                        modifier = Modifier.fillMaxSize(),
                        // Cover art stays full-strength; "finished" is carried by the "Read" label and the
            // muted title colour below, not by washing out the thumbnail.
            dimmed = false,
                    )
                    if (progress > 0f && progress < 1f) {
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(Color.Black.copy(alpha = 0.35f))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(progress)
                                    .height(2.dp)
                                    .background(FolioTheme.colors.accentProgress)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(FolioTokens.space3))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        manga.title,
                        style = FolioTheme.typography.titleSmall,
                        color = if (fullyRead) FolioTheme.colors.onSurfaceVariant else FolioTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.sharedTextOrNoop(FolioSharedKeys.mangaTitle(manga.id)),
                    )
                    Text(
                        listOf(mangaSourceLabel(manga.sourceId, manga.sourceName), statusLabel).filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = FolioTheme.typography.bodySmall,
                        color = FolioTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (inSelectionMode) {
                    Icon(
                        if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (selected) FolioTheme.colors.primary else FolioTheme.colors.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                } else if (unreadCount > 0) {
                    Text(
                        "$unreadCount",
                        style = FolioTheme.typography.titleSmall,
                        color = FolioTheme.colors.accentDiscovery,
                    )
                    Spacer(Modifier.width(FolioTokens.space1))
                }
                MangaItemMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    onOpen = onClick,
                    onSelect = onLongClick,
                    onCategories = onCategories,
                    onMarkRead = onMarkRead,
                    onRemove = onRemove,
                )
            }
            com.folio.reader.ui.components.FolioRule(
                modifier = Modifier.padding(start = com.folio.reader.ui.library.libraryBodyStartGutter(FolioTokens.gutter), end = FolioTokens.gutter)
            )
        }
    }
}

/**
 * The one context menu a manga carries, opened by long-press (touch) or
 * right-click (mouse). The old ⋮ badge and the long-press selection jump
 * revealed two different, partial action sets; this is the union behind a
 * single gesture — the primary action, the item commands, and the door into
 * bulk selection.
 */
@Composable
fun MangaItemMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
    onCategories: () -> Unit,
    onMarkRead: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    com.folio.reader.ui.components.FolioMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        FolioMenuItem(
            text = { Text("Open") },
            leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
            onClick = { onDismissRequest(); onOpen() },
        )
        FolioMenuItem(
            text = { Text("Categories…") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null) },
            onClick = { onDismissRequest(); onCategories() },
        )
        FolioMenuItem(
            text = { Text("Mark all as read") },
            leadingIcon = { Icon(Icons.Filled.CheckCircle, contentDescription = null) },
            onClick = { onDismissRequest(); onMarkRead(true) },
        )
        FolioMenuItem(
            text = { Text("Mark all as unread") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
            onClick = { onDismissRequest(); onMarkRead(false) },
        )
        FolioMenuItem(
            text = { Text("Select") },
            leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null) },
            onClick = { onDismissRequest(); onSelect() },
        )
        FolioMenuItem(
            text = { Text("Remove from library") },
            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            onClick = { onDismissRequest(); onRemove() },
        )
    }
}
