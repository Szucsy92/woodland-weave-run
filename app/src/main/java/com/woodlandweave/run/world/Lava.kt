/*
 * Woodland Weave Run - world/Lava.kt
 * The lava of a volcano (5.5.0). It comes from somewhere and goes somewhere: it stands in the crater and at the bottom of the chasms (a pool fills the ground up to its level, wherever
 * the ground is lower and joined to it), runs out of the crater through a breach and down the flank into a chasm (a river: it cuts its own bed, always downhill), and breaks out of a cave's
 * wall to run beside the way until it falls into the next pit (a stream). Where it is, is kept for every node of the ground: an orb that touches it is burnt; and how warm the rock is by it.
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the shader is told of a piece of lava (Solid.data's third number). */
object LavaKind { const val POOL = 0.0; const val FLOW = 1.0 }

class LavaField(private val t: Terrain) {
    /** The height of the lava over every node ([NONE] where there is none). */
    val level = FloatArray(t.nx * t.nz) { NONE }
    /** How warm the ground is by it, 0..1. */
    val heat = FloatArray(t.nx * t.nz)
    val solids = ArrayList<Solid>()
    /** Where it breaks out of a wall, or falls (for the glows and the sound). */
    val springs = ArrayList<Glow>()
    /** The middles of the pools: x, level, z, and how far each reaches (m). */
    val pools = ArrayList<DoubleArray>()

    /** The height of the lava at (x, z), [NONE] when there is none. */
    fun at(x: Double, z: Double): Double {
        val i = ((x - t.x0) / Terrain.STEP + .5).toInt(); val j = ((z - t.z0) / Terrain.STEP + .5).toInt()
        return if (i < 0 || j < 0 || i >= t.nx || j >= t.nz) NONE.toDouble() else level[j * t.nx + i].toDouble()
    }
    fun warm(x: Double, z: Double): Double { val i = ((x - t.x0) / Terrain.STEP + .5).toInt().coerceIn(0, t.nx - 1); val j = ((z - t.z0) / Terrain.STEP + .5).toInt().coerceIn(0, t.nz - 1); return heat[j * t.nx + i].toDouble() }

    companion object { const val NONE = -1e6f }
}

/** A river as it runs: its places every couple of metres, and the height of the lava at each. */
class LavaRun(val x: DoubleArray, val z: DoubleArray, val y: DoubleArray, val half: Double)

object LavaBuilder {
    private const val STEP = 2.5

    /** The way of a river over [bare]: a smooth line through its points, its level only ever falling; and its bed cut into the land. */
    fun river(r: RiverSpec, t: Terrain, bare: FloatArray, seed: Int): LavaRun {
        val p = r.points; val xs = ArrayList<Double>(); val zs = ArrayList<Double>()
        for (k in 0 until p.size - 1) {
            val a = p[max(0, k - 1)]; val b = p[k]; val c = p[k + 1]; val d = p[min(p.size - 1, k + 2)]
            val n = max(1, (hypot(c.first - b.first, c.second - b.second) / STEP).toInt())
            for (q in 0 until n) { val u = q / n.toDouble(); fun f(a: Double, b: Double, c: Double, d: Double) = .5 * (2 * b + (c - a) * u + (2 * a - 5 * b + 4 * c - d) * u * u + (3 * b - a - 3 * c + d) * u * u * u)
                xs += f(a.first, b.first, c.first, d.first); zs += f(a.second, b.second, c.second, d.second) }
        }
        xs += p.last().first; zs += p.last().second
        val n = xs.size; val y = DoubleArray(n); fun land(x: Double, z: Double): Double { val i = ((x - t.x0) / Terrain.STEP + .5).toInt().coerceIn(0, t.nx - 1); val j = ((z - t.z0) / Terrain.STEP + .5).toInt().coerceIn(0, t.nz - 1); return bare[j * t.nx + i].toDouble() }
        // as low as the land asks, never up again; and it falls softly (what is ahead pulls it down before it gets there)
        for (i in 0 until n) { var low = land(xs[i], zs[i]) - 1.6; for (k in 1..3) if (i + k < n) low = min(low, land(xs[i + k], zs[i + k]) - 1.6 + k * STEP * 1.1); y[i] = if (i == 0) r.level else min(y[i - 1] - 0.02, max(low, r.end)) }
        for (turn in 0 until 3) for (i in 1 until n - 1) y[i] = (y[i - 1] + 2 * y[i] + y[i + 1]) / 4
        // the bed: nothing of the land stands over the lava or hangs over its bank
        for (i in 0 until n) {
            val reach = 34.0; val i0 = max(0, floor((xs[i] - reach - t.x0) / Terrain.STEP).toInt()); val i1 = min(t.nx - 1, ceil((xs[i] + reach - t.x0) / Terrain.STEP).toInt())
            val j0 = max(0, floor((zs[i] - reach - t.z0) / Terrain.STEP).toInt()); val j1 = min(t.nz - 1, ceil((zs[i] + reach - t.z0) / Terrain.STEP).toInt())
            for (j in j0..j1) for (q in i0..i1) {
                val px = t.x0 + q * Terrain.STEP; val pz = t.z0 + j * Terrain.STEP; val d = hypot(px - xs[i], pz - zs[i]) + 1.6 * Noise.fbm(px / 9, pz / 9, seed + 91, 2); if (d > reach) continue
                val k = j * t.nx + q; val top = if (d < r.half) y[i] - 1.4 else y[i] - 1.4 + (d - r.half) * 2.6
                if (bare[k] > top) bare[k] = top.toFloat()
            }
        }
        return LavaRun(xs.toDoubleArray(), zs.toDoubleArray(), y, r.half)
    }

    /** All of a course's lava on its finished ground. */
    fun build(spec: CourseSpec, route: Route, t: Terrain, runs: List<LavaRun>, seeds: List<DoubleArray>): LavaField {
        val f = LavaField(t); val s = spec.lava!!
        for (c in s.craters) pool(f, t, c.x, c.z, c.level, c.radius, true)
        for (q in seeds) pool(f, t, q[0], q[1], q[2], q[3], false)
        for (r in runs) flow(f, t, r)
        for ((k, q) in s.streams.withIndex()) stream(f, t, route.main, q, spec.country.seed + k)
        warm(f, t)
        // (the ground's look: beside lava the byte for its dampness says how warm it is)
        for (i in f.heat.indices) t.look[i * 4 + 3] = (f.heat[i] * 255).toInt().coerceIn(0, 255).toByte()
        return f
    }

    /** Fills the ground from (x, z) up to [level], no further than [reach] m; when it would run out there ([kept] false) it stands as much lower. */
    private fun pool(f: LavaField, t: Terrain, x: Double, z: Double, level: Double, reach: Double, kept: Boolean) {
        val ci = ((x - t.x0) / Terrain.STEP + .5).toInt(); val cj = ((z - t.z0) / Terrain.STEP + .5).toInt(); val r = (reach / Terrain.STEP).toInt()
        // the lowest place near the middle is where it gathers
        var seed = -1; var low = 1e9f
        for (j in max(0, cj - 5)..min(t.nz - 1, cj + 5)) for (i in max(0, ci - 5)..min(t.nx - 1, ci + 5)) { val k = j * t.nx + i; if (t.h[k] < low) { low = t.h[k]; seed = k } }
        if (seed < 0) return
        var y = level; var cells = IntArray(0)
        while (y > low + 1.2) {
            val seen = HashSet<Int>(); val q = ArrayDeque<Int>(); q.add(seed); seen.add(seed); var out = false
            while (q.isNotEmpty() && !out) {
                val k = q.removeFirst(); val i = k % t.nx; val j = k / t.nx
                for (e in 0..3) {
                    val a = i + intArrayOf(1, -1, 0, 0)[e]; val b = j + intArrayOf(0, 0, 1, -1)[e]; if (a < 1 || b < 1 || a > t.nx - 2 || b > t.nz - 2) { out = true; break }
                    val far = (a - ci) * (a - ci) + (b - cj) * (b - cj) > r * r; val m = b * t.nx + a; if (t.h[m] >= y) continue
                    if (far) { if (!kept) out = true; continue }
                    if (seen.add(m)) q.add(m)
                }
            }
            if (!out) { cells = seen.toIntArray(); break }
            y -= 1.5
        }
        if (cells.isEmpty()) return
        val on = HashSet<Int>(cells.size * 2); for (k in cells) { on.add(k); if (y > f.level[k]) f.level[k] = y.toFloat() }
        f.pools += doubleArrayOf(x, y, z, sqrt(cells.size * Terrain.STEP * Terrain.STEP / PI))
        // a skin over all its cells and one more round them (the ground stands over its edge), in pieces that can be culled
        val quads = HashMap<Long, ArrayList<Int>>()
        val near = HashSet<Int>(); for (k in cells) for (b in -1..0) for (a in -1..0) near.add(k + b * t.nx + a)
        for (k in near) { val i = k % t.nx; val j = k / t.nx; quads.getOrPut(((i / 32).toLong() shl 32) or (j / 32).toLong()) { ArrayList() }.add(k) }
        for (list in quads.values) {
            val m = MeshMaker(Stuff.LAVA); val at = HashMap<Int, Int>(); fun v(k: Int) = at.getOrPut(k) { m.v(t.x0 + (k % t.nx) * Terrain.STEP, y, t.z0 + (k / t.nx) * Terrain.STEP, 0.0, 0.0, LavaKind.POOL) }
            for (k in list) m.quad(v(k), v(k + t.nx), v(k + t.nx + 1), v(k + 1))
            f.solids += m.done(false)
        }
    }

    /** A strip along [r]: across -1..1, metres along it. */
    private fun flow(f: LavaField, t: Terrain, r: LavaRun) {
        val n = r.x.size; val cols = 5; var a = 0; var along = 0.0; val run = DoubleArray(n); for (i in 1 until n) { along += hypot(hypot(r.x[i] - r.x[i - 1], r.z[i] - r.z[i - 1]), r.y[i] - r.y[i - 1]); run[i] = along }
        while (a < n - 1) {
            val b = min(a + 40, n - 1); val m = MeshMaker(Stuff.LAVA)
            for (i in a..b) { val e = max(0, i - 1); val g = min(n - 1, i + 1); val dx = r.x[g] - r.x[e]; val dz = r.z[g] - r.z[e]; val l = hypot(dx, dz).coerceAtLeast(1e-6)
                for (c in 0 until cols) { val u = -1 + 2.0 * c / (cols - 1); m.v(r.x[i] - dz / l * u * (r.half + 1.6), r.y[i], r.z[i] + dx / l * u * (r.half + 1.6), u, run[i], LavaKind.FLOW) } }
            m.sheet(0, b - a + 1, cols, true); f.solids += m.done(false); a = b
        }
        for (i in 0 until n) mark(f, t, r.x[i], r.z[i], r.half + .5, r.y[i])
    }
    private fun mark(f: LavaField, t: Terrain, x: Double, z: Double, r: Double, y: Double) {
        for (j in ceil((z - r - t.z0) / Terrain.STEP).toInt()..floor((z + r - t.z0) / Terrain.STEP).toInt()) for (i in ceil((x - r - t.x0) / Terrain.STEP).toInt()..floor((x + r - t.x0) / Terrain.STEP).toInt()) {
            if (i < 0 || j < 0 || i >= t.nx || j >= t.nz) continue; val k = j * t.nx + i; if (hypot(t.x0 + i * Terrain.STEP - x, t.z0 + j * Terrain.STEP - z) <= r && t.h[k] < y + .3 && y > f.level[k]) f.level[k] = y.toFloat()
        }
    }

    /** The gutter a stream runs in, beside the way: cut before the lava is laid (and before anything is set on the ground). */
    fun gutter(t: Terrain, l: Line, q: StreamSpec) {
        val p = V3(); val e = V3()
        for (i in l.atKnot(q.from)..l.atKnot(q.to)) {
            if (l.way[i] == Way.AIR) break
            l.point(i, lane(l, i, q), 0.0, p)
            for (j in floor((p.z - 4 - t.z0) / Terrain.STEP).toInt()..ceil((p.z + 4 - t.z0) / Terrain.STEP).toInt()) for (k in floor((p.x - 4 - t.x0) / Terrain.STEP).toInt()..ceil((p.x + 4 - t.x0) / Terrain.STEP).toInt()) {
                if (k < 0 || j < 0 || k >= t.nx || j >= t.nz) continue; val d = hypot(t.x0 + k * Terrain.STEP - p.x, t.z0 + j * Terrain.STEP - p.z); val n = j * t.nx + k
                if (d < 1.9) t.h[n] = min(t.h[n].toDouble(), p.y - 1.1).toFloat()
                // (where no pit takes it, it drains into a shaft of its own)
                if (q.shaft && i == l.atKnot(q.to)) { l.point(i, lane(l, i, q) + q.side * 1.1, 0.0, e); if (hypot(t.x0 + k * Terrain.STEP - e.x, t.z0 + j * Terrain.STEP - e.z) < 1.7) t.h[n] = min(t.h[n].toDouble(), p.y - 3.4).toFloat() }
            }
        }
    }
    private fun lane(l: Line, i: Int, q: StreamSpec) = q.side * (l.half[i] + 3.0 + .5 * sin(l.s[i] * .13))

    /** Out of the wall at its first knot, down to its gutter, along it, and over the edge of the pit at its last one. */
    private fun stream(f: LavaField, t: Terrain, l: Line, q: StreamSpec, seed: Int) {
        val i0 = l.atKnot(q.from); val i1 = l.atKnot(q.to); val p = V3(); val r = V3(); val half = 1.35; val cols = 5
        class Row(val x: Double, val y: Double, val z: Double, val rx: Double, val rz: Double, val w: Double)
        val rows = ArrayList<Row>()
        // the spring: behind the vault's face, 5 m up, and falling out of it on to the gutter
        l.point(i0, lane(l, i0, q), 0.0, p); l.right(i0, r); val rl = hypot(r.x, r.z); val ox = r.x / rl * q.side; val oz = r.z / rl * q.side; val tx = l.tx[i0]; val tz = l.tz[i0]
        for (k in 0..8) { val u = k / 8.0; val out = 4.6 * (1 - u) * (1 - u * .35); val y = p.y - .55 + 5.2 * (1 - u * u); rows += Row(p.x + ox * out, y, p.z + oz * out, tx, tz, half * (.8 + .5 * u)) }
        f.springs += Glow(p.x + ox * .6, p.y + 2.6, p.z + oz * .6, 24.0)
        var i = i0 + 3; var last = i0
        while (i <= i1 && l.way[i] != Way.AIR) { l.point(i, lane(l, i, q), 0.0, p); l.right(i, r); rows += Row(p.x, p.y - .50, p.z, r.x / rl * -q.side, r.z / rl * -q.side, half + .35 * Noise.value(l.s[i] / 6, seed + .5, seed)); mark(f, t, p.x, p.z, 1.6, p.y - .5); if ((i - i0) % 22 == 0) f.springs += Glow(p.x, p.y + .8, p.z, 15.0); last = i; i += 2 }
        // over the edge
        val e = rows.last(); val hx = l.tx[last]; val hz = l.tz[last]; val hl = hypot(hx, hz); var fy = e.y; var k = 0
        val bottom = f.at(e.x + hx / hl * 7, e.z + hz / hl * 7).let { if (it > LavaField.NONE + 1) it - .5 else t.height(e.x + hx / hl * 7, e.z + hz / hl * 7) - .5 }
        while (fy > bottom && k < 40) { k++; val time = k * .16; fy = e.y - 5.0 * time * time; rows += Row(e.x + hx / hl * 2.6 * time * 1.3, max(fy, bottom), e.z + hz / hl * 2.6 * time * 1.3, e.rx, e.rz, e.w) }
        f.springs += Glow(e.x, e.y - 1, e.z, 20.0)
        val m = MeshMaker(Stuff.LAVA); var run = 0.0; var o: Row? = null
        for (w in rows) { o?.let { run += sqrt((w.x - it.x) * (w.x - it.x) + (w.y - it.y) * (w.y - it.y) + (w.z - it.z) * (w.z - it.z)) }; o = w; for (c in 0 until cols) { val u = -1 + 2.0 * c / (cols - 1); m.v(w.x + w.rx * u * w.w, w.y + .18 * (1 - u * u), w.z + w.rz * u * w.w, u, run, LavaKind.FLOW) } }
        m.sheet(0, rows.size, cols, true); f.solids += m.done(false)
    }

    /** For every node the nearest one that is a [source] (-1: there is none), and how far off it is (m, squared), into [d]. */
    private fun nearest(t: Terrain, d: FloatArray, source: (Int) -> Boolean): IntArray {
        val n = t.nx * t.nz; val src = IntArray(n) { if (source(it)) it else -1 }; for (k in 0 until n) d[k] = if (src[k] >= 0) 0f else 1e9f
        fun ask(k: Int, o: Int) { val s = src[o]; if (s < 0) return; val a = (k % t.nx - s % t.nx) * 2f; val b = (k / t.nx - s / t.nx) * 2f; val q = a * a + b * b; if (q < d[k]) { d[k] = q; src[k] = s } }
        for (j in 0 until t.nz) { for (i in 0 until t.nx) { val k = j * t.nx + i; if (i > 0) ask(k, k - 1); if (j > 0) { ask(k, k - t.nx); if (i > 0) ask(k, k - t.nx - 1); if (i < t.nx - 1) ask(k, k - t.nx + 1) } }; for (i in t.nx - 2 downTo 0) ask(j * t.nx + i, j * t.nx + i + 1) }
        for (j in t.nz - 1 downTo 0) { for (i in t.nx - 1 downTo 0) { val k = j * t.nx + i; if (i < t.nx - 1) ask(k, k + 1); if (j < t.nz - 1) { ask(k, k + t.nx); if (i > 0) ask(k, k + t.nx - 1); if (i < t.nx - 1) ask(k, k + t.nx + 1) } }; for (i in 1 until t.nx) ask(j * t.nx + i, j * t.nx + i - 1) }
        return src
    }
    /** How warm: by how far the nearest lava is, over the ground and up. */
    private fun warm(f: LavaField, t: Terrain) {
        val n = t.nx * t.nz; val d = FloatArray(n); val src = nearest(t, d) { f.level[it] > LavaField.NONE + 1 }
        for (k in 0 until n) { val s = src[k]; if (s < 0) continue; val up = max(0f, t.h[k] - f.level[s]); f.heat[k] = exp(-(sqrt(d[k]) / 13f + up / 26f)) }
    }
    /** How far (m) every node is from the lava, less than 0 for those in it by how far they are from its shore. */
    fun gaps(f: LavaField, t: Terrain): FloatArray {
        val n = t.nx * t.nz; val out = FloatArray(n); val inn = FloatArray(n); nearest(t, out) { f.level[it] > LavaField.NONE + 1 }; nearest(t, inn) { f.level[it] <= LavaField.NONE + 1 }
        return FloatArray(n) { sqrt(out[it]) - sqrt(inn[it]) }
    }
    /** The lava of the wilds' volcano (world/Volcano.kt) on its ground: the lake in its mouth and the rivers' pools (each x, z, level, reach), and the rivers where they lie open. */
    fun wild(t: Terrain, lake: DoubleArray, pools: List<DoubleArray>, runs: List<LavaRun>): LavaField {
        val f = LavaField(t); pool(f, t, lake[0], lake[1], lake[2], lake[3], true); for (q in pools) pool(f, t, q[0], q[1], q[2], q[3], true); for (r in runs) flow(f, t, r); warm(f, t); return f
    }
}
