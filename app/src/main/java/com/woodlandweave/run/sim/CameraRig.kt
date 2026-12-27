/*
 * Woodland Weave Run - sim/CameraRig.kt
 * The Dynamic Camera System: an eye on a springy arm behind the orb, in space. It lives on the same course, ground and solids as the orb:
 *  - its up is the orb's (softly), so it goes round a loop and up a pipe's wall with it;
 *  - the arm falls back and the view opens with the speed and with a push on, and closes up when it brakes; it leans into the corners;
 *  - it looks a little ahead along the course, not only where the nose points, so the next stretch comes into the picture before the orb turns;
 *  - it never goes through anything: the arm is swept against the very triangles that are drawn, comes in fast and goes out gently, and under a low
 *    roof it comes down before the roof is there (the caves are built wide and high enough for it: CourseSpec).
 * Pure Kotlin: CameraRigTest flies it over every course.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Collision
import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.Touch
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class CameraRig {
    val eye = V3(); val target = V3(); val up = V3(0.0, 1.0, 0.0)
    /** The view's height angle (degrees), and its roll (rad). */
    var fov = REST_FOV; private set
    var roll = 0.0; private set
    /** The tremble of the ride (rad, up and to the side): hardly there at an even pace, plain while it pulls away, most in a boost. The eye's own, on top of where it looks. */
    var shakeY = 0.0; private set
    var shakeX = 0.0; private set
    private var rumble = 0.0; private var hum1 = 0.0; private var hum2 = 0.0
    /** How far behind the orb it is now (m), and how dark it is where it is (0..1). */
    var boom = 0.0; private set
    var dark = 0.0; private set
    /** The way it looks, seen from above (rad, the game's heading). */
    private val dir = V3(0.0, 0.0, -1.0)
    private var arm = 1.0; private var stretch = 0.0; private var lean = 0.0; private var cut = -1; private var lastSpeed = 0.0; private var push = 0.0; private var rise = 0.0
    private val a = V3(); private val b = V3(); private val c = V3(); private val touch = Touch(); private val w = Collision.Work()

    /** The next view begins anew (it does not glide there from where the last one was). */
    fun fresh() { cut = -1 }

    companion object {
        const val REST_FOV = 68.0
        const val FAST_FOV = 21.0
        /** The eye keeps this far from everything (m): more than the near plane and its corners. */
        const val CLEAR = 0.45
        /** The tremble at its strongest (rad): some three or four pixels of a phone's screen. */
        const val SHAKE = 0.0036
    }

    /**
     * One frame. [look] turns the view round the orb (rad; the menu's drag), [steer] -1..1, [top] the orb's top speed, [now] the game's clock; [trees] the trunks near.
     */
    fun update(body: PodBody, world: CourseWorld, view: CameraView, dt: Double, steer: Double, look: Double, top: Double, now: Double, trees: List<Tree>, pedal: Boolean = false) {
        fov -= seen; seen = 0.0   // (what a scene has narrowed it by: see [scene])
        val r = body.race; val o = r.orb; val sp = o.speed
        val fresh = cut != r.resets
        val k = (sp / top).coerceIn(0.0, 1.5)
        val line = world.route.lines[o.spot.line]; val si = o.spot.i
        // ---- up: the orb's, softly
        val q = if (fresh) 1.0 else 1 - exp(-(if (o.held) 11.0 else if (o.air > 0) 3.0 else 6.5) * dt)
        // on the ground and in the air it leans only half as far as the ground does (a whole banked turn on its side would be hard to read); where the orb is held, all the way
        a.set(o.up); if (!o.held && line.way[si] != Way.PIPE && a.y > 0.2) { a.scale(0.5); a.y += 0.5; a.unit() }
        up.set(up.x + (a.x - up.x) * q, up.y + (a.y - up.y) * q, up.z + (a.z - up.z) * q).unit()
        // ---- the way it looks: the nose, drawn to where the course goes
        a.set(o.nose)
        if (sp > 6 && look == 0.0) {
            val j = line.at(line.s[si] + 20.0 + sp * 0.75)
            line.point(j, 0.35 * o.spot.side.coerceIn(-line.half[j], line.half[j]), 1.0, b)
            b.x -= body.x; b.y -= o.y + ORB_R; b.z -= body.z
            if (r.rough > 0) b.y *= 1 - r.rough   // (up on the rocks: round with the course, but not down into the ground under him)
            val d = b.len()
            if (d in 8.0..90.0 && !o.held && !line.ring[j]) { b.scale(1 / d); if (b.dot(a) > 0.35) a.scale(1 - 0.40).add(b, 0.40) }
            // in the air it looks a little the way it falls
            if (o.air > 0.05) a.y += (o.v.y / max(sp, 10.0)) * 0.25
        }
        a.unit()
        if (look != 0.0) a.turn(up, look)
        val g = if (fresh) 1.0 else 1 - exp(-(if (o.held) 13.0 else 8.5) * dt)
        dir.set(dir.x + (a.x - dir.x) * g, dir.y + (a.y - dir.y) * g, dir.z + (a.z - dir.z) * g).unit()
        // ---- the arm: longer with the speed, thrown back by a push on, thrown in by the brake
        val accel = if (dt > 1e-6) ((sp - lastSpeed) / dt).coerceIn(-40.0, 40.0) else 0.0; lastSpeed = sp
        push += (accel - push) * min(1.0, dt * 4.0)
        val want = 0.24 * k * k + (push / 26.0).coerceIn(-0.24, 0.42) + (if (r.turbo > 0) 0.16 else 0.0)
        stretch += (want - stretch) * min(1.0, dt * 3.2)
        fov += (REST_FOV + FAST_FOV * min(k * k, 1.5) + (if (r.turbo > 0) 5.0 else 0.0) - fov) * (if (fresh) 1.0 else min(1.0, dt * 3.0))
        val back = view.back * (1 + stretch); val high = view.up * (1 + 0.10 * k)
        // ---- where the eye is: over the orb, then back along the view; each stretch as far as it is free
        val px = body.x; val py = o.y + ORB_R; val pz = body.z
        // under a roof (its own, or the one a little further on) it rides lower
        val ahead = line.at(line.s[si] + 6.0 + sp * 0.25)
        val low = line.way[si] == Way.PIPE || line.roof[si] > 0 && line.roof[si] < 11 || line.roof[ahead] > 0 && line.roof[ahead] < 11
        rise += ((if (low) 0.72 else 1.0) - rise) * (if (fresh) 1.0 else min(1.0, dt * 3.0))
        val h = high * rise
        val u = world.collision.sweep(px, py, pz, px + up.x * h, py + up.y * h, pz + up.z * h, CLEAR, touch, w)
        val ox = px + up.x * h * u; val oy = py + up.y * h * u; val oz = pz + up.z * h * u
        a.set(dir).flatten(up); if (a.len() < 1e-3) a.set(o.nose); a.unit()
        val free = if (back < 0.05) 1.0 else world.collision.sweep(ox, oy, oz, ox - a.x * back, oy - a.y * back, oz - a.z * back, CLEAR, touch, w)
        if (fresh || free < arm) arm = if (fresh) free else max(free, arm - dt * 9.0).let { if (it > free + 0.02) free else it } else arm += (free - arm) * min(1.0, dt * 2.2)
        boom = back * arm
        eye.set(ox - a.x * boom, oy - a.y * boom, oz - a.z * boom)
        free(world, trees)
        // ---- the hum of the speed, the dip of a landing
        // (the waves run on by the pace of the moment: until 5.8.0 the pace was multiplied by the clock, and late in a race every little change of speed made the hum jump)
        hum1 += dt * (19 + 14 * k); hum2 += dt * (31 + 20 * k); if (hum1 > 6283.0) hum1 -= 2 * PI * 1000; if (hum2 > 6283.0) hum2 -= 2 * PI * 1000
        val hum = (sin(hum1) * 0.006 + sin(hum2) * 0.004) * (0.2 + k) * 0.6
        // the tremble: the engines push hardest while there is speed to gain
        val pull = if (r.finished) 0.0 else if (r.turbo > 0 || r.ignite > 0) 1.0 else if (pedal) 0.30 + 0.45 * (1.0 - k).coerceIn(0.0, 1.0) + (push / 26.0).coerceIn(0.0, 0.25) else 0.0
        val still = (sp / 8.0).coerceIn(0.0, 1.0) * (if (o.air > 0.1) 0.35 else 1.0)   // (in the air it is quiet)
        rumble += ((0.22 * min(k, 1.0) + pull) * still - rumble) * min(1.0, dt * (if (pull > rumble) 7.0 else 3.0))
        shakeY = (sin(hum1 * 2.35) * 0.6 + sin(hum2 * 1.83 + 1.3) * 0.4) * rumble * SHAKE
        shakeX = (sin(hum1 * 1.77 + 0.7) * 0.6 + sin(hum2 * 2.11) * 0.4) * rumble * SHAKE * 0.6
        val since = now - r.landAt; val dip = if (since in 0.0..0.42) -sin(since / 0.42 * PI) * min(1.0, r.landV / 16.0) * 0.32 else 0.0
        eye.add(up, (hum + dip) * min(1.0, 0.3 + boom))
        // ---- what it looks at: over the orb, down the course
        val over = if (view.back <= 0) 0.75 else 0.55
        target.set(px + dir.x * 17 + up.x * over, py + dir.y * 17 + up.y * over, pz + dir.z * 17 + up.z * over)
        lean += (steer - lean) * min(1.0, dt * 7.0)
        // shoved aside: the view rocks with it
        val shoved = now - r.shovedAt; val rock = if (shoved in 0.0..0.5) sin(shoved / 0.5 * PI) * r.shovedK * 0.075 else 0.0
        roll = -lean * 0.075 * (0.4 + 0.6 * min(k, 1.0)) + rock
        val lit = world.darkAt(o.spot); dark += (lit - dark) * (if (fresh) 1.0 else min(1.0, dt * 3.5))
        cut = r.resets
    }

    /** Beside a trunk, not in it; and over the ground. */
    private fun free(world: CourseWorld, trees: List<Tree>) {
        for (t in trees) {
            val dx = eye.x - t.x; val dz = eye.z - t.z; if (abs(dx) > 3 || abs(dz) > 3) continue
            val (rx, rz) = t.collisionRadii; val need = (rx + rz) * 0.5 + CLEAR; val d2 = dx * dx + dz * dz
            if (d2 < need * need && d2 > 1e-6) { val d = kotlin.math.sqrt(d2); eye.x = t.x + dx / d * need; eye.z = t.z + dz / d * need }
        }
        val floor = world.terrain.height(eye.x, eye.z) + 0.5; if (eye.y < floor) eye.y = floor
    }

    private var reach = 1.0
    /**
     * After [update], while the Action camera makes a scene ([a], sim/ActionScene.kt): the same view, turned round the orb, raised or lowered, nearer or farther, and looking at the orb (or at the one
     * it has rammed). With nothing turned it is the very same view, so it leaves it and comes back to it without a step. Nothing stands between the eye and the orb here either.
     */
    fun scene(a: ActionScene, body: PodBody, world: CourseWorld, trees: List<Tree>, dt: Double) {
        if (!a.on) { reach = 1.0; return }
        val px = body.x; val py = body.race.y + ORB_R; val pz = body.z
        // where the eye is from the orb: how far along the ground, how high
        this.a.set(eye.x - px, eye.y - py, eye.z - pz); val high = this.a.dot(up); this.a.flatten(up); var flat = this.a.len(); if (flat < 1e-3) { this.a.set(dir).scale(-1.0).flatten(up); flat = this.a.len().coerceAtLeast(1e-3) }
        val el0 = kotlin.math.atan2(high, flat); val el = (el0 + a.pitch).coerceIn(min(el0, -0.95), max(el0, 1.35)); val long = kotlin.math.hypot(high, flat) * a.far
        this.a.scale(1 / flat).turn(up, a.yaw).scale(long * kotlin.math.cos(el)).add(up, long * sin(el))
        // what it looks at: down the way, turned with it; the more the scene wants it, the orb itself (or what is between it and the other)
        b.set(target.x - px, target.y - py, target.z - pz).turn(up, a.yaw)
        val q = a.other; val mx = if (q == null) 0.0 else (q.x - px) * a.there; val my = if (q == null) 0.0 else (q.race.y + ORB_R - py) * a.there; val mz = if (q == null) 0.0 else (q.z - pz) * a.there
        val w0 = 1 - a.look; target.set(px + b.x * w0 + mx * a.look, py + b.y * w0 + (my + 0.35) * a.look, pz + b.z * w0 + mz * a.look)
        val clear = world.collision.sweep(px, py, pz, px + this.a.x + mx * .5, py + this.a.y + my * .5, pz + this.a.z + mz * .5, CLEAR, touch, w)
        if (clear < reach) reach = clear else reach += (clear - reach) * min(1.0, dt * 3.0)
        // (the ordinary view goes up first and then back, over what may stand in the straight way: the nearer to it, the less that counts)
        val out = 1 - (1 - reach) * min(1.0, 2.5 * (abs(a.yaw) + abs(a.pitch) + abs(a.far - 1)) + a.look)
        eye.set(px + (this.a.x + mx * .5) * out, py + (this.a.y + my * .5) * out, pz + (this.a.z + mz * .5) * out)
        free(world, trees); fov += a.zoom; seen = a.zoom; roll += a.tilt; shakeY *= 1 - a.look; shakeX *= 1 - a.look
    }
    private var seen = 0.0
}
