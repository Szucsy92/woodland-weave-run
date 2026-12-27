/*
 * Woodland Weave Run - CourseTourTest.kt
 * The look at the course before a race (sim/CourseTour.kt): on every course three looks (two in the short one) that go through nothing and do not jerk, none of them by the start or the finish; and a way round to the grid that ends exactly in the race's own view.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

class CourseTourTest {
    @Test fun everyCourseIsShown() {
        for (c in 0..CourseCatalog.NOMAD) {
            val s = Simulation(); s.trackId = c; s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); val w = RaceTrack.world; val t = CourseTour(w); val name = w.spec.name
            assertEquals(TOUR_LOOKS, t.shots.size); assertEquals(TOUR_LOOKS_SHORT, t.short.size); for (q in t.shots) { val a = w.main.s[q.at]; assertTrue("$name: ${q.label} by the start", a > CourseTour.FROM_START && (if (w.main.closed) w.main.length else w.goal) - a > CourseTour.FROM_START) }; println("$name: " + t.shots.joinToString { "${it.label} at ${w.main.s[it.at].toInt()} m${if (it.own) "*" else ""}" })
            val n = 960; val was = V3(); val work = Collision.Work(); val hit = Touch()
            for (k in 0 until n) {
                val shot = k * TOUR_LOOKS / n; t.fly(k / n.toDouble()); val first = k == 0 || (k - 1) * TOUR_LOOKS / n != shot
                assertTrue("$name $k: in the ground", t.eye.y > w.terrain.height(t.eye.x, t.eye.z) + .4 || w.main.way[t.index] == Way.PIPE)
                if (!first) { val d = V3(t.eye.x - was.x, t.eye.y - was.y, t.eye.z - was.z).len(); assertTrue("$name $k: a jump of $d m", d < 1.3)
                    assertTrue("$name $k ${t.shots[shot].sight}: through something", w.collision.sweep(was.x, was.y, was.z, t.eye.x, t.eye.y, t.eye.z, .3, hit, work) > .99) }
                was.set(t.eye)
            }
            // the picture never swings to and fro: within a look it turns one way (8.1.0)
            for (q in t.shots.indices) if (t.shots[q].sight == CourseTour.Sight.LEAP) { var way = 0; var was2 = Double.NaN; for (i in 0..200) { t.fly(q, i / 200.5); val a = kotlin.math.atan2(t.target.x - t.eye.x, t.target.z - t.eye.z); if (!was2.isNaN()) { var d = a - was2; if (d > Math.PI) d -= 2 * Math.PI; if (d < -Math.PI) d += 2 * Math.PI
                val g = if (d > 2e-4) 1 else if (d < -2e-4) -1 else 0; assertTrue("$name: it swings back at $i", g == 0 || way == 0 || g == way); if (g != 0) way = g; assertTrue("$name: it turns too fast", kotlin.math.abs(d) < .008) }; was2 = a } }
            val rig = CameraRig(); repeat(30) { rig.update(s, w, CameraView.CHASE, 1.0 / 60, 0.0, 0.0, 40.0, it / 60.0, emptyList()) }
            var worst = 0.0; for (k in 0..180) { t.settle(k / 180.0, s, rig.eye, rig.target, rig.up, rig.fov); if (k > 0) worst = max(worst, V3(t.eye.x - was.x, t.eye.y - was.y, t.eye.z - was.z).len()); was.set(t.eye) }
            assertTrue("$name: a jump of $worst m on the way down", worst < 1.2)
            assertEquals(rig.eye.x, t.eye.x, 1e-6); assertEquals(rig.eye.y, t.eye.y, 1e-6); assertEquals(rig.target.z, t.target.z, 1e-6); assertEquals(rig.fov, t.fov, 1e-6)
        }
    }
}
