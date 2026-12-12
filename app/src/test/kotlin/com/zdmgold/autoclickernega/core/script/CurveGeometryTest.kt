package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CurveGeometryTest {
    private val bend = listOf(Point(200, 1800), Point(900, 1200), Point(200, 600))

    private fun sample(
        points: List<Point>,
        steps: Int = 50,
    ): List<Pair<Float, Float>> {
        val out = mutableListOf(points.first().x.toFloat() to points.first().y.toFloat())
        var px = points.first().x.toFloat()
        var py = points.first().y.toFloat()
        for (s in CurveGeometry.segments(points)) {
            for (k in 1..steps) {
                val t = k.toFloat() / steps
                val u = 1 - t
                val x = u * u * u * px + 3 * u * u * t * s.c1x + 3 * u * t * t * s.c2x + t * t * t * s.x
                val y = u * u * u * py + 3 * u * u * t * s.c1y + 3 * u * t * t * s.c2y + t * t * t * s.y
                out += x to y
            }
            px = s.x
            py = s.y
        }
        return out
    }

    @Test
    fun oneSegmentBetweenEveryPairOfPoints() {
        assertEquals(2, CurveGeometry.segments(bend).size)
        assertEquals(4, CurveGeometry.segments(bend + listOf(Point(400, 300), Point(600, 100))).size)
    }

    @Test
    fun theCurvePassesThroughEveryPlacedPoint() {
        val five = listOf(Point(100, 100), Point(500, 900), Point(300, 1500), Point(800, 1900), Point(600, 2300))
        val samples = sample(five)
        for (p in five) {
            val nearest = samples.minOf { abs(it.first - p.x) + abs(it.second - p.y) }
            assertTrue("missed $p by $nearest", nearest < 1f)
        }
    }

    @Test
    fun theCurveReachesItsMiddlePointNotJustTowardsIt() {
        val reach = sample(bend).maxOf { it.first }
        assertTrue("only reached x=$reach", reach >= 899f)
    }

    @Test
    fun pointsInALineStayOnTheLine() {
        val line = listOf(Point(100, 100), Point(300, 500), Point(500, 900))
        for ((x, y) in sample(line)) {
            assertEquals(100f + (x - 100f) * 2f, y, 0.5f)
        }
    }

    @Test
    fun theCurveStartsAndEndsAtItsEndPoints() {
        val samples = sample(bend)
        assertEquals(200f, samples.first().first, 0.01f)
        assertEquals(1800f, samples.first().second, 0.01f)
        assertEquals(200f, samples.last().first, 0.01f)
        assertEquals(600f, samples.last().second, 0.01f)
    }
}
