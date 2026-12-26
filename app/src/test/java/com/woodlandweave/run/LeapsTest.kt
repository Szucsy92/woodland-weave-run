/*
 * Woodland Weave Run - LeapsTest.kt
 * The lip and the landing are known before they are there (sim/Leaps.kt), so the growl of a leap is not heard after it.
 */
package com.woodlandweave.run

import com.woodlandweave.run.audio.Pull
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeapsTest {
    /** Round every course: each long flight is told a moment before the lip, and its end a moment before the ground; and the growl begins with it, twice a leap. */
    @Test fun everyLeapIsForeseen() {
        val dt = 1.0 / 60; var leaps = 0; var early = 0; var soon = 0
        for (c in CourseCatalog.specs.indices) {
            val s = Simulation(); s.mode = GameMode.RACE; s.trackId = c; s.raceField = emptyList(); s.raceSlot = 0; placeOnGrid(s); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = true
            val p = Pull(); var k = 0; var lip = -9.0; var land = -9.0; var was = 0.0; var up = 0.0; var told = 0.0; var resets = 0; var growl = 0.0; var begun = -9.0
            while (k++ < 60 * 60) { val t = k * dt; stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), dt); s.elapsed += dt; val o = s.race.orb
                val a = Leaps.off(s, .14) < Leaps.NEVER; val b = Leaps.down(s, .18) < Leaps.NEVER; if (a && t - lip > .3) lip = t; if (b && t - land > .3) land = t
                p.step(s.race.speed, 50.0, dt, o.v.x, o.v.y, o.v.z, o.air, a, b); if (p.growl > growl + .05 && t - begun > .12) begun = t; growl = p.growl
                if (o.air > 0 && was == 0.0) { up = t; told = t - lip }
                if (o.air == 0.0 && was > .9 && s.race.resets == resets) { leaps++; if (told in .04..0.20) early++; if (t - land in .06..0.26 && t - begun in .04..0.26) soon++ }
                resets = s.race.resets; was = o.air }
        }
        println("$leaps leaps, $early told at the lip, $soon before the ground"); assertTrue("$leaps", leaps > 15); assertTrue("$early of $leaps", early >= leaps * .85); assertTrue("$soon of $leaps", soon >= leaps * .85)
    }
    /** On the ground, with nothing ahead, there is nothing to tell. */
    @Test fun aStillOrbDoesNotLeap() { val s = Simulation(); s.mode = GameMode.RACE; s.trackId = 0; s.raceField = emptyList(); s.raceSlot = 0; placeOnGrid(s); assertEquals(Leaps.NEVER, Leaps.off(s, .2), 0.0); assertEquals(Leaps.NEVER, Leaps.down(s, .2), 0.0) }
}
