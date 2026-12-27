/*
 * Woodland Weave Run - sim/Tape.kt
 * The tape of a race (6.0.0): while it is raced, every orb's state is kept some forty times a second ([PodTape]), and the moments worth seeing again are noted down ([RaceTape]: a place won, a
 * boost, a long leap, a shove, a loop, a waterfall, the finish). After it the best of them are cut together ([RaceTape.best]) or whole laps shown (sim/Replay.kt plays them). Pure Kotlin (ReplayTest).
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Way
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One orb's states over a race, in the order of time. */
class PodTape(val id: String, val name: String, val colour: Int, val ghost: Boolean = false) {
    private var a = FloatArray(FIELDS * 1024); var n = 0; private set
    val from: Double get() = if (n == 0) 0.0 else a[0].toDouble()
    val to: Double get() = if (n == 0) 0.0 else a[(n - 1) * FIELDS].toDouble()

    fun add(p: PodSample) {
        if (n > 0 && p.t <= to) return
        if ((n + 1) * FIELDS > a.size) a = a.copyOf(a.size * 2)
        var k = n++ * FIELDS
        fun f(v: Double) { a[k++] = v.toFloat() }
        f(p.t); f(p.x); f(p.y); f(p.z); f(p.heading); f(p.vx); f(p.vy); f(p.vz); f(p.nx); f(p.ny); f(p.nz); f(p.ux); f(p.uy); f(p.uz); f(p.air); f(p.turboLeft); f(p.ignite); f(p.shotT); f(p.caughtT); f(p.energy)
        f(p.lap.toDouble()); f(p.index.toDouble()); f(p.line.toDouble()); f(p.spot.toDouble()); f(p.side); f(p.resets.toDouble()); f((if (p.crossed) 1 else 0) + (if (p.held) 2 else 0).toDouble()); f(p.finishTime)
    }

    fun sample(i: Int): PodSample {
        val k = i * FIELDS
        fun f(j: Int) = a[k + j].toDouble()
        val flags = f(26).toInt()
        return PodSample(f(0), f(1), f(3), f(4), f(5), f(7), f(20).toInt(), f(21).toInt(), flags and 1 != 0, f(15) > 0, f(27), f(2), f(6), f(8), f(9), f(10), f(11), f(12), f(13), f(14), f(15), f(16), f(17), f(18), f(19),
            f(22).toInt(), f(23).toInt(), f(24), flags and 2 != 0, f(25).toInt())
    }

    /** The state at time [t]; before the first and after the last it stands there. */
    fun at(t: Double): PodSample? {
        if (n == 0) return null
        if (t <= from) return sample(0); if (t >= to) return sample(n - 1)
        var lo = 0; var hi = n - 1; while (hi - lo > 1) { val m = (lo + hi) / 2; if (a[m * FIELDS] <= t) lo = m else hi = m }
        val p = sample(lo); val q = sample(hi); return blend(p, q, ((t - p.t) / (q.t - p.t)).coerceIn(0.0, 1.0), t)
    }
    companion object { const val FIELDS = 28 }
}

/** What a scene shows. [worth]: the best are cut together; [lead], [tail]: how long (s) before and after the moment it runs. */
enum class Moment(val worth: Double, val lead: Double, val tail: Double, val label: String) {
    START(4.6, 0.4, 3.4, "The start"), OVERTAKE(7.0, 2.4, 2.0, "Overtake"), PASSED(3.6, 2.2, 1.8, "Passed"), BOOST(4.2, 1.1, 2.8, "Boost"), LEAP(4.4, 0.9, 2.4, "Leap"), SHOVE(4.8, 1.6, 2.0, "Shoulder to shoulder"),
    LOOP(5.4, 1.4, 3.0, "Loop"), PIPE(3.8, 1.4, 2.8, "Out of the glass"), FALL(3.8, 1.5, 2.3, "Through the waterfall"), CRASH(3.4, 1.4, 2.0, "Crash"), FINISH(99.0, 3.2, 2.2, "The finish"), LAP(0.0, 0.0, 0.0, "Lap"), RUN(0.0, 0.0, 0.0, "The whole run")
}
/** A scene: from..to on the tape (s of the race), the moment in it, and whom it is about besides the player (an index into [RaceTape.pods], -1: nobody). */
class Scene(val kind: Moment, val from: Double, val to: Double, val at: Double, val other: Int = -1, val label: String = kind.label)

class RaceTape(val track: Int, val laps: Int) {
    /** The orbs: the player's first. */
    val pods = ArrayList<PodTape>()
    class Note(val kind: Moment, val at: Double, val worth: Double, val other: Int)
    val notes = ArrayList<Note>()
    /** When (s of the race) each lap ended. */
    val lapEnds = ArrayList<Double>()
    val from get() = pods.firstOrNull()?.from ?: 0.0
    val to get() = pods.firstOrNull()?.to ?: 0.0
    /** Long enough to be worth showing. */
    val any get() = (pods.firstOrNull()?.n ?: 0) > 60

    private var last = -1e9; private var before: BooleanArray? = null; private var shot = false; private var air = 0.0; private var shoved = -99.0; private var ring = false; private var pipe = false; private var wet = false; private var crashes = 0; private var lap = 0; private var done = false

    /** One frame of the race: the states of all the orbs, if it is time for the next, and what has happened since. */
    fun note(s: Simulation, myName: String, myColour: Int) {
        val r = s.race; if (r.countdown > LEAD_IN) return
        val t = if (r.countdown > 0) -r.countdown else r.time + r.coast
        if (t - last < STEP || t > LONGEST) return
        last = t
        if (pods.isEmpty()) { pods += PodTape("me", myName, myColour); for (rv in s.rivals) pods += PodTape(rv.id, rv.name, rv.spec.colour, rv.spec.kind == RivalKind.GHOST) }
        if (pods.size != s.rivals.size + 1) return
        pods[0].add(sampleOf(s, t, s.foCaughtT)); for ((k, rv) in s.rivals.withIndex()) if (!rv.out) pods[k + 1].add(sampleOf(rv, t, rv.caughtT))
        if (t < 0) return
        if (notes.isEmpty()) notes += Note(Moment.START, 0.2, Moment.START.worth, -1)
        fun put(kind: Moment, more: Double = 0.0, other: Int = -1, at: Double = t) { if (!r.finished || kind == Moment.FINISH) notes += Note(kind, at, kind.worth + more, other) }
        // a place won or lost, with the other one near
        val mine = r.progress(); val now = BooleanArray(s.rivals.size) { mine > s.rivals[it].race.progress() }
        before?.let { b -> if (t > 2.5) for (k in now.indices) if (now[k] != b[k] && !s.rivals[k].out) { val rv = s.rivals[k]; val d = hypot(rv.x - s.x, rv.z - s.z)
            if (d < 16 && notes.none { it.other == k + 1 && it.kind == (if (now[k]) Moment.OVERTAKE else Moment.PASSED) && t - it.at < 4 }) put(if (now[k]) Moment.OVERTAKE else Moment.PASSED, (16 - d) * .08, k + 1) } }
        before = now
        fun near() = s.rivals.indices.filter { !s.rivals[it].out }.minByOrNull { hypot(s.rivals[it].x - s.x, s.rivals[it].z - s.z) }?.takeIf { hypot(s.rivals[it].x - s.x, s.rivals[it].z - s.z) < 30 }?.plus(1) ?: -1
        val going = r.shotT in 0.0..0.5; if (going && !shot) { val o = near(); put(Moment.BOOST, if (o >= 0) 1.4 else 0.0, o) }; shot = going
        if (r.air > air) air = r.air else { if (air > .85) put(Moment.LEAP, air * 1.6, at = t - air * .5); air = r.air }
        if (r.shovedAt != shoved) { if (r.shovedAt >= 0 && abs(r.shovedK) > .25) put(Moment.SHOVE, abs(r.shovedK) * 2.4, near()); shoved = r.shovedAt }
        val sp = r.orb.spot; val l = RaceTrack.world.route.lines[sp.line]
        if (l.ring[sp.i] && !ring) put(Moment.LOOP, at = t + .9); ring = l.ring[sp.i]
        val glass = l.way[sp.i] == Way.PIPE; if (pipe && !glass) put(Moment.PIPE); pipe = glass
        val splash = r.splash > .8; if (splash && !wet) put(Moment.FALL); wet = splash
        if (r.crashes > crashes) put(Moment.CRASH); crashes = r.crashes
        if (r.lap > lap) { lapEnds += if (r.finished) r.finishTime else r.lapStart; lap = r.lap }
        if (r.finished && !done) { done = true; put(Moment.FINISH, at = r.finishTime) }
    }

    /** The best scenes, in the order of the race: at most [count] and the finish, none over another, and not the same kind all the time. */
    fun best(count: Int = 5): List<Scene> {
        val out = ArrayList<Scene>(); val times = HashMap<Moment, Int>(); val left = notes.toMutableList()
        fun scene(q: Note) = Scene(q.kind, max(from, q.at - q.kind.lead), min(to, q.at + q.kind.tail), q.at, q.other)
        while (out.size < count + 1 && left.isNotEmpty()) {
            val q = left.maxByOrNull { it.worth * Math.pow(.62, (times[it.kind] ?: 0).toDouble()) }!!; left.remove(q)
            val c = scene(q); if (c.to - c.from < 1.5 || out.any { c.from < it.to + .6 && c.to > it.from - .6 }) continue
            // (the same leap in another lap looks the same)
            if (q.kind == Moment.LEAP || q.kind == Moment.LOOP || q.kind == Moment.PIPE || q.kind == Moment.FALL) { val i = pods[0].at(q.at)!!.index; if (out.any { it.kind == q.kind && abs(pods[0].at(it.at)!!.index - i) < 45 }) continue }
            if (q.kind != Moment.FINISH && out.count { it.kind != Moment.FINISH } >= count) break
            out += c; times[q.kind] = (times[q.kind] ?: 0) + 1
        }
        return out.sortedBy { it.from }
    }

    /** The laps, one after the other (a run from end to end has one). */
    fun lapScenes(): List<Scene> {
        val ends = lapEnds.ifEmpty { listOf(to) }
        return ends.mapIndexed { k, e -> val a = if (k == 0) from else ends[k - 1]; val b = if (k == ends.size - 1) to else e; Scene(if (laps > 1) Moment.LAP else Moment.RUN, a, b, a, -1, if (laps > 1) (if (track == com.woodlandweave.run.world.CourseCatalog.INFINITY) "Stage ${k + 1}" else "Lap ${k + 1}") else Moment.RUN.label) }
    }

    companion object {
        /** So often a state is kept (s); so long before the go the tape starts, and the longest race it holds (s). */
        const val STEP = 1.0 / 42; const val LEAD_IN = 1.0; const val LONGEST = 900.0
    }
}
