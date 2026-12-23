/*
 * Woodland Weave Run - SightsTest.kt (unit test)
 * Tests: the sights of the wilds (world/Sights.kt) and what the game does with them (sim/Sightseeing.kt): where the portals throw the runner, and that the Follow orb leads a
 * runner who follows it through caves, waters and over summits without ever being lost.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.SightKind
import com.woodlandweave.run.world.Sights
import com.woodlandweave.run.world.Wilds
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

class SightsTest {
    @After fun tidy() = Footing.none()
    private fun wrap(a: Double): Double { var r = a; while (r > PI) r -= 2 * PI; while (r < -PI) r += 2 * PI; return r }

    @Test fun everyKindOfSightIsFound() {
        assertEquals(Wilds.caves.size + Wilds.ponds.size, Sights.all.count { it.cave != null || it.kind == SightKind.WATER })
        for (k in SightKind.entries) assertTrue("only ${Sights.all.count { it.kind == k }} of $k", Sights.all.count { it.kind == k } >= (if (k == SightKind.CRATER) 1 else 6))
        Sights.all.forEachIndexed { i, q -> assertEquals(i, q.number) }
    }

    /** From anywhere: two places, far from here and from each other, facing a sight that is close by, with no gate and no other hole on the way to it. */
    @Test fun aPortalLeadsToTwoSights() {
        val kinds = HashSet<SightKind>(); val went = HashSet<Int>(); val r = java.util.Random(3)
        for (k in 0 until 150) {
            val s = Simulation(); s.x = r.nextDouble() * 9000 - 4500; s.z = r.nextDouble() * 9000 - 4500
            val past = ArrayList<Int>(); val p = portalStops(s, 14.0, 4.0, past); assertEquals("from ${s.x}, ${s.z}", 2, p.size)
            for (q in p) {
                assertTrue(hypot(Wilds.near(q.x - s.x), Wilds.near(q.z - s.z)) > PORTAL_APART - 330)
                assertTrue("${q.sight.name} is not near", Sights.distance(q.sight, q.x, q.z) < q.sight.r + 110)
                val b = atan2(-Wilds.near(q.sight.x - q.x), -Wilds.near(q.sight.z - q.z)); assertTrue("he looks away from ${q.sight.name}", abs(wrap(b - q.heading)) < .05)
                assertTrue(holesAround(q.x, q.z).none { hypot(it.x - q.x, it.z - q.z) < 24 }); kinds += q.sight.kind; went += q.sight.number
            }
            assertTrue(Sights.distance(p[0].sight, p[1].sight.x, p[1].sight.z) > PORTAL_APART - 330)
        }
        assertEquals(SightKind.entries.size, kinds.size); assertTrue("only ${went.size} different places", went.size > 35)
    }

    /** Whole runs in the wilds, a runner who steers after the orb (he goes through the trunks: only the orb is on trial). */
    @Test fun theFollowOrbLeadsHimToSights() {
        var led = 0
        // (the game's clock runs far quicker here than the thread that bakes the ground: it is waited for, or every run would be another one)
        val ground = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }
        for (run in 0 until 8) {
            Footing.none(); val s = Simulation(); s.reset(if (run % 2 == 0) Difficulty.NORMAL else Difficulty.HARD, GameMode.FOLLOW, Phase.MENU); beginRun(s)
            s.foPhase = run * .71 + .2; s.foPlan = run % FOLLOW_PLANS
            var kx = Int.MIN_VALUE; var kz = 0; var lv = -1; var steer = 0.0; var behind = 0; val dt = 1.0 / 60
            for (i in 0 until 60 * 200) {
                Footing.forest(s.x, s.z); (ground.get(Footing) as java.util.concurrent.Future<*>?)?.get(); val cx = floor(s.x / CELL).toInt(); val cz = floor(s.z / CELL).toInt()
                if (cx != kx || cz != kz || lv != Footing.level) { kx = cx; kz = cz; lv = Footing.level; s.trees = Footing.stand(treesAround(cx, cz, levelOf(s.difficulty).treeGap)).round }
                s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0
                val b = wrap(atan2(-(s.fox - s.x), -(s.foz - s.z)) - s.heading)
                steer += ((if (s.foIntro || s.phase != Phase.RUNNING) 0.0 else (-b * 2).coerceIn(-1.0, 1.0)) - steer) * (1 - exp(-dt / .12))
                stepSimulation(s, steer, dt); Footing.track(s, dt)
                assertTrue("run $run: the orb was lost at ${s.x}, ${s.z} after ${i / 60} s", s.phase != Phase.FALLING)
                if (!s.foIntro && s.phase == Phase.RUNNING && cos(b) < -.2) behind++
            }
            assertTrue("run $run: behind him for ${behind / 60} s", behind < 60 * 6)
            led += s.tour.reached
        }
        println("Follow: $led sights in 1600 s")
        assertTrue("it led him to $led sights in 1600 s", led >= 5)   // (5.7.0: was 8; the hill and the rock by a cave's mouth are solid for it now, so it goes by more of them)
    }
}
