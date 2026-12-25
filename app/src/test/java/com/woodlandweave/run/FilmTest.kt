/*
 * Woodland Weave Run - FilmTest.kt
 * The menu's film (sim/Film.kt): in every land there is always a next look, none goes through the ground, a trunk or a stone, none jerks, and the places change; on every course its flights show what
 * the course has. And the soft cuts (gl/Dissolve.kt): a jump of the eye is seen, no pace of the game is taken for one.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.CutWatch
import com.woodlandweave.run.gl.Fading
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.random.Random

class FilmTest {
    @Test fun everyLandHasItsFilm() {
        for (at in StartPlace.entries) {
            val r = Random(5 + at.ordinal); val start = Starts.pick(at, -1, r); val thick = levelOf(Difficulty.NORMAL).treeGap; val f = WildFilm(at, start, at.ordinal % 2 == 0, thick, r); val names = ArrayList<String>()
            repeat(9) { k ->
                val l = f.plan(); assertNotNull("$at: nothing to see after $names", l); l!!; names += l.name
                val e = V3(); val a = V3(); val was = V3(); val g = l.ground.terrain; val n = (l.secs * 30).toInt(); var fast = 0.0
                val m = l.first; val trees = treesAround(floor(m.x / CELL).toInt(), floor(m.z / CELL).toInt(), thick, 14).filter { !it.isSunk && it.offLava && !it.isBare }
                for (i in 0..n) {
                    l.at(l.secs * i / n, e, a); assertTrue("$at ${l.name}: off its ground", g.inside(e.x, e.z)); val h = e.y - g.height(e.x, e.z); assertTrue("$at ${l.name}: $h m over the ground", h > .9)
                    if (i > 0) fast = max(fast, V3(e.x - was.x, e.y - was.y, e.z - was.z).len() * n / l.secs); was.set(e)
                    assertTrue(l.name, V3(a.x - e.x, a.y - e.y, a.z - e.z).len() > 2)
                    if (l.name.startsWith("land") || l.name == "start" || l.name.startsWith("gorge")) for (t in trees) assertTrue("$at ${l.name}: through a trunk", hypot(t.x - e.x, t.z - e.z) > .45 * t.scale)
                }
                assertTrue("$at ${l.name}: $fast m/s", fast < 12)
            }
            println("$at: $names"); assertTrue("$at: $names", names.toSet().size >= 6); for (i in 1 until names.size) assertTrue("$at: twice running $names", names[i] != names[i - 1])
        }
    }

    @Test fun everyCourseHasItsFilm() {
        for (c in 0 until CourseCatalog.count) {
            val w = CourseWorlds.get(c); val t = CourseTour(w, CourseFilm.PARTS); println("${w.spec.name}: " + t.shots.joinToString { it.sight.name }); assertTrue(w.spec.name, t.shots.size in 4..CourseFilm.PARTS)
            val was = V3(); val hit = Touch(); val work = Collision.Work()
            for (k in t.shots.indices) for (i in 0..120) { t.fly(k, i / 120.0); if (i > 0) { assertTrue("${w.spec.name} ${t.shots[k].sight}: jerks", V3(t.eye.x - was.x, t.eye.y - was.y, t.eye.z - was.z).len() < 1.2); assertTrue("${w.spec.name} ${t.shots[k].sight}: through something", w.collision.sweep(was.x, was.y, was.z, t.eye.x, t.eye.y, t.eye.z, .3, hit, work) > .99) }; was.set(t.eye) }
            if (t.shots.any { it.sight == CourseTour.Sight.PIPE }) assertEquals(CourseTour.Sight.PIPE, t.shots.first { it.sight == CourseTour.Sight.PIPE }.sight)
        }
        // what a course is known for is in it
        fun has(c: Int, s: CourseTour.Sight) = CourseTour(CourseWorlds.get(c), CourseFilm.PARTS).shots.any { it.sight == s }
        assertTrue(has(3, CourseTour.Sight.PIPE)); assertTrue(has(6, CourseTour.Sight.LOOP)); assertTrue(has(6, CourseTour.Sight.TWIST)); assertTrue(has(7, CourseTour.Sight.LEAP))
    }

    @Test fun aCutIsSeenAndNoPaceIsOne() {
        // a race: its own camera over a whole lap; and a frame that took long
        val s = Simulation(); s.trackId = 6; s.reset(Difficulty.HARD, GameMode.RACE, Phase.RUNNING); s.phase = Phase.RUNNING; s.race.countdown = 0.0; s.throttle = true
        val w = RaceTrack.world; val rig = CameraRig(); val cut = CutWatch(); var n = 0; var resets = s.race.resets
        for (i in 0 until 60 * 80) { val dt = if (i % 400 == 399) .05 else 1.0 / 60; s.elapsed += dt; stepRace(s, lineSteer(s, 0.05, 16.0, 2.4), dt); rig.update(s, w, CameraView.CHASE, dt, 0.0, 0.0, raceTop(Difficulty.HARD), s.elapsed, emptyList(), true)
            val c = cut.seen(rig.eye.x, rig.eye.y, rig.eye.z, rig.target.x, rig.target.y, rig.target.z, 1, dt); if (c && s.race.resets == resets) n++; resets = s.race.resets }
        assertEquals("the race's own pace taken for cuts", 0, n)
        assertTrue(cut.seen(rig.eye.x + 20, rig.eye.y, rig.eye.z, rig.target.x + 20, rig.target.y, rig.target.z, 1, 1.0 / 60))
        assertFalse(cut.seen(rig.eye.x + 20.1, rig.eye.y, rig.eye.z, rig.target.x + 20.1, rig.target.y, rig.target.z, 1, 1.0 / 60))
        assertTrue("turned round in place", cut.seen(rig.eye.x + 20.1, rig.eye.y, rig.eye.z, 2 * rig.eye.x + 20.1 - rig.target.x, rig.target.y, 2 * rig.eye.z - rig.target.z, 1, 1.0 / 60))
        assertTrue("another world", cut.seen(rig.eye.x + 20.1, rig.eye.y, rig.eye.z, 2 * rig.eye.x + 20.1 - rig.target.x, rig.target.y, 2 * rig.eye.z - rig.target.z, 2, 1.0 / 60))
        val f = Fading(); f.begin(.5); assertEquals(1f, f.share, 1e-6f); f.step(1.0); assertTrue("a long frame must not eat it", f.share > .9f); repeat(40) { f.step(1.0 / 60) }; assertFalse(f.on)
    }

    @Test fun everybodyIsShotOffTheGrid() {
        for (c in 0 until CourseCatalog.count) {
            val s = Simulation(); s.trackId = c; s.raceField = aiField(3, Difficulty.NORMAL); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.phase = Phase.RUNNING; s.race.countdown = .1
            val top = raceTop(Difficulty.NORMAL); var worst = 99.0
            for (i in 0 until 60) { s.elapsed += 1.0 / 60; stepRace(s, lineSteer(s, 0.05, 16.0, 2.4), 1.0 / 60); for (r in s.rivals) worst = minOf(worst, hypot(r.x - s.x, r.z - s.z)) }
            println("$c after ${"%.2f".format(s.race.time)} s: ${"%.0f".format(s.race.speed * 3.6)} km/h of ${"%.0f".format(top * 3.6)}, the others ${s.rivals.map { "%.0f".format(it.race.speed * 3.6) }}, nearest %.1f m, crashes ${s.race.crashes}".format(worst))
            assertTrue("$c: only ${s.race.speed}", s.race.speed > top * .62); for (r in s.rivals) assertTrue("$c ${r.name}: ${r.race.speed}", r.race.speed > top * .55); assertEquals(0, s.race.crashes)
        }
    }
}
