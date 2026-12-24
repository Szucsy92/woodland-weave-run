/*
 * Woodland Weave Run - sim/OrbLeap.kt
 * Follow: he fell off a rock and the orb is still up there (6.0.3). It turned along the edge over a cave's mouth, he went over it, 27 m down, and there is no way up: the orb was lost through no fault of
 * his. Now it comes after him: a leap of less than a second, down to the open ground before him. Pure Kotlin.
 */
package com.woodlandweave.run.sim

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

object OrbLeap {
    /** So much higher (m) it is, behind a face steeper than he can climb, for so long (s); and how long its leap takes. */
    private const val HIGHER = 7.0; private const val FACE = 1.9; private const val AFTER = .3
    const val TIME = .85
    private val AHEAD = doubleArrayOf(14.0, 11.0, 17.0); private val ASIDE = doubleArrayOf(0.0, .3, -.3, .6, -.6, 1.0, -1.0, 1.5, -1.5, 2.1, -2.1, PI)

    /** A step of it; true: it leaps, and nothing else is asked of it. */
    fun step(s: Simulation, dt: Double): Boolean {
        if (s.foLeapT < 0) {
            if (!above(s)) { s.foAboveT = 0.0; return false }
            s.foAboveT += dt; if (s.foAboveT < AFTER || !aim(s)) return false
            s.foAboveT = 0.0; s.foLeapT = 0.0; s.foLeapX0 = s.fox; s.foLeapZ0 = s.foz; s.foLeapY0 = Footing.orbGround(s.fox, s.foz)
        }
        s.foLeapT += dt; val u = (s.foLeapT / TIME).coerceIn(0.0, 1.0); val k = u * u * (3 - 2 * u)
        s.fox = s.foLeapX0 + (s.foLeapX1 - s.foLeapX0) * k; s.foz = s.foLeapZ0 + (s.foLeapZ1 - s.foLeapZ0) * k
        s.foDrawOn = false   // (it is drawn where it is, not after it)
        val land = groundHeight(s.foLeapX1, s.foLeapZ1)
        // (up a little first, then down: it clears the edge)
        Footing.leapY = if (u >= 1) Double.NaN else s.foLeapY0 + (land - s.foLeapY0) * u * u + 2.4 * 4 * u * (1 - u)
        s.foh = atan2(-(s.foLeapX1 - s.x), -(s.foLeapZ1 - s.z)); s.foOmega = 0.0; s.foPathN = 0; s.foLostT = 0.0; s.fov = max(s.fov, runnerPace(s))
        if (u >= 1) { s.foLeapT = -1.0; s.foStuckT = 0.0; s.foPx = s.fox; s.foPz = s.foz; s.foPlanT = 0.0; s.foGoal = 0.0 }
        return true
    }

    /** It is up on a rock, he is at its foot. */
    fun above(s: Simulation): Boolean {
        if (s.phase != Phase.RUNNING || Footing.patch == null || Footing.inside != null || Footing.top || s.foCaughtT >= 0) return false
        if (Footing.orbGround(s.fox, s.foz) - groundHeight(s.x, s.z) < HIGHER) return false
        return steepest(s.x, s.z, s.fox, s.foz) > FACE
    }
    /** The steepest stretch of 2 m on the way from (x, z) to (a, b), as he would go it. */
    private fun steepest(x: Double, z: Double, a: Double, b: Double): Double {
        val d = hypot(a - x, b - z); val n = max(1, (d / 2).toInt()); var last = groundHeight(x, z); var m = 0.0
        for (i in 1..n) { val u = i / n.toDouble(); val y = groundHeight(x + (a - x) * u, z + (b - z) * u); m = max(m, abs(y - last) / (d / n)); last = y }
        return m
    }
    private fun aim(s: Simulation): Boolean {
        for (d in AHEAD) for (q in ASIDE) {
            val h = s.heading + q; val x = s.x - sin(h) * d; val z = s.z - cos(h) * d
            if (PowerUpPlace.open(s, x, z) && steepest(s.x, s.z, x, z) < 1.0) { s.foLeapX1 = x; s.foLeapZ1 = z; return true }
        }
        return false
    }
}
