/*
 * Woodland Weave Run - sim/Film.kt
 * The menu's film (6.5.0): behind the menu the eye flies slowly over what the forest, or the course on the card, is known for. No run and no race is shown and nothing is recorded: these are looks at
 * the places. In the running modes they are the sights of the land that is picked (of all lands for "Random"): in at a cave's mouth, up to a waterfall, low over a lake, round a summit and round the
 * volcano's rim, along a gorge's floor, through the wood itself; in Freeroam also the gates and the black holes. On a course they are its loops, pipes, leaps, falls and caves (CourseTour).
 * [WildFilm.plan] thinks one look out (not on the game's thread: it may make its ground), tried against trunks, crowns and the land. Pure Kotlin: FilmTest.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Sight
import com.woodlandweave.run.world.SightKind
import com.woodlandweave.run.world.Sights
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** One look: where the eye is and what it looks at, [t] s after it began. */
interface Look { val name: String; val secs: Double; fun at(t: Double, eye: V3, target: V3) }

/** A look along points that lie evenly in time, gone through as one soft curve. [ground]: the piece of the wilds it is in. */
class CurveLook(override val name: String, override val secs: Double, private val e: Array<V3>, private val g: Array<V3>, val ground: WildPatch) : Look {
    override fun at(t: Double, eye: V3, target: V3) { val u = (t / secs).coerceIn(0.0, 1.0) * (e.size - 1); curve(e, u, eye); curve(g, u, target) }
    private fun curve(p: Array<V3>, u: Double, out: V3) {
        val i = min(p.size - 2, floor(u).toInt()); val f = u - i; val a = p[i]; val b = p[i + 1]
        val o = if (i > 0) p[i - 1] else V3(2 * a.x - b.x, 2 * a.y - b.y, 2 * a.z - b.z); val c = if (i + 2 < p.size) p[i + 2] else V3(2 * b.x - a.x, 2 * b.y - a.y, 2 * b.z - a.z)
        fun k(p0: Double, p1: Double, p2: Double, p3: Double) = .5 * (2 * p1 + (p2 - p0) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f * f + (3 * p1 - p0 - 3 * p2 + p3) * f * f * f)
        out.set(k(o.x, a.x, b.x, c.x), k(o.y, a.y, b.y, c.y), k(o.z, a.z, b.z, c.z))
    }
    val first get() = e[0]
}

/** The looks at the wilds, one after the other. [make]: works the ground round a place out. */
class WildFilm(private val at: StartPlace, private val start: Start, private val free: Boolean, private val thick: Double, private val r: Random = Random, private val make: (Double, Double) -> WildPatch = Footing::make) {
    private var n = 0; private var lastKind = ""; private var lastLand = -1; private val seen = ArrayList<String>()

    /** The next look. The first is from where the run will begin, the way he will go. */
    fun plan(ground: WildPatch? = null): CurveLook? {
        val k = n++
        if (k == 0) { val g = ground?.takeIf { near(it, start.x, start.z) } ?: make(start.x, start.z); for (long in doubleArrayOf(21.0, 13.0, 8.0)) lane(g, "start", start.x, start.z, start.heading, long, 4.5 + long / 7, 1.9, 2.0 + long / 16, false)?.let { lastLand = start.land; return it } }
        for (t in 0 until 18) { val q = pick(k, t) ?: continue; if (q.name in seen && (t < 7 || q.name in seen.takeLast(2))) continue; val l = look(q) ?: continue; seen += q.name; if (seen.size > 24) seen.removeAt(0); lastKind = q.kind; lastLand = q.land; return l }
        return null
    }

    private class Place(val name: String, val kind: String, val land: Int, val x: Double, val z: Double, val sight: Sight? = null, val heading: Double = 0.0)

    /** Something to see: by turns a sight and the land itself, another kind and (of all lands) another land than before. */
    private fun pick(k: Int, t: Int): Place? {
        if (free && k % 4 == 3 && t < 4) things()?.let { return it }
        val fits = Sights.all.filter { at.land < 0 && at != StartPlace.CENTRE || it.land == at.land || at.land == Wilds.VOLCANIC && it.kind == SightKind.CRATER }
        if ((k % 3 != 0) == (t % 3 != 2) && fits.size > (if (k % 3 == 1) 0 else 2)) {   // (what cannot be looked at from anywhere is left for the other)
            // (each kind as often as the others, however many there are of it)
            val kinds = fits.map { it.kind }.distinct().filter { it.name != lastKind || t > 6 }; if (kinds.isEmpty()) return null; val kind = kinds[r.nextInt(kinds.size)]
            val q = fits.filter { it.kind == kind && (it.land != lastLand || at.land >= 0 || t > 6) }; if (q.isEmpty()) return null; val s = q[r.nextInt(q.size)]; return Place(s.name, s.kind.name, s.land, s.x, s.z, s)
        }
        val land = if (at.land >= 0) at else StartPlace.entries.filter { it.land >= 0 && it.land != lastLand }.let { it[r.nextInt(it.size)] }
        val s = if (land == StartPlace.CENTRE) (0 until 200).firstNotNullOfOrNull { val x = (r.nextDouble() - .5) * 900; val z = (r.nextDouble() - .5) * 900; if (Wilds.kind(x, z) == Wilds.WOOD && Wilds.free(x, z)) Start(x, z, r.nextDouble() * 2 * PI, Wilds.WOOD) else null } ?: return null else Starts.pick(land, -1, r)
        return Place("land${s.x.toInt()}:${s.z.toInt()}", "LAND", s.land, s.x, s.z, null, s.heading)
    }

    /** What Freeroam has besides: a gate, a day gate, a black hole, a ring of light. */
    private fun things(): Place? {
        for (t in 0 until 30) { val x = (r.nextDouble() - .5) * Wilds.SIZE; val z = (r.nextDouble() - .5) * Wilds.SIZE
            val (kind, px, pz) = when (r.nextInt(4)) { 0 -> gatesAround(x, z).firstOrNull()?.let { Triple("GATE", it.x, it.z) }; 1 -> dayGatesAround(x, z).firstOrNull()?.let { Triple("DAYGATE", it.x, it.z) }; 2 -> holesAround(x, z).firstOrNull()?.let { Triple("HOLE", it.x, it.z) }; else -> secretsAround(x, z).firstOrNull()?.let { Triple("SECRET", it.x, it.z) } } ?: continue
            val land = Wilds.kind(px, pz); if (kind == lastKind || at.land >= 0 && land != at.land || abs(px) > Wilds.SIZE / 2 || abs(pz) > Wilds.SIZE / 2) continue; return Place("$kind${px.toInt()}:${pz.toInt()}", kind, land, px, pz) }
        return null
    }

    private fun near(g: WildPatch, x: Double, z: Double) = max(abs(g.x - x), abs(g.z - z)) < 30

    private fun look(p: Place): CurveLook? {
        val c = p.sight?.cave; val turn = r.nextDouble() * 2 * PI; val way = if (r.nextBoolean()) 1.0 else -1.0
        when (p.kind) {
            "CAVE" -> return ride(p.name, c!!)
            "FALL" -> { val f = c!!.built.placed.falls.firstOrNull() ?: return null; val g = make(f.x - f.dx * 20, f.z - f.dz * 20)
                // up to it from outside, a little from one side
                return best((-5..5).flatMap { k -> listOf(1.0, -1.0).map { s -> val a = atan2(-f.dx * s, -f.dz * s) + k * .13; Try(g, p.name, 8.5, { u -> val d = 44.0 - 27.0 * u; V3(f.x + sin(a) * d, 0.0, f.z + cos(a) * d) }, { u -> 2.4 + 1.4 * u }, V3(f.x, 0.0, f.z), 5.0, if (s > 0) 0.0 else 40.0) } }) }
            "WATER" -> { val s = p.sight!!; val y = Wilds.pondAt(s.x, s.z)?.level ?: return null; val g = make(s.x, s.z); val d = min(30.0, s.r * .62)
                return best((0 until 12).map { val a = turn + it * PI / 6; Try(g, p.name, 9.0, { u -> V3(s.x + sin(a) * d * (1.15 - 1.9 * u), 0.0, s.z + cos(a) * d * (1.15 - 1.9 * u)) }, { u -> 2.3 + 1.8 * u }, V3(s.x - sin(a) * s.r * 1.6, 0.0, s.z - cos(a) * s.r * 1.6), 5.0, 0.0, y) }) }
            "SUMMIT" -> { val s = p.sight!!; val g = make(s.x, s.z); return best((0 until 10).map { round(g, p.name, s.x, s.z, 40.0, 13.0, turn + it * PI / 5, way * .85, 9.0, 1.0) }) }
            "CRATER" -> { val g = make(Volcano.X + sin(turn) * 60, Volcano.Z + cos(turn) * 60); return best((-2..2).map { round(g, p.name, Volcano.X, Volcano.Z, Volcano.RIM + 11, 13.0, turn + it * .12, way * .62, 9.5, -2.0) }) }
            "GORGE" -> { val s = p.sight!!; return along(p.name, s.x, s.z, turn) }
            "LAND" -> return along(p.name, p.x, p.z, p.heading)
            else -> { val g = make(p.x, p.z); val low = p.kind == "SECRET" || p.kind == "DAYGATE"
                val facing = if (p.kind == "GATE") gatesAround(p.x, p.z).firstOrNull { it.x == p.x && it.z == p.z }?.angle ?: turn else turn
                return best((0 until 12).map { round(g, p.name, p.x, p.z, if (p.kind == "HOLE") 19.0 else 13.0, if (low) 5.0 else 3.2, facing + (if (p.kind == "GATE") (it % 4 - 1.5) * .3 + (it / 4) * PI else it * PI / 6), way * .7, 8.0, if (p.kind == "GATE") 4.0 else if (low) .5 else 2.0, own = 7.0) }) }
        }
    }

    /** Along the land: the way it lies most even and open, a little up and round. */
    private fun along(name: String, x: Double, z: Double, h: Double): CurveLook? {
        val g = make(x, z); var least: CurveLook? = null; var cost = 1e9
        for (long in doubleArrayOf(34.0, 25.0, 17.0)) { if (least != null) break; for (k in 0 until 14) { val a = h + (if (k % 2 == 0) 1 else -1) * ((k + 1) / 2) * PI / 7
            val l = lane(g, name, x + sin(a) * long * .45, z + cos(a) * long * .45, a, long, 4.5 + long * .12, 2.1, 2.6 + long * .06, true) ?: continue
            var c = blocked(g, l) * 1.0; for (i in 0..6) c += abs(g.terrain.height(x - sin(a) * i * 9, z - cos(a) * i * 9) - g.terrain.height(x, z)) * .10; if (c < cost) { cost = c; least = l } } }
        return least
    }

    /** Straight on from (x, z) the way [h], [long] m; clear of the trunks, with a bend if it takes one. */
    private fun lane(g: WildPatch, name: String, x: Double, z: Double, h: Double, long: Double, secs: Double, low: Double, high: Double, any: Boolean): CurveLook? {
        val fx = -sin(h); val fz = -cos(h)
        for (b in if (any) doubleArrayOf(3.0, -3.0, 6.0, -6.0, 0.0, 9.0, -9.0) else doubleArrayOf(0.0, 1.5, -1.5, 3.0, -3.0, 5.0, -5.0)) {
            fun on(u: Double): V3 { val d = long * u; val s = b * u * u; return V3(x + fx * d - fz * s, 0.0, z + fz * d + fx * s) }
            curve(Try(g, name, secs, ::on, { u -> low + (high - low) * u * u * (3 - 2 * u) }, null, 0.0, 0.0))?.let { return it }
        }
        return null
    }

    private fun round(g: WildPatch, name: String, x: Double, z: Double, far: Double, high: Double, a0: Double, span: Double, secs: Double, lookY: Double, own: Double = 0.0) =
        Try(g, name, secs, { u -> val a = a0 + span * (u - .5); val d = far * (1.08 - .16 * u); V3(x + sin(a) * d, 0.0, z + cos(a) * d) }, { u -> high * (1.1 - .2 * u) }, V3(x, 0.0, z), lookY, 0.0, own = own, over = if (high > 9 && own == 0.0) max(g.terrain.height(x, z), -1e9) else Double.NaN)

    /**
     * A look to be tried: [on] its way over the ground by its share, [high] over it; it looks at [to] ([lookY] over the ground there), or, without one, on along its way. [level]: a water's; [cost]: what
     * speaks against it; [own]: the clearing the game makes round what is looked at; [over]: the height it is measured from instead of the ground (a summit's, a crater's).
     */
    private class Try(val g: WildPatch, val name: String, val secs: Double, val on: (Double) -> V3, val high: (Double) -> Double, val to: V3?, val lookY: Double, val cost: Double, val level: Double = Double.NaN, val own: Double = 0.0, val over: Double = Double.NaN)

    private fun best(all: List<Try>): CurveLook? { var b: CurveLook? = null; var c = 1e9; for (t in all) { val l = curve(t) ?: continue; val k = t.cost + blocked(t.g, l, t); if (k < c) { c = k; b = l } }; return b }

    /** Its points, over the ground and evened out; null when something stands in the way. */
    private fun curve(t: Try): CurveLook? {
        val g = t.g.terrain; val way = Array(N + 1) { t.on(it / N.toDouble()) }
        fun floor(x: Double, z: Double): Double { val y = g.height(x, z); return if (!t.level.isNaN()) max(y, t.level) else y }
        val low = DoubleArray(N + 1) { k -> var y = -1e9; for (d in -2..2) { val p = way[(k + d).coerceIn(0, N)]; for (q in 0..4) y = max(y, floor(p.x + (if (q == 1) 2.5 else if (q == 2) -2.5 else 0.0), p.z + (if (q == 3) 2.5 else if (q == 4) -2.5 else 0.0))) }; y }
        for (k in 0..N) { val p = way[k]; if (!g.inside(p.x, p.z)) return null; if (caves(t.g, p.x, p.z)) return null
            var y = 0.0; var m = 0; for (d in -3..3) { y += low[(k + d).coerceIn(0, N)]; m++ }; val u = k / N.toDouble()
            p.y = max(y / m, low[k] - .3) + t.high(u); if (!t.over.isNaN()) p.y = max(p.y - t.high(u) + 5, t.over + t.high(u)) }
        soft(way); for (k in 0..N) if (way[k].y < floor(way[k].x, way[k].z) + 1.2) return null
        if (Volcano.gap(way[N / 2].x, way[N / 2].z) < 4 && t.over.isNaN()) return null
        if (hits(way, t)) return null
        val aim = Array(N + 1) { k ->
            if (t.to != null) V3(t.to.x, (if (t.level.isNaN()) (if (t.over.isNaN()) g.height(t.to.x, t.to.z) else t.over) else t.level) + t.lookY, t.to.z)
            else { val a = way[max(0, k - 2)]; val b = way[min(N, k + 2)]; val l = max(1e-6, hypot(b.x - a.x, b.z - a.z)); val x = way[k].x + (b.x - a.x) / l * AHEAD; val z = way[k].z + (b.z - a.z) / l * AHEAD
                V3(x, way[k].y + ((g.height(x, z) + 3.2 - way[k].y).coerceIn(-9.0, 9.0)) * .55, z) } }
        soft(aim); return CurveLook(t.name, t.secs, way, aim, t.g)
    }
    private fun soft(p: Array<V3>) { repeat(3) { val c = Array(p.size) { i -> val a = p[max(0, i - 1)]; val b = p[min(p.size - 1, i + 1)]; if (i == 0 || i == p.size - 1) p[i].copy() else V3((a.x + 2 * p[i].x + b.x) / 4, (a.y + 2 * p[i].y + b.y) / 4, (a.z + 2 * p[i].z + b.z) / 4) }; for (i in p.indices) p[i] = c[i] } }
    private fun V3.copy() = V3(x, y, z)
    /** By a cave's hill or in it: only [ride] goes there. */
    private fun caves(g: WildPatch, x: Double, z: Double) = g.caves.any { val c = it.cave; val dx = x - it.sx - c.x; val dz = z - it.sz - c.z; hypot(dx, dz) < c.len / 2 + 34 && c.place(x - it.sx, z - it.sz, 22.0).let { i -> i >= 0 && c.roofed(i) } }

    private fun trees(x: Double, z: Double, cells: Int) = treesAround(floor(x / CELL).toInt(), floor(z / CELL).toInt(), thick, cells).filter { !it.isSunk && it.offLava && !it.isBare }
    /** A trunk or a stone in the eye's way, or a crown when it flies among them. */
    private fun hits(way: Array<V3>, t: Try): Boolean {
        val m = way[N / 2]; val cells = (way.maxOf { hypot(it.x - m.x, it.z - m.z) } / CELL).toInt() + 3
        val x = t.to?.x ?: 0.0; val z = t.to?.z ?: 0.0
        for (q in trees(m.x, m.z, cells)) { if (t.own > 0 && hypot(q.x - x, q.z - z) < t.own) continue
            val y = Wilds.floor(q.x, q.z); val trunk = max(q.collisionRadii.first, if (q.stone()) q.outline.first else 0.0) + 1.0
            val crown = 1.0 + q.scale * when (min(2, floor(hash(floor(q.x).toInt(), floor(q.z).toInt(), 200) * 3).toInt())) { 1 -> 4.0; 2 -> 8.0; else -> 7.0 }
            for (p in way) { val d = hypot(p.x - q.x, p.z - q.z); if (d < trunk || p.y - y in 5.2..(24.0 * q.scale) && !q.stone() && d < crown) return true } }
        return false
    }
    /** How much stands between the eye and what it looks at (the land itself counts most). */
    private fun blocked(g: WildPatch, l: CurveLook, t: Try? = null): Double {
        var c = 0.0; val e = V3(); val a = V3()
        for (k in 0..4) { l.at(l.secs * k / 4, e, a); val dx = a.x - e.x; val dz = a.z - e.z; val d = max(1e-6, hypot(dx, dz)); val far = min(d, 60.0)
            for (i in 1..11) { val u = i / 12.0 * far / d; if (g.terrain.height(e.x + dx * u, e.z + dz * u) > e.y + (a.y - e.y) * u + .3) { c += 1.5; break } }
            for (q in trees(e.x, e.z, 5)) { if (t != null && t.own > 0 && t.to != null && hypot(q.x - t.to.x, q.z - t.to.z) < t.own) continue; val along = ((q.x - e.x) * dx + (q.z - e.z) * dz) / d; if (along < .5 || along > min(far, 26.0)) continue; val side = abs((q.x - e.x) * dz - (q.z - e.z) * dx) / d; val w = q.outline.first + along * .16; if (side < w) c += .5 * (1 - side / w) + (if (along < 8) .6 else 0.0) } }
        return c
    }

    /** From before a cave's mouth into it, along its own way. */
    private fun ride(name: String, c: com.woodlandweave.run.world.WildCave): CurveLook? {
        val b = c.built; val l = b.line; val g = make(l.x[b.first], l.z[b.first]); val long = min(30.0 + 34.0, l.s[b.last] - l.s[b.first] + 20)
        for (back in booleanArrayOf(r.nextBoolean()).let { booleanArrayOf(it[0], !it[0]) }) {
            fun on(d: Double): Int { val s = if (back) l.s[b.last] + BEFORE - d else l.s[b.first] - BEFORE + d; return l.at(s) }
            fun p(d: Double, h: Double): V3 { val i = on(d); return V3(l.x[i], l.y[i] + h, l.z[i]) }
            val patch = if (back) make(l.x[b.last], l.z[b.last]) else g
            val way = Array(N + 1) { val u = it / N.toDouble(); p(long * u, 2.6 - .4 * u) }; val aim = Array(N + 1) { p(long * it / N + 15.0, 2.9) }
            for (k in 0..N) way[k].y = max(way[k].y, patch.terrain.height(way[k].x, way[k].z) + 1.7)
            repeat(3) { soft(way); soft(aim) }
            // (round the pillars: aside from each that is by the way, softly)
            val posts = trees(way[N / 2].x, way[N / 2].z, 10).filter { Footing.pillarAt(it) && c.place(it.x, it.z, 4.0).let { i -> i >= 0 && c.roofed(i) } }.map { Tree(it.x, it.z, it.scale, "p" + it.id) }; val side = DoubleArray(N + 1)
            for (k in 0..N) { val i = on(long * k / N); val h = max(1e-6, hypot(l.tx[i], l.tz[i])); val nx = -l.tz[i] / h; val nz = l.tx[i] / h; val room = max(0.0, l.half[i] - 2.4); if (!c.roofed(i)) continue
                var gap = -9.0; var o = -3.6; while (o <= 3.6) { if (abs(o) <= room) { val x = way[k].x + nx * o; val z = way[k].z + nz * o; val m = min(3.2, posts.minOfOrNull { hypot(it.x - x, it.z - z) - it.outline.first } ?: 9.0) - .12 * abs(o); if (m > gap) { gap = m; side[k] = o } }; o += .4 } }
            var s = side; repeat(4) { val w = s; s = DoubleArray(N + 1) { k -> (w[max(0, k - 2)] + w[max(0, k - 1)] + w[k] + w[min(N, k + 1)] + w[min(N, k + 2)]) / 5 } }
            for (k in 0..N) { val i = on(long * k / N); val h = max(1e-6, hypot(l.tx[i], l.tz[i])); way[k].x -= l.tz[i] / h * s[k]; way[k].z += l.tx[i] / h * s[k] }
            soft(way); if (way.any { w -> posts.any { hypot(it.x - w.x, it.z - w.z) < it.outline.first + .5 } }) continue
            if (way.any { !patch.terrain.inside(it.x, it.z) }) continue
            return CurveLook(name, 9.5, way, aim, patch)
        }
        return null
    }

    companion object { const val N = 32; private const val AHEAD = 20.0; private const val BEFORE = 27.0 }
}

/** A course's looks: the flights of its tour (CourseTour), slower. */
class CourseFilm(val tour: CourseTour) {
    private var k = -1
    /** The next one's number. */
    fun next(): Int { k = (k + 1) % tour.shots.size; return k }
    companion object { const val PARTS = 7; const val SECS = 6.5 }
}
