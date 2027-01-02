package com.zdmgold.autoclickernega.ui.wizard

import com.zdmgold.autoclickernega.core.error.AppError

/** The three scenarios the wizard builds. */
enum class WizardKind { Image, Text, Every }

/** A scenario that was built and stored. */
data class SavedScenario(
    val id: String,
    val name: String,
)

/** What the wizard shows. [capturing] is on while the user is getting to the screen and drawing the box. */
data class WizardUiState(
    val kind: WizardKind? = null,
    val capturing: Boolean = false,
    val running: Boolean = false,
    val text: String = "",
    val intervalText: String = WizardRules.DEFAULT_EVERY_MS.toString(),
    val saved: SavedScenario? = null,
    val error: AppError? = null,
    val finished: Boolean = false,
) {
    val busy: Boolean get() = capturing
    val canSaveText: Boolean get() = WizardRules.textFrom(text) != null
    val canCapture: Boolean
        get() = !busy && (kind != WizardKind.Every || WizardRules.intervalFrom(intervalText) != null)
}
