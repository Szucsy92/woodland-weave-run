/*
 * Woodland Weave Run - RaceTest.kt
 * The Race mode (sim/Race.kt): nothing moves before the go, a race is finished on every level, laps and runs are counted, a trunk costs next to nothing and never
 * holds the orb, in the air it is steered too, a pad boosts, and the clock formats. (The courses themselves: CourseWorldTest.)
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.CourseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class RaceTest {
    private fun race(d: Difficulty, track: Int = 0): Simulation {
        val s = Simulation(); s.trackId = track; s.reset(d, GameMode.RACE, Phase.MENU); beginRun(s)
        return s
    }
    private fun going(d: Difficulty = Difficulty.NORMAL, v: Double = 30.0): Simulation {
        val s = race(d); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = false
        s.race.vx = -sin(s.heading) * v; s.race.vz = -cos(s.heading) * v
        return s
    }
    private fun bot(s: Simulation) = lineSteer(s, 0.0, 16.0, 2.4)

    @After fun back() { RaceTrack.select(0) }

    @Test fun aRaceIsFinishedOnEveryLevel() {
        for (d in Difficulty.values()) {
            val s = race(d); s.throttle = true; var top = 0.0; var frames = 0
            while (s.phase != Phase.FALLEN && frames < 60 * 400) { stepSimulation(s, bot(s), 1.0 / 60); top = max(top, s.race.speed); frames++ }
            val r = s.race
            println("$d: ${raceClock(r.finishTime)} best lap ${raceClock(r.bestLap)} crashes ${r.crashes} top ${"%.1f".format(top)} m/s")
            assertTrue("$d: not finished", r.finished); assertEquals(RaceTrack.laps, r.lap); assertEquals(Phase.FALLEN, s.phase)
            assertTrue("$d: top $top", top > raceTop(d) * 0.95); assertTrue("$d: ${r.crashes} crashes", r.crashes <= 1)
        }
    }

    @Test fun aRunFromTopToBottomIsOneLap() {
        val k = CourseCatalog.specs.indexOfFirst { it.id == "mountains" }; val s = race(Difficulty.NORMAL, k); s.throttle = true; var frames = 0
        assertEquals(1, RaceTrack.laps)
        while (s.phase != Phase.FALLEN && frames < 60 * 400) { stepSimulation(s, bot(s), 1.0 / 60); frames++ }
        assertTrue(s.race.finished); assertEquals(1, s.race.lap); assertTrue(s.race.progress() >= RaceTrack.total - 1.0)
    }

    @Test fun nothingMovesBeforeTheGo() {
        val s = race(Difficulty.NORMAL); s.throttle = true
        val x0 = s.x; val z0 = s.z; var t = 0.0
        while (t < 1.15 + RACE_COUNTDOWN - 0.1) { stepSimulation(s, 0.0, 1.0 / 60); t += 1.0 / 60 }
        assertEquals(x0, s.x, 1e-6); assertEquals(z0, s.z, 1e-6); assertEquals(0.0, s.race.time, 1e-9)
        repeat(60) { stepSimulation(s, 0.0, 1.0 / 60) }
        assertTrue("speed ${s.race.speed}", s.race.speed > 3.0)
    }

    /** A trunk [ahead] m on, [share] of its reach to the side: what is left of the speed, how near it ever came, how far back it was thrown. */
    private fun trunk(share: Double): DoubleArray {
        val s = going(); val fx = -sin(s.heading); val fz = -cos(s.heading); val rx = cos(s.heading); val rz = -sin(s.heading)
        val t = Tree(s.x + fx * 20, s.z + fz * 20, 1.0, "t"); val (ax, az) = t.collisionRadii; val need = (ax + az) / 2 + POD_RADIUS
        s.trees = listOf(t); s.x -= rx * need * share; s.z -= rz * need * share; s.race.orb.placed = false
        val x0 = s.x; val z0 = s.z; var near = 99.0; var back = 0.0; var low = 99.0
        repeat(120) { stepSimulation(s, 0.0, 1.0 / 60); near = min(near, hypot(s.x - t.x, s.z - t.z) - need); back = max(back, -((s.x - x0) * fx + (s.z - z0) * fz)); low = min(low, s.race.speed) }
        return doubleArrayOf(s.race.speed, near, back, low, s.race.crashes.toDouble(), if (s.foCaughtT >= 0) 1.0 else 0.0)
    }

    @Test fun aTrunkNeverHoldsTheOrbOrThrowsItBack() {
        for (share in doubleArrayOf(0.02, 0.5, 0.9, 0.97)) {
            val r = trunk(share)
            assertTrue("$share: in the trunk by ${r[1]} m", r[1] > -0.12)
            assertTrue("$share: thrown back ${r[2]} m", r[2] < 0.5)
            assertTrue("$share: it slowed to ${r[3]} m/s", r[3] > 18.0)
        }
        assertEquals("a graze is no crash", 0.0, trunk(0.97)[4], 0.0)
        assertTrue("a graze takes no speed", trunk(0.97)[3] > 28.0)
        assertEquals("past it with room to spare: nothing", 0.0, trunk(1.4)[5], 0.0)
    }

    @Test fun inTheAirItIsSteeredToo() {
        val s = going(); s.race.y += 80.0; s.race.vy = 0.0; s.race.orb.air = 0.5; s.race.orb.placed = false
        val h0 = s.heading; val v0 = hypot(s.race.vx, s.race.vz)
        repeat(30) { stepSimulation(s, 1.0, 1.0 / 60) }
        assertTrue("still in the air", s.race.air > 0.0)
        val hv = kotlin.math.atan2(-s.race.vx, -s.race.vz)
        assertTrue("the nose turned ${abs(s.heading - h0)}", abs(s.heading - h0) > 0.5)
        assertTrue("the way turned only ${abs(hv - h0)}", abs(hv - h0) > 0.3)
        assertEquals("speed is kept", v0, hypot(s.race.vx, s.race.vz), 3.0)
    }

    /** The boost (5.9.0): it fills as he races, waits when it is full, goes off only when he fires it, drains while it lasts, and pushes. */
    @Test fun theBoostFillsWaitsAndIsFired() {
        val s = race(Difficulty.NORMAL); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = true; val r = s.race
        fun go(n: Int) = repeat(n) { stepSimulation(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60) }
        assertEquals(RACE_ENERGY_START, r.energy, 1e-9); assertFalse("it is not full yet", r.fire())
        var last = r.energy; var t = 0.0; while (r.energy < 1.0 && t < 40) { go(1); t += 1.0 / 60; assertTrue(r.energy >= last); last = r.energy }
        assertTrue("full after $t s", t in 5.0..16.0)
        go(180); assertEquals("it waits", 1.0, r.energy, 0.0); assertTrue(r.turbo <= 0.0)
        val v0 = r.speed; assertTrue(r.fire()); assertFalse("not twice", r.fire())
        go(12); assertTrue("first it gathers its light", r.turbo <= 0.0 && r.flare > .2); go(12); assertTrue("then it goes off", r.turbo > 0 && r.shotT >= 0); go(56)
        assertTrue("it drains: ${r.energy}", r.energy in 0.4..0.7); assertTrue("it pushes: $v0 -> ${r.speed}", r.speed > v0 + 3)
        go(100); assertTrue(r.turbo <= 0.0); assertTrue("empty, and filling again: ${r.energy}", r.energy < 0.1)
    }

    /** Against the course it is told, soon but not at a bounce; the right way it never is, on any course, loops and forks and all. */
    @Test fun theWrongWayIsTold() {
        val s = race(Difficulty.NORMAL); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = true
        repeat(240) { stepSimulation(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); assertFalse(s.race.wrongWay) }
        val o = s.race.orb; o.v.scale(-1.0); o.nose.scale(-1.0); s.heading += Math.PI
        var t = 0.0; while (!s.race.wrongWay && t < 3) { stepSimulation(s, 0.0, 1.0 / 60); t += 1.0 / 60 }
        assertTrue("told after $t s", t in 0.5..1.5)
        o.v.scale(-1.0); o.nose.scale(-1.0); s.heading += Math.PI; repeat(60) { stepSimulation(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60) }; assertFalse("he has turned round", s.race.wrongWay)
        for (c in 0 until CourseCatalog.count) { val q = Simulation(); q.trackId = c; q.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); q.race.countdown = 0.0; q.throttle = true; var n = 0
            while (!q.race.finished && n++ < 60 * 200) { stepSimulation(q, lineSteer(q, 0.0, 16.0, 2.4), 1.0 / 60); assertFalse("course $c at ${q.race.arc}", q.race.wrongWay) } }
    }

    @Test fun theOthersBoostToo() {
        val s = Simulation(); s.raceField = aiField(3, Difficulty.NORMAL); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = true; val fired = HashMap<Int, Int>(); val was = HashSet<Int>()
        repeat(60 * 80) { stepSimulation(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); for (v in s.rivals) if (v.race.turbo > 0) { if (was.add(v.spec.slot)) fired.merge(v.spec.slot, 1, Int::plus) } else was -= v.spec.slot }
        for (v in s.rivals) assertTrue("${v.spec.name} boosted ${fired[v.spec.slot]} times in 80 s", (fired[v.spec.slot] ?: 0) in 2..8)
    }

    @Test fun theClock() {
        assertEquals("1:05.25", raceClock(65.25)); assertEquals("0:09.07", raceClock(9.07)); assertEquals("-", raceClock(-1.0))
    }
}
