/*
 * Woodland Weave Run - VolcanoTest.kt
 * Tests: the lava (world/Lava.kt, world/Volcano.kt). On the Racer's volcano it lies in its crater, its rivers and its chasms and never on the way, and an orb that falls into it is put back; in the
 * wilds nobody gets into it, whichever way he runs, and every river comes from somewhere, goes somewhere and can be crossed.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class VolcanoTest {
    @After fun tidy() = Footing.none()
    private val course = CourseCatalog.specs.indexOfFirst { it.id == "volcano" }

    @Test fun theLavaLiesBesideTheWayAndUnderItsLeaps() {
        val w = CourseWorlds.get(course); val f = w.lava!!; val m = w.main; var under = 0; var warm = 0
        for (i in 0 until m.n) {
            val y = f.at(m.x[i], m.z[i]); if (f.warm(m.x[i], m.z[i]) > .3) warm++
            if (y < LavaField.NONE + 1) continue
            assertTrue("lava ${y - m.y[i]} m over the way at ${m.u[i]}", y < m.y[i] - 2); assertTrue("it lies under a piece of way that is no leap and no bridge (${m.u[i]})", m.way[i] == Way.AIR || m.way[i] == Way.DECK); under++
        }
        assertTrue("$under samples over lava", under > 40); assertTrue("$warm samples by the lava", warm > 100); assertTrue(f.pools.size >= 5 && f.springs.size >= 3)
    }

    @Test fun whoFallsIntoItIsPutBack() {
        val s = Simulation(); s.trackId = course; s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true
        repeat(120) { stepRace(s, 0.0, 1.0 / 60) }
        val p = RaceTrack.world.lava!!.pools[0]; val had = s.race.resets; val o = s.race.orb
        o.y = p[1] + 3; o.v.set(0.0, 0.0, 0.0); s.x = p[0]; s.z = p[2]
        var t = 0.0; while (s.race.resets == had && t < 5) { stepRace(s, 0.0, 1.0 / 60); t += 1.0 / 60 }
        assertTrue("he lies in the lava for $t s", s.race.resets > had && t < 3)
    }

    @Test fun theRiversRunDownIntoTheirPools() {
        val b = Volcano.built; assertEquals("the lake and a pool for each river", 4, b.field.pools.size)
        val lake = b.field.pools[0]; assertTrue("the lake reaches ${lake[3]} m", lake[3] in 50.0..85.0)
        for (p in b.field.pools.drop(1)) { assertTrue(p[1] < lake[1] - 40); assertTrue("a pool of ${p[3]} m", p[3] > 8) }
        // from every bit of lava one gets to a pool, over lava or under a crust of 30 m at most: none of it is lost in the land
        val t = b.terrain; val on = BooleanArray(t.nx * t.nz) { b.field.level[it] > LavaField.NONE + 1 }; val seen = BooleanArray(on.size); val q = ArrayDeque<Int>()
        fun reach(k: Int) { if (!seen[k]) { seen[k] = true; q.add(k) } }
        for (p in b.field.pools) for (k in on.indices) if (on[k] && hypot(t.x0 + k % t.nx * Terrain.STEP - p[0], t.z0 + k / t.nx * Terrain.STEP - p[2]) < 10) reach(k)
        val far = 15; while (q.isNotEmpty()) { val k = q.removeFirst(); val i = k % t.nx; val j = k / t.nx; for (e in -far..far) for (a in -far..far) { if (e * e + a * a > far * far) continue; val x = i + a; val z = j + e; if (x in 0 until t.nx && z in 0 until t.nz && on[z * t.nx + x]) reach(z * t.nx + x) } }
        assertEquals("lava that goes nowhere", 0, on.indices.count { on[it] && !seen[it] })
    }

    private fun ground(s: Simulation, x: Double, z: Double) { Footing.forest(x, z); s.x = x; s.z = z }

    /** He runs at it from everywhere, straight ahead: he never gets in, and he always gets by. */
    @Test fun nobodyRunsIntoTheLava() {
        val pace = 13.0; val dt = 1.0 / 60; var worst = 99.0; var held = 0; var crossed = 0
        for (k in 0 until 24) {
            Footing.none(); val a = k * PI / 12; val s = Simulation(); s.mode = GameMode.CLASSIC; s.heading = atan2(-cos(a + .12), -sin(a + .12)); ground(s, Volcano.X - cos(a) * 440, Volcano.Z - sin(a) * 440)
            for (i in 0 until 60 * 70) {
                // (blind, but he turns a little when he is held)
                val x = s.x; val z = s.z; s.x -= sin(s.heading) * pace * dt; s.z -= cos(s.heading) * pace * dt
                Footing.forest(s.x, s.z); Footing.track(s, dt); worst = min(worst, Volcano.gap(s.x, s.z))
                if (hypot(s.x - x, s.z - z) < pace * dt * .7) { held++; s.heading += .8 * dt }
            }
            if (hypot(s.x - Volcano.X, s.z - Volcano.Z) > 380) crossed++
        }
        println("nearest to the lava $worst m, held for ${held / 60} s, $crossed of 24 got across"); assertTrue("he came to $worst m from the lava", worst > 1.2); assertTrue("only $crossed of 24 got away from it", crossed >= 18)
    }

    /** Follow: the orb leads up to the rim, some way round on it, and away again; it never goes over the lava. */
    @Test fun theOrbLeadsRoundTheRim() {
        val ground = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }; var onRim = 0; var worst = 99.0
        for (run in 0 until 6) {
            Footing.none(); val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.FOLLOW, Phase.MENU); beginRun(s); s.foPhase = run * .83 + .1; s.foPlan = run % FOLLOW_PLANS
            val a = run * PI / 3; s.x = Volcano.X - cos(a) * 300; s.z = Volcano.Z - sin(a) * 300; s.heading = atan2(-cos(a), -sin(a)); s.fox = s.x - sin(s.heading) * 14; s.foz = s.z - cos(s.heading) * 14; s.foh = s.heading; s.foIntro = false
            Footing.forest(s.x, s.z); var rim = 0; val dt = 1.0 / 60
            var kx = Int.MIN_VALUE; var kz = 0; var lv = -1; var steer = 0.0
            for (i in 0 until 60 * 75) {
                Footing.forest(s.x, s.z); (ground.get(Footing) as java.util.concurrent.Future<*>?)?.get(); val cx = floor(s.x / CELL).toInt(); val cz = floor(s.z / CELL).toInt()
                if (cx != kx || cz != kz || lv != Footing.level) { kx = cx; kz = cz; lv = Footing.level; s.trees = Footing.stand(treesAround(cx, cz, levelOf(s.difficulty).treeGap)).round }
                s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0
                var off = atan2(-(s.fox - s.x), -(s.foz - s.z)) - s.heading; off = atan2(sin(off), cos(off))
                steer += ((if (s.foIntro) 0.0 else (-off * 2).coerceIn(-1.0, 1.0)) - steer) * (1 - exp(-dt / .12))
                stepSimulation(s, steer, dt); Footing.track(s, dt)
                assertTrue("run $run: the orb was lost at ${s.x}, ${s.z} after ${i / 60} s", s.phase != Phase.FALLING)
                val g = Volcano.gap(s.fox, s.foz); worst = min(worst, g); val d = hypot(s.x - Volcano.X, s.z - Volcano.Z); if (d in 72.0..112.0) rim++
            }
            println("run $run: ${rim / 60} s on the rim, sights ${s.tour.reached}, ${s.phase}, ${hypot(s.x - Volcano.X, s.z - Volcano.Z).toInt()} m off"); if (rim > 60 * 6) onRim++
        }
        assertTrue("the orb came to $worst m from the lava", worst > 0.6); assertTrue("only $onRim of 6 runs went round on the rim", onRim >= 3)
    }

    /** The streams in the volcano's caves run behind the line he is kept inside of. */
    @Test fun theCavesStreamsAreOutOfReach() {
        val hot = Wilds.caves.filter { Wilds.kind(it.x, it.z) == Wilds.VOLCANIC }; assertTrue("${hot.size} caves in the volcano", hot.size >= 3)
        for (c in hot) {
            val g = c.built.ground; val f = g.lava!!; val t = g.terrain; val l = c.built.line; var n = 0
            for (k in f.level.indices) if (f.level[k] > LavaField.NONE + 1) { n++; val x = t.x0 + k % t.nx * Terrain.STEP; val z = t.z0 + k / t.nx * Terrain.STEP; val i = c.place(x, z, WildCave.COVER); assertTrue(i >= 0); assertTrue("lava ${abs(c.side) - l.half[i]} m from the edge", abs(c.side) > l.half[i] + WildCave.WALL - .4) }
            assertTrue("a stream of $n nodes", n > 20)
        }
    }
}
