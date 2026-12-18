package com.zdmgold.autoclickernega.service.overlay

import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGeometryTest {
    private val w = 1080
    private val h = 2400

    private fun dragged(
        x: Int,
        y: Int,
        dx: Int,
        dy: Int,
    ) = OverlayGeometry.draggedPanel(Point(x, y), Point(dx, dy), Size(w, h), Size(300, 200))

    @Test
    fun aCropInsideThePictureIsKeptAsChosen() {
        assertEquals(Rect(100, 200, 300, 500), OverlayGeometry.cropArea(Rect(100, 200, 300, 500), w, h))
    }

    @Test
    fun aCropPastTheRightAndBottomEdgesIsCutBackToThePicture() {
        assertEquals(Rect(1000, 2300, 1080, 2400), OverlayGeometry.cropArea(Rect(1000, 2300, 1500, 3000), w, h))
    }

    @Test
    fun aCropPastTheLeftAndTopEdgesStartsAtTheEdge() {
        assertEquals(Rect(0, 0, 200, 300), OverlayGeometry.cropArea(Rect(-50, -70, 200, 300), w, h))
    }

    @Test
    fun aCropWithNoSizeStillKeepsOnePixel() {
        assertEquals(Rect(500, 600, 501, 601), OverlayGeometry.cropArea(Rect(500, 600, 500, 600), w, h))
    }

    @Test
    fun aCropStartingOnTheLastPixelKeepsThatPixel() {
        assertEquals(Rect(1079, 2399, 1080, 2400), OverlayGeometry.cropArea(Rect(1080, 2400, 1200, 2500), w, h))
    }

    @Test
    fun theKeptAreaIsNeverOutsideThePictureWhateverTheInput() {
        for (l in listOf(-500, 0, 500, 1079, 1080, 3000)) {
            for (t in listOf(-500, 0, 1200, 2399, 2400, 5000)) {
                for (size in listOf(-10, 0, 1, 400, 9000)) {
                    val kept = OverlayGeometry.cropArea(Rect(l, t, l + size, t + size), w, h)
                    assertTrue("outside: $kept", kept.l >= 0 && kept.t >= 0 && kept.r <= w && kept.b <= h)
                    assertTrue("empty: $kept", kept.width >= 1 && kept.height >= 1)
                }
            }
        }
    }

    @Test
    fun newMarkersStepAlongADiagonalFromTheMiddleAndThenWrapRound() {
        assertEquals(Point(540, 1200), OverlayGeometry.newMarkerCenter(0, w, h))
        assertEquals(Point(580, 1240), OverlayGeometry.newMarkerCenter(1, w, h))
        assertEquals(Point(700, 1360), OverlayGeometry.newMarkerCenter(4, w, h))
        assertEquals(Point(540, 1200), OverlayGeometry.newMarkerCenter(5, w, h))
        assertEquals(Point(620, 1280), OverlayGeometry.newMarkerCenter(7, w, h))
    }

    @Test
    fun aSwipeMarkerIsAThirdOfTheShorterSideInEitherOrientation() {
        assertEquals(360, OverlayGeometry.markerLength(1080, 2400))
        assertEquals(360, OverlayGeometry.markerLength(2400, 1080))
    }

    @Test
    fun theDraggedPanelMovesByTheDrag() {
        assertEquals(Point(150, 0), dragged(100, 100, 50, -300))
        assertEquals(Point(130, 140), dragged(100, 100, 30, 40))
    }

    @Test
    fun theDraggedPanelStopsAtEveryEdge() {
        assertEquals(Point(780, 100), dragged(900, 100, 500, 0))
        assertEquals(Point(100, 2200), dragged(100, 2300, 0, 500))
        assertEquals(Point(0, 0), dragged(10, 10, -100, -100))
    }

    @Test
    fun aPanelWiderThanTheScreenStaysAtZero() {
        val moved = OverlayGeometry.draggedPanel(Point(0, 0), Point(200, 200), Size(400, 300), Size(500, 400))
        assertEquals(Point(0, 0), moved)
    }
}
