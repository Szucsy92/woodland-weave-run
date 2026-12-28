/*
 * Woodland Weave Run - world/Line.kt
 * The Track Geometry System: a course's line in space, sampled every couple of metres, with a full frame (the way on, up) at every sample, so a
 * bank, a drop, a loop and a pipe are all the same thing to whoever follows it. The main line and its branches are both a [Line]; [Route]
 * holds them together and answers "where on the course is this point".
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The distance between two samples of a line (m). */
const val LINE_STEP = 2.0
/** The speed (m/s) the corners are banked for, and the gravity the banking reckons with. */
private const val BANK_SPEED = 36.0
private const val BANK_MAX = 0.40
/** The paces (m/s) at which the flights are reckoned: from a slow run-up to the fastest boost down a mountain. */
private val FLIGHT_PACES = doubleArrayOf(24.0, 34.0, 44.0, 54.0, 64.0, 75.0, 88.0)
/** So much more room than the highest flight (m, from the orb's foot): itself, its hover, and the eye over it. */
private const val FLIGHT_ROOM = 4.6
/** The share of a hall's height that is left at the edge of the way, at the lowest dent of its roof. */
private const val HALL_SHARE = 0.72
/** A glass pipe's radius, and half the way in it (m). */
const val PIPE_R = 9.0
const val PIPE_HALF = 6.0

/** A kicker as it lies on the line: its lip at arc [s]; [wide]: from its middle to its edge (m), [tilt]: how it leans (KickSpec).
 * [lee] over 0: it is a hill of the land, no ramp (8.0.5): behind the crest it falls away over so many metres instead of breaking off, its crest is not straight, its height not the same everywhere, and one that does not go across
 * the whole way rises and falls softly at its sides. 0: the lip of a chasm. */
class Kick(val s: Double, val rise: Double, val run: Double, val lane: Double, val half: Double, val tilt: Double = 0.0, val wide: Double = 1.0, val lee: Double = 0.0)

class Line(val closed: Boolean, val branch: BranchSpec?, val n: Int) {
    val x = DoubleArray(n); val y = DoubleArray(n); val z = DoubleArray(n)
    /** The way on (unit). */
    val tx = DoubleArray(n); val ty = DoubleArray(n); val tz = DoubleArray(n)
    /** Up, square to the way (unit): tilted in a banked corner, turning all the way round in a loop. */
    val ux = DoubleArray(n); val uy = DoubleArray(n); val uz = DoubleArray(n)
    /** Half the way's width (m). */
    val half = DoubleArray(n)
    val way = Array(n) { Way.GROUND }
    /** Arc length from the start (m), and the knot number of each sample. */
    val s = DoubleArray(n); val u = DoubleArray(n)
    /** The same place on the main line (m along it): for the main line [s] itself. */
    val main = DoubleArray(n)
    /** The metres its chance is thrown by: [s]; in a passage of Infinity they are counted from its middle, so that it comes out the same on both sides (world/Infinity.kt). */
    val dice = DoubleArray(n)
    /** The height of the cave's roof over the floor (m; 0 in the open), and how dark it is there (0 at a mouth or an opening, 1 well inside). */
    val roof = DoubleArray(n); val dark = DoubleArray(n)
    /** How high over the way an orb can fly there (m; see [reckonFlights]): so much room is kept free over it. 0: it stays on the ground. And 0..1 how upright a cave's walls stand for that. */
    val fly = DoubleArray(n); val tall = DoubleArray(n)
    /** Whether the cave is open to the sky there; and how deep a pit goes down in it (a leap or a bridge in a cave; 0: none). */
    val hole = BooleanArray(n); val pit = DoubleArray(n)
    /** Within how many metres the banks rise to the country. */
    val shoulder = DoubleArray(n)
    /** On a loop's ring: it stands over ground that belongs to its way in and out. */
    val ring = BooleanArray(n)
    /** How sharply it turns (1/m, + to the right). */
    val curve = DoubleArray(n)
    /** How much the ground here is the chute into a pipe (0..1). */
    val mouth = DoubleArray(n)
    var length = 0.0
    var kicks: List<Kick> = emptyList()
    val holes = ArrayList<IntRange>()

    fun wrap(i: Int) = if (closed) ((i % n) + n) % n else i.coerceIn(0, n - 1)
    /** The sample at arc length [a] (wrapped round a closed line, held at the ends of an open one). */
    fun at(a: Double): Int {
        if (closed) return wrap(floor(a / length * n + 0.5).toInt())
        var lo = 0; var hi = n - 1
        if (a <= 0) return 0
        while (lo < hi) { val m = (lo + hi + 1) / 2; if (s[m] <= a) lo = m else hi = m - 1 }
        return if (lo < n - 1 && a - s[lo] > s[lo + 1] - a) lo + 1 else lo
    }
    fun atKnot(k: Double): Int { var lo = 0; var hi = n - 1; while (lo < hi) { val m = (lo + hi) / 2; if (u[m] < k) lo = m + 1 else hi = m }; return lo }
    /** Metres along it at knot [k], between its samples too. */
    fun arcOf(k: Double): Double { val i = atKnot(k); if (i == 0) return s[0]; val f = ((k - u[i - 1]) / (u[i] - u[i - 1]).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0); return mix(s[i - 1], s[i], f) }
    /**
     * Places every [step] m from [from] on, up to [to]: the metres and a number of its own for each. In a passage they are counted from its middle.
     */
    fun every(step: Double, from: Double, to: Double, f: (Double, Int) -> Unit) {
        var a = from; var k = 0
        while (a < to) {
            k++; val i = at(a); val off = dice[i] - s[i]
            if (off == 0.0) { f(a, k); a += step; continue }
            // (into the passage's own steps, and out of them again)
            val q = kotlin.math.ceil((a + off) / step - 1e-6); val b = q * step - off; if (b >= to) return; f(b, q.toInt()); a = b + step - 1e-3
        }
    }
    /** The unit vector to the right of the way at sample [i]. */
    fun right(i: Int, out: V3): V3 = out.set(ty[i] * uz[i] - tz[i] * uy[i], tz[i] * ux[i] - tx[i] * uz[i], tx[i] * uy[i] - ty[i] * ux[i])
    /** How high the kickers raise the floor at arc [a], [l] m right of the line. */
    fun kick(a: Double, l: Double): Double {
        var best = 0.0
        for (k in kicks) {
            var d = k.s - a
            if (closed) { if (d > length / 2) d -= length else if (d < -length / 2) d += length }
            if (d < -k.lee - 4 || d >= k.run + 4) continue
            if (k.lee > 0) { val p = k.s * .37; d += 1.7 * sin(l * .19 + p) + .8 * sin(l * .47 + 2.3 * p)   // (the crest's line; .37: every hill has its own)
                if (d <= -k.lee || d >= k.run) continue
                val over = k.rise * (1 + .09 * sin(l * .31 + 1.7 * p)) * (if (k.half <= 0) 1.0 else 1 - ramp(k.half * .45, k.half + 1.5, abs(l - k.lane))) * (if (k.tilt == 0.0) 1.0 else 1 + k.tilt * ((l - k.lane) / k.wide).coerceIn(-1.0, 1.0))
                best = max(best, over * (if (d >= 0) (1 - d / k.run).pow(1.7) else 1 - ramp(0.0, k.lee, -d))); continue }
            if (d < 0 || d >= k.run) continue
            val side = (if (k.half <= 0) 1.0 else 1 - ramp(k.half - 2.6, k.half, abs(l - k.lane))) * (if (k.tilt == 0.0) 1.0 else 1 + k.tilt * ((l - k.lane) / k.wide).coerceIn(-1.0, 1.0))
            best = max(best, k.rise * (1 - d / k.run).pow(1.7) * side)
        }
        return best
    }
    /**
     * The flights from everywhere on the way, at every pace an orb may have there (6.4.2): from the lips, and over the crests where the ground falls away faster than it does. Seen from the side: the bends
     * are left out, what stands beside the way keeps its distance for them.
     */
    fun reckonFlights() {
        val g = 22.0; val cave = DoubleArray(n)
        fun floor(i: Int) = y[i] + kick(s[i], kicks.firstOrNull { val d = it.s - s[i]; d >= 0 && d < it.run }?.let { it.lane + (if (it.half <= 0) kotlin.math.sign(it.tilt) * it.wide else 0.0) } ?: 0.0)
        val h = DoubleArray(n) { floor(it) }
        for (i in 0 until n) {
            if (ring[i] || way[i] == Way.AIR || way[i] == Way.PIPE || !closed && (i == 0 || i == n - 1)) continue
            val a = wrap(i - 1); if (way[a] == Way.AIR) continue
            val flat = hypot(x[i] - x[a], z[i] - z[a]).coerceAtLeast(.5); val rise = (h[i] - h[a]) / flat; val l = kotlin.math.sqrt(1 + rise * rise)
            for (v in FLIGHT_PACES) {
                val vh = v / l; var t = 0.0; var j = i; var up = rise * vh; var high = h[i]
                for (k in 1..160) {
                    val e = wrap(j + 1); if (e == j || ring[e]) break
                    val d = hypot(x[e] - x[j], z[e] - z[j]).coerceAtLeast(.5) / vh; high += up * d - g * d * d / 2; up -= g * d; t += d; j = e
                    val over = high - y[j]; if (high < h[j]) break
                    if (over > fly[j]) fly[j] = over
                }
            }
        }
    }

    /** The point [l] m right of the line and [h] m over it at sample [i]. */
    fun point(i: Int, l: Double, h: Double, out: V3): V3 {
        right(i, out); val rx = out.x; val ry = out.y; val rz = out.z
        return out.set(x[i] + rx * l + ux[i] * h, y[i] + ry * l + uy[i] * h, z[i] + rz * l + uz[i] * h)
    }
    /** The runs of samples whose way is [w] (on a closed line a run may pass the start: its end is then past n). */
    fun runs(w: Way): List<IntRange> = runs { way[it] == w }
    /** The runs that have a roof of rock over them. */
    fun vaults(): List<IntRange> = runs { roof[it] > 0 && !hole[it] }
    private inline fun runs(ok: (Int) -> Boolean): List<IntRange> {
        val out = ArrayList<IntRange>()
        if ((0 until n).all { ok(it) }) return listOf(0 until n)
        var i = 0
        val from = if (closed) (0 until n).first { !ok(it) } else 0
        while (i < n) {
            val a = from + i
            if (a >= n && !closed) break
            if (ok(a % n)) { var b = a; while (b + 1 < from + n && ok((b + 1) % n) && (closed || b + 1 < n)) b++; out += a..b; i = b - from + 1 } else i++
        }
        return out
    }
}

/** A place on the course: which line, which sample, how far right of it and how far over it. */
class Spot { var line = 0; var i = 0; var side = 0.0; var over = 0.0; var dist = 0.0 }

class Route(val main: Line, val branches: List<Line>) {
    val lines: List<Line> = listOf(main) + branches
    private val cell = 24.0
    private val grid = HashMap<Long, IntArray>()
    private fun key(a: Int, b: Int) = (a.toLong() shl 32) xor (b.toLong() and 0xffffffffL)
    init {
        val g = HashMap<Long, ArrayList<Int>>()
        for ((li, l) in lines.withIndex()) for (i in 0 until l.n) g.getOrPut(key(floor(l.x[i] / cell).toInt(), floor(l.z[i] / cell).toInt())) { ArrayList() }.add(li * STRIDE + i)
        for ((k, v) in g) grid[k] = v.toIntArray()
    }

    private fun d2(l: Line, i: Int, px: Double, py: Double, pz: Double): Double { val a = l.x[i] - px; val b = l.y[i] - py; val c = l.z[i] - pz; return a * a + b * b + c * c }

    /**
     * The nearest place on the course to a point in space. With a [hint] (the last place) it looks a little way up and down that line, and at the other lines that
     * run near, so it follows a rider over a fork; without one (or far off) it looks everywhere near. Height counts, so of two levels it finds the one he is on.
     */
    fun find(px: Double, py: Double, pz: Double, out: Spot, hint: Boolean): Spot {
        var bl = -1; var bi = 0; var bd = Double.MAX_VALUE
        if (hint) {
            val l = lines[out.line]
            for (k in -14..26) { if (!l.closed && (out.i + k < 0 || out.i + k >= l.n)) continue; val i = l.wrap(out.i + k); val d = d2(l, i, px, py, pz); if (d < bd) { bd = d; bl = out.line; bi = i } }
            // over to another line only where they run together (a fork): the same place on the main line
            if (branches.isNotEmpty()) {
                val here = l.main[bi]
                for ((li, o) in lines.withIndex()) {
                    if (li == out.line) continue
                    val j = if (li == 0) o.at(here) else { if (here < o.main[0] - 20 || here > o.main[o.n - 1] + 20) continue; atMain(o, here) }
                    for (k in -20..20) { if (!o.closed && (j + k < 0 || j + k >= o.n)) continue; val i = o.wrap(j + k); val d = d2(o, i, px, py, pz) + 4.0; if (d < bd) { bd = d; bl = li; bi = i } }
                }
            }
            if (bd < 70.0 * 70.0) return fill(out, bl, bi, px, py, pz)
        }
        val gx = floor(px / cell).toInt(); val gz = floor(pz / cell).toInt()
        for (r in 0..60) {
            for (a in -r..r) for (b in -r..r) {
                if (max(abs(a), abs(b)) != r) continue
                for (c in grid[key(gx + a, gz + b)] ?: continue) { val l = lines[c / STRIDE]; val i = c % STRIDE; val d = d2(l, i, px, py, pz); if (d < bd) { bd = d; bl = c / STRIDE; bi = i } }
            }
            if (bl >= 0 && sqrt(bd) < r * cell) break
        }
        return fill(out, max(bl, 0), bi, px, py, pz)
    }
    private val tmp = ThreadLocal.withInitial { V3() }
    private fun fill(out: Spot, li: Int, i: Int, px: Double, py: Double, pz: Double): Spot {
        val l = lines[li]; val r = l.right(i, tmp.get()!!)
        val a = px - l.x[i]; val b = py - l.y[i]; val c = pz - l.z[i]
        out.line = li; out.i = i
        out.side = a * r.x + b * r.y + c * r.z; out.over = a * l.ux[i] + b * l.uy[i] + c * l.uz[i]
        out.dist = sqrt(a * a + b * b + c * c)
        return out
    }
    /** The sample of a branch at main arc [m]. */
    fun atMain(o: Line, m: Double): Int { var lo = 0; var hi = o.n - 1; while (lo < hi) { val k = (lo + hi) / 2; if (o.main[k] < m) lo = k + 1 else hi = k }; return lo }
    /** Metres along the main line of a place. */
    fun arc(p: Spot) = lines[p.line].main[p.i]
    /** Every sample within [reach] m of (x, z) on the map: [f] gets the line and the sample. */
    inline fun near(px: Double, pz: Double, reach: Double, f: (Line, Int) -> Unit) { for (c in cellsNear(px, pz, reach)) for (e in c) { val l = lines[e / STRIDE]; val i = e % STRIDE; if (hypot(l.x[i] - px, l.z[i] - pz) <= reach) f(l, i) } }
    fun cellsNear(px: Double, pz: Double, reach: Double): List<IntArray> {
        val a0 = floor((px - reach) / cell).toInt(); val a1 = floor((px + reach) / cell).toInt(); val b0 = floor((pz - reach) / cell).toInt(); val b1 = floor((pz + reach) / cell).toInt()
        val out = ArrayList<IntArray>()
        for (a in a0..a1) for (b in b0..b1) grid[key(a, b)]?.let { out += it }
        return out
    }
    companion object { const val STRIDE = 100000 }
}

/** Makes the lines of a course from its spec. */
object LineBuilder {
    fun route(spec: CourseSpec): Route {
        val main = build(spec, spec.knots, spec.closed, spec.half, spec.stretches, spec.caves, spec.kicks, spec.shoulders, spec.loops, spec.rolls, spec.jumps, null)
        for (i in 0 until main.n) main.main[i] = main.s[i]
        val br = spec.branches.map { b ->
            // it starts and ends ON the main line, going its way: the first and last knots are the main line's own
            val a = main.atKnot(b.from); val c = main.atKnot(b.to)
            fun on(i: Int) = main.wrap(i).let { Knot(main.x[it], main.z[it], main.y[it], main.half[it] * 0.8) }
            val ks = listOf(on(a - 22), on(a)) + b.knots + listOf(on(c), on(c + 22))
            fun st(k: Double) = k + 2
            val l = build(spec, ks, false, b.half, b.stretches.map { Stretch(st(it.from), st(it.to), it.way) },
                b.caves.map { CaveSpec(st(it.from), st(it.to), it.half, it.high, it.vary, it.holes.map { h -> st(h) }, it.cover) },
                b.kicks.map { KickSpec(st(it.at), it.rise, it.run, it.lane, it.half, it.tilt) }, b.shoulders.map { ShoulderSpec(st(it.from), st(it.to), it.shoulder) }, emptyList(), emptyList(), emptyList(), b)
            val s0 = main.s[main.wrap(a - 22)]; val s1 = main.s[main.wrap(c + 22)]
            for (i in 0 until l.n) l.main[i] = mix(s0, s1, l.s[i] / l.length)
            l
        }
        return Route(main, br)
    }

    /** A cave over a leap is a hall: its walls stand more upright and its roof is so high that the orb flies under it, whatever its pace (6.4.2: it flew against it, and through the stalactites). */
    private fun roomToFly(l: Line) {
        val want = DoubleArray(l.n) { if (l.roof[it] > 0 && l.fly[it] > 2.0) l.fly[it] + FLIGHT_ROOM else 0.0 }
        for (i in 0 until l.n) {
            if (l.roof[i] <= 0) continue
            // (it rises and comes down again softly, over some 40 m)
            var top = 0.0; var share = 0.0
            for (e in -30..30) { val j = i + e; if (!l.closed && (j < 0 || j >= l.n)) continue; val w = want[l.wrap(j)]; if (w <= 0) continue; val d = abs(e) * LINE_STEP; val k = 1 - ramp(8.0, 60.0, d); val need = w * k; if (need > top) top = need; if (w > 9.0) share = max(share, k) }
            l.tall[i] = share; val roof = 3.4 + (top - 3.4) / HALL_SHARE; if (top > 0 && roof > l.roof[i]) l.roof[i] = roof
        }
    }

    private fun build(
        spec: CourseSpec, knots: List<Knot>, closed: Boolean, half: Double, stretches: List<Stretch>, caves: List<CaveSpec>, kicks: List<KickSpec>,
        shoulders: List<ShoulderSpec>, loops: List<LoopSpec>, rolls: List<RollSpec>, jumps: List<JumpSpec>, branch: BranchSpec?,
    ): Line {
        val k = knots.size
        fun kn(i: Int): Knot = when {
            closed -> knots[((i % k) + k) % k]
            i < 0 -> Knot(2 * knots[0].x - knots[1].x, 2 * knots[0].z - knots[1].z, 2 * knots[0].y - knots[1].y, knots[0].half)
            i >= k -> Knot(2 * knots[k - 1].x - knots[k - 2].x, 2 * knots[k - 1].z - knots[k - 2].z, 2 * knots[k - 1].y - knots[k - 2].y, knots[k - 1].half)
            else -> knots[i]
        }
        val end = if (closed) k.toDouble() else (k - 1).toDouble()
        fun spline(u: Double, out: DoubleArray) {
            val i = floor(u).toInt().let { if (!closed && it >= k - 1) k - 2 else it }; val t = u - i
            val a = kn(i - 1); val b = kn(i); val c = kn(i + 1); val d = kn(i + 2)
            val w0 = (1 - t).pow(3) / 6; val w1 = (3 * t * t * t - 6 * t * t + 4) / 6; val w2 = (-3 * t * t * t + 3 * t * t + 3 * t + 1) / 6; val w3 = t * t * t / 6
            fun hf(q: Knot) = if (q.half > 0) q.half else half
            out[0] = a.x * w0 + b.x * w1 + c.x * w2 + d.x * w3; out[1] = a.y * w0 + b.y * w1 + c.y * w2 + d.y * w3; out[2] = a.z * w0 + b.z * w1 + c.z * w2 + d.z * w3
            out[3] = hf(a) * w0 + hf(b) * w1 + hf(c) * w2 + hf(d) * w3
        }
        // the spline finely, then even steps along it
        val fine = (end * 60).toInt(); val p = DoubleArray(4); val q = DoubleArray(4)
        val cum = DoubleArray(fine + 1)
        spline(0.0, p)
        for (i in 1..fine) { spline(end * i / fine, q); cum[i] = cum[i - 1] + sqrt((q[0] - p[0]).pow(2) + (q[1] - p[1]).pow(2) + (q[2] - p[2]).pow(2)); for (c in 0..3) p[c] = q[c] }
        val len = cum[fine]
        val m = max(8, (len / LINE_STEP).roundToInt())
        val count = if (closed) m else m + 1
        val bx = DoubleArray(count); val by = DoubleArray(count); val bz = DoubleArray(count); val bh = DoubleArray(count); val bu = DoubleArray(count); val bs = DoubleArray(count)
        var f = 0
        for (i in 0 until count) {
            val a = len * i / m
            while (f < fine - 1 && cum[f + 1] < a) f++
            val u = end * (f + (a - cum[f]) / max(cum[f + 1] - cum[f], 1e-9)) / fine
            spline(min(u, end - 1e-9), p)
            bx[i] = p[0]; by[i] = p[1]; bz[i] = p[2]; bh[i] = p[3]; bu[i] = u; bs[i] = a
        }
        fun bw(i: Int) = if (closed) ((i % count) + count) % count else i.coerceIn(0, count - 1)
        fun bat(u: Double): Int { var lo = 0; var hi = count - 1; while (lo < hi) { val c = (lo + hi) / 2; if (bu[c] < u) lo = c + 1 else hi = c }; return lo }
        // the leaps: beyond the gap the way lies lower and comes back to the line
        for (j in jumps) { val a = bat(j.at); var i = a + 1; while (closed && i - a < count / 2 || i < count) { val d = (i - a) * LINE_STEP; if (d > 260) break; by[bw(i)] -= j.drop * (1 - ramp(j.gap + 20, 260.0, d)); i++ } }
        // the loops: the line steps aside before and after each, level, and its ring is put in between
        val at = loops.map { bat(it.at) }
        val dir = at.map { i -> val a = bw(i - 3); val b = bw(i + 3); val dx = bx[b] - bx[a]; val dz = bz[b] - bz[a]; val l = hypot(dx, dz); doubleArrayOf(dx / l, dz / l) }
        for ((j, lp) in loops.withIndex()) {
            val c = at[j]; val y0 = by[c]; val cx = bx[c]; val cz = bz[c]
            val span = 45
            for (e in -span..span) {
                val i = bw(c + e); val d = abs(e) * LINE_STEP
                val w = 1 - ramp(6.0, span * LINE_STEP, d)
                // onto the straight through the loop's foot, so both ways are square to it
                val straight = 1 - ramp(20.0, 70.0, d)
                val lx = cx + dir[j][0] * e * LINE_STEP; val lz = cz + dir[j][1] * e * LINE_STEP
                bx[i] = mix(bx[i], lx, straight); bz[i] = mix(bz[i], lz, straight)
                val o = (if (e < 0) -0.5 else 0.5) * lp.shift * w
                bx[i] += -dir[j][1] * o; bz[i] += dir[j][0] * o
                by[i] = mix(by[i], y0, 1 - ramp(16.0, 70.0, d)); bh[i] = mix(bh[i], lp.half, 1 - ramp(20.0, 80.0, d))
            }
        }
        val rings = loops.map { (2 * PI * it.radius / LINE_STEP).roundToInt() }
        val line = Line(closed, branch, count + rings.sum())
        val n = line.n
        var o = 0
        val baseOf = IntArray(n)
        val rx = DoubleArray(n); val ry = DoubleArray(n); val rz = DoubleArray(n)   // the ring's own up
        for (i in 0 until count) {
            val j = at.indexOf(i)
            if (j >= 0) {
                val lp = loops[j]; val r = lp.radius; val m2 = rings[j]; val c = at[j]; val sx = -dir[j][1]; val sz = dir[j][0]
                // (the foot: half way between the way in and the way out)
                val fx = bx[bw(c)] - sx * 0.5 * lp.shift; val fz = bz[bw(c)] - sz * 0.5 * lp.shift
                for (g in 0 until m2) {
                    val th = 2 * PI * (g + 0.5) / m2; val off = lp.shift * ((th - sin(th)) / (2 * PI) - 0.5)
                    line.x[o] = fx + dir[j][0] * r * sin(th) + sx * off; line.z[o] = fz + dir[j][1] * r * sin(th) + sz * off; line.y[o] = by[bw(c)] + r * (1 - cos(th))
                    rx[o] = -dir[j][0] * sin(th); ry[o] = cos(th); rz[o] = -dir[j][1] * sin(th)
                    line.half[o] = lp.half; line.u[o] = bu[i]; line.ring[o] = true; line.way[o] = Way.RIBBON; baseOf[o] = i; o++
                }
            }
            line.x[o] = bx[i]; line.y[o] = by[i]; line.z[o] = bz[i]; line.half[o] = bh[i]; line.u[o] = bu[i]; baseOf[o] = i; o++
        }
        // arc lengths and the way on
        for (i in 0 until n) if (i > 0) line.s[i] = line.s[i - 1] + hypot(hypot(line.x[i] - line.x[i - 1], line.z[i] - line.z[i - 1]), line.y[i] - line.y[i - 1])
        line.length = line.s[n - 1] + if (closed) hypot(hypot(line.x[0] - line.x[n - 1], line.z[0] - line.z[n - 1]), line.y[0] - line.y[n - 1]) else 0.0
        val v = V3(); val t = V3()
        for (i in 0 until n) {
            val a = line.wrap(i - 1); val b = line.wrap(i + 1)
            v.set(line.x[b] - line.x[a], line.y[b] - line.y[a], line.z[b] - line.z[a]).unit()
            line.tx[i] = v.x; line.ty[i] = v.y; line.tz[i] = v.z
        }
        for (i in 0 until n) line.dice[i] = line.s[i]
        if (branch == null) for (q in listOfNotNull(spec.into, spec.out)) { val m = line.arcOf(q.mid); for (i in 0 until n) if (line.u[i] > q.from - 1.5 && line.u[i] < q.to + 1.5) line.dice[i] = line.s[i] - m + 1000.0 * (q.no + 20) }
        // the corners: how sharp, and so how banked (none near a loop)
        val bank = DoubleArray(n)
        for (i in 0 until n) {
            if (line.ring[i]) continue
            val a = line.wrap(i - 6); val b = line.wrap(i + 6)
            if (line.ring[a] || line.ring[b]) continue
            var d = atan2(line.tx[b], -line.tz[b]) - atan2(line.tx[a], -line.tz[a])
            while (d > PI) d -= 2 * PI; while (d < -PI) d += 2 * PI
            line.curve[i] = d / (12 * LINE_STEP)
            bank[i] = (atan(BANK_SPEED * BANK_SPEED * line.curve[i] / 22.0) * spec.bank).coerceIn(-BANK_MAX, BANK_MAX)
        }
        val soft = DoubleArray(n)
        for (i in 0 until n) { var s = 0.0; var w = 0.0; for (e in -12..12) { val j = if (closed) line.wrap(i + e) else i + e; if (j < 0 || j >= n) continue; val g = 13.0 - abs(e); s += bank[j] * g; w += g }; soft[i] = s / w }
        for (l in at.indices) for (i in 0 until n) { if (line.ring[i]) continue; val d = abs(i - line.atKnot(loops[l].at)) * LINE_STEP; if (d < 200) soft[i] *= ramp(20.0, 90.0, min(d, abs(d - rings[l] * LINE_STEP))) }
        if (!closed) for (i in 0 until n) soft[i] *= ramp(0.0, 40.0, min(line.s[i], line.length - line.s[i]))
        for (i in 0 until n) {
            if (line.ring[i]) { line.ux[i] = rx[i]; line.uy[i] = ry[i]; line.uz[i] = rz[i]; continue }
            t.set(line.tx[i], line.ty[i], line.tz[i]); v.set(0.0, 1.0, 0.0).flatten(t).unit()
            var turn = soft[i]
            for (r in rolls) if (line.u[i] in r.from..r.to) { val w = (line.u[i] - r.from) / (r.to - r.from); turn = soft[i] * (1 - ramp(0.0, 0.15, min(w, 1 - w))) + 2 * PI * r.turns * w * w * w * (w * (w * 6 - 15) + 10) }
            v.turn(t, turn)
            line.ux[i] = v.x; line.uy[i] = v.y; line.uz[i] = v.z
        }
        // square the ring's way on to its up exactly
        for (i in 0 until n) if (line.ring[i]) { v.set(line.ux[i], line.uy[i], line.uz[i]); t.set(line.tx[i], line.ty[i], line.tz[i]); v.flatten(t).unit(); line.ux[i] = v.x; line.uy[i] = v.y; line.uz[i] = v.z }
        for (st in stretches) for (i in 0 until n) if (line.u[i] >= st.from && line.u[i] < st.to && !line.ring[i]) line.way[i] = st.way
        for (j in jumps) { val a = line.atKnot(j.at); var i = a + 1; while (i < n && line.s[i] - line.s[a] < j.gap) { line.way[i] = Way.AIR; i++ } }
        // the banks
        for (i in 0 until n) line.shoulder[i] = spec.country.shoulder
        for (q in spec.regions.indices) for (i in 0 until n) { val a = spec.regions[q].from; if (q > 0) line.shoulder[i] = mix(line.shoulder[i], spec.regions[q].country.shoulder, ramp(a - 1.5, a + 1.5, line.u[i])) }
        for (sh in shoulders) for (i in 0 until n) { val w = min(ramp(sh.from - 0.25, sh.from + 0.1, line.u[i]), 1 - ramp(sh.to - 0.1, sh.to + 0.25, line.u[i])); line.shoulder[i] = mix(line.shoulder[i], sh.shoulder, w) }
        // the caves: they breathe (halls and narrows), and are open to the sky at their holes
        for ((ci, c) in caves.withIndex()) {
            val i0 = line.atKnot(c.from); val i1 = line.atKnot(c.to)
            val open = c.holes.map { line.atKnot(it) }; val pass = branch == null && line.dice[i0] != line.s[i0]; val no = if (pass) 77 else ci
            for (i in i0..min(i1, n - 1)) {
                val a = line.s[i]; val e = min(ramp(0.0, 30.0, a - line.s[i0]), ramp(0.0, 30.0, line.s[i1] - a))
                val w = Noise.value(line.dice[i] / 58.0, no * 7.3 + 0.5, spec.country.seed + 41); val h = Noise.value(line.dice[i] / 47.0, no * 5.1 + 2.5, spec.country.seed + 43)
                line.half[i] = c.half * (1 + c.vary * w * e); line.roof[i] = c.high * (1 + c.vary * h * e)
                line.shoulder[i] = 9.0
                val hole = open.any { abs(i - it) * LINE_STEP < 13.0 }
                line.hole[i] = hole
                if (line.way[i] != Way.AIR && line.way[i] != Way.DECK) line.way[i] = if (hole) Way.GROUND else Way.CAVE
                var d = min(a - line.s[i0], line.s[i1] - a)
                for (g in open) d = min(d, max(0.0, abs(i - g) * LINE_STEP - 13.0))
                line.dark[i] = ramp(0.0, 26.0, d)
            }
            // the cutting that leads to each mouth
            for (i in 0 until n) { val d = min(abs(line.s[i] - line.s[i0]), abs(line.s[i] - line.s[min(i1, n - 1)])); if (line.roof[i] == 0.0 && d < 60) { val w = 1 - ramp(10.0, 60.0, d); line.shoulder[i] = mix(line.shoulder[i], 12.0, w); line.half[i] = mix(line.half[i], min(line.half[i], c.half), w) } }
        }
        // the pits: a leap or a bridge in a cave
        for (j in jumps) { val a = line.atKnot(j.at); var i = a + 1; while (i < n && line.s[i] - line.s[a] < j.gap) { if (line.roof[i] > 0) line.pit[i] = j.depth; i++ } }
        if (branch == null) for (r in spec.ravines) for (i in line.atKnot(r.from)..line.atKnot(r.to)) if (line.roof[i] > 0 && line.way[i] == Way.DECK) line.pit[i] = r.depth
        // a pipe's mouths: the way narrows to them
        for (r in line.runs(Way.PIPE)) for (i in 0 until n) { var d = min(abs(i - r.first), abs(i - r.last)); if (closed) d = min(d, min(abs(i + n - r.first), abs(i + n - r.last))); if (line.way[i] == Way.PIPE) line.half[i] = PIPE_HALF else { line.mouth[i] = max(line.mouth[i], 1 - ramp(1.0, 24.0, d * LINE_STEP)); line.half[i] = mix(line.half[i], PIPE_HALF, 1 - ramp(8.0, 70.0, d * LINE_STEP)) } }
        val lips = kicks.map { val i = line.atKnot(it.at); Kick(line.s[i], it.rise, it.run, it.lane, it.half, it.tilt, if (it.half > 0) it.half else line.half[i], spec.lee) } + jumps.map { Kick(line.s[line.atKnot(it.at)] + 0.5, it.rise, it.run, 0.0, 0.0) }
        line.kicks = lips
        if (lips.isNotEmpty()) { line.reckonFlights(); roomToFly(line) }
        return line
    }
}
