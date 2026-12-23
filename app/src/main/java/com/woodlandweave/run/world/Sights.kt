/*
 * Woodland Weave Run - world/Sights.kt
 * The sights of the wilds: the places worth going to. The Follow orb flees from one to the next (sim/Sightseeing.kt), and the black holes throw the runner out by them.
 *
 * They are found in the baked world itself, nothing is listed by hand: the caves (and those with water falling over a mouth), the waters, the summits and crests, and the
 * floors of the gorges. If the landscapes are baked anew, the sights are the new ones.
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class SightKind { CAVE, FALL, WATER, SUMMIT, GORGE, CRATER }

/** One sight, on the world's own square. [r]: how far round (x, z) it is (m); [cave]: which cave it is, or null; [land]: the land it lies in. */
class Sight(val number: Int, val kind: SightKind, val x: Double, val z: Double, val r: Double, val land: Int, val cave: WildCave? = null) {
    val name get() = "${kind.name.lowercase()}$number"
}

object Sights {
    private const val STEP = 2                 // the land is looked at every so many cells of the bake (16 m)
    private const val ALONE = 13               // a summit is the highest place within so many of these steps (208 m); a gorge's floor the lowest
    private const val RISE = 15.0              // ...and so much (m) over (under) the mean of the ring round it at RING m
    private const val RING = 112.0

    val all: List<Sight> by lazy { find() }

    private fun find(): List<Sight> {
        val out = ArrayList<Sight>()
        for (c in Wilds.caves) out += Sight(out.size, if (c.number % 2 == 0 && Wilds.kind(c.x, c.z) != Wilds.VOLCANIC) SightKind.FALL else SightKind.CAVE, c.x, c.z, c.len / 2, Wilds.kind(c.x, c.z), c)
        for (p in Wilds.ponds) out += Sight(out.size, SightKind.WATER, p.x, p.z, p.reach, Wilds.kind(p.x, p.z))
        out += Sight(out.size, SightKind.CRATER, Volcano.X, Volcano.Z, Volcano.RIM + 9, Wilds.VOLCANIC)   // (the volcano's mouth: one goes round on its rim)
        val m = Wilds.N / STEP; val d = Wilds.CELL * STEP
        fun at(i: Int) = (i - m / 2) * d
        val h = DoubleArray(m * m) { Wilds.land(at(it % m), at(it / m)) }
        for (j in 0 until m) for (i in 0 until m) {
            val y = h[j * m + i]; var high = true; var low = true
            search@ for (b in -ALONE..ALONE) for (a in -ALONE..ALONE) {
                if (a == 0 && b == 0 || a * a + b * b > ALONE * ALONE) continue
                val q = h[((j + b) and (m - 1)) * m + ((i + a) and (m - 1))]
                if (q >= y) high = false; if (q <= y) low = false
                if (!high && !low) break@search
            }
            if (!high && !low) continue
            val x = at(i); val z = at(j); val land = Wilds.kind(x, z)
            if (land == Wilds.WOOD || !Wilds.free(x, z) || hypot(x - Volcano.X, z - Volcano.Z) < 200 || low && Wilds.pondAt(x, z) != null) continue
            var ring = 0.0; for (k in 0 until 16) ring += Wilds.land(x + RING * cos(k * PI / 8), z + RING * sin(k * PI / 8)) / 16
            if (high && y - ring > RISE) out += Sight(out.size, SightKind.SUMMIT, x, z, 30.0, land)
            if (low && ring - y > RISE) out += Sight(out.size, SightKind.GORGE, x, z, 30.0, land)
        }
        return out
    }

    /** How far (x, z) is from [s] the shortest way round the world (m). */
    fun distance(s: Sight, x: Double, z: Double) = hypot(Wilds.near(s.x - x), Wilds.near(s.z - z))
}
