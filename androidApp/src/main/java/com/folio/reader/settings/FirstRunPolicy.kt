package com.folio.reader.settings

// Keep these ordinals: older interrupted setups at removed steps return to Welcome.
internal enum class FirstRunStep { Welcome, Appearance }

/** Updates migrate quietly; an interrupted first-install setup resumes even after an update. */
internal fun needsFirstRunSetup(completed: Boolean, legacyIntroduced: Boolean,
    started: Boolean, freshInstallation: Boolean): Boolean =
    !completed && !legacyIntroduced && (started || freshInstallation)
