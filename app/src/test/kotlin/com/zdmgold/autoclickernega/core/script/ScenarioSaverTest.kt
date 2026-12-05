package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.result.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioSaverTest {
    private val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3)
    private val screen = TestScripts.screen

    @Test
    fun aScriptWithoutAPictureIsStored() =
        runBlocking {
            val scripts = MemoryScripts()
            val script = QuickScenarioFactory.tapEvery("", "Every", screen, Point(5, 6), 500)
            val stored = (ScenarioSaver.save(script, null, scripts, MemoryTemplates()) as Outcome.Success).value
            assertEquals(1, scripts.saved.size)
            assertEquals("Every", scripts.saved[stored.id]?.name)
        }

    @Test
    fun aScriptWithAPictureStoresBoth() =
        runBlocking {
            val scripts = MemoryScripts()
            val templates = MemoryTemplates()
            val script = QuickScenarioFactory.tapWhenImage("", "Image", screen, TestScripts.template, null)
            val stored =
                (
                    ScenarioSaver.save(
                        script,
                        TestScripts.template.id to png,
                        scripts,
                        templates,
                    ) as Outcome.Success
                ).value
            assertEquals(1, scripts.saved.size)
            assertTrue(templates.files.containsKey(stored.id to TestScripts.template.id))
        }

    @Test
    fun aPictureThatCannotBeStoredTakesTheScriptBackOut() =
        runBlocking {
            val scripts = MemoryScripts()
            val templates = MemoryTemplates(failOn = TestScripts.template.id)
            val script = QuickScenarioFactory.tapWhenImage("", "Image", screen, TestScripts.template, null)
            val result = ScenarioSaver.save(script, TestScripts.template.id to png, scripts, templates)
            assertTrue(result is Outcome.Failure)
            assertTrue(scripts.saved.isEmpty())
            assertTrue(templates.deletedAllFor != null)
        }
}
