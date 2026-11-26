package com.folio.reader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import com.folio.reader.ui.components.FolioMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.atmosphere

/**
 * The rail's search field, drawn in the same visual language as the
 * Books/Manga/Documents switch: the same pill shape, hairline border and
 * sunken fill as [com.folio.reader.ui.components.FolioSegmented], so switch and
 * field read as siblings wherever they end up sitting. A Material
 * [androidx.compose.material3.OutlinedTextField] was tried here first, but its
 * enforced minimum height towered over the switch at the rail's default size
 * and collapsed to a stub when constrained; BasicTextField has no minimums to
 * fight.
 *
 * The scope selector rides *inside* the field as a dropdown on the leading
 * search icon: books search hides its Titles/Content/Highlights/Notes scopes
 * and manga its Library/All-sources toggle in a chip row below the field that
 * phones fold out of sight, so the one control that decides what the query
 * touches now sits where the thumb already is. The chevron beside the icon is
 * the only extra ink it costs.
 */
@Composable
fun FolioSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scopeOptions: List<String> = emptyList(),
    scopeSelected: Int = 0,
    onScopeSelect: ((Int) -> Unit)? = null,
    onSubmit: (() -> Unit)? = null,
    materialEntry: Boolean = true,
) {
    if (materialEntry && com.folio.reader.ui.theme.LocalMaterialPreferences.current.enabled) {
        MaterialSearchEntry(query, onQueryChange, placeholder, modifier, enabled) { fieldModifier ->
            FolioSearchField(query, onQueryChange, placeholder, fieldModifier, enabled,
                scopeOptions, scopeSelected, onScopeSelect, onSubmit, materialEntry = false)
        }
        return
    }
    val colors = FolioTheme.colors
    val atmos = FolioTheme.atmosphere
    var scopeMenuOpen by remember { mutableStateOf(false) }
    val hasScopes = scopeOptions.isNotEmpty() && onScopeSelect != null
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        scopeMenuOpen = false
        onSubmit?.invoke()
        keyboard?.hide()
        focusManager.clearFocus()
    }
    BasicTextField(
        value = query,
        onValueChange = { scopeMenuOpen = false; onQueryChange(it) },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        textStyle = FolioTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        modifier = modifier
            .onFocusChanged { if (!it.hasFocus) scopeMenuOpen = false }
            .clip(FolioShapes.pill)
            .background(atmos.sunkenFill.copy(alpha = 0.5f), FolioShapes.pill)
            .border(1.dp, atmos.hairline, FolioShapes.pill)
            // Reserve the clear target before typing so the rail does not jump on the first key.
            .sizeIn(minHeight = 52.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        decorationBox = { inner ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hasScopes) {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(enabled = enabled) { scopeMenuOpen = true }
                                .size(width = 44.dp, height = 40.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Search scope: ${scopeOptions.getOrNull(scopeSelected).orEmpty()}",
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        com.folio.reader.ui.components.FolioMenu(
                            expanded = scopeMenuOpen,
                            onDismissRequest = { scopeMenuOpen = false },
                        ) {
                            scopeOptions.forEachIndexed { index, label ->
                                val selected = index == scopeSelected
                                FolioMenuItem(
                                    // This call site used to carry the compact height and
                                    // content padding itself, with a note explaining that
                                    // Material enforces its 48dp floor *inside* the
                                    // component so only a caller modifier can beat it. The
                                    // note was right and the conclusion is now shared: that
                                    // reasoning is exactly what FolioMenuItem is, and it was
                                    // true of every other menu in the library too, none of
                                    // which had it. The row keeps the same 36dp.
                                    text = {
                                        Text(
                                            label,
                                            color = if (selected) colors.primary else colors.onSurface,
                                        )
                                    },
                                    leadingIcon = {
                                        if (selected) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Spacer(Modifier.size(18.dp))
                                        }
                                    },
                                    onClick = {
                                        scopeMenuOpen = false
                                        onScopeSelect?.invoke(index)
                                    },
                                )
                            }
                        }
                    }
                } else {
                    Box(Modifier.size(width = 44.dp, height = 40.dp), contentAlignment = Alignment.CenterStart) {
                        Icon(Icons.Filled.Search, contentDescription = null,
                            tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            placeholder,
                            style = FolioTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                // Always reserve the clear slot so typing cannot squeeze the text.
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { scopeMenuOpen = false; onQueryChange("") },
                            enabled = enabled, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search",
                                tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (onSubmit != null) {
                    IconButton(onClick = { submit() }, enabled = enabled && query.isNotBlank(),
                        modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    )
}

/** Shared search chrome for Books, Manga and Documents. The host owns expansion. */
@Composable
internal fun LibrarySearchRail(
    switch: (@Composable () -> Unit)?,
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scopeOptions: List<String> = emptyList(),
    scopeSelected: Int = 0,
    onScopeSelect: ((Int) -> Unit)? = null,
    scopeSummary: String? = scopeOptions.getOrNull(scopeSelected),
    onSubmit: (() -> Unit)? = null,
) {
    val requester = remember { FocusRequester() }
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // This field is subcomposed during measurement. Request focus from
            // that composition, after its focus target has actually attached.
            LaunchedEffect(Unit) {
                withFrameNanos { }
                requester.requestFocus()
            }
            val inlineSwitch = maxWidth >= 600.dp
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = FolioTokens.gutter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inlineSwitch && switch != null) switch()
                    Box(Modifier.weight(1f).testTag("library_search_field")) {
                        FolioSearchField(
                            query = query,
                            onQueryChange = onQueryChange,
                            placeholder = placeholder,
                            modifier = Modifier.fillMaxWidth().focusRequester(requester),
                            enabled = enabled,
                            scopeOptions = scopeOptions,
                            scopeSelected = scopeSelected,
                            onScopeSelect = onScopeSelect,
                            onSubmit = onSubmit,
                            // Search is already open. A second expanding entry produces
                            // nested pills and duplicate close buttons in material themes.
                            materialEntry = false,
                        )
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search",
                            tint = FolioTheme.colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
                if (!inlineSwitch && switch != null) {
                    LazyRow(contentPadding = PaddingValues(horizontal = FolioTokens.gutter),
                        verticalAlignment = Alignment.CenterVertically) {
                        item(key = "switch") { switch() }
                    }
                }
            }
        }
        if (!scopeSummary.isNullOrBlank()) {
            Text(scopeSummary, Modifier.fillMaxWidth().padding(horizontal = FolioTokens.gutter),
                style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
        }
    }
}
