package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Infinity (world/Infinity.kt, sim/Race.kt; one way through eight worlds since 8.2.0): the eight courses as one race. */
class InfinityTest {
    @After fun back() { RaceTrack.select(0) }
    private fun race(rivals: Int, d: Difficulty = Difficulty.NORMAL): Simulation { val s = Simulation(); s.trackId = CourseCatalog.INFINITY; s.raceField = aiField(rivals, d).take(rivals); s.reset(d, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; return s }
    private val stages get() = CourseCatalog.stages
    private fun world(k: Int) = CourseWorlds.get(CourseCatalog.STAGE + k)

    @Test fun everyCourseIsInItOnceWithAllThatIsOnIt() {
        val s = CourseCatalog.specs[CourseCatalog.INFINITY]; assertEquals(8, s.legs.size); assertEquals((0 until CourseCatalog.LANDS).map { CourseCatalog.specs[it].id }.toSet(), stages.map { it.id }.toSet()); assertEquals(stages.sumOf { it.metres }, s.metres)
        for (q in stages) { val c = CourseCatalog.specs.first { it.id == q.id }; val rock = listOfNotNull(q.into, q.out).size; assertEquals(c.id, c.caves.size + rock, q.caves.size); assertEquals(c.id, c.kicks.size, q.kicks.size); assertEquals(c.id, c.jumps.size, q.jumps.size); assertEquals(c.id, c.stretches.size, q.stretches.size)
            assertEquals(c.id, c.branches.size, q.branches.size); assertEquals(c.id, c.falls.size, q.falls.size); assertEquals(c.id, c.loops.size, q.loops.size); assertEquals(c.id, c.lava?.streams?.size, q.lava?.streams?.size) }
        assertSame(world(0), CourseWorlds.get(CourseCatalog.INFINITY)); assertEquals(1, stages.count { it.hole != null })
    }

    /** Round the middle of every passage the two worlds are the same: the way, the floor, the walls, the light. And neither mouth is to be seen from there. */
    @Test fun thePassagesAreTheSameFromBothSides() {
        val v = V3(); val hit = Touch(); val work = Collision.Work()
        for (k in 0 until 7) { val p = world(k); val q = world(k + 1); val m = p.main.arcOf(p.spec.out!!.mid); val c = q.main.arcOf(q.spec.into!!.mid)
            assertEquals("stage $k begins to count", if (k == 0) RUN_START else stages[k].counts, if (k == 0) stages[0].counts else p.main.arcOf(p.spec.into!!.mid), .05); assertEquals("stage $k", stages[k].metres.toDouble(), m - stages[k].counts, 1.0); assertEquals(m, p.goal, 1e-6)
            for (d in -100..100 step 4) { val i = p.main.at(m + d); val j = q.main.at(c + p.main.s[i] - m); assertTrue("$k at $d", hypot(q.main.x[j] - p.main.x[i], q.main.z[j] - p.main.z[i]) < 1.1 && abs(q.main.y[j] - p.main.y[i]) < .3); assertEquals(Way.CAVE, p.main.way[i]); assertEquals(Way.CAVE, q.main.way[j])
                for (l in doubleArrayOf(-9.0, 0.0, 9.0)) { p.main.point(i, l, 1.5, v); assertEquals("the floor of $k at $d, $l", p.terrain.height(v.x, v.z), q.terrain.height(v.x, v.z), .9); val a = p.collision.sweep(v.x, v.y, v.z, v.x, v.y + 40, v.z, .1, hit, work); val b = q.collision.sweep(v.x, v.y, v.z, v.x, v.y + 40, v.z, .1, hit, work); assertTrue(a < .9); assertEquals("the roof of $k at $d, $l", a * 40, b * 40, .6) } }
            assertEquals(p.look(m - .1).hour, q.look(c + .1).hour, .02)
            // (the mouths: something of the rock is between)
            for ((w, a, on) in listOf(Triple(p, m, 118.0), Triple(p, m, -118.0), Triple(q, c, 118.0))) { val i = w.main.at(a); val j = w.main.at(a + on); val y = w.main.y[i] + 2.5; assertTrue("the mouth of $k at $on is seen", w.collision.sweep(w.main.x[i], y, w.main.z[i], w.main.x[j], w.main.y[j] + 4, w.main.z[j], .2, hit, work) < .98) } }
    }

    /** The light goes over from the one land into the other once, evenly, and is all of the new one's when he comes out (8.2.0 went the wrong way from the middle on and leapt back at the end); and a colour hangs on its place, the same in both worlds. */
    @Test fun theLightGoesOverOnceAndHangsOnItsPlace() {
        fun off(a: Int, b: Int) = (0..2).sumOf { abs((a shr it * 8 and 255) - (b shr it * 8 and 255)) }
        for (k in 0 until 7) { val p = world(k); val q = world(k + 1); val m = p.goal; val c = q.main.arcOf(q.spec.into!!.mid); val x = p.spec.look; val y = q.spec.look; var was = x; var hour = x.hour; val all = off(x.crystal, y.crystal) + off(x.rock, y.rock)
            for (d in -110..110) { val l = if (d < 0) p.look(m + d) else q.look(c + d); val step = off(l.crystal, was.crystal) + off(l.rock, was.rock); assertTrue("$k at $d: a step of $step of $all", step <= all * .09 + 6); assertTrue("$k at $d: back", off(l.crystal, y.crystal) + off(l.rock, y.rock) <= off(was.crystal, y.crystal) + off(was.rock, y.rock) + 6); assertTrue("$k at $d: the hour", abs(l.hour - hour) < .05); was = l; hour = l.hour }
            assertEquals(0, off(was.crystal, y.crystal) + off(was.rock, y.rock)); assertEquals(0, off(p.look(m - 110).rock, x.rock))
            val a = p.passBy(m)!!; val b = q.passBy(c)!!; for (d in -100..100 step 5) { val i = p.main.at(m + d); val u = a.other(p.main.x[i], p.main.z[i]); assertEquals("$k at $d", 1 - u, b.other(p.main.x[i], p.main.z[i]), .06); if (d < -80) assertTrue("$k at $d: $u", u < .1) else if (d > 80 && d < 100) assertTrue("$k at $d: $u", u > .9) } }
    }

    @Test fun itIsOneRaceFromTheStartToTheFinish() {
        val s = race(3); val r = s.race; assertEquals(CourseCatalog.INFINITY, RaceTrack.index); assertEquals("Infinity", RaceTrack.name); assertEquals(8, RaceTrack.laps); var t = 0.0; var p = r.progress(); var leg = 0; var v = 0.0; val seen = ArrayList<String>().also { it += RaceTrack.world.spec.id }; val far = DoubleArray(3) { -1e9 }
        var x = s.x; var y = s.race.y; var z = s.z; val back = r.resets; var here = 0
        while (s.phase == Phase.RUNNING && t < 900) {
            stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; val q = r.progress(); assertTrue("at $t s from $p to $q", q > p - 30 && q < p + 60); p = q
            // from one world into the next nothing moves: neither he nor who rides with him
            val step = hypot(hypot(s.x - x, s.z - z), r.y - y)
            if (RaceTrack.leg != leg) { leg = RaceTrack.leg; seen += RaceTrack.world.spec.id; assertEquals(leg, r.lap); assertTrue("it came in at ${r.speed}, was at $v", abs(r.speed - v) < 2); assertTrue("he leaps $step m", step < v / 60 + .6); assertTrue(r.crossed && RaceTrack.world.route.lines[r.orb.spot.line].half[r.orb.spot.i] > abs(r.orb.spot.side)); here += s.rivals.count { it.race.away < 0 } }
            v = r.speed; x = s.x; y = r.y; z = s.z
            for ((k, rv) in s.rivals.withIndex()) { val a = rv.race.progress(); assertTrue("${rv.name} from ${far[k]} to $a", far[k] < -1e8 || a > far[k] - 130 && a < far[k] + 160); far[k] = a; if (rv.race.away >= 0) assertTrue(rv.x > 1e6) else if (!rv.race.finished) assertTrue(abs(rv.x) < 1e5) }
        }
        println("infinity ${raceClock(r.finishTime)}, set back ${r.resets - back}, orbs with him in the passages $here: " + standings(s).joinToString { "${it.name} ${raceClock(it.finishTime)}" }); assertTrue(r.finished); assertEquals(stages.map { it.id }, seen); assertEquals(RaceTrack.total, r.progress(), .1)
        assertEquals(4, standings(s).count { it.finishTime > 0 }); assertTrue("set back ${r.resets - back}", r.resets - back <= 3)
        // the next race begins at its first stage again; another course is itself again
        assertEquals(-2, RaceTrack.standing); placeOnGrid(s); assertEquals(0, RaceTrack.leg); assertTrue(s.race.progress() < 0); RaceTrack.select(2); assertNull(RaceTrack.grand); assertEquals("gorge", RaceTrack.world.spec.id); assertTrue(RaceTrack.closed); assertEquals(3, RaceTrack.laps)
    }

    /** While the next world is not ready he rides on on this side of the passage, as far as it goes. */
    @Test fun heRidesOnWhileTheNextIsNotReady() {
        val s = race(0); val l = RaceTrack.line; putOnLine(s, 0, l.at(RaceTrack.world.goal - 40), 0.0, 45.0); s.race.crossed = true; RaceTrack.nextUp = false; var t = 0.0; while (RaceTrack.leg == 0 && t < 9) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); t += 1.0 / 60 }
        assertEquals(1, RaceTrack.leg); assertTrue("$t", t > 2.5); assertEquals(1, s.race.lap); assertTrue("${s.race.arc}", s.race.arc > stages[1].counts + 100); assertTrue(s.race.orb.spot.dist < 20)
    }

    /** A friend far off is not to be seen, but counted; one just behind the passage is; and a run of all the stages is kept and raced against. */
    @Test fun friendsAndGhostsAreWhereTheyAre() {
        val s = race(1); val rv = s.rivals[0]; val p = sampleOf(s, 1.0); place(rv, p.copy(lap = 3, index = 500)); assertTrue(rv.race.away > 900 && rv.x > 1e6); assertTrue(rv.race.progress() > RaceTrack.legsBefore(3)); place(rv, p); assertTrue(rv.race.away < 0 && abs(rv.x - s.x) < .1)
        val w = world(1).main; val i = w.at(stages[1].counts + 60); place(rv, p.copy(x = w.x[i], y = w.y[i], z = w.z[i], lap = 1, index = i)); assertTrue(rv.race.away < 0); assertEquals(RaceTrack.legsBefore(1) + 60, rv.race.progress(), 6.0)
        val q = race(0); val tape = RaceTape(CourseCatalog.INFINITY, RaceTrack.laps); var t = 0.0
        while (q.phase == Phase.RUNNING && t < 900) { stepRace(q, lineSteer(q, 0.0, 16.0, 2.4), 1.0 / 60); q.elapsed += 1.0 / 60; t += 1.0 / 60; tape.note(q, "Me", 1) }
        val g = Ghost.of(tape, 1, "Me", 1, 5L)!!; val b = g.pack(); val h = Ghost.unpack(b, CourseCatalog.count)!!; println("a ghost of ${h.n} marks in ${b.size / 1000} kB"); assertEquals(g.timeMs, h.timeMs); assertTrue(b.size < 200_000); assertTrue(h.sample(h.time - 5).lap == 7)
        RaceTrack.select(CourseCatalog.INFINITY); val z = Rival(RivalSpec("ghost", "Me", RivalKind.GHOST, 1, 1)); ghostAt(z, h, 10.0); assertTrue(z.race.away < 0 && z.race.arc > 200); ghostAt(z, h, h.time * .5); assertTrue(z.race.away >= 0 && z.race.lap in 3..5)
        // (one of the way as it was before 8.2.0 leads through the rocks: it is not taken)
        b[4] = CourseCatalog.INFINITY.toByte(); assertNull(Ghost.unpack(b, CourseCatalog.count))
    }
}
