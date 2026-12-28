package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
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

    /** Water stands under some of its leaps, wide enough, and nowhere does it end in the open at the edge of its sheet; no tree stands in it. */
    @Test fun theWaterLiesInItsBed() {
        assertTrue(w.waters.size >= 8); val t = w.terrain
        for (l in w.waters) { val n = (0 until 200).count { val a = it * PI / 100; t.height(l.x + (l.radius + 24) * cos(a), l.z + (l.radius + 24) * sin(a)) < l.level }; assertTrue("${l.x} ${l.z}: $n of 200 at the rim", n <= 6); assertTrue(l.level - t.height(l.x, l.z) > 3) }
        for (p in w.placed.plants) assertNull(w.waterAt(p.x, p.z))
        assertTrue("trees ${w.placed.plants.size}", w.placed.plants.size in 1500..6000)
    }

    /** The way is no road: the trees stand in clumps and groves, on it as beside it (8.3.0), but a lane is free between them that swings gently, and where one takes off or comes down there is none. */
    @Test fun aFreeLaneWindsThroughTheTrees() {
        val l = w.main; val seed = w.spec.country.seed; val on = ArrayList<Double>(); var by = 0
        for (p in w.placed.plants) { val s = w.route.find(p.x, p.y, p.z, Spot(), false); val g = abs(s.side) - l.half[s.i]
            if (g < 0 && l.s[s.i] in 130.0..l.length - 90) { on += l.s[s.i]; assertTrue("a tree in the lane at ${l.s[s.i]}, ${s.side}", abs(s.side - Waymarks.lane(l.s[s.i], l.half[s.i], seed)) > 7.0)
                assertTrue("a tree at a leap: ${l.s[s.i]}", l.kicks.none { val d = l.s[s.i] - it.s; if (it.lee > 0) d > -it.run && d < 56 && (it.half <= 0 || abs(s.side - it.lane) < it.half) else d > -it.run - 18 && d < 70 }) } else if (g < 40) by++ }
        // as thick on it as beside it, but for the lane and the leaps
        println("trees on the way ${on.size}, within 40 m of it $by, in all ${w.placed.plants.size}"); assertTrue("${on.size}", on.size in 90..260); assertTrue("$by", by in 400..1600)
        // in clumps: many have a neighbour close by, and there are wide glades
        val gaps = on.sorted().zipWithNext { a, b -> b - a }; println("close ${gaps.count { it < 12 }}, glades ${gaps.count { it > 80 }}"); assertTrue(gaps.count { it < 12 } > on.size / 4); assertTrue(gaps.count { it > 80 } > 12)
        // the lane is easy to follow at the pace of a race
        var most = 0.0; val a = { q: Int -> Waymarks.lane(q * 10.0, 20.0, seed) }; for (k in 1 until (l.length / 10).toInt() - 1) { most = maxOf(most, abs(a(k - 1) - 2 * a(k) + a(k + 1)) / 100) }; assertTrue("its sharpest bend: ${1 / most} m", 1 / most > 110)
    }

    /** Stones and pillars show the way: there is always one ahead, the leaps are between two, and none stands where the lane is; the arches leave room to fly. */
    @Test fun stonesShowTheWay() {
        val m = Waymarks(w.route, w.ground, w.spec, w.waters).build(); val l = w.main; val seed = w.spec.country.seed; val tall = m.stones.filter { it.signed }.sortedBy { it.s }
        assertTrue("${m.stones.size}", m.stones.size in 250..600); assertTrue(tall.all { it.high > 5 }); assertTrue("the widest gap ${tall.zipWithNext { a, b -> b.s - a.s }.max()}", tall.zipWithNext { a, b -> b.s - a.s }.all { it < 150 })
        for (q in m.stones + m.feet) { val s = w.route.find(q.x, q.y, q.z, Spot(), false); assertNull(w.waterAt(q.x, q.z)); assertTrue("one floats", q.y < w.terrain.height(q.x, q.z)  + .1 || q in m.feet); assertTrue("one in the lane at ${l.s[s.i]}: ${s.side}", abs(s.side - Waymarks.lane(l.s[s.i], l.half[s.i], seed)) > q.r + 8)
            assertTrue("a tree in one", w.placed.plants.none { hypot(it.x - q.x, it.z - q.z) < q.r + 1.5 }) }
        for (j in w.spec.jumps) { val lip = l.s[l.atKnot(j.at)]; assertTrue("at ${j.at}", tall.any { it.side < 0 && it.s in lip - 45..lip + j.gap + 60 } && tall.any { it.side > 0 && it.s in lip - 45..lip + j.gap + 60 }) }
        println("stones ${m.stones.size}, arches at ${m.arches.map { it.s.toInt() }}"); assertTrue(m.arches.size in 4..10)
        val hit = Touch(); val work = Collision.Work(); for (a in m.arches) for (d in -12..12 step 3) for (off in listOf(-7.0, 0.0, 7.0)) { val i = l.at(a.s + d); val side = Waymarks.lane(l.s[i], l.half[i], seed) + off; val p = V3(); l.point(i, side, 0.0, p); val y = w.terrain.height(p.x, p.z) + 1.5; assertTrue("under the arch at ${a.s}", w.collision.sweep(p.x, y, p.z, p.x, y + 9.0, p.z, .3, hit, work) > .99) }
    }

    @Test fun itIsRiddenAtEveryLevel() {
        for (d in Difficulty.entries) for (lane in doubleArrayOf(0.0, -.4, .4)) {
            val s = Simulation(); s.trackId = CourseCatalog.NOMAD; s.reset(d, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; val r = s.race; val had = r.resets; var t = 0.0; var air = 0.0
            while (!r.finished && t < 400) { stepRace(s, lineSteer(s, lane, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; if (r.air > .1) air += 1.0 / 60 }
            println("nomad $d lane $lane ${raceClock(r.finishTime)} in the air %.0f s, crashes ${r.crashes}".format(air)); assertTrue("$d $lane", r.finished); assertEquals("$d $lane: set back", had, r.resets); assertTrue(air > 45)
        }
    }

    /** The trees near [s], as the engine gives them to the game. */
    private fun treesBy(s: Simulation, cells: Map<Long, List<Tree>>): List<Tree> { val a = kotlin.math.floor(s.x / 48).toLong(); val b = kotlin.math.floor(s.z / 48).toLong(); return (-3..3).flatMap { i -> (-3..3).flatMap { j -> cells[(a + i) * 100000 + b + j] ?: emptyList() } } }
    /** With all the trees there: the computer's orbs find their way between them, and who rides straight on is not held up for long. */
    @Test fun theTreesOnTheWayStopNobody() {
        val cells = w.placed.plants.map { Tree(it.x, it.z, it.scale, "n${it.x},${it.z}") }.groupBy { kotlin.math.floor(it.x / 48).toLong() * 100000 + kotlin.math.floor(it.z / 48).toLong() }
        val s = Simulation(); s.trackId = CourseCatalog.NOMAD; s.raceField = aiField(3, Difficulty.NORMAL); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; var t = 0.0; val had = s.race.resets; var k = 0
        while (!s.race.finished && t < 420) { if (k++ % 20 == 0) s.trees = treesBy(s, cells); stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60 }
        println("nomad among the trees ${raceClock(s.race.finishTime)}, crashes ${s.race.crashes}, set back ${s.race.resets - had}; rivals at ${s.rivals.map { it.race.progress().toInt() }}"); assertTrue(s.race.finished); assertTrue(s.race.resets - had <= 2); assertTrue(s.race.finishTime < 255); assertTrue(s.rivals.all { it.race.progress() > RaceTrack.total - 1800 })
    }

    @Test fun theComputersOrbsComeThroughToo() {
        val s = Simulation(); s.trackId = CourseCatalog.NOMAD; s.raceField = aiField(3, Difficulty.NORMAL); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; var t = 0.0; val had = s.rivals.map { it.race.resets }
        while (s.rivals.any { !it.race.finished } && t < 420) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; if (s.phase != Phase.RUNNING) s.phase = Phase.RUNNING }
        val back = s.rivals.mapIndexed { k, r -> r.race.resets - had[k] }; println("nomad rivals ${s.rivals.map { raceClock(it.race.finishTime) }} set back $back"); assertTrue(s.rivals.all { it.race.finished }); assertTrue("$back", max(back[0], max(back[1], back[2])) <= 3)
    }
}
