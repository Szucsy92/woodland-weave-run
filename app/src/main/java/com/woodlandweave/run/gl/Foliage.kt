/*
 * Woodland Weave Run - gl/Foliage.kt
 * The crowns of the trees (7.6.0): not smooth lumps but boughs. A crown is a handful of clumps, each a low dome (a pine's: a hanging tier) whose rim runs out into tips with gaps
 * between them, so few faces make a leafy outline; the leaves themselves are a texture (assets/leaves.jpg, needles.jpg). One description of every crown, from which its meshes are made: the one that is
 * seen, and a simpler one that throws its shadow. Far off a tree is a picture of the seen one (gl/TreeCards.kt, 8.8.0); until then there were three simpler crowns for the distance.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.sim.hash
import kotlin.math.*

object Foliage {
    /** One clump: its middle, its reach and height (m), which way it leans and how far, how many tips, a pine's tier or not. */
    class Clump(val x: Double, val y: Double, val z: Double, val r: Double, val h: Double, val toward: Double, val lean: Double, val tips: Int, val tier: Boolean, val seed: Int)

    /** Which mesh: what is seen; what throws the shadow (the upper side alone). */
    const val NEAR = 0; const val SHADE = 1

    private val crowns: Array<List<Clump>> by lazy { Array(3) { clumps(it) } }
    fun of(species: Int): List<Clump> = crowns[species.coerceIn(0, 2)]

    private fun clumps(sp: Int): List<Clump> {
        fun h(salt: Int) = hash(sp, 7, salt)
        val out = ArrayList<Clump>()
        if (sp == 1) {
            // Pine: hanging tiers, the lower the wider, and a pointed top the stem ends in.
            for (t in 0 until 5) out += Clump((h(20 + t) - .5) * .24, 7.35 + t * 2.72 - (if (t == 4) .23 else .0), (h(30 + t) - .5) * .24, 4.65 - t * .74, if (t == 4) 2.40 else 2.05 - t * .12, h(40 + t) * 2 * PI, .05, intArrayOf(9, 9, 8, 6, 5)[t], true, 100 + t)
            return out
        }
        val old = sp == 2
        // A top, boughs at its shoulders, a broad ring of boughs under them; between them the stem and the sky are seen.
        out += Clump(.0, 18.1, .1, if (old) 3.3 else 2.75, if (old) 2.5 else 2.55, h(1) * 2 * PI, .10, 9, false, 200 + sp)
        val m = if (old) 5 else 4; val n = if (old) 8 else 6
        for (k in 0 until m) { val a = h(2) * 2 * PI + (k + (h(3 + k) - .5) * .4) * 2 * PI / m; val far = (if (old) 2.9 else 2.2) + h(150 + k) * .6
            out += Clump(cos(a) * far, 15.5 + h(8 + k) * 1.1, sin(a) * far, (if (old) 2.35 else 1.95) + h(160 + k) * .5, 1.75 + h(170 + k) * .4, a, .22, 8, false, 210 + sp * 8 + k) }
        for (k in 0 until n) { val a = (k + (h(10 + k) - .5) * .45) * 2 * PI / n; val far = (if (old) 4.3 else 3.35) + h(30 + k) * (if (old) 1.2 else .9)
            out += Clump(cos(a) * far, 12.0 + h(50 + k) * 1.7, sin(a) * far, (if (old) 2.75 else 2.35) + h(70 + k) * .7, (if (old) 2.05 else 1.95) + h(90 + k) * .5, a, .10 + .14 * h(110 + k), 9, false, 230 + sp * 16 + k) }
        return out
    }

    private class Frame(val c: Clump) {
        // up leans outward; east lies along the lean, south across it
        private val cl = cos(c.lean); private val sl = sin(c.lean); private val ca = cos(c.toward); private val sa = sin(c.toward)
        val up = doubleArrayOf(ca * sl, cl, sa * sl); val east = doubleArrayOf(ca * cl, -sl, sa * cl); val south = doubleArrayOf(-sa, 0.0, ca)
        fun at(a: Double, q: Double, h: Double): DoubleArray { val e = cos(a) * q * c.r; val s = sin(a) * q * c.r; return doubleArrayOf(c.x + east[0] * e + south[0] * s + up[0] * h, c.y + east[1] * e + south[1] * s + up[1] * h, c.z + east[2] * e + south[2] * s + up[2] * h) }
    }

    /** Is the place well inside a clump of this crown (within [share] of its reach)? */
    fun inside(species: Int, x: Double, y: Double, z: Double, share: Double = .62, but: Clump? = null): Boolean = of(species).any { c -> c !== but && within(c, x, y, z, share) }
    private fun within(c: Clump, x: Double, y: Double, z: Double, share: Double): Boolean {
        val f = Frame(c); val dx = x - c.x; val dy = y - c.y; val dz = z - c.z
        val u = dx * f.up[0] + dy * f.up[1] + dz * f.up[2]; val e = dx * f.east[0] + dy * f.east[1] + dz * f.east[2]; val s = dx * f.south[0] + dy * f.south[1] + dz * f.south[2]
        val q = hypot(e, s) / (c.r * share); if (q >= 1) return false
        return if (c.tier) u > c.h * .30 && u < c.h * share * (1 - q) + .02 else abs(u - c.h * .15) < c.h * share * .8 * sqrt(1 - q * q)
    }

    /** [core]: how much of their size the clumps have: less when boughs of leaves stand round them ([boughs]). */
    fun mesh(species: Int, level: Int, core: Double = 1.0): MeshData {
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val uv = ArrayList<Float>(); val idx = ArrayList<Short>()
        val all = of(species); val low = all.minOf { it.y }; val top = all.maxOf { it.y + it.h }; val wide = all.maxOf { hypot(it.x, it.z) + it.r }; val pine = species == 1
        for (c in all) {
            val f = Frame(c); fun r(i: Int, salt: Int) = hash(c.seed, i, salt)
            val base = pos.size / 3; val u0 = r(0, 9) * 7; val v0 = r(1, 9) * 7
            /** A corner: where, how much light gets there, how far along the surface from the clump's middle (for the leaves' texture). [under]: the underside's. */
            fun corner(a: Double, q: Double, h: Double, open: Double, along: Double, under: Boolean = false): Int {
                val p = f.at(a, q * core, h * core); val n = DoubleArray(3)
                if (under) { val e = f.at(a, 1.0, 0.0); for (k in 0..2) n[k] = -f.up[k] + (e[k] - doubleArrayOf(c.x, c.y, c.z)[k]) / c.r * q * .6 } else {
                    // the clump's own roundness, and some of the whole crown's: so the clumps are lit as one crown
                    val o = f.at(a, 0.0, if (c.tier) -c.r * .45 else -c.h * .10); val m = doubleArrayOf(0.0, if (pine) p[1] - 2.5 else (low + top) / 2 - 2.0, 0.0)
                    var l = 0.0; var g = 0.0; for (k in 0..2) { val e = p[k] - o[k]; l += e * e; val e2 = p[k] - m[k]; g += e2 * e2 }; l = sqrt(l); g = sqrt(g).coerceAtLeast(1e-6)
                    for (k in 0..2) n[k] = (p[k] - o[k]) / l * .72 + (p[k] - m[k]) / g * .28
                }
                val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]); val deep = if (pine) (.62 + .38 * (hypot(p[0], p[2]) / (c.r * .8)).coerceAtMost(1.0)) else .60 + .40 * (hypot(p[0], p[2]) / wide * .75 + ((p[1] - low) / (top - low)).coerceIn(0.0, 1.0) * .75).coerceAtMost(1.0)
                for (k in 0..2) { pos += p[k].toFloat(); nor += (n[k] / l * open * deep).toFloat() }
                val s = along * c.r * (if (pine) .44 else .19); uv += (cos(a) * s + u0).toFloat(); uv += (sin(a) * s + v0).toFloat()   // (a leaf is some 35 cm long, a pine's twigs as long)
                return pos.size / 3 - 1
            }
            fun face(a: Int, b: Int, d: Int) { idx += a.toShort(); idx += b.toShort(); idx += d.toShort() }
            val n = c.tips; val turn = r(2, 9) * 2 * PI; val tier = c.tier
            fun tipA(i: Int) = turn + (i + (r(i, 1) - .5) * .42) * 2 * PI / n
            fun tip(i: Int): Int = if (tier) corner(tipA(i), .80 + r(i, 2) * .34, c.h * (-.16 + r(i, 3) * .20), .95, 1.05) else corner(tipA(i), .94 + r(i, 2) * .20, c.h * (.02 + r(i, 3) * .26), .92, 1.05)
            fun gap(i: Int): Int { val a = tipA(i); var b = tipA((i + 1) % n); if (b < a) b += 2 * PI; val m = (a + b) / 2; return if (tier) corner(m, .52 + r(i, 4) * .10, c.h * (.22 + r(i, 5) * .08), .55, .56) else corner(m, .74 + r(i, 4) * .10, c.h * (.10 + r(i, 5) * .12), .62, .80) }
            fun shoulder(i: Int): Int = if (tier) corner(tipA(i) , .34 + r(i, 6) * .06, c.h * (.46 + r(i, 7) * .10), .90, .46) else corner(tipA(i) + PI / n, .60 + r(i, 6) * .14, c.h * (.70 + r(i, 7) * .18), 1.0, .66)
            // (inside the boughs of leaves a clump is what one sees between them: from below too it is leaves in the shade, not a black star round the stem)
            val dim = if (core < 1) .45 else .0; fun low(open: Double) = open + (1 - open) * dim
            fun foot(): Int = corner(0.0, 0.0, if (tier) c.h * (if (c.y > 17) .08 else .30) else   // (a tier is hollow from below, but for the topmost: the stem ends in it)
                -c.h * .42, low(if (tier) .30 else .40), 0.0, true)
            val head = corner(0.0, 0.0, c.h, if (tier) .75 else 1.0, 0.0)
            when (level) {
                NEAR -> if (tier) {
                    // Every bough: its shoulder, its tip, a side tip on either hand, and the gap to the next one, cut deep; and all of it once more from below, where the gaps are dark.
                    val s = IntArray(n) { shoulder(it) }
                    fun rim(under: Boolean) = IntArray(n * 4) { k -> val b = k / 4; val a = tipA(b); val w = 2 * PI / n; val reach = .80 + r(b, 2) * .34; val hang = c.h * (-.16 + r(b, 3) * .20); val o = if (under) low(.62) else 1.0
                        when (k % 4) { 0 -> corner(a - w * (.31 + .05 * r(b, 10)), reach * (.58 + .10 * r(b, 11)), hang + c.h * .16, .80 * o, .60, under); 1 -> corner(a, reach, hang, .95 * o, 1.05, under)
                            2 -> corner(a + w * (.31 + .05 * r(b, 12)), reach * (.58 + .10 * r(b, 13)), hang + c.h * .16, .80 * o, .60, under)
                            else -> { var e = tipA((b + 1) % n); if (e < a) e += 2 * PI; corner((a + e) / 2, (if (under) .34 else .36) + r(b, 4) * .08, c.h * (.24 + r(b, 5) * .08), if (under) low(.14) else .50, .42, under) } } }
                    val t = rim(false); val u = rim(true); val foot = foot()
                    for (i in 0 until n) { val j = (i + 1) % n; val o = i * 4; face(head, s[j], s[i]); face(s[i], t[o + 1], t[o]); face(s[i], t[o + 2], t[o + 1]); face(s[i], t[o + 3], t[o + 2]); face(s[i], s[j], t[o + 3]); face(s[j], t[j * 4], t[o + 3])
                        for (k in o until o + 4) face(foot, u[k], u[(k + 1) % (n * 4)]) }
                } else {
                    // (half as many shoulders as tips; an odd tip out is the last shoulder's)
                    val m = n / 2; val t = IntArray(n) { tip(it) }; val s = IntArray(m) { shoulder(it * 2) }; val foot = foot()
                    for (i in 0 until m) { val j = (i + 1) % m; val e = if (i == m - 1) n else i * 2 + 2; face(head, s[j], s[i]); face(s[i], s[j], t[e % n]); for (k in i * 2 until e) face(s[i], t[(k + 1) % n], t[k]) }
                    for (i in 0 until n) face(foot, t[i], t[(i + 1) % n])
                }
                else -> if (tier) {
                    val t = IntArray(n) { tip(it) }; val g = IntArray(n) { gap(it) }
                    for (i in 0 until n) { val j = (i + 1) % n; face(head, g[i], t[i]); face(head, t[j], g[i]) }
                } else { val m = 6; val t = IntArray(m) { tip(it * n / m) }; for (i in 0 until m) face(head, t[(i + 1) % m], t[i]) }
            }
            // what lies inside another clump is not drawn
            if (pine || level == SHADE) continue
            var w = 0; val keep = ArrayList<Short>(); val from = idx.indexOfFirst { (it.toInt() and 0xffff) >= base }
            while (from >= 0 && from + w < idx.size) {
                val q = IntArray(3) { idx[from + w + it].toInt() and 0xffff }; fun at(i: Int, k: Int) = pos[q[i] * 3 + k].toDouble()
                val hid = (0..2).all { inside(species, at(it, 0), at(it, 1), at(it, 2), .86 * core, c) } && inside(species, (at(0, 0) + at(1, 0) + at(2, 0)) / 3, (at(0, 1) + at(1, 1) + at(2, 1)) / 3, (at(0, 2) + at(1, 2) + at(2, 2)) / 3, .86 * core, c)
                if (!hid) for (i in q) keep += i.toShort(); w += 3
            }
            while (from >= 0 && idx.size > from) idx.removeAt(idx.size - 1); idx.addAll(keep)
        }
        val m = MeshData(pos.toFloatArray(), uv.toFloatArray(), idx.toShortArray()); nor.toFloatArray().copyInto(m.nor); return TreeFaces.pick(m, IntArray(idx.size) { idx[it].toInt() and 0xffff })
    }

    /** So many lights hang on each tier of a pine at Christmas, from the lowest one up. */
    private val LIGHTS = intArrayOf(4, 4, 3, 2, 1)
    /**
     * Where they hang (x, y, z of each, in the crown's own measure): every one on a bough, well out on it. [leafy]: on the boughs of leaves of the life-like look ([boughs]), else at the tips of the plain crown ([mesh]).
     */
    fun lights(leafy: Boolean): FloatArray {
        val out = ArrayList<Float>(); val m = if (leafy) boughs(1) else null; var card = 0
        for ((t, c) in of(1).withIndex()) {
            val n = c.tips; val f = Frame(c); fun r(i: Int, salt: Int) = hash(c.seed, i, salt)
            for (j in 0 until LIGHTS[t]) {
                val i = ((j + .5 * (t % 2)) * n / LIGHTS[t]).toInt() % n
                val p = if (m == null) f.at(r(2, 9) * 2 * PI + (i + (r(i, 1) - .5) * .42) * 2 * PI / n, (.80 + r(i, 2) * .34) * .95, c.h * (-.16 + r(i, 3) * .20))
                    else { val q = (card + i * 2) * 6; val u = .72 + .18 * r(i, 41)   // (every second card of a tier is one of its flat boughs; it bows evenly from its foot over its middle to its tip)
                        val row = { w: Int, k: Int -> (m.pos[(q + w * 2) * 3 + k] + m.pos[(q + w * 2 + 1) * 3 + k]) / 2.0 }
                        DoubleArray(3) { k -> row(0, k) * (1 - u) * (1 - 2 * u) + row(1, k) * 4 * u * (1 - u) + row(2, k) * u * (2 * u - 1) } }
                out += p[0].toFloat(); out += (p[1] - .07).toFloat(); out += p[2].toFloat()
            }
            card += n * 2
        }
        return out.toFloatArray()
    }

    /** Where the boughs of a kind of tree are in assets/real/boughs.png (quarters: column, row); every crown mixes its two. */
    private val PICTURES = arrayOf(arrayOf(0 to 0, 1 to 1), arrayOf(0 to 1, 0 to 1), arrayOf(1 to 0, 1 to 1))
    /** What the clumps inside such a crown wear (Shaders, uCell): the quarter, and how many of it to the measure of their own texture (some 2.2 m each). */
    fun cell(species: Int): FloatArray { val (c, r) = PICTURES[species][0]; return floatArrayOf(c.toFloat(), r.toFloat(), if (species == 1) 1.1f else 1.8f) }

    /**
     * The boughs of leaves round the clumps of a crown (8.6.0, the life-like look): cards with a photographed bough on them, bent a little, their feet inside the clump. They are lit by the clump's roundness
     * and the crown's, not by the way each card happens to be turned, so they look like one mass of leaves.
     */
    fun boughs(species: Int): MeshData {
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val uv = ArrayList<Float>(); val idx = ArrayList<Short>(); val all = of(species); val pine = species == 1
        val low = all.minOf { it.y }; val top = all.maxOf { it.y + it.h }; val wide = all.maxOf { hypot(it.x, it.z) + it.r }
        for (c in all) {
            val f = Frame(c); fun r(i: Int, salt: Int) = hash(c.seed + 900, i, salt)
            /** A card: its foot, the way it goes (unit), its length and breadth, turned about itself by [twist], hanging by [droop] at its tip. */
            fun card(i: Int, foot: DoubleArray, d: DoubleArray, long: Double, broad: Double, twist: Double, droop: Double) {
                var sx = f.up[1] * d[2] - f.up[2] * d[1]; var sy = f.up[2] * d[0] - f.up[0] * d[2]; var sz = f.up[0] * d[1] - f.up[1] * d[0]; val l = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6); sx /= l; sy /= l; sz /= l
                val ux = d[1] * sz - d[2] * sy; val uy = d[2] * sx - d[0] * sz; val uz = d[0] * sy - d[1] * sx; val ct = cos(twist); val st = sin(twist)
                val ax = sx * ct + ux * st; val ay = sy * ct + uy * st; val az = sz * ct + uz * st
                val cell = PICTURES[species][if (r(i, 31) < .62) 0 else 1]; val flip = r(i, 32) < .5; val base = pos.size / 3
                for (row in 0..2) for (side in 0..1) {
                    val t = row / 2.0; val w = (side - .5) * broad; val p = doubleArrayOf(foot[0] + d[0] * long * t + ax * w, foot[1] + d[1] * long * t + ay * w - droop * t * t, foot[2] + d[2] * long * t + az * w)
                    val m = doubleArrayOf(0.0, if (pine) p[1] - 2.5 else (low + top) / 2 - 2.0, 0.0); val o = f.at(0.0, 0.0, -c.h * .25); val n = DoubleArray(3); var a = 0.0; var g = 0.0
                    for (k in 0..2) { a += (p[k] - o[k]) * (p[k] - o[k]); g += (p[k] - m[k]) * (p[k] - m[k]) }; a = sqrt(a).coerceAtLeast(1e-6); g = sqrt(g).coerceAtLeast(1e-6); for (k in 0..2) n[k] = (p[k] - o[k]) / a * .68 + (p[k] - m[k]) / g * .32
                    val nl = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).coerceAtLeast(1e-6)
                    val deep = if (pine) .62 + .38 * (hypot(p[0], p[2]) / (c.r * .8)).coerceAtMost(1.0) else .60 + .40 * (hypot(p[0], p[2]) / wide * .75 + ((p[1] - low) / (top - low)).coerceIn(0.0, 1.0) * .7).coerceAtMost(1.0)
                    val open = deep * (.62 + .38 * t) * (.86 + .28 * r(i, 33))
                    for (k in 0..2) { pos += p[k].toFloat(); nor += (n[k] / nl * open).toFloat() }
                    uv += ((cell.first + .004 + .992 * (if (flip) 1 - side else side)) * .5).toFloat(); uv += ((cell.second + .996 - .992 * t) * .5).toFloat()
                }
                for (q in 0..1) { val b = base + q * 2; for (k in intArrayOf(0, 1, 2, 1, 3, 2)) idx += (b + k).toShort() }
            }
            fun way(a: Double, e: Double): DoubleArray { val q = f.at(a, 1.0, 0.0); val o = DoubleArray(3) { (q[it] - doubleArrayOf(c.x, c.y, c.z)[it]) / c.r * cos(e) + f.up[it] * sin(e) }; return o }
            if (c.tier) {
                val n = c.tips; val turn = hash(c.seed, 2, 9) * 2 * PI
                for (i in 0 until n * 2) { val a = turn + (i + (r(i, 1) - .5) * .5) * 2 * PI / (n * 2); val upright = i % 2 == 1
                    card(i, f.at(a, if (upright) .26 else .06, c.h * (.34 + .16 * r(i, 2))), way(a, -.16 - .20 * r(i, 3)), c.r * (if (upright) .70 else .92 + .20 * r(i, 4)), c.r * .74, if (upright) (r(i, 5) - .5) * 1.0 + PI / 2 else (r(i, 5) - .5) * .7, c.h * (.10 + .12 * r(i, 6))) }
                if (c.y > 17) for (i in 0 until 3) card(60 + i, f.at(0.0, 0.0, c.h * -.1), way(i * 2.1, 1.35), c.h * 1.25, c.h * .95, i * 1.05, 0.0)
            } else {
                val n = (c.r * c.r * 1.45).roundToInt().coerceAtLeast(4)
                for (i in 0 until n) { val a = i * 2.39996323 + r(0, 7) * 6.28; val u = (i + .5) / n; val e = -.62 + 1.95 * u.pow(1.15); val long = c.r * .90 * (.88 + .24 * r(i, 4))
                    card(i, f.at(a, .40 * cos(e).coerceAtLeast(.0), c.h * (.10 + .34 * sin(e))), way(a, e), long, long * 1.02, (r(i, 5) - .5) * 2.5, c.r * .10 * r(i, 6)) }
            }
        }
        return MeshData(pos.toFloatArray(), uv.toFloatArray(), idx.toShortArray()).also { nor.toFloatArray().copyInto(it.nor) }
    }
}
