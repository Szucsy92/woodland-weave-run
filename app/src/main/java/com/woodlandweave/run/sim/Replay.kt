/*
 * Woodland Weave Run - sim/Replay.kt
 * A race shown again as it was (6.0.0): the tape's orbs move as they did, and other eyes see them: riding along behind, low over the ground, ahead of it looking back, at its side and overtaking it,
 * standing by the way as it flies past, high over it, going round it. Every scene is cut into shots of a few seconds; for each the eyes are tried out against the course (nothing may stand between eye
 * and orb, in a cave or a pipe only the near ones) and the best that was not just used is taken. The best scenes slow down for their moment. Pure Kotlin (ReplayTest flies it over the courses).
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Collision
import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.Touch
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The eyes. [near]: it can ride along where there is a roof. */
enum class ActionCam(val near: Boolean) { CHASE(true), LOW(true), FRONT(true), LEFT(false), RIGHT(false), ROADSIDE(false), CRANE(false), ORBIT(false) }

/** [trees]: the trunks round a place (at most some 20 m off). [slow]: slow down for the moments (the best scenes). */
class Replay(val tape: RaceTape, private val world: CourseWorld, val scenes: List<Scene>, val slow: Boolean, val loop: Boolean, private val trees: (Double, Double) -> List<Tree> = { _, _ -> emptyList() }) {
    /** The scene on show and the time on the tape. */
    var k = 0; private set
    var t = scenes.firstOrNull()?.from ?: 0.0; private set
    var over = scenes.isEmpty(); private set
    val scene get() = scenes[k.coerceIn(0, scenes.size - 1)]
    /** Counts the cuts (what is smoothed over time begins anew at one). */
    var cuts = 0; private set
    /** How far the scene is faded to black at its ends (0 clear .. 1). */
    var fade = 1.0; private set
    val eye = V3(); val target = V3(); val up = V3(0.0, 1.0, 0.0); var fov = 60.0; private set; var dark = 0.0; private set
    /** The course's sample the eye is by, for whoever draws. */
    var index = 0; private set
    var cam = ActionCam.CHASE; private set
    /** How fast the tape runs now. */
    var pace = 1.0; private set

    private var resets = -1; private var shotFrom = 0.0; private var shotTo = -1.0; private val used = ArrayDeque<ActionCam>(); private var shots = 0; private var arm = 1.0
    private val stand = V3(); private val a = V3(); private val b = V3(); private val c = V3(); private val d = V3(); private val touch = Touch(); private val w = Collision.Work(); private var held: ActionCam? = null

    /** [dt] s of the watcher's time on. */
    fun step(dt: Double) {
        if (over) return
        val s = scene; val e = abs(t - s.at)
        val want = if (slow && s.kind != Moment.START) .38 + .62 * smooth((e - .35) / .75) else 1.0
        pace += (want - pace) * min(1.0, dt * 9); t += dt * pace
        if (t >= s.to) { if (k + 1 < scenes.size) go(k + 1) else if (loop) go(0) else { t = s.to; over = true } }
        val r = tape.pods[0].at(t)!!.resets; val set = r != resets; resets = r   // (it was set back onto the way: the eye goes there with it)
        if (t >= shotTo || shotTo < 0 || set) cut()
        look(dt)
        fade = if (slow) max(1 - (t - scene.from) / .22, 1 - (scene.to - t) / .22).coerceIn(0.0, 1.0) else max(0.0, 1 - (t - scenes[0].from) / .3).coerceIn(0.0, 1.0)
    }

    /** On to scene [i]. */
    fun go(i: Int) { if (scenes.isEmpty()) return; k = i.coerceIn(0, scenes.size - 1); t = scene.from; pace = 1.0; shotTo = -1.0; over = false }
    /** Another eye, from here on. */
    fun nextCam() { held = null; shotTo = t }

    private fun smooth(u: Double): Double { val q = u.coerceIn(0.0, 1.0); return q * q * (3 - 2 * q) }

    /** The orb it is about, its middle at time [q], evened out over [over] s to both sides. */
    private fun middle(q: Double, over: Double, out: V3): V3 {
        out.set(0.0, 0.0, 0.0); var n = 0; val m = tape.pods[0].at(q)!!
        for (j in -3..3) { val p = tape.pods[0].at((q + over * j / 3).coerceIn(tape.from, tape.to))!!; if (p.resets != m.resets) continue; out.x += p.x; out.y += p.y + ORB_R; out.z += p.z; n++ }
        return out.scale(1.0 / n)
    }
    /** The way it goes at [q] (unit), evened out. */
    private fun way(q: Double, out: V3): V3 {
        out.set(0.0, 0.0, 0.0); val m = tape.pods[0].at(q)!!
        for (j in -3..3) { val p = tape.pods[0].at((q + .10 * j).coerceIn(tape.from, tape.to))!!; if (p.resets != m.resets) continue; if (p.speed > 2) { out.x += p.vx / p.speed; out.y += p.vy / p.speed; out.z += p.vz / p.speed } else { out.x += p.nx; out.y += p.ny; out.z += p.nz } }
        if (out.len() < .1) out.set(m.nx, m.ny, m.nz); return out.unit()
    }
    private fun head(q: Double, out: V3): V3 { out.set(0.0, 0.0, 0.0); for (j in -3..3) { val p = tape.pods[0].at((q + .10 * j).coerceIn(tape.from, tape.to))!!; out.x += p.ux; out.y += p.uy; out.z += p.uz }; if (out.len() < .1) out.set(0.0, 1.0, 0.0); return out.unit() }

    private fun tight(q: Double): Boolean { val p = tape.pods[0].at(q)!!; val l = world.route.lines[p.line]; val i = p.spot; return l.way[i] == Way.PIPE || l.way[i] == Way.CAVE && !l.hole[i] || l.roof[i] > 0 && !l.hole[i] || l.way[i] == Way.RIBBON && !l.ring[i] }
    private fun ringed(q: Double): Boolean { val p = tape.pods[0].at(q)!!; return world.route.lines[p.line].ring[p.spot] }

    /** The next shot: how long it runs and whose eye it is. */
    private fun cut() {
        val s = scene; shotFrom = t; cuts++; shots++; arm = 1.0
        val left = s.to - t; val h = hash(shots, (s.at * 10).toInt(), 6007)
        // through a scene's moment nothing is cut, if it can be helped: before it or after it
        var long = 2.6 + 2.2 * h; if (slow) long = if (t < s.at - .9 && s.at - t > 1.2) s.at - t - .75 else left
        if (left - long < 1.4) long = left; shotTo = t + max(long, .5)
        if (shotTo >= s.to) shotTo = s.to + 1e-3
        cam = held ?: pick(); used.addLast(cam); while (used.size > 3) used.removeFirst()
    }

    private fun pick(): ActionCam {
        val n = 7; val times = DoubleArray(n) { shotFrom + (min(shotTo, scene.to) - shotFrom) * it / (n - 1) }; val near = times.any { tight(it) }; val ring = times.any { ringed(it) }
        var best = ActionCam.CHASE; var worth = -1e9
        for (q in ActionCam.entries) {
            if (near && !q.near) continue
            var v = 1.4 * hash(shots, q.ordinal, 911) - (if (used.lastOrNull() == q) 3.0 else 0.0) - (if (q in used) 1.0 else 0.0)
            v += when (q) {
                ActionCam.CHASE -> -.5; ActionCam.LOW -> if (scene.kind == Moment.BOOST) 1.0 else .1; ActionCam.FRONT -> if (scene.kind == Moment.PASSED || scene.kind == Moment.OVERTAKE || scene.kind == Moment.BOOST) .9 else 0.0
                ActionCam.LEFT, ActionCam.RIGHT -> if (scene.kind == Moment.OVERTAKE || scene.kind == Moment.SHOVE) 1.0 else .35
                ActionCam.ROADSIDE -> if (ring) 4.0 else if (scene.kind == Moment.FINISH || scene.kind == Moment.LEAP || scene.kind == Moment.PIPE || scene.kind == Moment.FALL) 1.4 else .8
                ActionCam.CRANE -> if (scene.kind == Moment.START) 1.3 else .1; ActionCam.ORBIT -> if (scene.kind == Moment.LEAP) .7 else 0.0 }
            if (ring && q != ActionCam.ROADSIDE) v -= 2.5
            if (q == ActionCam.ROADSIDE) post(ring)
            var seen = 0.0; for (x in times) { place(q, x); middle(x, .0, a); seen += clear(a, eye) }; seen /= n
            v += (seen - 1) * 14
            if (v > worth) { worth = v; best = q }
        }
        if (best == ActionCam.ROADSIDE) post(ring)
        return best
    }

    /** How much of the way from the orb to the eye is free (0..1): of the course, and of trunks. */
    private fun clear(from: V3, to: V3): Double {
        var f = world.collision.sweep(from.x, from.y, from.z, to.x, to.y, to.z, .4, touch, w)
        val dx = to.x - from.x; val dz = to.z - from.z; val dd = dx * dx + dz * dz; if (dd < 1e-6) return f
        for (tr in trees((from.x + to.x) / 2, (from.z + to.z) / 2)) { val q = (((tr.x - from.x) * dx + (tr.z - from.z) * dz) / dd).coerceIn(0.0, 1.0); val gx = from.x + dx * q - tr.x; val gz = from.z + dz * q - tr.z; val (rx, rz) = tr.collisionRadii; if (gx * gx + gz * gz < ((rx + rz) * .5 + .35).let { it * it }) f = min(f, max(0.0, q - .12)) }
        return f
    }

    /** Where the one by the way stands: beside the middle of the shot; a loop is seen from farther off, the whole of it. */
    private fun post(ring: Boolean) {
        val q = shotFrom + (min(shotTo, scene.to) - shotFrom) * (if (ring) .5 else .56); middle(q, .1, a); way(q, b); b.y = 0.0; if (b.len() < .1) b.set(0.0, 0.0, 1.0); b.unit()
        val p = tape.pods[0].at(q)!!; val l = world.route.lines[p.line]; val half = l.half[p.spot]; var best = -1.0
        for (side in intArrayOf(1, -1)) for (far in if (ring) doubleArrayOf(30.0, 24.0) else doubleArrayOf(half + 3.0, half * .8, half + 7.0)) {
            val off = side * far - (if (ring) 0.0 else p.side * .5); val x = a.x - b.z * off; val z = a.z + b.x * off; val g = world.terrain.height(x, z)
            val y = (if (ring) max(g + 2.5, l.y[p.spot] - 2) else max(g + 1.5, a.y - ORB_R + .9)); d.set(x, y, z)
            var free = 0.0; for (j in 0..4) { middle(shotFrom + (min(shotTo, scene.to) - shotFrom) * j / 4, .0, c); free += clear(c, d) }
            if (free > best + .05) { best = free; stand.set(d) }
        }
    }

    /** The eye [q] at time [x] on the tape, without what is in the way. */
    private fun place(q: ActionCam, x: Double) {
        middle(x, .12, a); way(x, b); head(x, up)
        val g = ((x - shotFrom) / max(shotTo - shotFrom, .1)).coerceIn(0.0, 1.0); val p = tape.pods[0].at(x)!!
        if (!p.held && !ringed(x) && !tight(x)) { up.scale(.35); up.y += .65; up.unit() }
        val rx = b.y * up.z - b.z * up.y; val ry = b.z * up.x - b.x * up.z; val rz = b.x * up.y - b.y * up.x   // (to its right)
        fun at(back: Double, right: Double, high: Double) = eye.set(a.x - b.x * back + rx * right + up.x * high, a.y - b.y * back + ry * right + up.y * high, a.z - b.z * back + rz * right + up.z * high)
        when (q) {
            ActionCam.CHASE -> { at(6.0 - 1.2 * g, .9 - 1.8 * g, 1.9); target.set(a).add(b, 9.0); fov = 66.0 + p.speed * .16 }
            ActionCam.LOW -> { at(3.6, -1.3 + 2.4 * g, .15); target.set(a).add(b, 7.0).add(up, .7); fov = 78.0 + p.speed * .12 }
            ActionCam.FRONT -> { at(-7.5 + 1.8 * g, 1.6 - 1.4 * g, 1.1); target.set(a).add(up, .1); fov = 60.0 }
            ActionCam.LEFT -> { at(3.4 - 6.6 * smooth(g), -5.6, .9); target.set(a).add(b, 1.6 - 2.4 * g); fov = 58.0 }
            ActionCam.RIGHT -> { at(3.4 - 6.6 * smooth(g), 5.6, .9); target.set(a).add(b, 1.6 - 2.4 * g); fov = 58.0 }
            ActionCam.CRANE -> { at(15.0 - 4.0 * g, 3.0 - 6.0 * g, 9.5 - 3.5 * g); target.set(a).add(b, 6.0); fov = 56.0 }
            ActionCam.ORBIT -> { val an = PI * (.15 + .95 * g) * (if (hash(shots, 3, 77) < .5) 1 else -1); at(7.2 * cos(an), 7.2 * sin(an), 2.2); target.set(a); fov = 58.0 }
            ActionCam.ROADSIDE -> { eye.set(stand); target.set(a); val far = target.copy().add(eye, -1.0).len(); fov = (2 * atan(4.2 / max(far, 3.0)) * 180 / PI).coerceIn(26.0, 74.0) }
        }
        if (q == ActionCam.ROADSIDE || q == ActionCam.CRANE || q == ActionCam.ORBIT) up.set(0.0, 1.0, 0.0)
        // two of them: the other is kept in the picture
        val o = scene.other; if (o in 1 until tape.pods.size && (q == ActionCam.LEFT || q == ActionCam.RIGHT || q == ActionCam.CRANE || q == ActionCam.ORBIT)) tape.pods[o].at(x)?.let { r -> val e = V3(r.x - a.x, r.y + ORB_R - a.y, r.z - a.z); val m = e.len(); if (m < 18) target.add(e, .38 * (1 - m / 18)) }
    }

    private fun look(dt: Double) {
        place(cam, t); middle(t, 0.0, c); val i = tape.pods[0].at(t)!!.let { index = it.index; world.route.lines[it.line] to it.spot }
        val fresh = t - shotFrom < 1e-3 + dt * 1.5
        if (cam != ActionCam.ROADSIDE) {
            // (a trunk that flashes by before the eye is left there: only the course itself must not hide the orb)
            var f = world.collision.sweep(c.x, c.y, c.z, eye.x, eye.y, eye.z, .4, touch, w)
            if (!fresh && f < arm - .22 && t - shotFrom > .4) { cut(); place(cam, t); middle(t, 0.0, c); if (cam == ActionCam.ROADSIDE) return finish(i.first, i.second); f = world.collision.sweep(c.x, c.y, c.z, eye.x, eye.y, eye.z, .4, touch, w); arm = f }
            arm = if (fresh) f else if (f < arm) max(f, arm - dt * 7) else arm + (f - arm) * min(1.0, dt * 2.0); val use = max(min(arm, f), .12)
            eye.set(c.x + (eye.x - c.x) * use, c.y + (eye.y - c.y) * use, c.z + (eye.z - c.z) * use)
            for (q in trees(eye.x, eye.z)) { val dx = eye.x - q.x; val dz = eye.z - q.z; val (rx, rz) = q.collisionRadii; val need = (rx + rz) * .5 + .4; val d2 = dx * dx + dz * dz; if (d2 < need * need && d2 > 1e-6) { val m = need / kotlin.math.sqrt(d2); eye.x = q.x + dx * m; eye.z = q.z + dz * m } }
        }
        finish(i.first, i.second)
    }
    private fun finish(l: com.woodlandweave.run.world.Line, j: Int) {
        if (l.way[j] != Way.PIPE && l.way[j] != Way.RIBBON) { val floor = world.terrain.height(eye.x, eye.z) + .5; if (eye.y < floor) eye.y = floor }
        dark = l.dark[j]
    }
}

/** Puts the tape's orbs into the picture instead of the live ones, and the live ones back before anything is worked out again ([back]). */
class ReplayStage {
    private var mine: PodSample? = null; private val theirs = ArrayList<PodSample>(); private var hit = -1.0; private val hits = ArrayList<Double>()
    fun show(s: Simulation, r: Replay) {
        mine = sampleOf(s, 0.0); hit = s.foCaughtT; theirs.clear(); hits.clear()
        val me = r.tape.pods[0].at(r.t) ?: return; place(s, me); s.foCaughtT = if (me.caughtT in 0.0..FOLLOW_CATCH_FX) me.caughtT else -1.0
        for (rv in s.rivals) {
            theirs += sampleOf(rv, 0.0); hits += rv.caughtT; val p = r.tape.pods.firstOrNull { it.id == rv.id }?.at(r.t)
            if (p != null) { place(rv, p); rv.caughtT = if (p.caughtT in 0.0..FOLLOW_CATCH_FX) p.caughtT else -1.0 } else rv.race.y = -1e4   // (not on the tape: out of the picture)
        }
    }
    fun back(s: Simulation) {
        val m = mine ?: return; mine = null; place(s, m); s.foCaughtT = hit
        for ((k, rv) in s.rivals.withIndex()) if (k < theirs.size) { place(rv, theirs[k]); rv.caughtT = hits[k] }
    }
}
