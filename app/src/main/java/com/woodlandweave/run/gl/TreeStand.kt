/*
 * Woodland Weave Run - gl/TreeStand.kt
 * How a tree stands: its species, its girth, its turn, its lean, how deep it is seated. One place for it, because a tree is drawn in two ways, whole when it is near
 * (GameRenderer) and of a few faces when it is far (CourseRenderer), and the two have to stand in exactly the same spot in exactly the same pose: then the one can
 * dissolve into the other and nothing moves, sinks or changes its shape.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.sim.hash
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

object TreeStand {
    const val SHAPES = 4
    /** The trunk's radius at the ground by species, for a girth of 1: what one runs into (sim/Simulation.kt, treeCollisionRadii). */
    private val FOOT = doubleArrayOf(0.827, 0.485, 0.914)
    val GIRTH = doubleArrayOf(.8, .9, 1.15)

    private fun h(x: Double, z: Double, salt: Int) = hash(floor(x).toInt(), floor(z).toInt(), salt)
    fun species(x: Double, z: Double) = floor(h(x, z, 200) * 3).toInt().coerceIn(0, 2)
    fun shape(x: Double, z: Double) = floor(h(x, z, 300) * SHAPES).toInt().coerceIn(0, SHAPES - 1)

    /** How far a stem is stretched for a crown stretched by [high]: its foot stays at the ground (1.1 m up in the mesh), its end (some 18.7 m up) goes where the crown's top goes. */
    fun stemHeight(high: Double) = (18.7 * high - 1.1) / 17.6

    /**
     * The same for the wood of the running modes: the tree sinks by its slope, so the downhill root tips are seated in the soil. The stem is as high as its crown needs it
     * (7.5.0; until then it kept its own height whatever the crown's size, and the top of a big tree floated over it), with its root flare still at the ground.
     */
    fun composeWood(m: FloatArray, x: Double, z: Double, scale: Double, ground: (Double, Double) -> Double) {
        val gy = ground(x, z)
        val slopeX = (ground(x + .5, z) - gy) / .5; val slopeZ = (ground(x, z + .5) - gy) / .5
        val sink = minOf(2.4, kotlin.math.hypot(slopeX, slopeZ) * 1.5 * scale)
        val base = gy - 1.1 - sink
        val sp = species(x, z); val girth = GIRTH[sp] * scale
        val lean = if (sp == 2) .03 else .015; val dir = h(x, z, 201) * PI * 2
        val lx = cos(dir) * lean; val lz = sin(dir) * lean; val yaw = h(x, z, 5) * 6
        // No two trees are scaled alike: the trunk and roots are oval (random width and depth, turned by the yaw), a little taller or shorter.
        val high = scale * (.86 + h(x, z, 314) * .30); val stem = stemHeight(high)
        Mat.compose(m, 0, x, base + 1.1 * (1 - stem), z, lx, yaw, lz, Mat.XYZ, girth * (.86 + h(x, z, 310) * .30), stem, girth * (.86 + h(x, z, 311) * .30))
        Mat.compose(m, 16, x, gy + .05, z, 0.0, 0.0, 0.0, Mat.XYZ, 3.4 * scale, 1.0, 3.4 * scale)
        val wide = scale * (.88 + h(x, z, 313) * .26)
        Mat.compose(m, 32, x, base, z, lx, yaw, lz, Mat.XYZ, wide, high, wide)
    }

    /**
     * One part's matrix ([m] at [at]) moved by [by], as a wave throws it: [out]. Its fourth row is no part of the place: it is carried over as it is ([mark]). (Taken along in the product, as from 8.0.0 to 8.0.3,
     * a stone's mark multiplied the way it had flown into its height: every stone a wave hit shot up as a striped trunk.)
     */
    fun carry(out: FloatArray, by: FloatArray, m: FloatArray, at: Int) {
        for (c in 0..3) { for (r in 0..2) out[c * 4 + r] = by[r] * m[at + c * 4] + by[4 + r] * m[at + c * 4 + 1] + by[8 + r] * m[at + c * 4 + 2] + (if (c == 3) by[12 + r] else 0f); out[c * 4 + 3] = m[at + c * 4 + 3] }
    }

    /** What a stone's matrix carries in the corner that is always 0 (gl/Signs.kt): the land whose signs it has (1..8), and behind the point which cut of the pattern is its own. That was asked of its place in the shader: thrown by a wave it changed at every metre (8.0.4). */
    fun mark(land: Int, x: Double, z: Double): Float = land + 1f + (.02 + .94 * h(x, z, 333)).toFloat()

    /** A standing stone in a tree's place, as thick at the ground as the trunk would be ([high] m of it over the ground): its matrix at 0, its contact shadow at 16. */
    fun composeStone(m: FloatArray, x: Double, z: Double, scale: Double, high: Double, ground: (Double, Double) -> Double) {
        val gy = ground(x, z); val sp = species(x, z); val r = GIRTH[sp] * scale * FOOT[sp]
        // (its foot is in the ground all round, as wide as it is drawn; it was asked 1 m out only, and a broad one stood free on its lower side, 6.0.3)
        var low = gy; val out = maxOf(1.0, r * 1.45); for (k in 0 until 8) low = minOf(low, ground(x + out * cos(k * PI / 4), z + out * sin(k * PI / 4)))
        val dir = h(x, z, 201) * PI * 2; val lean = .02 + .06 * h(x, z, 202)
        Mat.compose(m, 0, x, low - .5, z, cos(dir) * lean, h(x, z, 5) * 6, sin(dir) * lean, Mat.XYZ, r * (.90 + h(x, z, 310) * .30), high + (gy - low) + .5, r * (.90 + h(x, z, 311) * .30))
        Mat.compose(m, 16, x, gy + .05, z, 0.0, 0.0, 0.0, Mat.XYZ, 2.6 * scale, 1.0, 2.6 * scale)
    }

    /**
     * Puts the tree at (x, z) into [m]: the body's matrix at [at], the crown's at [at] + 32 (and a flat one for its contact shadow between them, at + 16).
     * The body keeps its -1.1 m anchor and is seated on the lowest ground under its roots, so no root tip hangs in the air on a slope.
     */
    fun compose(m: FloatArray, at: Int, x: Double, z: Double, scale: Double, ground: (Double, Double) -> Double) {
        val gy = ground(x, z)
        val low = minOf(ground(x + scale, z), ground(x - scale, z), ground(x, z + scale), ground(x, z - scale))
        val base = gy - 1.1 - (gy - low + .06).coerceIn(0.0, .9)
        val sp = species(x, z); val girth = GIRTH[sp] * scale
        val lean = if (sp == 2) .03 else .015; val dir = h(x, z, 201) * PI * 2
        val lx = cos(dir) * lean; val lz = sin(dir) * lean; val yaw = h(x, z, 5) * 6
        // No two trees are scaled alike: the trunk and roots are oval (random width and depth, turned by the yaw), a little taller or shorter.
        // The stem is as high as its crown needs it (so no top floats over a stem that is too short), with its root flare still at the ground.
        val high = scale * (.86 + h(x, z, 314) * .30); val stem = stemHeight(high)
        Mat.compose(m, at, x, base + 1.1 * (1 - stem), z, lx, yaw, lz, Mat.XYZ, girth * (.86 + h(x, z, 310) * .30), stem, girth * (.86 + h(x, z, 311) * .30))
        Mat.compose(m, at + 16, x, gy + .05, z, 0.0, 0.0, 0.0, Mat.XYZ, 3.4 * scale, 1.0, 3.4 * scale)
        val wide = scale * (.88 + h(x, z, 313) * .26)
        Mat.compose(m, at + 32, x, base, z, lx, yaw, lz, Mat.XYZ, wide, high, wide)
    }
}
