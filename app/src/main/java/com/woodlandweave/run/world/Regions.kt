/*
 * Woodland Weave Run - world/Regions.kt
 * A course that goes through several lands (8.1.0: Nomad). Each land has its own look and its own country from a knot of the line on; round a border the one goes over into the other. How much of
 * each land there is at a place is kept twice: along the line (for whoever rides there: the air, the hour, the leaves), and as a coarse map (for the ground: its shape, its colours, what grows on it).
 */
package com.woodlandweave.run.world

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** From knot [from] on the way goes through a land of its own: how it looks, and how the country lies there. */
class RegionSpec(val from: Double, val look: LookSpec, val country: CountrySpec)

class Regions(val list: List<RegionSpec>, private val line: Line, t: Terrain) {
    val n = list.size
    private val at = DoubleArray(n) { if (it == 0) -1e9 else line.s[line.atKnot(list[it].from)] }
    /** The hours are those of the middles of the lands; in between the day goes on evenly. */
    private val mid = DoubleArray(n) { val a = if (it == 0) 0.0 else at[it]; val b = if (it == n - 1) line.length else at[it + 1]; if (it == 0) 0.0 else if (it == n - 1) b else (a + b) / 2 }

    /** How much of land [i] there is on the line [s] m along it. */
    fun share(i: Int, s: Double) = (if (i == 0) 1.0 else ramp(at[i] - BORDER, at[i] + BORDER, s)) - (if (i == n - 1) 0.0 else ramp(at[i + 1] - BORDER, at[i + 1] + BORDER, s))
    /** The land that lies on the line there, and the one its border is nearest to. */
    fun of(s: Double): Int { var k = 0; while (k < n - 1 && s >= at[k + 1]) k++; return k }
    fun beside(s: Double): Int { val k = of(s); return if (k == 0) 1 else if (k == n - 1) n - 2 else if (s - at[k] < at[k + 1] - s) k - 1 else k + 1 }
    fun begins(i: Int) = max(0.0, at[i])

    private val kept = arrayOfNulls<LookSpec>(1); private var keptAt = Double.NaN
    /** How it looks [s] m along the line: a new one only every few metres. */
    fun look(s: Double): LookSpec {
        val q = floor(s / 6.0) * 6.0; kept[0]?.let { if (keptAt == q) return it }
        val k = of(q); val a = list[k].look; val o = beside(q); val b = list[o].look; val w = share(o, q); var h = 0
        while (h < n - 1 && q > mid[h + 1]) h++
        val hour = if (h >= n - 1) list[n - 1].look.hour else mix(list[h].look.hour, list[h + 1].look.hour, ((q - mid[h]) / (mid[h + 1] - mid[h])).coerceIn(0.0, 1.0))
        return mixed(a, b, w, hour).also { kept[0] = it; keptAt = q }
    }

    // ---- the map: every [CELL] m the shares of all lands, eight at the most, as bytes ----
    val x0 = t.x0; val z0 = t.z0; val nx = ((t.nx - 1) * Terrain.STEP / CELL).toInt() + 1; val nz = ((t.nz - 1) * Terrain.STEP / CELL).toInt() + 1
    val map = Array(2) { ByteArray(nx * nz * 4) }
    init {
        val pick = (0 until line.n step 15).toList(); val m = pick.size; val px = DoubleArray(m) { line.x[pick[it]] }; val pz = DoubleArray(m) { line.z[pick[it]] }; val sh = Array(n) { i -> DoubleArray(m) { share(i, line.s[pick[it]]) } }; val acc = DoubleArray(n)
        for (j in 0 until nz) for (i in 0 until nx) {
            // (the border between two arms of the way is no straight line)
            val gx = x0 + i * CELL; val gz = z0 + j * CELL; val x = gx + 46 * Noise.fbm(gx / 130, gz / 130, 907, 3); val z = gz + 46 * Noise.fbm(gx / 130 + 9, gz / 130, 908, 3); acc.fill(0.0); var sum = 0.0
            for (k in 0 until m) { val dx = px[k] - x; val dz = pz[k] - z; val d = dx * dx + dz * dz + 900; val g = 1 / (d * d * d); sum += g; for (r in 0 until n) if (sh[r][k] > 0) acc[r] += g * sh[r][k] }
            for (r in 0 until n) map[r / 4][(j * nx + i) * 4 + r % 4] = (acc[r] / sum * 255 + .5).toInt().toByte()
        }
    }
    /** The shares of the lands at (x, z), into [out]. */
    fun at(x: Double, z: Double, out: DoubleArray) {
        val a = ((x - x0) / CELL).coerceIn(0.0, nx - 1.001); val b = ((z - z0) / CELL).coerceIn(0.0, nz - 1.001); val i = a.toInt(); val j = b.toInt(); val fx = a - i; val fz = b - j; var sum = 0.0
        for (r in 0 until n) { val m = map[r / 4]; val o = r % 4; fun v(p: Int, q: Int) = (m[((j + q) * nx + i + p) * 4 + o].toInt() and 255).toDouble()
            out[r] = (v(0, 0) * (1 - fx) + v(1, 0) * fx) * (1 - fz) + (v(0, 1) * (1 - fx) + v(1, 1) * fx) * fz; sum += out[r] }
        for (r in 0 until n) out[r] /= max(sum, 1e-6)
    }
    /** The land there is most of at (x, z). */
    fun most(x: Double, z: Double, w: DoubleArray): Int { at(x, z, w); var b = 0; for (r in 1 until n) if (w[r] > w[b]) b = r; return b }

    companion object {
        /** The map's step (m), and how far (m) before and behind a border the one land goes over into the other. */
        const val CELL = 16.0; const val BORDER = 150.0
        /** The snow line (m) of a land without snow: over everything, but not so far that a border would be all snow or none. */
        const val NO_SNOW = 420.0
        /** How it looks between two lands: [w] of [b], the rest [a]. */
        private fun hue(a: Int, b: Int, w: Double): Int { var o = 0; for (c in 0..2) { val i = c * 8; o = o or (mix((a shr i and 255).toDouble(), (b shr i and 255).toDouble(), w) + .5).toInt().shl(i) }; return o }
        fun mixed(a: LookSpec, b: LookSpec, w: Double, hour: Double) = LookSpec(a.soil, hue(a.ground, b.ground, w), hue(a.growth, b.growth, w), hue(a.path, b.path, w), hue(a.rock, b.rock, w), hue(a.rockDark, b.rockDark, w),
        hue(a.sky, b.sky, w), hue(a.horizon, b.horizon, w), mix(a.fogNear, b.fogNear, w), mix(a.fogFar, b.fogFar, w), hue(a.sun, b.sun, w), hue(a.crystal, b.crystal, w), hue(a.leaf, b.leaf, w), hour,
        mix(a.trees, b.trees, w), mix(a.treesOn, b.treesOn, w), mix(min(a.snow, NO_SNOW), min(b.snow, NO_SNOW), w), mix(a.boulders, b.boulders, w), a.soilScale)
    }
}
