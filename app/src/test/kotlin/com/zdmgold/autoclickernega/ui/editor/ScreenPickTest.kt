package com.zdmgold.autoclickernega.ui.editor

import com.zdmgold.autoclickernega.core.model.Comparison
import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenPickTest {
    private val device = ScreenSpec(1080, 2400, 420)
    private val half = ScreenSpec(540, 1200, 210)
    private val box = Rect(100, 200, 300, 600)

    @Test
    fun aColourTakesTheMiddleOfTheBoxAndItsColour() {
        val before = colour()
        val after = applyPick(before, box, 0x12AB34, device, device) as Condition.Color
        assertEquals(Point(200, 400), after.point)
        assertEquals(0x12AB34, after.rgb)
        assertNull(after.region)
    }

    @Test
    fun aColourThatCannotBeReadKeepsTheOldOne() {
        val after = applyPick(colour(), box, null, device, device) as Condition.Color
        assertEquals(colour().rgb, after.rgb)
    }

    @Test
    fun theBoxIsConvertedToTheScriptsScreen() {
        val number = Condition.Number(Rect(0, 0, 10, 10), Comparison.entries.first(), 1.0, "en", false)
        val after = applyPick(number, box, null, device, half) as Condition.Number
        assertEquals(Rect(50, 100, 150, 300), after.region)
    }

    @Test
    fun aCounterIsLeftAlone() {
        val counter = Condition.Counter("c1", Comparison.entries.first(), 1, false)
        assertEquals(counter, applyPick(counter, box, null, device, device))
    }

    private fun colour() = Condition.Color(Point(1, 1), 0x000000, 10, null, false)
}
