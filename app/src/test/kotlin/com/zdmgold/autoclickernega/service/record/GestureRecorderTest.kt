package com.zdmgold.autoclickernega.service.record

import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.script.RecordToSteps
import com.zdmgold.autoclickernega.core.script.RecordedKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureRecorderTest {
    private val slop = 24

    private fun s(
        x: Int,
        y: Int,
        t: Long,
    ) = TouchSample(x, y, t)

    @Test
    fun aQuickStillTouchIsATap() {
        val g = GestureClassifier.classify(listOf(s(100, 200, 1000), s(102, 201, 1060)), slop, 0)!!
        assertEquals(RecordedKind.Tap, g.kind)
        assertEquals(Point(100, 200), g.from)
        assertEquals(60L, g.durationMs)
    }

    @Test
    fun aLongStillTouchIsALongPress() {
        val g = GestureClassifier.classify(listOf(s(10, 10, 0), s(11, 10, 800)), slop, 0)!!
        assertEquals(RecordedKind.LongPress, g.kind)
        assertEquals(800L, g.durationMs)
    }

    @Test
    fun aFingerThatMovesFarIsASwipe() {
        val samples = listOf(s(100, 1000, 0), s(100, 700, 100), s(100, 300, 220))
        val g = GestureClassifier.classify(samples, slop, 0)!!
        assertEquals(RecordedKind.Swipe, g.kind)
        assertEquals(Point(100, 1000), g.from)
        assertEquals(Point(100, 300), g.to)
        assertEquals(220L, g.durationMs)
    }

    @Test
    fun aDragThatReturnsEndsAtItsFarthestPointNotAZeroLengthSwipe() {
        val samples = listOf(s(100, 100, 0), s(100, 400, 100), s(101, 102, 200))
        val g = GestureClassifier.classify(samples, slop, 0)!!
        assertEquals(RecordedKind.Swipe, g.kind)
        assertEquals(Point(100, 400), g.to)
    }

    @Test
    fun wobbleInsideTheSlopStaysATap() {
        val samples = listOf(s(100, 100, 0), s(110, 108, 40), s(95, 92, 80))
        assertEquals(RecordedKind.Tap, GestureClassifier.classify(samples, slop, 0)!!.kind)
    }

    @Test
    fun noSamplesIsNoGesture() {
        assertNull(GestureClassifier.classify(emptyList(), slop, 0))
    }

    @Test
    fun gesturesAreTimedFromTheStartOfTheRecording() {
        val recorder = GestureRecorder(slop)
        recorder.begin(5_000)
        recorder.add(listOf(s(1, 1, 6_000), s(1, 1, 6_050)))
        recorder.add(listOf(s(2, 2, 7_500), s(2, 2, 7_540)))
        val all = recorder.finish()
        assertEquals(listOf(1_000L, 2_500L), all.map { it.startMs })
        assertEquals(2, recorder.count)
    }

    @Test
    fun theGapBetweenGesturesBecomesTheIntervalOfTheFirstStep() {
        val recorder = GestureRecorder(slop)
        recorder.begin(0)
        recorder.add(listOf(s(1, 1, 1_000), s(1, 1, 1_040)))
        recorder.add(listOf(s(2, 2, 1_700), s(2, 2, 1_740)))
        val steps = RecordToSteps.toSteps(recorder.finish())
        assertEquals(2, steps.size)
        assertEquals(700L, (steps[0] as com.zdmgold.autoclickernega.core.model.Action.Tap).intervalMs)
    }

    @Test
    fun aRecordingStopsAtTheItemLimit() {
        val recorder = GestureRecorder(slop)
        recorder.begin(0)
        repeat(Limits.MAX_ITEMS) { assertTrue(recorder.add(listOf(s(1, 1, it * 100L))) != null) }
        assertTrue(recorder.isFull)
        assertNull(recorder.add(listOf(s(1, 1, 99_999))))
        assertEquals(Limits.MAX_ITEMS, recorder.count)
    }

    @Test
    fun beginStartsAFreshRecording() {
        val recorder = GestureRecorder(slop)
        recorder.begin(0)
        recorder.add(listOf(s(1, 1, 10)))
        recorder.begin(100)
        assertFalse(recorder.isFull)
        assertEquals(0, recorder.count)
    }
}
