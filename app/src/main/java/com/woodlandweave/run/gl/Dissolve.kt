/*
 * Woodland Weave Run - gl/Dissolve.kt
 * No hard cuts (6.5.0): where the picture jumps (another land or course in the menu, a start, the shots of a tour or a replay, the next element of the viewer, a reset onto the course) the last
 * picture is kept and fades out over the new one. [CutWatch] sees the jumps by itself, from the eye alone, so no place can be forgotten; the black holes and the day gates have their own way over
 * and are left alone. It costs nothing but in those few frames: the picture is kept only at a cut (PostFx.keep), as one texture of the screen's size.
 */
package com.woodlandweave.run.gl

import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** How long (s) the old picture takes to go: in the menu, the viewer and a replay's or a tour's shots; and in the middle of a race. */
const val DISSOLVE_CALM = .5; const val DISSOLVE_SHOT = .35; const val DISSOLVE_RUN = .25; /** Set back onto the course: longer, the two pictures are seen in each other. */ const val DISSOLVE_BACK = .45; /** Between the map and the place itself, which it is seen to become. */ const val DISSOLVE_MAP = .6

/** Sees from frame to frame whether the eye went on or was put somewhere else. */
class CutWatch {
    private var x = 0.0; private var y = 0.0; private var z = 0.0; private var fx = 0.0; private var fy = 0.0; private var fz = 0.0
    private var pace = 0.0; private var turn = 0.0; private var place = 0; private var known = false

    /** The eye (ex..), what it looks at (tx..), and in which [world] it is (any number that changes with it). [dt]: s since the last frame. */
    fun seen(ex: Double, ey: Double, ez: Double, tx: Double, ty: Double, tz: Double, world: Int, dt: Double): Boolean {
        val lx = tx - ex; val ly = ty - ey; val lz = tz - ez; val l = max(1e-6, sqrt(lx * lx + ly * ly + lz * lz)); val ax = lx / l; val ay = ly / l; val az = lz / l
        val t = max(dt, 1.0 / 240); val gone = sqrt((ex - x) * (ex - x) + (ey - y) * (ey - y) + (ez - z) * (ez - z)); val round = acos((ax * fx + ay * fy + az * fz).coerceIn(-1.0, 1.0))
        val v = gone / t; val w = round / t
        // (far more than it could have gone or turned at the pace it had; a long frame alone is no cut)
        val cut = known && (world != place || gone > 3.0 && v > 2.2 * pace + 90 || round > .5 && w > 3 * turn + 18)
        x = ex; y = ey; z = ez; fx = ax; fy = ay; fz = az; place = world; known = true
        if (cut) { pace = 0.0; turn = 0.0 } else { pace = max(v, pace * .8); turn = max(w, turn * .8) }
        return cut
    }
    fun forget() { known = false }
}

/** How much of the old picture is still there (1..0): it goes softly at both ends. */
class Fading {
    private var left = 0.0; private var long = 1.0
    val on get() = left > 0
    val share: Float get() { val u = (left / long).coerceIn(0.0, 1.0); return (u * u * (3 - 2 * u)).toFloat() }
    fun begin(seconds: Double) { long = max(.05, seconds); left = long }
    /** (a frame that took long, the new place being made, does not eat the way over) */
    fun step(dt: Double) { if (left > 0) left = max(0.0, left - min(dt, 1.0 / 28)) }
    fun stop() { left = 0.0 }
}
