package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.error.ImportProblem
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Target
import com.zdmgold.autoclickernega.core.result.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportTextTest {
    private fun problem(outcome: Outcome<ByteArray>) =
        ((outcome as Outcome.Failure).error as AppError.MalformedImport).reason

    @Test
    fun blankTextIsRefused() {
        assertEquals(ImportProblem.BadJson, problem(ImportText.toBytes("")))
        assertEquals(ImportProblem.BadJson, problem(ImportText.toBytes("  \n\t ")))
    }

    @Test
    fun surroundingSpaceIsTrimmed() {
        val bytes = (ImportText.toBytes("  {}\n") as Outcome.Success).value
        assertEquals("{}", String(bytes, Charsets.UTF_8))
    }

    @Test
    fun textOverTheJsonLimitIsRefused() {
        val big = "x".repeat(Limits.MAX_SCRIPT_JSON_BYTES + 1)
        assertEquals(ImportProblem.TooLarge, problem(ImportText.toBytes(big)))
    }

    @Test
    fun anExportedScriptCanBePastedBackIn() {
        val script = TestScripts.simple(Action.Tap(Target.At(Point(10, 20))))
        val text = ScriptCodec.encode(script)
        val bytes = (ImportText.toBytes(text) as Outcome.Success).value
        val imported = ScriptImporter.import(bytes)
        assertTrue(imported is Outcome.Success)
    }

    @Test
    fun garbageTextPassesThisStepButTheImporterRefusesIt() {
        val bytes = (ImportText.toBytes("not json at all") as Outcome.Success).value
        assertTrue(ScriptImporter.import(bytes) is Outcome.Failure)
    }
}
