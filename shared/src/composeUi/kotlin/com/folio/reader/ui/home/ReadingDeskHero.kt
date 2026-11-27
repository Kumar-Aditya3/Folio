package com.folio.reader.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folio.reader.manga.MangaBackend
import com.folio.reader.ui.components.FolioArtworkGlassScene
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioPaperSheet
import com.folio.reader.ui.components.FolioReadingTrace
import com.folio.reader.ui.components.LocalTabMorphActive
import com.folio.reader.ui.components.folioReadingDockGlass
import com.folio.reader.ui.components.inFlowGlassActive
import com.folio.reader.ui.components.legibleOn
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.elements
import com.folio.reader.ui.theme.mixOklab
import com.folio.reader.ui.theme.rememberMotionEnabled
import com.folio.reader.ui.theme.rememberMotionSpec
import com.folio.reader.ui.theme.tameCover

/** The selected title and its actions follow the front of the revolving shelf. */
@Composable
internal fun ReadingDeskHero(
    items: List<ReadingNowItem>,
    item: ReadingNowItem?,
    backend: MangaBackend?,
    minimumHeight: Dp,
    tint: Color?,
    ambientColor: Boolean = true,
    wide: Boolean,
    compact: Boolean,
    onSelected: (ReadingNowItem) -> Unit,
    onOpenDetails: (ReadingNowItem) -> Unit,
    onContinue: (ReadingNowItem) -> Unit,
    onOpenLibrary: (() -> Unit)?,
) {
    val colors = FolioTheme.colors
    val accent = colors.primary
    val motion = rememberMotionEnabled() && !LocalMotion.current.reduced
    val captionSpec = rememberMotionSpec(MotionKey.ShelfFadeSwap)
    val captionMotion = motion && captionSpec.durationMs > 0 && captionSpec.intensity > 0f
    val captionDuration = if (captionMotion) captionSpec.durationMs.coerceAtMost(180L).toInt() else 0
    val turnSpec = rememberMotionSpec(MotionKey.ReadingShelfTurn)
    val turnMotion = motion && turnSpec.durationMs > 0 && turnSpec.intensity > 0f
    val keys = items.map { it.shelfKey() }
    val scope = rememberCoroutineScope()
    val controller = remember(keys) {
        RevolvingShelfState(items.size, keys.indexOf(item?.shelfKey()).coerceAtLeast(0), scope)
    }
    val currentItem = items.getOrNull(controller.settledIndex) ?: item
    androidx.compose.runtime.LaunchedEffect(currentItem?.shelfKey()) {
        currentItem?.let { com.folio.reader.ui.theme.FolioFieldScene.select("${it.kind.name.lowercase()}:${it.id}") }
    }
    DisposableEffect(controller) { onDispose { controller.stop() } }
    com.folio.reader.ui.theme.FolioFieldPause(controller.moving)
    FolioArtworkGlassScene(controller.moving) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            if (currentItem != null) {
                ReadingDeskArtwork(items, controller, turnMotion, ambientColor, Modifier.matchParentSize())
            }
            Column(
                Modifier.widthIn(max = 920.dp).fillMaxWidth().heightIn(min = minimumHeight)
                    .padding(horizontal = FolioTokens.gutter, vertical = if (compact) 8.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            ) {
                if (currentItem == null) {
                    FolioPaperSheet(layered = true) {
                        FolioEyebrow("Your reading desk", accent = accent)
                        Text("Nothing on the desk yet", style = FolioTheme.typography.headlineMedium,
                            color = colors.onSurface)
                        Text("Pick a title from Library to start reading.", color = colors.onSurfaceVariant,
                            style = FolioTheme.typography.bodyMedium)
                        if (onOpenLibrary != null) {
                            TextButton(onClick = onOpenLibrary) { Text("Browse your library") }
                        }
                    }
                    com.folio.reader.tumble.SableBookPresence("", "")
                } else {
                    val action = currentItem.deskAction()
                    val canOpen = !controller.moving && !LocalTabMorphActive.current
                    val caption: @Composable () -> Unit = {
                        AnimatedContent(
                            targetState = currentItem,
                            contentKey = { it.shelfKey() },
                            transitionSpec = {
                                (fadeIn(tween(captionDuration, easing = captionSpec.easing)) togetherWith
                                    fadeOut(tween(captionDuration / 2, easing = captionSpec.easing))).using(null)
                            },
                            label = "shelfCaption",
                            modifier = Modifier.fillMaxWidth().testTag("home-shelf-caption")
                                .semantics { if (!controller.moving) liveRegion = LiveRegionMode.Polite },
                        ) { selected ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FolioEyebrow("Reading desk / ${items.indexOfFirst { it.shelfKey() == selected.shelfKey() } + 1}", accent = accent)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(selected.title, style = FolioTheme.typography.headlineLarge.copy(
                                        fontSize = if (wide) 42.sp else 36.sp,
                                        lineHeight = if (wide) 44.sp else 38.sp,
                                        letterSpacing = (-1.1).sp),
                                        color = colors.onSurface, minLines = if (onOpenLibrary != null) 2 else 1,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (onOpenLibrary != null || selected.subtitle.isNotBlank()) {
                                        Text(selected.subtitle, style = FolioTheme.typography.bodyMedium,
                                            color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    val shelf: @Composable () -> Unit = {
                        RevolvingReadingShelf(items, controller, backend, onSelected, onContinue,
                            activeKey = item?.shelfKey(), coverLimit = if (compact) 120.dp else 158.dp)
                    }
                    val actions: @Composable () -> Unit = {
                        val status = when (action) {
                            DeskAction.START -> "Unread"
                            DeskAction.CHOOSE_CHAPTER -> "Pick a chapter to begin"
                            DeskAction.CONTINUE -> currentItem.caption
                                ?: "${(currentItem.progress.coerceIn(0f, 1f) * 100).toInt()}% complete"
                        }
                        val elements = FolioTheme.elements
                        val shape = RoundedCornerShape(FolioTokens.radiusControl)
                        val glass = ambientColor && inFlowGlassActive()
                        val pigment = tint?.takeIf { ambientColor }
                            ?.let { mixOklab(elements.action, tameCover(it, elements.action), .32f) } ?: elements.action
                        val stock = mixOklab(elements.paper, pigment, .29f)
                        val opacity = if (glass) .68f else .86f
                        val ground = stock.copy(alpha = opacity).compositeOver(colors.background)
                        val ink = legibleOn(elements.actionInk, ground, elements.ink, minRatio = 5.5)
                        val detailInk = legibleOn(elements.mutedInk, ground, elements.ink, minRatio = 5.5)
                        val frost = Brush.verticalGradient(
                            0f to mixOklab(stock, elements.paper, .22f).copy(alpha = opacity),
                            1f to mixOklab(stock, pigment, .08f).copy(alpha = opacity),
                        )
                        OutlinedButton(
                            onClick = { onContinue(currentItem) }, enabled = canOpen,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = ink, disabledContentColor = detailInk,
                            ),
                            border = BorderStroke(1.dp, ink.copy(alpha = if (canOpen) .28f else .16f)),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            shape = shape,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .then(if (glass) Modifier.folioReadingDockGlass(shape, ink) else Modifier)
                                .background(frost, shape)
                                .semantics {
                                    contentDescription = action.accessibilityLabel(currentItem.title)
                                    stateDescription = status
                                }
                                .testTag("home-reading-action"),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(action.label, style = FolioTheme.typography.titleSmall)
                                    Text(status, style = FolioTheme.typography.bodySmall, color = detailInk)
                                }
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                                    modifier = Modifier.size(20.dp))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { onOpenDetails(currentItem) }, enabled = canOpen,
                                modifier = Modifier.heightIn(min = 48.dp)
                                    .semantics { contentDescription = "Details for ${currentItem.title}" }) {
                                Text("Details", style = FolioTheme.typography.labelMedium)
                            }
                            if (onOpenLibrary != null) {
                                TextButton(onClick = onOpenLibrary, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Your library", style = FolioTheme.typography.labelMedium)
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                                }
                            }
                        }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { shelf() }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                caption()
                                actions()
                            }
                        }
                    } else {
                        caption()
                        shelf()
                        actions()
                    }
                    if (currentItem.kind == HomeItemKind.BOOK && action == DeskAction.CONTINUE) {
                        FolioReadingTrace(currentItem.id, currentItem.title, currentItem.progress)
                    }
                    com.folio.reader.tumble.SableNookLink(bookKey = currentItem.shelfKey(), title = currentItem.title,
                        cover = currentItem.coverPath, author = currentItem.subtitle)
                }
            }
        }
    }
}

internal enum class DeskAction(val label: String) {
    START("Start reading"), CONTINUE("Continue reading"), CHOOSE_CHAPTER("Choose chapter");

    fun accessibilityLabel(title: String): String =
        if (this == CHOOSE_CHAPTER) "Choose a chapter in $title" else "$label $title"
}

internal fun ReadingNowItem.deskAction(): DeskAction = when {
    kind == HomeItemKind.MANGA && chapterId.isNullOrBlank() -> DeskAction.CHOOSE_CHAPTER
    kind == HomeItemKind.BOOK && !hasStarted -> DeskAction.START
    else -> DeskAction.CONTINUE
}
