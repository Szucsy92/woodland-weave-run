package com.woodlandweave.run

import com.woodlandweave.run.sim.Simulation
import com.woodlandweave.run.sim.updateOrbDraw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OrbDrawTest {
    private fun fresh(): Simulation = Simulation().also { it.x = 0.0; it.z = 0.0; it.fox = 0.0; it.foz = -10.0 }

    @Test fun aPushOfOneMetreIsAShortRoundMoveNotAPop() {
        val s = fresh()
        updateOrbDraw(s, 1.0 / 60.0)
        assertEquals(0.0, s.foDrawX, 1e-9)
        s.fox = 1.0                                   // the orb is pushed 1 m sideways out of a trunk's berth in one frame
        var prev = s.foDrawX; var worst = 0.0
        repeat(60) { updateOrbDraw(s, 1.0 / 60.0); worst = maxOf(worst, abs(s.foDrawX - prev)); prev = s.foDrawX }
        assertTrue("no frame moves it more than ~10 cm (was $worst)", worst < 0.12)
        assertEquals("and a second later it is there", 1.0, s.foDrawX, 0.01)
    }

    @Test fun anOrbThatKeepsPaceWithTheRunnerIsDrawnWhereItIs() {
        val s = fresh()
        updateOrbDraw(s, 1.0 / 60.0)
        repeat(600) { s.z -= 9.0 / 60.0; s.foz -= 9.0 / 60.0; updateOrbDraw(s, 1.0 / 60.0) }   // both run on at 9 m/s
        assertEquals(s.foz, s.foDrawZ, 0.01)
        assertEquals(s.fox, s.foDrawX, 0.01)
    }

    @Test fun aTeleportIsNotSmoothed() {
        val s = fresh()
        updateOrbDraw(s, 1.0 / 60.0)
        s.fox = 20.0; s.foz = -30.0
        updateOrbDraw(s, 1.0 / 60.0)
        assertEquals(20.0, s.foDrawX, 1e-9)
        assertEquals(-30.0, s.foDrawZ, 1e-9)
    }
}
