package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Target
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class ImagesOnly(
    private val images: Map<Pair<String, String>, ByteArray>,
    private val failing: Boolean = false,
) : TemplateStore {
    override suspend fun save(
        scriptId: String,
        templateId: String,
        png: ByteArray,
    ): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun load(
        scriptId: String,
        templateId: String,
    ): Outcome<ByteArray?> =
        if (failing) {
            Outcome.Failure(
                AppError.Storage("unreadable"),
            )
        } else {
            Outcome.Success(images[scriptId to templateId])
        }

    override suspend fun delete(
        scriptId: String,
        templateId: String,
    ): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun deleteAll(scriptId: String): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun list(scriptId: String): Outcome<List<String>> = Outcome.Success(emptyList())
}

class ScriptExporterTest {
    private val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4, 5)

    @Test
    fun aScriptWithoutImagesExportsAsPlainJson() =
        runBlocking {
            val script = TestScripts.simple(Action.Tap(Target.At(Point(5, 6))))
            val exported = (ScriptExporter.build(script, ImagesOnly(emptyMap()), "1.0") as Outcome.Success).value
            assertEquals(ExportKind.Json, exported.kind)
            assertEquals("json", exported.extension)
            assertTrue(String(exported.bytes, Charsets.UTF_8).contains("\"schema\""))
        }

    @Test
    fun aScriptWithImagesExportsAsABundleThatImportsBack() =
        runBlocking {
            val script = TestScripts.everything()
            val store = ImagesOnly(script.templates.keys.associate { (script.id to it) to png })
            val exported = (ScriptExporter.build(script, store, "1.0") as Outcome.Success).value
            assertEquals(ExportKind.Bundle, exported.kind)
            assertEquals("nega", exported.extension)
            val back = (ScriptImporter.import(exported.bytes) as Outcome.Success).value
            assertEquals(script.templates.keys, back.templates.keys)
        }

    @Test
    fun aMissingImageIsAFailureNotAHole() =
        runBlocking {
            val result = ScriptExporter.build(TestScripts.everything(), ImagesOnly(emptyMap()), "1.0")
            assertTrue(result is Outcome.Failure)
        }

    @Test
    fun anUnreadableImageIsAFailure() =
        runBlocking {
            val result = ScriptExporter.build(TestScripts.everything(), ImagesOnly(emptyMap(), failing = true), "1.0")
            assertTrue(result is Outcome.Failure)
        }
}
