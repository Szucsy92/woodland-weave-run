/*
 * Woodland Weave Run - OrbMotionTest.kt
 * How the orb moves on the ground (sim/OrbMotion.kt): it gathers speed downhill, rolls back off a slope it cannot climb, leaves the ground at a lip and comes down
 * again, goes round a loop with its head down, and its way of standing never jumps (a slip in the pipe once threw the camera about).
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class OrbMotionTest {
    private fun on(id: String): Simulation {
        val s = Simulation(); s.trackId = CourseCatalog.specs.indexOfFirst { it.id == id }; s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0
        return s
    }

    @Test fun itGathersSpeedDownTheMountain() {
        val s = on("mountains"); s.throttle = true; var top = 0.0
        repeat(60 * 60) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; top = max(top, s.race.speed) }
        assertTrue("faster than the engines alone make it: $top", top > raceTop(Difficulty.NORMAL) * 1.1)
    }

    @Test fun itRollsBackOffASlopeItCannotClimb() {
        val s = on("canyon"); val w = RaceTrack.world; val g = w.terrain; val n = V3()
        // a bank beside the way, steep but not a wall
        var bx = 0.0; var bz = 0.0; var found = false
        loop@ for (i in 200 until w.main.n step 7) for (side in -1..1 step 2) for (d in 8..26 step 3) {
            val r = V3(); w.main.right(i, r); val x = w.main.x[i] + r.x * side * (w.main.half[i] + d); val z = w.main.z[i] + r.z * side * (w.main.half[i] + d); g.normal(x, z, n)
            if (n.y in 0.76..0.84) { bx = x; bz = z; found = true; break@loop }
        }
        assertTrue(found)
        val o = s.race.orb; g.normal(bx, bz, n); s.x = bx; s.z = bz; o.y = g.height(bx, bz) + 0.05; o.v.set(0.0, 0.0, 0.0); o.nose.set(-n.x, 0.0, -n.z).unit(); o.up.set(n); o.air = 0.0; o.placed = false
        val y0 = o.y; s.throttle = false; var low = 99999.0
        repeat(120) { stepRace(s, 0.0, 1.0 / 60); s.elapsed += 1.0 / 60; low = min(low, o.y) }
        assertTrue("it stands on the slope: $y0 -> $low", low < y0 - 1.0)
    }

    @Test fun itFliesOffALipAndLands() {
        val s = on("waves"); s.throttle = true; var air = 0.0; var landed = false
        repeat(60 * 40) { val was = s.race.air; stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; air = max(air, s.race.air); if (was > 0.4 && s.race.air <= 0.0) landed = true }
        assertTrue("$air s in the air", air > 0.6); assertTrue(landed)
    }

    @Test fun itGoesRoundTheLoopWithItsHeadDownAndNeverTwitches() {
        for (id in listOf("coaster", "canyon")) {
            val s = on(id); s.throttle = true; var low = 1.0; var twist = 1.0; val old = V3(); var first = true; var t = 0.0; val r = s.race
            while (!r.finished && t < 300) {
                stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60
                val o = r.orb; low = min(low, o.up.y)
                if (o.held && !first) twist = min(twist, o.up.dot(old)); old.set(o.up); first = !o.held
            }
            assertTrue(r.finished)
            if (id == "coaster") assertTrue("never upside down: $low", low < -0.9)
            assertTrue("$id: its up jumped (cos $twist)", twist > 0.80)
        }
    }

    /** Out of the glass pipe, however far round its wall the orb is, it flies on along the way and is level again when it lands (it used to be thrown up to 100 m aside). */
    @Test fun itLeavesThePipeStraightAndTurnsLevel() {
        val s = on("canyon"); val l = RaceTrack.line; val out = (0 until l.n).last { l.way[it] == Way.PIPE }
        for (deg in listOf(0, 40, 80, 120, 180, -60, -100, -150)) {
            s.race.reset(); s.race.countdown = 0.0; s.race.driveT = 9.0; s.throttle = true; val had = s.race.resets
            val i = l.at(l.s[out] - 35); val c = V3(); l.point(i, 0.0, PIPE_R, c); val r = V3(); l.right(i, r); val o = s.race.orb; val t = Math.toRadians(deg.toDouble())
            val nx = -l.ux[i] * kotlin.math.cos(t) + r.x * kotlin.math.sin(t); val ny = -l.uy[i] * kotlin.math.cos(t) + r.y * kotlin.math.sin(t); val nz = -l.uz[i] * kotlin.math.cos(t) + r.z * kotlin.math.sin(t)
            putOnLine(s, 0, i, 0.0, 42.0); s.x = c.x + nx * (PIPE_R - ORB_R); s.z = c.z + nz * (PIPE_R - ORB_R); o.y = c.y + ny * (PIPE_R - ORB_R) - ORB_R; o.up.set(-nx, -ny, -nz); o.on = Stuff.GLASS; o.v.set(o.nose).scale(42.0)
            var worst = 0.0; var past = false
            repeat(60 * 4) { stepRace(s, lineSteer(s, 0.0, 30.0, 1.9).coerceIn(-1.0, 1.0), 1.0 / 60); s.elapsed += 1.0 / 60; s.impact = 0.0; if (s.race.arc > l.s[out] + 6) { past = true; worst = max(worst, kotlin.math.abs(o.spot.side)) } }
            assertTrue("$deg: out of the pipe", past); assertTrue("$deg: $worst m aside", worst < 10.5); assertTrue("$deg: level again (${o.up.y})", o.up.y > 0.8); assertTrue("$deg: put back", s.race.resets == had)
        }
    }
}
