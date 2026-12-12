package com.zdmgold.autoclickernega.service

import android.graphics.Path
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.script.CurveGeometry

/** Paths shared by the gestures that are performed and the markers that preview them, so both follow the same line. */
internal object ShapePaths {
    fun line(
        from: Point,
        to: Point,
    ): Path =
        Path().apply {
            moveTo(from.x.toFloat(), from.y.toFloat())
            lineTo(to.x.toFloat(), to.y.toFloat())
        }

    /** A smooth path that passes through every placed point, built from [CurveGeometry]. */
    fun curve(points: List<Point>): Path {
        val path = Path()
        path.moveTo(points.first().x.toFloat(), points.first().y.toFloat())
        for (s in CurveGeometry.segments(points)) {
            path.cubicTo(s.c1x, s.c1y, s.c2x, s.c2y, s.x, s.y)
        }
        return path
    }
}
