package com.folio.reader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.theme.*

/** Shared by the shipping bar and native visual review. Hosts own routing and haptics. */
data class FolioNavigationItem(
    val route: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val badgeCount: Int? = null,
    val outlinedIcon: androidx.compose.ui.graphics.vector.ImageVector = icon,
)

internal val navigationRibbonRise = 8.dp

/**
 * A continuous glass ribbon with a shallow raised crown over the current destination.
 * Selection changes the material, never the position or size of a tab's hit target.
 * No selection produces a plain ribbon rather than highlighting a clamped destination.
 */
internal data class NavigationRibbonShape(val position: Float?, val count: Int) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rise = with(density) { navigationRibbonRise.toPx() }.coerceAtMost(size.height / 4f)
        val radius = with(density) { 17.dp.toPx() }.coerceAtMost(minOf(size.width / 2f, (size.height - rise) / 2f))
        val slot = size.width / count.coerceAtLeast(1)
        val visualPosition = position?.let { if (layoutDirection == LayoutDirection.Rtl) count - 1f - it else it }
        val center = visualPosition?.let { slot * (it.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat()) + .5f) }
        // Keeping the crown within the corner tangencies also handles a single item.
        val half = if (center == null) 0f else minOf(slot * .46f, center - radius, size.width - radius - center).coerceAtLeast(0f)
        return Outline.Generic(Path().apply {
            moveTo(radius, rise)
            if (center != null && half > 0f) {
                lineTo(center - half, rise)
                cubicTo(center - half * .55f, rise, center - half * .60f, 0f, center - half * .22f, 0f)
                lineTo(center + half * .22f, 0f)
                cubicTo(center + half * .60f, 0f, center + half * .55f, rise, center + half, rise)
            }
            lineTo(size.width - radius, rise)
            quadraticBezierTo(size.width, rise, size.width, rise + radius)
            lineTo(size.width, size.height - radius)
            quadraticBezierTo(size.width, size.height, size.width - radius, size.height)
            lineTo(radius, size.height)
            quadraticBezierTo(0f, size.height, 0f, size.height - radius)
            lineTo(0f, rise + radius)
            quadraticBezierTo(0f, rise, radius, rise)
            close()
        })
    }
}

/** A translucent stain in the glass, not a second frosted surface. */
internal fun navigationRibbonTint(accent: Color): Color = accent.copy(alpha = .20f)

@Composable
fun FolioNavigationCapsule(
    items: List<FolioNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    suppressBlur: Boolean = false,
) {
    if (items.isEmpty()) return
    val chrome = rememberFolioChromeMaterial()
    val elements = FolioTheme.elements
    val android = LocalFolioAndroidAppearance.current
    val blurred = glassBlurred() && !suppressBlur
    val fill = FolioTheme.surfaceOpacity.chromeFill(blurred)
    val motion = rememberMotionEnabled() && !LocalMotion.current.reduced
    val validSelection = selectedIndex in items.indices
    val firm = LocalMaterialPreferences.current.enabled
    val position by animateFloatAsState(
        selectedIndex.coerceIn(items.indices).toFloat(),
        if (motion) { if (firm) androidx.compose.animation.core.tween(materialDuration(240))
            else rememberMotionAnimation<Float>(MotionKey.SegmentedIndicator) } else snap(),
        label = "navigationRibbonPosition",
    )
    val ribbonPosition = position.coerceIn(0f, items.lastIndex.toFloat())
    val glassShape = remember { RoundedCornerShape(17.dp) }
    val shape = if (android) glassShape else remember(ribbonPosition, validSelection, items.size) {
        NavigationRibbonShape(if (validSelection) ribbonPosition else null, items.size)
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val sheen = folioSheenGain()
    val tint = navigationRibbonTint(elements.action)
    val selectedInk = legibleOn(elements.action, tint.compositeOver(chrome.plane), elements.ink)
    // At accessibility sizes, reserve two lines for every label so icons stay aligned
    // and long destinations remain readable on a narrow phone.
    val density = LocalDensity.current
    val labelLines = if (density.fontScale > 1.5f) 2 else 1
    val labelHeight = with(density) { FolioTheme.typography.labelSmall.lineHeight.toDp() } * labelLines
    val inset = if (android) 12.dp else navigationRibbonRise + 10.dp
    val height = maxOf(FolioTokens.navFloatHeight, 20.dp + labelHeight + inset)
    androidx.compose.runtime.CompositionLocalProvider(LocalMaterialEdgeTint provides false) {
    Box(modifier.widthIn(max = FolioTokens.navFloatMaxWidth)
        .width((items.size * 84 + 10).dp).height(height)) {
        val material = if (android) Modifier.folioNavigationGlass(glassShape, chrome.plane.copy(alpha = fill), suppressBlur)
        else Modifier.folioVeil(shape, fillColor = chrome.plane, fillAlpha = fill,
            glass = GlassSpec.Control.copy(blurEnabled = !suppressBlur), weight = chrome.weight,
            edge = FolioEdgeRole.Chrome, castShadow = false, reliefGain = .45f, opticalShape = glassShape)
        Box(Modifier.matchParentSize()
            .then(material)
            .drawWithCache {
                val slot = size.width / items.size
                 val center = slot * ((if (rtl) items.lastIndex - ribbonPosition else ribbonPosition) + .5f)
                 val half = minOf(slot * .35f, 28.dp.toPx())
                 if (android) return@drawWithCache onDrawBehind {
                     if (validSelection) {
                         val top = 4.dp.toPx()
                         val foot = size.height - 4.dp.toPx()
                         val radius = 6.dp.toPx()
                         drawPath(Path().apply {
                             moveTo(center - half + radius, top)
                             lineTo(center + half - radius, top)
                             quadraticBezierTo(center + half, top, center + half, top + radius)
                             lineTo(center + half, foot)
                             lineTo(center, foot - radius)
                             lineTo(center - half, foot)
                             lineTo(center - half, top + radius)
                             quadraticBezierTo(center - half, top, center - half + radius, top)
                             close()
                         }, tint)
                        drawLine(selectedInk.copy(alpha = .85f), Offset(center - 7.dp.toPx(), 4.dp.toPx()),
                            Offset(center + 7.dp.toPx(), 4.dp.toPx()), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                val rise = navigationRibbonRise.toPx()
                val bookmark = Path().apply {
                    moveTo(center - half, 0f)
                    lineTo(center + half, 0f)
                    lineTo(center + half, size.height - 5.dp.toPx())
                    quadraticBezierTo(center + half, size.height - 3.dp.toPx(), center + half - 3.dp.toPx(), size.height - 4.dp.toPx())
                    lineTo(center, size.height - 10.dp.toPx())
                    lineTo(center - half + 3.dp.toPx(), size.height - 4.dp.toPx())
                    quadraticBezierTo(center - half, size.height - 3.dp.toPx(), center - half, size.height - 5.dp.toPx())
                    close()
                }
                val wash = Brush.verticalGradient(listOf(tint, tint.copy(alpha = .09f)))
                val rim = Brush.verticalGradient(listOf(elements.ink.copy(alpha = .16f * sheen), Color.Transparent))
                val outline = shape.createOutline(size, layoutDirection, this)
                onDrawBehind {
                    if (validSelection) {
                        drawPath(bookmark, wash)
                        drawLine(selectedInk.copy(alpha = .6f * sheen),
                            Offset(center - half * .30f, rise * .45f),
                            Offset(center + half * .30f, rise * .45f), strokeWidth = 1.dp.toPx())
                    }
                    drawOutline(outline, rim, style = Stroke(.65.dp.toPx()))
                }
            })
        Row(Modifier.fillMaxSize().selectableGroup()) {
            items.forEachIndexed { index, item ->
                FolioNavItem(item, selected = index == selectedIndex,
                    selectedInk = selectedInk, labelLines = labelLines, onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f))
            }
        }
    }
    }
}

@Composable
internal fun FolioNavItem(
    item: FolioNavigationItem,
    selected: Boolean,
    selectedInk: Color,
    labelLines: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val elements = FolioTheme.elements
    val crownInset = if (LocalFolioAndroidAppearance.current) 0.dp else navigationRibbonRise
    val motion = rememberMotionEnabled() && !LocalMotion.current.reduced
    val interaction = rememberFolioInteraction()
    val focused by interaction.collectIsFocusedAsState()
    val iconTint by animateColorAsState(
        if (selected) selectedInk else elements.mutedInk,
        if (motion) rememberMotionAnimation<Color>(MotionKey.SegmentedIndicator) else snap(),
        label = "navigationRibbonInk",
    )
    Box(modifier.fillMaxHeight().drawWithCache {
        onDrawBehind {
            if (focused) drawRoundRect(elements.ink, topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                size = Size((size.width - 6.dp.toPx()).coerceAtLeast(0f), (size.height - 6.dp.toPx()).coerceAtLeast(0f)),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                style = Stroke(1.5.dp.toPx()))
        }
    }
        .selectable(selected = selected, interactionSource = interaction, indication = null,
            role = Role.Tab, onClick = onClick), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(top = crownInset, start = 2.dp, end = 2.dp)
            .folioPressable(interaction, scaleTo = .96f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BadgedBox(badge = {
                item.badgeCount?.let { Badge { Text(it.toString()) } }
            }) {
                Icon(if (selected) item.icon else item.outlinedIcon, contentDescription = null,
                    tint = iconTint, modifier = Modifier.size(20.dp))
            }
            Text(item.label, style = FolioTheme.typography.labelSmall,
                color = if (selected) elements.ink else elements.mutedInk,
                minLines = labelLines, maxLines = labelLines,
                textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        }
    }
}
