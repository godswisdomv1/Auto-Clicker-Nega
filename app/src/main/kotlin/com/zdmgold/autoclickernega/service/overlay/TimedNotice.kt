package com.zdmgold.autoclickernega.service.overlay

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A short message for the panel's status line. It is drawn by the app itself, so it does not depend on the phone
 * letting the app post toasts. A newer message replaces the old one and starts its own time.
 */
class TimedNotice(
    private val scope: CoroutineScope,
    private val onChange: () -> Unit,
) {
    var text: String? = null
        private set
    private var clearing: Job? = null

    fun show(message: String) {
        clearing?.cancel()
        text = message
        onChange()
        clearing =
            scope.launch {
                delay(SHOWN_MS)
                text = null
                onChange()
            }
    }

    companion object {
        const val SHOWN_MS = 4000L
    }
}
