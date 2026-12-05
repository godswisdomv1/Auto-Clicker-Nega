package com.zdmgold.autoclickernega.ui.wizard

import com.zdmgold.autoclickernega.core.error.AppError

/** The three scenarios the wizard builds. */
enum class WizardKind { Image, Text, Every }

/** A scenario that was built and stored. */
data class SavedScenario(
    val id: String,
    val name: String,
)

/** What the wizard shows. [countdown] counts down to the moment the screen is dimmed for the crop. */
data class WizardUiState(
    val kind: WizardKind? = null,
    val countdown: Int? = null,
    val text: String = "",
    val intervalText: String = WizardRules.DEFAULT_EVERY_MS.toString(),
    val saved: SavedScenario? = null,
    val error: AppError? = null,
    val finished: Boolean = false,
) {
    val busy: Boolean get() = countdown != null
    val canSaveText: Boolean get() = WizardRules.textFrom(text) != null
    val canCapture: Boolean
        get() = !busy && (kind != WizardKind.Every || WizardRules.intervalFrom(intervalText) != null)
}
