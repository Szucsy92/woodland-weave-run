/*
 * Woodland Weave Run - sim/DayDive.kt
 * Through a day gate, seen from behind the runner's own orb (6.3.0). The orb leaps into the ring and is gone through the ground; the eye comes after it, and as the eye itself goes through, the world
 * switches over and the lens kicks. On the other side the orb is still right before the eye: it comes up out of the ground, over, and runs on, with the eye behind it all the time.
 *  - The way: from the ring's edge in a bow into its middle ([DIVE_IN] s); on in the other world, which hangs below the ground upside down, till the eye is through as well ([DIVE_LAG] s); then up, over
 *    and down onto its way ([DIVE_OUT] s). The other world is this one turned over about the ring's middle, so "on and down" becomes "back and up": he runs out the way he came.
 *  - From within (the Eyes view) the gate is what it always was (stepDive in Simulation.kt).
 * Pure Kotlin: DayDiveTest goes through it from every side.
 */
package com.woodlandweave.run.sim

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

const val DIVE_IN = 0.42
const val DIVE_LAG = 0.34
const val DIVE_OUT = 0.62
/** The eye goes through, and the world switches over, this long after the start (s); and all of it is over. */
const val DIVE_THROUGH = DIVE_IN + DIVE_LAG
const val DIVE_ALL = DIVE_THROUGH + DIVE_OUT
/** How fast the orb goes through the ground (m/s), and how fast it still goes ahead there. */
private const val FALL = 12.0
private const val DRIFT = 2.0
/** How far from the ring's middle he is on his way again (m): just outside the ring. */
private const val LAND = 5.2

private fun hermite(a: Double, va: Double, b: Double, vb: Double, t: Double, over: Double): Double {
    val s = (t / over).coerceIn(0.0, 1.0); val q = s * s; val c = q * s
    return (2 * c - 3 * q + 1) * a + (c - 2 * q + s) * over * va + (-2 * c + 3 * q) * b + (c - q) * over * vb
}

/** How high the orb's middle is over the ground of the ring [t] s into the gate; below 0: under it, in the other world. From [DIVE_THROUGH] on that world is the world, and it is over its ground. */
fun diveHeight(t: Double): Double {
    if (t < DIVE_IN) { val c = (-FALL * DIVE_IN + RUNNER_ORB_HIGH) / (DIVE_IN * DIVE_IN); val b = -FALL - 2 * c * DIVE_IN; return RUNNER_ORB_HIGH + b * t + c * t * t }
    val h = hermite(0.0, FALL, RUNNER_ORB_HIGH, 0.0, t - DIVE_IN, DIVE_ALL - DIVE_IN)
    return if (t < DIVE_THROUGH) -h else h
}

/** One step of it. The heading turns once, by half a turn, as the eye goes through. */
internal fun stepDiveBehind(s: Simulation, dt: Double) {
    s.dive += dt; if (s.diveKick >= 0) { s.diveKick += dt; if (s.diveKick >= GATE_KICK_TIME) s.diveKick = -1.0 }
    val t = min(DIVE_ALL, s.dive)
    if (!s.diveFlipped && t >= DIVE_THROUGH) {
        s.diveFlipped = true; if (surviveOn(s)) s.surviveDay = !s.surviveDay else s.daySide += 1
        s.heading = s.diveH0 + PI; s.diveKick = 0.0
    }
    val fx = -sin(s.heading); val fz = -cos(s.heading)
    if (t < DIVE_IN) {
        s.x = hermite(s.diveX0, fx * s.divePace, s.diveGX, fx * DRIFT, t, DIVE_IN); s.z = hermite(s.diveZ0, fz * s.divePace, s.diveGZ, fz * DRIFT, t, DIVE_IN)
    } else { val a = hermite(0.0, DRIFT, LAND, s.divePace, t - DIVE_IN, DIVE_ALL - DIVE_IN); s.x = s.diveGX + fx * a; s.z = s.diveGZ + fz * a }
    if (s.dive >= DIVE_ALL) { s.dive = -1.0; s.diveBehind = false; s.pushX = 0.0; s.pushZ = 0.0 }
}

/** The orb bends like something seen through a lens as it goes through the ground: how strong that lens is, [t] s into the gate (-1..1; it swings and dies out, and is gone soon after the eye is through too). */
fun diveLens(t: Double): Double {
    if (t < DIVE_IN - .09 || t >= DIVE_THROUGH + .2) return 0.0
    val u = t - DIVE_IN; val k = if (u < 0) { val q = 1 + u / .09; q * q * (3 - 2 * q) } else exp(-u * 2.4) * cos(u * 11)
    return k * (1 - ((t - DIVE_THROUGH) / .2).coerceIn(0.0, 1.0))
}
