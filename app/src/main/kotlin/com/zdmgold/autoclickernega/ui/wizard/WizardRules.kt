package com.zdmgold.autoclickernega.ui.wizard

import com.zdmgold.autoclickernega.core.model.Limits

/** The small rules of the Quick Scenario wizard's inputs. */
object WizardRules {
    const val DEFAULT_EVERY_MS = 1_000L
    const val MAX_EVERY_MS = 3_600_000L
    private const val MAX_DIGITS = 8

    /** Digits only, and not so many that the number overflows. */
    fun cleanDigits(text: String): String = text.filter { it.isDigit() }.take(MAX_DIGITS)

    /** The interval typed in milliseconds, kept between the fastest allowed and one hour, or null when empty. */
    fun intervalFrom(text: String): Long? =
        cleanDigits(text)
            .toLongOrNull()
            ?.let { Limits.clampInterval(it).coerceAtMost(MAX_EVERY_MS) }

    /** The text to look for: trimmed, and null when nothing is left. */
    fun textFrom(text: String): String? = text.trim().ifEmpty { null }
}
