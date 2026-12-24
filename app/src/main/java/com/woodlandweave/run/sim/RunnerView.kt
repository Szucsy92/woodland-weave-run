/*
 * Woodland Weave Run - sim/RunnerView.kt
 * The eye behind the runner's own orb in the running modes (6.1.0). Seen from outside he is an orb wandering in the wood.
 *  - The eye hangs on the way he came along: it is where he was a few metres ago, so it goes round every trunk he went round, and through every
 *    cave and over every bank as he did. What is left (a start, a turn of the view in the menu) is swept against the trunks.
 *  - It is laid over the eye the game always had ([place] gets that one, and gives back that very one with the weight 0: the Eyes view).
 *  - The orb stays before the eye everywhere: [dive] is the way through a day gate, [hole] into a black hole, [lie] a fall (6.3.0, 6.4.0).
 * Pure Kotlin: RunnerViewTest runs it through the wood.
 */
package com.woodlandweave.run.sim

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** The runner's own orb: its radius (m), and how high its middle floats over the ground. A little smaller than the power-ups' (.462): they melt into it. */
const val RUNNER_ORB_R = 0.34
const val RUNNER_ORB_HIGH = 1.15

class RunnerView {
    companion object {
        /** The eye keeps this far from the bark (m); his way is no nearer to it. */
        const val CLEAR = 0.12
        /** The points of his way that are kept: one every [STEP] m, more than the longest arm needs. */
        const val STEP = 0.12
        private const val KEPT = 128
        /** The fastest the eye goes round him, and the fastest the view turns (rad/s). */
        const val ROUND = 5.0
        const val SWING = 5.0
        /** The orb stays this near to the picture's middle, up and down (rad): the picture reaches .63. */
        const val LOW = .40
        /** The eye goes through a day gate this low over the ground (m): the ring's hole fills the whole picture then. */
        const val RIM = .32
        /** How high over the orb the eye rides (m): lower than in the Racer, under the crowns. */
        fun lift(v: CameraView) = if (v == CameraView.CHASE) 1.95 else 1.2
    }
    val eye = DoubleArray(3); val target = DoubleArray(3)
    /** The orb's middle. */
    val orb = DoubleArray(3)
    /** How far the view is out of the orb: 0 his own eyes, 1 all the way behind it. And how far the eye is from the orb now (m). */
    var out = 0.0; private set
    var gap = 0.0; private set
    /** How solid the wood is for the eye (0..1): not at all with the Ghost and in a black hole, and it comes back softly after them. */
    var solid = 1.0
    private var run = 0.0; private var arm = 1.0; private var back = 0.0; private var high = 0.0
    private val px = DoubleArray(KEPT); private val py = DoubleArray(KEPT); private val pz = DoubleArray(KEPT); private var head = 0; private var n = 0
    private var known = false; private var hx = 0.0; private var hz = -1.0; private var rise = 1.0; private var ey = 0.0; private var inner = 0.0; private var ang = 0.0; private var rad = 0.0

    /** Somewhere else altogether, or a new view: nothing glides over. */
    fun fresh() { known = false; n = 0 }

    private fun put(x: Double, y: Double, z: Double) { head = (head + 1) % KEPT; px[head] = x; py[head] = y; pz[head] = z; n = min(n + 1, KEPT) }

    /**
     * One frame. [ex]..[tz]: his own eye and what it looks at. [feet]: the height he stands (or falls) at. [heading], [turn]: his way, and the view's turn round him (menu, pause).
     * [pitch]: how steep he looks (rad). [within]: 0..1, how much of the view has to be from within (a fall, a gate, a hole). [ground]: the ground's height; [roof]: the room over it (m); [rock]: a cave's wall.
     */
    fun place(s: Simulation, view: CameraView, dt: Double, ex: Double, eyeY: Double, ez: Double, tx: Double, ty: Double, tz: Double,
              feet: Double, heading: Double, turn: Double, pitch: Double, within: Double, trees: List<Tree>, through: Boolean, ground: (Double, Double) -> Double, roof: (Double, Double) -> Double, rock: (Double, Double) -> Boolean) {
        val fx = -sin(heading); val fz = -cos(heading)
        val y = feet + RUNNER_ORB_HIGH
        orb[0] = s.x; orb[1] = y; orb[2] = s.z
        val turned = s.diveBehind && s.dive >= 0 && s.diveFlipped || s.warpBehind && s.warp in 0.0..HOLE_SINK   // (through a day gate, in a black hole: his way begins anew, straight behind him)
        val cut = !known || n == 0 || hypot(s.x - px[head], s.z - pz[head]) > 12
        // ---- the way he came
        if (cut || turned || s.phase == Phase.MENU) {   // (standing at the start: straight behind him, as far as it is free)
            n = 0; val free = if (through) 1.0 else reach(s.x, s.z, s.x - fx * 8, s.z - fz * 8, trees, s)
            val long = 8.0 * free; var d = long; while (d > 0.0) { val qx = s.x - fx * d; val qz = s.z - fz * d; put(qx, ground(qx, qz) + RUNNER_ORB_HIGH, qz); d -= STEP }
            put(s.x, y, s.z)
        } else { val d = hypot(s.x - px[head], s.z - pz[head]); if (d >= STEP || abs(y - py[head]) > STEP) { val m = min(20, max(1, (d / STEP).toInt())); val ax = px[head]; val ay = py[head]; val az = pz[head]
            for (k in 1..m) { val u = k / m.toDouble(); put(ax + (s.x - ax) * u, ay + (y - ay) * u, az + (s.z - az) * u) } } }
        // ---- how far out: slowly in and out, at once where it has to be
        val wantBack = if (view.back > 0) view.back else 0.0
        if (cut) { back = max(wantBack, CameraView.NEAR.back); high = lift(view); run = if (view.back > 0 && within <= 0) 1.0 else 0.0 }
        if (view.back > 0) { back += (view.back - back) * min(1.0, dt * 4); high += (lift(view) - high) * min(1.0, dt * 4) }
        val goal = if (view.back > 0) 1.0 else 0.0
        run = if (run < goal) min(goal, run + dt / .8) else max(goal, run - dt / .5)
        inner = if (cut) within else max(within, inner - dt / 1.1); val near = 1 - inner   // (drawn in as fast as it has to be, let out again slowly)
        out = soft(run) * soft(near)
        // ---- the place on his way that far back
        var x = px[head]; var z = pz[head]; var low = py[head]; var left = back; var lx = s.x; var ly = y; var lz = s.z
        for (k in 0 until n) {
            val i = (head - k + KEPT) % KEPT; val d = sqrt((px[i] - lx) * (px[i] - lx) + (pz[i] - lz) * (pz[i] - lz) + (py[i] - ly) * (py[i] - ly) * .25)
            if (d >= left && d > 1e-9) { val u = left / d; x = lx + (px[i] - lx) * u; low = ly + (py[i] - ly) * u; z = lz + (pz[i] - lz) * u; left = 0.0; break }
            left -= d; lx = px[i]; ly = py[i]; lz = pz[i]; x = lx; low = ly; z = lz
        }
        // (thrown round by a wall he runs back along it: then the eye comes round behind him, at a pace one can follow, instead of being run past)
        val rx = x - s.x; val rz = z - s.z; val rp = hypot(rx, rz); val along = if (rp > .05) atan2(rx, rz) else atan2(-fx, -fz); val after = back - left   // (how much of his way there is yet)
        val fold = soft((.86 - rp / max(.5, after)) / .3); val a = along + wrap(atan2(-fx, -fz) - along) * fold; val r0 = rp + (after - rp) * fold
        val da = wrap(a - ang); ang = if (cut || turned || s.phase == Phase.MENU) a else ang + da.coerceIn(-ROUND * dt, ROUND * dt); rad = if (cut || turned || s.phase == Phase.MENU) r0 else rad + (r0 - rad).coerceIn(-14 * dt, 14 * dt)
        x = s.x + sin(ang + turn) * rad; z = s.z + cos(ang + turn) * rad; val strayed = turn != 0.0 || abs(da) > 1e-3 || fold > 0
        // ---- as far as it is free of the trunks (and, off his way, of the rock): it draws in and goes out gently
        var free = if (through) 1.0 else reach(s.x, s.z, x, z, trees, s)
        if (strayed) for (k in 1..12) { val u = k / 12.0; if (u >= free) break; if (rock(s.x + (x - s.x) * u, s.z + (z - s.z) * u)) { free = (k - 1) / 12.0; break } }
        arm = if (cut) free else if (free < arm) max(free, arm - dt * 3.2) else arm + (free - arm) * min(1.0, dt * 2.5)
        x = s.x + (x - s.x) * arm; z = s.z + (z - s.z) * arm; low = y + (low - y) * arm
        // ---- how high: over the orb and over the ground there; low under a roof
        val room = min(roof(x, z), roof(s.x, s.z)); val r = if (room < 7.0) .62 else 1.0; rise += (r - rise) * (if (cut) 1.0 else min(1.0, dt * 3))
        var top = (y * .55 + low * .45) + high * rise * (.45 + .55 * arm)
        val floor = ground(x, z); top = max(top, floor + .75); if (room < 7.9) top = min(top, floor + max(.75, room - 1.0))
        ey = if (cut) top else ey + (top - ey) * min(1.0, dt * 14)
        if (solid > 0) for (t in trees) {   // (never in the bark, however it came there)
            val dx = x - t.x; val dz = z - t.z; if (abs(dx) > 5 || abs(dz) > 5 || s.cleared.contains(t.id)) continue
            val (cx, cz) = t.collisionRadii; val nx = dx / (cx - PLAYER_COLLISION_RADIUS + CLEAR); val nz = dz / (cz - PLAYER_COLLISION_RADIUS + CLEAR); val l = hypot(nx, nz); if (l < 1 && l > 1e-6) { x += (t.x + dx / l - x) * solid; z += (t.z + dz / l - z) * solid }
        }
        val bx = x; val bz = z; val by = max(ey, floor + .6)
        // ---- where it looks: past the orb, on his way; in a turn partly at the orb itself, so it stays in the picture
        var cx = s.x - bx; var cz = s.z - bz; val cl = hypot(cx, cz); val vx = -sin(heading + turn); val vz = -cos(heading + turn)
        if (cl > .4) { cx /= cl; cz /= cl } else { cx = vx; cz = vz }
        // (turned back on his own way, thrown round by a wall: the orb itself is what it looks at, till he is on his way again)
        val toOrb = .5 + .5 * soft(.6 - (cx * vx + cz * vz)); var gx = cx * toOrb + vx * (1 - toOrb); var gz = cz * toOrb + vz * (1 - toOrb); val gl = hypot(gx, gz); if (gl > 1e-3) { gx /= gl; gz /= gl } else { gx = vx; gz = vz }
        // (it turns after it softly, and never faster than one can follow)
        val by0 = atan2(hx * gz - hz * gx, hx * gx + hz * gz); val by1 = if (cut || turned) by0 else (by0 * min(1.0, dt * 14)).coerceIn(-SWING * dt, SWING * dt); val c1 = cos(by1); val s1 = sin(by1); val nx = hx * c1 - hz * s1; hz = hx * s1 + hz * c1; hx = nx
        val qx = s.x + hx * 17; val qz = s.z + hz * 17; val far = max(1.0, hypot(qx - bx, qz - bz))
        // (up a steep bank it does not look so high that the orb drops out of the picture, nor down one so low that it goes out at the top)
        val at = atan2(y - by, max(.3, hypot(s.x - bx, s.z - bz))); val qy = by + far * tan(atan2(y + .5 + 17 * sin(pitch) / max(.3, cos(pitch)) - by, far).coerceIn(at - LOW, at + LOW))
        // ---- laid over his own eye
        val w = out
        eye[0] = ex + (bx - ex) * w; eye[1] = eyeY + (by - eyeY) * w; eye[2] = ez + (bz - ez) * w
        target[0] = tx + (qx - tx) * w; target[1] = ty + (qy - ty) * w; target[2] = tz + (qz - tz) * w
        if (w > 0) { val g = ground(eye[0], eye[2]) + .45 * min(1.0, w * 3); if (eye[1] < g) eye[1] = g }
        gap = sqrt((eye[0] - orb[0]) * (eye[0] - orb[0]) + (eye[1] - orb[1]) * (eye[1] - orb[1]) + (eye[2] - orb[2]) * (eye[2] - orb[2]))
        known = true
    }

    /**
     * Through a day gate behind his orb (sim/DayDive.kt), called after [place], whose eye it leaves at the start and comes back to at the end. The orb goes first and stays in the picture; the eye
     * follows it into the ring's middle, looking down after it, is through as the world switches over, and comes up behind it, looking up at it. [gy]: the ground's height in the ring; [feet]: at his feet.
     */
    fun dive(s: Simulation, gy: Double, feet: Double) {
        val t = s.dive.coerceIn(0.0, DIVE_ALL); val away = if (t < DIVE_IN) 1 - soft(t / DIVE_IN) else if (t < DIVE_THROUGH) 0.0 else soft((t - DIVE_THROUGH) / DIVE_OUT)
        orb[0] = s.x; orb[2] = s.z; orb[1] = gy + (feet - gy) * away + diveHeight(t)
        val u = if (!s.diveFlipped) (t / DIVE_THROUGH).coerceAtMost(1.0) else 1 - ((t - DIVE_THROUGH) / DIVE_OUT).coerceIn(0.0, 1.0)   // (0: the eye it had; 1: in the ring)
        val bx = target[0] - eye[0]; val by = target[1] - eye[1]; val bz = target[2] - eye[2]; val yaw0 = atan2(-bx, -bz); val pitch0 = atan2(by, max(1e-6, hypot(bx, bz)))
        val w = u.pow(if (s.diveFlipped) 1.7 else 2.4)
        eye[0] += (s.diveGX - eye[0]) * w; eye[1] += (gy + RIM - eye[1]) * w; eye[2] += (s.diveGZ - eye[2]) * w
        val dx = orb[0] - eye[0]; val dz = orb[2] - eye[2]; val far = hypot(dx, dz); val yawO = s.heading + wrap(atan2(-dx, -dz) - s.heading) * soft(far / 1.6)
        val pitchO = atan2(orb[1] - eye[1], max(far, .25)).coerceIn(-1.45, 1.45)
        val look = soft(if (s.diveFlipped) u / .72 else u / .5); val yaw = yaw0 + wrap(yawO - yaw0) * look; val pitch = pitch0 + (pitchO - pitch0) * look
        target[0] = eye[0] - sin(yaw) * cos(pitch) * 17; target[1] = eye[1] + sin(pitch) * 17; target[2] = eye[2] - cos(yaw) * cos(pitch) * 17
        gap = sqrt((eye[0] - orb[0]) * (eye[0] - orb[0]) + (eye[1] - orb[1]) * (eye[1] - orb[1]) + (eye[2] - orb[2]) * (eye[2] - orb[2]))
    }

    /** Into a black hole behind his orb (sim/HoleDive.kt), called after [place]: the eye goes after the orb to the hole's black middle, and from there, in the hole, back to its place behind it. */
    fun hole(s: Simulation, gy: Double, feet: Double) {
        val inside = s.holeIn < 0; val u = if (inside) 1 - (s.warp / HOLE_SINK).coerceIn(0.0, 1.0) else (s.holeIn / HOLE_IN).coerceIn(0.0, 1.0)
        orb[0] = s.x; orb[2] = s.z; orb[1] = (if (inside) feet else feet + (gy - feet) * soft(u * 2)) + holeHeight(s)
        // (it comes to a stand just before the middle, on the side it comes from)
        val bx = eye[0] - s.holeX; val bz = eye[2] - s.holeZ; val l = max(1e-6, hypot(bx, bz)); if (!inside) { inX = bx / l; inZ = bz / l }
        val px = (if (inside) s.x else s.holeX) + inX * HOLE_EYE; val pz = (if (inside) s.z else s.holeZ) + inZ * HOLE_EYE
        val w = if (inside) u * u * (3 - 2 * u) else u.pow(1.6); val ey = (if (inside) feet else gy) + HOLE_HEIGHT - .5
        eye[0] += (px - eye[0]) * w; eye[1] += (ey - eye[1]) * w; eye[2] += (pz - eye[2]) * w
        val look = soft(u / .6)   // (at the orb, wherever it is; for the rest where it looked)
        val dx = target[0] - eye[0]; val dy = target[1] - eye[1]; val dz = target[2] - eye[2]; val dl = max(1e-6, sqrt(dx * dx + dy * dy + dz * dz))
        val ox = orb[0] - eye[0]; val oy = orb[1] - eye[1]; val oz = orb[2] - eye[2]; val ol = max(1e-6, sqrt(ox * ox + oy * oy + oz * oz))
        target[0] = eye[0] + (dx / dl + (ox / ol - dx / dl) * look) * 17; target[1] = eye[1] + (dy / dl + (oy / ol - dy / dl) * look) * 17; target[2] = eye[2] + (dz / dl + (oz / ol - dz / dl) * look) * 17
        measure()
    }

    /**
     * He has fallen: his orb drops, bounces and comes to lie at ([lx], [lz]); the eye stays outside, comes down behind it and looks on. Called after [place]. [t]: s since the fall began;
     * [dropped]: how high the ground he left is still over him.
     */
    fun lie(s: Simulation, t: Double, lx: Double, lz: Double, view: CameraView, trees: List<Tree>, ground: (Double, Double) -> Double, dropped: Double) {
        val go = soft(t / .95); orb[0] = s.x + (lx - s.x) * go; orb[2] = s.z + (lz - s.z) * go; val g = ground(orb[0], orb[2])
        orb[1] = g + RUNNER_ORB_R * .92 + (RUNNER_ORB_HIGH - RUNNER_ORB_R * .92) * fallBounce(t) + dropped
        var dx = eye[0] - orb[0]; var dz = eye[2] - orb[2]; val l = hypot(dx, dz); if (l > .3) { dx /= l; dz /= l } else { dx = sin(s.heading); dz = cos(s.heading) }
        val far = if (view == CameraView.CHASE) 4.6 else 3.2
        // (as far as it is free of the trunks; if hardly at all, from another side)
        var bestX = dx; var bestZ = dz; var room = reach(orb[0], orb[2], orb[0] + dx * far, orb[2] + dz * far, trees, s)
        if (t < lastT) { sideSet = false; side = 0.0; sideNow = 0.0 }
        if (room < .7 && !sideSet) { sideSet = true; var best = room; for (k in 1..12) { val a = (if (k % 2 == 0) -1 else 1) * ((k + 1) / 2) * PI / 7; val x = dx * cos(a) + dz * sin(a); val z = dz * cos(a) - dx * sin(a); val r = reach(orb[0], orb[2], orb[0] + x * far, orb[2] + z * far, trees, s); if (r > best + .12) { best = r; side = a } } }
        val step = if (t < lastT || t - lastT > .2) 0.0 else t - lastT; sideNow += (side - sideNow).coerceIn(-1.8 * step, 1.8 * step)
        if (sideNow != 0.0) { val a = sideNow; bestX = dx * cos(a) + dz * sin(a); bestZ = dz * cos(a) - dx * sin(a); room = reach(orb[0], orb[2], orb[0] + bestX * far, orb[2] + bestZ * far, trees, s) }
        val want = max(1.25, far * room); lieR = if (step == 0.0 || t < .05) want.coerceAtMost(max(1.25, l)) else lieR + (want - lieR).coerceIn(-5 * step, 2.5 * step)   // (a trunk that comes between them draws it in softly)
        val r = lieR; val ex = orb[0] + bestX * r; val ez = orb[2] + bestZ * r; val w = soft(t / 1.25)
        eye[0] += (ex - eye[0]) * w; eye[2] += (ez - eye[2]) * w
        for (q in trees) { val ax = eye[0] - q.x; val az = eye[2] - q.z; if (abs(ax) > 5 || abs(az) > 5 || s.cleared.contains(q.id)) continue
            val (cx, cz) = q.collisionRadii; val d = hypot(ax / (cx - PLAYER_COLLISION_RADIUS + CLEAR), az / (cz - PLAYER_COLLISION_RADIUS + CLEAR)); if (d < 1 && d > 1e-6) { eye[0] = q.x + ax / d; eye[2] = q.z + az / d } }
        var low = ground(eye[0], eye[2]); for (k in 0 until 6) low = max(low, ground(eye[0] + cos(k * PI / 3) * .5, eye[2] + sin(k * PI / 3) * .5))
        eye[1] = max(low + .55, eye[1] + (max(low + 1.0, g + 1.15) - eye[1]) * w)
        // (it looks at him, a little over him, soon after he is hit)
        val ax = orb[0] - eye[0]; val az = orb[2] - eye[2]; val al = max(.3, hypot(ax, az)); val see = soft(t / .55)
        target[0] += (eye[0] + ax / al * 17 - target[0]) * see; target[2] += (eye[2] + az / al * 17 - target[2]) * see; target[1] += (eye[1] + 17 * tan(atan2(orb[1] - eye[1], al) + .17) - target[1]) * see
        lastT = t; measure()
    }
    private var inX = 0.0; private var inZ = 1.0
    private var side = 0.0; private var sideNow = 0.0; private var lieR = 3.0; private var sideSet = false; private var lastT = 1e9
    private fun measure() { gap = sqrt((eye[0] - orb[0]) * (eye[0] - orb[0]) + (eye[1] - orb[1]) * (eye[1] - orb[1]) + (eye[2] - orb[2]) * (eye[2] - orb[2])) }

    /** The point of his way [d] m behind him, for his orb's tail; its place: [trailX].. */
    fun behind(d: Double): Int { var left = d; var i = head; var k = 1; while (k < n) { val j = (head - k + KEPT) % KEPT; left -= hypot(px[i] - px[j], pz[i] - pz[j]); i = j; if (left <= 0) break; k++ }; return i }
    fun trailX(i: Int) = px[i]
    fun trailY(i: Int) = py[i]
    fun trailZ(i: Int) = pz[i]

    /** How much of the way from (ax, az) to (bx, bz) is free of the trunks (0..1). */
    private fun reach(ax: Double, az: Double, bx: Double, bz: Double, trees: List<Tree>, s: Simulation): Double {
        var best = 1.0; val dx = bx - ax; val dz = bz - az; val far = hypot(dx, dz) + 3.0
        for (t in trees) {
            if (abs(t.x - ax) > far || abs(t.z - az) > far || s.cleared.contains(t.id)) continue
            val (cx, cz) = t.collisionRadii; val rx = cx - PLAYER_COLLISION_RADIUS + CLEAR; val rz = cz - PLAYER_COLLISION_RADIUS + CLEAR
            val ox = (ax - t.x) / rx; val oz = (az - t.z) / rz; val vx = dx / rx; val vz = dz / rz
            val c = ox * ox + oz * oz - 1; val b = ox * vx + oz * vz; if (b >= 0 || c <= 0) continue   // (going away from it)
            val a = vx * vx + vz * vz; if (a < 1e-12) continue
            val q = b * b - a * c; if (q <= 0) continue
            val u = (-b - sqrt(q)) / a; if (u in 0.0..best) best = u
        }
        return best
    }
    private fun wrap(a: Double) = atan2(sin(a), cos(a))
    private fun soft(v: Double): Double { val u = v.coerceIn(0.0, 1.0); return u * u * (3 - 2 * u) }
}

/** How high his orb still is [t] s into a fall, 1 (as he ran) .. 0 (on the ground): it drops and bounces, less each time. */
fun fallBounce(t: Double): Double = when {
    t < .38 -> 1 - (t / .38) * (t / .38)
    t < .80 -> { val k = (t - .38) / .42; .42 * 4 * k * (1 - k) }
    t < 1.08 -> { val k = (t - .80) / .28; .15 * 4 * k * (1 - k) }
    t < 1.24 -> { val k = (t - 1.08) / .16; .05 * 4 * k * (1 - k) }
    else -> 0.0
}

/** How long a shockwave's ring takes to grow out of the orb to the size with which it goes on ahead (s): one ring all the way (the drawing is in Shaders.postFs). */
const val WAVE_BURST = 0.42

/** How a power-up melts into him: it is drawn to the orb over [MELT] seconds. 0 where it lay, 1 in him: slow at first, then it falls in. */
const val MELT = 0.45
fun meltIn(k: Double): Double { val u = k.coerceIn(0.0, 1.0); return u * u * (3 - 2 * u) }
