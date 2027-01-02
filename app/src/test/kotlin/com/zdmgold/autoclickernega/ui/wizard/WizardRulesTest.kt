package com.zdmgold.autoclickernega.ui.wizard

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WizardRulesTest {
    @Test
    fun anIntervalIsReadFromDigits() {
        assertEquals(750L, WizardRules.intervalFrom("750"))
        assertEquals(1_000L, WizardRules.intervalFrom(" 1 000 "))
    }

    @Test
    fun anEmptyIntervalIsNull() {
        assertNull(WizardRules.intervalFrom(""))
        assertNull(WizardRules.intervalFrom("abc"))
    }

    @Test
    fun anIntervalBelowTheFloorIsRaisedToIt() {
        assertEquals(Limits.MIN_INTERVAL_MS, WizardRules.intervalFrom("1"))
    }

    @Test
    fun anIntervalAboveAnHourIsLowered() {
        assertEquals(WizardRules.MAX_EVERY_MS, WizardRules.intervalFrom("99999999"))
    }

    @Test
    fun tooManyDigitsAreDropped() {
        assertEquals(8, WizardRules.cleanDigits("1234567890123").length)
    }

    @Test
    fun textIsTrimmedAndBlankIsNull() {
        assertEquals("Collect", WizardRules.textFrom("  Collect \n"))
        assertNull(WizardRules.textFrom("   "))
    }

    @Test
    fun theEveryScenarioCannotStartWithoutAnInterval() {
        val base = WizardUiState(kind = WizardKind.Every)
        assertTrue(base.canCapture)
        assertFalse(base.copy(intervalText = "").canCapture)
    }

    @Test
    fun capturingIsBlockedWhileACountdownRuns() {
        val state = WizardUiState(kind = WizardKind.Image, capturing = true)
        assertTrue(state.busy)
        assertFalse(state.canCapture)
    }

    @Test
    fun theTextScenarioNeedsText() {
        assertFalse(WizardUiState(kind = WizardKind.Text, text = "  ").canSaveText)
        assertTrue(WizardUiState(kind = WizardKind.Text, text = "Go").canSaveText)
    }

    @Test
    fun aFreshStateHasNoError() {
        assertNull(WizardUiState().error)
        assertFalse(WizardUiState(error = AppError.ServiceNotEnabled).busy)
    }
}
