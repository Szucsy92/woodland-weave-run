/*
 * Woodland Weave Run - gl/Undergrowth.kt
 * What grows on the floor of the woods (8.6.0, the life-like look): ferns, grass, young trees and toadstools round the runner, and the leaves that lie there (8.7.0). Every place has its own for good (it comes from the place's
 * numbers), they rise out of the ground as he comes nearer, and nothing of them is in anyone's way: they are only seen. Each kind is one mesh and one draw.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.sim.Footing
import com.woodlandweave.run.sim.groundHeight
import com.woodlandweave.run.sim.hash
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*

class Undergrowth {
    companion object {
        const val FERN = 0; const val GRASS = 1; const val YOUNG = 2; const val TOADSTOOL = 3; const val LEAVES = 4; const val KINDS = 5
        /** The side of a cell (m), and how far off it is seen at the most. */
        const val CELL = 4.0; const val REACH = 30.0
        private const val MOST = 900
        /** So many places in a cell are asked whether something grows there. */
        private const val TRIES = 22
        private fun key(i: Int, j: Int) = (i.toLong() shl 32) xor (j.toLong() and 0xffffffffL)

        // ---- the shapes ----
        private class Build { val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val uv = ArrayList<Float>(); val idx = ArrayList<Short>()
            fun v(x: Double, y: Double, z: Double, nx: Double, ny: Double, nz: Double, light: Double, u: Double, w: Double): Int { val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6); pos += x.toFloat(); pos += y.toFloat(); pos += z.toFloat(); for (q in doubleArrayOf(nx, ny, nz)) nor += (q / l * light).toFloat(); uv += u.toFloat(); uv += w.toFloat(); return pos.size / 3 - 1 }
            fun quad(a: Int, b: Int, c: Int, d: Int) { for (k in intArrayOf(a, b, c, b, d, c)) idx += k.toShort() }
            fun mesh() = MeshData(pos.toFloatArray(), uv.toFloatArray(), idx.toShortArray()).also { nor.toFloatArray().copyInto(it.nor) } }

        /** A fern: fronds that rise from one foot and bow over (assets/real/undergrowth.png: the two strips on the left). */
        fun fern(): MeshData { val b = Build(); val n = 9
            for (i in 0 until n) { val a = i * 2.39996 + .3 * hash(i, 1, 71); val long = .92 + .36 * hash(i, 2, 71); val up = 1.05 + .35 * hash(i, 3, 71); val broad = .165 + .04 * hash(i, 4, 71); val col = if (hash(i, 5, 71) < .8) 0 else 1; val ca = cos(a); val sa = sin(a); var last = IntArray(2)
                for (r in 0..4) { val t = r / 4.0; val out = long * (t * .55 + t * t * .45); val y = up * (t * 1.05 - t * t * .62) * .72; val slope = up * (1.05 - 1.24 * t) * .72; val w = broad * (if (r == 0) .45 else 1.0)
                    val row = IntArray(2) { s -> val side = if (s == 0) -1.0 else 1.0; b.v(ca * out - sa * w * side, y - abs(side) * w * .18, sa * out + ca * w * side, -ca * slope * .5 - sa * side * .25, 1.0, -sa * slope * .5 + ca * side * .25, .42 + .58 * t.pow(.7), col * .25 + (if (s == 0) .006 else .244), .998 - .996 * t) }
                    if (r > 0) b.quad(last[0], last[1], row[0], row[1]); last = row } }
            return b.mesh() }

        /** [n] pictures that cross in the middle, standing; [x0]..[y1]: where the picture is in the atlas. */
        private fun crossed(n: Int, wide: Double, high: Double, x0: Double, y0: Double, x1: Double, y1: Double, lean: Double): MeshData { val b = Build()
            for (i in 0 until n) { val a = i * PI / n + .2; val ca = cos(a); val sa = sin(a); val q = if (i % 2 == 0) lean else -lean
                fun c(s: Int, t: Int): Int { val w = (s - .5) * wide; val o = if (t == 1) q else 0.0; return b.v(ca * w - sa * o, t * high, sa * w + ca * o, ca * w * .5, 1.0, sa * w * .5, if (t == 1) 1.0 else .45, if (s == 0) x0 else x1, if (t == 1) y0 else y1) }
                val p = c(0, 0); val r = c(1, 0); val s = c(0, 1); val u = c(1, 1); b.quad(p, r, s, u) }
            return b.mesh() }
        fun grass() = crossed(3, .95, .72, .502, .10, .998, .498, .10)
        fun young() = crossed(3, .80, 1.25, .502, .504, .748, .998, .08)
        fun toadstool() = crossed(2, .34, .34, .752, .502, .998, .748, .0)
        /** Fallen leaves: a handful that lie apart from each other, each a little raised on one side, of the four in the atlas (its lower right corner). */
        fun leaves(): MeshData { val b = Build()
            for (i in 0 until 9) { val a = i * 2.39996 + hash(i, 1, 73); val r = .12 + .52 * sqrt((i + .3) / 9.0); val x = cos(a) * r; val z = sin(a) * r; val s = .085 + .045 * hash(i, 2, 73); val t = hash(i, 3, 73) * 2 * PI; val pic = (hash(i, 4, 73) * 4).toInt().coerceIn(0, 3); val u = .75 + .125 * (pic % 2); val w = .75 + .125 * (pic / 2)
                val lift = .012 + .045 * hash(i, 5, 73); val light = .80 + .20 * hash(i, 6, 73)
                fun c(p: Int, q: Int): Int { val g = (p * 2 - 1) * s; val h = (q * 2 - 1) * s; return b.v(x + cos(t) * g - sin(t) * h, .010 + (if (p == 1) lift else 0.0) + (if (q == 1) lift * .5 else 0.0), z + sin(t) * g + cos(t) * h, -cos(t) * lift * 4 + sin(t) * lift * 2, 1.0, -sin(t) * lift * 4 - cos(t) * lift * 2, light, u + .002 + p * .121, w + .002 + q * .121) }
                val p = c(0, 0); val q = c(1, 0); val v = c(0, 1); val k = c(1, 1); b.quad(p, q, v, k) }
            return b.mesh() }
    }

    class Cell(val i: Int, val j: Int, val kind: IntArray, val m: FloatArray) { var seen = 0 }
    private val cells = HashMap<Long, Cell>(); private var tick = 0
    private var meshes = arrayOfNulls<Mesh>(KINDS)
    private val bufs = Array(KINDS) { ByteBuffer.allocateDirect(MOST * 64).order(ByteOrder.nativeOrder()).asFloatBuffer() }
    val counts = IntArray(KINDS)
    private val one = FloatArray(16); private val share = FloatArray(Wilds.LANDS)

    fun create() { meshes = arrayOf(Mesh(fern(), MOST), Mesh(grass(), MOST), Mesh(young(), MOST), Mesh(toadstool(), MOST), Mesh(leaves(), MOST)); cells.clear() }
    /** The world is another one, or the runner was set down somewhere else: what is known of the places may be wrong. */
    fun forget() = cells.clear()

    /** What grows in a cell. [stem]: is there a trunk or a stone within so many metres of a place? */
    fun grow(i: Int, j: Int, stem: (Double, Double, Double) -> Boolean): Cell {
        val kinds = IntArray(TRIES); val m = FloatArray(TRIES * 16); var n = 0
        Wilds.shares((i + .5) * CELL, (j + .5) * CELL, share)
        for (k in 0 until TRIES) {
            val x = (i + hash(i, j, 500 + k)) * CELL; val z = (j + hash(i, j, 540 + k)) * CELL; val r = hash(i, j, 580 + k); val s = hash(i, j, 620 + k)
            // it stands in patches: a hollow full of ferns, a glade of grass, and bare floor between them
            val patch = sin(x * .19 + sin(z * .13) * 1.9) * sin(z * .17 - sin(x * .11) * 1.7); val grove = sin(x * .43 + 1.3 + sin(z * .31)) * sin(z * .39 + .7)
            val kind = when { r < .30 -> if (patch > .02 || grove > .55) FERN else -1; r < .66 -> if (patch < .10) GRASS else -1; r < .72 -> YOUNG; r < .765 -> TOADSTOOL; else -> LEAVES }
            if (kind < 0) continue
            val wood = share[0]; val green = share.indices.sumOf { (share[it] * GREEN[it]).toDouble() }; val need = hash(i, j, 660 + k)
            if (need > (if (kind == GRASS) green else if (kind == TOADSTOOL) wood.toDouble() else if (kind == LEAVES) share.indices.sumOf { (share[it] * FALLEN[it]).toDouble() } else WET.indices.sumOf { (share[it] * WET[it]).toDouble() })) continue
            if (Footing.dark(x, z) > .02 || stem(x, z, if (kind == LEAVES) -.10 else .30)) continue
            val y = groundHeight(x, z); val dx = (groundHeight(x + .6, z) - groundHeight(x - .6, z)) / 1.2; val dz = (groundHeight(x, z + .6) - groundHeight(x, z - .6)) / 1.2; if (hypot(dx, dz) > .75) continue
            if (y < (Wilds.pondAt(x, z)?.level ?: -1e9) + .12 || Wilds.snow(y, share, x, z) > .30 || Footing.patch?.hot == true && Volcano.level(x, z).let { !it.isNaN() }) continue
            val size = (.72 + .62 * s) * (if (kind == TOADSTOOL) .75 + .5 * s else 1.0); val a = hash(i, j, 700 + k) * 2 * PI; val ca = cos(a) * size; val sa = sin(a) * size; val o = n * 16; val lie = if (kind == LEAVES) 1.0 else .35   // (the leaves lie as the ground does)
            // upright, leaning a little with the ground
            m[o] = ca.toFloat(); m[o + 1] = ((dx * cos(a) + dz * sin(a)) * lie * size).toFloat(); m[o + 2] = sa.toFloat(); m[o + 4] = (-dx * lie * size).toFloat(); m[o + 5] = size.toFloat(); m[o + 6] = (-dz * lie * size).toFloat()
            m[o + 8] = -sa.toFloat(); m[o + 9] = ((-dx * sin(a) + dz * cos(a)) * lie * size).toFloat(); m[o + 10] = ca.toFloat(); m[o + 12] = x.toFloat(); m[o + 13] = (y + (if (kind == LEAVES) .015 else -.02)).toFloat(); m[o + 14] = z.toFloat(); m[o + 15] = 1f
            kinds[n++] = kind
        }
        return Cell(i, j, kinds.copyOf(n), m.copyOf(n * 16))
    }

    /** How much grass grows in every land, how much of what needs the shade, and how many leaves have fallen. */
    private val FALLEN = floatArrayOf(.80f, .0f, .55f, .45f, .35f, .30f, .0f, .0f)
    private val GREEN = floatArrayOf(.85f, .10f, .35f, .25f, .55f, .30f, .0f, .05f); private val WET = floatArrayOf(1f, .0f, .25f, .10f, .30f, .20f, .0f, .0f)

    /** What is seen from the eye at ([ex], [ez]) looking along ([fx], [fz]), out to [reach]; [part] of it (0..1). A few new cells a frame: they lie at the edge, where nothing is to be seen yet. */
    fun gather(ex: Double, ez: Double, fx: Double, fz: Double, reach: Double, part: Double, atOnce: Boolean, stem: (Double, Double, Double) -> Boolean) {
        counts.fill(0); tick++; var made = 0; val n = ceil((reach + 2) / CELL).toInt(); val ci = floor(ex / CELL).toInt(); val cj = floor(ez / CELL).toInt(); val l = hypot(fx, fz).coerceAtLeast(1e-6); val ux = fx / l; val uz = fz / l
        for (dj in -n..n) for (di in -n..n) {
            val mx = (ci + di + .5) * CELL - ex; val mz = (cj + dj + .5) * CELL - ez; val d = hypot(mx, mz); if (d > reach + 5) continue
            var c = cells[key(ci + di, cj + dj)]
            if (c == null) { if (!atOnce && made >= 3) continue; made++; c = grow(ci + di, cj + dj, stem); cells[key(ci + di, cj + dj)] = c }
            c.seen = tick
            val ahead = mx * ux + mz * uz; if (ahead < -4 || d > 7 && ahead < d * .30) continue
            for (k in c.kind.indices) { val kind = c.kind[k]; if (counts[kind] >= MOST) continue; if (part < 1 && (k * 7 + 3) % 10 >= part * 10) continue
                val o = k * 16; val x = c.m[o + 12] - ex; val z = c.m[o + 14] - ez; val far = hypot(x, z); val most = if (kind == TOADSTOOL) reach * .7 else if (kind == LEAVES) reach * .5 else reach; if (far > most) continue
                val up = ((most - far) / (most * .30)).coerceAtMost(1.0); val g = (up * up * (3 - 2 * up)).toFloat(); System.arraycopy(c.m, o, one, 0, 16); if (g < 1f) for (q in 0..10) one[q] *= g
                val b = bufs[kind]; b.position(counts[kind] * 16); b.put(one); counts[kind]++ }
        }
        if (tick % 120 == 0) cells.values.removeAll { tick - it.seen > 240 }
    }

    fun draw(kind: Int) { meshes[kind]?.draw(bufs[kind], counts[kind]) }
    val any get() = counts.any { it > 0 }
}
