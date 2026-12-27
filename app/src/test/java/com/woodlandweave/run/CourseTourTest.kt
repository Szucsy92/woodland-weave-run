/*
 * Woodland Weave Run - CourseTourTest.kt
 * The look at the course before a race (sim/CourseTour.kt): on every course five looks (three in the short one) that go through nothing and do not jerk, and a way down to the grid that ends exactly in the race's own view.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class CourseTourTest {
    @Test fun everyCourseIsShown() {
        for (c in 0 until CourseCatalog.count) {
            val s = Simulation(); s.trackId = c; s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); val w = RaceTrack.world; val t = CourseTour(w); val name = w.spec.name
            assertEquals(TOUR_LOOKS, t.shots.size); assertEquals(TOUR_LOOKS_SHORT, t.short.size); assertTrue(name, t.shots[0].sight == CourseTour.Sight.START && t.shots.any { it.sight == CourseTour.Sight.LEAP }); println("$name: " + t.shots.joinToString { "${it.label} at ${w.main.s[it.at].toInt()} m${if (it.own) "*" else ""}" })
            val n = 960; val was = V3(); val work = Collision.Work(); val hit = Touch()
            for (k in 0 until n) {
                val shot = k * TOUR_LOOKS / n; t.fly(k / n.toDouble()); val first = k == 0 || (k - 1) * TOUR_LOOKS / n != shot
                assertTrue("$name $k: in the ground", t.eye.y > w.terrain.height(t.eye.x, t.eye.z) + .4 || w.main.way[t.index] == Way.PIPE)
                if (!first) { val d = V3(t.eye.x - was.x, t.eye.y - was.y, t.eye.z - was.z).len(); assertTrue("$name $k: a jump of $d m", d < 1.3)
                    assertTrue("$name $k ${t.shots[shot].sight}: through something", w.collision.sweep(was.x, was.y, was.z, t.eye.x, t.eye.y, t.eye.z, .3, hit, work) > .99) }
                was.set(t.eye)
            }
            val rig = CameraRig(); repeat(30) { rig.update(s, w, CameraView.CHASE, 1.0 / 60, 0.0, 0.0, 40.0, it / 60.0, emptyList()) }
            var worst = 0.0; for (k in 0..180) { t.settle(k / 180.0, s, rig.eye, rig.target, rig.up, rig.fov); if (k > 0) worst = max(worst, V3(t.eye.x - was.x, t.eye.y - was.y, t.eye.z - was.z).len()); was.set(t.eye) }
            assertTrue("$name: a jump of $worst m on the way down", worst < 1.2)
            assertEquals(rig.eye.x, t.eye.x, 1e-6); assertEquals(rig.eye.y, t.eye.y, 1e-6); assertEquals(rig.target.z, t.target.z, 1e-6); assertEquals(rig.fov, t.fov, 1e-6)
        }
    }
}
