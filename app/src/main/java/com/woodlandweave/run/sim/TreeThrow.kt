/*
 * Woodland Weave Run - sim/TreeThrow.kt
 * How the shockwave throws a trunk or a rock away (6.4.0). The way is fixed at the moment the wave takes it: away from where he ran then, whatever way he turns afterwards. And it goes where the
 * ground lets it: up a hill it flies up along it and does not tip over into it, down a hill it goes down with it. (Until 6.3.0 it flew level, along wherever he looked just then: up a hill into the
 * ground, and the flying trees turned about with him.)
 * Pure Kotlin: TreeThrowTest throws them all over the hills.
 */
package com.woodlandweave.run.sim

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The flight of one: [fx], [fz] the way it goes (level, length 1), [far] how far (m), [rise] how steep (m up for each m on), [tip] how far over it goes (rad), [lift] how high over that line. */
class TreeThrow(val fx: Double, val fz: Double, val far: Double, val rise: Double, val tip: Double, val lift: Double) {
    /** Where its foot is [k] (0..1) of the way through, from where it stood: x, y, z; how far it is tipped over (rad); its size (1..0). */
    fun at(k: Double, out: DoubleArray) {
        val d = k.pow(1.4) * far
        out[0] = fx * d; out[2] = fz * d
        out[1] = rise * d + sin(min(1.0, k * 2.6) * PI * .5) * lift * min(1.0, k * 1.8)
        out[3] = min(1.0, k * 1.8) * tip
        val u = ((k - .8) / .2).coerceIn(0.0, 1.0); out[4] = 1 - u * u * (3 - 2 * u)
    }
}

private val THROW_AT = doubleArrayOf(3.0, 6.0, 10.0, 15.0, 20.0, 26.0, 33.0, 41.0, 50.0, 60.0)
/** The steepest it is thrown up (m for each m): up a cliff it is not. */
private const val THROW_STEEP = 1.9

/** The throw of what stands at ([x], [z]) by the wave of a runner at ([sx], [sz]) who runs along [heading]. [free]: so far (m) there is room for it along a way (a cave's pillar: to the wall). */
fun treeThrow(id: String, x: Double, z: Double, sx: Double, sz: Double, heading: Double, ground: (Double, Double) -> Double, free: (Double, Double) -> Double = { _, _ -> 99.0 }): TreeThrow {
    val seed = id.length * 31 + id.last().code
    val lat = (x - sx) * cos(heading) - (z - sz) * sin(heading); val side = (lat / 9).coerceIn(-1.0, 1.0) * .3   // (straight on, and a little aside)
    var fx = -sin(heading) + cos(heading) * side; var fz = -cos(heading) - sin(heading) * side; val l = hypot(fx, fz); fx /= l; fz /= l
    // The line that just clears all the ground ahead: along a slope up and down, over a crest and not into it.
    val g0 = ground(x, z); var rise = -9.0
    val room = free(fx, fz); for (d in THROW_AT) if (d <= max(room, THROW_AT[0])) rise = max(rise, (ground(x + fx * d, z + fz * d) - g0) / d)
    rise = min(rise, THROW_STEEP)
    // (lying in the air it points up along that line at the least, so its top does not go into the hill)
    val tip = min(.7 + hash(seed, 9, 406) * .7 + max(0.0, -atan(rise)) * .6, PI / 2 - atan(rise) - .16)
    return TreeThrow(fx, fz, min(room, l * (34 + hash(seed, 7, 404) * 16)), rise, max(.12, tip), 1.6 + hash(seed, 8, 405) * 2.2)
}
