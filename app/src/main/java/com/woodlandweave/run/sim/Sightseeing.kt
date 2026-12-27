/*
 * Woodland Weave Run - sim/Sightseeing.kt
 * What the game does with the sights of the wilds (world/Sights.kt):
 *  - Follow: where the orb flees to. It picks a sight ahead of the runner and its "away from him" is bent softly towards it; at a cave it leads him in at one mouth and out
 *    at the other, at a water through it, at a summit over it. How it winds, dodges, keeps its gap and is never run past stays as it was (docs/follow-orb.md).
 *  - Freeroam: where a black hole, a portal, throws him: two places in different parts of the world, each by a sight.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Sight
import com.woodlandweave.run.world.SightKind
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Sights
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

// (all measured with the simulated runner of the Follow tests: docs/follow-orb.md, "Where it flees to")
// ---- Follow: the orb's sights --------------------------------------------------------------

const val SIGHT_FAR = 1500.0        // a sight farther than this is not chosen (m)
const val SIGHT_ROOM = 90.0         // nearer than this (m) it is chosen only when it lies right ahead: there is no room to come round to it
const val SIGHT_AIM = 20.0          // it aims at a point this far along the way through the sight (m)
const val SIGHT_BEND = 0.55         // the most its "away from him" is bent towards the sight (rad, ~31 deg)...
const val SIGHT_BEND_IN = 0.95      // ...and on its way through one (into a cave's mouth)
const val SIGHT_TURN_GAIN = 0.9     // it turns towards the sight by this much (rad/s per rad; twice that when it is near)...
const val SIGHT_TURN = 0.46         // ...and at most this much (rad/s): no more than its own liveliest waves
const val SIGHT_RATE = 1.3          // the bend comes and goes with this rate (1/s): a curve, never a kink
const val SIGHT_SEEN = 9            // so many of the last sights are not gone to again
const val SIGHT_TIME = 150.0        // given up after this long (s)

/** The Follow orb's sight and its way there; part of the simulation's state. */
class SightTour {
    var sight: Sight? = null; private set
    /** The way through it (world coordinates, x and z by turns), from its near side to its far side. */
    private var way = DoubleArray(0); private var at = 0
    private var line = false; private var turned = false; private var near = false
    private var time = 0.0; private var look = 0.0
    var bend = 0.0; private set
    /** The turning wish (rad/s) towards the sight that goes with the bend: the bend alone was lost among the trunks and the route's own waves. */
    var turn = 0.0; private set
    val seen = ArrayList<Int>()
    /** Sights it has led him through in this run. */
    var reached = 0; private set
    /** The heading to where it would go next, NaN when that is all one: to a cave it goes round a trunk on the side the mouth lies. */
    var goalH = Double.NaN; private set
    /** Where on [way] a cave begins: before it is the curve that brings it before the mouth. */
    private var gate = 0; private var exit = 0; private var been = false; private var plan = 0.0; 
    /** It is on the last stretch to a cave's mouth: that is no wider than the way, so it has to turn to it as it must. */
    var door = false; private set

    /** The heading that brings it out of the deep of a water, or off lava, NaN while it is in neither (8.0.3); until it is weighed again (s). */
    var outH = Double.NaN; private set
    private var outT = 0.0

    /**
     * It is in the deep or over lava, he behind it: then it goes nowhere but out, the way that is shortest for both, straight and without its swings. (Its way round a water is meant for who comes from the land.)
     */
    private fun mired(s: Simulation, dt: Double): Boolean {
        if (!Footing.orbSwims) { outH = Double.NaN; outT = 0.0; return false }
        outT -= dt; if (outT > 0) return true; outT = .4
        var best = Double.MAX_VALUE; var h = s.foh
        for (k in -OUT_WAYS..OUT_WAYS) {
            val a = s.heading + k * OUT_STEP; val ux = -sin(a); val uz = -cos(a); var d = 0.0; while (d < OUT_FAR && Harm.into(s.fox + ux * d, s.foz + uz * d) > -3) d += 4.0
            val cost = d + OUT_TURN * (abs(k) * OUT_STEP + .5 * abs(wrapPi(a - s.foh))) + (if (!outH.isNaN()) OUT_STAY * abs(wrapPi(a - outH)) else 0.0); if (cost < best) { best = cost; h = a }
        }
        outH = h; return true
    }

    fun reset() { outH = Double.NaN; outT = 0.0; sight = null; way = DoubleArray(0); at = 0; line = false; door = false; gate = 0; exit = 0; plan = 0.0; time = 0.0; look = 0.0; bend = 0.0; turn = 0.0; seen.clear(); reached = 0 }

    /**
     * The curve that brings it from where it is, the way it goes, to [GATE] m before the mouth of [c] at the end [k] (-1, 1) and on to the mouth, straight in (5.8.0): the rock beside a mouth is
     * solid, so it has to come to it as one comes to a door. Null when that would take a sharper turn than he can run after it.
     */
    private fun approach(s: Simulation, c: WildCave, k: Double, tight: Double = TIGHT): DoubleArray? {
        val ax = cos(c.a) * k; val az = sin(c.a) * k; val e = c.len / 2 + GATE; val gx = c.x + c.shiftX(s.fox) - ax * e; val gz = c.z + c.shiftZ(s.foz) - az * e
        val d = hypot(gx - s.fox, gz - s.foz); if (d < 1) return null
        val hx = -sin(s.foh); val hz = -cos(s.foh); val h = (d * .45).coerceIn(14.0, 190.0); val n = (d / 7).toInt().coerceIn(4, 120); val out = DoubleArray(2 * (n + 1))
        for (i in 0..n) { val u = i / n.toDouble(); val v = 1 - u; val b0 = v * v * v; val b1 = 3 * v * v * u; val b2 = 3 * v * u * u; val b3 = u * u * u
            out[2 * i] = b0 * s.fox + b1 * (s.fox + hx * h) + b2 * (gx - ax * h) + b3 * gx; out[2 * i + 1] = b0 * s.foz + b1 * (s.foz + hz * h) + b2 * (gz - az * h) + b3 * gz }
        var last = Double.NaN; val mx = gx + ax * e; val mz = gz + az * e
        for (i in 0 until n) {
            // (not over the cave's own hill)
            val ox = out[2 * i] - mx; val oz = out[2 * i + 1] - mz; if (abs(ox * ax + oz * az) < c.len / 2 + 8 && abs(ox * az - oz * ax) < 30) return null
            val a = out[2 * i + 2] - out[2 * i]; val b = out[2 * i + 3] - out[2 * i + 1]; val w = atan2(-a, -b); val l = hypot(a, b); if (!last.isNaN() && (l < .5 || abs(wrapPi(w - last)) / l > 1 / tight)) return null; last = w }
        return out
    }
    private fun length(p: DoubleArray): Double { var l = 0.0; for (i in 0 until p.size / 2 - 1) l += hypot(p[2 * i + 2] - p[2 * i], p[2 * i + 3] - p[2 * i + 1]); return l }

    private fun leave(done: Boolean) { val s = sight ?: return; if (done) reached++; seen += s.number; if (seen.size > SIGHT_SEEN) seen.removeAt(0); sight = null; look = 0.0 }

    private fun choose(s: Simulation) {
        var best: Sight? = null; var bestCost = 1e18; val last = seen.lastOrNull()?.let { Sights.all[it].kind }
        for (q in Sights.all) {
            if (q.number in seen) continue
            val dx = Wilds.near(q.x - s.fox); val dz = Wilds.near(q.z - s.foz); val d = hypot(dx, dz)
            if (d > SIGHT_FAR || d < 1.0) continue
            val off = abs(wrapPi(atan2(-dx, -dz) - s.heading))
            if (off > (if (d < SIGHT_ROOM + q.r) .5 else if (d < 260.0) 1.0 else 1.7)) continue
            // (a cave is worth a longer way, and worth none when it cannot come before its mouth in a curve)
            val cave = q.cave; var ease = 1.0
            if (cave != null) { val a = approach(s, cave, -1.0); val b = approach(s, cave, 1.0); val l = min(a?.let { length(it) } ?: 1e9, b?.let { length(it) } ?: 1e9); if (l > 1.5 * SIGHT_FAR) { if (d < 420) continue; ease = 1.6 } else ease = CAVE_LURE * maxOf(1.0, (l + 60) / (d + 60)) }
            // near and ahead of him; not two of a kind in a row; and not the same tour every run (the run's own phase)
            val cost = (d + 60) * (if (cave == null) 1 + .8 * off * off else ease) * (if (q.kind == last) 1.5 else 1.0) * (.75 + .5 * hash(q.number, (s.foPhase * 1000).toInt(), 1201)) *
                (when (q.kind) { SightKind.SUMMIT, SightKind.GORGE -> 1.3; SightKind.CRATER -> if (d < 480) CRATER_LURE else 1.6; else -> 1.0 })
            if (cost < bestCost) { bestCost = cost; best = q }
        }
        val q = best ?: return
        sight = q; at = 0; time = 0.0; line = false; near = false
        val sx = q.x + Wilds.SIZE * Math.rint((s.fox - q.x) / Wilds.SIZE); val sz = q.z + Wilds.SIZE * Math.rint((s.foz - q.z) / Wilds.SIZE)
        val dx = sx - s.fox; val dz = sz - s.foz; val d = hypot(dx, dz)
        val c = q.cave
        if (c != null) {
            gate = 0; exit = 0; been = false; plan = 0.0; way = DoubleArray(0); approachWay(s, c)
        } else if (q.kind == SightKind.CRATER) {
            // up to the rim and a good part of the way round on it, the lake of lava below on the one side; the way round that bends less from where it comes
            val a0 = atan2(-dz, -dx); val left = -sin(s.heading) * -sin(a0) + -cos(s.heading) * cos(a0) >= 0
            way = DoubleArray(2 * ROUND) { val a = a0 + (if (left) 1 else -1) * (it / 2) * RIM_WAY / (ROUND - 1); if (it % 2 == 0) sx + cos(a) * q.r else sz + sin(a) * q.r }
        } else {
            // straight over it
            val ux = dx / d; val uz = dz / d; way = DoubleArray(2 * AXIS) { val u = -24.0 + 48.0 * (it / 2) / (AXIS - 1); if (it % 2 == 0) sx + ux * u else sz + uz * u }
        }
        if (q.kind == SightKind.WATER) {
            // along its shore, splashing, where one wades: its deep (world/Pond) closes over his head
            val a0 = atan2(-dz, -dx); val left = -sin(s.heading) * -sin(a0) + -cos(s.heading) * cos(a0) >= 0
            val r = DoubleArray(ROUND) { i -> val a = a0 + (if (left) 1 else -1) * i * SHORE_WAY / (ROUND - 1); var e = q.r - 10; while (e > 12 && Wilds.deep(q.x + cos(a) * e, q.z + sin(a) * e) < -4.5) e -= 2.0; e }
            way = DoubleArray(2 * ROUND) { val i = it / 2; val a = a0 + (if (left) 1 else -1) * i * SHORE_WAY / (ROUND - 1); val e = (r[maxOf(0, i - 1)] + r[i] + r[min(ROUND - 1, i + 1)]) / 3; if (it % 2 == 0) sx + cos(a) * e else sz + sin(a) * e }
        }
    }

    /** To the mouth it comes to the shortest way, and through the cave: along its axis until its own way is known (it is built when they come near). */
    private fun approachWay(s: Simulation, c: WildCave): Boolean {
        val a = approach(s, c, -1.0); val b = approach(s, c, 1.0)
        val p = if (a == null) b else if (b == null || length(a) < length(b)) a else b
        if (p == null) {
            // no soft curve from here: far off it simply turns that way, and there will be one; near by a sharper one has to do
            val k = if (turned) -1.0 else 1.0; val e = c.len / 2 + GATE; val gx = c.x + c.shiftX(s.fox) - cos(c.a) * k * e; val gz = c.z + c.shiftZ(s.foz) - sin(c.a) * k * e; val d = hypot(gx - s.fox, gz - s.foz)
            if (way.isNotEmpty() && d > 130) { val m = (d / 9).toInt(); lay(s, c, DoubleArray(2 * m) { val u = (it / 2) / m.toDouble(); if (it % 2 == 0) s.fox + (gx - s.fox) * u else s.foz + (gz - s.foz) * u }); return true }
            if (way.isNotEmpty()) approach(s, c, k, SHARP)?.let { lay(s, c, it); return true }
            if (way.isEmpty()) { turned = -sin(s.heading) * cos(c.a) - cos(s.heading) * sin(c.a) < 0; lay(s, c, DoubleArray(0)) }; return false }
        turned = p === a; lay(s, c, p); return true
    }
    private fun lay(s: Simulation, c: WildCave, before: DoubleArray) {
        val k = if (turned) -1.0 else 1.0; val on: DoubleArray; var out = 0   // (where it is out of the far mouth again: there it has led him through)
        if (c.ready) {
            // its own way, and in it from side to side: it does not run down the middle, it uses the room there is (5.8.0)
            val l = c.built.line; val b = c.built; val ox = c.shiftX(s.fox); val oz = c.shiftZ(s.foz); val p = ArrayList<Double>(); val m0 = l.at(l.s[if (turned) b.last else b.first] - k * GATE); val ph = s.foPhase * 3.7 + c.number
            var i = m0; while (i in 0 until l.n) {
                val into = min(abs(l.s[i] - l.s[b.first]), abs(l.s[i] - l.s[b.last])); val q = l.s[i]
                val room = if (i in b.first..b.last) (l.half[i] - ELBOW).coerceIn(0.0, 7.0) * ((into - 6) / 22).coerceIn(0.0, 1.0) else 0.0
                val e = room * (.72 * sin(q * 2 * PI / 47 + ph) + .42 * sin(q * 2 * PI / 29 + 2.3 * ph)).coerceIn(-1.0, 1.0); val h = hypot(l.tx[i], l.tz[i])
                p += l.x[i] - l.tz[i] / h * e + ox; p += l.z[i] + l.tx[i] / h * e + oz; if (i in b.first..b.last) out = p.size / 2 + 4; i += (if (turned) -2 else 2)
            }
            on = p.toDoubleArray()
        } else { val e = c.len / 2 + GATE; val ax = cos(c.a) * k; val az = sin(c.a) * k; val sx = c.x + c.shiftX(s.fox); val sz = c.z + c.shiftZ(s.foz); on = DoubleArray(2 * AXIS) { val u = -e + (2 * e + 26) * (it / 2) / (AXIS - 1); if (it % 2 == 0) sx + ax * u else sz + az * u } }
        gate = before.size / 2; way = before + on; line = c.ready; at = 0; exit = if (out > 0) gate + out else 0
    }

    /** One step: how much (rad) the orb's heading "away from him" ([awayH]) is to be bent towards its sight. [free]: 0..1, how free it is to go where it likes. */
    fun step(s: Simulation, dt: Double, awayH: Double, free0: Double): Double {
        look -= dt; time += dt
        if (mired(s, dt)) {
            if (sight != null) leave(false); look = .5; door = true; goalH = outH
            val k = 1 - exp(-4 * SIGHT_RATE * dt); bend += (wrapPi(outH - awayH).coerceIn(-OUT_BEND, OUT_BEND) - bend) * k; turn += ((wrapPi(outH - s.foh) * 1.6).coerceIn(-OUT_RATE, OUT_RATE) - turn) * k
            return bend
        }
        if (look <= 0) { look = .5; if (sight == null) choose(s) else if (time > SIGHT_TIME) leave(false)
        }
        // In a cave there is one way: whichever cave they are in, it leads him on through it and well clear of the far mouth before it turns off (a sight behind the hill
        // drew it round the outside while he was still between the walls).
        val inside = Footing.inside
        if (inside != null && sight?.cave !== inside.cave) {
            val q = Sights.all.first { it.cave === inside.cave }; sight = q; time = 0.0
            turned = -sin(s.heading) * cos(inside.cave.a) - cos(s.heading) * sin(inside.cave.a) < 0; inside.cave.built; lay(s, inside.cave, DoubleArray(0))
        }
        val free = if (inside != null) maxOf(free0, .85) else free0
        var want = 0.0; var steer = 0.0; val q = sight; door = false; goalH = Double.NaN
        if (q != null) {
            val c = q.cave
            if (c != null && !line && c.ready && at >= gate) { lay(s, c, DoubleArray(0)) }
            // on the way there the wood turns it aside, and so does he: from where it is then there is another curve
            plan -= dt
            if (c != null && inside == null && plan <= 0 && at < gate) {
                plan = .5; val off = hypot(way[2 * at] - s.fox, way[2 * at + 1] - s.foz); val left = hypot(way[2 * gate] - s.fox, way[2 * gate + 1] - s.foz)
                if (off > 5 && left > 26 || !line && c.ready) { if (!approachWay(s, c) && off > 34 && left < 130) { leave(false); return bend } }
            }
            val n = way.size / 2
            // where on the way it is: the nearest point from here on (it never goes back)
            var best = at; var bd = 1e18
            for (i in at until n) { val dx = way[2 * i] - s.fox; val dz = way[2 * i + 1] - s.foz; val d = dx * dx + dz * dz; if (d < bd) { bd = d; best = i } }
            if (bd < 30.0 * 30.0 || inside != null) at = best
            var i = at; var ahead = 0.0; val aim = if (inside != null) 13.0 else SIGHT_AIM
            if (bd < 30.0 * 30.0) while (i < n - 1 && ahead < aim) { ahead += hypot(way[2 * i + 2] - way[2 * i], way[2 * i + 3] - way[2 * i + 1]); i++ }
            val dx = way[2 * i] - s.fox; val dz = way[2 * i + 1] - s.foz
            door = c != null && inside == null && gate > 0 && at < gate + 8 && hypot(s.fox - way[2 * gate], s.foz - way[2 * gate + 1]) < DOOR
            if (c != null && (door || inside != null || gate > 0 && bd < 900.0)) goalH = atan2(-dx, -dz)
            // (by the mouth, and not in it: it was missed)
            if (c != null && inside == null && line) { val k = c.place(s.fox - c.shiftX(s.fox), s.foz - c.shiftZ(s.foz), 60.0); if (k >= 0 && c.roofed(k) && (Footing.orbTop || abs(c.side) > c.built.line.half[k] + 2)) { leave(false); return bend } }
            // (a water, a summit, a gorge: he has seen it once they were by it, whichever way they then went on)
            if (c == null && Sights.distance(q, s.x, s.z) < (when (q.kind) { SightKind.WATER -> maxOf(q.r * .7, 34.0); SightKind.CRATER -> q.r + 12; else -> 34.0 })) near = true
            if (at >= (if (c != null && exit > 0) exit else n - 2)) leave(true)
            else {
                val off = wrapPi(atan2(-dx, -dz) - awayH)
                // (to a cave: once its mouth lies behind)
                val k = if (turned) -1.0 else 1.0; if (c != null && inside != null) been = true; val tx = if (c != null && !been) c.x + c.shiftX(s.fox) - cos(c.a) * k * (c.len / 2 - 32) - s.fox else dx; val tz = if (c != null && !been) c.z + c.shiftZ(s.foz) - sin(c.a) * k * (c.len / 2 - 32) - s.foz else dz; val back = abs(wrapPi(atan2(-tx, -tz) - awayH))
                if (inside == null && back > 2.0 && hypot(tx, tz) < 160) leave(near)                // it was missed, and turning back to it is not the orb's way
                // (5.7.0: its mouth has to be met, the rock beside it lets nothing through: on the last stretch it turns to it as sharply as it needs to)
                else { val cap = if (door || inside != null) SIGHT_TURN * 1.8 else SIGHT_TURN; val most = if (at > 0 || bd < 30.0 * 30.0 || door) SIGHT_BEND_IN else SIGHT_BEND; want = off.coerceIn(-most, most) * free; steer = (wrapPi(atan2(-dx, -dz) - s.foh) * SIGHT_TURN_GAIN * (1 + ((280 - hypot(dx, dz)) / 120).coerceIn(0.0, 1.0))).coerceIn(-cap, cap) * free }
            }
        }
        // (it lets go of the turn faster than it takes it up: he may have turned the other way)
        fun rate(to: Double, from: Double) = 1 - exp(-(if (abs(to) < abs(from) || to * from < 0) 3 * SIGHT_RATE else SIGHT_RATE) * dt)
        bend += (want - bend) * rate(want, bend); turn += (steer - turn) * rate(steer, turn)
        return bend
    }

    private companion object {
        /** Out of the deep: so many ways to either side are weighed, so far apart (rad), so far (m); what a turn costs (m/rad), and a change of mind; how far its "away" is bent, and how fast it turns (rad/s). */
        const val OUT_WAYS = 10; const val OUT_STEP = .26; const val OUT_FAR = 300.0; const val OUT_TURN = 16.0; const val OUT_STAY = 14.0; const val OUT_BEND = 1.3; const val OUT_RATE = 1.0
        const val AXIS = 9; const val ROUND = 20; const val RIM_WAY = 2.2; const val SHORE_WAY = 1.7
        /** So far (m) before a cave's mouth it is on its axis; the sharpest curve (radius, m) that brings it there; it is by the door from so far off. */
        const val GATE = 52.0; const val TIGHT = 42.0; const val SHARP = 17.0; const val DOOR = 110.0
        /** A cave is worth so much of its way (below 1: it goes farther for one than for another sight). */
        const val CAVE_LURE = 0.6; const val CRATER_LURE = 0.45
        /** What it leaves free by a cave's wall when it uses the room in there (m). */
        const val ELBOW = 2.6 }
}

// ---- Freeroam: the black holes as portals ---------------------------------------------------

/** Where a portal throws the runner: the place, the way he faces, and the sight that is before him there. */
class PortalStop(val x: Double, val z: Double, val heading: Double, val sight: Sight)

const val PORTAL_APART = 700.0      // from where he is to the first place, and from there to the next: at least this far (m)
private const val PORTAL_NEAR = 24.0         // at the first place the sight is this close (m): he has three seconds there
private const val PORTAL_STAY = 30.0         // at the second he comes out of the hole about this far before it (m)

/**
 * The two places the portal entered at the runner's place leads to: different sights, in different lands where it can be, far from here and from each other, and none of the
 * [past] ones. At the first he is thrown right before the sight; at the second so far back that the hole lets go of him ([left] s later, at [pace] m/s) with the sight before him.
 */
fun portalStops(s: Simulation, pace: Double, left: Double, past: List<Int>): List<PortalStop> {
    val out = ArrayList<PortalStop>(); val seed = floor(s.x * 7).toInt() * 31 + floor(s.z * 7).toInt() + s.universe * 977
    var x = s.x; var z = s.z; var land = Wilds.kind(x, z)
    for (k in 0..1) {
        val far = Sights.all.filter { q -> Sights.distance(q, x, z) > PORTAL_APART && Sights.distance(q, s.x, s.z) > PORTAL_APART && out.none { it.sight === q } }
        fun rank(q: Sight): Double {
            val showy = when (q.kind) { SightKind.FALL, SightKind.CRATER -> 1.0; SightKind.CAVE, SightKind.WATER -> .8; SightKind.SUMMIT -> .45; SightKind.GORGE -> .3 }
            // (a draw by weight: each comes as often as it is showy)
            return ln(hash(q.number, seed, 1210 + k).coerceAtLeast(1e-6)) / (showy * (if (q.number in past) .15 else 1.0) * (if (q.land == land) .4 else 1.0) * (if (out.any { it.sight.kind == q.kind }) .5 else 1.0))
        }
        for (q in far.sortedByDescending { rank(it) }) {
            val p = placeBefore(q, if (k == 0) PORTAL_NEAR else pace * left * .9 + PORTAL_STAY, seed + k, s.x, s.z) ?: continue
            out += p; x = p.x; z = p.z; land = q.land; break
        }
    }
    return if (out.size == 2) out else emptyList()
}

/** A place [back] m before the sight, facing it, clear of gates and holes and of (other) caves; null when there is none. */
private fun placeBefore(q: Sight, back: Double, seed: Int, nearX: Double, nearZ: Double): PortalStop? {
    val ox = Wilds.SIZE * Math.rint((nearX - q.x) / Wilds.SIZE); val oz = Wilds.SIZE * Math.rint((nearZ - q.z) / Wilds.SIZE)
    fun clear(x: Double, z: Double, dx: Double, dz: Double): Boolean {
        for (i in 0..5) { val a = x + dx * back * i / 5; val b = z + dz * back * i / 5
            if (holesAround(a, b).any { hypot(it.x - a, it.z - b) < 24 } || gatesAround(a, b).any { hypot(it.x - a, it.z - b) < 20 } || dayGatesAround(a, b).any { hypot(it.x - a, it.z - b) < 20 }) return false
            if (Volcano.gap(a, b) < 8 || i == 0 && Wilds.deep(a, b) > -6) return false   // (nor is he thrown into deep water)
            if (Wilds.caves.any { it !== q.cave && hypot(Wilds.near(it.x - a), Wilds.near(it.z - b)) < it.len / 2 + 45 }) return false }
        return true
    }
    val c = q.cave
    if (c != null) {
        // (the water falls over the first mouth: he sees it from outside)
        val first = if (q.kind == SightKind.FALL) 1.0 else if (hash(q.number, seed, 1213) < .5) 1.0 else -1.0
        for (k in doubleArrayOf(first, -first)) { val ax = cos(c.a) * k; val az = sin(c.a) * k; val e = c.len / 2 + back
            if (clear(c.x + ox - ax * e, c.z + oz - az * e, ax, az)) return PortalStop(c.x + ox - ax * e, c.z + oz - az * e, atan2(-ax, -az), q) }
        return null
    }
    val from = hash(q.number, seed, 1214) * 2 * PI; val shore = if (q.kind == SightKind.WATER) maxOf(q.r - 30, 10.0) else if (q.kind == SightKind.CRATER) q.r - 12 else 0.0
    for (k in 0 until 12) { val a = from + k * PI / 6; val ux = cos(a); val uz = sin(a); val e = shore + back
        val x = q.x + ox - ux * e; val z = q.z + oz - uz * e
        if (clear(x, z, ux, uz)) return PortalStop(x, z, atan2(-ux, -uz), q) }
    return null
}
