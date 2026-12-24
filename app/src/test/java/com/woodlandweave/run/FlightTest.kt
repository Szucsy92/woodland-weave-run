/*
 * Woodland Weave Run - FlightTest.kt
 * Where an orb flies on a course, nothing of the course is in its way (6.4.2): no roof, no stalactite, no crown; and a glass pipe's mouth is clear of the land.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FlightTest {
    /** The run log of 2026-12-24 21:43: off the lip in the Volcano's fire cave he flew against its roof. */
    @Test fun underTheRoofOfTheFireCave() {
        for (lane in listOf(-.55, -.25, 0.0, .25, .55)) for (boost in listOf(false, true)) {
            val s = Simulation(); s.trackId = CourseCatalog.specs.indexOfFirst { it.id == "volcano" }; s.reset(Difficulty.HARD, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; s.rivals.clear(); s.distance = 3000.0; s.trees = emptyList()
            val l = RaceTrack.world.main; val lip = l.kicks.first { l.roof[l.wrap(l.at(it.s) + 25)] > 0 && it.rise > 5 }; putOnLine(s, 0, l.at(lip.s - 150), 0.0, 55.0); if (boost) s.race.energy = 1.0; var high = 0.0; var t = 0.0; var off = -1.0
            while (t < 7) {
                val a = l.s[s.race.orb.spot.i]; if (boost && a > lip.s - 70) s.race.fire()
                stepRace(s, lineSteer(s, lane, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; val o = s.race.orb
                if (a > lip.s && o.air > .1) { if (off < 0) off = t; high = max(high, o.spot.over); assertFalse("lane $lane boost $boost: into the roof with ${o.hit} m/s, ${o.spot.over} m up", o.hit > 1 && o.hitN.y < -.2) } else if (off > 0) break
            }
            assertTrue("it flew: $high", high > 6)
        }
    }

    @Test fun nothingHangsOrStandsInTheWayOfAFlight() {
        for (c in CourseCatalog.specs.indices) {
            val w = CourseWorlds.get(c)
            for (l in w.route.lines) for (i in 0 until l.n) if (l.roof[i] > 0 && l.fly[i] > 2) assertTrue("${w.spec.id} u ${l.u[i]}: ${l.fly[i]} m high under a roof of ${l.roof[i]}", l.roof[i] > l.fly[i] + 4)
            for (s in w.placed.solids) if (!s.touch) for (k in 0 until s.count) { val x = s.pos[k * 3].toDouble(); val y = s.pos[k * 3 + 1].toDouble(); val z = s.pos[k * 3 + 2].toDouble()
                w.route.near(x, z, 6.0) { l, i -> if (hypot(l.x[i] - x, l.z[i] - z) < 6 && y > l.y[i]) assertTrue("${w.spec.id}: a stalactite ${y - l.y[i]} m over the way, flown ${l.fly[i]}", y > l.y[i] + l.fly[i] + 1.5) } }
        }
    }

    @Test fun aLipLiftsAnOrbAndLevelGroundDoesNot() {
        val l = CourseWorlds.get(CourseCatalog.specs.indexOfFirst { it.id == "coaster" }).main
        for (k in l.kicks) { var most = 0.0; for (e in 0..60) most = max(most, l.fly[l.wrap(l.at(k.s) + e)]); assertTrue("off a lip of ${k.rise} m: $most", most > k.rise * .8) }
    }

    @Test fun aPipesMouthIsClear() {
        val w = CourseWorlds.get(CourseCatalog.specs.indexOfFirst { s -> s.stretches.any { it.way == Way.PIPE } }); val l = w.main; val r = l.runs(Way.PIPE).first()
        assertEquals("a lip at each end", 2, w.solids.count { it.stuff == Stuff.RIM }); assertTrue(w.solids.filter { it.stuff == Stuff.RIM }.none { it.touch })
        // the lip leaves the bore as wide as it is, and the land stays out of it
        for (s in w.solids) if (s.stuff == Stuff.RIM) for (k in 0 until s.count) { var d = 1e9; for (e in r) { val i = l.wrap(e); val cx = l.x[i] + l.ux[i] * PIPE_R - s.pos[k * 3]; val cy = l.y[i] + l.uy[i] * PIPE_R - s.pos[k * 3 + 1]; val cz = l.z[i] + l.uz[i] * PIPE_R - s.pos[k * 3 + 2]
            val a = cx * l.tx[i] + cy * l.ty[i] + cz * l.tz[i]; if (abs(a) < 1.6) d = min(d, sqrt(cx * cx + cy * cy + cz * cz - a * a)) }; assertTrue("in the bore: $d", d > PIPE_R - .05) }
        val o = V3(); for (e in r) { val i = l.wrap(e); for (side in -7..7) { l.point(i, side.toDouble(), PIPE_R - sqrt(PIPE_R * PIPE_R - side * side), o); assertTrue("land in the pipe at ${l.u[i]}, $side m aside: ${w.terrain.height(o.x, o.z) - o.y}", w.terrain.height(o.x, o.z) < o.y + if (e < r.first + 2 || e > r.last - 2) .6 else .15) } }
    }
}
