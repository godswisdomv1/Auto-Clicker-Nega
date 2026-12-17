package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartSheetSaverTest {
    private val scope = SaverScope { true }

    private val sheets: List<SmartSheet> =
        listOf(
            SmartSheet.None,
            SmartSheet.Event("e1"),
            SmartSheet.Cond("e1", 2),
            SmartSheet.Act("e2", 0),
            SmartSheet.PickCond("e1"),
            SmartSheet.PickAct("e3"),
            SmartSheet.Language(SmartSheet.Cond("e1", 1)),
            SmartSheet.Counters,
            SmartSheet.Images,
        )

    @Test
    fun everySheetComesBackAsItWasSaved() {
        for (sheet in sheets) {
            val saved = with(SmartSheetSaver) { scope.save(sheet) }
            assertEquals(sheet, saved?.let { SmartSheetSaver.restore(it) })
        }
    }

    @Test
    fun savedValuesAreOnlyTextAndNumbersTheSystemCanStore() {
        for (sheet in sheets) {
            val saved = with(SmartSheetSaver) { scope.save(sheet) }.orEmpty()
            assertEquals(true, saved.all { it is String || it is Int })
        }
    }

    @Test
    fun anUnknownSavedValueOpensNothing() {
        assertEquals(SmartSheet.None, SmartSheetSaver.restore(listOf("something else")))
        assertEquals(SmartSheet.None, SmartSheetSaver.restore(emptyList()))
    }
}
