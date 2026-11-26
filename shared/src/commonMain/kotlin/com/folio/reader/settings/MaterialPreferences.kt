package com.folio.reader.settings

import kotlinx.serialization.Serializable

/** App appearance only. Kept apart from per-book typography and existing theme/field choices. */
@Serializable
data class MaterialPreferences(
    val enabled: Boolean = false,
    val finish: MaterialFinish = MaterialFinish.CRYSTAL,
    val pigment: MaterialPigment = MaterialPigment.THEME,
    val color: Float = .72f,
    val clarity: Float = .60f,
    val depth: Float = .60f,
    /** Legacy 1.2.139 storage only. Animation selection now lives in ReaderSettings.fieldOverrides. */
    val background: MaterialBackground = MaterialBackground.PRISMATIC,
    val animationSettingsVersion: Int = 0,
) {
    fun normalized(): MaterialPreferences = copy(
        color = color.finiteUnit(.72f), clarity = clarity.finiteUnit(.60f), depth = depth.finiteUnit(.60f),
    )

    fun recipe(value: MaterialFinish): MaterialPreferences = copy(
        finish = value,
        color = when (value) { MaterialFinish.CRYSTAL -> .72f; MaterialFinish.SMOKED -> .52f; MaterialFinish.OPAL -> .58f },
        clarity = when (value) { MaterialFinish.CRYSTAL -> .80f; MaterialFinish.SMOKED -> .42f; MaterialFinish.OPAL -> .16f },
        depth = when (value) { MaterialFinish.CRYSTAL -> .68f; MaterialFinish.SMOKED -> .46f; MaterialFinish.OPAL -> .55f },
    )
}

private fun Float.finiteUnit(fallback: Float): Float = if (isFinite()) coerceIn(0f, 1f) else fallback

@Serializable
enum class MaterialFinish(val label: String) { CRYSTAL("Crystal & ink"), SMOKED("Smoked & brass"), OPAL("Paper & opal") }

@Serializable
enum class MaterialPigment(val label: String) { THEME("Theme color"), JADE("Jade"), PLUM("Plum"), GRAPHITE("Brass"), MARINE("Blue") }

@Serializable
enum class MaterialBackground(val label: String, val fieldToken: String? = null) {
    EXISTING("My animation"), PRISMATIC("Prismatic light", "PrismaticLight"), CAUSTICS("Glass caustics", "GlassCaustics"),
    INTERFERENCE("Interference arcs", "InterferenceArcs"), ECLIPSE("Eclipse", "Eclipse")
}

const val GLOBAL_FIELD_OVERRIDE_KEY = "__global_field__"

/** Move an active 1.2.139 choice once; preserve explicit My animation and per-theme overrides. */
fun ReaderSettings.migrateMaterialBackground(): ReaderSettings {
    if (!materials.enabled || materials.animationSettingsVersion >= 1) return this
    val token = materials.background.fieldToken
    return copy(
        fieldOverrides = if (token == null) fieldOverrides else fieldOverrides + (GLOBAL_FIELD_OVERRIDE_KEY to token),
        materials = materials.copy(background = MaterialBackground.EXISTING, animationSettingsVersion = 1),
    )
}
