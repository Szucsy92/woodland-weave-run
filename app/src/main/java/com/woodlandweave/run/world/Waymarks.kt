/*
 * Woodland Weave Run - world/Waymarks.kt
 * What shows the way where there is no road (Nomad, 8.3.0): standing stones and pillars of rock beside it, as the land itself would have them. Mossy stones in the wood, columns of basalt on the heights and by
 * the volcano, spires over the snow, pillars with a hat of harder rock in the canyon and the dunes; thicker where the way turns, on the outer side; the tallest where one takes off over a ravine and where one
 * comes down; and here and there an arch of rock over all of it. The tall ones carry the signs of their land (gl/Signs.kt), which wake long before he is there. All of it stands beside the way:
 * nothing is in his path. Only shapes and places; Placer puts them down first, and the trees round them.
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
import kotlin.math.sign
import kotlin.math.sin

class Waymarks(val route: Route, val ground: Ground, val spec: CourseSpec, val waters: List<LakeSpec>) {
    /** One that stands: where, its foot, its radius there, how high it is, and whether it carries signs. */
    class Stone(val x: Double, val y: Double, val z: Double, val r: Double, val high: Double, val signed: Boolean, val s: Double, val side: Double)
    class Arch(val s: Double, val high: Double)
    val stones = ArrayList<Stone>(); val arches = ArrayList<Arch>()
    private val makers = HashMap<Long, MeshMaker>(); private val seed = spec.country.seed; private val t = ground.terrain; private val l = route.main
    private fun maker(x: Double, z: Double) = makers.getOrPut((floor(x / 160).toLong() shl 32) xor (floor(z / 160).toLong() and 0xffffffffL)) { MeshMaker(Stuff.ROCK) }
    val solids: List<Solid> get() = makers.values.filter { it.size > 0 }.map { it.done() }
    private enum class Shape { STONE, SPIRE, HAT, BASALT }

    private fun shapeAt(s: Double, dice: Double) = when (ground.regions!!.look(s).soil) { "soil_forest" -> Shape.STONE; "soil_cave" -> if (dice < .55) Shape.STONE else Shape.BASALT; "soil_alpine" -> if (dice < .6) Shape.SPIRE else Shape.STONE
        "soil_canyon", "soil_dune", "soil_clay" -> if (dice < .75) Shape.HAT else Shape.STONE; "soil_neon" -> if (dice < .6) Shape.SPIRE else Shape.BASALT; else -> Shape.BASALT }

    fun build(): Waymarks {
        // over the ravines: the leaps' lips and where they come down
        for ((k, j) in spec.jumps.withIndex()) { val lip = l.s[l.atKnot(j.at)]; for (side in -1..1 step 2) {
            stand(lip - 5 - 5 * dice(k, side, 3), side.toDouble(), 1.6 + 1.6 * dice(k, side, 4), 9.5 + 4.5 * dice(k, side, 5), 900 + k * 2 + side, true)
            stand(lip + j.gap + 15 + 8 * dice(k, side, 6), side.toDouble(), 1.8 + 3.0 * dice(k, side, 7), 7.0 + 4.0 * dice(k, side, 8), 1000 + k * 2 + side, true) } }
        // along the way: on the outer side of its bends, else now here, now there
        var s = 78.0; var k = 0; var last = 1.0
        while (s < l.length - 84) { k++
            val i = l.at(s); val c = l.curve[l.at(min(s + 25, l.length - 1))]; val bend = abs(c) > 1 / 420.0
            val side = if (bend && dice(k, 0, 11) < .85) -sign(c) else if (dice(k, 0, 12) < .72) -last else last; last = side
            val near = stones.any { it.side * side > 0 && abs(it.s - s) < 26 }
            if (!near) { val tall = 5.4 + 8.2 * dice(k, 0, 13).pow(1.5)
                if (stand(s, side, -7.0 + 9.0 * dice(k, 0, 14), tall, k, true)) for (q in 1..(if (dice(k, 0, 15) < .20) 3 else if (dice(k, 0, 15) < .45) 2 else if (dice(k, 0, 15) < .7) 1 else 0))
                    stand(s + (dice(k, q, 16) - .5) * 11, side, 2.0 + 8.0 * dice(k, q, 17), tall * (.25 + .4 * dice(k, q, 18)), k * 10 + 5000 + q, false) }
            s += if (bend) 34 + 14 * dice(k, 0, 19) else 44 + 26 * dice(k, 0, 19)
        }
        arches()
        return this
    }
    private fun dice(a: Int, b: Int, c: Int) = Noise.dice(a, b, seed + 400 + c)

    /** Puts one [s] m along, [off] m outside of the edge; not into water, fire, a drop or a wall. */
    private fun stand(s: Double, side: Double, off: Double, high: Double, k: Int, signed: Boolean): Boolean {
        if (s < 60 || s > l.length - 60) return false
        val i = l.at(s); if (l.way[i] != Way.GROUND) return false
        val r = high * (.13 + .05 * dice(k, 1, 21)) + .25; val p = V3()
        // (some stand on the edge of the way itself: outside of the lane that is free between the trees, and not where one flies or comes down)
        val leap = l.kicks.any { s > it.s - it.run - 8 && s < it.s + 74 } || s < 130 || s > l.length - 90; val out = l.half[i] + (if (leap) max(off, 1.2) else off) + r
        val lat = side * max(out, side * lane(l.s[i], l.half[i], seed) + wide(l.s[i], seed) + r + 2.5); l.point(i, lat, 0.0, p); val n = V3(); t.normal(p.x, p.z, n)
        if (n.y < .72 || !free(p.x, p.z, r + 1, i)) return false
        val h0 = t.height(p.x, p.z); val low = min(min(t.height(p.x + r, p.z), t.height(p.x - r, p.z)), min(t.height(p.x, p.z + r), t.height(p.x, p.z - r))); if (abs(h0 - p.y) > 9 || h0 - low > 3.2) return false
        if (stones.any { hypot(it.x - p.x, it.z - p.z) < it.r + r + 1.2 }) return false
        val y = min(h0, low) - .5
        shape(maker(p.x, p.z), shapeAt(s, dice(k, 2, 22)), p.x, y, p.z, r, high + (h0 - y), k, signed)
        stones += Stone(p.x, y, p.z, r, high, signed, s, side); return true
    }
    private fun free(x: Double, z: Double, r: Double, own: Int = -1): Boolean {
        var ok = true; route.near(x, z, 60.0) { q, i -> if (hypot(q.x[i] - x, q.z[i] - z) < q.half[i] + r && (own < 0 || abs(i - own) > 40)) ok = false }
        return ok && !(ground.lava != null && ground.lava.warm(x, z) > .10) && waters.none { hypot(x - it.x, z - it.z) < it.radius + 26 && t.height(x, z) < it.level + 1.0 }
    }

    // ---- the shapes ----

    private fun shape(m: MeshMaker, how: Shape, x: Double, y: Double, z: Double, r: Double, high: Double, k: Int, signed: Boolean) {
        val lean = .02 + .10 * dice(k, 3, 23); val to = 2 * PI * dice(k, 3, 24); val lx = lean * cos(to); val lz = lean * sin(to)
        if (how == Shape.BASALT) { // (a bundle of six-sided columns, each broken off at its own height)
            val n = 4 + (dice(k, 3, 25) * 4).toInt(); for (q in 0 until n) { val a = 2 * PI * q / (n - 1) + to; val d = if (q == 0) 0.0 else r * .86; val rr = r * (.46 + .12 * dice(k, q, 26))
                column(m, x + d * cos(a), y, z + d * sin(a), rr, high * (if (q == 0) 1.0 else .35 + .60 * dice(k, q, 27)), lx * .5, lz * .5, to, signed && q == 0) }
            return }
        val rows = 9; val cols = 11; val first = m.size; val tiles = max(1.0, floor(2 * PI * r / SIGN + .5)); val slant = (.15 + .5 * dice(k, 3, 28)) * r
        for (j in 0..rows) for (c in 0..cols) { val f = j.toDouble() / rows; val th = 2 * PI * (c % cols) / cols
            val body = when (how) { Shape.SPIRE -> 1.10 * (1 - f).pow(.62) + .10; Shape.HAT -> if (f < .70) 1.18 - .52 * (f / .70).pow(.7) else mix(.66, 1.12, ramp(.70, .82, f)) * (1 - .50 * ramp(.86, 1.0, f)); else -> (1.10 - .34 * f.pow(1.6)) * (1 - .32 * ramp(.86, 1.0, f)) }
            val rough = 1 + .44 * Noise.fbm(cos(th) * 1.3 + k * 3.7, sin(th) * 1.3 + f * high * .34, seed + 71, 3) + .05 * Noise.value(th * 2.0 + k, f * high * 1.6, seed + 73)
            val a = r * body * rough; val up = f * high + (if (how == Shape.HAT) 0.0 else f.pow(5) * slant * cos(th - to))
            m.v(x + a * cos(th) + lx * f * high, y + up, z + a * sin(th) + lz * f * high, if (signed) 10 + SIGN * tiles * c / cols else 3.0, up, 0.0) }
        for (j in 0 until rows) for (c in 0 until cols) { val p = first + j * (cols + 1) + c; val q = p + cols + 1; m.tri(p, q, p + 1); m.tri(p + 1, q, q + 1) }
        val top = first + rows * (cols + 1); val tip = m.v(x + lx * high, y + high + .10 * r, z + lz * high, 3.0, high, 0.0); for (c in 0 until cols) m.tri(top + c, tip, top + c + 1)
    }
    private fun column(m: MeshMaker, x: Double, y: Double, z: Double, r: Double, high: Double, lx: Double, lz: Double, turn: Double, signed: Boolean) {
        val tip = ArrayList<V3>(); for (c in 0 until 6) { val a = turn + PI * c / 3; tip += V3(x + r * cos(a) + lx * high, y + high * (1 - .02 * (c % 3)), z + r * sin(a) + lz * high) }
        for (c in 0 until 6) { val a = turn + PI * c / 3; val b = turn + PI * (c + 1) / 3; val u = tip[c]; val w = tip[(c + 1) % 6]; val s0 = if (signed) 10 + r * c else 3.0; val s1 = if (signed) 10 + r * (c + 1) else 3.0   // (every side has its own corners: they are sharp)
            val p = m.v(x + r * 1.06 * cos(a), y, z + r * 1.06 * sin(a), s0, 0.0, 0.0); m.v(x + r * 1.06 * cos(b), y, z + r * 1.06 * sin(b), s1, 0.0, 0.0); m.v(u.x, u.y, u.z, s0, high, 0.0); m.v(w.x, w.y, w.z, s1, high, 0.0)
            m.tri(p, p + 2, p + 1); m.tri(p + 1, p + 2, p + 3) }
        val f = m.size; for (q in tip) m.v(q.x, q.y, q.z, 3.0, high, 0.0); for (c in 1 until 5) m.tri(f, f + c + 1, f + c)
    }

    /** An arch of rock over the way, one or two to a land that has rock: where nobody flies as high, over firm and even ground. */
    private fun arches() {
        val g = ground.regions!!; val p = V3(); val q = V3()
        for (k in 0 until g.n) { if (g.list[k].look.soil == "soil_forest" || g.list[k].look.soil == "soil_dune") continue
            val a = g.begins(k) + 90; val b = (if (k == g.n - 1) l.length - 200 else g.begins(k + 1)) - 90; var s = a + 200 * dice(k, 7, 31); var made = 0
            while (s < b && made < (if (g.list[k].look.soil == "soil_canyon") 2 else 1)) {
                val i = l.at(s); val high = 21.0 + 5 * dice(k, made, 32); val w = l.half[i] + 11.0
                val open = (-14..14).all { val j = l.at(s + it * 2.0); l.way[j] == Way.GROUND && l.fly[j] < 9.5 } && abs(l.curve[i]) < 1 / 170.0 && l.kicks.none { s > it.s - it.run - 12 && s < it.s + (if (it.lee > 0) 50 else 90) }
                if (open) { l.point(i, -w, 0.0, p); l.point(i, w, 0.0, q); val hp = t.height(p.x, p.z); val hq = t.height(q.x, q.z)
                    if (abs(hp - l.y[i]) < 7 && abs(hq - l.y[i]) < 7 && free(p.x, p.z, 3.0) && free(q.x, q.z, 3.0) && stones.none { it.signed && abs(it.s - s) < 9 }) { arch(i, w, high, hp, hq, k * 8 + made); arches += Arch(s, high); made++; s += 520; continue } }
                s += 12
            } }
    }
    private fun arch(i: Int, w: Double, high: Double, left: Double, right: Double, k: Int) {
        // (worn out of a ridge: broad feet of different size, the crown off the middle, thick here and thin there)
        val m = maker(l.x[i], l.z[i]); val f = hypot(l.tx[i], l.tz[i]); val ax = -l.tz[i] / f; val az = l.tx[i] / f; val dx = l.tx[i] / f; val dz = l.tz[i] / f; val rows = 28; val cols = 12; val first = m.size; val skew = (dice(k, 8, 33) - .5) * 16; val lean = (dice(k, 8, 34) - .5) * .5; val heavy = .8 + .5 * dice(k, 8, 35)
        fun mid(u: Double, o: V3) { val a = PI * u; val foot = mix(left, right, u) - 3.0; val across = -cos(a) * w; val up = (sin(a).coerceAtLeast(0.0).pow(.50) * (1 + lean * cos(a) * sin(a)) + .07 * Noise.value(u * 6.0, k * 3.3, seed + 77) * sin(a)) * (l.y[i] + high - foot); val on = skew * sin(a) * (u - .5) * 2 + 2.5 * Noise.value(u * 4.0, k * 5.3, seed + 78); o.set(l.x[i] + ax * across + dx * on, foot + up, l.z[i] + az * across + dz * on) }
        val o = V3(); val e = V3(); val c0 = V3()
        for (j in 0..rows) { val u = j.toDouble() / rows; mid(u, o); mid((u - .02).coerceAtLeast(0.0), c0); mid((u + .02).coerceAtMost(1.0), e)
            var tx = e.x - c0.x; var ty = e.y - c0.y; var tz = e.z - c0.z; val tl = hypot(hypot(tx, ty), tz); tx /= tl; ty /= tl; tz /= tl
            // two directions across it: along the way, and the other
            val d = dx * tx + dz * tz; var bx = dx - tx * d; var by = -ty * d; var bz = dz - tz * d; val bl = hypot(hypot(bx, by), bz); bx /= bl; by /= bl; bz /= bl; val nx = ty * bz - tz * by; val ny = tz * bx - tx * bz; val nz = tx * by - ty * bx
            val side = abs(2 * u - 1); val thick = 2.3 + (if (u < .5) heavy else 1.9 - heavy) * 3.6 * side.pow(2.6) + .9 * Noise.value(u * 9.0, k * 7.1, seed + 80)
            for (c in 0 until cols) { val th = 2 * PI * c / cols; val r = thick * (1 + .54 * Noise.fbm(cos(th) * 1.4 + k * 5.1, u * 9 + sin(th) * 1.4, seed + 79, 3)); val a = r * cos(th) * 1.5; val b = r * sin(th) * .95
                m.v(o.x + bx * a + nx * b, o.y + by * a + ny * b, o.z + bz * a + nz * b, 3.0, u * 40, 0.0) } }
        for (j in 0 until rows) for (c in 0 until cols) { val n = (c + 1) % cols; val p = first + j * cols; m.tri(p + c, p + n, p + cols + c); m.tri(p + n, p + cols + n, p + cols + c) }
        for ((u, h) in listOf(0.0 to left, 1.0 to right)) { mid(u, o); feet += Stone(o.x, h, o.z, 6.6, high, false, l.s[i], if (u < .5) -1.0 else 1.0) }
    }
    /** Where the arches stand on the ground. */
    val feet = ArrayList<Stone>()

    companion object {
        /** The signs' pattern repeats after so many metres. */
        const val SIGN = 4.2
        private val soils = listOf("soil_forest", "soil_dune", "soil_clay", "soil_canyon", "soil_alpine", "soil_cave", "soil_neon", "soil_ash")
        private val kinds = intArrayOf(Wilds.WOOD, Wilds.DUNES, Wilds.GORGE, Wilds.CANYON, Wilds.MOUNTAIN, Wilds.HIGHLAND, Wilds.DUSK, Wilds.VOLCANIC)
        /** The land of the woods that has this look: whose signs its stones carry. */
        fun land(look: LookSpec) = kinds[max(0, soils.indexOf(look.soil))]

        /**
         * The free lane through the trees where they stand on the way itself (Nomad): it swings gently from side to side, and is so many metres wide to each side of its middle. Whoever keeps to it meets no tree;
         * and there are always others.
         */
        fun lane(s: Double, half: Double, seed: Int) = half * .42 * (Noise.value(s / 230.0, 3.5, seed + 91) * 1.5).coerceIn(-1.0, 1.0)
        fun wide(s: Double, seed: Int) = 9.6 + 2.2 * Noise.value(s / 60.0, 8.5, seed + 93)
    }
}
