package com.zdmgold.autoclickernega.core.run

import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordFidelityTest {
    private val steps: List<Action> = List(20) { Action.Tap(at = Target.At(spot(it)), intervalMs = 500) }

    private fun spot(index: Int) = Point(100 + index * 40, 200)

    private fun replay(
        late: Long = 0,
        off: Int = 0,
        count: Int = 20,
    ) = List(count) {
        val point = Point(spot(it).x + if (it == 7) off else 0, spot(it).y)
        Received(point, point, 10_000 + it * 500L + if (it == 7) late else 0)
    }

    @Test
    fun aReplayInsideBothLimitsPasses() {
        val report = RecordFidelity.compare(steps, 20, replay(late = 50, off = 12))
        assertEquals(12, report.worstPositionPx)
        assertEquals(50L, report.worstTimingMs)
        assertTrue(report.passed)
    }

    @Test
    fun onePixelOrOneMillisecondOverFails() {
        assertFalse(RecordFidelity.compare(steps, 20, replay(off = 13)).passed)
        assertFalse(RecordFidelity.compare(steps, 20, replay(late = 51)).passed)
    }

    @Test
    fun aGestureThatNeverArrivedFails() {
        assertFalse(RecordFidelity.compare(steps, 19, replay()).passed)
        assertFalse(RecordFidelity.compare(steps, 20, replay(count = 19)).passed)
        assertFalse(RecordFidelity.compare(steps, 20, emptyList()).passed)
    }

    @Test
    fun oneLostGestureDoesNotSpoilTheFiguresForTheRest() {
        val report = RecordFidelity.compare(steps, 20, replay().filterIndexed { index, _ -> index != 5 })
        assertEquals(listOf(6), report.missing)
        assertEquals(0, report.worstPositionPx)
        assertEquals(0L, report.worstTimingMs)
        assertFalse(report.passed)
    }

    @Test
    fun losingTheFirstGestureStillLinesTheRestUp() {
        val report = RecordFidelity.compare(steps, 20, replay().drop(1))
        assertEquals(listOf(1), report.missing)
        assertEquals(0L, report.worstTimingMs)
    }

    @Test
    fun fewerThanTwentyGesturesIsNotAResult() {
        val report = RecordFidelity.compare(steps.take(5), 5, replay(count = 5))
        assertFalse(report.enough)
        assertFalse(report.passed)
    }

    @Test
    fun aSwipeIsCheckedAtBothEnds() {
        val swipe = listOf(Action.Swipe(Point(0, 0), Point(0, 500), 300, 100))
        val report = RecordFidelity.compare(swipe, 1, listOf(Received(Point(0, 0), Point(0, 470), 5)))
        assertEquals(30, report.worstPositionPx)
    }
}
