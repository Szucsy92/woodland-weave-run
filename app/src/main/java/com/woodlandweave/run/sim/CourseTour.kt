/*
 * Woodland Weave Run - sim/CourseTour.kt
 * Before a race: the three finest places of the course are shown, in the order they come, each in its own way: round a loop or a corkscrew, along beside its great leap over the chasm, past a bridge, through a
 * pipe, a cave or a waterfall (5.9.3; made anew in 7.8.0). Nothing of the start and none of the orbs are seen in it (8.0.5). Then the orbs stand at the line, and while it is counted down the eye goes half a turn round the
 * player's, from its face to the place behind it where the race is seen from ([settle]; it was gone in 8.0.5 and 8.0.6). A tap skips it. Who races on the same course again, and a race
 * with friends (everybody's phone shows it at the same time; who skips it waits on the grid), has the short one: the two best.
 * Every way of the eye is tried out against rock, ground, trees and what would stand before the picture ([crane]); where none is free it flies along the course, as it did before.
 * Pure Kotlin: CourseTourTest flies it over every course.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Collision
import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.Line
import com.woodlandweave.run.world.Touch
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How long (s) one look lasts, in the whole tour and in the short one. */
const val TOUR_LOOK = 3.4; const val TOUR_LOOK_SHORT = 3.6
/** So many looks in each. */
const val TOUR_LOOKS = 3; const val TOUR_LOOKS_SHORT = 2
/** How long (s) they last after the wake-up (1.15 s); the countdown ([RACE_COUNTDOWN]) comes after them. The short one is also that of a race with friends: as long as it was before 8.0.5 (7.2 s in all), for a friend's phone with an older version counts with it. */
const val RACE_TOUR = TOUR_LOOK * TOUR_LOOKS - 1.15; const val RACE_TOUR_SHORT = TOUR_LOOK_SHORT * TOUR_LOOKS_SHORT - 1.15

/** [film]: as many looks as this at all that the course has, each kind before a second one of it (the menu's film, sim/Film.kt); 0: the look before a race. */
class CourseTour(val world: CourseWorld, film: Int = 0) {
    /** What the course has to show, the best first; [lead]: how far (m) before it a flight towards it begins; [label]: what the caption says. */
    enum class Sight(val worth: Double, val lead: Double, val label: String) {
        LOOP(6.0, 88.0, "The loop"), TWIST(5.0, 88.0, "The corkscrew"), PIPE(4.5, 34.0, "The glass pipe"), LEAP(4.4, 52.0, "The great leap"), FALL(3.9, 58.0, "The waterfall"), CAVE(3.0, 46.0, "The cave"), BRIDGE(2.0, 50.0, "The bridge"), CRATER(5.5, 0.0, "The crater"), WAY(2.8, 40.0, "The other way"),
        VIEW(1.0, 30.0, "The high ground")
    }
    /** A way of the eye that is not the course's own: where it is and what it looks at, [u] 0..1. */
    private class Crane(val fov: Double, val on: (Double, V3, V3) -> Unit)
    class Shot internal constructor(val sight: Sight, val at: Int, val middle: V3?, val path: Path, crane: Any?, val label: String = sight.label) { internal val crane = crane; val own get() = crane != null }

    private val l: Line = world.main
    val shots: List<Shot>
    /** The two best, for the short tour. */
    val short: List<Shot>
    /** What is being shown. */
    var now: Shot? = null; private set
    val eye = V3(); val target = V3(); val up = V3(0.0, 1.0, 0.0); var fov = 72.0; private set
    /** How dark it is where the eye is, and the sample of the main line it is at. */
    var dark = 0.0; private set
    var index = 0; private set
    private val b = V3(); private val touch = Touch(); private val w = Collision.Work()

    init {
        val found = ArrayList<Pair<Sight, Int>>()
        for (i in 1 until l.n) {
            if (l.ring[i] && !l.ring[i - 1]) found += Sight.LOOP to i
            val y = l.way[i]; if (y == l.way[i - 1] || l.ring[i]) continue
            when (y) { Way.RIBBON -> found += Sight.TWIST to i; Way.PIPE -> found += Sight.PIPE to i; Way.AIR -> found += Sight.LEAP to i; Way.CAVE -> found += Sight.CAVE to i; Way.DECK -> found += Sight.BRIDGE to i; Way.GROUND -> {} }
        }
        for (k in world.spec.falls) found += Sight.FALL to l.atKnot(k)
        val great = world.spec.greatLeap.let { if (it.isNaN()) -1 else l.atKnot(it) }
        val out = ArrayList<Shot>()
        if (film == 0 && world.spec.show.isNotEmpty()) { for ((k, says) in world.spec.show) out += shot(Sight.LEAP, l.atKnot(k), says); shots = out; short = out.takeLast(TOUR_LOOKS_SHORT) }
        else if (film > 0) { gather(found, film, out); shots = out; short = out }
        else {
            // the crater of a volcano, from over its rim; the ways that leave the course, by their names; of its leaps only the great one
            world.lava?.let { f -> world.spec.lava?.craters?.firstOrNull()?.let { c -> found += Sight.CRATER to (0 until l.n).minByOrNull { hypot(l.x[it] - c.x, l.z[it] - c.z) }!! } }
            for (b in world.spec.branches) found += Sight.WAY to l.atKnot((b.from + b.to) / 2)
            found.removeAll { it.first == Sight.LEAP }; if (great > 0) found += Sight.LEAP to great
            val take = ArrayList<Pair<Sight, Int>>(); fun apart(i: Int, far: Double) = take.all { val d = abs(l.s[it.second] - l.s[i]); min(d, l.length - d) > far }
            // (nothing by the start and the finish)
            fun away(i: Int) = l.s[i] > FROM_START && (if (l.closed) l.length else world.goal) - l.s[i] > FROM_START
            // (another kind each time, as long as there is one)
            while (take.size < TOUR_LOOKS) take += found.filter { q -> q !in take && away(q.second) && apart(q.second, 110.0) && take.all { it.first != q.first || abs(l.s[it.second] - l.s[q.second]) > 420 } && (q.second in 40 until l.n - 40) && (cranes(q.first) || clear(q.first, q.second)) }.maxByOrNull { q -> q.first.worth - 3.4 * take.count { it.first == q.first } }
                ?: (Sight.VIEW to ((40 until l.n - 40 step 4).filter { apart(it, 160.0) && away(it) && clear(Sight.VIEW, it) && l.roof[it] <= 0 }.maxByOrNull { l.y[it] } ?: (l.n * (take.size + 1) / 4)))
            for (q in take.sortedBy { it.second }) out += shot(q.first, q.second); shots = out
            val best = take.sortedByDescending { it.first.worth }.take(TOUR_LOOKS_SHORT).map { it.second }; short = out.filter { it.at in best }
        }
    }
    private fun cranes(s: Sight) = s == Sight.LOOP || s == Sight.TWIST || s == Sight.LEAP || s == Sight.BRIDGE || s == Sight.CRATER || s == Sight.WAY
    private fun shot(s: Sight, i: Int, says: String? = null): Shot { val ring = s == Sight.LOOP || s == Sight.TWIST; return Shot(s, i, if (ring) middle(i) else null, path(l.s[i] - s.lead), crane(s, i), says ?: if (s == Sight.WAY) world.spec.branches.minByOrNull { abs(l.atKnot((it.from + it.to) / 2) - i) }!!.name else s.label) }

    // ---- the ways beside the course ----
    /** The way at arc [a], [side] m to the right of it and [up] m over it (seen from above: a banked way leans nothing over). */
    private fun by(a: Double, side: Double, up: Double, out: V3): V3 {
        var e = a; if (l.closed) { while (e >= l.length) e -= l.length; while (e < 0) e += l.length }
        // (Line.at is only nearly right on a round course: the very sample before it, so that the eye goes evenly)
        var i = l.at(e); while (i < l.n - 1 && l.s[i + 1] <= e) i++; while (i > 0 && l.s[i] > e) i--
        val n = l.wrap(i + 1); val far = (if (n > i) l.s[n] else l.length) - l.s[i]; val f = if (far > .1) ((e - l.s[i]) / far).coerceIn(0.0, 1.0) else 0.0
        // (the way's direction over some metres: it stands off to the side by many, and every little turn of it would be felt)
        var tx = 0.0; var tz = 0.0; for (d in -8..9) { val q = l.wrap(i + d); val g = 1 - abs(d - f) / 9.6; if (g > 0) { tx += l.tx[q] * g; tz += l.tz[q] * g } }; val h = max(1e-6, hypot(tx, tz))
        return out.set(l.x[i] + (l.x[n] - l.x[i]) * f - tz / h * side, l.y[i] + (l.y[n] - l.y[i]) * f + up, l.z[i] + (l.z[n] - l.z[i]) * f + tx / h * side)
    }
    private fun soft(u: Double) = u * u * (3 - 2 * u)
    /** Evenly on, a little softer at both ends. */
    private fun even(u: Double) = .7 * u + .3 * soft(u)

    /** The finest free way for a sight, or null: then it is flown to along the course. */
    private fun crane(s: Sight, i: Int): Crane? {
        near = world.placed.plants.filter { abs(it.x - l.x[i]) < 190 && abs(it.z - l.z[i]) < 190 }
        val a0 = l.s[i]; val all = ArrayList<Pair<Double, Crane>>(); val m = V3()
        fun round(c: V3, from: Double, turn: Double, far0: Double, far1: Double, up0: Double, up1: Double, fov: Double) = Crane(fov) { u, e, g -> val k = even(u); val a = from + turn * k; val d = far0 + (far1 - far0) * k; e.set(c.x + sin(a) * d, c.y + up0 + (up1 - up0) * soft(u), c.z + cos(a) * d); g.set(c) }
        when (s) {
            Sight.LOOP, Sight.TWIST -> { val c = middle(i); val h = kotlin.math.atan2(-l.tx[i], -l.tz[i]); val r = if (s == Sight.LOOP) 46.0 else 50.0
                for (side in doubleArrayOf(1.0, -1.0)) for ((n, q) in listOf(1.0, 1.2, .85).withIndex()) for (up in doubleArrayOf(-4.0, 6.0, 16.0)) all += (n + up * .04) to round(c, h + side * .45, side * 1.45, r * q * 1.12, r * q, up, up + 9, 66.0) }
            Sight.LEAP -> { val gap = world.spec.jumps.firstOrNull { l.atKnot(it.at) == i }?.gap ?: world.spec.jumps.firstOrNull { it.at == world.spec.greatLeap }?.gap ?: 40.0
                // (a wide natural ravine: up along it from the side, low over its water or its fire, towards where the way leaps over it)
                if (world.spec.wild) for (side in doubleArrayOf(1.0, -1.0)) for ((n, d) in listOf(100.0 to 50.0, 84.0 to 42.0, 70.0 to 36.0).withIndex()) for ((k, up) in listOf(4.0, 9.0, 15.0).withIndex()) all += (-9 + n + k * .6 + (if (side > 0) 0.0 else .3)) to Crane(70.0) { u, e, g ->
                    by(a0 + gap * .5, side * (d.first + (d.second - d.first) * even(u)), 0.0, e); e.y = l.y[i] + up + 4 * soft(u); by(a0 + gap * (.5 + .3 * soft(u)), 0.0, 0.0, g); g.y = l.y[i] - 3 }
                // along beside it, over the drop: from before the lip on, a little up and out. The eye goes straight on, whatever the way does under it, and what it looks at goes on before it: the picture
                // turns evenly and only one way (8.1.0: they went by the line's own metres, which count the drop at the lip too, so there it swung back for a moment)
                val lx = l.x[i]; val lz = l.z[i]; val p0 = by(a0 - 34, 0.0, 0.0, V3()); val p1 = by(a0 + gap + 30, 0.0, 0.0, V3()); val dl = max(1e-6, hypot(p1.x - p0.x, p1.z - p0.z)); val ox = (p1.x - p0.x) / dl; val oz = (p1.z - p0.z) / dl
                for (side in doubleArrayOf(1.0, -1.0)) for ((n, w) in listOf(30.0, 24.0, 36.0, 19.0, 15.0).withIndex()) for (up in doubleArrayOf(5.0, 9.0, 14.0, 22.0, 30.0)) all += (n + up * .08) to Crane(68.0) { u, e, g ->
                    val k = even(u); val on = -34 + (34 + gap * .30) * k; val out = side * (w + 6 * soft(u)); e.set(lx + ox * on - oz * out, l.y[i] + up + 5 * soft(u), lz + oz * on + ox * out)
                    val to = gap * (.30 + .45 * k); g.set(lx + ox * to, l.y[i] + 2 - 5 * k, lz + oz * to) }
                // or from where one comes down, back up at the lip, going away from it and up
                for ((n, side) in listOf(4.0, -4.0, 0.0).withIndex()) all += (3.6 + n * .1) to Crane(64.0) { u, e, g -> val k = even(u); by(a0 + gap + 24 + 26 * k, side, 4.5 + 11 * k, e); by(a0, 0.0, 2.5, g) } }
            Sight.BRIDGE -> { var n = i; var q = 0; while (l.way[n] == Way.DECK && q++ < 200) n = l.wrap(n + 1); val far = if (n > i) l.s[n] - a0 else 60.0; val c = by(a0 + far / 2, 0.0, 1.0, V3()); val h = kotlin.math.atan2(-l.tx[i], -l.tz[i])
                for (side in doubleArrayOf(1.0, -1.0)) for ((k, d) in listOf(50.0, 38.0, 64.0).withIndex()) for (up in doubleArrayOf(-3.0, 5.0, 13.0)) all += (k + abs(up) * .05) to round(c, h + side * .75, side * 1.05, d * 1.15, d, up, up + 9, 64.0) }
            Sight.CRATER -> { val c = world.spec.lava!!.craters.first(); val m = V3(c.x, c.level + 4, c.z); for ((n, q) in listOf(.92, 1.05, .8, 1.2).withIndex()) for (from in 0 until 6) for (up in doubleArrayOf(62.0, 80.0)) all += (n + up * .02 + from * .01) to round(m, from * 1.05, .95, c.radius * q * 1.08, c.radius * q, up, up - 12, 70.0) }
            Sight.WAY -> { val b = world.route.branches.minByOrNull { abs(l.atKnot((it.branch!!.from + it.branch.to) / 2) - i) } ?: return null; val k = b.n / 2; val c = V3(b.x[k], b.y[k] + 1, b.z[k]); val h = kotlin.math.atan2(-b.tx[k], -b.tz[k])
                for (side in doubleArrayOf(1.0, -1.0)) for ((n, d) in listOf(44.0, 56.0, 34.0).withIndex()) for (up in doubleArrayOf(12.0, 20.0, 5.0)) for (at in doubleArrayOf(.75, 1.6)) all += (n + abs(up - 12) * .05 + at * .1) to round(c, h + side * at, side * 1.0, d * 1.15, d, up, up + 7, 66.0) }
            else -> return null
        }
        if (why != null) for (q in all.sortedBy { it.first }.take(40)) { bad = ""; good(q.second); why!!.append(" ").append(bad.ifEmpty { "ok" }) }
        return all.sortedBy { it.first }.firstOrNull { good(it.second) }?.second
    }

    private var near: List<com.woodlandweave.run.world.Plant> = emptyList()
    /** Clear of the ground, of rock and trees all the way, under no roof, and nothing before what it looks at. */
    var bad = ""
    private fun good(c: Crane): Boolean {
        val e = V3(); val g = V3(); val was = V3(); val n = 40
        for (k in 0..n) {
            c.on(k / n.toDouble(), e, g); if (e.y < world.terrain.height(e.x, e.z) + 2.2) { bad = "ground$k"; return false }
            if (k > 0 && world.collision.sweep(was.x, was.y, was.z, e.x, e.y, e.z, 1.0, touch, w) < 1) { bad = "hit$k"; return false }; was.set(e)
            for (p in near) { val d = hypot(p.x - e.x, p.z - e.z); if (d < 1.4 + 5.0 * p.scale && e.y < world.terrain.height(p.x, p.z) + 24.0 * p.scale) { bad = "tree$k"; return false } }
            if (k % 8 == 0) { val x = e.x + (g.x - e.x) * .85; val y = e.y + (g.y - e.y) * .85; val z = e.z + (g.z - e.z) * .85; if (world.collision.sweep(e.x, e.y, e.z, x, y, z, .3, touch, w) < .97) { bad = "seen$k"; return false }
                // (a tree close before it would fill the picture)
                val dx = g.x - e.x; val dz = g.z - e.z; val d = max(1e-6, hypot(dx, dz)); for (p in near) { val o = ((p.x - e.x) * dx + (p.z - e.z) * dz) / d; if (o < 0 || o > min(26.0, d)) continue
                    if (abs((p.x - e.x) * dz - (p.z - e.z) * dx) / d < 4.5 * p.scale + 1 && e.y + (g.y - e.y) * o / d < world.terrain.height(p.x, p.z) + 24.0 * p.scale) { bad = "before$k"; return false } } }
        }
        return true
    }

    /** Nothing of the course's rock or built things in the eye's way. */
    private fun free(p: Path): Boolean { val a = V3(); p.at(p.first, a); for (i in 1..32) { p.at(p.first + RUN * i / 32, b); if (world.collision.sweep(a.x, a.y, a.z, b.x, b.y, b.z, .8, touch, w) < 1) return false; a.set(b) }; return true }

    /** The best of each kind first, then more of them, none by another one; if there is little to see, the highest places too. In the order they lie along the course. */
    private fun gather(found: List<Pair<Sight, Int>>, most: Int, out: ArrayList<Shot>) {
        val take = ArrayList<Pair<Sight, Int>>(); fun apart(i: Int, far: Double = APART) = take.all { val d = abs(l.s[it.second] - l.s[i]); min(d, l.length - d) > far }
        val good = found.filter { it.second in 40 until l.n - 40 && clear(it.first, it.second) }
        for (round in 0..3) for (s in Sight.entries) if (take.size < most) good.firstOrNull { it.first == s && it !in take && apart(it.second) && free(path(l.s[it.second] - s.lead)) }?.let { take += it }
        fun open(i: Int): Boolean { var a = l.s[i] - Sight.VIEW.lead; while (a < l.s[i] + RUN) { val k = l.at(a); if (l.roof[k] > 0) return false; a += LOOK * 2 }; return true }
        while (take.size < 5) { val i = (40 until l.n - 40 step 4).filter { apart(it, 2.4 * APART) && clear(Sight.VIEW, it) && open(it) && free(path(l.s[it] - Sight.VIEW.lead)) }.maxByOrNull { l.y[it] } ?: break; take += Sight.VIEW to i }
        for (q in take.sortedBy { it.second }) out += shot(q.first, q.second)
    }

    /** No loop and no ribbon on the way the eye flies: there the line stands on its head. */
    private fun clear(s: Sight, i: Int): Boolean { val from = l.s[i] - s.lead; var a = from - 6; while (a <= from + RUN + 6) { val k = l.at(a); if (l.ring[k] || l.way[k] == Way.RIBBON) return false; a += LOOK }; return true }

    private fun middle(i: Int): V3 { var n = 0; val m = V3(); var k = i; while (k < l.n && (l.ring[k] || l.way[k] == Way.RIBBON) && n < 120) { m.x += l.x[k]; m.y += l.y[k]; m.z += l.z[k]; n++; k++ }; return if (n > 0) m.scale(1.0 / n) else m.set(l.x[i], l.y[i], l.z[i]) }

    /**
     * The way of the eye: the course's own, [HIGH] over it in the open, lower under every roof in time, in the middle of a pipe; smoothed (a leap's lip is a step in the line). [first]: where the
     * flight begins on it; [far]: how far (m) along it every point is.
     */
    class Path(val x: DoubleArray, val y: DoubleArray, val z: DoubleArray, val h: DoubleArray, val i: IntArray, val far: DoubleArray, val first: Double) {
        fun at(d: Double, out: V3, low: Double = 0.0): Int {
            var k = 0; while (k < far.size - 2 && far[k + 1] < d) k++
            val f = ((d - far[k]) / max(far[k + 1] - far[k], 1e-6)).coerceIn(0.0, 1.0)
            out.set(x[k] + (x[k + 1] - x[k]) * f, y[k] + (y[k + 1] - y[k]) * f - (h[k] + (h[k + 1] - h[k]) * f) * low, z[k] + (z[k + 1] - z[k]) * f); return i[k]
        }
    }
    private fun path(from: Double): Path {
        val i = ArrayList<Int>(); var k = l.at(from - 24); var go = 0.0
        while (go < RUN + 24 + 70) { i += k; val n = l.wrap(k + 1); if (n == k || l.ring[n] || l.way[n] == Way.RIBBON) break; go += V3(l.x[n] - l.x[k], l.y[n] - l.y[k], l.z[n] - l.z[k]).len(); k = n }
        val n = i.size; val free = DoubleArray(n) { q -> val j = i[q]; if (l.way[j] == Way.PIPE) 8.5 else if (l.roof[j] > 0 && !l.hole[j]) min(HIGH, l.roof[j] * .42) else HIGH }
        val h = soft(DoubleArray(n) { q -> var m = HIGH; for (d in -7..7) m = min(m, free[(q + d).coerceIn(0, n - 1)]); m })
        val x = soft(DoubleArray(n) { l.x[i[it]] }); val z = soft(DoubleArray(n) { l.z[i[it]] }); 
        // (never lower than well over the ground: a kicker's ramp stands higher than the line; looked for 14 m round, so it is over it in time)
        val lift = DoubleArray(n) { q -> val j = i[q]; if (l.way[j] == Way.PIPE || l.roof[j] > 0) 0.0 else max(0.0, world.terrain.height(l.x[j], l.z[j]) + 6.0 - l.y[j] - h[q]) }
        val up = soft(DoubleArray(n) { q -> var m = 0.0; for (d in -7..7) m = max(m, lift[(q + d).coerceIn(0, n - 1)]); m })
        val y = soft(DoubleArray(n) { l.y[i[it]] }).also { for (q in 0 until n) it[q] += h[q] + up[q] }
        val far = DoubleArray(n); for (q in 1 until n) far[q] = far[q - 1] + V3(x[q] - x[q - 1], y[q] - y[q - 1], z[q] - z[q - 1]).len()
        return Path(x, y, z, h, i.toIntArray(), far, far[min(12, n - 1)])
    }
    /** Twice the mean of 11: no corner is left. */
    private fun soft(v: DoubleArray): DoubleArray { var a = v; repeat(2) { val w = a; a = DoubleArray(w.size) { q -> var s = 0.0; val r = min(5, min(q, w.size - 1 - q)); for (d in -r..r) s += w[q + d]; s / (2 * r + 1) } }; return a }

    /** The looks: [t] 0..1 through all of them, or through the [short] ones. */
    fun fly(t: Double, brief: Boolean = false) {
        val list = if (brief) short else shots; val q = (t.coerceIn(0.0, .99999)) * list.size; fly(list[q.toInt()], q - floor(q))
    }
    /** Look [k], [u] 0..1 of it. */
    fun fly(k: Int, u: Double) = fly(shots[k], u)
    private fun fly(shot: Shot, u: Double) {
        now = shot; (shot.crane as Crane?)?.let { c -> c.on(u, eye, target); up.set(0.0, 1.0, 0.0); fov = c.fov; dark = 0.0; index = shot.at; return }
        val p = shot.path; val d = p.first + RUN * u
        index = p.at(d, eye)
        val low = world.terrain.height(eye.x, eye.z); if (l.way[index] != Way.PIPE && l.roof[index] <= 0 && eye.y < low + 1.0) eye.y = low + 1.0
        // ahead along the way, a little down; a loop is looked at as a whole
        target.set(0.0, 0.0, 0.0); for (j in 1..4) { p.at(d + 14.0 * j, b, .75); target.x += b.x / 4; target.y += b.y / 4; target.z += b.z / 4 }
        shot.middle?.let { m -> target.set(target.x + (m.x - target.x) * .85, target.y + (m.y - target.y) * .85, target.z + (m.z - target.z) * .85) }
        up.set(0.0, 1.0, 0.0); fov = 74.0; dark = l.dark[index]
    }

    /**
     * The orbs stand at the line, and it is counted down: the race has begun for the eye (his wish: gone in 8.0.5, back in 8.1.0). [u] 0..1. [body] is the orb, ([toEye], [toTarget], [toUp], [toFov]) the race's own view of it, which is what it ends in.
     */
    fun settle(u: Double, body: PodBody, toEye: V3, toTarget: V3, toUp: V3, toFov: Double) {
        val k = u.coerceIn(0.0, 1.0); val e = k * k * k * (k * (k * 6 - 15) + 10); val o = body.race.orb; val px = body.x; val py = o.y + ORB_R; val pz = body.z
        // from before the orb round to behind it, from far to near
        val far = 1 - e; val turn = TURN * far; val bx = -o.nose.x * 9 * (1 + .5 * far); val by = 2.4 + 3.2 * far; val bz = -o.nose.z * 9 * (1 + .5 * far)
        val dx = bx * far + (toEye.x - px) * e; val dy = by * far + (toEye.y - py) * e; val dz = bz * far + (toEye.z - pz) * e
        val x = dx * cos(turn) + dz * sin(turn); val z = -dx * sin(turn) + dz * cos(turn)
        val free = if (far < 1e-3) 1.0 else world.collision.sweep(px, py + .6, pz, px + x, py + max(dy, .8), pz + z, 0.45, touch, w).let { it + (1 - it) * e * e }
        eye.set(px + x * free, py + dy * free, pz + z * free)
        val floor = world.terrain.height(eye.x, eye.z) + .5; if (far > 1e-3 && eye.y < floor && world.main.roof[body.race.orb.spot.i] <= 0) eye.y = floor
        target.set(px + (toTarget.x - px) * e, py + .3 * far + (toTarget.y - py) * e, pz + (toTarget.z - pz) * e)
        up.set(toUp.x * e, 1 - e + toUp.y * e, toUp.z * e).unit(); fov = 62.0 + (toFov - 62.0) * e; dark = world.darkAt(o.spot); index = o.spot.i
    }

    companion object {
        var why: StringBuilder? = null
        private const val APART = 90.0
        /** How far (m) each flight goes; how high (m) over the way in the open. */
        const val RUN = 60.0; const val HIGH = 9.5
        private const val LOOK = 2.0; private const val TURN = 2.7
        /** So far (m) along the course from its start and its finish everything lies that is shown before a race. */
        const val FROM_START = 170.0
    }
}
