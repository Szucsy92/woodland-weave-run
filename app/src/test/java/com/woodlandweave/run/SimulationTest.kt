package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** Pins the deterministic world math (hash, terrain, forest layout, secrets, gates, holes) and the run rules. */
class SimulationTest {
    private val eps = 1e-9

    @Test fun hashIsDeterministic() {
        assertEquals(0.0, hash(0, 0, 0), eps)
        assertEquals(0.3958342600138472, hash(1, 2, 3), eps)
        assertEquals(0.7275680230761804, hash(-5, 17, 9), eps)
        assertEquals(0.8135099971698387, hash(123, -456, 300), eps)
        assertEquals(0.485344967452191, hash(40, -40, 700), eps)
    }

    @Test fun groundHeightIsStable() {
        assertEquals(0.0, groundHeight(0.0, 0.0), eps)
        assertEquals(0.10655377335063092, groundHeight(10.5, -3.2), 1e-12)
        assertEquals(0.16369486513153678, groundHeight(-47.3, 88.1), 1e-12)
    }

    @Test fun forestLayoutIsStable() {
        val t = treesAround(0, 0, 0.57)
        assertEquals(426, t.size)
        assertEquals("-13:-13", t.first().id)
        assertEquals(-76.54528863787309, t.first().x, 1e-9)
        assertEquals(0.9151145050220924, t.first().scale, 1e-12)
        assertEquals("13:12", t.last().id)
    }

    @Test fun fullRunStaysSane() {
        val s = Simulation()
        beginRun(s)
        s.trees = treesAround(0, 0, 0.57)
        for (i in 0 until 600) stepSimulation(s, if (i % 200 < 100) 0.5 else -0.3, 1.0 / 60)
        // A trunk hit slides the runner and keeps the heading, so the run is checked for sane behaviour rather than exact
        // numbers: still running, finite, and roughly the distance a 10 s run covers.
        assertEquals(Phase.RUNNING, s.phase)
        assertTrue(s.hits >= 0)
        assertTrue(s.x.isFinite() && s.z.isFinite() && s.heading.isFinite())
        assertTrue(s.distance in 60.0..95.0)
        assertTrue(s.stride > 0.0)
        assertTrue(s.z < -50.0)   // it kept running forward (-z)
    }

    @Test fun specialWorldsAreStable() {
        val h = holesAround(300.0, 300.0, 0)[0]
        assertEquals("h0:2", h.id)
        assertEquals(175.44222553503752, h.x, 1e-9)
        assertEquals(535.10270401605, h.z, 1e-9)

        val sec = secretsAround(100.0, 100.0)[0]   // the relic lattice is much sparser now
        assertEquals("s0:-1", sec.id)
        assertEquals(SecretType.SPIRAL, sec.type)
        assertEquals(64.19980142712589, sec.x, 1e-9)
        assertEquals(-41.764927985324746, sec.z, 1e-9)

        // The gate lattice is much sparser now: look for any gate in a wide area instead of one fixed cell.
        val g = (-6..6).flatMap { i -> (-6..6).flatMap { j -> gatesAround(i * GATE_CELL + 1.0, j * GATE_CELL + 1.0) } }.first()
        assertTrue(g.angle >= 0.0 && g.angle < PI)

        assertEquals(1.3403078351030844, universeHue(1), 1e-12)
        assertNull(placePowerUp(10.0, -20.0, 1, 150, 0.3))
    }

    @Test fun fifthTreeHitEndsTheRun() {
        val s = Simulation()
        beginRun(s)
        s.phase = Phase.RUNNING
        val tree = Tree(0.0, -2.0, 1.0, "t")
        s.trees = listOf(tree)
        fun hit() { s.x = 0.0; s.z = -2.0; s.cooldown = 0.0; s.lastTree = ""; collide(s, tree) }
        repeat(4) { hit() }
        assertEquals(Phase.RUNNING, s.phase)   // four hits are survived
        hit()
        assertEquals(Phase.FALLING, s.phase)   // the fifth ends the run
    }

    @Test fun powerUpsNeverSpawnAtRateZero() {
        val s = Simulation()
        beginRun(s)
        s.phase = Phase.RUNNING
        s.distance = 500.0
        val before = Tuning.powerUps
        try {
            Tuning.powerUps = 0.0
            assertTrue(!canSpawnPowerUp(s, 0.0, false))
            Tuning.powerUps = 1.0
            assertTrue(canSpawnPowerUp(s, 0.0, false))
        } finally { Tuning.powerUps = before }
    }

    @Test fun dayGateDiveRunsOnceAndFlipsTheWorld() {
        val s = Simulation()
        beginRun(s)
        s.mode = GameMode.FREEROAM
        s.phase = Phase.RUNNING
        val gate = DayGate(0.0, -3.0, "d")
        s.x = 0.0; s.z = -3.0 + 2.0   // inside the trigger radius
        assertTrue(enterDayGate(s, gate))
        var guard = 0
        while (s.dive >= 0 && guard++ < 200) stepSimulation(s, 0.0, 0.02)
        assertEquals(-1.0, s.dive, 0.0)   // the fall is over
        assertEquals(1, s.daySide)        // the world flipped exactly once
        assertEquals(-3.0 - 2.0, s.z, 1e-6)   // came out at the opposite point of the ring
    }

    @Test fun pauseFreezesTimeAndExitReturnsToMenu() {
        val s = Simulation()
        beginRun(s)
        stepSimulation(s, 0.0, 0.05); repeat(30) { stepSimulation(s, 0.0, 0.05) }
        assertEquals(Phase.RUNNING, s.phase)
        assertTrue(requestPause(s))
        repeat(40) { stepSimulation(s, 0.0, 0.05) }
        assertEquals(PauseState.PAUSED, s.pause)
        val d = s.distance
        stepSimulation(s, 0.0, 0.05)
        assertEquals(d, s.distance, 0.0)
        assertTrue(requestExit(s))
        repeat(30) { stepSimulation(s, 0.0, 0.05) }
        assertEquals(Phase.MENU, s.phase)
    }
}
