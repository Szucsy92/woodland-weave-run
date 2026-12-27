/*
 * Woodland Weave Run - sim/MapNames.kt
 * The names on the map (ui/MapUi.kt draws them): from afar every land's, in the middle of each of its larger pieces; nearer, what is to be seen there. Each belongs to its place in the world and goes
 * along with it; here is worked out where on the screen that is and how plainly it is to be read. Pure Kotlin (WorldMapTest).
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.SightKind
import com.woodlandweave.run.world.Sights
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** A name at its place in the world; [big]: a land's. */
class MapName(val text: String, val x: Double, val y: Double, val z: Double, val big: Boolean)

object MapNames {
    val all: List<MapName> by lazy { lands() + sights() }

    /** Where [n] is on the screen of [m] (u, v: heights of the screen from its middle, to the right and up) and, as the third, how plainly it is to be read (0: not at all). */
    fun at(m: WorldMap, n: MapName, out: V3): V3 {
        if (m.live) return out.set(0.0, 0.0, 0.0)
        val far = ((m.dist - 420) / 500).coerceIn(0.0, 1.0); val near = (1 - (m.dist - 620) / 500).coerceIn(0.0, 1.0) * ((m.dist - 30) / 60).coerceIn(0.0, 1.0)
        val a = if (n.big) far else near; if (a < .02) return out.set(0.0, 0.0, 0.0)
        m.project(n.x, n.y, n.z, out); if (out.z <= 1) return out.set(0.0, 0.0, 0.0)
        // (towards the edge of the world that is shown it goes, before it comes in again on the other side)
        val reach = if (n.big) 1750.0 else 900.0; val d = hypot(Wilds.near(n.x - m.x), Wilds.near(n.z - m.z)); return out.set(out.x, out.y, a * (1 - ((d - reach * .8) / (reach * .2)).coerceIn(0.0, 1.0)))
    }

    private fun sights() = Sights.all.mapNotNull { s -> val t = when (s.kind) { SightKind.CAVE -> "cave"; SightKind.FALL -> "waterfall"; SightKind.WATER -> "lake"; SightKind.CRATER -> "crater"; else -> null }; t?.let { MapName(it, s.x, Wilds.land(s.x, s.z) + 12, s.z, false) } }

    /** The places of a land that are farthest from any other land, the largest first; a second one only well away from the first. */
    private fun lands(): List<MapName> {
        val n = 64; val s = Wilds.SIZE / n; fun mid(i: Int): Double { return (i - n / 2 + .5) * s }
        val kind = IntArray(n * n) { Wilds.kind(mid(it % n), mid(it / n)) }; val out = ArrayList<MapName>()
        for (l in StartPlace.entries) { if (l.land < 0) continue
            val wide = IntArray(n * n) { k -> if (kind[k] != l.land) 0 else { var r = 1; while (r < 14 && (0 until 16).all { val a = it * PI / 8; kind[Math.floorMod(k / n + (sin(a) * r).roundToInt(), n) * n + Math.floorMod(k % n + (cos(a) * r).roundToInt(), n)] == l.land }) r++; r } }
            val mine = ArrayList<Pair<Double, Double>>()
            for (k in wide.indices.filter { wide[it] >= 3 }.sortedByDescending { wide[it] }) { val x = mid(k % n); val z = mid(k / n); if (mine.none { hypot(Wilds.near(it.first - x), Wilds.near(it.second - z)) < 900 }) mine += x to z }
            for (p in mine) out += MapName(l.label.uppercase(), p.first, Wilds.land(p.first, p.second) + 30, p.second, true)
        }
        return out
    }
}
