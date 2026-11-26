package com.folio.reader.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.components.FolioExpandingPane
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.theme.*

/** One persistent measured field. Only its glass grows; glyphs and touch targets never scale. */
@Composable
internal fun MaterialSearchEntry(query: String, onQueryChange: (String) -> Unit, placeholder: String,
    modifier: Modifier, enabled: Boolean, field: @Composable (Modifier) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val motion = rememberMotionEnabled() && !LocalMotion.current.reduced
    val phase by animateFloatAsState(if (expanded) 1f else 0f,
        if (motion) tween(materialDuration(260, MotionChannel.SHEET)) else snap(), label = "materialSearchExpansion")
    LaunchedEffect(query) { if (query.isNotEmpty()) expanded = true }
    LaunchedEffect(expanded) { if (expanded) requester.requestFocus() }
    Box(modifier.heightIn(min = 48.dp)) {
        if (!expanded) TextButton(onClick = { expanded = true }, enabled = enabled,
            modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() }.heightIn(min = 48.dp)) {
            Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(placeholder, style = FolioTheme.typography.bodyMedium)
        } else FolioExpandingPane(anchor, if (motion) phase else 1f,
            Modifier.folioVeil(RoundedCornerShape(24.dp)), Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth()) {
                field(Modifier.weight(1f).focusRequester(requester))
                IconButton(onClick = {
                    onQueryChange(""); expanded = false; focus.clearFocus(); keyboard?.hide()
                }) { Icon(Icons.Filled.Close, "Close search") }
            }
        }
    }
}
