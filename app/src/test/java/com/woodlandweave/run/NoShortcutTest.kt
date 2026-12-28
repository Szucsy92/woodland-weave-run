/*
 * Woodland Weave Run - NoShortcutTest.kt
 * He may climb the rocks beside the course and go over the hills of its caves (sim/Race.kt, backOnCourse; 8.0.3), but nothing is won by it; far away he is set back. And who drives as one should never is.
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

    /** The top of what stands at (x, z): the hill over a cave is not the ground's, that is dug out under it. */
    private fun top(x: Double, z: Double): Double { val w = RaceTrack.world; val g = w.terrain.height(x, z); return g + 120 - 120 * w.collision.sweep(x, g + 120, z, x, g, z, .5, Touch(), Collision.Work()) }
    private fun arc(s: Simulation) = RaceTrack.world.route.arc(s.race.orb.spot)
    /** (m) along the course since [from], the nearer way round. */
    private fun gone(s: Simulation, from: Double): Double { val n = RaceTrack.length; var g = arc(s) - from; if (RaceTrack.closed) { if (g < -n / 2) g += n else if (g > n / 2) g -= n }; return g }
    private fun step(s: Simulation, steer: Double) { stepRace(s, steer, 1.0 / 60); s.elapsed += 1.0 / 60 }

    /** Along beside the way, [far] m over its edge, up and down whatever stands there: he is left alone (but where he falls into a ravine or into lava, or is wedged in), and he is slower than on it. */
    @Test fun besideTheWayHeMayRoam() {
        for (c in 0..CourseCatalog.NOMAD) { val l = on(c).let { RaceTrack.world.main }; var n = 0; var back = 0; var sum = 0.0; var on = 0.0
            for (i in 30 until l.n - 60 step 25) for (side in listOf(-1, 1)) for (out in listOf(14.0, 30.0)) { if ((0..125).any { val j = l.wrap(i + it * 2); l.way[j] != Way.GROUND && l.way[j] != Way.CAVE || l.ring[j] }) continue   // (nothing else than ground for the next 250 m or so)
                val s = on(c); val far = l.half[i] + out; putOnLine(s, 0, i, side * far, 40.0); s.race.y = maxOf(s.race.y, top(s.x, s.z) + .1); val r0 = s.race.resets; var t = 0.0; val a0 = l.s[i]
                while (t < 5 && s.race.resets == r0) { step(s, lineSteer(s, side * far / l.half[s.race.orb.spot.i], 16.0, 2.4)); t += 1.0 / 60; assertTrue(s.race.y > RaceTrack.world.terrain.height(s.x, s.z) - 1) }
                n++; if (s.race.resets != r0) back++ else { sum += gone(s, a0); val q = on(c); putOnLine(q, 0, i, 0.0, 40.0); var u = 0.0; while (u < 5) { step(q, lineSteer(q, 0.0, 16.0, 2.4)); u += 1.0 / 60 }; on += gone(q, a0) } }
            println("${RaceTrack.name}: $n tries, $back put back; ${(sum / on * 100).toInt()} % as far as on the way"); assertTrue("${RaceTrack.name}: $back of $n put back", back < n * .3); assertTrue("${RaceTrack.name}: ${sum / on}", sum / on < (if (RaceTrack.world.spec.wild) .95 else .9)) }
    }
    /** Over the hill of every cave, from end to end: he may, but through it is quicker. */
    @Test fun overACaveIsNoShortcut() {
        for (c in 0..CourseCatalog.NOMAD) { on(c); val w = RaceTrack.world; val l = w.main
            for (cave in w.spec.caves) { val i = l.atKnot(cave.from + (cave.to - cave.from) * .15); val e = l.s[l.atKnot(cave.from + (cave.to - cave.from) * .85)]; if (l.hole[i]) continue
                fun drive(side: Double, over: Boolean): Triple<Double, Boolean, Double> { val s = on(c); putOnLine(s, 0, i, side, 40.0); if (over) { s.race.y = top(s.x, s.z) + .1; if (s.race.y < l.y[i] + l.roof[i]) return Triple(-1.0, false, 0.0) }; val r0 = s.race.resets; var t = 0.0; var up = 0.0
                    while (t < 30 && s.race.resets == r0 && l.s[s.race.orb.spot.i] < e) { step(s, lineSteer(s, side / l.half[s.race.orb.spot.i], 16.0, 2.4)); t += 1.0 / 60; val sp = s.race.orb.spot; if (sp.over > l.roof[sp.i]) up += 1.0 / 60 }; return Triple(t, s.race.resets != r0, up) }
                val through = drive(0.0, false).first; for (side in listOf(-10.0, 0.0, 10.0)) { val (t, back, up) = drive(side, true); if (t < 0) continue; println("${w.spec.name} cave ${cave.from}, $side m: through ${"%.1f".format(through)} s, over ${"%.1f".format(t)} s ($up up there)${if (back) ", put back" else ""}"); if (!back && up > t * .6) assertTrue("${w.spec.name} ${cave.from}: over $t, through $through", t > through) } } }
    }
    /** Far away from the course he is set back, near where he left it; the picture comes apart before it, and together again after. */
    @Test fun whoGoesFarAwayIsSetBack() {
        for (c in 0..CourseCatalog.NOMAD) { val l = on(c).let { RaceTrack.world.main }; var n = 0; var most = 0.0; var longest = 0.0
            for (i in 30 until l.n - 60 step 60) for (side in listOf(-1, 1)) { if (l.way[i] != Way.GROUND || l.ring[i]) continue
                val s = on(c); val o = s.race.orb; putOnLine(s, 0, i, side * l.half[i], 40.0); val r = l.right(i, V3()); o.nose.set(r.x * side, 0.0, r.z * side); o.v.set(o.nose).scale(40.0); val r0 = s.race.resets; var t = 0.0; var before = 0.0; var gone = 0.0; var last = 0.0
                while (t < 12 && s.race.resets == r0) { last = s.race.backGlitch; before = maxOf(before, last); gone = maxOf(gone, abs(o.spot.side) - l.half[o.spot.i]); step(s, 0.0); t += 1.0 / 60 }
                if (s.race.resets == r0) continue; n++; most = maxOf(most, gone); longest = maxOf(longest, t); assertTrue("swells: $before", before > .7); assertTrue("at its height at the cut: ${s.race.backGlitch}", s.race.backGlitch > .95); var was = 1.0
                for (k in 0 until 40) { step(s, lineSteer(s, 0.0, 16.0, 2.4)); assertTrue(s.race.backGlitch <= was + 1e-9); was = s.race.backGlitch }; assertEquals(0.0, was, 1e-6); assertTrue(abs(o.spot.side) < l.half[o.spot.i] + 1) }
            println("${RaceTrack.name}: $n set back, at most ${most.toInt()} m out, after ${"%.1f".format(longest)} s"); assertTrue(n > 0); assertTrue("$most m", most < 200) }
    }
    /** The computer's orbs do not climb about: they are back at once. */
    @Test fun aComputerOrbIsBackAtOnce() {
        val s = on(3); s.raceField = aiField(1, Difficulty.NORMAL); placeOnGrid(s); s.race.countdown = 0.0; val rv = s.rivals[0]; rv.race.countdown = 0.0; val w = RaceTrack.world; val l = w.main; val cave = w.spec.caves.first { val i = l.atKnot(it.from + (it.to - it.from) * .4); !l.hole[i] && l.roof[i] > 0 }
        val i = l.atKnot(cave.from + (cave.to - cave.from) * .4); putOnLine(rv, 0, i, 0.0, 30.0); rv.race.y = top(rv.x, rv.z) + .1; val r0 = rv.race.resets; var t = 0.0; while (t < 4 && rv.race.resets == r0) { step(s, lineSteer(s, 0.0, 16.0, 2.4)); t += 1.0 / 60 }; assertTrue("$t s", t < 1.5)
    }
    /** Every lane of every course, at every difficulty: never put back. */
    @Test fun whoStaysOnTheWayIsLeftAlone() {
        for (c in 0..CourseCatalog.NOMAD) for (lane in listOf(-.6, 0.0, .6)) { val s = on(c); val r0 = s.race.resets; var t = 0.0; while (t < 130 && s.race.lap < 1 && !s.race.finished) { stepRace(s, lineSteer(s, lane, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; assertEquals("${RaceTrack.name} at $t", 0.0, s.race.backGlitch, 1e-9); assertEquals("${RaceTrack.name} lane $lane at $t: slowed", 0.0, s.race.rough, 1e-9) }; assertEquals("${RaceTrack.name} lane $lane", r0, s.race.resets) }
    }
}
