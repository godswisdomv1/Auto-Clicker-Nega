package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.Point

/** One smooth piece of a curve: a cubic Bezier from the previous point to ([x], [y]) with two control points. */
data class CubicSegment(
    val c1x: Float,
    val c1y: Float,
    val c2x: Float,
    val c2y: Float,
    val x: Float,
    val y: Float,
)

/**
 * The curve gesture's shape. A smooth path that passes through every placed point (a Catmull-Rom spline written as
 * cubic Beziers), so the line a person places and previews is the line the finger follows.
 */
object CurveGeometry {
    private const val TANGENT_DIVISOR = 6f

    fun segments(points: List<Point>): List<CubicSegment> =
        (0 until points.size - 1).map { i ->
            val before = points[maxOf(i - 1, 0)]
            val from = points[i]
            val to = points[i + 1]
            val after = points[minOf(i + 2, points.size - 1)]
            CubicSegment(
                c1x = from.x + (to.x - before.x) / TANGENT_DIVISOR,
                c1y = from.y + (to.y - before.y) / TANGENT_DIVISOR,
                c2x = to.x - (after.x - from.x) / TANGENT_DIVISOR,
                c2y = to.y - (after.y - from.y) / TANGENT_DIVISOR,
                x = to.x.toFloat(),
                y = to.y.toFloat(),
            )
        }
}
