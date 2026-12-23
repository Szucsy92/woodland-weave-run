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
    var goalH = 0.0; private set
    val through get() = at > 0
    /** It is on the last stretch to a cave's mouth: that is no wider than the way, so it has to turn to it as it must. */
    var door = false; private set

    fun reset() { sight = null; way = DoubleArray(0); at = 0; line = false; door = false; time = 0.0; look = 0.0; bend = 0.0; turn = 0.0; seen.clear(); reached = 0 }

    /** How ill the mouth of [c] at the end [k] (-1, 1) lies for it: the turn to it, the turn into it, and the way there. */
    private fun mouthTurn(s: Simulation, c: WildCave, k: Double): Double {
        val ax = cos(c.a) * k; val az = sin(c.a) * k; val e = c.len / 2 + CAVE_LEAD; val dx = c.x + c.shiftX(s.fox) - ax * e - s.fox; val dz = c.z + c.shiftZ(s.foz) - az * e - s.foz; val h = atan2(-dx, -dz)
        return abs(wrapPi(h - s.heading)) + 1.6 * abs(wrapPi(atan2(-ax, -az) - h)) + hypot(dx, dz) / 500
    }

    private fun leave(done: Boolean) { val s = sight ?: return; if (done) reached++; seen += s.number; if (seen.size > SIGHT_SEEN) seen.removeAt(0); sight = null; look = 0.0 }

    private fun choose(s: Simulation) {
        var best: Sight? = null; var bestCost = 1e18; val last = seen.lastOrNull()?.let { Sights.all[it].kind }
        for (q in Sights.all) {
            if (q.number in seen) continue
            val dx = Wilds.near(q.x - s.fox); val dz = Wilds.near(q.z - s.foz); val d = hypot(dx, dz)
            if (d > SIGHT_FAR || d < 1.0) continue
            val off = abs(wrapPi(atan2(-dx, -dz) - s.heading))
            if (off > (if (d < SIGHT_ROOM + q.r) .5 else if (d < 260.0) 1.0 else 1.7)) continue
            // near and ahead of him; not two of a kind in a row; and not the same tour every run (the run's own phase)
            val cost = (d + 60) * (1 + .8 * off * off) * (if (q.kind == last) 1.5 else 1.0) * (.75 + .5 * hash(q.number, (s.foPhase * 1000).toInt(), 1201)) *
                (if (q.cave != null) .7 + .22 * min(mouthTurn(s, q.cave, -1.0), mouthTurn(s, q.cave, 1.0)) else 1.0) *   // (a cave it would have to come round to in a sharp turn is no good choice: its mouth is narrow)
                (if (q.kind == SightKind.SUMMIT || q.kind == SightKind.GORGE) 1.3 else 1.0)
            if (cost < bestCost) { bestCost = cost; best = q }
        }
        val q = best ?: return
        sight = q; at = 0; time = 0.0; line = false; near = false
        val sx = q.x + Wilds.SIZE * Math.rint((s.fox - q.x) / Wilds.SIZE); val sz = q.z + Wilds.SIZE * Math.rint((s.foz - q.z) / Wilds.SIZE)
        val dx = sx - s.fox; val dz = sz - s.foz; val d = hypot(dx, dz)
        val c = q.cave
        if (c != null) {
            // the mouth he comes to at the smaller turn; the way is the cave's axis until its own way is known (it is built when they come near)
            turned = mouthTurn(s, c, -1.0) < mouthTurn(s, c, 1.0); axisWay(s, c)
        } else if (q.kind == SightKind.CRATER) {
            // up to the rim and a good part of the way round on it, the lake of lava below on the one side; the way round that bends less from where it comes
            val a0 = atan2(-dz, -dx); val left = -sin(s.heading) * -sin(a0) + -cos(s.heading) * cos(a0) >= 0
            way = DoubleArray(2 * ROUND) { val a = a0 + (if (left) 1 else -1) * (it / 2) * RIM_WAY / (ROUND - 1); if (it % 2 == 0) sx + cos(a) * q.r else sz + sin(a) * q.r }
        } else {
            // straight over it; a wide water is crossed off its middle, so its shore stays in the picture
            val ux = dx / d; val uz = dz / d; val half = if (q.kind == SightKind.WATER) min(q.r * .8, 130.0) else 24.0
            val side = if (q.kind == SightKind.WATER) (if (hash(q.number, 7, 1202) < .5) -1 else 1) * q.r * (if (q.r > 100) .55 else .15) else 0.0
            way = DoubleArray(2 * AXIS) { val u = -half + 2 * half * (it / 2) / (AXIS - 1); if (it % 2 == 0) sx + ux * u - uz * side else sz + uz * u + ux * side }
        }
    }

    private fun axisWay(s: Simulation, c: WildCave) {
        val k = if (turned) -1.0 else 1.0; val ax = cos(c.a) * k; val az = sin(c.a) * k; val e = c.len / 2 + CAVE_LEAD; val sx = c.x + c.shiftX(s.fox); val sz = c.z + c.shiftZ(s.foz); line = false; at = 0
        way = DoubleArray(2 * AXIS) { val u = -e + 2 * e * (it / 2) / (AXIS - 1); if (it % 2 == 0) sx + ax * u else sz + az * u }
    }

    /** Once the cave is built its real way (it bends a little) takes the place of the axis. */
    private fun caveWay(s: Simulation, c: WildCave) {
        val l = c.built.line; val n = l.n / 4; val ox = c.shiftX(s.fox); val oz = c.shiftZ(s.foz)
        way = DoubleArray(2 * n) { val k = (it / 2) * 4; val i = if (turned) l.n - 1 - k else k; if (it % 2 == 0) l.x[i] + ox else l.z[i] + oz }
        line = true; at = 0
    }

    /** One step: how much (rad) the orb's heading "away from him" ([awayH]) is to be bent towards its sight. [free]: 0..1, how free it is to go where it likes. */
    fun step(s: Simulation, dt: Double, awayH: Double, free0: Double): Double {
        look -= dt; time += dt
        if (look <= 0) { look = .5; if (sight == null) choose(s) else if (time > SIGHT_TIME) leave(false)
            else sight?.cave?.let { c ->   // (the winding way there may bring them round to the other mouth)
                if (at == 0 && Footing.inside == null && hypot(s.fox - way[0], s.foz - way[1]) > DOOR) { val k = if (turned) -1.0 else 1.0; if (mouthTurn(s, c, -k) < mouthTurn(s, c, k) - .6) { turned = !turned; axisWay(s, c) } }
            } }
        // In a cave there is one way: whichever cave they are in, it leads him on through it and well clear of the far mouth before it turns off (a sight behind the hill
        // drew it round the outside while he was still between the walls).
        val inside = Footing.inside
        if (inside != null && sight?.cave !== inside.cave) {
            val q = Sights.all.first { it.cave === inside.cave }; sight = q; time = 0.0
            turned = -sin(s.heading) * cos(inside.cave.a) - cos(s.heading) * sin(inside.cave.a) < 0; caveWay(s, inside.cave)
        }
        val free = if (inside != null) maxOf(free0, .85) else free0
        var want = 0.0; var steer = 0.0; val q = sight; door = false
        if (q != null) {
            val c = q.cave
            if (c != null && !line && c.ready && Sights.distance(q, s.fox, s.foz) < q.r + 190) caveWay(s, c)
            val n = way.size / 2
            // where on the way it is: the nearest point from here on (it never goes back)
            var best = at; var bd = 1e18
            for (i in at until n) { val dx = way[2 * i] - s.fox; val dz = way[2 * i + 1] - s.foz; val d = dx * dx + dz * dz; if (d < bd) { bd = d; best = i } }
            if (bd < 30.0 * 30.0) at = best
            var i = at; var ahead = 0.0
            if (bd < 30.0 * 30.0) while (i < n - 1 && ahead < SIGHT_AIM) { ahead += hypot(way[2 * i + 2] - way[2 * i], way[2 * i + 3] - way[2 * i + 1]); i++ }
            var gx = way[2 * i]; var gz = way[2 * i + 1]; var early = false
            if (c != null && inside == null && bd >= 30.0 * 30.0) {
                // to a mouth it comes round in a curve: it aims at a point of the cave's axis well before the mouth, the farther on the nearer it is to the axis
                val k = if (turned) -1.0 else 1.0; val ax = cos(c.a) * k; val az = sin(c.a) * k; val mx = c.x + c.shiftX(s.fox); val mz = c.z + c.shiftZ(s.foz)
                val u = (s.fox - mx) * ax + (s.foz - mz) * az; val side = abs((s.fox - mx) * az - (s.foz - mz) * ax); val door = -c.len / 2 - 14
                early = u < door - 6; val to = (u + maxOf(SIGHT_AIM, side * .8)).coerceIn(-c.len / 2 - 190, door); gx = mx + ax * to; gz = mz + az * to
            }
            val dx = gx - s.fox; val dz = gz - s.foz; door = c != null && inside == null && at == 0 && hypot(s.fox - way[0], s.foz - way[1]) < DOOR
            // (a water, a summit, a gorge: he has seen it once they were by it, whichever way they then went on)
            if (c == null && Sights.distance(q, s.x, s.z) < (when (q.kind) { SightKind.WATER -> maxOf(q.r * .7, 34.0); SightKind.CRATER -> q.r + 12; else -> 34.0 })) near = true
            if (at >= n - 2) leave(true)
            else {
                val off = wrapPi(atan2(-dx, -dz) - awayH)
                if (inside == null && !early && abs(off) > 2.0 && hypot(dx, dz) < 160) leave(near)                // it was missed, and turning back to it is not the orb's way
                // (5.7.0: its mouth has to be met, the rock beside it lets nothing through: on the last stretch it turns to it as sharply as it needs to)
                else { val cap = if (door) SIGHT_TURN * 1.8 else SIGHT_TURN; val most = if (at > 0 || bd < 30.0 * 30.0 || door) SIGHT_BEND_IN else SIGHT_BEND; want = off.coerceIn(-most, most) * free; steer = (wrapPi(atan2(-dx, -dz) - s.foh) * SIGHT_TURN_GAIN * (1 + ((280 - hypot(dx, dz)) / 120).coerceIn(0.0, 1.0))).coerceIn(-cap, cap) * free }
            }
        }
        // (it lets go of the turn faster than it takes it up: he may have turned the other way)
        fun rate(to: Double, from: Double) = 1 - exp(-(if (abs(to) < abs(from) || to * from < 0) 3 * SIGHT_RATE else SIGHT_RATE) * dt)
        bend += (want - bend) * rate(want, bend); turn += (steer - turn) * rate(steer, turn)
        return bend
    }

    private companion object { const val AXIS = 9; const val CAVE_LEAD = 66.0; const val ROUND = 20; const val RIM_WAY = 2.2; const val DOOR = 110.0 }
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
            if (Volcano.gap(a, b) < 8) return false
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
    val from = hash(q.number, seed, 1214) * 2 * PI; val shore = if (q.kind == SightKind.WATER) min(q.r * .45, 150.0) else if (q.kind == SightKind.CRATER) q.r - 12 else 0.0
    for (k in 0 until 12) { val a = from + k * PI / 6; val ux = cos(a); val uz = sin(a); val e = shore + back
        val x = q.x + ox - ux * e; val z = q.z + oz - uz * e
        if (clear(x, z, ux, uz)) return PortalStop(x, z, atan2(-ux, -uz), q) }
    return null
}
