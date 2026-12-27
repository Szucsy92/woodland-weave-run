/*
 * Woodland Weave Run - sim/MapFoot.kt
 * The ground under who stands on the map (sim/WorldMap.kt; 8.0.1). The map itself knows the land only as it is without its caves; whoever came down by one stood in its hill and saw the world from inside the
 * rock. Here is the ground as it is drawn: from above one comes to stand on a cave's hill, on foot one goes in by its mouth and stays between its walls; nobody stands in a trunk or a stone, and over
 * water and lava the eye is above them. Pure Kotlin (WorldMapTest).
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** [patch]: the piece of ground that is made there; [trees]: what stands round a place. */
class MapFoot(private val patch: () -> WildPatch?, private val trees: (Double, Double) -> List<Tree>) {
    /** He is on a cave's hill, not in it (only near one it says anything). */
    var top = true; private set
    private var here: NearCave? = null; private var at = -1; private val aside = DoubleArray(1)
    private fun find(x: Double, z: Double): Boolean {
        here = null; at = -1; val p = patch() ?: return false
        for (q in p.caves) { val i = q.cave.place(x - q.sx, z - q.sz, WildCave.COVER, aside); if (i >= 0) { here = q; at = i; return true } }
        return false
    }

    /** How high the ground is at (x, z). */
    fun height(x: Double, z: Double): Double {
        val t = patch()?.terrain; var y = if (t != null && t.inside(x, z)) t.height(x, z) else Wilds.floor(x, z)
        if (find(x, z)) { val q = here!!; val c = q.cave; if (c.roofed(at) && (top || abs(aside[0]) > c.built.line.half[at] + 3)) y = max(y, c.top(at, aside[0], x - q.sx, z - q.sz)) }
        Wilds.pondAt(x, z)?.let { y = max(y, it.level - .3) }; val hot = Volcano.level(x, z); return if (hot.isNaN()) y else max(y, hot)
    }
    /** How dark it is there: in a cave, not on it. */
    fun dark(x: Double, z: Double): Double = if (!top && find(x, z)) here!!.cave.built.line.dark[at] else 0.0

    /** From above to (x, z): where he comes to stand. */
    fun land(x: Double, z: Double): DoubleArray {
        top = true; val all = trees(x, z); val r0 = patch()?.caves ?: emptyList()
        // the rock's faces, round outlines all: on the hill where it breaks off; beside it the walls, the crystals and the banks
        fun free(a: Double, b: Double): Boolean {
            if (all.any { hypot(it.x - a, it.z - b) < it.outline.first + ROOM }) return false
            top = true; val on = find(a, b) && here!!.cave.roofed(at); if (!on) top = false
            for (q in r0) { val c = q.cave; val px = a - q.sx; val pz = b - q.sz; if (hypot(px - c.x, pz - c.z) > c.len / 2 + 110) continue
                fun hits(l: List<DoubleArray>, more: Double) = l.any { hypot(it[0] - px, it[1] - pz) < it[2] + more }
                if (if (on) hits(c.brink, 1.0) || hits(c.pit, 1.0) else hits(c.rim, 2.0) || hits(c.pit, 2.0) || hits(c.banks, 2.0)) return false }
            // (and no slope before his eyes)
            val y = height(a, b); for (k in 0 until 8) for (d in 2..5 step 3) { val h = height(a + cos(k * PI / 4) * d, b + sin(k * PI / 4) * d) - y; if (h > .45 * d || h < -1.4 * d) return false }
            return true
        }
        var r = 0.0; while (r < 60) { val n = if (r == 0.0) 1 else (4 + r).toInt(); for (k in 0 until n) { val a = 2 * PI * k / n + r; val px = x + cos(a) * r; val pz = z + sin(a) * r; if (free(px, pz)) return doubleArrayOf(px, pz) }; r += 1.5 }
        top = true; return clear(x, z)
    }
    /** On foot from (x0, z0) to (x, z): where he gets to. */
    fun go(x0: Double, z0: Double, x: Double, z: Double): DoubleArray {
        val n = (hypot(x - x0, z - z0) / .8).toInt() + 1; val dx = (x - x0) / n; val dz = (z - z0) / n; var px = x0; var pz = z0; var was = find(px, pz)
        for (k in 1..n) {
            px += dx; pz += dz; val on = find(px, pz)
            if (on) { val c = here!!.cave; val l = c.built.line; val open = !c.roofed(at)
                if (!was) top = !open && abs(aside[0]) > l.half[at] + WildCave.WALL else if (open && abs(aside[0]) < l.half[at] + WildCave.WALL) top = false
                val out = abs(aside[0]) - (l.half[at] - WALL)
                if (!top && !open && out > 0) { val h = hypot(l.tx[at], l.tz[at]); val s = if (aside[0] > 0) out else -out; px += l.tz[at] / h * s; pz -= l.tx[at] / h * s } }   // (along the wall)
            was = on
        }
        return clear(px, pz)
    }
    /** Out of what stands there, to the nearest side of it. */
    private fun clear(x: Double, z: Double): DoubleArray {
        val p = doubleArrayOf(x, z); val all = trees(x, z)
        for (turn in 0 until 12) { var worst = 0.0; var by: Tree? = null; for (t in all) { val gap = t.outline.first + ROOM - hypot(t.x - p[0], t.z - p[1]); if (gap > worst) { worst = gap; by = t } }
            val t = by ?: break; var ox = p[0] - t.x; var oz = p[1] - t.z; var l = hypot(ox, oz); if (l < .05) { ox = 1.0; oz = 0.0; l = 1.0 }; val a = turn * .35; val r = t.outline.first + ROOM + .02
            // (between several it goes a little round them, or it would be sent to and fro)
            val c = kotlin.math.cos(a); val s = kotlin.math.sin(a); p[0] = t.x + (ox * c - oz * s) / l * r; p[1] = t.z + (ox * s + oz * c) / l * r }
        return p
    }
    companion object { /** So far (m) the eye stays from bark and rock, and from a cave's wall. */ const val ROOM = 1.5; const val WALL = 1.6 }
}
