package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.TemplateRef
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.testing.FakeScriptStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptDuplicatorTest {
    private val png = byteArrayOf(1, 2, 3)

    private val source =
        QuickScenarioFactory.tapWhenImage(
            "s1",
            "Target",
            TestScripts.screen,
            TemplateRef("t1", "t1.png", 40, 30, TestScripts.screen.density),
            null,
        )

    private suspend fun library(templates: MemoryTemplates): FakeScriptStore {
        templates.save(source.id, "t1", png)
        return FakeScriptStore(listOf(source))
    }

    @Test
    fun theCopyHasItsOwnPicture() =
        runBlocking {
            val templates = MemoryTemplates()
            val scripts = library(templates)
            val result = ScriptDuplicator.duplicate(source.id, "Target copy", scripts, templates)
            val copy = (result as Outcome.Success).value
            assertTrue(copy.id != source.id)
            assertEquals("Target copy", copy.name)
            assertArrayEquals(png, templates.files[copy.id to "t1"])
            assertArrayEquals(png, templates.files[source.id to "t1"])
        }

    @Test
    fun aMissingPictureMakesNoCopy() =
        runBlocking {
            val templates = MemoryTemplates()
            val scripts = library(templates)
            templates.files.clear()
            val result = ScriptDuplicator.duplicate(source.id, "Target copy", scripts, templates)
            assertTrue(result is Outcome.Failure)
            assertEquals(1, scripts.saved.size)
        }
}
