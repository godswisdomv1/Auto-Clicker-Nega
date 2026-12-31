package com.zdmgold.autoclickernega.service.overlay

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimedNoticeTest {
    @Test
    fun aMessageShowsAndThenGoes() =
        runTest {
            var changes = 0
            val notice = TimedNotice(this) { changes++ }
            notice.show("Saved")
            assertEquals("Saved", notice.text)
            advanceTimeBy(TimedNotice.SHOWN_MS - 1)
            runCurrent()
            assertEquals("Saved", notice.text)
            advanceTimeBy(1)
            runCurrent()
            assertNull(notice.text)
            assertEquals(2, changes)
        }

    @Test
    fun aNewerMessageGetsItsFullTime() =
        runTest {
            val notice = TimedNotice(this) {}
            notice.show("First")
            advanceTimeBy(TimedNotice.SHOWN_MS - 1)
            notice.show("Second")
            advanceTimeBy(TimedNotice.SHOWN_MS - 1)
            runCurrent()
            assertEquals("Second", notice.text)
        }
}
