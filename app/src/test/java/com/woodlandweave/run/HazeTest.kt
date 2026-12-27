package com.woodlandweave.run

import com.woodlandweave.run.gl.Haze
import com.woodlandweave.run.sim.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** The haze he comes round out of at a start, and that he is on his way in it already (8.0.6). */
class HazeTest {
    @Test fun itComesAndGoesWithoutALeap() {
        val h = Haze(); var was = 0.0; var most = 0.0; var n = 0
        fun go(want: Boolean) { h.step(1.0 / 60, want); most = maxOf(most, abs(h.now - was)); was = h.now; n++ }
        while (!h.full) go(true)
        assertTrue("$n", n / 60.0 in .3.. .6)
        n = 0; while (h.now > 0) go(false)
        assertTrue("clear after ${n / 60.0} s", n / 60.0 in 1.2..2.0)
        assertTrue("one picture changed it by $most", most < .07)
    }
    /** A place that costs some slow pictures is over before it clears; but it never waits long. */
    @Test fun itWaitsForEvenPictures() {
        val h = Haze(); h.set(); repeat(5) { h.step(.12, false) }; assertTrue(h.full)
        h.set(); repeat(40) { h.step(.12, false) }; assertTrue(h.now < .5)
        // not wanted any more before it was all there: it goes back at once
        val b = Haze(); repeat(8) { b.step(1.0 / 60, true) }; val k = b.now; b.step(1.0 / 60, false); assertTrue(b.now < k)
    }
    /** From one stage of Infinity into the next: there and gone in less than a second. */
    @Test fun theShortOneIsShort() {
        val h = Haze(); h.swift = true; var n = 0; while (!h.full && n < 200) { h.step(1.0 / 60, true); n++ }; assertTrue("$n", n in 15..22); n = 0; while (h.now > 0 && n < 200) { h.step(1.0 / 60, false); n++ }
        assertTrue("$n", n in 28..38); assertFalse("the next start has the long one again", h.swift)
    }
    @Test fun heIsOnHisWayWhileItClears() {
        for (m in listOf(GameMode.CLASSIC, GameMode.SURVIVE, GameMode.FREEROAM, GameMode.FOLLOW)) {
            val s = Simulation(); s.mode = m; beginRun(s); var before = -1.0; var d = 0.0; var last = 0.0
            while (s.phase == Phase.AWAKENING) { val x = s.x; val z = s.z; stepSimulation(s, 0.0, 1.0 / 60); val v = hypot(s.x - x, s.z - z) * 60; if (before >= 0) assertTrue("$m $before to $v", abs(v - before) < .5); before = v; d += v / 60; last = v }
            assertTrue("$m went $d m", d in 1.5..8.0); val top = levelOf(s.difficulty).startSpeed; assertTrue("$m $last", last < top)
            if (m == GameMode.FOLLOW) assertTrue("the orb is still behind him", s.foIntro && s.foIntroT < .1)
            repeat(40) { stepSimulation(s, 0.0, 1.0 / 60) }; val x = s.x; val z = s.z; stepSimulation(s, 0.0, 1.0 / 60); assertTrue(s.awake && hypot(s.x - x, s.z - z) * 60 > top * .98)
        }
        // as long as nothing can be made out he hardly moves, however long that takes
        val w = Simulation(); beginRun(w); w.haze = 1.0; repeat(180) { stepSimulation(w, 0.0, 1.0 / 60) }; assertTrue("${w.distance}", w.distance < 4.0)
        w.haze = .5; repeat(30) { stepSimulation(w, 0.0, 1.0 / 60) }; assertFalse(w.awake); w.haze = 0.0; stepSimulation(w, 0.0, 1.0 / 60); assertTrue(w.awake)
        // on a course he stands on the grid till the go
        val s = Simulation(); s.mode = GameMode.RACE; beginRun(s); val x = s.x; repeat(30) { stepSimulation(s, 0.0, 1.0 / 60) }; assertEquals(x, s.x, .01)
    }
}
