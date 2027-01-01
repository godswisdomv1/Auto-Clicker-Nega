package com.zdmgold.autoclickernega.core.run

import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Target
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One gesture as a target app received it: where the finger went down and up, and when it went down. */
data class Received(
    val from: Point,
    val to: Point,
    val startMs: Long,
)

/** The result of gate T6: replayed gestures held against the recording they came from. */
data class FidelityReport(
    val recorded: Int,
    val passedThrough: Int,
    val replayed: Int,
    val worstPositionPx: Int?,
    val worstTimingMs: Long?,
) {
    val enough: Boolean get() = recorded >= RecordFidelity.GESTURES
    val allArrived: Boolean get() = passedThrough == recorded && replayed == recorded
    val passed: Boolean
        get() =
            enough && allArrived &&
                (worstPositionPx ?: Int.MAX_VALUE) <= RecordFidelity.MAX_POSITION_PX &&
                (worstTimingMs ?: Long.MAX_VALUE) <= RecordFidelity.MAX_TIMING_MS

    fun text(): String =
        buildString {
            appendLine(if (passed) "T6: PASS" else "T6: FAIL")
            appendLine("gestures recorded: $recorded (T6 needs ${RecordFidelity.GESTURES})")
            appendLine("reached the app while recording: $passedThrough")
            appendLine("reached the app on replay: $replayed")
            appendLine("worst position error: ${worstPositionPx ?: "-"} px (limit ${RecordFidelity.MAX_POSITION_PX})")
            append("worst timing error: ${worstTimingMs ?: "-"} ms (limit ${RecordFidelity.MAX_TIMING_MS})")
        }
}

object RecordFidelity {
    const val GESTURES = 20
    const val MAX_POSITION_PX = 12
    const val MAX_TIMING_MS = 50L

    /**
     * What the recorded [steps] ask for, with each gesture timed from the first: a step's interval is the time from
     * its start to the next one's.
     */
    fun expected(steps: List<Action>): List<Received> {
        var at = 0L
        return steps.mapNotNull { step ->
            when {
                step is Action.Tap && step.at is Target.At -> {
                    val point = (step.at as Target.At).p
                    Received(point, point, at).also { at += step.intervalMs }
                }

                step is Action.Swipe -> {
                    Received(step.from, step.to, at).also { at += step.intervalMs }
                }

                else -> {
                    null
                }
            }
        }
    }

    /** Compares gesture by gesture, in order. Timing is each gesture's offset from the first one. */
    fun compare(
        steps: List<Action>,
        passedThrough: Int,
        replay: List<Received>,
    ): FidelityReport {
        val wanted = expected(steps)
        val first = replay.firstOrNull()?.startMs ?: 0L
        val pairs = wanted.zip(replay)
        val position =
            pairs.maxOfOrNull { (want, got) ->
                maxOf(distance(want.from, got.from), distance(want.to, got.to))
            }
        val timing = pairs.maxOfOrNull { (want, got) -> abs(got.startMs - first - want.startMs) }
        return FidelityReport(wanted.size, passedThrough, replay.size, position, timing)
    }

    private fun distance(
        a: Point,
        b: Point,
    ): Int = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).roundToInt()
}
