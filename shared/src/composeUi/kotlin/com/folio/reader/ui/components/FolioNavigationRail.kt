package com.folio.reader.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.theme.*

internal fun navigationRailWidth(fontScale: Float): Float = 104f * fontScale.coerceIn(1f, 1.5f)
fun useNavigationRail(width: Float, height: Float, fontScale: Float = 1f): Boolean =
    width.isFinite() && height.isFinite() && height >= 280f && width >= maxOf(720f, 560f + navigationRailWidth(fontScale) + 24f)

@Composable
fun FolioNavigationRail(items: List<FolioNavigationItem>, selectedIndex: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, suppressBlur: Boolean = false) {
    if (items.isEmpty()) return
    val density = LocalDensity.current
    val chrome = rememberFolioChromeMaterial()
    val elements = FolioTheme.elements
    val shape = RoundedCornerShape(24.dp)
    val android = LocalFolioAndroidAppearance.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fill = FolioTheme.surfaceOpacity.chromeFill(glassBlurred() && !suppressBlur)
    val motion = rememberMotionEnabled() && !LocalMotion.current.reduced
    val position by animateFloatAsState(selectedIndex.coerceIn(items.indices).toFloat(),
        if (motion) rememberMotionAnimation(MotionKey.SegmentedIndicator) else snap(), label = "railSelection")
    val itemHeight = (76f * density.fontScale.coerceIn(1f, 1.5f)).dp
    val stain = navigationRibbonTint(elements.action)
    val ink = legibleOn(elements.action, if (android) elements.selection else elements.chrome, elements.ink)
    CompositionLocalProvider(LocalMaterialEdgeTint provides false) {
    val material = if (android) Modifier.folioNavigationGlass(shape, chrome.plane.copy(alpha = fill), suppressBlur)
        else Modifier.folioVeil(shape, fillColor = chrome.plane, fillAlpha = fill,
            glass = GlassSpec.Control.copy(blurEnabled = !suppressBlur), weight = chrome.weight,
            edge = FolioEdgeRole.Chrome, castShadow = false, opticalShape = shape)
    Column(modifier.width(navigationRailWidth(density.fontScale).dp).then(material)
        .padding(8.dp).verticalScroll(rememberScrollState()).selectableGroup().drawWithCache {
            onDrawBehind {
                if (selectedIndex in items.indices) {
                    val top = position * itemHeight.toPx()
                    drawRoundRect(if (android) stain else elements.action.copy(alpha = .13f),
                        Offset(0f, top), Size(size.width, itemHeight.toPx()), CornerRadius(18.dp.toPx()))
                    if (android) {
                        val x = if (rtl) size.width - 3.dp.toPx() else 3.dp.toPx()
                        val mid = top + itemHeight.toPx() / 2f
                        drawLine(ink, Offset(x, mid - 9.dp.toPx()), Offset(x, mid + 9.dp.toPx()),
                            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
        }) {
        items.forEachIndexed { index, item ->
            FolioNavItem(item, index == selectedIndex, ink, 2, { onSelect(index) },
                Modifier.fillMaxWidth().height(itemHeight))
        }
    }
    }
}

/** The content call has one stable slot when the window crosses the rail breakpoint. */
@Composable
fun FolioWideNavigation(items: List<FolioNavigationItem>, selectedIndex: Int, onSelect: (Int) -> Unit,
    visible: Boolean = true, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxSize()) {
        val rail = visible && useNavigationRail(maxWidth.value, maxHeight.value, fontScale)
        Box(Modifier.fillMaxSize().padding(start = if (rail) (navigationRailWidth(fontScale) + 24f).dp else 0.dp)) { content() }
        if (rail) FolioNavigationRail(items, selectedIndex, onSelect,
            Modifier.align(Alignment.CenterStart).padding(12.dp).heightIn(max = maxHeight - 24.dp))
    }
}
