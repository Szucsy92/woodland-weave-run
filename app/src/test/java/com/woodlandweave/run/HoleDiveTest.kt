/*
 * Woodland Weave Run - HoleDiveTest.kt
 * His own orb stays before the eye: into a black hole, through it and out of it (sim/HoleDive.kt), through a survive gate, and as he falls (6.4.0).
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HoleDiveTest {
    @After fun tidy() = Footing.none()
    private val flat = { _: Double, _: Double -> 0.0 }
    private fun long(q: DoubleArray): Double = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2])
    private fun off(v: RunnerView): Double {
        val a = DoubleArray(3) { v.target[it] - v.eye[it] }
        val b = DoubleArray(3) { v.orb[it] - v.eye[it] }
        return acos(((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (long(a) * long(b))).coerceIn(-1.0, 1.0))
    }
    private fun RunnerView.at(s: Simulation, view: CameraView, dt: Double, trees: List<Tree> = emptyList()) { val fx = -sin(s.heading); val fz = -cos(s.heading)
        place(s, view, dt, s.x, 1.6, s.z, s.x + fx * 18, 1.6, s.z + fz * 18, 0.0, s.heading, 0.0, 0.0, 0.0, trees, solid < .99, flat, { _, _ -> 8.0 }, { _, _ -> false })
        if (s.holeIn >= 0 || s.warpBehind && s.warp in 0.0..HOLE_SINK) hole(s, 0.0, 0.0) }
    private fun run(mode: GameMode = GameMode.FREEROAM) = Simulation().also { it.reset(Difficulty.NORMAL, mode, Phase.MENU); beginRun(it); it.phase = Phase.RUNNING; it.distance = 900.0; it.trees = emptyList() }

    @Test fun theOrbGoesFirstThroughABlackHole() {
        Wilds.wake(); var h: BlackHole? = null; for (r in 0..80) { h = holesAround(r * 220.0, 300.0).firstOrNull(); if (h != null) break }; val hole = h!!
        for (view in listOf(CameraView.NEAR, CameraView.CHASE)) for (side in listOf(0.0, 1.4, -2.1)) for (h0 in listOf(0.0, 2.0)) for (fps in listOf(30, 60)) {
            Footing.none(); val s = run(); val fx = -sin(h0); val fz = -cos(h0); s.heading = h0; s.x = hole.x - fx * 9 + cos(h0) * side; s.z = hole.z - fz * 9 - sin(h0) * side
            val v = RunnerView(); val dt = 1.0 / fps; var took = -1.0; var began = -1.0; var t = 0.0; var ex = 0.0; var ey = 0.0; var ez = 0.0; var ox = 0.0; var oz = 0.0; var throws = 0; val name = "$view side $side heading $h0 at $fps"
            v.at(s, view, dt); ex = v.eye[0]; ey = v.eye[1]; ez = v.eye[2]; var left = -1.0
            while (t < 16.0) {
                s.behind = true; s.trees = emptyList(); stepSimulation(s, 0.0, dt); v.solid = if (s.warp >= 0 || s.warpOut >= 0) 0.0 else 1.0; val far = hypot(s.x - ox, s.z - oz) > 12; v.at(s, view, dt); t += dt
                if (s.holeIn >= 0 && took < 0) took = t; if (s.warp >= 0 && began < 0) { began = t; assertTrue("$name: the hole begins as the eye goes in", hypot(v.eye[0] - hole.x, v.eye[2] - hole.z) < HOLE_RADIUS + 1.0) }
                if (began >= 0 && s.warp < 0 && left < 0) left = t
                val d = sqrt((v.eye[0] - ex).pow(2) + (v.eye[1] - ey).pow(2) + (v.eye[2] - ez).pow(2)); if (far && t > dt * 1.5) throws++ else if (t > dt * 1.5) assertTrue("$name: the eye jumped $d m at $t", d < 34 * dt)
                assertEquals("$name: all the way out of the orb", 1.0, v.out, 1e-9); assertTrue("$name: ${Math.toDegrees(off(v))} degrees off the middle at $t", off(v) < .56); assertTrue("$name: ${v.gap} m at $t", v.gap in 1.6..8.0)
                ex = v.eye[0]; ey = v.eye[1]; ez = v.eye[2]; ox = s.x; oz = s.z; if (left > 0 && t > left + 1.0) break
            }
            assertEquals("$name: the eye follows", HOLE_IN, began - took, .05); assertEquals("$name: thrown on twice", 2, throws); assertTrue("$name: never out", left > 0); assertEquals(1, s.universe)
        }
    }

    @Test fun fromWithinTheHoleIsAsItWas() {
        Wilds.wake(); Footing.none(); val s = run(); s.x = 10.0; s.z = 10.0; assertTrue(enterHole(s, BlackHole(10.5, 10.0, "h"))); assertEquals(0.0, s.warp, 0.0); assertEquals(-1.0, s.holeIn, 0.0); assertFalse(s.warpBehind); assertEquals(RUNNER_ORB_HIGH, holeHeight(s), 0.0)
        s.reset(Difficulty.NORMAL, GameMode.FREEROAM, Phase.MENU); assertEquals(-1.0, s.holeIn, 0.0)
    }

    @Test fun nothingHurtsHimOnTheWayIn() {
        Wilds.wake(); Footing.none(); val s = run(); s.behind = true; s.x = 10.0; s.z = 10.0; assertTrue(enterHole(s, BlackHole(10.5, 10.0, "h"))); assertFalse("not twice", enterHole(s, BlackHole(10.5, 10.0, "h")))
        assertFalse(enterDayGate(s, DayGate(10.0, 10.0, "d"))); s.trees = listOf(Tree(10.5, 10.0, 1.0, "t")); var n = 0; while (s.holeIn >= 0 && n++ < 200) stepSimulation(s, 0.0, 1.0 / 60); assertEquals(0, s.hits); assertTrue(s.warp >= 0); assertTrue(n < 30)
    }

    @Test fun aSurviveGateTurnsAsTheEyeGoesThrough() {
        val s = run(); val g = Gate(0.0, 0.0, 0.0, "g"); s.behind = true; s.heading = 0.0; s.x = 0.0; var bent = 0.0; var turned = 99.0; var z = 6.0
        while (z > -8) { s.z = z; val e = z + 3.4; if (turned > 90) bent = max(bent, abs(gateLens(s, listOf(g), 0.0, e))); if (passGate(s, g, 0.0, e)) turned = z; if (turned < 90) assertEquals("then the picture's own kick", 0.0, gateLens(s, listOf(g), 0.0, e), 0.0); z -= .1 }
        assertEquals("the eye was in the ring", -3.4, turned, 1.0); assertTrue("the orb bent: $bent", bent > .8); s.x = 9.0; s.z = 0.0; s.lastGate = ""; assertEquals("not beside the ring", 0.0, gateLens(s, listOf(g), 9.0, 3.0), 0.0)
    }

    @Test fun heFallsBeforeTheEye() {
        Wilds.wake()
        for (view in listOf(CameraView.NEAR, CameraView.CHASE)) for (seed in 0 until 24) { Footing.none(); val s = run(GameMode.CLASSIC); s.x = 100.0 + seed * 170; s.z = 300.0 + seed * 90; s.heading = seed * .7; Footing.forest(s.x, s.z)
            val trees = Footing.stand(treesAround(floor(s.x / CELL).toInt(), floor(s.z / CELL).toInt(), .69)).round.filter { hypot(it.x - s.x, it.z - s.z) > 2.2 }; val v = RunnerView(); val dt = 1.0 / 60
            repeat(60) { v.at(s, view, dt, trees) }; s.phase = Phase.FALLING; s.phaseTime = 0.0; var ex = v.eye[0]; var ey = v.eye[1]; var ez = v.eye[2]
            for (i in 0..240) { val t = i * dt; v.at(s, view, dt, trees); v.lie(s, t, s.x + .4, s.z + .6, view, trees, flat, 0.0)
                val d = sqrt((v.eye[0] - ex).pow(2) + (v.eye[1] - ey).pow(2) + (v.eye[2] - ez).pow(2)); assertTrue("$view $seed: the eye jumped $d m, $t s in", d < .25); assertTrue("$view $seed: ${Math.toDegrees(off(v))} degrees off, $t s in", off(v) < .6); assertTrue("$view $seed: ${v.gap} m, $t s in", v.gap > .9); assertTrue(v.eye[1] > .5)
                ex = v.eye[0]; ey = v.eye[1]; ez = v.eye[2] }
            assertEquals("it lies on the ground", RUNNER_ORB_R * .92, v.orb[1], 1e-9)
            for (t in trees) { val (cx, cz) = t.collisionRadii; val a = (v.eye[0] - t.x) / (cx - .16); val b = (v.eye[2] - t.z) / (cz - .16); assertTrue("$view $seed: in a trunk", a * a + b * b > 1) } }
        assertEquals(1.0, fallBounce(0.0), 0.0); assertEquals(0.0, fallBounce(1.3), 0.0)
    }
}
