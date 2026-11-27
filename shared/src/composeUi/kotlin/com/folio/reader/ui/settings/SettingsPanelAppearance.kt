package com.folio.reader.ui.settings

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folio.reader.settings.CustomAppTheme
import com.folio.reader.settings.FOLIO_METALLIC_SHEEN_FULL
import com.folio.reader.settings.FOLIO_VIBRANCY_NEUTRAL
import com.folio.reader.settings.FOLIO_WIDGET_GLASS
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.Theme
import com.folio.reader.ui.components.FOLIO_CHROME_GLASS
import com.folio.reader.ui.components.FolioEdgeRole
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioSliderRow
import com.folio.reader.ui.components.GlassTreatment
import com.folio.reader.ui.components.LocalGlassRootCapabilities
import com.folio.reader.ui.components.chromeBarFill
import com.folio.reader.ui.components.chromeFill
import com.folio.reader.ui.components.folioField
import com.folio.reader.ui.components.FolioMaterialShapes
import com.folio.reader.ui.components.folioReadingDockGlass
import com.folio.reader.ui.components.folioSettingsChoice
import com.folio.reader.ui.components.FolioArtworkGlassScene
import com.folio.reader.ui.components.folioRoomSource
import com.folio.reader.ui.components.folioDataGlass
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.components.glassBlurred
import com.folio.reader.ui.components.profile
import com.folio.reader.ui.components.rememberFolioChromeMaterial
import com.folio.reader.ui.theme.AppPalette
import com.folio.reader.ui.theme.FolioColors
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioSurfaceOpacity
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalFolioAndroidAppearance
import com.folio.reader.ui.theme.atmosphere
import com.folio.reader.ui.theme.customAppThemeFrom
import com.folio.reader.ui.theme.readerVeilAlpha
import com.folio.reader.ui.theme.surfaceOpacity
import com.folio.reader.ui.theme.toArgbInt
import com.folio.reader.ui.theme.toFolioColors
import kotlin.math.roundToInt

/**
 * Appearance: the two settings screens that let a reader author the shell itself —
 * how solid its glass is, and what colours it is made of.
 *
 * Both are built on [AppearanceMockup], which is not a drawing of the app but the
 * app's own materials rendered small. It opens a nested `AppTheme` and uses
 * `folioField`, `folioVeil` and the real atmosphere, so a preview cannot drift
 * from the thing it previews: if the gradient changes, the preview changes.
 */

// ── Preview ──────────────────────────────────────────────────────────────────

/** Which element the preview should call attention to while a control is in use. */
enum class MockupFocus { NONE, TOP_BAR, NAV_BAR, PANEL, READER }

/**
 * A miniature of the shell in [colors] at [opacity].
 *
 * Every surface here is painted by the same modifier the real screen uses, at the
 * same alpha, so what the user sees is literally the result of their setting and
 * not an approximation of it. [focus] rings one element while its slider is being
 * dragged — with four translucent surfaces on screen at once, it is otherwise hard
 * to tell which one moved.
 */
@Composable
fun AppearanceMockup(
    colors: FolioColors,
    isDark: Boolean,
    opacity: FolioSurfaceOpacity,
    readerTheme: Theme,
    modifier: Modifier = Modifier,
    focus: MockupFocus = MockupFocus.NONE,
) {
    val shape = FolioShapes.card
    // The mockup is its own little app: nesting the theme means the miniature's
    // atmosphere is derived from the previewed palette, not the live one.
    // The miniature illustrates materials at a canonical scale; the real settings remain accessible.
    val illustrationDensity = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(illustrationDensity.density, 1f),
    ) {
    FolioTheme.AppTheme(
        palette = if (isDark) AppPalette.DARK else AppPalette.LIGHT,
        colors = colors,
        isDark = isDark,
        opacity = opacity,
    ) {
        FolioArtworkGlassScene(moving = false) {
        val atmos = FolioTheme.atmosphere
        Box(
            modifier = modifier
                .fillMaxWidth()
                // Big enough to judge. At the old 228dp the reader page — the one
                // surface people actually tune — was a sliver, and translucency
                // reads only when there is enough behind the glass to see through it.
                .height(320.dp)
                .clip(shape)
                // The page. This is the gradient and its three accent pools, so a
                // custom palette's background shows exactly as it will in the app.
                .border(1.dp, atmos.hairline, shape)
        ) {
            // An isolated, real ground source: the preview must never sample the settings page.
            Box(Modifier.matchParentSize().folioRoomSource().folioField())
            // The page runs the miniature's full height and is deliberately *not*
            // inset for the bars — they are drawn over it, exactly as the real shell
            // overlays a scrolling library. This is the whole point: with nothing
            // passing underneath them, a see-through bar and a solid one look
            // identical, which is why the old Column layout made the top-bar and
            // nav sliders look like they did nothing.
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MockShelfRow(height = 74.dp)
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MockContentCard(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        focus = focus == MockupFocus.PANEL,
                    )
                    MockReaderSheet(
                        readerTheme = readerTheme,
                        modifier = Modifier.weight(1.15f).fillMaxHeight(),
                        focus = focus == MockupFocus.READER,
                    )
                }
                MockShelfRow(height = 64.dp)
            }
            // One slider governs both ends of the window now, so one slider rings both: the
            // masthead and the capsule are the same surface in two places (FolioChromeMaterial)
            // and a preview that highlighted one of them would be describing a split the app
            // no longer has.
            val chromeFocus = focus == MockupFocus.TOP_BAR || focus == MockupFocus.NAV_BAR
            MockTopBar(
                modifier = Modifier.align(Alignment.TopCenter),
                focus = chromeFocus,
            )
            MockNavCapsule(
                modifier = Modifier.align(Alignment.BottomCenter),
                focus = chromeFocus,
            )
        }
        }
    }
    }
}

/**
 * A row of covers: the ground the bars float over.
 *
 * Covers rather than grey blocks because the bars are translucent over *colour* in
 * the real app, and grey tells you nothing about how a tint reads through glass.
 */
@Composable
private fun MockShelfRow(height: Dp, modifier: Modifier = Modifier) {
    val colors = FolioTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            colors.accentProgress,
            colors.accentDiscovery,
            colors.accentStreak,
            colors.primary,
        ).forEach { tint ->
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().weight(1f)
                        .background(tint.copy(alpha = 0.85f), FolioShapes.plateSmall)
                )
                Box(
                    Modifier.fillMaxWidth(0.8f).height(4.dp)
                        .background(colors.onSurfaceVariant.copy(alpha = 0.5f), CircleShape)
                )
            }
        }
    }
}

/** The masthead, painted with the same profile as [com.folio.reader.ui.components.FolioTopBar]. */
@Composable
private fun MockTopBar(modifier: Modifier = Modifier, focus: Boolean) {
    val colors = FolioTheme.colors
    val atmos = FolioTheme.atmosphere
    // The preview is painted flat, but it must quote the numbers the *real* bar will use: on
    // a device that blurs, the chrome knob steps to its glass tier, so a preview that ignored
    // that showed one opacity and the bar then drew another. Same tier in, same alpha out.
    //
    // Both of these moved with the masthead. The fill is the **chrome** profile, not
    // `topBarFill`, and the plane is the **chrome plane**, not `barGlass` — the preview was
    // quoting the bar's two retired decisions, which is how a preview ends up depicting a
    // surface the app does not draw.
    val chrome = rememberFolioChromeMaterial()
    val fill = FolioTheme.surfaceOpacity.chromeBarFill(blurred = glassBlurred())
    val veil = chrome.glass
    val scrim = atmos.barScrim.copy(alpha = atmos.barScrim.alpha * fill.scrim)
    val sheen = chrome.sheen
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Four passes in the real bar's own order — the ground under the OS icons, then
            // the plane, then the specular catch, then the edge. The scrim used to be the
            // first *stop* of the fill's gradient, which pushed the crown down to 0.35 and
            // the waist to 0.75 and left the preview depicting a decay the masthead does not
            // have (it runs 0 / 0.6 / 1 over its chrome band).
            .background(
                Brush.verticalGradient(
                    0f to scrim,
                    0.3f to scrim.copy(alpha = scrim.alpha * 0.70f),
                    1f to scrim.copy(alpha = scrim.alpha * 0.32f),
                )
            )
            .background(
                Brush.verticalGradient(
                    0f to veil.copy(alpha = fill.crown),
                    0.6f to veil.copy(alpha = fill.waist),
                    1f to veil.copy(alpha = fill.foot),
                )
            )
            .background(
                Brush.verticalGradient(
                    0f to sheen.copy(alpha = sheen.alpha * 0.30f * fill.presence),
                    0.38f to Color.Transparent,
                )
            )
            .focusRing(focus)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Library",
                style = FolioTheme.typography.titleMedium,
                color = colors.onBackground,
                maxLines = 1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(2) {
                    Box(
                        Modifier.size(11.dp)
                            .background(colors.onSurfaceVariant.copy(alpha = 0.55f), CircleShape)
                    )
                }
            }
        }
        // The bar's foot: the glass fade, then the §18 chrome rim inside it. The rule is no
        // longer per-call-site (`bottomRule` is inert), so the masthead has an edge on every
        // screen — the same `FolioEdgeRole.Chrome` rung the capsule's rim resolves from — and
        // the preview draws it, zero ink on the silhouette included.
        val edgeProfile = FolioEdgeRole.Chrome.profile
        val rimPeak = (chrome.hairline.alpha * edgeProfile.rimScale * fill.presence)
            .coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(FolioTokens.barGlassFade).background(
                Brush.verticalGradient(
                    listOf(veil.copy(alpha = fill.crown * 0.45f), Color.Transparent)
                )
            )
        )
        Box(
            Modifier.fillMaxWidth().height(edgeProfile.feather).background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.6f to chrome.hairline.copy(alpha = rimPeak),
                    1f to Color.Transparent,
                )
            )
        )
    }
}

/** A grouped-content panel: the app's most common surface. */
@Composable
private fun MockContentCard(modifier: Modifier = Modifier, focus: Boolean) {
    val colors = FolioTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth().weight(1f)
                .folioDataGlass(FolioShapes.inset)
                .focusRing(focus, FolioShapes.inset).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text("Glass", style = FolioTheme.typography.labelMedium, color = colors.onSurface, maxLines = 1)
            Box(Modifier.fillMaxWidth().height(4.dp).background(colors.primary.copy(alpha = .45f), CircleShape))
        }
        Box(Modifier.fillMaxWidth().height(72.dp)
            .folioReadingDockGlass(FolioMaterialShapes.dock, colors.accentProgress)
            .focusRing(focus, FolioMaterialShapes.dock), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, "Reading glass preview",
                tint = colors.onSurface, modifier = Modifier.size(24.dp))
        }
    }
}

/** Reader chrome over a page: the one surface whose ground is not the app's field. */
@Composable
private fun MockReaderSheet(readerTheme: Theme, modifier: Modifier = Modifier, focus: Boolean) {
    val colors = FolioTheme.colors
    val page = Color(readerTheme.background)
    val ink = Color(readerTheme.secondaryText)
    Box(
        modifier = modifier
            .clip(FolioShapes.inset)
            .background(page)
            .border(1.dp, FolioTheme.atmosphere.hairline, FolioShapes.inset),
    ) {
        // The page underneath, so the reader panel's translucency is legible.
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Chapter",
                style = FolioTheme.typography.labelMedium,
                color = Color(readerTheme.headingText),
                maxLines = 1,
            )
            repeat(10) { i ->
                Box(
                    Modifier
                        .fillMaxWidth(if (i % 3 == 2) 0.7f else 1f)
                        .height(4.dp)
                        .background(ink.copy(alpha = 0.5f), CircleShape)
                )
            }
        }
        // The reader's settings sheet, anchored to the bottom like the real one. It
        // deliberately covers several lines of the page: that overlap is the only
        // way "how transparent is this" is a question the preview can answer.
        val sheetShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .folioVeil(sheetShape, fillAlpha = FolioTheme.readerVeilAlpha)
                .focusRing(focus, sheetShape)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Aa",
                    style = FolioTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = "Text size",
                    style = FolioTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            listOf(0.45f, 0.7f).forEach { filled ->
                Box(
                    Modifier.fillMaxWidth().height(6.dp)
                        .background(colors.surfaceContainerHighest, CircleShape)
                ) {
                    Box(
                        Modifier.fillMaxWidth(filled).fillMaxHeight()
                            .background(colors.primary, CircleShape)
                    )
                }
            }
        }
    }
}

/** The floating nav capsule, in the same material and at the same alpha the shell gives it. */
@Composable
private fun MockNavCapsule(modifier: Modifier = Modifier, focus: Boolean) {
    val colors = FolioTheme.colors
    // The real capsule's three decisions, quoted rather than approximated: the chrome plane
    // as its fill, the chrome weight as its body, and the *tiered* chrome alpha. The preview
    // used to pass `surfaceOpacity.navBar` raw against `veilFill`, so it depicted a capsule
    // made of the content plane at an un-tiered alpha — and the mock masthead above it was
    // quoting its own retired pair. Two wrong previews of one surface.
    val chrome = rememberFolioChromeMaterial()
    Box(
        modifier = modifier.fillMaxWidth().padding(bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .folioVeil(
                    FolioShapes.pill,
                    fillColor = chrome.plane,
                    fillAlpha = FolioTheme.surfaceOpacity.chromeFill(glassBlurred()),
                    weight = chrome.weight,
                    // §18 — the mock capsule has to wear the real capsule's edge or the
                    // preview is previewing a surface the app never renders, which is the
                    // same failure the comment above this block already records once.
                    edge = FolioEdgeRole.Chrome,
                )
                .focusRing(focus, FolioShapes.pill)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(4) { i ->
                Box(
                    Modifier.size(if (i == 0) 12.dp else 10.dp).background(
                        if (i == 0) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f),
                        CircleShape,
                    )
                )
            }
        }
    }
}

/** A soft accent ring, only while the matching control is in use. */
@Composable
private fun Modifier.focusRing(
    active: Boolean,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(0.dp),
): Modifier =
    if (active) this.border(2.dp, FolioTheme.colors.primary.copy(alpha = 0.85f), shape) else this

// ── Transparency ─────────────────────────────────────────────────────────────

/**
 * Independent controls for each glass surface, including home-screen widgets on Android.
 *
 * Split this way because they answer different questions: the app's chrome and its cards sit
 * over the app's own page (taste), while reader chrome sits over a page being read
 * (legibility). One global "transparency" slider would force the same answer to both.
 *
 * The masthead and navigation share a density control, even when only navigation uses optical glass.
 */
@Composable
fun TransparencySettingsPanel(
    settings: ReaderSettings,
    onSettingsChange: (ReaderSettings) -> Unit,
    showWidgetControls: Boolean = false,
) {
    val colors = FolioTheme.colors
    val android = LocalFolioAndroidAppearance.current
    var fineTune by rememberSaveable { mutableStateOf(false) }
    var focus by remember { mutableStateOf(MockupFocus.NONE) }

    Column(verticalArrangement = Arrangement.spacedBy(FolioTokens.spaceBeat)) {
        GlassTreatmentPicker(settings, onSettingsChange)
        if (android) {
            MotionPolicyPicker(settings, onSettingsChange)
            Text("Material sample", style = FolioTheme.typography.titleSmall)
            MaterialTreatmentSpecimen(settings)
            Text("The same panel and navigation control under each treatment.",
                style = FolioTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (settings.liquidGlassEffects && LocalGlassRootCapabilities.current?.blur == false) {
                Text("This device uses painted surfaces instead of backdrop glass.",
                    style = FolioTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            TextButton(onClick = { fineTune = !fineTune }) {
                Text(if (fineTune) "Hide appearance adjustments" else "Fine-tune opacity and color")
            }
        }
        if (android && !fineTune) return@Column
        if (!android) {
            val (appColors, dark) = resolveAppColors(settings)
            AppearanceMockup(
                colors = appColors,
                isDark = dark,
                opacity = settings.surfaceOpacity(),
                readerTheme = settings.customTheme ?: Theme.getPreset(settings.themeId),
                focus = focus,
            )
        }
        Text(
            text = "Lower opacity lets the room show through. At 100%, surfaces are solid.",
            style = FolioTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )

        // One knob for the app's chrome, not two. The masthead and the floating capsule are
        // the same surface at opposite ends of the window (FolioChromeMaterial), and two
        // sliders for one material is where the split actually lived: the shipped defaults
        // were 0.35 for the bar against 0.9 for the capsule, so a reader who never touched
        // either still got a top bar with no surface on it over a clearly defined pill. The
        // writes stay in lockstep across both persisted fields, so an old settings blob keeps
        // loading and the pair can never disagree again.
        OpacityRow(
            label = "App bars",
            value = settings.navBarOpacity,
            accent = colors.accentDiscovery,
            onFocus = { focus = if (it) MockupFocus.TOP_BAR else MockupFocus.NONE },
            onChange = {
                onSettingsChange(settings.copy(navBarOpacity = it, topBarOpacity = it))
            },
        )
        OpacityRow(
            label = "Panels & cards",
            value = settings.panelOpacity,
            accent = colors.primary,
            onFocus = { focus = if (it) MockupFocus.PANEL else MockupFocus.NONE },
            onChange = { onSettingsChange(settings.copy(panelOpacity = it)) },
        )
        Text(
            "Changes app panels, cards and reading actions. " +
                "100% makes these surfaces solid. Printed pages and quote paper stay matte.",
            style = FolioTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        OpacityRow(
            label = "In-reader controls",
            value = settings.readerChromeOpacity,
            accent = colors.accentStreak,
            onFocus = { focus = if (it) MockupFocus.READER else MockupFocus.NONE },
            onChange = { onSettingsChange(settings.copy(readerChromeOpacity = it)) },
        )
        Text(
            text = if (android) "Controls and sheets stay dense enough to read over a page. This slider adjusts the amount of page that can show through."
            else "In-reader bars, the side rail and the reader's own sheets. 100% is " +
                "fully solid. Sheets keep more body over book pages without blur; low values trade legibility " +
                "for immersion.",
            style = FolioTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )

        if (showWidgetControls) {
            OpacityRow(
                label = "Home-screen widgets",
                value = settings.widgetOpacity,
                accent = colors.accentProgress,
                onFocus = { focus = MockupFocus.NONE },
                onChange = { onSettingsChange(settings.copy(widgetOpacity = it)) },
            )
            Text(
                text = "Continue Reading, Daily Rhythm and Audiobook widgets. Lower opacity reveals " +
                    "more of your wallpaper; 100% makes the widgets solid.",
                style = FolioTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }

        TextButton(
            onClick = {
                onSettingsChange(
                    settings.copy(
                        // Both chrome fields to the one designed chrome point. Resetting the
                        // bar to BAR_GLASS and the capsule to NAV_GLASS is what restored the
                        // split the "App bars" slider exists to remove.
                        topBarOpacity = FOLIO_CHROME_GLASS,
                        navBarOpacity = FOLIO_CHROME_GLASS,
                        panelOpacity = if (android) ReaderSettings().panelOpacity else FolioSurfaceOpacity.PANEL_GLASS,
                        readerChromeOpacity = 1f,
                        widgetOpacity = if (showWidgetControls) FOLIO_WIDGET_GLASS else settings.widgetOpacity,
                    )
                )
            }
        ) { Text("Reset opacity") }

        // The metallic-sheen slider. One scalar for the whole light response — every
        // specular rim, corner sheen, travelling glint, mirror band and the room's
        // lamp bloom — because the report was about the *effect*, not one surface:
        // a knob per material would have forced twenty answers to one question.
        // Full (the top, and the default) is the look the app has always shipped;
        // the slider only travels down from it, so today's build is the ceiling.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FolioSliderRow(
                label = "Metallic sheen",
                valueLabel = when {
                    settings.metallicSheen < 0.02f -> "Off"
                    settings.metallicSheen < 0.98f -> "Soft"
                    else -> "Full"
                },
                value = settings.metallicSheen.coerceIn(0f, FOLIO_METALLIC_SHEEN_FULL),
                onValueChange = {
                    onSettingsChange(
                        settings.copy(metallicSheen = it.coerceIn(0f, FOLIO_METALLIC_SHEEN_FULL))
                    )
                },
                valueRange = 0f..FOLIO_METALLIC_SHEEN_FULL,
            )
            Text(
                text = if (android) "Adjusts the rim on supported glass and the room light on animated backgrounds."
                else "How strongly every surface catches the light — the metallic " +
                    "glow on tabs, cards, plates, bars and the reading page, and the " +
                    "room's corner lamp. Full is the current look; lower it to soften " +
                    "the shine everywhere at once. Shadows and depth are not affected.",
                style = FolioTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        // The room's colour comes from the book now, and an amplitude this large
        // needs an exit. Off restores the palette's own atmosphere everywhere,
        // byte-for-byte. Contrast is not what is being traded either way: the tint
        // moves hue at pinned luminance, so it cannot take a ratio from ink.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Ambient colour",
                    style = FolioTheme.typography.bodyLarge,
                    color = colors.onSurface,
                )
                Text(
                    text = "Light the page, the bars and the cover glows from the " +
                        "book you are reading, so the room changes with your shelf. " +
                        "Off keeps every theme's own colours.",
                    style = FolioTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.ambientColor,
                onCheckedChange = { on ->
                    onSettingsChange(settings.copy(ambientColor = on))
                },
            )
        }
        // The Muted ↔ Vivid lever. One scalar, applied once in the atmosphere derivation, that
        // sets how saturated the room's field, pools and glass read. Like Ambient colour it moves
        // hue/chroma at pinned luminance, so it can make the room richer or quieter but never take
        // a contrast ratio from ink. Neutral (the midpoint) is the look that predates this knob.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FolioSliderRow(
                label = "Colour vibrancy",
                valueLabel = when {
                    settings.vibrancy < FOLIO_VIBRANCY_NEUTRAL - 0.02f -> "Muted"
                    settings.vibrancy <= FOLIO_VIBRANCY_NEUTRAL + 0.02f -> "Neutral"
                    else -> "Vivid"
                },
                value = settings.vibrancy.coerceIn(0f, 1f),
                onValueChange = { onSettingsChange(settings.copy(vibrancy = it.coerceIn(0f, 1f))) },
                valueRange = 0f..1f,
            )
            Text(
                text = "How saturated the room's colour is, from muted to vivid. The " +
                    "midpoint is the classic look. Luminance is held throughout, so this " +
                    "only changes how colourful the background reads, never text contrast.",
                style = FolioTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        // Wide-gamut colour. It is not a filter or a tint: the same numbers are drawn,
        // with a wider window to express them. Off maps everything into sRGB on the way
        // to the panel, which is what silently desaturated any cover authored in P3.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Wide colour gamut",
                    style = FolioTheme.typography.bodyLarge,
                    color = colors.onSurface,
                )
                Text(
                    text = "Let covers and page art keep the colour they were " +
                        "authored in, on displays that can show it. Nothing changes " +
                        "on a screen that cannot.",
                    style = FolioTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.wideGamutColor,
                onCheckedChange = { on ->
                    onSettingsChange(settings.copy(wideGamutColor = on))
                },
            )
        }

    }
}

@Composable
private fun OpacityRow(
    label: String,
    value: Float,
    accent: Color,
    onFocus: (Boolean) -> Unit,
    onChange: (Float) -> Unit,
) {
    FolioSliderRow(
        label = label,
        valueLabel = "${(value.coerceIn(FolioSurfaceOpacity.MIN, 1f) * 100).roundToInt()}%",
        value = value.coerceIn(FolioSurfaceOpacity.MIN, 1f),
        onValueChange = {
            onFocus(true)
            onChange(it)
        },
        valueRange = FolioSurfaceOpacity.MIN..1f,
        onValueChangeFinished = { onFocus(false) },
        accent = accent,
    )
}

/** One choice expresses the treatment; stored flags retain compatibility with existing installs. */
@Composable
internal fun GlassTreatmentPicker(settings: ReaderSettings, onSettingsChange: (ReaderSettings) -> Unit) {
    val android = LocalFolioAndroidAppearance.current
    val treatment = GlassTreatment.from(settings.liquidGlassEffects, settings.minimalLiquidGlass)
    val order = if (android) GlassTreatment.entries else listOf(GlassTreatment.Full, GlassTreatment.ControlsOnly, GlassTreatment.Matte)
    val labels = if (android) order.map { it.label } else listOf("Full", "Minimal", "Off")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FolioEyebrow(if (android) "Material treatment" else "Glass treatment", accent = FolioTheme.colors.primary)
        AppearanceChoices(labels, order.indexOf(treatment)) { index ->
            val next = order[index]
            if (next != treatment) onSettingsChange(settings.copy(
                liquidGlassEffects = next != GlassTreatment.Matte,
                minimalLiquidGlass = next == GlassTreatment.ControlsOnly,
            ))
        }
        Text(when (treatment) {
            GlassTreatment.Full -> if (android) "Softly frosted panels, with optical glass on navigation and comic or PDF scrubbers."
                else "Softly frosted panels, with optical glass on floating controls."
            GlassTreatment.ControlsOnly -> if (android) "Glass on navigation and the comic or PDF scrubber. Pages, cards and forms stay matte."
                else "Quiet paper panels. Glass stays on floating bars, menus and sheets."
            GlassTreatment.Matte -> "Painted surfaces. No backdrop blur or refraction."
        }, style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
    }
}

@Composable
internal fun AppearanceChoices(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val stacked = maxWidth < (labels.size * 90 * fontScale).dp || fontScale > 1.4f
        val choice: @Composable (Modifier, Int) -> Unit = { modifier, index ->
            val selected = index == selectedIndex
            Box(modifier.folioSettingsChoice(selected, FolioShapes.inset)
                .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(index) })
                .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(labels[index], style = FolioTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (selected) FolioTheme.colors.onSurface else FolioTheme.colors.onSurfaceVariant)
            }
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.indices.forEach { choice(Modifier.fillMaxWidth(), it) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.indices.forEach { choice(Modifier.weight(1f), it) }
        }
    }
}

// ── Custom theme ─────────────────────────────────────────────────────────────

/** The six authored roles, in the order they matter when building a theme. */
private enum class ThemeRole(val label: String, val hint: String) {
    BACKGROUND("Page", "The ground everything sits on. Its lightness decides dark or light."),
    SURFACE("Surface", "Cards, bars and sheets."),
    PRIMARY("Primary", "Selection, switches, progress."),
    PROGRESS("Progress accent", "Continue-reading cues — and the first background pool."),
    DISCOVERY("Discovery accent", "Browse and recommendations — the second pool."),
    STREAK("Streak accent", "Streaks and warnings — the third pool."),
}

private fun CustomAppTheme.role(role: ThemeRole): Int = when (role) {
    ThemeRole.BACKGROUND -> background
    ThemeRole.SURFACE -> surface
    ThemeRole.PRIMARY -> primary
    ThemeRole.PROGRESS -> accentProgress
    ThemeRole.DISCOVERY -> accentDiscovery
    ThemeRole.STREAK -> accentStreak
}

private fun CustomAppTheme.withRole(role: ThemeRole, argb: Int): CustomAppTheme = when (role) {
    ThemeRole.BACKGROUND -> copy(background = argb)
    ThemeRole.SURFACE -> copy(surface = argb)
    ThemeRole.PRIMARY -> copy(primary = argb)
    ThemeRole.PROGRESS -> copy(accentProgress = argb)
    ThemeRole.DISCOVERY -> copy(accentDiscovery = argb)
    ThemeRole.STREAK -> copy(accentStreak = argb)
}

/**
 * The theme maker.
 *
 * Six colours, not forty: the rest of the role set is derived (see
 * `CustomAppTheme.toFolioColors`), which is also why the page gradient and its
 * colour pools update as the three accents are edited — they are the pools.
 */
@Composable
fun CustomThemeSettingsPanel(
    settings: ReaderSettings,
    onSettingsChange: (ReaderSettings) -> Unit,
) {
    val colors = FolioTheme.colors
    val active = settings.customAppTheme
    var editing by remember { mutableStateOf(ThemeRole.BACKGROUND) }
    val appColors = resolveAppColors(settings)

    Column(verticalArrangement = Arrangement.spacedBy(FolioTokens.spaceBeat)) {
        AppearanceMockup(
            colors = appColors.first,
            isDark = appColors.second,
            opacity = settings.let {
                FolioSurfaceOpacity(
                    it.topBarOpacity, it.navBarOpacity, it.panelOpacity, it.readerChromeOpacity
                )
            },
            readerTheme = settings.customTheme ?: Theme.getPreset(settings.themeId),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Use a custom theme",
                    style = FolioTheme.typography.bodyLarge,
                    color = colors.onSurface,
                )
                Text(
                    text = if (active != null) {
                        "Replacing the ${AppPalette.byId(settings.appThemeId).label} pack."
                    } else {
                        "Off — the selected theme pack is in use."
                    },
                    style = FolioTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Switch(
                checked = active != null,
                onCheckedChange = { on ->
                    onSettingsChange(
                        settings.copy(
                            customAppTheme = if (on) {
                                customAppThemeFrom(AppPalette.byId(settings.appThemeId))
                            } else {
                                null
                            }
                        )
                    )
                },
            )
        }

        if (active == null) {
            Text(
                text = "Turn this on to start from the pack you are using now, then edit " +
                    "any of its six colours. The background gradient is generated from " +
                    "your three accents, so it follows every change.",
                style = FolioTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            return@Column
        }

        FolioEyebrow("Colours", accent = colors.primary)
        ThemeRole.entries.forEach { role ->
            RoleRow(
                role = role,
                argb = active.role(role),
                selected = editing == role,
                onClick = { editing = role },
            )
        }

        ColorEditor(
            argb = active.role(editing),
            onChange = { onSettingsChange(settings.copy(customAppTheme = active.withRole(editing, it))) },
        )

        FolioEyebrow("Start from a pack", accent = colors.primary)
        val palettes = if (LocalFolioAndroidAppearance.current) AppPalette.entries
            else AppPalette.entries.filter { it != AppPalette.PAPER_INK && it != AppPalette.PAPER_INK_NIGHT }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(palettes) { palette ->
                SeedChip(
                    palette = palette,
                    onClick = {
                        onSettingsChange(settings.copy(customAppTheme = customAppThemeFrom(palette)))
                    },
                )
            }
        }
    }
}

/** One role: its swatch, its name, and what it does. Tapping opens the editor. */
@Composable
private fun RoleRow(role: ThemeRole, argb: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = FolioTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FolioShapes.inset)
            .then(if (selected) Modifier.folioSettingsChoice(true, FolioShapes.inset) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(Color(argb), CircleShape)
                .border(1.dp, FolioTheme.atmosphere.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = if (isLightArgb(argb)) Color.Black.copy(alpha = 0.7f) else Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = role.label,
                style = FolioTheme.typography.labelLarge,
                color = colors.onSurface,
            )
            Text(
                text = role.hint,
                style = FolioTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = hexLabel(argb),
            style = FolioTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

/**
 * Hue/saturation/lightness rather than RGB. Three sliders that each mean something
 * ("more blue", "less grey", "darker") beat three that mean nothing on their own,
 * and the hue track shows the choice rather than describing it.
 */
@Composable
private fun ColorEditor(argb: Int, onChange: (Int) -> Unit) {
    val colors = FolioTheme.colors
    val hsv = remember(argb) { argbToHsv(argb) }
    Column(
        modifier = Modifier.fillMaxWidth().folioSettingsChoice(false, FolioShapes.inset).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(44.dp).background(Color(argb), FolioShapes.inset)
                    .border(1.dp, FolioTheme.atmosphere.hairline, FolioShapes.inset)
            )
            Text(
                text = hexLabel(argb),
                style = FolioTheme.typography.titleSmall,
                color = colors.onSurface,
            )
        }
        // The hue rail, drawn in hue itself.
        Box(
            Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(
                Brush.horizontalGradient(
                    (0..6).map { Color.hsv(it * 60f % 360f, 0.85f, 0.95f) }
                )
            )
        )
        FolioSliderRow(
            label = "Hue",
            valueLabel = "${hsv[0].roundToInt()}°",
            value = hsv[0],
            onValueChange = { onChange(hsvToArgb(it, hsv[1], hsv[2])) },
            valueRange = 0f..360f,
        )
        FolioSliderRow(
            label = "Saturation",
            valueLabel = "${(hsv[1] * 100).roundToInt()}%",
            value = hsv[1],
            onValueChange = { onChange(hsvToArgb(hsv[0], it, hsv[2])) },
            accent = Color.hsv(hsv[0], 0.85f, if (FolioTheme.atmosphere.isDark) 0.9f else 0.7f),
        )
        FolioSliderRow(
            label = "Brightness",
            valueLabel = "${(hsv[2] * 100).roundToInt()}%",
            value = hsv[2],
            onValueChange = { onChange(hsvToArgb(hsv[0], hsv[1], it)) },
            accent = Color.hsv(hsv[0], hsv[1].coerceAtLeast(0.15f), 0.85f),
        )
    }
}

/** Seeds the six roles from a built-in pack, so authoring never starts from nothing. */
@Composable
private fun SeedChip(palette: AppPalette, onClick: () -> Unit) {
    val c = palette.colors
    Column(
        modifier = Modifier
            .width(74.dp)
            .clip(FolioShapes.inset)
            .clickable(onClick = onClick)
            .folioSettingsChoice(false, FolioShapes.inset)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(26.dp).clip(FolioShapes.chip)
                .background(Brush.verticalGradient(listOf(c.background, c.surface)))
        ) {
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(c.accentProgress, c.accentDiscovery, c.accentStreak).forEach {
                    Box(Modifier.size(6.dp).background(it, CircleShape))
                }
            }
        }
        Text(
            text = palette.label,
            style = FolioTheme.typography.labelSmall,
            color = FolioTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── Shared helpers ───────────────────────────────────────────────────────────

/** The palette the app is actually running, custom theme included. */
@Composable
internal fun resolveAppColors(settings: ReaderSettings): Pair<FolioColors, Boolean> {
    val custom = settings.customAppTheme
    val palette = AppPalette.byId(settings.appThemeId)
    // Keyed on both so the slot survives toggling the custom theme on and off.
    return remember(custom, palette) {
        if (custom != null) {
            custom.toFolioColors() to custom.isDark
        } else {
            palette.colors to palette.isDark
        }
    }
}

private fun hexLabel(argb: Int): String {
    val hex = (argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')
    return "#$hex"
}

private fun isLightArgb(argb: Int): Boolean {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return r * 0.2126f + g * 0.7152f + b * 0.0722f > 0.5f
}

/** [hue 0..360, saturation 0..1, value 0..1]. */
private fun argbToHsv(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val hue = when {
        delta < 0.0001f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    return floatArrayOf(if (hue < 0f) hue + 360f else hue, if (max <= 0f) 0f else delta / max, max)
}

private fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int =
    Color.hsv(
        hue.coerceIn(0f, 360f) % 360f,
        saturation.coerceIn(0f, 1f),
        value.coerceIn(0f, 1f),
    ).toArgbInt()
