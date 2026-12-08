package com.zdmgold.autoclickernega.lab

import android.util.Log
import com.zdmgold.autoclickernega.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Debug builds only: writes every engine event to the log, so the harness can see why a run ended. */
object DebugEvents {
    private var job: Job? = null

    @Synchronized
    fun ensure(graph: AppGraph) {
        if (job?.isActive == true) return
        job =
            CoroutineScope(Dispatchers.Default).launch {
                graph.engine.events.collect { Log.i(DetectionLab.TAG, "event: $it") }
            }
    }
}
