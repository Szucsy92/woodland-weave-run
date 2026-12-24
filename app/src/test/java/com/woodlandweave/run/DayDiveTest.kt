/*
 * Woodland Weave Run - DayDiveTest.kt
 * Through a day gate behind the runner's own orb (sim/DayDive.kt, 6.3.0): the orb goes first and is right before the eye all the way, whichever side he comes from.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class DayDiveTest {
    @After fun tidy() = Footing.none()

    @Test fun theOrbGoesFirstAndStaysBeforeTheEye() {
        Wilds.wake()
        for (view in listOf(CameraView.NEAR, CameraView.CHASE)) for (side in listOf(0.0, 1.5, -2.5, 3.6, -4.0)) for (h0 in listOf(0.0, 1.0, 4.0)) for (fps in listOf(30, 60)) {
            Footing.none(); val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.FREEROAM, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.distance = 900.0
            val gx = 500.0; val gz = 700.0; val fx = -sin(h0); val fz = -cos(h0); s.heading = h0; s.x = gx - fx * 14 + cos(h0) * side; s.z = gz - fz * 14 - sin(h0) * side; s.trees = emptyList()
            val v = RunnerView(); val dt = 1.0 / fps; val gate = DayGate(gx, gz, "d"); var began = -1.0; var t = 0.0; var ex = 0.0; var ey = 0.0; var ez = 0.0; var under = 0; var day = s.daySide; var turnedAt = -1.0; var last = 1.15; var throughAt = -1.0; var pyaw = 0.0
            val name = "$view side $side heading $h0 at $fps"
            while (t < 4.0) {
                if (s.dive < 0) enterDayGate(s, gate, true); if (s.dive >= 0 && began < 0) began = t
                if (s.dive >= 0) stepSimulation(s, 0.0, dt) else { val p = 9.0; s.x -= sin(s.heading) * p * dt; s.z -= cos(s.heading) * p * dt }
                val sx = -sin(s.heading); val sz = -cos(s.heading)
                v.place(s, view, dt, s.x, 1.6, s.z, s.x + sx * 18, 1.6, s.z + sz * 18, 0.0, s.heading, 0.0, 0.0, 0.0, emptyList(), false, { _, _ -> 0.0 }, { _, _ -> 8.0 }, { _, _ -> false })
                if (s.dive >= 0) v.dive(s, 0.0, 0.0)
                val tx = v.target[0] - v.eye[0]; val ty = v.target[1] - v.eye[1]; val tz = v.target[2] - v.eye[2]; val ox = v.orb[0] - v.eye[0]; val oy = v.orb[1] - v.eye[1]; val oz = v.orb[2] - v.eye[2]
                val off = acos(((tx * ox + ty * oy + tz * oz) / sqrt(tx * tx + ty * ty + tz * tz) / sqrt(ox * ox + oy * oy + oz * oz)).coerceIn(-1.0, 1.0))
                if (began >= 0) {
                    assertTrue("$name: the orb is ${Math.toDegrees(off)} degrees off the middle ${t - began} s in", off < .58); assertTrue("$name: ${v.gap} m", v.gap in 1.3..7.5)
                    if (v.orb[1] < 0) under++; if (s.daySide != day) { day = s.daySide; assertEquals("the world switches once", -1.0, turnedAt, 0.0); turnedAt = t - began; assertTrue("$name: the orb went first", under > 0) }
                    // the eye never jumps (the cut itself moves it hardly: it is in the ring's middle then)
                    val d = sqrt((v.eye[0] - ex).pow(2) + (v.eye[1] - ey).pow(2) + (v.eye[2] - ez).pow(2)); assertTrue("$name: the eye jumped $d m, ${t - began} s in", d < 30.0 * dt + .02); assertTrue("$name: the eye is in the ground", v.eye[1] > .3)
                }
                ex = v.eye[0]; ey = v.eye[1]; ez = v.eye[2]; t += dt
            }
            assertTrue("$name: never entered", began >= 0); assertEquals(DIVE_THROUGH, turnedAt, .06); assertEquals("half a turn", 0.0, sin(s.heading - h0), 1e-6); assertTrue(cos(s.heading - h0) < 0)
            assertTrue("he runs on, away from the ring", hypot(s.x - gx, s.z - gz) > 8); assertEquals(1.15, v.orb[1], 1e-6)
        }
    }

    @Test fun theWayIsOnePiece() {
        assertEquals(RUNNER_ORB_HIGH, diveHeight(0.0), 1e-9); assertEquals(0.0, diveHeight(DIVE_IN - 1e-9), 1e-6); assertEquals(0.0, diveHeight(DIVE_IN), 1e-9); assertEquals(RUNNER_ORB_HIGH, diveHeight(DIVE_ALL), 1e-9)
        assertEquals("as deep under this world as high over the other", -diveHeight(DIVE_THROUGH - 1e-9), diveHeight(DIVE_THROUGH), 1e-6)
        assertEquals(0.0, diveLens(0.0), 0.0); assertEquals(1.0, diveLens(DIVE_IN), 1e-6); assertEquals(0.0, diveLens(DIVE_ALL), 0.0)
    }

    @Test fun fromWithinItIsAsItWas() {
        val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.FREEROAM, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.x = 0.0; s.z = 4.0; s.heading = 0.0
        assertTrue(enterDayGate(s, DayGate(0.0, 0.0, "d"))); assertFalse(s.diveBehind); var t = 0.0; while (s.dive >= 0) { stepSimulation(s, 0.0, .01); t += .01 }; assertEquals(DAYGATE_TIME, t, .03); assertEquals(-4.0, s.z, 1e-6)
    }

    @Test fun aGlitchTakesHalfTheTime() { assertEquals(.125, FOLLOW_CATCH_FX, 0.0) }
}
