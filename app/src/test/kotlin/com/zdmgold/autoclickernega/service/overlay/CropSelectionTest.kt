package com.zdmgold.autoclickernega.service.overlay

import com.zdmgold.autoclickernega.core.model.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CropSelectionTest {
    private val width = 1000
    private val height = 2000
    private val crop = CropSelection(minSide = 20, hit = 30f)

    private fun drag(
        from: Pair<Float, Float>,
        to: Pair<Float, Float>,
    ) {
        crop.down(from.first, from.second)
        crop.move((from.first + to.first) / 2, (from.second + to.second) / 2, width, height)
        crop.move(to.first, to.second, width, height)
        crop.finish()
    }

    private fun box() {
        drag(200f to 300f, 600f to 900f)
    }

    @Test
    fun nothingIsSelectedBeforeAnyDrag() {
        assertNull(crop.rect)
        assertNull(crop.selection)
        assertFalse(crop.move(10f, 10f, width, height))
    }

    @Test
    fun aDragInEmptySpaceDrawsARectangle() {
        box()
        assertEquals(Rect(200, 300, 600, 900), crop.rect)
        assertEquals(Rect(200, 300, 600, 900), crop.selection)
    }

    @Test
    fun theRectangleIsTheSameInEveryDragDirection() {
        val expected = Rect(200, 300, 600, 900)
        for ((from, to) in listOf(
            (600f to 900f) to (200f to 300f),
            (600f to 300f) to (200f to 900f),
            (200f to 900f) to (600f to 300f),
        )) {
            val c = CropSelection(20, 30f)
            c.down(from.first, from.second)
            c.move(to.first, to.second, width, height)
            c.finish()
            assertEquals(expected, c.rect)
        }
    }

    @Test
    fun aRectangleThatIsTooSmallIsNotReported() {
        drag(100f to 100f, 110f to 400f)
        assertEquals(Rect(100, 100, 110, 400), crop.rect)
        assertNull(crop.selection)
        val tall = CropSelection(20, 30f)
        tall.down(100f, 100f)
        tall.move(400f, 105f, width, height)
        assertNull(tall.selection)
    }

    @Test
    fun aDragPastTheScreenEdgeStopsAtTheEdge() {
        drag(900f to 1900f, 1400f to 2600f)
        assertEquals(Rect(900, 1900, 1000, 2000), crop.rect)
        val c = CropSelection(20, 30f)
        c.down(100f, 100f)
        c.move(-50f, -80f, width, height)
        assertEquals(Rect(0, 0, 100, 100), c.rect)
    }

    @Test
    fun dragInsideTheRectangleMovesIt() {
        box()
        drag(400f to 600f, 450f to 640f)
        assertEquals(Rect(250, 340, 650, 940), crop.rect)
    }

    @Test
    fun aMoveNeverLeavesTheScreen() {
        box()
        drag(400f to 600f, 5000f to 5000f)
        assertEquals(Rect(600, 1400, 1000, 2000), crop.rect)
        drag(800f to 1700f, -5000f to -5000f)
        assertEquals(Rect(0, 0, 400, 600), crop.rect)
    }

    @Test
    fun aMoveKeepsTheRectangleTheSameSize() {
        box()
        val before = crop.rect!!
        drag(400f to 600f, 4000f to -3000f)
        assertEquals(before.width, crop.rect!!.width)
        assertEquals(before.height, crop.rect!!.height)
    }

    @Test
    fun aCornerResizesWhileTheOppositeCornerStaysStill() {
        box()
        drag(200f to 300f, 100f to 200f)
        assertEquals(Rect(100, 200, 600, 900), crop.rect)
        drag(600f to 900f, 700f to 1000f)
        assertEquals(Rect(100, 200, 700, 1000), crop.rect)
        drag(700f to 200f, 650f to 250f)
        assertEquals(Rect(100, 250, 650, 1000), crop.rect)
        drag(100f to 1000f, 150f to 950f)
        assertEquals(Rect(150, 250, 650, 950), crop.rect)
    }

    @Test
    fun draggingACornerPastTheOppositeOneFlipsTheRectangle() {
        box()
        drag(200f to 300f, 800f to 1200f)
        assertEquals(Rect(600, 900, 800, 1200), crop.rect)
    }

    @Test
    fun aTouchNearACornerCountsEvenJustOutsideTheRectangle() {
        box()
        drag(185f to 285f, 150f to 250f)
        assertEquals(Rect(150, 250, 600, 900), crop.rect)
    }

    @Test
    fun aTouchOutsideEverythingStartsANewRectangle() {
        box()
        drag(800f to 1500f, 900f to 1700f)
        assertEquals(Rect(800, 1500, 900, 1700), crop.rect)
    }

    @Test
    fun theLiftPositionCountsAsAMove() {
        crop.down(100f, 100f)
        crop.move(300f, 300f, width, height)
        crop.move(340f, 360f, width, height)
        crop.finish()
        assertEquals(Rect(100, 100, 340, 360), crop.rect)
    }

    @Test
    fun noDragMeansNothingMoves() {
        box()
        assertFalse(crop.move(900f, 1900f, width, height))
        assertEquals(Rect(200, 300, 600, 900), crop.rect)
    }

    @Test
    fun cornersComeInTheDrawingOrder() {
        val c = CropSelection.corners(Rect(1, 2, 30, 40))
        assertEquals(listOf(1 to 2, 30 to 2, 30 to 40, 1 to 40), c.map { it.x to it.y })
    }
}
