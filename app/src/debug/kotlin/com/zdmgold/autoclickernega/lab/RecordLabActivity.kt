package com.zdmgold.autoclickernega.lab

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.zdmgold.autoclickernega.NegaApp
import com.zdmgold.autoclickernega.core.model.EngineState
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.ScriptBody
import com.zdmgold.autoclickernega.core.port.RunRequest
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.core.run.Received
import com.zdmgold.autoclickernega.core.run.RecordFidelity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gate T6, debug builds only. The page is its own target app: it notes every gesture it receives while you record,
 * then again while the recording is replayed, and compares the replay with what was recorded.
 */
class RecordLabActivity : Activity() {
    private val scope = MainScope()
    private val graph by lazy { (application as NegaApp).graph }
    private val passedThrough = mutableListOf<Received>()
    private val replayed = mutableListOf<Received>()
    private var sink = passedThrough
    private lateinit var status: TextView
    private lateinit var record: Button
    private lateinit var replay: Button
    private var report = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { text = "1. Start recording. 2. Make 20 taps and swipes in the pad." }
        record = button("Start recording", ::startRecording)
        replay = button("Replay and compare", ::replayAndCompare)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.setBackgroundColor(Color.WHITE)
        status.setTextColor(Color.BLACK)
        column.addView(record)
        column.addView(replay)
        column.addView(button("Share report", ::share))
        column.addView(status)
        column.addView(pad(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        // Keep every button clear of the status bar, the camera cut-out and the navigation buttons.
        column.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(column)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun button(
        label: String,
        action: () -> Unit,
    ) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun pad(): View {
        var from = Point(0, 0)
        var at = 0L
        return View(this).apply {
            setBackgroundColor(Color.LTGRAY)
            setOnTouchListener { _, event ->
                val here = Point(event.rawX.toInt(), event.rawY.toInt())
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    from = here
                    at = event.eventTime
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) sink += Received(from, here, at)
                true
            }
        }
    }

    private fun startRecording() {
        graph.drafts.clear()
        passedThrough.clear()
        sink = passedThrough
        val started = graph.overlay.startRecording()
        if (started is Outcome.Failure) {
            say("Could not start. Is the accessibility service on?")
            return
        }
        record.isEnabled = false
        replay.isEnabled = false
        say("Recording. Wait for the red border before each gesture. Then press stop on the panel.")
        scope.launch {
            // The panel's stop button adds the recorded steps to the draft, which is how this page hears of it.
            val draft = graph.drafts.draft.first { (it?.body as? ScriptBody.Simple)?.steps?.isNotEmpty() == true }
            record.isEnabled = true
            replay.isEnabled = true
            val steps = (draft?.body as ScriptBody.Simple).steps.size
            say("Recorded $steps gestures. Now press Replay and compare, and do not touch the screen.")
        }
    }

    private fun replayAndCompare() {
        val draft = graph.drafts.draft.value
        val steps = (draft?.body as? ScriptBody.Simple)?.steps.orEmpty()
        if (draft == null || steps.isEmpty()) {
            say("Record first.")
            return
        }
        replayed.clear()
        sink = replayed
        val once = draft.copy(run = draft.run.copy(loops = 1, startDelayMs = 0, countdownSec = 0, globalTimerMs = 0))
        scope.launch {
            delay(SETTLE_MS)
            if (graph.engine.start(RunRequest(once, once.screen)) is Outcome.Failure) {
                say("The replay could not start.")
                return@launch
            }
            say("Replaying…")
            delay(SETTLE_MS)
            val length = RecordFidelity.expected(steps).last().startMs
            withTimeoutOrNull(length + END_WAIT_MS) { graph.engine.state.first { it is EngineState.Idle } }
            delay(SETTLE_MS)
            report = RecordFidelity.compare(steps, passedThrough.size, replayed.toList()).text()
            say(report)
            Log.i(DetectionLab.TAG, "recordlab: ${report.replace('\n', ';')}")
        }
    }

    private fun share() {
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, report.ifEmpty { "No T6 result yet." })
            }
        startActivity(Intent.createChooser(send, "Share report"))
    }

    private fun say(message: String) {
        status.text = message
    }

    private companion object {
        const val SETTLE_MS = 600L
        const val END_WAIT_MS = 15_000L
    }
}
