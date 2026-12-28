/*
 * Woodland Weave Run - world/Placement.kt
 * The Object Placement System: everything that stands on the ground is put on the REAL ground, after it is finished. What grows upright (a tree) keeps
 * its trunk upright and is set by the lowest ground its roots reach, and only where the slope lets it stand; what lies (a boulder) is sunk by
 * its own slope and size; what hangs (a stalactite) is hung from the rock that is really over it; what is painted (the marks) is laid on the surface.
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A tree: where, how big, and the height its trunk is seated at (the lowest ground under its roots). */
class Plant(val x: Double, val z: Double, val scale: Double, val y: Double)
/** A light in the rock (a crystal), or over a mark. */
class Glow(val x: Double, val y: Double, val z: Double, val reach: Double)

/** Something that stands in the way of who comes too near, as a round outline (m): a boulder ([low]: a broad one to roll over), a cluster of crystals. [y]: its foot. */
class Rock(val x: Double, val y: Double, val z: Double, val r: Double, val low: Boolean, val crystal: Boolean)

/** What a mark on the way says. */
enum class MarkKind { START, FINISH, LIP, HIGH, LOW, COVERED, CORNER_LEFT, CORNER_RIGHT }
class Placement(val plants: List<Plant>, val solids: List<Solid>, val crystals: Solid?, val marks: Solid, val glows: List<Glow>, val falls: List<Fall>, val posts: Solid? = null, val rocks: List<Rock> = emptyList())


object Placer {
    private const val LATTICE = 6.0
    /** How far a crown of size 1 spreads from its stem (m), and how far beside the way an orb may still fly. */
    private const val CROWN = 7.2
    private const val FLY_ASIDE = 3.0

    /** [touch] what is solid so far (the caves, the decks): nothing is put into it. */
    fun place(spec: CourseSpec, route: Route, ground: Ground, touch: Collision, base: List<Solid>, waters: List<LakeSpec> = spec.lakes): Placement {
        val seed = spec.country.seed
        val t = ground.terrain; val look = spec.look
        val plants = ArrayList<Plant>(); val solids = ArrayList<Solid>(); val glows = ArrayList<Glow>()
        val n = V3(); val w = Collision.Work(); val hit = Touch()
        // ---- where there is no road: the stones and pillars that show the way (world/Waymarks.kt); the trees stand round them
        val marks = if (spec.wild) Waymarks(route, ground, spec, waters).build() else null; val taken = HashMap<Long, ArrayList<Waymarks.Stone>>()
        fun cell(x: Double, z: Double) = (floor(x / 24).toLong() shl 32) xor (floor(z / 24).toLong() and 0xffffffffL)
        marks?.let { m -> for (q in m.stones + m.feet) for (a in -1..1) for (b in -1..1) taken.getOrPut(cell(q.x + a * 24, q.z + b * 24)) { ArrayList() } += q }
        fun kept(x: Double, z: Double, r: Double) = taken[cell(x, z)]?.any { hypot(it.x - x, it.z - z) < it.r + r } == true
        // ---- the trees: a jittered lattice, thinned to groves and glades; none on steep rock, in water, under rock, over the snow line or in the racing lane
        val nx = ((t.x1 - t.x0) / LATTICE).toInt(); val nz = ((t.z1 - t.z0) / LATTICE).toInt()
        fun edgeOf(trees: Double) = max(1.0, min(1.7, 0.36 / max(trees, 0.01)))
        val lands = ground.regions; val share = DoubleArray(max(1, spec.regions.size)); val dense = if (lands == null) look.trees else spec.regions.maxOf { it.look.trees }; val most = dense * (if (lands == null) edgeOf(dense) else 3.4)
        for (j in 2 until nz - 2) for (i in 2 until nx - 2) {
            val d = Noise.dice(i, j, seed + 3)
            if (d > max(most, look.treesOn)) continue
            val x = t.x0 + (i + 0.15 + 0.7 * Noise.dice(i, j, seed + 5)) * LATTICE; val z = t.z0 + (j + 0.15 + 0.7 * Noise.dice(i, j, seed + 7)) * LATTICE
            val grove = 0.25 + 0.75 * ramp(-0.35, 0.35, Noise.fbm(x / 85, z / 85, seed + 11, 2))
            val h = t.height(x, z); val land = if (lands == null) look else spec.regions[lands.most(x, z, share)].look; var trees = look.trees; if (lands != null) { trees = 0.0; for (q in share.indices) trees += share[q] * spec.regions[q].look.trees }; val edge = edgeOf(trees)
            if (h > land.snow + 12 * Noise.value(x / 30, z / 30, seed + 13)) continue
            var lat = 9.0; var gap = 1e9; var blocked = false; val scale = if (spec.wild) 0.62 + 0.88 * Noise.dice(i, j, seed + 17).let { it * (.45 + .55 * it) } else 0.72 + 0.62 * Noise.dice(i, j, seed + 17)
            route.near(x, z, 60.0) { l, k ->
                val dl = hypot(l.tx[k], l.tz[k]).coerceAtLeast(0.2); val ox = x - l.x[k]; val oz = z - l.z[k]
                val along = (ox * l.tx[k] + oz * l.tz[k]) / dl; val side = (-ox * l.tz[k] + oz * l.tx[k]) / dl
                if (!l.closed && (k == 0 || k == l.n - 1) && hypot(ox, oz) < l.half[k] + 14) blocked = true   // (nor in front of the first metre or behind the last)
                // (nor where the orb flies: neither its stem nor the spread of its crown, 6.4.2)
                if (!spec.wild && l.fly[k] > 2.5 && abs(along) < CROWN * scale && abs(side) < l.half[k] + FLY_ASIDE + CROWN * scale && h + 3.4 * scale < l.y[k] + l.fly[k] + 3.6) blocked = true
                if (abs(along) < 3) {
                    val q = abs(side) / l.half[k]
                    if (q < lat) lat = q
                    gap = min(gap, abs(side) - l.half[k])
                    // never in a cave, by a pipe or a loop, in a drop, or where a jump takes off and lands
                    if (abs(side) < l.half[k] + 6 && (l.roof[k] > 0 || l.way[k] != Way.GROUND)) blocked = true
                    // (in the wild: a lane is free between them, wherever they stand, and it swings from side to side)
                    if (spec.wild && abs(side - Waymarks.lane(l.s[k], l.half[k], seed)) < Waymarks.wide(l.s[k], seed)) blocked = true
                    if (l.half[k] < 11 && abs(side) < l.half[k] + 1.5) blocked = true
                    if (l.ring[k] && abs(side) < l.half[k] + 12) blocked = true
                    if (q < 1.05) for (c in l.kicks) { var g = l.s[k] - c.s; if (l.closed) { if (g > l.length / 2) g -= l.length else if (g < -l.length / 2) g += l.length }; if (spec.wild && c.lee > 0) { if (g > -c.run - 6 && g < 62 && (c.half <= 0 || abs(side - c.lane) < c.half + 4)) blocked = true } else if (g > -c.run - (if (spec.wild) 24 else 45) && g < 75) blocked = true }
                    if (q < 1.05 && l.closed && (l.s[k] < 110 || l.s[k] > l.length - 40) || !l.closed && q < 1.05 && (l.s[k] < 130 || l.s[k] > l.length - 80)) blocked = true
                }
            }
            if (blocked) continue
            // on the way itself only towards its sides, sparse; just outside its edge a clear verge. In the wild the way is no road: the wood does not know of it (8.3.0). Trees stand in clumps, small ones and
            // whole groves, with glades between them, on the way as beside it; a clump thins out towards its edge, where the young ones are
            val share = if (spec.wild) { if (trees < .005 || kept(x, z, 2.6 + scale)) 0.0 else trees * (0.10 + 3.3 * ramp(0.02, 0.34, Noise.fbm(x / 34, z / 34, seed + 19, 2)) * (0.30 + 0.70 * grove)) } else if (lat < 1.0) (if (lat > 0.50) look.treesOn else 0.0) else if (gap < 3.0) 0.0 else trees * (if (gap < 18.0) edge * (0.45 + 0.55 * grove) else grove)   // (a denser edge: trunks that go by close are half of the speed)
            if (d > share) continue
            if (ground.lava != null && ground.lava.warm(x, z) > .12) continue
            if (waters.any { hypot(x - it.x, z - it.z) < it.radius + 26 && h < it.level + 0.8 }) continue
            t.normal(x, z, n)
            if (n.y < 0.80) continue
            val r = 1.0 * scale
            val low = min(h, min(min(t.height(x + r, z), t.height(x - r, z)), min(t.height(x, z + r), t.height(x, z - r))))
            plants += Plant(x, z, scale, low)
        }
        val stones = ArrayList<Rock>()
        marks?.let { m -> solids += m.solids; for (q in m.stones + m.feet) stones += Rock(q.x, q.y, q.z, q.r * 1.15, false, false); for (q in m.stones) if (q.signed) glows += Glow(q.x, q.y + 2.6, q.z, 15.0) }
        // ---- the boulders: broken rock by the way and on the slopes, and here and there on the way a smooth, low one to roll over
        val rocks = HashMap<Long, MeshMaker>()
        fun maker(x: Double, z: Double) = rocks.getOrPut((floor(x / 128).toLong() shl 32) xor (floor(z / 128).toLong() and 0xffffffffL)) { MeshMaker(Stuff.ROCK) }
        val p = V3()
        for ((li, l) in route.lines.withIndex()) {
            var s = 20.0; var k = 0
            while (s < l.length - 20) {
                k++
                val i = l.at(s); val dice = Noise.dice(k, li, seed + 23)
                val sideSign = if (Noise.dice(k, li, seed + 29) < 0.5) -1.0 else 1.0
                val open = l.way[i] == Way.GROUND && !l.ring[i]; val some = ground.regions?.look(l.s[i])?.boulders ?: look.boulders
                if (open && dice < some) {
                    val r = 1.2 + 3.6 * Noise.dice(k, li, seed + 31).let { it * it }
                    val side = sideSign * (l.half[i] + r + 1.0 + (if (spec.wild) 30 else 9) * Noise.dice(k, li, seed + 37))
                    l.point(i, side, 0.0, p)
                    if (!clash(route, p.x, p.z, r + 0.5) && !kept(p.x, p.z, r + 1.0) && (ground.lava == null || ground.lava.at(p.x, p.z) < LavaField.NONE + 1)) set(maker(p.x, p.z), t, p.x, p.z, r, r * 0.8, 0.30, seed + k, false, l.dark[i], n).also { stones += Rock(p.x, t.height(p.x, p.z), p.z, r * 1.12, false, false) }
                } else if (open && dice > 0.90 && l.half[i] > 13 && s > 150 && (l.closed || s < l.length - 150) && l.kicks.none { abs(it.s - s) < 70 } && l.roof[i] == 0.0 && spec.loops.isEmpty()) {
                    // a rideable one: broad, low and round
                    val r = 5.0 + 2.5 * Noise.dice(k, li, seed + 41); val side = sideSign * l.half[i] * (0.45 + 0.3 * Noise.dice(k, li, seed + 43))
                    l.point(i, side, 0.0, p)
                    if (route.lines.all { o -> o === l || !close(o, p.x, p.z, o.half[0] + r) }) set(maker(p.x, p.z), t, p.x, p.z, r, r * 0.50, 0.66, seed + k, true, 0.0, n).also { stones += Rock(p.x, t.height(p.x, p.z), p.z, r, true, false) }
                }
                s += 9.0
            }
        }
        for (m in rocks.values) if (m.size > 0) solids += m.done()
        // ---- the crystals along the caves' walls, the stalactites under their roofs
        val glass = MeshMaker(Stuff.ROCK); val drips = MeshMaker(Stuff.ROCK)
        for ((li, l) in route.lines.withIndex()) {
            l.every(7.0, 8.0, l.length - 6) { s, k ->
                val i = l.at(s)
                if (l.roof[i] > 0 && l.way[i] == Way.CAVE) {
                    val run = if (li == 0) spec.lava?.streams?.firstOrNull { l.u[i] in it.from - .15..it.to + .05 } else null
                    if (k % 2 == 0 && run?.side != (if (k % 4 == 0) -1 else 1)) {
                        val sg = if (k % 4 == 0) -1.0 else 1.0; val side = sg * (l.half[i] + 1.7)
                        l.point(i, side, 0.0, p)
                        val y = t.height(p.x, p.z); var wide = 0.0
                        for (c in 0 until 4) {
                            val a = Noise.dice(k * 4 + c, li, seed + 47); val b = Noise.dice(k * 4 + c, li, seed + 53)
                            spike(glass, p.x + (a - .5) * 2.4, y - .5, p.z + (b - .5) * 2.4, (a - .5) * 0.9, (b - .5) * 0.9, .22 + .20 * b, 1.4 + 2.4 * a, 6, l.s[i])
                            wide = max(wide, hypot((a - .5) * 3.3, (b - .5) * 3.3) + .22 + .20 * b)
                        }
                        stones += Rock(p.x, y, p.z, wide, false, true)
                        glows += Glow(p.x, y + 1.6, p.z, 17.0)
                    }
                    val b = Noise.dice(k, li, seed + 59)
                    val side = (b * 2 - 1) * l.half[i] * 0.95
                    l.point(i, side, 3.0, p)
                    val up = 44.0
                    val f = touch.sweep(p.x, p.y, p.z, p.x, p.y + up, p.z, 0.15, hit, w)
                    val ceil = p.y + up * f
                    val room = ceil - l.y[i]
                    val keep = max(7.5, (-3..3).maxOf { e -> l.fly[l.wrap(i + e)] } + 3.6)   // (so much is free under it, for whoever flies there too)
                    if (f < 0.98 && room > keep + 1.5) spike(drips, p.x, ceil + 1.2, p.z, 0.0, 0.0, .5 + .7 * Noise.dice(k, li, seed + 61), -(min(1.2 + 3.4 * Noise.dice(k, li, seed + 67), room - keep) + 1.2), 6, l.s[i])
                }
            }
        }
        if (drips.size > 0) solids += drips.done(false)
        // ---- the falls
        val whole = if (solids.isEmpty()) touch else Collision(t, base + solids)
        val falls = spec.falls.mapNotNull { u -> val l = route.main; Falls.build(l, l.atKnot(u), whole) }
        ground.lava?.let { glows += it.springs }
        return Placement(plants, solids, if (glass.size > 0) glass.done(false) else null, marks(spec, route, t), glows, falls, if (spec.wild) null else posts(route, t), stones)
    }

    private fun close(l: Line, x: Double, z: Double, r: Double): Boolean { for (i in 0 until l.n step 2) if (abs(l.x[i] - x) < r && hypot(l.x[i] - x, l.z[i] - z) < r) return true; return false }
    private fun clash(route: Route, x: Double, z: Double, r: Double): Boolean { var c = false; route.near(x, z, 45.0) { l, i -> if (hypot(l.x[i] - x, l.z[i] - z) < l.half[i] + r) c = true }; return c }

    /** Sets a boulder on the ground: [show] of it under the surface, the more the steeper the slope, so its downhill foot never hangs. */
    private fun set(m: MeshMaker, t: Terrain, x: Double, z: Double, r: Double, high: Double, bury: Double, seed: Int, fine: Boolean, dark: Double, n: V3) {
        t.normal(x, z, n)
        val low = min(min(t.height(x + r, z), t.height(x - r, z)), min(t.height(x, z + r), t.height(x, z - r)))
        SolidBuilder.boulder(m, x, min(t.height(x, z), low + r * 0.35), z, r, high, high * bury, seed, fine, dark)
    }

    /** A pointed prism from (x, y, z), leaning by (ax, az) over its height [len] (hanging when negative). */
    private fun spike(m: MeshMaker, x: Double, y: Double, z: Double, ax: Double, az: Double, r: Double, len: Double, sides: Int, along: Double) {
        val a = m.size
        for (k in 0 until sides) { val th = 2 * PI * k / sides; m.v(x + r * cos(th), y, z + r * sin(th), 3.0, along, 1.0) }
        for (k in 0 until sides) { val th = 2 * PI * k / sides; m.v(x + ax * .8 + r * .8 * cos(th), y + len * .78, z + az * .8 + r * .8 * sin(th), 3.0, along, 1.0) }
        val tip = m.v(x + ax, y + len, z + az, 3.0, along, 1.0)
        // (closed at its foot, 6.0.3)
        if (len > 0) { val foot = m.v(x, y - r * .8, z, 3.0, along, 1.0); for (k in 0 until sides) m.tri(a + k, a + (k + 1) % sides, foot) }
        for (k in 0 until sides) {
            val e = (k + 1) % sides
            if (len > 0) { m.tri(a + k, a + sides + k, a + e); m.tri(a + e, a + sides + k, a + sides + e); m.tri(a + sides + k, tip, a + sides + e) }
            else { m.tri(a + k, a + e, a + sides + k); m.tri(a + e, a + sides + e, a + sides + k); m.tri(a + sides + k, a + sides + e, tip) }
        }
    }

    /** Small shards of violet light along both edges of the way: what flies past close by is what tells the eye how fast it goes. */
    private fun posts(route: Route, t: Terrain): Solid? {
        val m = MeshMaker(Stuff.ROCK); val p = V3()
        for (l in route.lines) {
            l.every(POST_EVERY, POST_EVERY, l.length - 2) { s, k ->
                val i = l.at(s)
                if (!l.ring[i] && (l.way[i] == Way.GROUND || l.way[i] == Way.CAVE)) for (side in -1..1 step 2) {
                    l.point(i, side * (l.half[i] + 1.3), 0.0, p); val y = t.height(p.x, p.z)
                    if (abs(y - p.y) > 2.5 || route.lines.any { o -> o !== l && close(o, p.x, p.z, 12.0) }) continue
                    spike(m, p.x, y - .15, p.z, (Noise.dice(k, side, 5) - .5) * .25, (Noise.dice(k, side, 6) - .5) * .25, .13, .95 + .35 * Noise.dice(k, side, 7), 4, l.s[i])
                }
            }
        }
        return if (m.size > 0) m.done(false) else null
    }
    private const val POST_EVERY = 12.0

    // ---- the marks: laid on the surface, following it ----

    private fun marks(spec: CourseSpec, route: Route, t: Terrain): Solid {
        val m = MeshMaker(Stuff.RIBBON); val o = V3()
        /** A patch of the way from arc [s], [len] m long, [half] m to each side of [lane]: (u, v) go to the shader with the kind. */
        fun patch(l: Line, s: Double, len: Double, lane: Double, half: Double, kind: MarkKind) {
            val rows = max(2, (len / 1.5).toInt() + 1); val cols = max(3, (half * 2 / 1.7).toInt() + 1)
            val first = m.size
            for (r in 0 until rows) {
                val a = s + len * r / (rows - 1); val i = l.at(if (l.closed) ((a % l.length) + l.length) % l.length else a)
                var on = a - l.s[i]; if (l.closed) { if (on > l.length / 2) on -= l.length; if (on < -l.length / 2) on += l.length }
                for (c in 0 until cols) {
                    val u = -1.0 + 2.0 * c / (cols - 1); val side = lane + u * half
                    l.point(i, side, 0.0, o); o.x += l.tx[i] * on; o.y += l.ty[i] * on + l.kick(l.s[i] + on, side); o.z += l.tz[i] * on
                    if (l.way[i] == Way.GROUND || l.way[i] == Way.CAVE) o.y = max(t.height(o.x, o.z), o.y - 0.6) + 0.09 else { o.x += l.ux[i] * .1; o.y += l.uy[i] * .1; o.z += l.uz[i] * .1 }
                    m.v(o, u, len * r / (rows - 1), kind.ordinal.toDouble())
                }
            }
            m.sheet(first, rows, cols, true)
        }
        val main = route.main
        if (spec.into == null) patch(main, 0.0, 3.5, 0.0, main.half[0] * 0.98, MarkKind.START)
        if (!main.closed && spec.out == null) patch(main, main.length - FINISH_RUN, 3.5, 0.0, main.half[main.at(main.length - FINISH_RUN)] * 0.98, MarkKind.FINISH)
        if (spec.wild) return m.done(false)
        for (l in route.lines) for (k in l.kicks) if (k.lee <= 0) patch(l, k.s - 4.6, 1.5, k.lane, (if (k.half > 0) k.half - 1.5 else l.half[l.at(k.s)] - .8), MarkKind.LIP)
        // the forks: arrows well before the way parts, on the side it parts to, in the colour of where it goes; and on along its first metres
        for ((bi, b) in route.branches.withIndex()) {
            val kind = when (spec.branches[bi].level) { Level.HIGH -> MarkKind.HIGH; Level.LOW -> MarkKind.LOW; Level.COVERED -> MarkKind.COVERED }
            var j = 0; while (j < b.n && !apart(main, b, j)) j++
            val at = b.main[min(j, b.n - 1)]
            val i = main.at(at); val r = main.right(i, o); val j2 = min(j + 4, b.n - 1)
            val side = if ((b.x[j2] - main.x[i]) * r.x + (b.z[j2] - main.z[i]) * r.z < 0) -1.0 else 1.0
            for (k in 1..4) { val s = at - 26.0 * k; if (s > 5) patch(main, s, 9.0, side * main.half[main.at(s)] * 0.58, 3.2, kind) }
            for (k in 0..1) patch(b, b.s[min(j, b.n - 1)] + 10 + 22.0 * k, 9.0, 0.0, 3.2, kind)
        }
        // the sharp corners: arrows on the outer side
        for (l in route.lines) {
            var i = 0
            while (i < l.n) {
                if (abs(l.curve[i]) > 1.0 / 62 && l.way[i] != Way.AIR && !l.ring[i] && l.kicks.none { abs(it.s - l.s[i]) < 30 }) {
                    val s = l.s[i] - 14.0; if (s > 20) patch(l, s, 7.0, -kotlin.math.sign(l.curve[i]) * l.half[i] * .66, 2.4, if (l.curve[i] > 0) MarkKind.CORNER_RIGHT else MarkKind.CORNER_LEFT)
                    i += 16
                } else i++
            }
        }
        return m.done(false)
    }
    private fun apart(main: Line, b: Line, j: Int): Boolean { val i = main.at(b.main[j]); var d = 1e9; var over = 0.0; for (k in -25..25) { val e = main.wrap(i + k); val g = hypot(hypot(main.x[e] - b.x[j], main.z[e] - b.z[j]), main.y[e] - b.y[j]); if (g < d) { d = g; over = abs(main.y[e] - b.y[j]) } }; return d > main.half[i] + b.half[j] * 0.6 || over > 2.5 }   // (beside it, or already over or under it)
    /** How far before the end of an open course its finish line lies: the rest is run-out. */
    const val FINISH_RUN = 70.0
}
