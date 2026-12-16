package com.zdmgold.autoclickernega.lab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import com.zdmgold.autoclickernega.AppGraph
import com.zdmgold.autoclickernega.NegaApp
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.port.RunRequest
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.core.script.LibraryImporter
import com.zdmgold.autoclickernega.core.script.ScriptCodec
import com.zdmgold.autoclickernega.platform.display.DisplayInfo
import com.zdmgold.autoclickernega.service.ScriptSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * Lets adb drive the lab and the engine without a screen, for the emulator harness. It exists in debug builds only.
 * Results go to logcat under the tag NegaLab. Commands are broadcasts, for example:
 * `adb shell am broadcast -n <package>/com.zdmgold.autoclickernega.lab.DebugControlReceiver -a nega.LAB_FRAME`
 */
class DebugControlReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val graph = (context.applicationContext as NegaApp).graph
        DebugEvents.ensure(graph)
        if (!labCommand(graph, intent)) engineCommand(context, graph, intent)
    }

    /** The Detection lab's commands. Returns false when the action is not one of them. */
    private fun labCommand(
        graph: AppGraph,
        intent: Intent,
    ): Boolean {
        val lab = LabHolder.get(graph, "debug")
        when (intent.action) {
            LAB_REFERENCE_BOX -> {
                lab.captureReferenceBox(
                    Rect(
                        intent.getIntExtra("l", 0),
                        intent.getIntExtra("t", 0),
                        intent.getIntExtra("r", 0),
                        intent.getIntExtra("b", 0),
                    ),
                )
            }

            LAB_LEAK -> {
                lab.runLeakProbe()
            }

            LAB_QUICK -> {
                lab.runQuickTest(wait = 0)
            }

            LAB_CROP -> {
                lab.captureReference(wait = 0)
            }

            LAB_FRAME -> {
                lab.captureFrame(wait = 0)
            }

            LAB_MATCH -> {
                lab.runMatch()
            }

            LAB_REPEAT -> {
                lab.runRepeat(wait = 0)
            }

            LAB_RATE -> {
                lab.runRateProbe(wait = 0)
            }

            else -> {
                return false
            }
        }
        return true
    }

    /** The commands for the panel, recording, runs and reading scripts back. */
    private fun engineCommand(
        context: Context,
        graph: AppGraph,
        intent: Intent,
    ) {
        when (intent.action) {
            PANEL -> {
                say("panel: ${graph.overlay.showPanel()}")
            }

            PAUSE -> {
                say("pause: ${graph.engine.pause()}")
            }

            RESUME -> {
                say("resume: ${graph.engine.resume()}")
            }

            STATE -> {
                say("state: ${graph.engine.state.value}")
            }

            PANEL_HIDE -> {
                say("panel hide: ${graph.overlay.hidePanel()}")
            }

            DUMP -> {
                dump(context, graph)
            }

            IMPORT -> {
                importScript(graph, intent.getStringExtra("b64").orEmpty())
            }

            RECORD_START -> {
                say("record start: ${graph.overlay.startRecording()}")
            }

            RECORD_STOP -> {
                say("record stop: ${graph.overlay.stopRecording()}")
                ScriptSession.draft.value?.let { say("record draft: ${ScriptCodec.encode(it)}") }
            }

            STOP -> {
                say("stop: ${graph.engine.stop()}")
            }

            RUN -> {
                run(context, graph, intent.getStringExtra("json").orEmpty())
            }

            RUN_SAVED -> {
                runSaved(context, graph, intent.getStringExtra("name").orEmpty())
            }

            else -> {
                say("unknown action ${intent.action}")
            }
        }
    }

    /** Writes every stored script, as JSON, to a file the harness reads with run-as. */
    private fun dump(
        context: Context,
        graph: AppGraph,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val ids =
                    graph.scripts.scripts
                        .first()
                        .map { it.id }
                val encoded =
                    ids.mapNotNull { id ->
                        (graph.scripts.get(id) as? Outcome.Success)?.value?.let { ScriptCodec.encode(it) }
                    }
                File(context.filesDir, "dump.json").writeText(encoded.joinToString(",", "[", "]"))
                say("dump: ${encoded.size} scripts")
            } finally {
                pending.finish()
            }
        }
    }

    /** Imports a script given as base64 JSON, through the same importer the app uses. */
    private fun importScript(
        graph: AppGraph,
        encoded: String,
    ) {
        CoroutineScope(Dispatchers.Default).launch {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            when (val imported = LibraryImporter.importInto(bytes, graph.scripts, graph.templates)) {
                is Outcome.Failure -> say("import: failed ${imported.error}")
                is Outcome.Success -> say("import: ok ${imported.value.name}")
            }
        }
    }

    private fun run(
        context: Context,
        graph: AppGraph,
        json: String,
    ) {
        CoroutineScope(Dispatchers.Default).launch {
            when (val script = ScriptCodec.decode(json)) {
                is Outcome.Failure -> {
                    say("run: bad script ${script.error}")
                }

                is Outcome.Success -> {
                    say("run: ${graph.engine.start(RunRequest(script.value, DisplayInfo.screenSpec(context)))}")
                }
            }
        }
    }

    /** Starts a script from the library by name, so the engine loads its stored template pictures. */
    private fun runSaved(
        context: Context,
        graph: AppGraph,
        name: String,
    ) {
        CoroutineScope(Dispatchers.Default).launch {
            val summaries = graph.scripts.scripts.first()
            val summary = summaries.firstOrNull { it.name == name }
            val script = summary?.let { (graph.scripts.get(it.id) as? Outcome.Success)?.value }
            if (script == null) {
                say("run: no saved script named $name")
            } else {
                say("run: ${graph.engine.start(RunRequest(script, DisplayInfo.screenSpec(context)))}")
            }
        }
    }

    private fun say(text: String) {
        Log.i(DetectionLab.TAG, text)
    }

    private companion object {
        const val LAB_REFERENCE_BOX = "nega.LAB_REFERENCE_BOX"
        const val LAB_LEAK = "nega.LAB_LEAK"
        const val LAB_QUICK = "nega.LAB_QUICK"
        const val LAB_CROP = "nega.LAB_CROP"
        const val LAB_FRAME = "nega.LAB_FRAME"
        const val LAB_MATCH = "nega.LAB_MATCH"
        const val LAB_REPEAT = "nega.LAB_REPEAT"
        const val LAB_RATE = "nega.LAB_RATE"
        const val PANEL = "nega.PANEL"
        const val STOP = "nega.STOP"
        const val DUMP = "nega.DUMP"
        const val STATE = "nega.STATE"
        const val PAUSE = "nega.PAUSE"
        const val RESUME = "nega.RESUME"
        const val PANEL_HIDE = "nega.PANEL_HIDE"
        const val IMPORT = "nega.IMPORT"
        const val RECORD_START = "nega.RECORD_START"
        const val RECORD_STOP = "nega.RECORD_STOP"
        const val RUN = "nega.RUN"
        const val RUN_SAVED = "nega.RUN_SAVED"
    }
}
