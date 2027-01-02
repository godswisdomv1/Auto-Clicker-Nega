package com.zdmgold.autoclickernega.service.record

import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Target
import com.zdmgold.autoclickernega.core.port.GesturePort
import com.zdmgold.autoclickernega.core.vision.GestureOutcome
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StrokeReplayerTest {
    private class Rig(
        scope: TestScope,
    ) {
        val log = mutableListOf<String>()
        val dispatched = mutableListOf<Action.Gesture>()
        var changed = 0
        val recorder = GestureRecorder(slopPx = 24).also { it.begin(0L) }
        val port =
            object : GesturePort {
                override suspend fun dispatch(g: Action.Gesture): GestureOutcome {
                    log += "dispatch"
                    dispatched += g
                    return GestureOutcome.Completed
                }
            }
        val replayer =
            StrokeReplayer(
                recorder = recorder,
                gestures = port,
                scope = scope,
                setTouchable = { log += "touch=$it" },
                onChanged = { changed++ },
                settleMs = 150L,
            )
    }

    private fun tap(
        x: Int,
        y: Int,
        t: Long,
    ) = listOf(TouchSample(x, y, t), TouchSample(x, y, t + 40))

    @Test
    fun aStrokeIsRecordedThenPlayedBackWithTouchSwitchedOffAroundIt() =
        runTest {
            val rig = Rig(this)
            rig.replayer.onStroke(tap(300, 700, 1_000))
            assertEquals(1, rig.recorder.count)
            assertEquals(1, rig.changed)
            assertTrue(rig.replayer.isReplaying)
            runCurrent()
            assertEquals(listOf("touch=false"), rig.log)
            advanceTimeBy(149)
            runCurrent()
            assertEquals(listOf("touch=false"), rig.log)
            advanceTimeBy(1)
            runCurrent()
            // Touch stays off while the replay settles, so that no touch is caught only to be thrown away.
            assertEquals(listOf("touch=false", "dispatch"), rig.log)
            assertTrue(rig.replayer.isReplaying)
            advanceTimeBy(150)
            runCurrent()
            assertEquals(listOf("touch=false", "dispatch", "touch=true"), rig.log)
            assertFalse(rig.replayer.isReplaying)
            val played = rig.dispatched.single() as Action.Tap
            assertEquals(Target.At(Point(300, 700)), played.at)
        }

    @Test
    fun strokesThatArriveDuringTheReplayAreNeitherRecordedNorPlayedAgain() =
        runTest {
            val rig = Rig(this)
            rig.replayer.onStroke(tap(300, 700, 1_000))
            runCurrent()
            rig.replayer.onStroke(tap(300, 700, 1_100))
            rig.replayer.onStroke(tap(500, 900, 1_150))
            assertEquals(1, rig.recorder.count)
            assertEquals(1, rig.changed)
            advanceUntilIdle()
            assertEquals(1, rig.dispatched.size)
        }

    @Test
    fun aNewStrokeIsRecordedOnceTheReplayHasEnded() =
        runTest {
            val rig = Rig(this)
            rig.replayer.onStroke(tap(300, 700, 1_000))
            advanceUntilIdle()
            assertFalse(rig.replayer.isReplaying)
            rig.replayer.onStroke(tap(500, 900, 2_000))
            advanceUntilIdle()
            assertEquals(2, rig.recorder.count)
            assertEquals(2, rig.changed)
            val spots = rig.dispatched.map { ((it as Action.Tap).at as Target.At).p }
            assertEquals(listOf(Point(300, 700), Point(500, 900)), spots)
        }

    @Test
    fun cancellingAReplayStopsItAndFreesTheNextStroke() =
        runTest {
            val rig = Rig(this)
            rig.replayer.onStroke(tap(300, 700, 1_000))
            runCurrent()
            rig.replayer.cancel()
            runCurrent()
            assertFalse(rig.replayer.isReplaying)
            assertEquals(listOf("touch=false"), rig.log)
            advanceUntilIdle()
            assertTrue(rig.dispatched.isEmpty())
            rig.replayer.onStroke(tap(500, 900, 2_000))
            assertEquals(2, rig.recorder.count)
            advanceUntilIdle()
        }

    @Test
    fun anEmptyStrokeChangesNothing() =
        runTest {
            val rig = Rig(this)
            rig.replayer.onStroke(emptyList())
            advanceUntilIdle()
            assertEquals(0, rig.recorder.count)
            assertEquals(0, rig.changed)
            assertTrue(rig.log.isEmpty())
            assertFalse(rig.replayer.isReplaying)
        }

    @Test
    fun aFullRecordingStopsRecordingAndPlayingBack() =
        runTest {
            val rig = Rig(this)
            repeat(Limits.MAX_ITEMS) {
                rig.replayer.onStroke(tap(300, 700, it * 1_000L))
                advanceUntilIdle()
            }
            assertEquals(Limits.MAX_ITEMS, rig.recorder.count)
            val played = rig.dispatched.size
            rig.replayer.onStroke(tap(300, 700, 600_000))
            advanceUntilIdle()
            assertEquals(Limits.MAX_ITEMS, rig.recorder.count)
            assertEquals(played, rig.dispatched.size)
            assertEquals(Limits.MAX_ITEMS, rig.changed)
        }
}
