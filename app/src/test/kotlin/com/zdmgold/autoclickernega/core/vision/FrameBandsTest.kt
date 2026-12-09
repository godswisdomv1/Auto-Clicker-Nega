package com.zdmgold.autoclickernega.core.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameBandsTest {
    @Test
    fun readingInBandsGivesTheSameFrameAsReadingAllAtOnce() {
        val w = 7
        val h = 23
        val argb = IntArray(w * h) { (0xFF shl 24) or ((it * 37) and 0xFFFFFF) }
        val whole = Frame.fromArgb(w, h, argb, keepColor = true)
        val banded =
            Frame.fromRows(w, h, keepColor = true, rowsPerBand = 5) { band, start, rows ->
                argb.copyInto(band, 0, start * w, (start + rows) * w)
            }
        assertTrue(whole.px.contentEquals(banded.px))
        assertTrue(whole.rgb!!.contentEquals(banded.rgb!!))
    }

    @Test
    fun aBandTallerThanTheFrameStillWorks() {
        val f =
            Frame.fromRows(3, 2, keepColor = false, rowsPerBand = 100) { band, _, rows ->
                for (i in 0 until 3 * rows) band[i] = 0xFFFFFFFF.toInt()
            }
        assertEquals(255, f.gray(2, 1))
    }

    @Test
    fun grayLevelsUseTheStandardWeights() {
        assertEquals(255, Frame.grayOf(0xFFFFFFFF.toInt()))
        assertEquals(0, Frame.grayOf(0xFF000000.toInt()))
        assertEquals(76, Frame.grayOf(0xFFFF0000.toInt()))
    }

    @Test
    fun aFlatFrameIsBlankAndARealOneIsNot() {
        assertTrue(FrameSanity.isBlank(SyntheticFrames.flat(50, 50, 0)))
        assertTrue(FrameSanity.isBlank(SyntheticFrames.flat(50, 50, 200)))
        assertFalse(FrameSanity.isBlank(SyntheticFrames.background(50, 50, 1)))
        val oneBrightPixel =
            SyntheticFrames.flat(50, 50, 0).let { f ->
                Frame(50, 50, f.px.copyOf().also { it[2499] = 9 })
            }
        assertFalse(FrameSanity.isBlank(oneBrightPixel))
    }

    private fun withBars(
        w: Int,
        h: Int,
        bars: Int,
        body: Int,
    ): Frame {
        val px = ByteArray(w * h)
        for (y in 0 until h) {
            val inBar = y < bars || y >= h - bars
            for (x in 0 until w) px[y * w + x] = if (inBar) 90 else body.toByte()
        }
        return Frame(w, h, px)
    }

    @Test
    fun aBlackedOutWindowBetweenSystemBarsIsUnreadable() {
        val blackedOut = withBars(100, 200, bars = 6, body = 0)
        assertFalse(FrameSanity.isBlank(blackedOut))
        assertTrue(FrameSanity.isMasked(blackedOut))
        assertTrue(FrameSanity.isUnreadable(blackedOut))
    }

    @Test
    fun aScreenWithContentInMostRowsIsReadable() {
        val ordinary = withBars(100, 200, bars = 6, body = 120)
        assertFalse(FrameSanity.isUnreadable(ordinary))
    }

    @Test
    fun aDarkScreenWithContentInRowsIsStillReadable() {
        val dark = SyntheticFrames.flat(100, 200, 0)
        val px = dark.px.copyOf()
        for (y in 0 until 200 step 4) px[y * 100 + 10] = 60
        assertFalse(FrameSanity.isUnreadable(Frame(100, 200, px)))
    }

    @Test
    fun aMostlyBlackScreenWithAHudAtTheTopIsStillReadable() {
        val px = ByteArray(100 * 200)
        for (y in 0 until 60) for (x in 0 until 100) px[y * 100 + x] = 80
        assertFalse(FrameSanity.isUnreadable(Frame(100, 200, px)))
    }

    @Test
    fun aFlatFrameIsUnreadableToo() {
        assertTrue(FrameSanity.isUnreadable(SyntheticFrames.flat(50, 50, 128)))
    }
}
