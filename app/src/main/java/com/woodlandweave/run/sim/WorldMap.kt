/*
 * Woodland Weave Run - sim/WorldMap.kt
 * "Choose" (7.9.0): the whole world of the running modes as a map one looks round in with the fingers, down to the ground itself, and puts one's orb on; there the run begins.
 *  - far off it is a map ([live] false, gl/MapRenderer.kt draws it): one finger moves it, two zoom (the place between them stays between them), turn it and tilt it, from straight down to level;
 *  - who zooms in farther than over the crowns ([DIVE]) comes down to the ground by himself, and stands there in the game's own picture of the place, alive ([live] true): there one finger looks round,
 *    all the way and up and down, and a tap walks to where it was tapped. Zooming out lifts him over the wood again.
 * This is only the eye and what the fingers do to it: pure Kotlin (WorldMapTest). [ground] says how high the land is.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

class WorldMap(x0: Double, z0: Double, private val ground: (Double, Double) -> Double = Wilds::floor) {
    companion object {
        /** The view's height angle (rad): the running modes' own (GameRenderer.FOV), so that the map and the place go over into each other. */
        const val FOV = 72.0 * PI / 180
        /** How far off (m) the eye may be from the place it looks at. */
        const val FARTHEST = 3300.0; const val NEAREST = .6
        /** From so far off one sees it at the beginning. */
        const val AFAR = 1650.0
        /** The map goes down to this height over the wood; whoever wants to go on comes down to the ground, and whoever leaves that is this high again. */
        const val DIVE = 52.0; const val UP = 95.0
        /** Nearer than the first (under the crowns) it is the game's own picture, farther than the second the map again. */
        const val LAND = 11.0; const val LIFT = 15.0
        /** Nearer than this one finger looks round and does not move the place. */
        const val LOOK = 8.0
        /** How high the eye is when one stands there (m). */
        const val EYES = 1.9
        /** A flight to the place the orb was put on takes so long (s). */
        const val FLIGHT = 1.9
        private fun soft(u: Double): Double { val c = u.coerceIn(0.0, 1.0); return c * c * (3 - 2 * c) }
        private fun ramp(a: Double, b: Double, v: Double) = soft((v - a) / (b - a))
    }

    /** The place it looks at, how far off it is, which way it looks (rad, the game's heading: 0 to the north, more to the left), how far up from straight down (rad; PI/2 level). */
    var x = x0; private set
    var z = z0; private set
    var dist = FARTHEST; private set
    var turn = 0.0; private set
    var tilt = .16; private set
    private var gx = x0; private var gz = z0; private var gd = AFAR; private var gt = 0.0; private var gl = .50
    /** The ground as it is drawn where he comes down (sim/MapFoot.kt), as soon as it is made: it counts the more the nearer he is. */
    var real: ((Double, Double) -> Double)? = null
    private fun land(a: Double, b: Double): Double { val r = real; if (r == null || dist > DIVE) return ground(a, b); val k = 1 - ramp(18.0, DIVE, dist); val g = ground(a, b); return g + (r(a, b) - g) * k }
    /** He is on his way down, or stands there; where to; and that place put right ([stand]). */
    val diving get() = !flying && gd < DIVE; val toX get() = gx; val toZ get() = gz
    fun stand(a: Double, b: Double) { gx = a; gz = b }
    private var y = ground(x0, z0); private var slow = 1.5
    /** The game's own picture is wanted (its ground has to be there: [ready]). */
    var live = false; private set
    /** The ground of the place is made; as long as it is not, the eye does not come nearer than [DIVE]. */
    var ready = false
    /** Is one finger's drag a look round now? */
    val looks get() = live && dist < LOOK && gd < LOOK
    val eye = V3(); val target = V3(); var aspect = 2.0
    private val f = V3(); private val r = V3(); private val u = V3()
    /** So much of standing there (1) and of hanging over it (0). */
    val stands get() = 1 - ramp(1.5, LAND, dist)
    var time = 0.0; private set

    /** How far up it may look at this distance: a map from afar is never level, and on the ground one sees the sky too. */
    private fun highest(d: Double) = if (d > LOOK) 1.36 - .32 * ramp(300.0, 2200.0, d) else 2.45
    private fun kept(d: Double) = d.coerceIn(NEAREST, FARTHEST)

    // ---- the flight to where the orb was put ----
    private var fly = -1.0; private var flySecs = FLIGHT; private var ax = 0.0; private var az = 0.0; private var ad = 0.0; private var at = 0.0; private var al = 0.0; private var bx = 0.0; private var bz = 0.0; private var bd = 0.0; private var bt = 0.0; private var bl = 0.0
    val flying get() = fly >= 0
    /** So long (s) till it is down (it may still wait over the place: [ready]). */
    val left get() = if (fly >= 0) (1 - fly) * flySecs else if (landed) 0.0 else 1e9
    /** It is there. */
    var landed = false; private set
    /** Down to (x, z), looking the way [heading], [near] m behind it. */
    fun flyTo(tx: Double, tz: Double, heading: Double, near: Double) {
        ax = x; az = z; ad = dist; at = turn; al = tilt; bx = x + Wilds.near(tx - x); bz = z + Wilds.near(tz - z); bd = near; bt = turn + wrap(heading - turn); bl = 1.42; fly = 0.0; landed = false
        flySecs = FLIGHT * (.7 + .3 * (ln(max(ad, 1.0) / near) / 5).coerceIn(0.0, 1.0))
    }
    private fun wrap(a: Double): Double { var q = a; while (q > PI) q -= 2 * PI; while (q < -PI) q += 2 * PI; return q }

    /** A frame of [dt] s. */
    fun step(dt: Double) {
        time += dt
        if (fly >= 0) {
            fly += dt / flySecs; var w = fly.coerceIn(0.0, 1.0); if (!ready && ad > DIVE) { val hold = .62; if (w > hold) { fly = hold; w = hold } }   // (it hangs over the place till that is there)
            val e = w * w * w * (w * (w * 6 - 15) + 10); val p = 1 - (1 - e) * (1 - e)
            x = ax + (bx - ax) * p; z = az + (bz - az) * p; dist = exp(ln(ad) + (ln(bd) - ln(ad)) * e); turn = at + (bt - at) * e; tilt = al + (bl - al) * e
            gx = x; gz = z; gd = dist; gt = turn; gl = tilt; if (fly >= 1) { fly = -1.0; landed = true }
        } else {
            // (the first look comes down slowly; the fingers are followed closely)
            slow = max(0.0, slow - dt); val k = 1 - exp(-dt * (if (slow > 0) 2.6 else 14.0)); val d = if (gd < DIVE && !ready && !live) DIVE else gd
            // (between the crowns nobody stays: down and up it goes by itself, in a second)
            val kd = if (d < DIVE && dist > LOOK || d >= DIVE && dist < DIVE * .9) 1 - exp(-dt * 4.2) else k
            x += (gx - x) * k; z += (gz - z) * k; dist = exp(ln(dist) + (ln(d) - ln(dist)) * kd); turn += (gt - turn) * k; gl = gl.coerceIn(0.0, highest(d)); tilt += (gl - tilt) * kd
        }
        if (!live && dist < LAND && ready) live = true else if (live && dist > LIFT) live = false
        val h = land(x, z); y += (h - y) * (if (dt == 0.0) 1.0 else 1 - exp(-dt * 9)); place()
    }
    private fun place() {
        val s = sin(tilt); f.set(-sin(turn) * s, -cos(tilt), -cos(turn) * s)
        val up = y + EYES * stands
        // standing there the eye is at the place itself; hanging over it, so far off
        val d = dist * (1 - stands)
        eye.set(x - f.x * d, up - f.y * d, z - f.z * d)
        val low = land(eye.x, eye.z) + (if (d < .5) .6 else 1.3); if (eye.y < low) eye.y = low
        target.set(eye.x + f.x * 20, eye.y + f.y * 20, eye.z + f.z * 20)
        r.set(cos(turn), 0.0, -sin(turn)); u.set(r.y * f.z - r.z * f.y, r.z * f.x - r.x * f.z, r.x * f.y - r.y * f.x)
    }
    /** The view's up: looking straight down it is the way it is turned. */
    val upward get() = u

    init { step(0.0) }

    // ---- the fingers (all in heights of the screen, from its middle, to the right and up) ----
    /** One finger, from (u0, v0) to (u1, v1): the ground under it goes along; near the ground it looks round instead. */
    fun drag(u0: Double, v0: Double, u1: Double, v1: Double) {
        if (flying) return; slow = 0.0
        if (looks) { gt += (u1 - u0) * 1.5; gl = (gl - (v1 - v0) * 1.3).coerceIn(.2, highest(dist)); return }   // (as one drags a panorama)
        val a = pick(u0, v0); val b = pick(u1, v1)
        if (a != null && b != null) { val m = dist * 2.2; gx += (a.x - b.x).coerceIn(-m, m); gz += (a.z - b.z).coerceIn(-m, m) }
        else { val k = dist * 1.3; val dx = -(u1 - u0) * k; val dy = -(v1 - v0) * k; gx += r.x * dx - sin(turn) * dy; gz += r.z * dx - cos(turn) * dy }
    }
    /** Two fingers: [by] times nearer, the place under (u, v) staying there. */
    fun zoom(by: Double, u0: Double, v0: Double) {
        if (flying || by <= 0) return; slow = 0.0; val before = gd; gd = kept(gd / by)
        if (before >= DIVE && gd < DIVE) { gd = NEAREST; gl = max(gl, 1.42); slow = 0.0 } else if (before < LOOK) { gd = if (by < .93) UP else before; if (gd == UP) gl = min(gl, .95) }
        val q = 1 - gd / before
        if (before >= DIVE) pick(u0, v0)?.let { p -> val m = dist * 2; gx += (p.x - x).coerceIn(-m, m) * q; gz += (p.z - z).coerceIn(-m, m) * q }
    }
    /** ...turned by so much (rad, against the clock). */
    fun twist(a: Double) { if (flying) return; slow = 0.0; gt += a }
    /** ...both up (more than 0) or down: level, or from above. */
    fun lean(dv: Double) { if (flying) return; slow = 0.0; gl = (gl + dv * (if (looks) -1.6 else 2.4)).coerceIn(0.0, highest(gd)) }
    /** Two taps: a good deal nearer there. */
    fun nearer(u0: Double, v0: Double) = zoom(2.6, u0, v0)
    /** A tap on the ground, standing there: he goes there (at most 45 m). */
    fun walk(u0: Double, v0: Double) { if (flying || !looks) return; val p = pick(u0, v0) ?: return; val dx = p.x - x; val dz = p.z - z; val l = hypot(dx, dz); val k = if (l > 45) 45 / l else 1.0; gx = x + dx * k; gz = z + dz * k; slow = 1.4 }
    /** North up again, and seen as at the beginning. */
    fun north() { if (flying) return; slow = .9; gt = turn + wrap(-turn); if (!looks) gl = min(.50, highest(gd)) }
    /** Up and away from the ground, to the whole of it again. */
    fun away() { if (flying) return; slow = 1.4; gd = if (gd < DIVE) UP else if (gd < 260) 620.0 else AFAR; gl = .50 }

    // ---- between the screen and the world ----
    /** Where the ground is under the point (u, v) of the screen, or null (the sky, or too far). */
    fun pick(u0: Double, v0: Double): V3? {
        val t = tan(FOV / 2) * 2; val dx = f.x + (r.x * u0 + u.x * v0) * t; val dy = f.y + (r.y * u0 + u.y * v0) * t; val dz = f.z + (r.z * u0 + u.z * v0) * t; val l = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        val ex = dx / l; val ey = dy / l; val ez = dz / l; var a = 0.0; val most = 2600.0 + dist; val step = max(.25, dist * .012); var q = step; var was = 0.0
        while (a < most) { a += q; val h = eye.y + ey * a - land(eye.x + ex * a, eye.z + ez * a)
            if (h < 0) { var lo = was; var hi = a; repeat(14) { val m = (lo + hi) / 2; if (eye.y + ey * m > land(eye.x + ex * m, eye.z + ez * m)) lo = m else hi = m }; return V3(eye.x + ex * hi, land(eye.x + ex * hi, eye.z + ez * hi), eye.z + ez * hi) }
            was = a; if (ey > 0 && eye.y + ey * a > 420) return null; q = max(step, h * .35) }
        return null
    }
    /** Where something let go of at (u, v) comes to lie: there; and standing on the ground, held up before the sky, it falls to the ground that is seen under it. */
    fun below(u0: Double, v0: Double): V3? { pick(u0, v0)?.let { return it }; if (!looks) return null; var q = v0; while (q > -.5) { q -= .02; pick(u0, q)?.let { return it } }; return null }
    /** Where (px, py, pz) is on the screen: (u, v, how far before the eye); behind it the last one is less than 0. The world being round, it is the nearest one of it that is meant. */
    fun project(px: Double, py: Double, pz: Double, out: V3): V3 {
        val dx = x + Wilds.near(px - x) - eye.x; val dy = py - eye.y; val dz = z + Wilds.near(pz - z) - eye.z; val w = dx * f.x + dy * f.y + dz * f.z; val t = tan(FOV / 2) * 2 * max(abs(w), 1e-3)
        return out.set((dx * r.x + dy * r.y + dz * r.z) / t, (dx * u.x + dy * u.y + dz * u.z) / t, w)
    }
}
