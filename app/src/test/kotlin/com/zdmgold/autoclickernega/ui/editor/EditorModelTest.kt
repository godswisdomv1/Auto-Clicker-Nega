package com.zdmgold.autoclickernega.ui.editor

import com.zdmgold.autoclickernega.core.model.AppSettings
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorModelTest {
    private val screen = ScreenSpec(1080, 2400, 420)
    private val defaults = AppSettings()

    @Test
    fun aSmartScriptWithoutEventsCannotBeSaved() {
        val script = SmartEditing.newScript("Smart", screen, defaults)
        val state = EditorUiState(script = script, baseline = script, isNew = true)
        assertEquals(0, state.stepCount)
        assertFalse(state.canSave)
    }

    @Test
    fun aNewSmartScriptWithAnEventCanBeSaved() {
        val empty = SmartEditing.newScript("Smart", screen, defaults)
        val script = SmartEditing.addEvent(empty, "Event 1")
        val state = EditorUiState(script = script, baseline = empty, isNew = true)
        assertEquals(1, state.stepCount)
        assertTrue(state.canSave)
    }

    @Test
    fun aSavedSmartScriptNeedsAChangeBeforeSavingAgain() {
        val script = SmartEditing.addEvent(SmartEditing.newScript("Smart", screen, defaults), "Event 1")
        val unchanged = EditorUiState(script = script, baseline = script, isNew = false)
        assertFalse(unchanged.canSave)
        val changed = unchanged.copy(script = SmartEditing.addEvent(script, "Event 2"))
        assertTrue(changed.canSave)
    }

    @Test
    fun aSimpleScriptStillCountsItsSteps() {
        val script = SimpleEditing.newScript("Simple", screen, defaults)
        val state = EditorUiState(script = script, baseline = script, isNew = true)
        assertEquals(SimpleEditing.steps(script).size, state.stepCount)
    }
}
