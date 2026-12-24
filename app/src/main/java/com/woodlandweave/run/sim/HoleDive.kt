/*
 * Woodland Weave Run - sim/HoleDive.kt
 * Into a black hole, seen from behind the runner's own orb (6.4.0). The hole takes the orb first: it bends and draws out as it comes near and is gone in the black; the eye comes after it, and as the eye
 * itself goes in, the hole begins, with the flash and the lens it always had. In the hole the orb is before the eye again, all through it and out of it.
 * From within (the Eyes view) he is in the hole at once, as before (enterHole in Simulation.kt).
 * Pure Kotlin: HoleDiveTest goes in from every side.
 */
package com.woodlandweave.run.sim

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** From the orb's taking to the eye's going in (s); and how long the orb then takes to come down from the hole's middle onto his way. */
const val HOLE_IN = 0.40
const val HOLE_SINK = 0.55
/** So near the hole's middle (m) the eye goes in: all it sees is black then. */
const val HOLE_EYE = 2.5
/** From this far (m) the hole begins to bend the orb. */
private const val HOLE_BEND = 7.0

private fun ease(v: Double): Double { val u = v.coerceIn(0.0, 1.0); return u * u * (3 - 2 * u) }

/** The hole has the orb: into its middle, quickly. True when the eye is in as well. */
internal fun stepHoleIn(s: Simulation, dt: Double): Boolean {
    s.holeIn += dt; val u = min(1.0, s.holeIn / (HOLE_IN * .62)); val e = u * (2 - u)
    s.x = s.holeX0 + (s.holeX - s.holeX0) * e; s.z = s.holeZ0 + (s.holeZ - s.holeZ0) * e; s.pushX = 0.0; s.pushZ = 0.0
    return s.holeIn >= HOLE_IN
}

/** How high the orb's middle is over the ground: up into the hole's middle, and in the hole down again onto his way. */
fun holeHeight(s: Simulation): Double = when {
    s.holeIn >= 0 -> RUNNER_ORB_HIGH + (HOLE_HEIGHT - RUNNER_ORB_HIGH) * ease(s.holeIn / (HOLE_IN * .62))
    s.warpBehind && s.warp in 0.0..HOLE_SINK -> HOLE_HEIGHT + (RUNNER_ORB_HIGH - HOLE_HEIGHT) * ease(s.warp / HOLE_SINK)
    else -> RUNNER_ORB_HIGH
}

/** The orb is in the black and not to be seen. */
fun holeSwallowed(s: Simulation) = s.holeIn >= HOLE_IN * .6

/** 0..1: how strongly the nearest hole bends the orb. */
fun holeBend(s: Simulation): Double {
    if (s.mode != GameMode.FREEROAM || s.warp >= 0 || s.warpOut >= 0) return 0.0
    if (s.holeIn >= 0) return 1 - ease((s.holeIn / HOLE_IN - .4) / .2)
    var d = HOLE_BEND; for (h in holesAround(s.x, s.z)) d = min(d, hypot(h.x - s.x, h.z - s.z))
    return ease((HOLE_BEND - d) / (HOLE_BEND - HOLE_CORE))
}

/** The lens round the orb there (-1..1): it grows with the pull and swings a little. */
fun holeLens(s: Simulation): Double { val k = holeBend(s); return if (k <= 0) 0.0 else k * (.78 + .22 * sin(s.elapsed * 11) * cos(s.elapsed * 3)) }

/**
 * The lens round the orb as it goes through a survive gate before the eye does (-1..1): it bends as it touches the ring's plane and quivers out behind it. Once the eye is through ([Simulation.lastGate]) the
 * whole picture has its own kick. ([ex], [ez]): the eye.
 */
fun gateLens(s: Simulation, gates: List<Gate>, ex: Double, ez: Double): Double {
    if (s.mode != GameMode.FREEROAM || s.warp >= 0 || s.dive >= 0) return 0.0
    for (g in gates) {
        val nx = sin(g.angle); val nz = cos(g.angle); val n = (s.x - g.x) * nx + (s.z - g.z) * nz; val m = (ex - g.x) * nx + (ez - g.z) * nz
        if (g.id == s.lastGate || n * m > 0 && n * n > 1.0 || kotlin.math.abs((s.x - g.x) * nz - (s.z - g.z) * nx) > GATE_HALF) continue
        val d = if (m > 0) -n else n   // (m past the ring, for the orb)
        if (d < -.9 || d > 9) continue
        return if (d < 0) ease(1 + d / .9) else kotlin.math.exp(-d * .42) * cos(d * 1.9)
    }
    return 0.0
}
