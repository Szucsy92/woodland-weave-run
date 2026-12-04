package com.woodlandweave.run

import com.woodlandweave.run.audio.OrbDrone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The Follow orb's drone: a table that loops without a seam, and a loudness that follows the distance. Written without compiling or running anything. */
class OrbDroneTest {
    @Test fun tableLoopsWithoutASeamAndStaysUnderFullScale() {
        val rate = 44100
        val t = OrbDrone.table(rate)
        assertEquals(rate * OrbDrone.SECONDS, t.size)
        val peak = t.maxOf { abs(it.toInt()) }
        assertTrue("clips: $peak", peak < 32767 * 0.95)
        assertTrue("silent: $peak", peak > 32767 * 0.3)
        // seamless: the step from the last sample to the first is as small as any step inside the table
        val maxStep = (1 until t.size).maxOf { abs(t[it] - t[it - 1]) }
        assertTrue("a click at the loop point", abs(t[0] - t[t.size - 1]) <= maxStep)
        // the 2 Hz beat of 34 and 36 Hz: the loudness is not constant over a second
        val win = rate / 20
        val rms = (0 until 20).map { k -> kotlin.math.sqrt((k * win until (k + 1) * win).sumOf { t[it].toDouble() * t[it] } / win) }
        assertTrue("no pulse", rms.max() > rms.min() * 1.2)
    }

    @Test fun louderWhenNearQuieterWhenFarAndSilentWhenLost() {
        assertEquals(1.08f, OrbDrone.level(OrbDrone.NEAR_M), 1e-6f)   // a catch / near catch: a little louder than the rest
        assertEquals(1.08f, OrbDrone.level(0.5), 1e-6f)
        assertEquals(0f, OrbDrone.level(OrbDrone.TAIL_M), 1e-6f)
        assertTrue("the tail ends in a cut", OrbDrone.level(OrbDrone.TAIL_M - 1.0) < 0.001f)   // it eases out: zero slope at the end
        assertTrue("no tail: it is not heard at all from afar", OrbDrone.level(20.0) in 0.001f..0.05f)
        // a catch and the run-off: louder, heard farther, never above the cap
        assertTrue(OrbDrone.level(OrbDrone.NEAR_M, 1.0) in 1.4f * OrbDrone.level(OrbDrone.NEAR_M)..2.2f)
        assertTrue(OrbDrone.level(10.0, 1.0) > 1.5f * OrbDrone.level(10.0))
        assertTrue(OrbDrone.level(30.0, 1.0) > 0f)
        assertEquals(0f, OrbDrone.level(OrbDrone.FAR_M), 1e-6f)
        assertEquals(0f, OrbDrone.level(50.0), 1e-6f)
        var prev = 2f
        for (g in 0..24) { val l = OrbDrone.level(g.toDouble()); assertTrue("not monotone at $g m", l <= prev + 1e-6f); prev = l }
        assertTrue("too loud at its cruise gap", OrbDrone.level(10.0) < 0.2f)
        assertTrue("not loud enough near", OrbDrone.level(5.0) > 0.5f)
        assertTrue(OrbDrone.level(5.0) > OrbDrone.level(8.0) * 2)
    }

    @Test fun chaseDroneSwellsWithTheRedLightAndFallsBack() {
        assertEquals(0f, OrbDrone.chaseLevel(0.0, 1.0), 1e-6f)                       // no red light: silent
        assertEquals(0f, OrbDrone.chaseLevel(1.0, 0.0), 1e-6f)                       // calm light: silent (it is not heard all the time)
        assertEquals(1f, OrbDrone.chaseLevel(1.0, 1.0), 1e-6f)                       // a tree hit: full, with the light
        assertEquals(0.5f, OrbDrone.chaseLevel(1.0, 0.5), 1e-6f)
    }

    @Test fun theCatchSurgeRisesFastAndEndsInPointThreeSeconds() {
        assertEquals(0.0, OrbDrone.burst(-0.1), 1e-9)
        assertEquals(0.0, OrbDrone.burst(0.0), 1e-9)
        assertEquals(1.0, OrbDrone.burst(0.04), 1e-9)
        assertTrue(OrbDrone.burst(0.1) in 0.5..1.0)
        assertEquals(0.0, OrbDrone.burst(OrbDrone.BURST_S), 1e-9)
        assertEquals(0.0, OrbDrone.burst(1.0), 1e-9)
        val base = OrbDrone.level(3.0, 1.0)
        assertTrue("the surge is not louder", OrbDrone.level(3.0, 1.0, 1.0) > base * 1.3f)
        assertTrue("the surge is not heard from a few metres off", OrbDrone.level(9.0, 1.0, 1.0) > OrbDrone.level(9.0, 1.0) + 0.2f)
        assertEquals(OrbDrone.level(9.0, 1.0), OrbDrone.level(9.0, 1.0, 0.0), 1e-9f)
    }

    @Test fun panFollowsTheSide() {
        assertEquals(1f, OrbDrone.pan(8.0, 8.0), 1e-6f)
        assertEquals(-1f, OrbDrone.pan(-8.0, 8.0), 1e-6f)
        assertEquals(0f, OrbDrone.pan(0.0, 8.0), 1e-6f)
        assertEquals(0f, OrbDrone.pan(0.0, 0.0), 1e-6f)
    }
}
