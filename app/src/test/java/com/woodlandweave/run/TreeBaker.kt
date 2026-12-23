/*
 * Woodland Weave Run - TreeBaker.kt (a tool, not a test)
 * Takes the triangles out of the trees that shape nothing, and writes down which ones are left (gl/TreeFaces.kt reads them): Geo.treeBody and Geo.treeCanopy
 * build the trees on an even grid, as many faces on a straight stretch of stem as on a root. Here corners are taken out one after the other, the one that is
 * missed least first, for as long as the whole surface stays within a given distance of what it was. What stays, stays exactly where it was, with its own
 * normal and its own place in the bark. Run it (main) when the shape of the trees changes; its result is app/src/main/resources/world/trees.bin.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.gl.MeshData
import com.woodlandweave.run.gl.TreeFaces
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.PriorityQueue
import java.util.zip.GZIPOutputStream
import kotlin.math.*

object TreeBaker {
    /** How far (m) the surface may move: near, far, in the shadow map; the crowns in the distance (near by they stay whole: their light and their snow show every corner), the Low tier's fine crowns near by. */
    var NEAR = .016; var FAR = .055; var SHADOW = .06; var CROWN = .50; var FINE = .10
    /** What a wrong place in the bark (m of it) and a wrong normal weigh against a wrong place of the surface. */
    private const val BARK = .10; private const val LIGHT = .10; private const val CROWN_LIGHT = 1.0

    class Off(val max: Double, val mean: Double)

    // ---- a point against a triangle
    private val bary = DoubleArray(3)
    private fun dist(q: DoubleArray, a: DoubleArray, b: DoubleArray, c: DoubleArray): Double {
        fun at(u: Double, v: Double, w: Double): Double {
            bary[0] = u; bary[1] = v; bary[2] = w; var s = 0.0
            for (k in 0..2) { val d = a[k] * u + b[k] * v + c[k] * w - q[k]; s += d * d }
            return sqrt(s)
        }
        var d1 = 0.0; var d2 = 0.0; var d3 = 0.0; var d4 = 0.0; var d5 = 0.0; var d6 = 0.0
        for (k in 0..2) { val ab = b[k] - a[k]; val ac = c[k] - a[k]; d1 += ab * (q[k] - a[k]); d2 += ac * (q[k] - a[k]); d3 += ab * (q[k] - b[k]); d4 += ac * (q[k] - b[k]); d5 += ab * (q[k] - c[k]); d6 += ac * (q[k] - c[k]) }
        if (d1 <= 0 && d2 <= 0) return at(1.0, 0.0, 0.0)
        if (d3 >= 0 && d4 <= d3) return at(0.0, 1.0, 0.0)
        val vc = d1 * d4 - d3 * d2; if (vc <= 0 && d1 >= 0 && d3 <= 0) { val v = d1 / (d1 - d3); return at(1 - v, v, 0.0) }
        if (d6 >= 0 && d5 <= d6) return at(0.0, 0.0, 1.0)
        val vb = d5 * d2 - d1 * d6; if (vb <= 0 && d2 >= 0 && d6 <= 0) { val w = d2 / (d2 - d6); return at(1 - w, 0.0, w) }
        val va = d3 * d6 - d5 * d4; if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) { val w = (d4 - d3) / (d4 - d3 + d5 - d6); return at(0.0, 1 - w, w) }
        val n = va + vb + vc; return at(va / n, vb / n, vc / n)
    }
    private fun corner(m: MeshData, i: Int) = doubleArrayOf(m.pos[i * 3].toDouble(), m.pos[i * 3 + 1].toDouble(), m.pos[i * 3 + 2].toDouble())
    private fun face(a: DoubleArray, b: DoubleArray, c: DoubleArray): DoubleArray {
        val x = DoubleArray(3) { b[it] - a[it] }; val y = DoubleArray(3) { c[it] - a[it] }
        return doubleArrayOf(x[1] * y[2] - x[2] * y[1], x[2] * y[0] - x[0] * y[2], x[0] * y[1] - x[1] * y[0])
    }
    private fun cosine(a: DoubleArray, b: DoubleArray) = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / sqrt((a[0] * a[0] + a[1] * a[1] + a[2] * a[2]) * (b[0] * b[0] + b[1] * b[1] + b[2] * b[2])).coerceAtLeast(1e-18)

    /** How far the surface of [a] lies from that of [b]: its corners, the middles of its edges and of its faces. */
    fun off(a: MeshData, b: MeshData): Off {
        val t = (0 until b.idx.size / 3).map { i -> Array(3) { corner(b, b.idx[i * 3 + it].toInt() and 0xffff) } }
        val lo = t.map { f -> DoubleArray(3) { k -> f.minOf { it[k] } } }; val hi = t.map { f -> DoubleArray(3) { k -> f.maxOf { it[k] } } }
        var worst = 0.0; var sum = 0.0; var n = 0
        for (i in 0 until a.idx.size / 3) {
            val f = Array(3) { corner(a, a.idx[i * 3 + it].toInt() and 0xffff) }
            for (w in SAMPLES) {
                val q = DoubleArray(3) { f[0][it] * w[0] + f[1][it] * w[1] + f[2][it] * w[2] }; var best = 1e9
                for (j in t.indices) {
                    var box = 0.0; for (k in 0..2) { val e = max(0.0, max(lo[j][k] - q[k], q[k] - hi[j][k])); box += e * e }
                    if (box < best * best) best = min(best, dist(q, t[j][0], t[j][1], t[j][2]))
                }
                worst = max(worst, best); sum += best; n++
            }
        }
        return Off(worst, sum / n)
    }
    private val SAMPLES = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(.5, .5, 0.0), doubleArrayOf(0.0, .5, .5), doubleArrayOf(.5, 0.0, .5), doubleArrayOf(1 / 3.0, 1 / 3.0, 1 / 3.0))

    /** One place of the surface as it was: where, its normal, its place in the bark (in metres). */
    private class Spot(val p: DoubleArray, val n: DoubleArray, val u: Double, val v: Double)

    /** The faces of [m] that are left when it may move by [limit]: corners of [m], three a face. [hidden]: what need not be there at all. [barkM]: metres of bark to 1 of u and of v. */
    fun slim(m: MeshData, limit: Double, barkU: Double, barkV: Double, light: Double = LIGHT, hidden: (FloatArray) -> Boolean = { false }): IntArray {
        val nv = m.vertexCount; val at = Array(nv) { corner(m, it) }
        // corners at one place are one place (the bark's seam keeps two of them)
        val seen = HashMap<List<Int>, Int>(); val cls = IntArray(nv) { i -> seen.getOrPut(at[i].map { (it * 20000).roundToInt() }) { i } }
        val tri = ArrayList<IntArray>()
        for (t in 0 until m.idx.size / 3) {
            val c = IntArray(3) { m.idx[t * 3 + it].toInt() and 0xffff }
            if (cls[c[0]] == cls[c[1]] || cls[c[1]] == cls[c[2]] || cls[c[0]] == cls[c[2]]) continue
            val q = SAMPLES.map { w -> FloatArray(3) { k -> (at[c[0]][k] * w[0] + at[c[1]][k] * w[1] + at[c[2]][k] * w[2]).toFloat() } }
            if (q.all(hidden)) continue
            tri += c
        }
        val spots = ArrayList<ArrayList<Spot>>(); val of = Array(nv) { HashSet<Int>() }; val ver = IntArray(nv)
        fun blend(c: IntArray, w: DoubleArray): Spot {
            val n = DoubleArray(3) { k -> (0..2).sumOf { m.nor[c[it] * 3 + k] * w[it] } }
            return Spot(DoubleArray(3) { k -> (0..2).sumOf { at[c[it]][k] * w[it] } }, n, (0..2).sumOf { m.uv[c[it] * 2] * w[it] } * barkU, (0..2).sumOf { m.uv[c[it] * 2 + 1] * w[it] } * barkV)
        }
        for ((t, c) in tri.withIndex()) { spots += ArrayList(SAMPLES.map { blend(c, it) }); for (x in c) of[cls[x]].add(t) }
        fun round(c: Int): Set<Int> { val s = LinkedHashSet<Int>(); for (t in of[c]) for (x in tri[t]) if (cls[x] != c) s += cls[x]; return s }
        fun between(a: Int, b: Int) = of[a].count { t -> tri[t].any { cls[it] == b } }
        fun miss(q: Spot, w: IntArray): Double {
            val d = dist(q.p, at[w[0]], at[w[1]], at[w[2]])
            var u = 0.0; var v = 0.0; val n = DoubleArray(3)
            for (i in 0..2) { u += m.uv[w[i] * 2] * bary[i] * barkU; v += m.uv[w[i] * 2 + 1] * bary[i] * barkV; for (k in 0..2) n[k] += m.nor[w[i] * 3 + k] * bary[i] }
            return d + BARK * max(0.0, hypot(u - q.u, v - q.v) - .01) + if (light > 0) light * (1 - cosine(n, q.n)) else 0.0
        }
        /** Corner [a] goes into its neighbour [b]: what is left round it, or null when it may not. */
        fun joined(a: Int, b: Int): Pair<Double, List<Pair<Int, IntArray>>>? {
            val shared = between(a, b); if (shared == 0 || round(a).intersect(round(b)).size != shared) return null
            if (shared != 1 && round(a).any { between(a, it) == 1 }) return null   // an open rim is only shortened along itself
            val into = HashMap<Int, Int>()
            for (t in of[a]) { val y = tri[t].firstOrNull { cls[it] == b } ?: continue; val x = tri[t].first { cls[it] == a }; if (into.put(x, y).let { it != null && it != y }) return null }
            val fan = ArrayList<Pair<Int, IntArray>>()
            for (t in of[a]) {
                val c = tri[t]; if (c.any { cls[it] == b }) continue
                val w = IntArray(3) { if (cls[c[it]] == a) (into[c[it]] ?: return null) else c[it] }
                val n = face(at[w[0]], at[w[1]], at[w[2]]); if (n[0] * n[0] + n[1] * n[1] + n[2] * n[2] < 1e-14) return null
                if (cosine(n, face(at[c[0]], at[c[1]], at[c[2]])) < .5) return null
                // it must still look the way its corners are lit
                val l = DoubleArray(3) { k -> (0..2).sumOf { m.nor[w[it] * 3 + k].toDouble() } }; if (light > 0 && cosine(n, l) < .3) return null
                fan += t to w
            }
            if (fan.isEmpty()) return null
            var worst = 0.0
            for (t in of[a]) for (q in spots[t]) { worst = max(worst, fan.minOf { miss(q, it.second) }); if (worst > limit) return null }
            return worst to fan
        }
        class Step(val cost: Double, val a: Int, val b: Int, val va: Int, val vb: Int)
        val queue = PriorityQueue<Step>(compareBy({ it.cost }, { it.a }, { it.b }))
        fun offer(a: Int, b: Int) { val j = joined(a, b) ?: return; queue += Step(j.first, a, b, ver[a], ver[b]) }
        for (a in 0 until nv) if (cls[a] == a) for (b in round(a)) offer(a, b)
        val gone = BooleanArray(tri.size)
        while (queue.isNotEmpty()) {
            val s = queue.poll(); if (ver[s.a] != s.va || ver[s.b] != s.vb) continue
            val fan = joined(s.a, s.b)?.second ?: continue; val ring = round(s.a); val loose = of[s.a].flatMap { spots[it] }
            for (t in of[s.a].toList()) { for (x in tri[t]) of[cls[x]].remove(t); gone[t] = true }
            for ((t, w) in fan) { gone[t] = false; tri[t] = w; spots[t] = ArrayList(); for (x in w) of[cls[x]].add(t) }
            for (q in loose) spots[fan.minBy { miss(q, it.second) }.first] += q
            ver[s.a] = -1; for (x in ring) ver[x]++
            for (x in ring) for (y in round(x)) { offer(x, y); if (y !in ring) offer(y, x) }
        }
        return ordered(tri.filterIndexed { t, _ -> !gone[t] })
    }

    /** The faces one after the other so that most corners of each have just been worked out for the one before. */
    private fun ordered(tri: List<IntArray>): IntArray {
        val left = tri.toMutableList(); val out = ArrayList<Int>(); val last = ArrayDeque<Int>()
        val open = HashMap<Int, Int>(); for (t in tri) for (x in t) open[x] = (open[x] ?: 0) + 1
        while (left.isNotEmpty()) {
            val t = left.maxBy { f -> f.sumOf { x -> val k = last.indexOf(x); (if (k >= 0) 1.0 + .02 * k else 0.0) + .3 / open[x]!! } }
            left.remove(t); for (x in t) { out += x; open[x] = open[x]!! - 1; if (x !in last) { last.addLast(x); if (last.size > 14) last.removeFirst() } }
        }
        return out.toIntArray()
    }

    /** Every tree with what may be taken out of it: its name in the file, the whole shape, the faces that stay. */
    fun all(): List<Triple<Int, MeshData, IntArray>> = (0..2).flatMap { sp ->
        val r = ArrayList<Triple<Int, MeshData, IntArray>>(); val girth = doubleArrayOf(3.0, 2.4, 4.2)[sp] * 3   // (u: a third of the atlas goes once round)
        val hidden = Geo.hiddenInCanopy(sp)
        for (shape in 0 until TreeFaces.SHAPES) {
            val body = Geo.treeBody(true, variant = sp, shape = shape); val shade = Geo.treeBody(true, shadow = true, variant = sp, shape = shape)
            r += Triple(TreeFaces.body(sp, shape, false), body, slim(body, NEAR, girth, 22.0, hidden = hidden))
            r += Triple(TreeFaces.body(sp, shape, true), body, slim(body, FAR, girth, 22.0, hidden = hidden))
            val plain = Geo.treeBody(false, variant = sp, shape = shape)   // (the Low tier's)
            r += Triple(TreeFaces.body(sp, shape, false, false), plain, slim(plain, NEAR, girth, 22.0, hidden = hidden))
            r += Triple(TreeFaces.body(sp, shape, true, false), plain, slim(plain, FAR, girth, 22.0, hidden = hidden))
            r += Triple(TreeFaces.shade(sp, shape), shade, slim(shade, SHADOW, 0.0, 0.0, light = 0.0))
        }
        val crown = Geo.treeCanopy(2, 1, sp)
        r += Triple(TreeFaces.crown(sp, false, true), crown, slim(crown, CROWN, 0.0, 0.0, light = CROWN_LIGHT))
        val fine = Geo.treeCanopy(2, 2, sp)   // (the Low tier's)
        r += Triple(TreeFaces.crown(sp, true, false), fine, slim(fine, FINE, 0.0, 0.0, light = CROWN_LIGHT)); r += Triple(TreeFaces.crown(sp, true, true), fine, slim(fine, CROWN, 0.0, 0.0, light = CROWN_LIGHT))
        r
    }.sortedBy { it.first }

    fun write(all: List<Triple<Int, MeshData, IntArray>>): ByteArray {
        val raw = ByteArrayOutputStream(); val o = DataOutputStream(GZIPOutputStream(raw)); o.writeInt(all.size)
        for ((name, whole, faces) in all) { o.writeInt(name); o.writeInt(whole.vertexCount); o.writeInt(whole.idx.size); o.writeInt(faces.size); for (i in faces) o.writeShort(i) }
        o.close(); return raw.toByteArray()
    }

    @JvmStatic fun main(a: Array<String>) {
        val all = all()
        for ((name, whole, faces) in all) { val s = TreeFaces.pick(whole, faces); val x = off(whole, s); val y = off(s, whole)
            println("%3d  %5d -> %4d faces, %4d -> %4d corners; off: whole-slim max %.1f mean %.2f cm, slim-whole max %.1f mean %.2f cm".format(name, whole.idx.size / 3, faces.size / 3, whole.vertexCount, s.vertexCount, x.max * 100, x.mean * 100, y.max * 100, y.mean * 100)) }
        val b = write(all); println("${b.size} bytes"); File(a.getOrElse(0) { "app/src/main/resources/world/trees.bin" }).writeBytes(b)
    }
}
