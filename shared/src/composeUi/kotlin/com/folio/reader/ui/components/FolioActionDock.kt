package com.folio.reader.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontFamily
import com.folio.reader.ui.theme.rememberMotionAnimation
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.elements
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.rememberMotionEnabled

/** One functional glass target, shared by book and manga actions and Home. */
@Composable
fun FolioActionDock(title: String, subtitle: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, accent: Color = FolioTheme.colors.primary,
    progress: Float? = null, accessibilityLabel: String = title, enabled: Boolean = true) {
    val colors = FolioTheme.colors
    val elements = FolioTheme.elements
    val signal = elements.action
    val paper = com.folio.reader.ui.theme.LocalFolioAndroidAppearance.current
    val glass = LocalGlassInFlowGlass.current
    val filled = paper && !glass
    // Artwork may color touch feedback, but never the action or its label.
    val highlight = com.folio.reader.ui.theme.tameCover(accent, signal)
    val shape = FolioMaterialShapes.dock
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val motion = rememberMotionEnabled() && !com.folio.reader.ui.theme.LocalMotion.current.reduced
    val sheen = com.folio.reader.ui.theme.folioSheenGain()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var point by remember { mutableStateOf<Offset?>(null) }
    if (motion) {
        LaunchedEffect(interactions) { interactions.interactions.collect { event ->
            if (event is PressInteraction.Press) point = event.pressPosition.takeIf { it.isSpecified }
        } }
    }
    val response = animateFloatAsState(if (pressed) 1f else 0f,
        animationSpec = if (motion) rememberMotionAnimation(MotionKey.PressFocal) else snap(), label = "actionDockPress")
    Column(modifier.fillMaxWidth().heightIn(min = if (progress == null) 64.dp else 96.dp)
        .graphicsLayer { alpha = if (enabled) 1f else .5f }
        .then(if (filled) Modifier.background(signal, shape) else Modifier.folioReadingDockGlass(shape, elements.actionInk))
        .clip(shape).drawWithCache {
            onDrawBehind {
                val press = response.value.coerceIn(0f, 1f)
                if (press <= .001f) return@onDrawBehind
                val at = point.takeIf { motion && sheen > 0f }
                if (at == null) drawRect((if (filled) elements.onAction else signal).copy(alpha = .13f * press))
                else {
                    val radius = size.maxDimension * .62f
                    drawCircle(Brush.radialGradient(listOf((if (filled) elements.onAction else highlight).copy(alpha = .22f * press * sheen), Color.Transparent),
                        center = at, radius = radius), radius = radius, center = at)
                }
            }
        }.clickable(enabled = enabled, interactionSource = interactions, indication = null, role = Role.Button,
            onClickLabel = title, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = accessibilityLabel }
        .padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = FolioTheme.typography.titleMedium, color = if (filled) elements.onAction else elements.onSelection)
                if (subtitle.isNotBlank()) Text(subtitle, style = FolioTheme.typography.bodySmall,
                    fontFamily = if (paper) null else FontFamily.Monospace,
                    color = if (filled) elements.onAction else colors.onSurfaceVariant, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(40.dp).background(if (filled) elements.onAction.copy(alpha = .12f) else signal,
                FolioMaterialShapes.insetCorner(24.dp, 14.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = elements.onAction,
                    modifier = Modifier.size(22.dp).graphicsLayer {
                        translationX = if (motion) response.value * (if (rtl) -2 else 2).dp.toPx() else 0f
                    })
            }
        }
        progress?.let { FolioProgressBar(it) }
    }
}
