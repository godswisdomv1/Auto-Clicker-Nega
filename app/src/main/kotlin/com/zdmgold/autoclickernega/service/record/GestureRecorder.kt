package com.zdmgold.autoclickernega.service.record

import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.script.RecordedGesture
import com.zdmgold.autoclickernega.core.script.RecordedKind

/** One reading of the finger: where it was, and when (the system clock in milliseconds). */
data class TouchSample(
    val x: Int,
    val y: Int,
    val timeMs: Long,
)

/**
 * Turns one finger's touch stream into a tap, a long press or a swipe. A finger that never strays further than
 * [slopPx] from where it landed is a tap, or a long press once held for [LONG_PRESS_MS]. Anything else is a swipe.
 * This is pure logic with no Android in it, so it is fully tested on the JVM.
 */
object GestureClassifier {
    const val LONG_PRESS_MS = 500L

    fun classify(
        samples: List<TouchSample>,
        slopPx: Int,
        startMs: Long,
    ): RecordedGesture? {
        val first = samples.firstOrNull() ?: return null
        val last = samples.last()
        val farthest = samples.maxBy { distanceSquared(first, it) }
        val duration = (last.timeMs - first.timeMs).coerceAtLeast(0L)
        val from = Point(first.x, first.y)
        if (distanceSquared(first, farthest) <= slopPx.toLong() * slopPx) {
            val kind = if (duration >= LONG_PRESS_MS) RecordedKind.LongPress else RecordedKind.Tap
            return RecordedGesture(kind, from, from, startMs, duration)
        }
        // A drag that comes back to where it began still ends at its farthest point, never at a zero-length swipe.
        val end = if (distanceSquared(first, last) <= slopPx.toLong() * slopPx) farthest else last
        return RecordedGesture(RecordedKind.Swipe, from, Point(end.x, end.y), startMs, duration)
    }

    private fun distanceSquared(
        a: TouchSample,
        b: TouchSample,
    ): Long {
        val dx = (a.x - b.x).toLong()
        val dy = (a.y - b.y).toLong()
        return dx * dx + dy * dy
    }
}

/** Collects the gestures of one recording. Each is timed from the moment the recording began. */
class GestureRecorder(
    private val slopPx: Int,
) {
    private var startedAtMs = 0L
    private val gestures = mutableListOf<RecordedGesture>()

    val count: Int get() = gestures.size
    val isFull: Boolean get() = gestures.size >= Limits.MAX_ITEMS

    fun begin(nowMs: Long) {
        startedAtMs = nowMs
        gestures.clear()
    }

    /** Adds one finished stroke, and returns the gesture it was, or null if it was empty or the recording is full. */
    fun add(samples: List<TouchSample>): RecordedGesture? {
        if (isFull) return null
        val first = samples.firstOrNull() ?: return null
        val gesture = GestureClassifier.classify(samples, slopPx, first.timeMs - startedAtMs) ?: return null
        gestures += gesture
        return gesture
    }

    fun finish(): List<RecordedGesture> = gestures.toList()
}
