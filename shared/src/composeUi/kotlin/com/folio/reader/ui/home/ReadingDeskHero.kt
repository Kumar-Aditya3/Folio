package com.folio.reader.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folio.reader.manga.MangaBackend
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioActionDock
import com.folio.reader.ui.components.FolioArtworkGlassScene
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.rememberMotionEnabled
import com.folio.reader.ui.theme.rememberMotionSpec

/** The selected title and its actions follow the front of the revolving shelf. */
@Composable
internal fun ReadingDeskHero(
    items: List<ReadingNowItem>,
    item: ReadingNowItem?,
    backend: MangaBackend?,
    minimumHeight: Dp,
    tint: Color?,
    ambientColor: Boolean = true,
    onSelected: (ReadingNowItem) -> Unit,
    onOpenDetails: (ReadingNowItem) -> Unit,
    onContinue: (ReadingNowItem) -> Unit,
    onOpenLibrary: () -> Unit,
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
    FolioArtworkGlassScene(controller.moving) {
        Box(Modifier.fillMaxWidth()) {
            if (currentItem != null) ReadingDeskArtwork(items, controller, turnMotion, ambientColor, Modifier.matchParentSize())
            Column(
                Modifier.fillMaxWidth().heightIn(min = minimumHeight.coerceAtMost(640.dp))
                    .padding(horizontal = FolioTokens.gutter, vertical = 18.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (currentItem == null) {
                    FolioEyebrow("Your reading desk", accent = accent)
                    Text("Your next story is waiting", style = FolioTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center, color = colors.onSurface)
                    Button(onClick = onOpenLibrary) { Text("Browse your library") }
                    com.folio.reader.tumble.SableBookPresence("", "")
                } else {
                    AnimatedContent(
                        targetState = currentItem,
                        contentKey = { it.shelfKey() },
                        transitionSpec = {
                            (fadeIn(tween(captionDuration, easing = captionSpec.easing)) togetherWith
                                fadeOut(tween(captionDuration / 2, easing = captionSpec.easing))).using(null)
                        },
                        label = "shelfCaption",
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().testTag("home-shelf-caption")
                            .semantics { if (!controller.moving) liveRegion = LiveRegionMode.Polite },
                    ) { selected ->
                        Column(Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FolioEyebrow("In your hands / ${items.indexOfFirst { it.shelfKey() == selected.shelfKey() } + 1}", accent = accent)
                            Text(selected.title, style = FolioTheme.typography.headlineLarge.copy(
                                fontSize = 44.sp, lineHeight = 45.sp, letterSpacing = (-1.8).sp),
                                color = colors.onSurface, textAlign = TextAlign.Start,
                                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(selected.subtitle,
                                style = FolioTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                                minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    RevolvingReadingShelf(items, controller, backend, onSelected, onContinue, activeKey = item?.shelfKey())
                    val needsChapter = currentItem.kind == HomeItemKind.MANGA && currentItem.chapterId == null
                    FolioActionDock(if (needsChapter) "Choose chapter" else "Resume",
                        listOfNotNull(currentItem.caption?.takeIf { currentItem.kind == HomeItemKind.MANGA },
                            "${(currentItem.progress.coerceIn(0f, 1f) * 100).toInt()}% complete").joinToString(" · "),
                        onClick = { onContinue(currentItem) }, modifier = Modifier.widthIn(max = 480.dp),
                        accent = accent, enabled = !controller.moving,
                        accessibilityLabel = if (needsChapter) "Choose a chapter in ${currentItem.title}"
                            else "Continue reading ${currentItem.title}")
                    Row(Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onOpenDetails(currentItem) }, enabled = !controller.moving,
                            modifier = Modifier.heightIn(min = 48.dp)
                                .semantics { contentDescription = "Details for ${currentItem.title}" }) {
                            Text("Details", style = FolioTheme.typography.labelMedium)
                        }
                        TextButton(onClick = onOpenLibrary, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Your library", style = FolioTheme.typography.labelMedium)
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                        }
                    }
                    if (currentItem.kind == HomeItemKind.BOOK) {
                        com.folio.reader.ui.components.FolioReadingTrace(currentItem.id, currentItem.title, currentItem.progress)
                    }
                    com.folio.reader.tumble.SableNookLink(bookKey = currentItem.shelfKey(), title = currentItem.title,
                        cover = currentItem.coverPath, author = currentItem.subtitle)
                }
            }
        }
    }
}
