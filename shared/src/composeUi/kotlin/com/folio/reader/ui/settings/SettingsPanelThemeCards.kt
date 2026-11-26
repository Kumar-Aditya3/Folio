package com.folio.reader.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folio.reader.ui.components.FolioSegmented
import com.folio.reader.ui.components.folioPanel
import com.folio.reader.ui.components.folioPressable
import com.folio.reader.ui.components.folioSettingsChoice
import com.folio.reader.ui.components.rememberFolioInteraction
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.atmosphere
import com.folio.reader.ui.theme.describe
import com.folio.reader.ui.theme.displayName
import com.folio.reader.ui.theme.paneFill

/**
 * A theme pack, previewed as a **miniature of the app itself**: a live field band in that
 * theme's own animation, a row of its real accents, a page with heading and body lines, name
 * beneath. Selection lifts the card to the raised material with an accent-lit rim, so choosing a
 * theme feels like picking up an object rather than ticking a radio button.
 *
 * Three things make the card tell the truth about the theme:
 *  - **The band is a gradient of the theme's own accents.** It used to run the theme's
 *    Mirage shader frozen to one frame; the animation became its own setting, and then the
 *    shader field left the app entirely (see FolioThemeBackground's note), so the card is
 *    purely the palette: colours, not motion.
 *  - **The accents are the real multi-hue palette**, four swatches rather than one dot, so a
 *    theme that is cobalt + sienna + verdigris + gold reads as four colours.
 *  - **Every colour is read post-[folioRenderedColors]**, the same deepen-ink + legible-accents
 *    pass the app itself applies, so the preview matches what renders.
 *
 * The miniature always shows the pack's face for the mode the picker is in, so flipping the
 * switch turns every card at once — colours and name crossfade into their other face.
 */
@Composable
internal fun ThemePackCard(
    pack: com.folio.reader.ui.theme.ThemePack,
    dark: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    // §16: the System pack's live preview — the wallpaper-derived colours of the
    // face being shown. Null for every other pack (and for System where the
    // platform cannot derive one, in which case the card is not shown at all).
    previewColors: com.folio.reader.ui.theme.FolioColors? = null,
) {
    val colors = com.folio.reader.ui.theme.FolioTheme.colors
    val raw = previewColors
        ?: com.folio.reader.ui.theme.AppPalette.byId(pack.appPaletteId(dark)).colors
    // The colours the app will actually render for this palette — not the raw authored set.
    val spec = com.folio.reader.ui.theme.folioRenderedColors(raw)
    val page = com.folio.reader.settings.Theme.getPreset(pack.readerThemeId(dark))
    val shape = FolioShapes.inset
    val interaction = rememberFolioInteraction()
    val fade = tween<androidx.compose.ui.graphics.Color>(FolioTokens.motionStandard.toInt())
    val chromeBackground by animateColorAsState(spec.background, fade, label = "chromeBg")
    val chromeInk by animateColorAsState(spec.onBackground, fade, label = "chromeInk")
    val pageBackground by animateColorAsState(Color(page.background), fade, label = "pageBg")
    val pageHeading by animateColorAsState(Color(page.headingText), fade, label = "pageHeading")
    val pageInk by animateColorAsState(Color(page.secondaryText), fade, label = "pageInk")
    // The theme's four most telling accents, in palette order.
    val accents = listOf(spec.primary, spec.accentProgress, spec.accentDiscovery, spec.accentAnnotation)
    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .width(148.dp)
            .folioPressable(interaction, scaleTo = 0.96f)
            .folioSettingsChoice(selected, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        // The accent band: a gradient of the theme's own accents. The animation
        // frame used to sit here, but the background animation is its own setting
        // now (the picker below the cards), so the card is purely the palette: no
        // shader frame on top, just the theme's colours.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        accents.ifEmpty { listOf(chromeBackground, chromeBackground) }
                    )
                )
        )
        // Mini app chrome: the real accent row plus a title-bar line.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(chromeBackground)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                accents.forEach { accent ->
                    val dot by animateColorAsState(accent, fade, label = "accentDot")
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(dot, CircleShape)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .background(chromeInk.copy(alpha = 0.35f), RoundedCornerShape(2.dp))
            )
        }
        // Mini page: heading and body lines in the reader theme's own ink.
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(pageBackground)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(6.dp)
                    .background(pageHeading, RoundedCornerShape(3.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(pageInk.copy(alpha = 0.75f), RoundedCornerShape(3.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(4.dp)
                    .background(pageInk.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
            )
        }
        // The pair's name for this face, dissolving into its other face as the
        // mode flips — "Honey" fading into "Ember" is the whole point of pairs.
        androidx.compose.animation.AnimatedContent(
            targetState = pack.name(dark),
            transitionSpec = {
                fadeIn(tween(FolioTokens.motionStandard.toInt())) togetherWith
                    fadeOut(tween(FolioTokens.motionStandard.toInt()))
            },
            label = "packName",
        ) { name ->
            Text(
                name,
                style = com.folio.reader.ui.theme.FolioTheme.typography.titleSmall,
                color = if (selected) colors.primary else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
            )
        }
        Text(pack.material, style = com.folio.reader.ui.theme.FolioTheme.typography.labelSmall,
            color = colors.onSurfaceVariant, minLines = 2, maxLines = 2,
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
    }
}

/**
 * The per-theme background-animation picker for the currently selected pack: a scrolling row of
 * **detail tiles** — **Default** (the pack's designed field, clears any override), **Plain** (no
 * animation, static ramp), then every [com.folio.reader.ui.theme.FolioFieldKind] family. The ten
 * designed-default families lead; the remaining Mirage families follow. Each tile carries a colour
 * swatch, the family's name and a one-line description of its motion, so the choice is legible
 * rather than a bare token. The lit tile is the pack's current effective choice; tapping writes
 * into `ReaderSettings.fieldOverrides` keyed by [packId] (Default stores nothing). Selection
 * language matches the cards: the chosen tile lifts to the raised material with an accent rim.
 *
 * `PaperTexture` is absent by decree — it is the one family the user ordered removed outright;
 * see `MeshField.android.kt`'s dispatch note.
 */
@Composable
internal fun ThemeFieldOverridePicker(
    packId: String,
    current: String?,
    onChoose: (String?) -> Unit,
) {
    val colors = com.folio.reader.ui.theme.FolioTheme.colors
    val defaultKind = com.folio.reader.ui.theme.folioFieldKindFor(packId)
    // Options in a deliberate order: Default and Plain first, then the ten designed-default
    // families, then every other Mirage family the app can render.
    data class FieldOption(val token: String?, val title: String, val subtitle: String)
    val studies = listOf(com.folio.reader.ui.theme.FolioFieldKind.PrismaticLight,
        com.folio.reader.ui.theme.FolioFieldKind.GlassCaustics,
        com.folio.reader.ui.theme.FolioFieldKind.InterferenceArcs,
        com.folio.reader.ui.theme.FolioFieldKind.Eclipse)
    val optical = listOf(com.folio.reader.ui.theme.FolioFieldKind.WindowShadows,
        com.folio.reader.ui.theme.FolioFieldKind.FlutedGlass,
        com.folio.reader.ui.theme.FolioFieldKind.EmbossedPaper,
        com.folio.reader.ui.theme.FolioFieldKind.Chladni)
    val ordered = studies + optical + com.folio.reader.ui.theme.FOLIO_DEFAULT_FIELD_KINDS +
        com.folio.reader.ui.theme.FolioFieldKind.entries.filterNot {
            it in com.folio.reader.ui.theme.FOLIO_DEFAULT_FIELD_KINDS || it in optical || it in studies
        }
    val options: List<FieldOption> = buildList {
        add(FieldOption(null, "Default", defaultKind.displayName() + " · the app default"))
        add(FieldOption(com.folio.reader.ui.theme.FOLIO_FIELD_PLAIN, "Plain", "No animation — static ground"))
        ordered.forEach { add(FieldOption(it.name, it.displayName(), it.describe())) }
    }
    val accents = listOf(colors.primary, colors.secondary, colors.tertiary)
    // The row is a pushed settings destination: popping it disposes the composition, so a
    // bare scroll state would reopen at the leftmost tile every time — the user's report that
    // the animation section "resets to the leftmost every time I reopen". Remember the last
    // scroll position in a process-lifetime holder keyed by pack and restore it verbatim on
    // re-entry, so the row reopens exactly where it was left. The first time a pack is seen
    // there is nothing saved, so fall back to scrolling the persisted selection into view
    // (the old behaviour) rather than the leftmost tile.
    val selectedIndex = options.indexOfFirst { it.token == current }.coerceAtLeast(0)
    val saved = FieldPickerScrollMemory.get(packId)?.takeIf { it.token == current }
    val latestChoice = rememberUpdatedState(current)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = saved?.index ?: selectedIndex,
        initialFirstVisibleItemScrollOffset = saved?.offset ?: 0,
    )
    DisposableEffect(packId) {
        onDispose {
            FieldPickerScrollMemory.put(
                packId,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                latestChoice.value,
            )
        }
    }
    val previousChoice = remember(packId) { mutableStateOf(current) }
    LaunchedEffect(packId, current) {
        if (previousChoice.value != current) {
            previousChoice.value = current
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) listState.scrollToItem(selectedIndex)
        }
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { opt ->
            val selected = opt.token == current
            val interaction = rememberFolioInteraction()
            val shape = FolioShapes.inset
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .width(150.dp)
                    .folioPressable(interaction, scaleTo = 0.95f)
                    .folioSettingsChoice(selected, shape)
                    .selectable(selected = selected, role = Role.RadioButton, interactionSource = interaction, indication = null) {
                        onChoose(opt.token)
                    },
            ) {
                // Swatch band: Plain shows the flat ground; everything else a sweep of the
                // theme's accents, so the tile reads as part of this palette.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(
                            if (opt.token == com.folio.reader.ui.theme.FOLIO_FIELD_PLAIN) {
                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                    listOf(colors.background, colors.background)
                                )
                            } else {
                                androidx.compose.ui.graphics.Brush.horizontalGradient(accents)
                            }
                        )
                ) {
                    val kind = if (opt.token == null) defaultKind else
                        com.folio.reader.ui.theme.FolioFieldKind.entries.firstOrNull { it.name == opt.token }
                    if (kind != null && kind in studies) {
                        val background = com.folio.reader.settings.MaterialBackground.entries.first { it.fieldToken == kind.name }
                        com.folio.reader.ui.theme.FolioStudioField(background, Modifier.fillMaxSize(), preview = true)
                    } else if (kind != null && kind in optical) {
                        val atmosphere = com.folio.reader.ui.theme.FolioTheme.atmosphere
                        com.folio.reader.ui.theme.FolioOpticalField(kind,
                            atmosphere.fieldTop, atmosphere.fieldBottom, atmosphere.pools,
                            animate = true, emphasis = 1f, modifier = Modifier.fillMaxSize(), preview = true)
                    } else if (kind != null) {
                        val atmosphere = com.folio.reader.ui.theme.FolioTheme.atmosphere
                        com.folio.reader.ui.theme.FolioThemeField(kind,
                            top = atmosphere.fieldTop, bottom = atmosphere.fieldBottom, pools = atmosphere.pools,
                            accents = accents, isDark = atmosphere.isDark,
                            animate = com.folio.reader.ui.theme.rememberMotionEnabled(),
                            modifier = Modifier.fillMaxSize())
                    }
                }
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = opt.title,
                        style = com.folio.reader.ui.theme.FolioTheme.typography.titleSmall,
                        color = if (selected) colors.primary else colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = opt.subtitle,
                        style = com.folio.reader.ui.theme.FolioTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * The light/dark switch for the theme packs section, built on [FolioSegmented]
 * so its lit indicator glides between the two segments like every other
 * segmented control in the app. Tapping the unselected segment flips the active
 * pack to its other face; tapping the lit one is a no-op, so the control is a
 * switch, not two buttons.
 *
 * Disabled while a custom app theme is active: a custom theme owns its
 * polarity, and flipping underneath it would change nothing the user can see.
 */
@Composable
internal fun ThemeModeToggle(
    dark: Boolean,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    FolioSegmented(
        options = listOf("Light", "Dark"),
        selectedIndex = if (dark) 1 else 0,
        // FolioSegmented only fires onSelect for the segment that is not already
        // lit, so a bare onToggle() flips to the tapped face. Gated on [enabled]
        // because the control has no native disabled state: the dimmed alpha
        // shows the state and the no-op keeps a custom theme's polarity fixed.
        onSelect = { if (enabled) onToggle() },
        modifier = Modifier.alpha(if (enabled) 1f else 0.45f),
    )
}

/**
 * A typeface pairing, shown as a specimen: the display face at 28sp doing what it
 * actually does, over the pairing's name. Same selection language as the theme
 * cards — the chosen one lifts.
 */
@Composable
internal fun FontThemeCard(
    fontTheme: com.folio.reader.ui.theme.FontTheme,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = com.folio.reader.ui.theme.FolioTheme.colors
    val shape = FolioShapes.inset
    val interaction = rememberFolioInteraction()
    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .width(132.dp)
            .folioPressable(interaction, scaleTo = 0.96f)
            .folioSettingsChoice(selected, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Ag",
            fontFamily = com.folio.reader.ui.theme.UiFonts.display(fontTheme, weight = 600, opticalSize = 28f),
            fontSize = 30.sp,
            color = colors.onSurface,
        )
        Text(
            fontTheme.label,
            style = com.folio.reader.ui.theme.FolioTheme.typography.titleSmall,
            color = if (selected) colors.primary else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Process-lifetime memory of the animation picker's horizontal scroll position, keyed by
 * theme pack. The picker lives in a settings destination that is disposed on back-press, so a
 * plain [rememberLazyListState] cannot survive a reopen; stashing the first-visible index and
 * offset here lets the row reopen exactly where the user left it. Deliberately not persisted to
 * disk — this is session scroll state, not a user setting.
 */
private object FieldPickerScrollMemory {
    data class Pos(val index: Int, val offset: Int, val token: String?)

    private val byPack = mutableMapOf<String, Pos>()

    fun get(packId: String): Pos? = byPack[packId]

    fun put(packId: String, index: Int, offset: Int, token: String?) {
        byPack[packId] = Pos(index, offset, token)
    }
}
