/*
 * Woodland Weave Run - WildsBaker.kt (a tool, not a test)
 * Makes the one world the running modes play in (world/Wilds.kt reads it) out of the landscapes of the seven courses, as they were before any way was cut into
 * them: every course's bare country (TerrainBuilder.country) is taken without its rim, seven of them (two twice) are laid out on a square of 4096 m whose
 * edges fit each other, they flow into one another, and what is too steep to be run is eased. Then it looks for the hollows where water stands and for the
 * ridges a cave can go through. Run it (main) only when the landscapes themselves are to change; its result is app/src/main/resources/world/wilds.bin.
 */
package com.woodlandweave.run

import com.woodlandweave.run.world.*
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.*

object WildsBaker {
    const val N = Wilds.N; const val CELL = Wilds.CELL; const val SIZE = Wilds.SIZE
    /** A place on the 3 x 3 board: which course, its share of the height, how high it lies, how steep it may be, turned half round or not. */
    private class Slot(val course: Int, val k: Double, val base: Double, val steep: Double, val turn: Boolean = false)
    // (rows from the north, -z, where the runner starts towards, to the south)
    private val board = listOf(
        Slot(2, .85, 16.0, .78), Slot(4, .42, 70.0, .52), Slot(5, .46, 58.0, .56),
        Slot(1, 1.0, 4.0, .40), Slot(0, .55, 0.0, .32), Slot(3, .85, 4.0, .74),
        Slot(0, .75, 8.0, .38, true), Slot(6, .60, 14.0, .52), Slot(1, .9, 8.0, .40, true))

    /** Noise whose lattice closes on itself after [cells] cells across the world. */
    private fun ring(x: Double, z: Double, cells: Int, seed: Int): Double {
        val u = x / SIZE * cells; val v = z / SIZE * cells; val fx = floor(u); val fz = floor(v); val tx = u - fx; val tz = v - fz
        fun w(i: Int) = ((i % cells) + cells) % cells
        fun g(a: Int, b: Int, dx: Double, dz: Double): Double { val h = Noise.lattice(w(fx.toInt() + a), w(fz.toInt() + b), seed) * PI; return cos(h) * dx + sin(h) * dz }
        val s = tx * tx * tx * (tx * (tx * 6 - 15) + 10); val t = tz * tz * tz * (tz * (tz * 6 - 15) + 10)
        return mix(mix(g(0, 0, tx, tz), g(1, 0, tx - 1, tz), s), mix(g(0, 1, tx, tz - 1), g(1, 1, tx - 1, tz - 1), s), t) * 1.45
    }
    private fun w(i: Int) = ((i % N) + N) % N
    private fun near(d: Double) = d - SIZE * Math.rint(d / SIZE)

    fun bake(): ByteArray {
        val third = SIZE / 3
        // each course's bare country round its middle, without the rim that closes it
        class Land(val t: Terrain, val h: FloatArray, val cx: Double, val cz: Double, val mean: Double)
        val lands = board.map { it.course }.distinct().associateWith { c ->
            val s = CourseCatalog.specs[c]
            val open = CourseSpec(s.id, s.name, s.line, s.closed, s.laps, s.half, s.knots, CountrySpec(s.country.relief, s.country.scale, s.country.crag, 0.0, s.country.shoulder, s.country.seed), s.look,
                s.stretches, s.caves, s.kicks, s.jumps, s.ravines, s.loops, s.rolls, s.shoulders, s.lakes, s.lands, s.branches, s.pads, s.falls, s.lava, s.bank, s.tags)
            val r = LineBuilder.route(open); val m = r.main
            val cx = (m.x.min() + m.x.max()) / 2; val cz = (m.z.min() + m.z.max()) / 2; val n = 1024 + 1; val half = 512 * Terrain.STEP
            val t = Terrain(cx - half, cz - half, n, n); val h = TerrainBuilder.country(open, r, t)
            println("${s.id}: ${h.min()} .. ${h.max()}"); val q = h.sortedArray()
            Land(t, h, cx, cz, q[q.size / 8].toDouble())
        }
        fun at(l: Land, x: Double, z: Double): Double { val i = ((x - l.t.x0) / Terrain.STEP).coerceIn(0.0, l.t.nx - 1.001); val j = ((z - l.t.z0) / Terrain.STEP).coerceIn(0.0, l.t.nz - 1.001); val a = i.toInt(); val b = j.toInt(); val fx = i - a; val fz = j - b; val k = b * l.t.nx + a
            return (l.h[k] * (1 - fx) + l.h[k + 1] * fx) * (1 - fz) + (l.h[k + l.t.nx] * (1 - fx) + l.h[k + l.t.nx + 1] * fx) * fz }
        val h = DoubleArray(N * N); val steep = DoubleArray(N * N); val kind = ByteArray(N * N)
        for (j in 0 until N) for (i in 0 until N) {
            val x = (i - N / 2) * CELL; val z = (j - N / 2) * CELL
            // the borders between the lands wander
            val px = x + 150 * ring(x, z, 9, 5) + 60 * ring(x, z, 23, 6); val pz = z + 150 * ring(x, z, 9, 7) + 60 * ring(x, z, 23, 8)
            var sum = 0.0; var y = 0.0; var st = 0.0; val share = DoubleArray(7)
            for ((q, s) in board.withIndex()) {
                val dx = near(px - (q % 3 - 1) * third); val dz = near(pz - (q / 3 - 1) * third); val near = if (q == 4) 2.0 else 1.0   // (the start's wood is kept small: half a minute from the start one comes into other land, whichever way one runs)
                val g = exp(-(dx * dx + dz * dz) * near * near / (2 * 250.0 * 250.0)) + 1e-12
                val ox = near(x - (q % 3 - 1) * third); val oz = near(z - (q / 3 - 1) * third); val l = lands[s.course]!!; val f = if (s.turn) -1.0 else 1.0
                y += g * ((at(l, l.cx + ox * f, l.cz + oz * f) - l.mean) * s.k + s.base); st += g * s.steep; sum += g; share[s.course] += g
            }
            h[j * N + i] = y / sum + 5 * ring(x, z, 31, 9); steep[j * N + i] = st / sum; kind[j * N + i] = share.indices.maxByOrNull { share[it] }!!.toByte()
        }
        // where the runner starts it is level wood, and it stays gentle for a while
        val y0 = h[(N / 2) * N + N / 2]
        fun startly(k: Int): Double { val x = (k % N - N / 2) * CELL; val z = (k / N - N / 2) * CELL; return ramp(140.0, 400.0, hypot(x, z)) }
        for (k in h.indices) h[k] = (h[k] - y0) * startly(k)
        ease(h, steep); repeat(3) { soften(h) }
        // what the easing planed smooth gets its own small folds back, the more the steeper the land
        for (j in 0 until N) for (i in 0 until N) { val x = (i - N / 2) * CELL; val z = (j - N / 2) * CELL; val k = j * N + i; h[k] += startly(k) * steep[k] * (9.0 * ring(x, z, 37, 11) + 5.0 * ring(x, z, 71, 12) + 2.4 * ring(x, z, 131, 13)) }
        ease(h, steep); soften(h)
        // ---- the lake of Canyon Run: broad and shallow, one wades through it
        val ponds = ArrayList<DoubleArray>()
        fun pond(cx: Double, cz: Double, r: Double, at: Double = Double.NaN) {
            // the water stands a little over the lower part of its bed; where the shore is lower than that it is raised
            val bed = ArrayList<Double>(); for (k in h.indices) { val x = near((k % N - N / 2) * CELL - cx); val z = near((k / N - N / 2) * CELL - cz); if (hypot(x, z) < r) bed += h[k] }
            bed.sort(); val level = if (at.isNaN()) bed[bed.size / 3] + .8 else at
            for (k in h.indices) { val x = near((k % N - N / 2) * CELL - cx); val z = near((k / N - N / 2) * CELL - cz); val d = hypot(x, z) * (1 + .16 * Noise.fbm((x + cx) / 60, (z + cz) / 60, 41, 2)); val q = d / r
if (!at.isNaN()) { if (q < 1.0) h[k] = mix(level - Wilds.WADE, max(h[k], level - Wilds.WADE), ramp(.80, 1.0, q)) else if (q < 2.4) h[k] = max(h[k], level + .4 * ramp(1.0, 1.12, q) - 14 * ramp(1.5, 2.4, q)) } else if (q < 2.4) { val shore = level + .35; h[k] = if (q < 1.12) mix(min(h[k], level - Wilds.WADE), shore, ramp(.86, 1.12, q)) else mix(shore, h[k], ramp(1.12, 2.4, q)) } }
            if (at.isNaN()) ponds += doubleArrayOf(cx, cz, r, level)
        }
        val lake = CourseCatalog.specs[3].lakes[0]; val lc = lands[3]!!
        pond(third + (lake.x - lc.cx) * .62, lake.z - lc.cz, 185.0)
        // ---- tarns in the hollows
        val taken = ArrayList<Pair<Double, Double>>().also { it += ponds[0][0] to ponds[0][1] }
        class Hollow(val x: Double, val z: Double, val deep: Double)
        val hollows = ArrayList<Hollow>()
        for (j in 0 until N step 3) for (i in 0 until N step 3) { val y = h[j * N + i]; var rim = 0.0; var lower = false
            for (a in 0 until 16) { val e = 2 * PI * a / 16; val v = h[w(j + (sin(e) * 9).roundToInt()) * N + w(i + (cos(e) * 9).roundToInt())]; rim += v / 16; if (v < y - .4) lower = true }
            if (!lower) hollows += Hollow((i - N / 2) * CELL, (j - N / 2) * CELL, rim - y) }
        for (q in hollows.sortedByDescending { it.deep }) { if (ponds.size >= 15) break
            if (q.deep < 2.2 || hypot(q.x, q.z) < 330 || taken.any { hypot(near(it.first - q.x), near(it.second - q.z)) < 420 }) continue
            taken += q.x to q.z; pond(q.x, q.z, 30.0 + 26 * Noise.dice(q.x.toInt(), q.z.toInt(), 3)) }
        // the slopes that came by it are eased too, and the water's beds levelled once more
        ease(h, steep); soften(h); for (p in ponds.toList()) pond(p[0], p[1], p[2], p[3])
        for (p in ponds) p[2] = p[2] * 1.12 + 12
        // ---- the caves: straight through a ridge, from one open side to the other
        fun y(x: Double, z: Double) = height(h, x, z)
        val sites = ArrayList<Site>()
        for (j in 0 until N step 5) for (i in 0 until N step 5) for (d in 0 until 12) for (len in doubleArrayOf(96.0, 128.0, 160.0)) {
            val x = (i - N / 2) * CELL; val z = (j - N / 2) * CELL; if (hypot(x, z) < 340) continue
            val a = PI * d / 12; val dx = cos(a); val dz = sin(a); val e = len / 2
            val y1 = y(x - dx * e, z - dz * e); val y2 = y(x + dx * e, z + dz * e); if (abs(y1 - y2) > len * .16) continue
            // in front of both mouths the land lies open: level or falling away
            val o1 = y(x - dx * (e + 34), z - dz * (e + 34)) - y1; val o2 = y(x + dx * (e + 34), z + dz * (e + 34)) - y2; if (o1 > 2.0 || o2 > 2.0 || o1 < -14 || o2 < -14) continue
            var cover = 0.0; for (q in 1..5) { val t = q / 6.0; cover += min(26.0, y(x + dx * (t - .5) * len, z + dz * (t - .5) * len) - mix(y1, y2, t)) }; cover /= 5
            if (ponds.any { hypot(near(it[0] - x), near(it[1] - z)) < it[2] + 130 }) continue
            sites += Site(x, z, a, len, cover - abs(y1 - y2) * .2 + len * .02)
        }
        val caves = ArrayList<Site>()
        for (s in sites.sortedByDescending { it.gain }) { if (caves.size >= Wilds.CAVES) break
            if (s.gain < 5 || caves.any { hypot(near(it.x - s.x), near(it.z - s.z)) < 430 }) continue; caves += s }
        volcano(h, kind, caves)
        println("ponds ${ponds.size}  caves ${caves.size} of ${sites.size}: ${caves.map { "%.0f,%.0f gain %.1f".format(it.x, it.z, it.gain) }}")
        return write(h, kind, ponds, caves)
    }
    private class Site(val x: Double, val z: Double, val a: Double, val len: Double, val gain: Double)
    private fun height(h: DoubleArray, x: Double, z: Double): Double { val u = x / CELL + N / 2; val v = z / CELL + N / 2; val i = floor(u).toInt(); val j = floor(v).toInt(); val fx = u - i; val fz = v - j
        return mix(mix(h[w(j) * N + w(i)], h[w(j) * N + w(i + 1)], fx), mix(h[w(j + 1) * N + w(i)], h[w(j + 1) * N + w(i + 1)], fx), fz) }
    /**
     * The volcano (5.5.0), laid on the finished land of the second dunes, and the caves in its flanks: nothing else of the world moves for it.
     */
    private fun volcano(h: DoubleArray, kind: ByteArray, caves: ArrayList<Site>) {
        fun y(x: Double, z: Double) = height(h, x, z)
        val third = SIZE / 3
        for (k in kind.indices) if (kind[k].toInt() == Wilds.DUNES) { val x = (k % N - N / 2) * CELL; val z = (k / N - N / 2) * CELL; if (hypot(near(x - third), near(z - third)) < hypot(near(x + third), near(z))) kind[k] = Wilds.VOLCANIC.toByte() }
        for (k in h.indices) { val x = (k % N - N / 2) * CELL; val z = (k / N - N / 2) * CELL; val d = hypot(x - Volcano.X, z - Volcano.Z); if (d > Volcano.FOOT + 90) continue
            val a = atan2(z - Volcano.Z, x - Volcano.X); h[k] = mix(Volcano.BASE + (h[k] - Volcano.BASE) * .25, h[k], ramp(Volcano.FOOT - 170, Volcano.FOOT + 80, d)) + Volcano.cone(d, a) + Volcano.spur(x, z) + 7 * ring(x, z, 71, 14) * ramp(Volcano.RIM + 20, 200.0, d) * ramp(Volcano.FOOT, 300.0, d) }
        val dug = ArrayList<Site>()
        for (j in 0 until N step 2) for (i in 0 until N step 2) for (d in 0 until 12) for (len in doubleArrayOf(96.0, 128.0, 160.0)) {
            val x = (i - N / 2) * CELL; val z = (j - N / 2) * CELL; val far = hypot(x - Volcano.X, z - Volcano.Z); if (far > Volcano.FOOT + 60 || far < 170) continue
            val a = PI * d / 12; val dx = cos(a); val dz = sin(a); val e = len / 2; val y1 = y(x - dx * e, z - dz * e); val y2 = y(x + dx * e, z + dz * e); if (abs(y1 - y2) > len * .16) continue
            val o1 = y(x - dx * (e + 34), z - dz * (e + 34)) - y1; val o2 = y(x + dx * (e + 34), z + dz * (e + 34)) - y2; if (o1 > 2.5 || o2 > 2.5 || o1 < -16 || o2 < -16) continue
            var cover = 0.0; for (q in 1..5) { val t = q / 6.0; cover += min(26.0, y(x + dx * (t - .5) * len, z + dz * (t - .5) * len) - mix(y1, y2, t)) }; cover /= 5
            // (and to both sides of it the hill is as high as its roof: none lies open along the slope)
            if ((2..4).any { q -> val t = q / 6.0 - .5; val f = mix(y1, y2, t + .5) + 7.5; for (k in doubleArrayOf(-30.0, 30.0)) if (y(x + dx * t * len - dz * k, z + dz * t * len + dx * k) < f) return@any true; false }) continue
            if (Volcano.course.any { hypot(it.first - x, it.second - z) < e + 62 } || caves.any { hypot(near(it.x - x), near(it.z - z)) < 330 }) continue
            dug += Site(x, z, a, len, cover - abs(y1 - y2) * .2 + len * .02)
        }
        val own = ArrayList<Site>()
        for (s in dug.sortedByDescending { it.gain }) { if (own.size >= Wilds.VOLCANO_CAVES) break; if (s.gain < 3 || own.any { hypot(it.x - s.x, it.z - s.z) < 230 }) continue; own += s }
        println("the volcano's caves ${own.size} of ${dug.size}: ${own.map { "%.0f,%.0f gain %.1f len %.0f".format(it.x, it.z, it.gain, it.len) }}"); caves += own
    }
    private fun write(h: DoubleArray, kind: ByteArray, ponds: List<DoubleArray>, caves: List<Site>): ByteArray {
        // ---- written: the heights in centimetres (as differences: they pack well), the lands, the water, the caves
        val raw = ByteArrayOutputStream(); val o = DataOutputStream(GZIPOutputStream(raw))
        o.writeInt(N); for (j in 0 until N) { var p = 0; for (i in 0 until N) { val v = (h[j * N + i] * 50).roundToInt(); o.writeShort(v - p); p = v } }
        o.write(kind)
        o.writeInt(ponds.size); for (p in ponds) for (v in p) o.writeFloat(v.toFloat())
        o.writeInt(caves.size); for (c in caves) { o.writeFloat(c.x.toFloat()); o.writeFloat(c.z.toFloat()); o.writeFloat(c.a.toFloat()); o.writeFloat(c.len.toFloat()) }
        o.close(); println("height ${h.min()} .. ${h.max()}, ${raw.size()} bytes")
        return raw.toByteArray()
    }
    /** Lays the volcano on a world baked before there was one (that is how 5.5.0's was made: the seven lands are to the node those of 5.0.0). */
    fun lay(old: ByteArray): ByteArray = DataInputStream(GZIPInputStream(old.inputStream())).use { d ->
        require(d.readInt() == N); val h = DoubleArray(N * N); for (j in 0 until N) { var v = 0; for (i in 0 until N) { v += d.readShort(); h[j * N + i] = v / 50.0 } }
        val kind = ByteArray(N * N); d.readFully(kind); require(kind.none { it.toInt() == Wilds.VOLCANIC }) { "it has its volcano already" }
        val ponds = List(d.readInt()) { DoubleArray(4) { d.readFloat().toDouble() } }
        val caves = ArrayList<Site>(); repeat(d.readInt()) { caves += Site(d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble(), 0.0) }
        volcano(h, kind, caves); write(h, kind, ponds, caves)
    }
    /** No slope over its own limit: half way between the land worn down to it and the land filled up to it. */
    private fun ease(h: DoubleArray, s: DoubleArray) {
        val lo = h.copyOf(); val hi = h.copyOf(); val d = doubleArrayOf(1.0, 1.0, 1.4142, 1.4142, 2.2361, 2.2361, 2.2361, 2.2361); val ox = intArrayOf(1, 0, 1, -1, 2, -2, 1, -1); val oz = intArrayOf(0, 1, 1, 1, 1, 1, 2, 2)
        repeat(6) { for (dir in 0..1) for (n in 0 until N * N) { val k = if (dir == 0) n else N * N - 1 - n; val i = k % N; val j = k / N; val f = if (dir == 0) -1 else 1
            for (q in 0..7) { val e = w(j + oz[q] * f) * N + w(i + ox[q] * f); val g = min(s[k], s[e]) * CELL * d[q]; if (lo[k] > lo[e] + g) lo[k] = lo[e] + g; if (hi[k] < hi[e] - g) hi[k] = hi[e] - g } } }
        for (k in h.indices) h[k] = (lo[k] + hi[k]) / 2
    }
    private fun soften(h: DoubleArray) { val a = h.copyOf(); for (j in 0 until N) for (i in 0 until N) { var v = 0.0; for (b in -1..1) for (c in -1..1) v += a[w(j + b) * N + w(i + c)] * (if (b == 0) 2 else 1) * (if (c == 0) 2 else 1); h[j * N + i] = v / 16 } }

    /** With a second file: only the volcano is laid on the world in that one. */
    @JvmStatic fun main(a: Array<String>) { File(a.getOrElse(0) { "app/src/main/resources/world/wilds.bin" }).writeBytes(if (a.size > 1) lay(File(a[1]).readBytes()) else bake()) }
}
