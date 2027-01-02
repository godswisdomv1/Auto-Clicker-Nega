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
    /** Numbers, from 1, of the recorded gestures with no partner in the replay. */
    val missing: List<Int> = emptyList(),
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
            if (missing.isNotEmpty()) append("\nnot seen on replay: gesture ${missing.joinToString()}")
        }
}

object RecordFidelity {
    const val GESTURES = 20
    const val MAX_POSITION_PX = 12
    const val MAX_TIMING_MS = 50L
    private const val START_TRIES = 3
    private const val MS_PER_COST = 10L
    private const val UNPAIRED = 1_000L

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

    /**
     * Pairs each recorded gesture with the replayed one it became, keeping their order, so that one gesture that
     * never arrived does not shift every pair after it. Timing is each gesture's offset from the first pair.
     */
    fun compare(
        steps: List<Action>,
        passedThrough: Int,
        replay: List<Received>,
    ): FidelityReport {
        val wanted = expected(steps)
        val pairs = align(wanted, replay)
        val missing = wanted.indices.filter { index -> pairs.none { it.first == index } }.map { it + 1 }
        val position =
            pairs.maxOfOrNull { (w, g) ->
                maxOf(distance(wanted[w].from, replay[g].from), distance(wanted[w].to, replay[g].to))
            }
        val first = pairs.firstOrNull()
        val timing =
            first?.let { (w0, g0) ->
                pairs.maxOf { (w, g) ->
                    abs((replay[g].startMs - replay[g0].startMs) - (wanted[w].startMs - wanted[w0].startMs))
                }
            }
        return FidelityReport(wanted.size, passedThrough, replay.size, position, timing, missing)
    }

    /** The cheapest order-keeping pairing, trying each of the first few gestures as the shared starting point. */
    private fun align(
        wanted: List<Received>,
        got: List<Received>,
    ): List<Pair<Int, Int>> {
        val offsets =
            wanted.take(START_TRIES).flatMap { w -> got.take(START_TRIES).map { it.startMs - w.startMs } }
        return offsets
            .map { pairAt(wanted, got, it) }
            .minByOrNull { it.first }
            ?.second
            .orEmpty()
    }

    private fun pairAt(
        wanted: List<Received>,
        got: List<Received>,
        offset: Long,
    ): Pair<Long, List<Pair<Int, Int>>> {
        fun cost(
            w: Int,
            g: Int,
        ): Long =
            distance(wanted[w].from, got[g].from) + distance(wanted[w].to, got[g].to) +
                abs(got[g].startMs - offset - wanted[w].startMs) / MS_PER_COST

        val table = Array(wanted.size + 1) { LongArray(got.size + 1) }
        for (w in 1..wanted.size) table[w][0] = w * UNPAIRED
        for (g in 1..got.size) table[0][g] = g * UNPAIRED
        for (w in 1..wanted.size) {
            for (g in 1..got.size) {
                val together = table[w - 1][g - 1] + cost(w - 1, g - 1)
                table[w][g] = minOf(together, table[w - 1][g] + UNPAIRED, table[w][g - 1] + UNPAIRED)
            }
        }
        val pairs = mutableListOf<Pair<Int, Int>>()
        var w = wanted.size
        var g = got.size
        while (w > 0 && g > 0) {
            if (table[w][g] == table[w - 1][g - 1] + cost(w - 1, g - 1)) {
                pairs += --w to --g
            } else if (table[w][g] == table[w - 1][g] + UNPAIRED) {
                w--
            } else {
                g--
            }
        }
        return table[wanted.size][got.size] to pairs.asReversed()
    }

    private fun distance(
        a: Point,
        b: Point,
    ): Int = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).roundToInt()
}
