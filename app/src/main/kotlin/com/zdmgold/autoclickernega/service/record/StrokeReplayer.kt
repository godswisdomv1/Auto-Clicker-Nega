package com.zdmgold.autoclickernega.service.record

import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.port.GesturePort
import com.zdmgold.autoclickernega.core.script.RecordToSteps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What happens to a stroke the record layer has just seen. The stroke is added to the recording, then played back
 * through the gesture port so the app underneath still gets it. While the replay runs the layer is switched to let
 * touches pass, and strokes that arrive in that time (the replay itself) are never recorded again.
 */
class StrokeReplayer(
    private val recorder: GestureRecorder,
    private val gestures: GesturePort,
    private val scope: CoroutineScope,
    private val setTouchable: (Boolean) -> Unit,
    private val onChanged: () -> Unit,
    private val settleMs: Long = PASS_THROUGH_SETTLE_MS,
) {
    @Volatile
    private var replaying = false
    private var replay: Job? = null

    val isReplaying: Boolean get() = replaying

    fun onStroke(samples: List<TouchSample>) {
        // A gesture the layer played back itself must never be recorded again.
        if (replaying) return
        val gesture = recorder.add(samples) ?: return
        onChanged()
        val action = RecordToSteps.toSteps(listOf(gesture)).firstOrNull() as? Action.Gesture ?: return
        replaying = true
        replay =
            scope.launch {
                try {
                    setTouchable(false)
                    delay(settleMs)
                    gestures.dispatch(action)
                    // Still letting touches pass while the replay settles: a touch caught now would be thrown
                    // away, reaching neither the recording nor the app.
                    delay(settleMs)
                    setTouchable(true)
                } finally {
                    replaying = false
                }
            }
    }

    /** Stops a replay that is under way, and lets the next stroke be recorded. */
    fun cancel() {
        replay?.cancel()
        replay = null
    }

    companion object {
        const val PASS_THROUGH_SETTLE_MS = 150L
    }
}
