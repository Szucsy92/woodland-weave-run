/*
 * Woodland Weave Run - RunnerViewTest.kt
 * The eye behind the runner's own orb (sim/RunnerView, 6.1.0): it runs through every land and the caves behind him.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.*

class RunnerViewTest {
    @After fun tidy() = Footing.none()
    private class Ride(val frames: Int, val inTrunk: Int, val under: Int, val jump: Double, val swing: Double, val behind: Int, val off: Double, val mean: Double, val inRock: Int, val dim: Int)

    /** [secs] of running from (x, z) with a hand that steers this way and that; falls do not count, hits push him on. */
    private fun ride(x: Double, z: Double, h: Double, view: CameraView, secs: Int, seed: Long): Ride {
        val r = Random(seed); val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.FREEROAM, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.awake = true; s.x = x; s.z = z; s.heading = h; s.distance = 900.0; Footing.none(); Footing.forest(x, z)
        val v = RunnerView(); var n = 0; var inTrunk = 0; var under = 0; var jump = 0.0; var swing = 0.0; var behind = 0; var off = 0.0; var sum = 0.0; var inRock = 0; var dim = 0
        var steer = 0.0; var want = 0.0; var px = 0.0; var py = 0.0; var pz = 0.0; var pa = 0.0; var ox = 0.0; var oz = 0.0; var oy = 0.0
        for (i in 0 until secs * 60) {
            if (i % 40 == 0) want = (r.nextDouble() * 2 - 1).let { if (abs(it) < .4) 0.0 else it }
            steer += (want - steer) * .12; if (i % 10 == 0) { Footing.forest(s.x, s.z); s.trees = Footing.stand(treesAround(floor(s.x / CELL).toInt(), floor(s.z / CELL).toInt(), .69)).round }
            stepSimulation(s, steer, 1.0 / 60); Footing.track(s, 1.0 / 60); s.hits = 0; s.powerUp = null; if (s.phase != Phase.RUNNING) s.phase = Phase.RUNNING; if (s.warp >= 0 || s.dive >= 0 || s.warpOut >= 0) break
            val feet = groundHeight(s.x, s.z); val fx = -sin(s.heading); val fz = -cos(s.heading)
            v.place(s, view, 1.0 / 60, s.x, feet + 1.6, s.z, s.x + fx * 18, feet + 1.6, s.z + fz * 18, feet, s.heading, 0.0, 0.0, 0.0, s.trees, false, ::groundHeight, Footing::room, Footing::rock)
            if (i < 70) { px = v.eye[0]; py = v.eye[1]; pz = v.eye[2]; pa = atan2(v.target[0] - v.eye[0], v.target[2] - v.eye[2]); ox = s.x; oz = s.z; oy = feet; continue }
            n++; sum += v.gap; if (v.gap < RUNNER_ORB_R + .67) dim++   // (so near that the orb is half gone)
            if (v.eye[1] < groundHeight(v.eye[0], v.eye[2]) + .3) under++
            for (t in s.trees) { val (cx, cz) = t.collisionRadii; val a = (v.eye[0] - t.x) / (cx - .16 + .05); val b = (v.eye[2] - t.z) / (cz - .16 + .05); if (a * a + b * b < 1) { inTrunk++; break } }
            if (Footing.wallGap(s.x, s.z) < 8 && !Footing.top && Footing.wallGap(v.eye[0], v.eye[2]) < -5.1) inRock++
            // is a trunk between the eye and the orb?
            for (t in s.trees) { val (cx, cz) = t.collisionRadii; var hit = false; for (k in 1..19) { val u = k / 20.0; val a = (v.eye[0] + (s.x - v.eye[0]) * u - t.x) / (cx - .16); val b = (v.eye[2] + (s.z - v.eye[2]) * u - t.z) / (cz - .16); if (a * a + b * b < 1) hit = true }; if (hit) { behind++; break } }
            // (how much further the eye went in a frame than he did)
            val his = sqrt((s.x - ox).pow(2) + (s.z - oz).pow(2) + (feet - oy).pow(2)); jump = max(jump, sqrt((v.eye[0] - px).pow(2) + (v.eye[1] - py).pow(2) + (v.eye[2] - pz).pow(2)) - his)
            val a = atan2(v.target[0] - v.eye[0], v.target[2] - v.eye[2]); swing = max(swing, abs(atan2(sin(a - pa), cos(a - pa)))); val o = atan2(s.x - v.eye[0], s.z - v.eye[2]) - a; off = max(off, abs(atan2(sin(o), cos(o))))
            px = v.eye[0]; py = v.eye[1]; pz = v.eye[2]; pa = a; ox = s.x; oz = s.z; oy = feet
        }
        return Ride(n, inTrunk, under, jump, swing, behind, off, sum / max(1, n), inRock, dim)
    }

    @Test fun itRunsBehindHimThroughEveryLand() {
        Wilds.wake(); val r = Random(11); var frames = 0; var trunk = 0; var under = 0; var behind = 0
        for (view in listOf(CameraView.NEAR, CameraView.CHASE)) for (k in 0 until 10) {
            val c = if (k % 2 == 1) Wilds.caves[r.nextInt(Wilds.caves.size)] else null; val l = c?.built?.line; val i = l?.at(l.s[c.built.first] - 25) ?: 0
            val x = l?.x?.get(i) ?: (r.nextDouble() * 4096); val z = l?.z?.get(i) ?: (r.nextDouble() * 4096); val h = if (l != null) atan2(-l.tx[i], -l.tz[i]) else r.nextDouble() * 6.28
            val q = ride(x, z, h, view, 14, 100L + k); if (System.getProperty("say") != null) println("$view $k cave ${c?.number} frames ${q.frames} in trunk ${q.inTrunk} under ${q.under} rock ${q.inRock} jump %.3f swing %.3f hidden ${q.behind} dim ${q.dim} off %.2f gap %.2f".format(q.jump, q.swing, q.off, q.mean))
            frames += q.frames; trunk += q.inTrunk; under += q.under; behind += q.behind
            assertEquals("in the rock", 0, q.inRock); assertTrue("the eye jumped ${q.jump} m", q.jump < .8); assertTrue("the view swung ${q.swing}", q.swing < .1); assertTrue("the orb left the picture: ${q.off}", q.off < .6)
        }
        assertTrue("in a trunk in $trunk frames", trunk < 5); assertEquals("in the ground", 0, under); assertTrue("a trunk before the orb in $behind of $frames", behind < frames / 25)
    }

    @Test fun fromWithinItIsTheEyeItAlwaysWas() {
        Wilds.wake(); Footing.none(); Footing.forest(40.0, 60.0); val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.CLASSIC, Phase.MENU); s.x = 40.0; s.z = 60.0; val v = RunnerView()
        fun put(view: CameraView, within: Double) = v.place(s, view, 1.0 / 60, 40.1, 7.0, 60.2, 41.0, 7.5, 42.0, 5.4, 0.0, 0.0, 0.0, within, emptyList(), false, { _, _ -> 5.4 }, { _, _ -> 8.0 }, { _, _ -> false })
        put(CameraView.WOODLAND, 0.0); assertArrayEquals(doubleArrayOf(40.1, 7.0, 60.2), v.eye, 0.0); assertArrayEquals(doubleArrayOf(41.0, 7.5, 42.0), v.target, 0.0); assertEquals(0.0, v.out, 0.0)
        repeat(90) { put(CameraView.NEAR, 0.0) }; assertEquals(1.0, v.out, 1e-9); assertTrue("gap ${v.gap}", v.gap in 3.4..4.6)
        put(CameraView.NEAR, 1.0); assertArrayEquals(doubleArrayOf(40.1, 7.0, 60.2), v.eye, 1e-9)   // (a fall, a gate, a black hole)
        repeat(90) { put(CameraView.CHASE, 0.0) }; assertTrue("gap ${v.gap}", v.gap in 4.6..5.9)
    }

    @Test fun aPowerUpMeltsIn() { assertEquals(0.0, meltIn(0.0), 0.0); assertEquals(1.0, meltIn(1.0), 0.0); var last = 0.0; for (i in 1..20) { val m = meltIn(i / 20.0); assertTrue(m > last); last = m }; assertEquals(CameraView.NEAR, com.woodlandweave.run.data.Settings().runView) }
}
