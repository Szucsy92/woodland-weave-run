package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Nomad (world/Nomad.kt, 8.1.0): one way through every land, with nothing made by hand on it, ridden at every level. */
class NomadTest {
    private val w get() = CourseWorlds.get(CourseCatalog.NOMAD)

    @Test fun nothingOnItIsMadeByHand() {
        val s = w.spec; assertFalse(s.closed); assertEquals(1, s.laps); assertTrue(s.wild)
        assertTrue(s.caves.isEmpty() && s.stretches.isEmpty() && s.loops.isEmpty() && s.rolls.isEmpty() && s.ravines.isEmpty() && s.falls.isEmpty() && s.branches.isEmpty()); assertNull(w.placed.posts); assertNull(w.placed.crystals)
        assertTrue((0 until w.main.n).all { w.main.way[it] == Way.GROUND || w.main.way[it] == Way.AIR })
        // the painted marks are the two lines alone
        val m = w.placed.marks; assertTrue((0 until m.count).all { val k = m.data[it * 4 + 2].toInt(); k == MarkKind.START.ordinal || k == MarkKind.FINISH.ordinal })
        for (f in Flood.entries) assertTrue("$f", s.jumps.count { it.flood == f } >= 3)
    }

    @Test fun itGoesThroughEveryLandFromDawnToNight() {
        val r = w.regions!!; assertEquals(8, r.n); assertEquals(8, r.list.map { it.look.soil }.toSet().size); var was = 0.0; var hour = 0.0; val seen = HashSet<String>(); var a = 0.0
        while (a < w.goal) { val l = w.look(a); assertTrue("the day goes back at $a", l.hour >= hour - 1e-9); if (a > 0) assertTrue("the hour jumps at $a", l.hour - was < .004); hour = l.hour; was = l.hour; seen += l.soil; assertEquals(1.0, (0 until r.n).sumOf { r.share(it, a) }, 1e-6); a += 6 }
        assertEquals(8, seen.size); assertTrue("$hour", w.look(0.0).hour < .30 && hour > .84)
        // on the way the ground is that of the land it is in
        val o = DoubleArray(8); for (k in 0 until r.n) { val m = (r.begins(k) + (if (k == r.n - 1) w.goal else r.begins(k + 1))) / 2; val i = w.main.at(m); assertEquals(k, r.most(w.main.x[i], w.main.z[i], o)); assertTrue(o[k] > .9) }
    }

    /** Water stands under some of its leaps, wide enough, and nowhere does it end in the open at the edge of its sheet; no tree stands in it or near the way. */
    @Test fun theWaterLiesInItsBed() {
        assertTrue(w.waters.size >= 8); val t = w.terrain
        for (l in w.waters) { val n = (0 until 200).count { val a = it * PI / 100; t.height(l.x + (l.radius + 24) * cos(a), l.z + (l.radius + 24) * sin(a)) < l.level }; assertTrue("${l.x} ${l.z}: $n of 200 at the rim", n <= 6); assertTrue(l.level - t.height(l.x, l.z) > 3) }
        for (p in w.placed.plants) { assertNull(w.waterAt(p.x, p.z)); val s = w.route.find(p.x, p.y, p.z, Spot(), false); assertTrue("a tree ${abs(s.side)} m from the line", abs(s.side) > w.main.half[s.i] + 3 || s.i < 4 || s.i > w.main.n - 5) }
        assertTrue("trees ${w.placed.plants.size}", w.placed.plants.size in 1500..6000)
    }

    @Test fun itIsRiddenAtEveryLevel() {
        for (d in Difficulty.entries) for (lane in doubleArrayOf(0.0, -.4, .4)) {
            val s = Simulation(); s.trackId = CourseCatalog.NOMAD; s.reset(d, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; val r = s.race; val had = r.resets; var t = 0.0; var air = 0.0
            while (!r.finished && t < 400) { stepRace(s, lineSteer(s, lane, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; if (r.air > .1) air += 1.0 / 60 }
            println("nomad $d lane $lane ${raceClock(r.finishTime)} in the air %.0f s, crashes ${r.crashes}".format(air)); assertTrue("$d $lane", r.finished); assertEquals("$d $lane: set back", had, r.resets); assertTrue(air > 45)
        }
    }

    @Test fun theComputersOrbsComeThroughToo() {
        val s = Simulation(); s.trackId = CourseCatalog.NOMAD; s.raceField = aiField(3, Difficulty.NORMAL); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; var t = 0.0; val had = s.rivals.map { it.race.resets }
        while (s.rivals.any { !it.race.finished } && t < 420) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; if (s.phase != Phase.RUNNING) s.phase = Phase.RUNNING }
        val back = s.rivals.mapIndexed { k, r -> r.race.resets - had[k] }; println("nomad rivals ${s.rivals.map { raceClock(it.race.finishTime) }} set back $back"); assertTrue(s.rivals.all { it.race.finished }); assertTrue("$back", max(back[0], max(back[1], back[2])) <= 3)
    }
}
