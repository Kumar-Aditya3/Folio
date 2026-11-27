package com.folio.reader.ui.manga

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.folio.reader.manga.MangaCategory
import com.folio.reader.ui.components.FolioChip
import com.folio.reader.ui.components.FolioCategoryChip
import com.folio.reader.ui.components.FolioCategoryRail
import com.folio.reader.ui.components.glassPanel
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.rememberMotionAnimation

/**
 * The manga shelf's chrome: the Books/Manga/Documents switch, the category chips,
 * the search field, and the update notice.
 *
 * It renders in the Library masthead's rail slot, in the same slot the Books and
 * Documents chips use. It used to live inside [MangaLibraryScreen] as a row pinned
 * over the grid, which meant a mode switch changed the *structure* of the chrome:
 * the masthead reported no rail for Manga, so the incoming shelf was laid out
 * under the previous mode's rail height and jumped to the right one a frame later.
 * That one-frame re-layout is what read as the switch glitching. One rail for all
 * three modes makes the swap a dissolve and nothing else.
 *
 * The rail folds under the masthead on scroll like the other two, which is the
 * trade for that: Manga's chips no longer stay pinned while the grid moves.
 *
 * [leading] is the mode switch, handed in by the host so the rail leads with it
 * exactly as the Books rail does.
 */
@Composable
fun MangaLibraryRail(
    viewModel: MangaLibraryViewModel,
    searchActive: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    sourcesAvailable: Boolean,
    onOpenDownloads: () -> Unit,
    leading: (@Composable () -> Unit)?,
    showUpdateNotice: Boolean = true,
    verticalCategories: Boolean = false,
) {
    val categories by viewModel.categories.collectAsState()
    val selectedCategory by viewModel.selectedCategoryId.collectAsState()
    val query by viewModel.query.collectAsState()
    val searchScope by viewModel.searchScope.collectAsState()
    var manageCollectionsOpen by remember { mutableStateOf(false) }
    var categoryToDelete by remember { mutableStateOf<MangaCategory?>(null) }
    val railScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxWidth()) {
        // The masthead extends to make way: the search header grows downward from the bar
        // (expandVertically from the top) while the category chips collapse upward, so
        // opening search reads as the field sliding down, not the chrome jumping. Books
        // and Documents do the same.
        AnimatedContent(
            targetState = searchActive,
            transitionSpec = {
                (fadeIn(tween(FolioTokens.motionFast.toInt())) +
                    expandVertically(expandFrom = Alignment.Top)) togetherWith
                    (fadeOut(tween(FolioTokens.motionFast.toInt())) +
                        shrinkVertically(shrinkTowards = Alignment.Top))
            },
            label = "mangaRail",
        ) { search ->
        if (search) {
            MangaSearchHeader(
                scope = searchScope,
                onScopeChange = { next ->
                    if (next != searchScope) viewModel.searchScope.value = next
                },
                query = query,
                onQueryChange = { viewModel.query.value = it },
                sourcesAvailable = sourcesAvailable,
                onSubmit = viewModel::submitSourceSearch,
                onClose = { onSearchActiveChange(false) },
            )
        } else {
            FolioCategoryRail(
                categories = categories.map { FolioCategoryChip(it.id, it.name, it.id != MangaCategory.MAIN_ID || categories.size > 1) },
                selectedId = selectedCategory,
                onSelect = { viewModel.selectCategory(it) },
                onReorder = { viewModel.reorderCategories(it) },
                onRename = { id, name -> viewModel.renameCategory(id, name) },
                onDelete = { id -> categoryToDelete = categories.firstOrNull { it.id == id } },
                onDeleteRequest = { id -> categoryToDelete = categories.firstOrNull { it.id == id } },
                onEdit = { manageCollectionsOpen = true },
                leading = leading,
                vertical = verticalCategories,
                trailing = if (verticalCategories) null else ({ MangaDownloadsChip(viewModel, onOpenDownloads) }),
            )
            if (!verticalCategories) Spacer(Modifier.height(4.dp))
        }
        }

        if (!searchActive && showUpdateNotice) MangaLibraryUpdateNotice(viewModel)
    }

    if (manageCollectionsOpen) {
        var newCategory by remember { mutableStateOf("") }
        // §16 P5: the app's own in-window pane rather than Material's `AlertDialog` (see FolioDialog).
        com.folio.reader.ui.components.FolioDialog(
            expanded = true,
            onDismissRequest = { manageCollectionsOpen = false },
            title = "Categories",
        ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = newCategory,
                            onValueChange = { newCategory = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("New category") },
                            singleLine = true,
                        )
                        TextButton(
                            onClick = {
                                val name = newCategory.trim()
                                if (name.isNotBlank()) {
                                    railScope.launch { viewModel.createCategory(name) }
                                    newCategory = ""
                                }
                            },
                            enabled = newCategory.isNotBlank(),
                        ) { Text("Add") }
                    }
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(categories, key = { it.id }) { category ->
                            CollectionRow(
                                category = category,
                                // Main holds the library together: it can only go once
                                // another category exists to take over.
                                canDelete = category.id != MangaCategory.MAIN_ID ||
                                    categories.size > 1,
                                onRename = { newName -> viewModel.renameCategory(category.id, newName) },
                                onDelete = { categoryToDelete = category },
                            )
                        }
                    }
                }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { manageCollectionsOpen = false }) { Text("Done") }
            }
        }
    }

    categoryToDelete?.let { category ->
        var deleting by remember(category.id) { mutableStateOf(false) }
        var deleteError by remember(category.id) { mutableStateOf<String?>(null) }
        com.folio.reader.ui.components.FolioDialog(
            expanded = true,
            onDismissRequest = { if (!deleting) categoryToDelete = null },
            title = "Delete category",
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Delete '${category.name}'? Comics belonging only to this category will be removed from your library. " +
                        "Comics also in another category will stay there. Reading progress, notes, and downloaded pages will be kept.",
                    style = FolioTheme.typography.bodyMedium,
                    color = FolioTheme.colors.onSurface,
                )
                deleteError?.let { Text(it, color = FolioTheme.colors.error, style = FolioTheme.typography.bodySmall) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { categoryToDelete = null }, enabled = !deleting) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    enabled = !deleting,
                    colors = ButtonDefaults.textButtonColors(contentColor = FolioTheme.colors.error),
                    onClick = {
                        if (!deleting) {
                            deleting = true
                            deleteError = null
                            railScope.launch {
                                try {
                                    check(viewModel.deleteCategory(category.id)) { "This category can no longer be deleted." }
                                    categoryToDelete = null
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    deleteError = e.message ?: "Could not delete this category. Try again."
                                } finally {
                                    deleting = false
                                }
                            }
                        }
                    },
                ) { Text(if (deleting) "Deleting..." else "Delete") }
            }
        }
    }
}

@Composable
internal fun MangaDownloadsChip(viewModel: MangaLibraryViewModel, onClick: () -> Unit) {
    val active by viewModel.activeDownloadCount.collectAsState()
    FolioChip(selected = false, onClick = onClick, label = if (active > 0) "Downloads · $active" else "Downloads")
}

@Composable
internal fun MangaLibraryUpdateNotice(viewModel: MangaLibraryViewModel) {
    val updating by viewModel.updating.collectAsState()
    val newChapters by viewModel.lastNewChapters.collectAsState()
    val updatedSeries by viewModel.recentlyUpdated.collectAsState()
    var showNotice by remember { mutableStateOf(false) }
    LaunchedEffect(newChapters, updatedSeries) {
        if (newChapters > 0) {
            showNotice = true
            delay(5000)
            showNotice = false
        }
    }
    val swapSpec = rememberMotionAnimation<Float>(MotionKey.MangaContentSwap)
    AnimatedVisibility(visible = updating || showNotice, enter = expandVertically() + fadeIn(swapSpec), exit = fadeOut(swapSpec)) {
        Row(Modifier.fillMaxWidth().padding(start = FolioTokens.space3, end = FolioTokens.space3, bottom = 4.dp)
            .glassPanel(RoundedCornerShape(FolioTokens.radiusChip)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (updating) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = FolioTheme.colors.onSurfaceVariant)
                Text("Checking for new chapters…", style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant)
            } else {
                Icon(Icons.Filled.LibraryAddCheck, null, Modifier.size(16.dp), tint = FolioTheme.colors.primary)
                val chapterWord = if (newChapters == 1) "chapter" else "chapters"
                Text(if (updatedSeries.size == 1) "$newChapters new $chapterWord"
                    else "$newChapters new $chapterWord in ${updatedSeries.size} series",
                    style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurface)
            }
        }
    }
}

@Composable
private fun MangaSearchHeader(
    scope: MangaSearchScope,
    onScopeChange: (MangaSearchScope) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    sourcesAvailable: Boolean,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
) {
    val scopeOptions = if (sourcesAvailable) listOf("In library", "All sources") else listOf("In library")
    val scopeIndex = if (scope == MangaSearchScope.SOURCES && sourcesAvailable) 1 else 0
    com.folio.reader.ui.library.LibrarySearchRail(
        query = query,
        onQueryChange = onQueryChange,
        placeholder = if (scope == MangaSearchScope.LIBRARY) "Search your library" else "Enter a title, then search",
        onClose = onClose,
        scopeOptions = scopeOptions,
        scopeSelected = scopeIndex,
        onScopeSelect = { index ->
            onScopeChange(if (index == 1) MangaSearchScope.SOURCES else MangaSearchScope.LIBRARY)
        },
        onSubmit = onSubmit.takeIf { scope == MangaSearchScope.SOURCES },
    )
}
