package com.folio.reader.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.settings.*
import com.folio.reader.ui.components.*
import com.folio.reader.ui.reader.ReaderNavigationPreview
import com.folio.reader.ui.theme.*
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaterialStudioSettings(settings: ReaderSettings, onSettingsChange: (ReaderSettings) -> Unit) {
    val prefs = settings.materials.normalized()
    val android = LocalFolioAndroidAppearance.current
    var compareOriginal by rememberSaveable { mutableStateOf(false) }
    var undoMaterial by remember { mutableStateOf<MaterialPreferences?>(null) }
    val capabilities = LocalGlassRootCapabilities.current ?: LocalGlassCapabilities.current
    fun edit(change: (MaterialPreferences) -> MaterialPreferences) {
        compareOriginal = false
        val next = change(prefs).copy(background = MaterialBackground.EXISTING, animationSettingsVersion = 1)
        if (next != prefs) {
            if (android) undoMaterial = prefs
            onSettingsChange(settings.copy(materials = next))
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().toggleable(prefs.enabled, role = Role.Switch,
            onValueChange = { edit { old -> old.copy(enabled = it) } }).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Optical materials", style = FolioTheme.typography.titleMedium)
                Text(if (android) "Customize the finish of supported glass controls." else
                    "Glass finishes, cover reflections, precise shapes and coordinated light.",
                    style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Switch(prefs.enabled, onCheckedChange = null)
        }
        if (android) undoMaterial?.let { prior ->
            TextButton(onClick = {
                undoMaterial = null
                compareOriginal = false
                onSettingsChange(settings.copy(materials = prior))
            }) { Text("Undo material change") }
        }
        if (prefs.enabled) {
            if (android) {
                AppearanceChoices(listOf("My finish", "Original"), if (compareOriginal) 1 else 0) {
                    compareOriginal = it == 1
                }
                MaterialTreatmentSpecimen(settings, prefs.copy(enabled = !compareOriginal))
            } else {
                Text("Appearance workbench", style = FolioTheme.typography.titleSmall)
                MaterialStudioPreview(settings)
            }
            Text("Material finish", style = FolioTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MaterialFinish.entries.forEach { finish -> FilterChip(prefs.finish == finish,
                    onClick = {
                        if (prefs.finish != finish) {
                            edit { it.recipe(finish) }
                        }
                    }, label = { Text(finish.label) }) }
            }
            val preset = prefs.recipe(prefs.finish)
            if (android && (preset.color != prefs.color || preset.clarity != prefs.clarity || preset.depth != prefs.depth)) {
                Text("Custom sliders", style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant)
                TextButton(onClick = { edit { it.recipe(it.finish) } }) {
                    Text("Use this finish's default sliders")
                }
            }
            Text("Glass dye", style = FolioTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MaterialPigment.entries.forEach { pigment -> FilterChip(prefs.pigment == pigment,
                    onClick = { edit { it.copy(pigment = pigment) } }, label = { Text(pigment.label) }) }
            }
            MaterialStudioSlider("Glass tint", "Neutral", "Rich", prefs.color) { edit { old -> old.copy(color = it) } }
            Text("Changes the added glass tint. Theme colors and background animations stay the same.",
                style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            MaterialStudioSlider("Glass clarity", "Diffused", "Clear", prefs.clarity) { edit { old -> old.copy(clarity = it) } }
            MaterialStudioSlider("Depth", "Flat", "Dimensional", prefs.depth) { edit { old -> old.copy(depth = it) } }
            Text(if (android) "Background & animation is independent. Original is a comparison, not a reset."
                else "Choose every background in Settings → Animations. Motion and transparency preferences still apply. Turning Optical materials off keeps your chosen theme and animation.",
                style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            val availability = when {
                !settings.liquidGlassEffects && android -> "Matte is active in Materials & motion. Your finish stays saved."
                !settings.liquidGlassEffects -> "Glass effects are switched off in Transparency. Shape and control refinements remain available."
                android && !capabilities.blur -> "This device uses painted controls instead of backdrop glass. Your finish stays saved."
                else -> null
            }
            if (availability != null) Text(availability, style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.onSurfaceVariant)
        }
        FolioRule()
    }
}

/** The same actual matte/frosted panel and navigational glass against a fixed source. */
@Composable
internal fun MaterialTreatmentSpecimen(settings: ReaderSettings, materials: MaterialPreferences = settings.materials) {
    val caps = LocalGlassRootCapabilities.current ?: LocalGlassCapabilities.current
    val (colors, dark) = resolveAppColors(settings)
    FolioTheme.AppTheme(AppPalette.byId(settings.appThemeId), FontTheme.byId(settings.fontThemeId), colors, dark,
        opacity = settings.surfaceOpacity(), vibrancy = FolioVibrancy(settings.vibrancy),
        daylight = FolioDaylight.Neutral, sheen = FolioSheen(settings.metallicSheen),
        motion = settings.motion, materials = materials) {
        FolioGlassRoot(if (settings.liquidGlassEffects) caps else GlassCapabilities.None, inFlowGlass = !settings.minimalLiquidGlass) {
            val roles = FolioTheme.elements
            val shape = RoundedCornerShape(17.dp)
            val chrome = rememberFolioChromeMaterial()
            val navFill = chrome.plane.copy(alpha = FolioTheme.surfaceOpacity.chromeFill(glassBlurred()))
            Box(Modifier.fillMaxWidth().clip(shape).background(FolioTheme.colors.background)) {
                Row(Modifier.matchParentSize().folioBackdropSource()) {
                    Box(Modifier.weight(.58f).fillMaxHeight().background(roles.paper))
                    MaterialSampleCover(false, Modifier.weight(.42f).fillMaxHeight(), compact = true)
                }
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FolioGlassPanel(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                        Text("The reading room", style = FolioTheme.typography.titleSmall, color = roles.ink)
                        Text("Reference panel", style = FolioTheme.typography.bodySmall, color = roles.mutedInk)
                    }
                    Row(Modifier.align(Alignment.CenterHorizontally).widthIn(min = 132.dp).heightIn(min = 44.dp)
                        .folioNavigationGlass(shape, navFill, suppressBlur = false).padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(4.dp, 16.dp).background(roles.actionInk, RoundedCornerShape(2.dp)))
                        Text("Library", style = FolioTheme.typography.labelLarge, color = roles.ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialStudioSlider(label: String, low: String, high: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = FolioTheme.typography.bodyLarge)
            Text("${(value * 100).roundToInt()}%", style = FolioTheme.typography.labelLarge)
        }
        FolioSlider(value, onChange, Modifier.fillMaxWidth().semantics {
            contentDescription = "Material $label"; stateDescription = "${(value * 100).roundToInt()} percent"
        })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(low, style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            Text(high, style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
        }
    }
}

/** A contained real scene, with its own capture and light registry; never samples the Settings page. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MaterialStudioPreview(settings: ReaderSettings, modifier: Modifier = Modifier) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var alternateCover by rememberSaveable { mutableStateOf(false) }
    val basePalette = AppPalette.byId(settings.appThemeId)
    var dark by rememberSaveable(settings.appThemeId) { mutableStateOf(basePalette.isDark) }
    val previewSettings = if (settings.customAppTheme == null && dark != basePalette.isDark) flipThemeMode(settings) else settings
    val palette = AppPalette.byId(previewSettings.appThemeId)
    val (colors, isDark) = resolveAppColors(previewSettings)
    val capabilities = LocalGlassCapabilities.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FolioSegmented(listOf("Home", "Library", "Reader"), mode, { mode = it }, Modifier.fillMaxWidth())
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { alternateCover = !alternateCover }) { Text("Change sample cover") }
            if (settings.customAppTheme == null) TextButton(onClick = { dark = !dark }) {
                Text(if (dark) "Preview light" else "Preview dark")
            }
        }
        FolioTheme.AppTheme(palette, FontTheme.byId(settings.fontThemeId), colors, isDark,
            opacity = settings.surfaceOpacity(), vibrancy = FolioVibrancy(settings.vibrancy),
            sheen = FolioSheen(settings.metallicSheen), motion = settings.motion,
            materials = settings.materials, fieldOverrides = settings.fieldOverrides) {
            FolioGlassRoot(capabilities, inFlowGlass = !settings.minimalLiquidGlass) {
                MaterialPreviewScene(mode, alternateCover, previewSettings)
            }
        }
    }
}

@Composable
private fun MaterialPreviewScene(mode: Int, alternate: Boolean, settings: ReaderSettings) {
    var progress by remember { mutableFloatStateOf(.38f) }
    var showingLens by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val moving = rememberMotionEnabled() && !LocalMotion.current.reduced
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = 390.dp).clip(shape)) {
        Box(Modifier.matchParentSize().folioBackdropSource()) {
            FolioThemeBackground(Modifier.matchParentSize())
            Box(Modifier.matchParentSize().folioRoomScrim())
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(when (mode) { 0 -> "Continue reading"; 1 -> "Your library"; else -> "The Reading Room" },
                style = FolioTheme.typography.titleLarge)
            if (mode == 0) {
                Box(Modifier.fillMaxWidth().height(264.dp)) {
                    Row(Modifier.fillMaxWidth().folioBackdropSource(), horizontalArrangement = Arrangement.Center) {
                        MaterialSampleCover(alternate, Modifier.width(138.dp).height(196.dp))
                    }
                    FolioActionDock("Continue reading", "Chapter 3 · ${(progress * 100).roundToInt()}% read",
                        { expanded = !expanded }, modifier = Modifier.align(Alignment.BottomCenter), progress = progress)
                }
                if (expanded) Text("Use the progress control below to explore chapter locations.",
                    style = FolioTheme.typography.bodySmall)
            } else if (mode == 1) {
                com.folio.reader.ui.library.FolioSearchField(query, { query = it }, "Search sample library", Modifier.fillMaxWidth())
                Column(Modifier.fillMaxWidth().height(218.dp).verticalScroll(rememberScrollState()).folioBackdropSource(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(3) { index -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val coverAlternate = alternate.xor(index % 2 != 0)
                        MaterialSampleCover(coverAlternate, Modifier.width(66.dp).height(96.dp), compact = true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(if (coverAlternate) "A Quiet Coast" else "Small Worlds", style = FolioTheme.typography.titleMedium)
                            Text("Sample book · ${index + 2} chapters", style = FolioTheme.typography.bodySmall)
                        }
                    } }
                }
            } else {
                val page = settings.customTheme ?: Theme.getPreset(settings.themeId)
                Column(Modifier.fillMaxWidth().clip(StudioContinuousShape(FolioSoftShape(18.dp)))
                    .background(Color(page.background)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Chapter 3", style = FolioTheme.typography.labelLarge, color = Color(page.primaryText))
                    Text("The reading room was quiet but for the rain. Light gathered at the edge of the table, and the open book waited beneath it.",
                        style = FolioTheme.typography.bodyLarge, color = Color(page.primaryText))
                }
            }
            if (showingLens) ReaderNavigationPreview("Chapter ${(progress * 8).toInt().coerceAtMost(7) + 1}",
                "${(progress * 100).roundToInt()}% · Sample location", passage = "Light gathered at the edge of the table.",
                fraction = progress)
            Column(Modifier.fillMaxWidth().folioVeil(RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Explore chapter lens", style = FolioTheme.typography.labelMedium)
                FolioSlider(progress, { progress = it; showingLens = true }, Modifier.fillMaxWidth(),
                    onValueChangeFinished = { showingLens = false })
            }
            Text(if (!moving) "Reduced motion · still material preview"
                else "Live material preview · scroll Library or drag the progress control",
                style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun MaterialSampleCover(alternate: Boolean, modifier: Modifier, compact: Boolean = false) {
    val colors = FolioTheme.colors
    val first = if (alternate) colors.secondaryAccent else colors.primaryAccent
    val second = if (alternate) colors.primaryAccent else colors.tertiaryAccent
    val light = remember(first, second) { CoverLight(first, .75f, .2f, .6f,
        topLeft = second, topRight = first, bottomRight = second, bottomLeft = mixOklab(second, first, .3f), detail = .7f) }
    Column(modifier.studioLightSource(light).clip(RoundedCornerShape(3.dp))
        .background(Brush.linearGradient(listOf(first, second))).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        val ink = legibleOn(colors.onPrimary, first, colors.onSurface)
        if (!compact) Text("A. READER", style = FolioTheme.typography.labelSmall, color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (compact) { if (alternate) "QC" else "SW" } else if (alternate) "A Quiet Coast" else "Small Worlds",
            style = if (compact) FolioTheme.typography.labelLarge else FolioTheme.typography.titleLarge,
            maxLines = 3, overflow = TextOverflow.Ellipsis, color = legibleOn(colors.onPrimary, second, colors.onSurface))
    }
}
