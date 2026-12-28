/*
 * Woodland Weave Run - sim/Remote.kt
 * Another player's orb as the network brings it (6.0.0): everything that is needed to put it into the picture live ([PodSample]), and its place at this very moment from the states that have come
 * ([RemoteTrack]): not drawn in the past, as it was, but carried on from its newest state over the time that state has been on its way: by its speed and its turn, and when the next one is long
 * in coming, along the course's own line. What a new state corrects is not jumped to but glided into. Pure Kotlin (RemoteTest).
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** So long (s) an orb is carried on past its newest state at its full speed; then it slows down and waits. */
const val REMOTE_CARRY = 0.9
/** How quickly (1/s) a correction is glided into; one farther than [REMOTE_JUMP] m is a cut. */
private const val REMOTE_MEND = 9.0
private const val REMOTE_JUMP = 14.0

/**
 * One state of an orb: its race time [t] (s from the go), its foot in space, its speed (with what a shove still does to it), its heading, the laps done, the course sample it is at, whether it is over
 * the line, whether it boosts, its finish time (< 0 still racing); and what it looks like there: its nose and its up, the time (s) in the air, what is left (s) of a boost and of the gathering
 * before it, how long ago (s) it shot off and it was hit (-1: not), the energy, its place on the course (line, sample, side) and how often it was set back.
 */
data class PodSample(
    val t: Double, val x: Double, val z: Double, val heading: Double, val vx: Double, val vz: Double,
    val lap: Int, val index: Int, val crossed: Boolean, val turbo: Boolean, val finishTime: Double,
    val y: Double = 0.0, val vy: Double = 0.0,
    val nx: Double = -kotlin.math.sin(heading), val ny: Double = 0.0, val nz: Double = -kotlin.math.cos(heading), val ux: Double = 0.0, val uy: Double = 1.0, val uz: Double = 0.0,
    val air: Double = 0.0, val turboLeft: Double = if (turbo) 1.0 else 0.0, val ignite: Double = 0.0, val shotT: Double = -1.0, val caughtT: Double = -1.0, val energy: Double = 0.0,
    val line: Int = 0, val spot: Int = index, val side: Double = 0.0, val held: Boolean = false, val resets: Int = 0,
) { val speed get() = sqrt(vx * vx + vy * vy + vz * vz) }

/** The states of one other orb, oldest first. The network's thread pushes, the game's reads: both hold the track's lock. */
class RemoteTrack(private val keep: Int = 64) {
    private val buf = ArrayDeque<PodSample>()
    val last: PodSample? get() = buf.lastOrNull()
    val size get() = buf.size
    /** How long (s) a state is on its way at best (half the quickest round trip, measured all the time). */
    @Volatile var oneWay = 0.0
    /** When (our clock, s) the newest came. */
    var heard = -1e9; private set
    // our clock minus its race clock, as low as it came lately: the least of each of the last seconds
    private val low = DoubleArray(4) { Double.MAX_VALUE }; private var second = Long.MIN_VALUE
    private var shift = Double.NaN
    private var ex = 0.0; private var ey = 0.0; private var ez = 0.0; private var shownAt = -1.0

    /** A state from the network, come at [now] (our clock, s): kept in the order of time; an older one than the last is late and worth nothing any more. */
    fun push(p: PodSample, now: Double) {
        val l = buf.lastOrNull()
        if (l != null && p.t <= l.t) return
        val was = if (shownAt >= 0 && l != null && l.resets == p.resets) guess(now) else null
        val s = kotlin.math.floor(now).toLong()
        if (second == Long.MIN_VALUE || s - second >= low.size) { low.fill(Double.MAX_VALUE); second = s }
        while (second < s) { second++; low[(second % low.size).toInt()] = Double.MAX_VALUE }
        val k = (s % low.size).toInt(); low[k] = min(low[k], now - p.t)
        heard = now; buf.addLast(p)
        while (buf.size > keep) buf.removeFirst()
        val want = low.min() - oneWay
        shift = if (shift.isNaN() || abs(want - shift) > .25) want else shift + (want - shift) * .08
        if (was == null) { ex = 0.0; ey = 0.0; ez = 0.0; return }
        val q = guess(now)!!; ex += was.x - q.x; ey += was.y - q.y; ez += was.z - q.z
        if (ex * ex + ey * ey + ez * ez > REMOTE_JUMP * REMOTE_JUMP) { ex = 0.0; ey = 0.0; ez = 0.0 }
    }

    /** How old (s) its newest state is at [now]. */
    fun age(now: Double) = if (buf.isEmpty()) 1e9 else now - shift - buf.last().t

    /** The orb at [now] (our clock, s), as it stands there live; null: nothing has come yet. */
    fun live(now: Double): PodSample? {
        val p = guess(now) ?: return null
        val f = if (shownAt < 0) 0.0 else exp(-REMOTE_MEND * max(0.0, now - shownAt)); shownAt = now
        ex *= f; ey *= f; ez *= f
        return p.copy(x = p.x + ex, y = p.y + ey, z = p.z + ez)
    }

    private fun guess(now: Double): PodSample? {
        if (buf.isEmpty()) return null
        val t = now - shift; val l = buf.last()
        return if (t < l.t) between(t) else onward(l, t - l.t)
    }

    /** Between two states that are there already. */
    private fun between(t: Double): PodSample {
        val first = buf.first(); if (t <= first.t) return first
        var k = buf.size - 1; while (k > 0 && buf[k - 1].t > t) k--
        return blend(buf[k - 1], buf[k], ((t - buf[k - 1].t) / (buf[k].t - buf[k - 1].t)).coerceIn(0.0, 1.0), t)
    }

    /** Carried on [d] s past its newest state. */
    private fun onward(l: PodSample, d: Double): PodSample {
        if (d <= 0) return l
        val go = if (d <= REMOTE_CARRY) d else REMOTE_CARRY + .3 * (1 - exp(-(d - REMOTE_CARRY) / .3))
        // how its speed is turning and growing: against the state some 0.08 s before
        var k = buf.size - 1; while (k > 0 && l.t - buf[k].t < .08) k--
        val o = buf[k]; val gap = l.t - o.t
        var ax = 0.0; var ay = 0.0; var az = 0.0
        if (gap in .02.. .4 && o.resets == l.resets) { ax = (l.vx - o.vx) / gap; ay = (l.vy - o.vy) / gap; az = (l.vz - o.vz) / gap; val a = sqrt(ax * ax + ay * ay + az * az); if (a > 45) { ax *= 45 / a; ay *= 45 / a; az *= 45 / a } }
        val c = min(go, .16)
        var x = l.x + l.vx * go + ax * c * (go - c / 2); var y = l.y + l.vy * go + ay * c * (go - c / 2); var z = l.z + l.vz * go + az * c * (go - c / 2)
        // the longer nothing comes, the more it goes as the course goes
        val w = ((go - .10) / .22).coerceIn(0.0, 1.0)
        if (w > 0) along(l, l.speed * go)?.let { p -> x += (p.x - x) * w; y += (p.y - y) * w; z += (p.z - z) * w }
        return l.copy(t = l.t + d, x = x, y = y, z = z, vx = l.vx + ax * c, vy = l.vy + ay * c, vz = l.vz + az * c, turboLeft = max(0.0, l.turboLeft - d), ignite = max(0.0, l.ignite - d),
            shotT = if (l.shotT >= 0) l.shotT + d else if (l.ignite in 1e-9..d) d - l.ignite else -1.0, caughtT = if (l.caughtT >= 0) l.caughtT + d else -1.0, air = if (l.air > 0) l.air + d else 0.0)
    }

    private fun along(l: PodSample, far: Double): V3? {
        if (RaceTrack.grand != null && l.lap != RaceTrack.leg) return null   // (its place on the line is one of another world)
        val lines = RaceTrack.world.route.lines; val g = lines.getOrNull(l.line) ?: return null; if (l.spot !in 0 until g.n || l.held || l.air > .3) return null
        // (only the way it goes: one that turns round is carried by its speed alone)
        if (l.vx * g.tx[l.spot] + l.vy * g.ty[l.spot] + l.vz * g.tz[l.spot] < .5 * l.speed) return null
        val a = V3(); val b = V3(); g.point(l.spot, l.side, 0.0, a); val s = g.s[l.spot] + far; val j = g.at(s); if (g.way[j] == Way.AIR) return null
        g.point(j, l.side.coerceIn(-g.half[j], g.half[j]), 0.0, b); val rest = (s - g.s[j]).let { if (abs(it) > 4) 0.0 else it }
        return V3(l.x + b.x - a.x + g.tx[j] * rest, l.y + b.y - a.y + g.ty[j] * rest, l.z + b.z - a.z + g.tz[j] * rest)
    }
}

/** The state [f] (0..1) of the way from [a] to [b]. */
fun blend(a: PodSample, b: PodSample, f: Double, t: Double = a.t + (b.t - a.t) * f): PodSample {
    if (a.resets != b.resets) return if (f < .5) a else b   // (set back in between: a cut)
    fun m(p: Double, q: Double) = p + (q - p) * f
    var dh = b.heading - a.heading; while (dh > PI) dh -= 2 * PI; while (dh < -PI) dh += 2 * PI
    val near = if (f < .5) a else b
    return near.copy(t = t, x = m(a.x, b.x), y = m(a.y, b.y), z = m(a.z, b.z), heading = a.heading + dh * f, vx = m(a.vx, b.vx), vy = m(a.vy, b.vy), vz = m(a.vz, b.vz),
        nx = m(a.nx, b.nx), ny = m(a.ny, b.ny), nz = m(a.nz, b.nz), ux = m(a.ux, b.ux), uy = m(a.uy, b.uy), uz = m(a.uz, b.uz),
        finishTime = if (b.finishTime >= 0 && t >= b.finishTime) b.finishTime else a.finishTime, side = if (a.line == b.line) m(a.side, b.side) else near.side)
}

/** Puts orb [b] where [p] says it is, with all that is seen of it. */
fun place(b: PodBody, p: PodSample) {
    // (in a race in stages: where our world does not reach to; where it does, the place in space is the same for all, and his place on the line is looked for in ours)
    val grand = RaceTrack.grand != null; val far = if (grand) RaceTrack.raced(min(p.lap, RaceTrack.laps - 1), p.index * com.woodlandweave.run.world.LINE_STEP) else 0.0
    if (b is Rival && grand) { val r = b.race; if (!reaches(far) && !(p.lap == 0 && RaceTrack.leg == 0)) { hide(b, far); r.lap = p.lap; r.crossed = p.crossed; return }; r.away = -1.0 }
    val r = b.race; val o = r.orb; b.x = p.x; b.z = p.z; b.heading = p.heading; o.y = p.y; o.v.set(p.vx, p.vy, p.vz)
    o.up.set(p.ux, p.uy, p.uz); if (o.up.len() < .1) o.up.set(0.0, 1.0, 0.0); o.up.unit()
    o.nose.set(p.nx, p.ny, p.nz).flatten(o.up); if (o.nose.len() < .1) o.nose.set(-kotlin.math.sin(p.heading), 0.0, -kotlin.math.cos(p.heading)); o.nose.unit()
    o.air = p.air; r.turbo = p.turboLeft; r.ignite = p.ignite; r.shotT = if (p.shotT < 2.0) p.shotT else -1.0; r.energy = p.energy
    if (grand) { val w = RaceTrack.world; w.route.find(p.x, p.y + ORB_R, p.z, o.spot, o.placed && o.spot.dist < 30); o.spot.dist = kotlin.math.hypot(w.route.lines[o.spot.line].x[o.spot.i] - p.x, w.route.lines[o.spot.line].z[o.spot.i] - p.z); o.placed = true; r.arc = w.route.arc(o.spot); r.index = w.main.at(r.arc); r.lap = p.lap; r.crossed = p.crossed; return }
    val lines = RaceTrack.world.route.lines; val g = lines[p.line.coerceIn(0, lines.size - 1)]
    o.spot.line = p.line.coerceIn(0, lines.size - 1); o.spot.i = p.spot.coerceIn(0, g.n - 1); o.spot.side = p.side; o.placed = true
    r.index = p.index.coerceIn(0, RaceTrack.size - 1); r.arc = RaceTrack.line.s[r.index]; r.lap = p.lap; r.crossed = p.crossed
}

/** Puts a remote rival where it is at [now] (our clock, s); its race (laps, finish) follows the newest state. [time]: our race time. */
fun applyRemote(rv: Rival, track: RemoteTrack, now: Double, time: Double) {
    val p = track.live(now) ?: return
    place(rv, p); val r = rv.race; rv.turboOn = p.turbo
    if (p.caughtT in 0.0..FOLLOW_CATCH_FX && rv.caughtT < 0) rv.caughtT = p.caughtT   // (it was hit there: its orb slides apart here too)
    val newest = track.last ?: return
    if (newest.finishTime >= 0) { r.finished = true; r.finishTime = newest.finishTime; r.lap = max(r.lap, RaceTrack.laps) }
    r.time = time; rv.heardAt = time - max(0.0, now - track.heard)
}

/** An orb as a state: the player's to send, and any orb's for the tape (sim/Tape.kt). */
fun sampleOf(b: PodBody, t: Double = b.race.time, caught: Double = -1.0): PodSample {
    val r = b.race; val o = r.orb; val sp = o.spot
    // (in a race in stages: counted along the stage it is on, whichever world it is just in)
    val index = if (RaceTrack.grand == null) r.index else { val k = min(r.lap, RaceTrack.laps - 1); max(0, (RaceTrack.arcOf(k, if (r.away >= 0) r.away else RaceTrack.raced(RaceTrack.leg, r.arc)) / com.woodlandweave.run.world.LINE_STEP).toInt()) }
    return PodSample(t, b.x, b.z, b.heading, r.vx + r.shoveX, r.vz + r.shoveZ, r.lap, index, r.crossed, r.turbo > 0, if (r.finished) r.finishTime else -1.0, r.y, r.vy,
        o.nose.x, o.nose.y, o.nose.z, o.up.x, o.up.y, o.up.z, o.air, r.turbo, r.ignite, r.shotT, caught, r.energy, sp.line, sp.i, sp.side, o.held, r.resets)
}
fun sampleOf(s: Simulation) = sampleOf(s, s.race.time + s.race.coast, s.foCaughtT)
