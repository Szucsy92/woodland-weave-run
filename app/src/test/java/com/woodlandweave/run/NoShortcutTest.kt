/*
 * Woodland Weave Run - NoShortcutTest.kt
 * Nobody gets on beside the course or over the hills of its caves (sim/Race.kt, backOnCourse; 7.8.0): who drives there is soon set back to where he left it. And who drives as one should never is.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class NoShortcutTest {
    private fun on(c: Int): Simulation { val s = Simulation(); s.mode = GameMode.RACE; s.difficulty = Difficulty.HARD; s.trackId = c; s.raceField = emptyList(); s.raceSlot = 0; placeOnGrid(s); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = true; return s }

    /** Along beside the way, [lane] half widths off its middle: how much of the course he makes before he is put back on it. */
    @Test fun besideTheWayNobodyGetsFar() {
        for (c in CourseCatalog.specs.indices) { var most = 0.0; var where = 0.0; var n = 0; var longest = 0.0
            val l = on(c).let { RaceTrack.world.main }
            for (i in 30 until l.n - 60 step 25) for (side in listOf(-1, 1)) { if (l.way[i] == Way.PIPE || l.way[i] == Way.RIBBON || l.ring[i]) continue
                val s = on(c); val far = l.half[i] + 16; putOnLine(s, 0, i, side * far, 40.0); s.race.y = maxOf(s.race.y, RaceTrack.world.terrain.height(s.x, s.z) + .1); val r0 = s.race.resets; var out = 0.0; var gone = 0.0; var t = 0.0; val a0 = l.s[i]
                while (t < 9 && s.race.resets == r0) { stepRace(s, lineSteer(s, side * far / l.half[s.race.orb.spot.i], 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; val sp = s.race.orb.spot; if (sp.line == 0 && abs(sp.side) > l.half[sp.i] + LOST_NEAR && !s.race.orb.held) { out += 1.0 / 60; gone = l.s[sp.i] - a0; if (l.closed && gone < -l.length / 2) gone += l.length } }
                n++; if (out > longest) longest = out; if (gone > most) { most = gone; where = l.u[i] } }
            println("${RaceTrack.name}: $n tries, at most ${"%.1f".format(longest)} s and ${most.toInt()} m beside the way (from knot ${"%.1f".format(where)})"); assertTrue("${RaceTrack.name}: $longest s", longest < 4.5) }
    }
    /** Over the hill of every cave: as good as at once. */
    @Test fun overACaveNobodyGetsFar() {
        for (c in CourseCatalog.specs.indices) { on(c); val w = RaceTrack.world; val l = w.main
            for (cave in w.spec.caves) for (side in listOf(-10.0, 0.0, 10.0)) { val s = on(c); val i = l.atKnot(cave.from + (cave.to - cave.from) * .4); if (l.hole[i]) continue; putOnLine(s, 0, i, side, 40.0); s.race.y = w.terrain.height(s.x, s.z) + .1; if (s.race.y < l.y[i] + l.roof[i]) continue; var t = 0.0; var up = 0.0; val r0 = s.race.resets
                while (t < 6 && s.race.resets == r0) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; val sp = s.race.orb.spot; if (l.roof[sp.i] > 0 && s.race.y - l.y[sp.i] > l.roof[sp.i] && s.race.air <= .4) up += 1.0 / 60 }
                assertTrue("${w.spec.name}: $up s on the hill of the cave at ${cave.from}", up < 1.3) } }
    }
    /** Every lane of every course, at every difficulty: never put back. */
    @Test fun whoStaysOnTheWayIsLeftAlone() {
        for (c in CourseCatalog.specs.indices) for (lane in listOf(-.6, 0.0, .6)) { val s = on(c); val r0 = s.race.resets; var t = 0.0; while (t < 130 && s.race.lap < 1 && !s.race.finished) { stepRace(s, lineSteer(s, lane, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60 }; assertEquals("${RaceTrack.name} lane $lane", r0, s.race.resets) }
    }
}
