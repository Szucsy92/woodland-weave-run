/*
 * Woodland Weave Run - sim/CourseTour.kt
 * Before a race (5.9.3): the course is shown, then the eye comes down to the grid while it is counted down. Three short flights along the way towards the best the course has in each of its
 * thirds (a loop, a pipe, a leap, a waterfall, a cave...), then half a turn round the player's orb, from its face to the place behind it where the race is seen from. A tap skips the flights.
 * With friends (6.0.0) everybody's phone shows it at the same time; who skips it waits on the grid. Pure Kotlin: CourseTourTest flies it over every course.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Collision
import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.Line
import com.woodlandweave.run.world.Touch
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How long (s) the flights last after the wake-up; the countdown ([RACE_COUNTDOWN]) comes after them. */
const val RACE_TOUR = 3.8

class CourseTour(val world: CourseWorld) {
    /** What the course has to show, the best first; [lead]: how far (m) before it the flight towards it begins. */
    enum class Sight(val worth: Double, val lead: Double) { LOOP(6.0, 88.0), TWIST(5.0, 88.0), PIPE(4.5, 34.0), LEAP(4.0, 52.0), FALL(3.9, 58.0), CAVE(3.0, 46.0), BRIDGE(2.0, 50.0), VIEW(1.0, 30.0) }
    class Shot(val sight: Sight, val at: Int, val middle: V3?, val path: Path)

    private val l: Line = world.main
    val shots: List<Shot>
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
        val out = ArrayList<Shot>(); val seen = HashSet<Sight>()
        for (k in 0 until SHOTS) {
            val lo = max(60, l.n * k / SHOTS); val hi = l.n * (k + 1) / SHOTS - 50
            // (another kind than before, if there is one; without anything the highest place)
            val q = found.filter { it.second in lo..hi && clear(it.first, it.second) }.maxByOrNull { it.first.worth - (if (it.first in seen) 3.2 else 0.0) } ?: (Sight.VIEW to ((lo..hi).filter { clear(Sight.VIEW, it) }.maxByOrNull { l.y[it] } ?: (lo + hi) / 2))
            seen += q.first
            out += Shot(q.first, q.second, if (q.first == Sight.LOOP || q.first == Sight.TWIST) middle(q.second) else null, path(l.s[q.second] - q.first.lead))
        }
        shots = out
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

    /** The flights: [t] 0..1 through all of them. */
    fun fly(t: Double) {
        val q = (t.coerceIn(0.0, .99999)) * shots.size; val shot = shots[q.toInt()]; val p = shot.path; val d = p.first + RUN * (q - floor(q))
        index = p.at(d, eye)
        val low = world.terrain.height(eye.x, eye.z); if (l.way[index] != Way.PIPE && l.roof[index] <= 0 && eye.y < low + 1.0) eye.y = low + 1.0
        // ahead along the way, a little down; a loop is looked at as a whole
        target.set(0.0, 0.0, 0.0); for (j in 1..4) { p.at(d + 14.0 * j, b, .75); target.x += b.x / 4; target.y += b.y / 4; target.z += b.z / 4 }
        shot.middle?.let { m -> target.set(target.x + (m.x - target.x) * .85, target.y + (m.y - target.y) * .85, target.z + (m.z - target.z) * .85) }
        up.set(0.0, 1.0, 0.0); fov = 74.0; dark = l.dark[index]
    }

    /**
     * Coming down to the grid: [u] 0..1. [body] is the orb, ([toEye], [toTarget], [toUp], [toFov]) the race's own view of it, which is what it ends in.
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
        const val SHOTS = 3
        /** How far (m) each flight goes; how high (m) over the way in the open. */
        const val RUN = 64.0; const val HIGH = 9.5
        private const val LOOK = 2.0; private const val TURN = 2.7
    }
}
