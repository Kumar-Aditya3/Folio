package com.folio.reader.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.LocalFolioBarInset
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.elements
import com.folio.reader.ui.theme.rememberMotionAnimation
import com.folio.reader.ui.theme.rememberMotionEnabled
import kotlinx.coroutines.flow.first

internal val ShelfControlTarget = 48.dp
private val ShelfTabPaper = CutCornerShape(topStart = 3.dp, topEnd = 7.dp, bottomEnd = 3.dp, bottomStart = 3.dp)

internal fun libraryCategoryWidth(window: Dp): Dp = (window * 0.34f).coerceIn(112.dp, 176.dp).coerceAtMost(window / 2)

@Composable
internal fun rememberCategoryReflow(): FiniteAnimationSpec<IntOffset>? =
    if (LocalLibraryCategoryReveal.current != null && !LocalMotion.current.reduced && rememberMotionEnabled())
        rememberMotionAnimation(MotionKey.SelectionToolbar) else null

@Composable
internal fun ShelfCategoryToggle(category: String?, expanded: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = FolioTheme.elements
    val ink = (if (expanded) colors.onSelection else colors.mutedInk).let { if (enabled) it else it.copy(alpha = .4f) }
    IconButton(onClick = onToggle, enabled = enabled, modifier = Modifier.size(ShelfControlTarget)
        .onFocusChanged { focused = it.isFocused }
        .semantics {
            contentDescription = if (expanded) "Hide categories" else "Show categories"
            if (category != null) stateDescription = category
        }) {
        Box(Modifier.size(width = 34.dp, height = 30.dp)
            .background(if (expanded) colors.selection else colors.inset, ShelfTabPaper)
            .then(if (focused) Modifier.border(1.dp, colors.ink, ShelfTabPaper) else Modifier), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(24.dp)) {
                fun x(value: Float) = if (layoutDirection == LayoutDirection.Rtl) size.width - value.dp.toPx() else value.dp.toPx()
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
                    ink, Offset(x(x1), y1.dp.toPx()), Offset(x(x2), y2.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round,
                )
                line(5f, 5f, 5f, 19f)
                for (y in 6..18 step 6) line(5f, y.toFloat(), 9f, y.toFloat())
                val tip = if (expanded) 13f else 19f
                val tail = if (expanded) 18f else 14f
                line(tail, 7f, tip, 12f)
                line(tip, 12f, tail, 17f)
            }
        }
    }
}

@Composable
internal fun ShelfFormatTabs(mode: LibraryMode, enabled: Boolean, onSelect: (LibraryMode) -> Unit) {
    val colors = FolioTheme.elements
    val style = FolioTheme.typography.labelLarge
    val density = LocalDensity.current
    val measure = rememberTextMeasurer()
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        fun tabWidth(label: String) = with(density) {
            (measure.measure(label, style, softWrap = false, maxLines = 1).size.width.toDp() + 12.dp)
                .coerceAtLeast(ShelfControlTarget)
        }
        val names = libraryModeDisplayOrder.map { it.formatLabel }
        val labels = if (names.sumOf { tabWidth(it).value.toDouble() } + 4 <= maxWidth.value) names else
            libraryModeDisplayOrder.map { if (it == LibraryMode.DOCUMENTS) "Docs" else it.formatLabel }
        val widths = labels.map(::tabWidth)
        val viewport = constraints.maxWidth
        LaunchedEffect(mode, widths, viewport) {
            val maximum = snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
            val selected = libraryModeDisplayIndex(mode)
            val leading = with(density) { widths.take(selected).sumOf { it.roundToPx() + 2.dp.roundToPx() } }
            val trailing = leading + with(density) { widths[selected].roundToPx() }
            val previous = scroll.value
            val target = if (leading < previous) leading else if (trailing > previous + viewport) trailing - viewport else previous
            if (target != previous) scroll.scrollTo(target.coerceIn(0, maximum))
        }
        Row(Modifier.fillMaxWidth().selectableGroup().semantics { paneTitle = "Library formats" }.horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            libraryModeDisplayOrder.forEachIndexed { index, option ->
                val selected = option == mode
                var focused by remember { mutableStateOf(false) }
                val paper by animateColorAsState(if (selected) colors.selection else Color.Transparent,
                    rememberMotionAnimation<Color>(MotionKey.SelectionToolbar), label = "format paper")
                Box(Modifier.width(widths[index]).heightIn(min = ShelfControlTarget)
                    .onFocusChanged { focused = it.isFocused }
                    .selectable(selected, interactionSource = null, indication = null, enabled = enabled, role = Role.Tab) {
                        if (enabled && !selected) onSelect(option)
                    }.semantics { contentDescription = option.formatLabel }, contentAlignment = Alignment.Center) {
                    Box(Modifier.background(paper, ShelfTabPaper)
                        .then(if (focused) Modifier.border(1.dp, colors.ink, ShelfTabPaper) else Modifier)
                        .padding(horizontal = 5.dp, vertical = 5.dp)) {
                        Text(labels[index], Modifier.clearAndSetSemantics {}, style = style, softWrap = false, maxLines = 1,
                            color = if (selected) colors.onSelection else colors.mutedInk)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryCategoryViewport(
    expanded: Boolean,
    width: Dp,
    modifier: Modifier = Modifier,
    categories: @Composable () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val spec = if (LocalMotion.current.reduced || !rememberMotionEnabled()) snap<Float>()
        else rememberMotionAnimation<Float>(MotionKey.ReaderSidePanels)
    val animatedReveal by animateFloatAsState(if (expanded) 1f else 0f, spec, label = "category sidebar width")
    val reveal = animatedReveal.coerceIn(0f, 1f)
    Row(modifier) {
        if (reveal > 0f) {
            val ready = expanded && reveal == 1f
            val navigationBars = WindowInsets.navigationBars
            val capsule = (LocalFolioBarInset.current - navigationBars.asPaddingValues().calculateBottomPadding()).coerceAtLeast(0.dp)
            Box(Modifier.width(width * reveal).fillMaxHeight().clipToBounds()
                .then(if (ready) Modifier else Modifier.clearAndSetSemantics {})) {
                Box(Modifier.wrapContentWidth(Alignment.End, unbounded = true).width(width).fillMaxHeight()
                    .padding(bottom = capsule)
                    .windowInsetsPadding(navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom))) {
                    categories()
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            CompositionLocalProvider(LocalLibraryCategoryReveal provides reveal) { content(Modifier.fillMaxSize()) }
        }
    }
}
