/*
 * Woodland Weave Run - world/Volcano.kt
 * The volcano of the wilds (5.5.0): a cone in the ash land south-east of the start, with a lake of lava in its mouth and a level rim one can run round. Its broad shape is baked with the rest
 * of the world (tests' WildsBaker); what is finer than the bake's 8 m is made here, on the grid that is drawn: the rivers that break out of its flank and run down into their pools (now and
 * then under a crust one can cross by), the pools, and how far it is from anywhere to the nearest lava. The Follow orb keeps to its shores; the runner can get into it (5.8.0), and it burns him (sim/Harm.kt).
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Volcano {
    /** Its middle, the radius of its rim's inner edge, how high the rim is and how high the lava stands under it, how far the cone goes (m). */
    const val X = 1288.0; const val Z = 1328.0; const val RIM = 82.0; const val HIGH = 96.0; const val DEEP = 13.0; const val FOOT = 430.0
    /** How far from the middle its own grid goes, each way (m). */
    const val REACH = 512.0
    /** Nearer to lava than this (m) the Follow orb does not come. */
    const val SHORE_ORB = 0.9
    /** Sea level of the cone: what the land is brought to under it. */
    const val BASE = 8.0

    /** The cone's height [d] m from the middle in the direction [a] (rad); the baker lays it on the land. */
    fun cone(d0: Double, a: Double): Double {
        val d = d0 * (1 + .07 * Noise.fbm(cos(a) * 1.7 + 9, sin(a) * 1.7 + 4, 733, 2) * ramp(70.0, 160.0, d0))
        if (d >= RIM + 20) return HIGH * (1 - (d - RIM - 20) / (FOOT - RIM - 20)).coerceIn(0.0, 1.0).pow(1.75)
        return HIGH - (DEEP + 5) * ramp(RIM, RIM - 22, d)
    }

    /** The spurs of its flank (deg, m from the middle): ridges of old lava that run down it, each with a cave through it from side to side. */
    private val spurs = listOf(140.0 to 236.0, 262.0 to 250.0, 18.0 to 242.0)
    /** How much higher a spur makes the land at (x, z); the baker lays them on the cone. */
    fun spur(x: Double, z: Double): Double {
        var y = 0.0
        for (s in spurs) { val a = s.first * PI / 180; val ox = x - X; val oz = z - Z; val along = ox * cos(a) + oz * sin(a) - s.second; val across = -ox * sin(a) + oz * cos(a)
            y = max(y, 27 * kotlin.math.exp(-(across / 44).pow(2) - (along / 92).pow(4))) }
        return y
    }

    /** The rivers, as angle (deg) and distance (m) from the middle; and where (by distance) each has a crust over it. */
    private val ways = listOf(
        listOf(200.0 to 108.0, 203.0 to 150.0, 196.0 to 205.0, 204.0 to 265.0, 197.0 to 325.0, 203.0 to 392.0),
        listOf(78.0 to 110.0, 74.0 to 155.0, 83.0 to 215.0, 76.0 to 270.0, 84.0 to 335.0, 80.0 to 400.0),
        listOf(318.0 to 107.0, 322.0 to 160.0, 314.0 to 220.0, 319.0 to 285.0, 312.0 to 350.0))
    private val crusts = listOf(listOf(158.0 to 178.0, 288.0 to 310.0), listOf(180.0 to 200.0, 300.0 to 322.0), listOf(150.0 to 170.0, 252.0 to 274.0))
    private fun place(w: Pair<Double, Double>) = X + cos(w.first * PI / 180) * w.second to Z + sin(w.first * PI / 180) * w.second
    /** Points along every river, for the baker (no cave is dug by them). */
    val course: List<Pair<Double, Double>> get() = ways.flatMap { w -> w.map { place(it) } }

    class Built(val terrain: Terrain, val field: LavaField, private val gap: FloatArray) {
        /** How far (m) it is from (x, z) to the nearest lava; less than 0 over it. */
        fun gap(x: Double, z: Double): Double {
            val t = terrain; val a = ((x - t.x0) / Terrain.STEP).coerceIn(0.0, t.nx - 1.001); val b = ((z - t.z0) / Terrain.STEP).coerceIn(0.0, t.nz - 1.001); val i = a.toInt(); val j = b.toInt(); val fx = a - i; val fz = b - j; val k = j * t.nx + i
            return (gap[k] * (1 - fx) + gap[k + 1] * fx) * (1 - fz) + (gap[k + t.nx] * (1 - fx) + gap[k + t.nx + 1] * fx) * fz
        }
    }
    val built: Built by lazy { build() }

    private fun build(): Built {
        val n = (2 * REACH / Terrain.STEP).toInt() + 1; val t = Terrain(X - REACH, Z - REACH, n, n); val h = t.h
        for (j in 0 until n) for (i in 0 until n) { val x = t.x0 + i * Terrain.STEP; val z = t.z0 + j * Terrain.STEP; val d = hypot(x - X, z - Z)
            // (folds of old lava down the flank)
            h[j * n + i] = (Wilds.land(x, z) + Wilds.bumps(x, z) + 1.5 * Noise.fbm(x / 26, z / 26, 741, 3) * ramp(FOOT + 40, FOOT - 60, d) * ramp(RIM - 4, RIM + 30, d)).toFloat() }
        fun at(x: Double, z: Double) = t.height(x, z)
        val runs = ArrayList<LavaRun>(); val pools = ArrayList<DoubleArray>()
        for ((k, w) in ways.withIndex()) {
            // the pool it ends in: a bowl a little lower than the land round it
            val e = place(w.last()); var low = 1e9; for (q in 0 until 24) low = min(low, at(e.first + cos(q * PI / 12) * 24, e.second + sin(q * PI / 12) * 24)); val y = low - .7
            for (j in 0 until n) for (i in 0 until n) { val x = t.x0 + i * Terrain.STEP; val z = t.z0 + j * Terrain.STEP; val d = hypot(x - e.first, z - e.second) + 3 * Noise.fbm(x / 11, z / 11, 751 + k, 2); if (d < 24) h[j * n + i] = min(h[j * n + i].toDouble(), mix(y - 2.6, h[j * n + i].toDouble(), ramp(13.0, 24.0, d))).toFloat()
                if (d in 19.0..52.0) h[j * n + i] = max(h[j * n + i].toDouble(), y + .9 * ramp(19.0, 23.0, d) - 9 * ramp(27.0, 52.0, d)).toFloat() }   // (and a low bank round it where the land falls away)
            pools += doubleArrayOf(e.first, e.second, y, 34.0)
            // the river: its bed is cut, and where the crust lies over it the land is put back
            val whole = h.copyOf(); val p = w.map { place(it) }
            val run = LavaBuilder.river(RiverSpec(p, 3.2, at(p[0].first, p[0].second) - 2.2, y + .1), t, h, 760 + k); val m = run.x.size
            val shut = BooleanArray(m) { i -> val d = hypot(run.x[i] - X, run.z[i] - Z); crusts[k].any { d > it.first && d < it.second } }
            for (j in 0 until n) for (i in 0 until n) { val c = j * n + i; if (h[c] == whole[c]) continue; val x = t.x0 + i * Terrain.STEP; val z = t.z0 + j * Terrain.STEP
                var best = 0; var bd = 1e18; for (q in 0 until m) { val d = (run.x[q] - x) * (run.x[q] - x) + (run.z[q] - z) * (run.z[q] - z); if (d < bd) { bd = d; best = q } }; if (shut[best]) h[c] = whole[c] }
            var a = 0; while (a < m) { if (shut[a]) { a++; continue }; var b = a; while (b + 1 < m && !shut[b + 1]) b++
                // (its ends reach a little way in under the crust)
                val lo = max(0, a - 2); val hi = min(m - 1, b + 2); if (hi - lo > 2) runs += LavaRun(run.x.copyOfRange(lo, hi + 1), run.z.copyOfRange(lo, hi + 1), run.y.copyOfRange(lo, hi + 1), run.half); a = b + 1 }
        }
        val f = LavaBuilder.wild(t, doubleArrayOf(X, Z, at(X + RIM + 9, Z) - DEEP, RIM + 4), pools, runs)
        t.low = h.min().toDouble(); t.high = h.max().toDouble()
        return Built(t, f, LavaBuilder.gaps(f, t))
    }

    /** The lava as round outlines (x, z, radius) along its shores, their edge [BANK] m outside it: for who wants to see it coming (the Follow orb). */
    val rim: List<DoubleArray> by lazy {
        val b = built; val t = b.terrain; val out = ArrayList<DoubleArray>()
        for (j in 0 until t.nz) for (i in 0 until t.nx) { val x = t.x0 + i * Terrain.STEP; val z = t.z0 + j * Terrain.STEP; val g = b.gap(x, z); if (g < -1.9 && g > -3.3) out += doubleArrayOf(x, z, BANK - g) }   // (from inside, so that each of them pushes to the shore and none further in)
        out
    }
    const val BANK = 0.8

    fun near(x: Double, z: Double, more: Double = 0.0) = abs(Wilds.near(x - X)) < REACH - 4 + more && abs(Wilds.near(z - Z)) < REACH - 4 + more
    /** The ground's height at (x, z), which is near it ([near]). */
    fun floor(x: Double, z: Double) = built.terrain.height(X + Wilds.near(x - X), Z + Wilds.near(z - Z))
    /** How far (x, z) is from lava (m), 99 where there is none about. */
    fun gap(x: Double, z: Double): Double = if (!near(x, z)) 99.0 else built.gap(X + Wilds.near(x - X), Z + Wilds.near(z - Z))
    /** The height of the lava at (x, z), NaN where there is none. */
    fun level(x: Double, z: Double): Double { if (!near(x, z)) return Double.NaN; val y = built.field.at(X + Wilds.near(x - X), Z + Wilds.near(z - Z)); return if (y < -1e5) Double.NaN else y }
    /** The way off the lava at (x, z), as a unit vector in [out]. */
    fun off(x: Double, z: Double, out: DoubleArray) { val e = 2.0; val a = gap(x + e, z) - gap(x - e, z); val b = gap(x, z + e) - gap(x, z - e); val l = sqrt(a * a + b * b).coerceAtLeast(1e-6); out[0] = a / l; out[1] = b / l }
    /** Whether something may stand at (x, z): not by the lava, and on the rim only here and there (one is to see down into the lake). */
    fun open(x: Double, z: Double): Boolean = !near(x, z) || gap(x, z) > 5.5 && (hypot(Wilds.near(x - X), Wilds.near(z - Z)) > RIM + 24 || Noise.dice(floor(x * 3).toInt(), floor(z * 3).toInt(), 93) < .22)
    fun shiftX(atX: Double) = Wilds.SIZE * Math.rint((atX - X) / Wilds.SIZE)
    fun shiftZ(atZ: Double) = Wilds.SIZE * Math.rint((atZ - Z) / Wilds.SIZE)
}
