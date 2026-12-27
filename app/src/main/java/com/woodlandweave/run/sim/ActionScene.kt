/*
 * Woodland Weave Run - sim/ActionScene.kt
 * The Action camera's scenes (7.0.0; one switch turns them off, 7.1.0), the Racer's third view from behind the orb. It rides exactly where the Far one does (7.8.0); but
 *  - the one great leap of the course (CourseSpec.greatLeap, 7.8.0; until then every big one) is a scene: it leaves the lip and flies at full speed as ever; about the middle of the flight the world sinks until it all but
 *    stands, the eye goes once all the way round the orb there, nearer and nearer until it is as near as in the Close view half way round, and out again; out of it the world runs on again: it comes down at full speed with the view straight behind it (7.2.0);
 *  - so is a ram under the boost: slow motion, a look at the one that is hit, and off past him.
 * Meanwhile a finger may look anywhere it likes. Wherever the view is as the scene ends, it swings back straight by the shorter way, and the race goes on. The scene keeps the orb on its way and the
 * accelerator down, so letting go of the screen to look round costs nothing.
 * A race with friends cannot be slowed: there the eye swings out to the side and back instead of all the way round, and a ram is a glance.
 * Pure Kotlin (ActionSceneTest): it says how the view is turned, sim/CameraRig.kt does it, the engine reads the pace.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A flight at least this long (s of the game) is a big leap. */
const val EPIC_AIR = 0.90
/** So long (s, of the player's time) the round in the middle of it takes, and how much of the flight before and after its middle that is. */
const val EPIC_LONG = 1.95
const val AROUND = .24
/** The eye turns from so much before the middle to so much after it. */
const val TURNING = .29

class ActionScene {
    enum class Kind { NONE, LEAP, RAM, BACK }
    var kind = Kind.NONE; private set
    /** Something is going on: the eye is not where it always is. */
    val on get() = kind != Kind.NONE
    /** The scene itself runs (not the way back out of it): the orb is led, the fingers look. */
    val led get() = kind == Kind.LEAP || kind == Kind.RAM && !live
    /** How the view is turned round the orb (rad: to the left as it looks, and up over it), how far off it is (1: as ever), how much it looks at the orb instead of down the way (0..1), the change of its angle (degrees) and its tilt (rad). */
    var yaw = 0.0; private set
    var pitch = 0.0; private set
    var far = 1.0; private set
    var look = 0.0; private set
    var zoom = 0.0; private set
    var tilt = 0.0; private set
    /** What it looks at: 0 my own orb .. 1 the [other] one. */
    var there = 0.0; private set
    var other: Rival? = null; private set
    /** How fast the world goes (1: as ever). */
    var pace = 1.0; private set
    /** How much of slow motion there is (0..1), for the sound. */
    val slowness get() = ((1 - pace) / .7).coerceIn(0.0, 1.0)
    /** The lane it is kept on (-1..1 of the half width). */
    var lane = 0.0; private set
    /** Whether the accelerator was down as it began. */
    var gas = false; private set
    /** The scenes so far; and how often the world has sunk into slow motion in a leap. */
    var count = 0; private set
    var dips = 0; private set

    private var live = false; private var t = 0.0; private var p = 0.0; private var span = 1.0; private var side = 1.0; private var kindOf = 0; private var least = 1.0; private var hand = false; private var sunk = false; private var joined = false; private var gone = 0.0
    private var y0 = 0.0; private var p0 = 0.0; private var f0 = 1.0; private var l0 = 0.0; private var z0 = 0.0; private var t0 = 0.0; private var h0 = 0.0; private var i0 = 0.0; private var o0 = 0.0; private var pushOn = false
    private var seenRam = -99.0; private var resets = -1; private var wasOut = false

    fun reset() { kind = Kind.NONE; yaw = 0.0; pitch = 0.0; far = 1.0; look = 0.0; zoom = 0.0; tilt = 0.0; there = 0.0; other = null; pace = 1.0; hand = false }

    /**
     * One frame of [real] seconds, before the world's step. [allow]: the Action view is on and the race is running; [live]: with friends (nothing may be slowed); [gas]: the accelerator is down;
     * ([dx], [dy]): how far (px) a finger has gone since the last frame.
     */
    fun step(s: Simulation, real: Double, allow: Boolean, live: Boolean, gas: Boolean, dx: Double, dy: Double) {
        val r = s.race; val o = r.orb; val dt = min(real, .1)
        if (!allow || r.resets != resets) { val cut = r.resets != resets; resets = r.resets; seenRam = r.ramAt; wasOut = o.air > 0; if (!on || cut || s.phase != Phase.RUNNING) { reset(); return }; if (led) back() }
        this.live = live
        val up = o.air > 0.08 && !wasOut; if (o.air <= 0.0) wasOut = false
        val rammed = r.ramAt != seenRam && r.ramAt > 0; seenRam = r.ramAt
        if (allow && (kind == Kind.NONE || kind == Kind.BACK)) {
            if (up && o.air < .35) { val left = flightLeft(s); if (left >= EPIC_AIR && !o.held && great(r) && leapt(r)) begin(Kind.LEAP, s, gas, left) }
            if (rammed && !led && o.air < .25 && !o.held) s.rivals.firstOrNull { it.id == r.ramWho && !it.out }?.let { begin(Kind.RAM, s, gas, 0.0); other = it }
        }
        if (up) wasOut = true
        t += dt; var want = 1.0
        when (kind) {
            Kind.NONE -> {}
            Kind.LEAP -> {
                // (what is left of the scene over what is left of the flight, so both end together; it neither leaps on nor stands, whatever comes up below)
                val left = flightLeft(s); p = min(1.0, p + dt * pace * ((1 - p) / max(left, .02)).coerceIn(.8 / span, 1.25 / span))
                // (7.2.0) only the middle of the flight is the scene ([w]: 0..1 through it): before it and after it the world goes at its own pace. (7.1.0: slower and slower from the lip on.)
                val w = ((p - .5) / (2 * AROUND) + .5).coerceIn(0.0, 1.0); val b = sin(PI * w); want = if (live) 1.0 else 1 - (1 - least) * b * b
                turned(dx, dy)
                // how much of the scene has gone by as it is seen (0..1): most of that time is in the middle. The eye goes by this, so it turns evenly while the world almost stands
                val u = if (live) p else seen(w, least); if (w > 0 && !sunk) { sunk = true; dips++ }; val k = ease(u / .16); look = k * .92; val arch = sin(PI * u)
                if (!hand) {
                    // it sets out with the first of the slowing, not once the world stands: partly by the time that is seen, partly by the flight itself, and from a little before to a little after
                    val go = sweep(.60 * u + .40 * ((p - .5) / (2 * TURNING) + .5).coerceIn(0.0, 1.0))
                    yaw = side * (if (live) SWING * arch * arch else 2 * PI * go)
                    pitch = when (kindOf) { 0 -> -.50 * arch; 1 -> .38 * sin(2 * PI * u); else -> -.36 * arch * arch + .12 * sin(2 * PI * u) }
                    tilt = side * .10 * arch
                }
                far = 1 - (1 - CLOSE) * arch * arch; zoom = -7.0 * arch
                if (p >= (if (live) .96 else .5 + TURNING) || o.air <= 0.0 && t > .1 || t > LONGEST) back()
            }
            Kind.RAM -> {
                val q = other!!; val long = if (live) GLANCE else RAM_TIME; val bx = q.x - s.x; val bz = q.z - s.z
                // how far to the left of the nose he is
                val h = atan2(-o.nose.x, -o.nose.z); var a = atan2(-bx, -bz) - h; while (a > PI) a -= 2 * PI; while (a < -PI) a += 2 * PI
                val m = 2 * (t / long).coerceIn(0.0, 1.0) - 1; want = if (live) 1.0 else 1 - .90 * (1 - m * m * m * m)   // (slowest half way, here too)
                turned(dx, dy); val k = ease(t / .45)
                if (!hand) {
                    // (the eye goes round to his side: he is before it, hurt, and mine beyond him; with friends it only looks his way)
                    val goal = if (live) (a * .5).coerceIn(-.45, .45) else -(a * .5).coerceIn(-1.15, 1.15)
                    h0 += (goal - h0) * (1 - exp(-6.0 * dt)); yaw = h0 * k; pitch = -.20 * k * (if (live) .4 else 1.0)
                }
                there = (if (live) .35 else .72) * k * (1 - ease((hypot(bx, bz) - 14) / 12)); look = k * (if (live) .4 else .95); far = 1 - .14 * k; zoom = (if (live) -3.0 else -13.0) * k; tilt = -.05 * k * (if (a > 0) 1 else -1)
                if (t >= long || q.out) back()
            }
            Kind.BACK -> {
                // straight again (by the shorter way, or on to the end of its round, [back]); and the farther it has to go, the longer the world waits
                val e = (t / t0).coerceIn(0.0, 1.0); val f = 1 - e * e * e * (e * (e * 6 - 15) + 10)
                yaw = y0 * f; pitch = p0 * f; far = 1 + (f0 - 1) * f; look = l0 * f; zoom = z0 * f; tilt = i0 * f; there = o0 * f
                want = if (live || pushOn) 1.0 else 1 - .62 * ease((abs(yaw) - .35) / .9)
                if (e >= 1.0) reset()
            }
        }
        if (led || kind == Kind.RAM) { val f = 1 - ease(t / .5); if (f > 0) { if (!hand) { yaw += y0 * f; pitch += p0 * f }; far += (f0 - 1) * f; look = max(look, l0 * f); zoom += z0 * f } }
        pace = if (live) 1.0 else if (kind == Kind.LEAP && !joined) want else pace + (want - pace) * (1 - exp(-dt * 30)); if (want == 1.0 && pace > .99) pace = 1.0
    }

    /** What it steers meanwhile: along the way, in the lane it was in. */
    fun steer(s: Simulation) = lineSteer(s, lane, 18.0, 2.0)

    private fun begin(k: Kind, s: Simulation, gas: Boolean, left: Double) {
        val sp = s.race.orb.spot; val l = RaceTrack.world.route.lines[sp.line]
        lane = (sp.side / l.half[sp.i].coerceAtLeast(1.0) * .8).coerceIn(-.6, .6); this.gas = gas; count++; kindOf = (count + RaceTrack.index) % 3; side = if (count % 2 == 0) 1.0 else -1.0
        kind = k; t = 0.0; p = if (k == Kind.LEAP) s.race.orb.air / (s.race.orb.air + left) else 0.0; hand = false; gone = 0.0; h0 = 0.0; there = 0.0; other = null; y0 = yaw; p0 = pitch; f0 = far; l0 = look; z0 = zoom   // (it may begin while the view is still on its way back: it goes on from there)
        // (a piece of D s that slows to L in its middle is seen for D / sqrt(L) s: so a short leap sinks deeper than a long one, and the round takes about as long in both)
        span = max(s.race.orb.air + left, .5); least = (span * 2 * AROUND / EPIC_LONG).let { it * it }.coerceIn(.05, .42); sunk = false; joined = pace < 1.0
    }
    private fun back() {
        pushOn = kind == Kind.RAM   // (off past him, at once)
        // (it came down before its round was over: the eye goes on round to the end of it. Only a mere beginning, or where a finger has turned it, goes back by the shorter way)
        val whole = kind == Kind.LEAP && !hand && !live && abs(yaw) > .6
        kind = Kind.BACK; t = 0.0; if (whole) yaw -= side * 2 * PI else { while (yaw > PI) yaw -= 2 * PI; while (yaw < -PI) yaw += 2 * PI }
        y0 = yaw; p0 = pitch; f0 = far; l0 = look; z0 = zoom; i0 = tilt; o0 = there; t0 = .40 + .32 * abs(yaw) / PI
    }
    /** The finger looks round: from its first real move on the view is his. */
    private fun turned(dx: Double, dy: Double) {
        if (dx == 0.0 && dy == 0.0) return
        gone += hypot(dx, dy); if (!hand) { if (gone < SLOP) return; hand = true }
        yaw -= dx * .0060; pitch = (pitch + dy * .0045).coerceIn(-1.0, .95)
    }

    companion object {
        /** With friends: how far the eye swings out to the side (rad). */
        const val SWING = 1.25
        const val RAM_TIME = 1.55; const val GLANCE = .75
        private const val LONGEST = 9.0; private const val SLOP = 24.0
        private fun ease(x: Double): Double { val c = x.coerceIn(0.0, 1.0); return c * c * (3 - 2 * c) }
        /** The share of a scene's own time that has gone by when the share [p] of the flight has, the world going at 1 - (1 - [l]) sin2(pi p) meanwhile. */
        private fun seen(p: Double, l: Double): Double { val c = p.coerceIn(0.0, 1.0); return atan2(sqrt(l) * sin(PI * c), cos(PI * c)) / PI }
        /** 0..1, evenly in the middle, softly at both ends. */
        private fun sweep(x: Double): Double { val a = .16; val v = 1 / (1 - a); return if (x < a) v * x * x / (2 * a) else if (x > 1 - a) 1 - v * (1 - x) * (1 - x) / (2 * a) else v * (x - a / 2) }

        /** How near the eye comes to the orb half way round it: from where the Far view rides to where the Close one does. */
        val CLOSE = hypot(CameraView.NEAR.back, CameraView.NEAR.up) / hypot(CameraView.ACTION.back, CameraView.ACTION.up)

        /** Is this the course's great leap? (Off a little before its lip counts too: a crest may throw it over the ramp.) */
        private fun great(r: RaceState): Boolean {
            val sp = r.orb.spot; if (sp.line != 0) return false; val l = RaceTrack.world.main; val k = RaceTrack.world.spec.greatLeap; if (k.isNaN()) return false
            // (on the way itself: who has got onto the hill over a cave hops there with the way deep under him, and that was taken for a flight, 7.8.0)
            if (r.orb.y - l.y[sp.i] - l.kick(l.s[sp.i], sp.side) !in -2.0..9.5) return false
            var d = l.s[sp.i] - l.s[l.atKnot(k)]; if (l.closed) { if (d > l.length / 2) d -= l.length else if (d < -l.length / 2) d += l.length }; return d in -30.0..25.0
        }

        /** Did it fly off a ramp (or a crest), and not out of a pipe, a loop or over the edge? */
        private fun leapt(r: RaceState): Boolean { val sp = r.orb.spot; val l = RaceTrack.world.route.lines[sp.line]; return abs(sp.side) < l.half[sp.i] + 1.0 && l.way[sp.i] != Way.PIPE && l.way[sp.i] != Way.RIBBON && !l.ring[sp.i] }

        /** How long (s of the game) the orb still flies as it is going now: until it comes down on the way. (Just off the lip it is still over the lip.) */
        fun flightLeft(s: Simulation): Double {
            val r = s.race; val o = r.orb; val l = RaceTrack.world.route.lines[o.spot.line]; val i = o.spot.i
            val on = o.v.x * l.tx[i] + o.v.z * l.tz[i]; val v = hypot(o.v.x, o.v.z) * (if (on < 0) -1 else 1); var q = 0.0; var was = 0.0
            while (q < 4.0) { q += .03; val j = l.at(l.s[i] + v * q); if (l.way[j] == Way.AIR || q < .16 && o.air < .3) continue; val h = o.y + o.v.y * q - ORB_GRAVITY / 2 * q * q - l.y[j] - l.kick(l.s[j], o.spot.side); if (h <= 0) return if (was > 0) q - .03 * (-h / (was - h)) else q; was = h }
            return q
        }
    }
}
