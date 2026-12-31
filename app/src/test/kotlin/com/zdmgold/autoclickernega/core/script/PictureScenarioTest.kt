package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.ScriptBody
import com.zdmgold.autoclickernega.core.result.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureScenarioTest {
    private val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3)
    private val screen = TestScripts.screen
    private val box = Rect(10, 20, 110, 80)

    @Test
    fun theScriptPointsAtTheStoredPictureWithItsSize() =
        runBlocking {
            val scripts = MemoryScripts()
            val templates = MemoryTemplates()
            val result = PictureScenario.save("Target", screen, box, png, scripts, templates)
            val stored = (result as Outcome.Success).value
            val ref = stored.templates.values.single()
            assertEquals("Target", stored.name)
            assertEquals(100, ref.w)
            assertEquals(60, ref.h)
            assertEquals(screen.density, ref.refDensity)
            val condition =
                (stored.body as ScriptBody.Smart)
                    .events
                    .single()
                    .whenExpr.items
                    .single()
            assertEquals(ref.id, (condition as Condition.Image).template)
            assertArrayEquals(png, templates.files[stored.id to ref.id])
        }

    @Test
    fun aPictureThatCannotBeStoredLeavesNoScript() =
        runBlocking {
            val scripts = MemoryScripts()
            val result = PictureScenario.save("Target", screen, box, png, scripts, MemoryTemplates(failOn = "t1"))
            assertTrue(result is Outcome.Failure)
            assertTrue(scripts.saved.isEmpty())
        }
}
