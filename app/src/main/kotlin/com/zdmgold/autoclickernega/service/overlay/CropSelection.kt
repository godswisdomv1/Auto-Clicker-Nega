package com.zdmgold.autoclickernega.service.overlay

import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect
import kotlin.math.hypot

/**
 * The geometry of the crop tool, with no drawing in it. Dragging in empty space draws a new rectangle in any direction,
 * dragging a corner resizes it with the opposite corner held still, and dragging inside it moves it without leaving the
 * screen. A rectangle smaller than [minSide] in either direction is not a usable target and is not reported.
 */
class CropSelection(
    private val minSide: Int,
    private val hit: Float,
) {
    /** The rectangle as drawn so far, however small. */
    var rect: Rect? = null
        private set

    /** The chosen area, or null while there is none or it is too small to be a target. */
    val selection: Rect?
        get() = rect?.takeIf { it.width >= minSide && it.height >= minSide }

    private var drag: Drag? = null

    private class Drag(
        val kind: Int,
        val startX: Float,
        val startY: Float,
        val origin: Rect?,
    )

    /** A finger went down: starts a new rectangle, a corner resize or a move, depending on where. */
    fun down(
        x: Float,
        y: Float,
    ) {
        val r = rect
        drag =
            if (r == null) {
                Drag(NEW, x, y, null)
            } else {
                val corner = corners(r).indexOfFirst { hypot((it.x - x).toDouble(), (it.y - y).toDouble()) <= hit }
                when {
                    corner >= 0 -> Drag(corner, x, y, r)
                    x >= r.l && x <= r.r && y >= r.t && y <= r.b -> Drag(MOVE, x, y, r)
                    else -> Drag(NEW, x, y, null)
                }
            }
    }

    /** The finger moved inside a screen of [width] by [height]. Returns false when no drag is under way. */
    fun move(
        x: Float,
        y: Float,
        width: Int,
        height: Int,
    ): Boolean {
        val d = drag ?: return false
        val cx = x.coerceIn(0f, width.toFloat()).toInt()
        val cy = y.coerceIn(0f, height.toFloat()).toInt()
        val origin = d.origin
        rect =
            when {
                d.kind == NEW -> {
                    normalized(d.startX.toInt(), d.startY.toInt(), cx, cy)
                }

                d.kind == MOVE && origin != null -> {
                    shifted(origin, (x - d.startX).toInt(), (y - d.startY).toInt(), width, height)
                }

                origin != null -> {
                    val opposite = corners(origin)[(d.kind + 2) % CORNER_COUNT]
                    normalized(opposite.x, opposite.y, cx, cy)
                }

                else -> {
                    rect
                }
            }
        return true
    }

    /** The finger lifted or the touch was cancelled. */
    fun finish() {
        drag = null
    }

    private fun normalized(
        ax: Int,
        ay: Int,
        bx: Int,
        by: Int,
    ) = Rect(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by))

    private fun shifted(
        r: Rect,
        dx: Int,
        dy: Int,
        width: Int,
        height: Int,
    ): Rect {
        val nx = dx.coerceIn(-r.l, width - r.r)
        val ny = dy.coerceIn(-r.t, height - r.b)
        return Rect(r.l + nx, r.t + ny, r.r + nx, r.b + ny)
    }

    companion object {
        private const val NEW = -1
        private const val MOVE = -2
        private const val CORNER_COUNT = 4

        /** The four corners in the order top left, top right, bottom right, bottom left. */
        fun corners(r: Rect) = listOf(Point(r.l, r.t), Point(r.r, r.t), Point(r.r, r.b), Point(r.l, r.b))
    }
}
