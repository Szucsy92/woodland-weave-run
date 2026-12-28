package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** The cave coming apart between two stages of Infinity (sim/StageGlitch.kt). */
class StageGlitchTest {
    @After fun back() { RaceTrack.select(0) }

    /** First the colours, then the blocks; all is apart when the world may be changed, and it comes together again: one to one and a half seconds, without a leap. */
    @Test fun itComesApartAndTogetherWithoutALeap() {
        val g = StageGlitch(); val dt = 1.0 / 60; g.step(dt, true, 2.0); assertFalse(g.on); g.step(dt, false, .1); assertFalse("nothing begins before the next stage stands", g.on)
        var t = 0.0; var a = 0.0; var c = 0.0; var hue = -1.0; var broke = -1.0
        while (!g.open && t < 3) { g.step(dt, true, .5 - t); t += dt; assertTrue(g.apart - a in 0.0.. .09); assertTrue(g.colour - c in 0.0.. .12); a = g.apart; c = g.colour; if (hue < 0 && c > .1) hue = t; if (broke < 0 && a > .1) broke = t }
        assertTrue("$hue $broke", hue < broke - .1); assertEquals(1.0, g.apart, 0.0); assertEquals(1.0, g.colour, 0.0)
        // it waits there as long as it has to
        repeat(9) { g.step(dt, true, .1) }; assertTrue(g.open); assertEquals(1.0, g.apart, 0.0)
        g.changed(); assertFalse(g.open); assertEquals(1.0, g.apart, 0.0)
        while (g.on && t < 5) { g.step(dt, false, 9.0); t += dt; assertTrue(a - g.apart in 0.0.. .09); assertTrue(c - g.colour in 0.0.. .12); a = g.apart; c = g.colour }
        assertEquals(0.0, a, 0.0); assertEquals(0.0, c, 0.0); assertTrue("$t s", t in 1.0..1.6)
    }

    /** The world may be changed anywhere round the middle, for whoever brakes there: nothing moves, the metres raced go on, and it is one picture. */
    @Test fun itMayBeChangedAnywhereRoundTheMiddle() {
        for (off in listOf(-55.0, -20.0, 30.0)) { val s = Simulation(); s.trackId = CourseCatalog.INFINITY; s.raceField = emptyList(); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; placeOnGrid(s); s.race.countdown = 0.0; s.race.crossed = true
            val scene = RaceTrack.scene; val l = RaceTrack.line; putOnLine(s, 0, l.at(RaceTrack.world.goal + off), 0.0, 40.0); s.race.crossed = true; RaceTrack.nextUp = false; RaceTrack.early = StageGlitch.EARLY; stepRace(s, 0.0, 1.0 / 60); assertEquals(0, RaceTrack.leg)
            val p = s.race.progress(); val x = s.x; val y = s.race.y; RaceTrack.nextUp = true; stepRace(s, 0.0, 1.0 / 60); assertEquals("$off", 1, RaceTrack.leg); assertEquals(scene, RaceTrack.scene); assertEquals("$off", p + 40.0 / 60, s.race.progress(), 2.6); assertTrue(abs(s.x - x) < 1.2 && abs(s.race.y - y) < .7)
            var t = 0.0; while (t < 3) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); t += 1.0 / 60 }; assertEquals(1, s.race.lap); assertTrue(s.race.progress() > p + 100); RaceTrack.select(CourseCatalog.INFINITY); assertTrue(RaceTrack.scene > scene) }
    }
}
