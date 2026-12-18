package com.zdmgold.autoclickernega.service.overlay

import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect

/** A width and a height in pixels. */
data class Size(
    val width: Int,
    val height: Int,
)

/** The sums behind the overlay's placement, kept apart from the windows so they can be tested without a phone. */
object OverlayGeometry {
    private const val STAGGER_PX = 40
    private const val STAGGER_STEPS = 5
    private const val MARKER_SPAN_DIVISOR = 3

    /**
     * The part of a captured picture to keep for a chosen [area]: always at least one pixel wide and high, and always
     * inside the picture, however far out the finger went.
     */
    fun cropArea(
        area: Rect,
        pictureWidth: Int,
        pictureHeight: Int,
    ): Rect {
        val l = area.l.coerceIn(0, pictureWidth - 1)
        val t = area.t.coerceIn(0, pictureHeight - 1)
        val w = (area.r - l).coerceIn(1, pictureWidth - l)
        val h = (area.b - t).coerceIn(1, pictureHeight - t)
        return Rect(l, t, l + w, t + h)
    }

    /** Where a new marker lands: the middle of the screen, stepped along a diagonal so each new one is visible. */
    fun newMarkerCenter(
        existing: Int,
        screenWidth: Int,
        screenHeight: Int,
    ): Point {
        val stagger = (existing % STAGGER_STEPS) * STAGGER_PX
        return Point(screenWidth / 2 + stagger, screenHeight / 2 + stagger)
    }

    /** How long a new swipe marker is: a third of the shorter side of the screen. */
    fun markerLength(
        screenWidth: Int,
        screenHeight: Int,
    ): Int = minOf(screenWidth, screenHeight) / MARKER_SPAN_DIVISOR

    /** The panel's new top left after dragging it by [drag]: it can be pushed against an edge but never off screen. */
    fun draggedPanel(
        topLeft: Point,
        drag: Point,
        screen: Size,
        panel: Size,
    ): Point =
        Point(
            (topLeft.x + drag.x).coerceIn(0, maxOf(screen.width - panel.width, 0)),
            (topLeft.y + drag.y).coerceIn(0, maxOf(screen.height - panel.height, 0)),
        )
}
