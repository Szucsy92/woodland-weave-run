/*
 * Woodland Weave Run - input/TwoFingers.kt
 * What two fingers on the map are doing (ui/MapUi.kt): both up or down together tilt it (and sideways turn it), else they pinch and twist. It is found out from their first real move and kept until one of
 * them is lifted: a tilt does not become a zoom half way. Pure Kotlin (WorldMapTest).
 */
package com.woodlandweave.run.input

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class TwoFingers(private val slop: Float) {
    enum class Way { NONE, TILT, PINCH }
    var way = Way.NONE; private set
    private var goneX = 0f; private var goneY = 0f; private var span0 = 0f; private var angle0 = 0f; private var span = 0f; private var angle = 0f; private var mx = 0f; private var my = 0f
    /** What a move does: so many times nearer, turned by so much (rad, with the clock), how far the middle between them has gone, and where it is (px). */
    class Move(val zoom: Float, val twist: Float, val dx: Float, val dy: Float, val x: Float, val y: Float, val way: Way)
    private fun wrap(a: Float): Float { var q = a; while (q > PI) q -= (2 * PI).toFloat(); while (q < -PI) q += (2 * PI).toFloat(); return q }
    fun begin(ax: Float, ay: Float, bx: Float, by: Float) { way = Way.NONE; goneX = 0f; goneY = 0f; span0 = hypot(bx - ax, by - ay).coerceAtLeast(1f); span = span0; angle0 = atan2(by - ay, bx - ax); angle = angle0; mx = (ax + bx) / 2; my = (ay + by) / 2 }
    fun move(ax: Float, ay: Float, bx: Float, by: Float): Move {
        val s = hypot(bx - ax, by - ay).coerceAtLeast(1f); val g = atan2(by - ay, bx - ax); val x = (ax + bx) / 2; val y = (ay + by) / 2; val dx = x - mx; val dy = y - my; goneX += dx; goneY += dy
        if (way == Way.NONE) { val apart = abs(s - span0); val round = abs(wrap(g - angle0)) * s / 2; val far = hypot(goneX, goneY)
            if (far > slop && far > 1.3f * apart && far > 1.3f * round) way = Way.TILT else if (apart > slop || round > slop) way = Way.PINCH }
        val out = Move(if (way == Way.PINCH) s / span else 1f, if (way == Way.PINCH) wrap(g - angle) else 0f, dx, dy, x, y, way); span = s; angle = g; mx = x; my = y; return out
    }
}
