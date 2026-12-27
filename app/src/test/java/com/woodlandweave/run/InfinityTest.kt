package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** Infinity (sim/Race.kt, RaceTrack.grand; 8.1.0): the eight courses as one race. */
class InfinityTest {
    @After fun back() { RaceTrack.select(0) }
    private fun race(rivals: Int, d: Difficulty = Difficulty.NORMAL): Simulation { val s = Simulation(); s.trackId = CourseCatalog.INFINITY; s.raceField = aiField(rivals, d).take(rivals); s.reset(d, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true; return s }

    @Test fun everyCourseIsInItOnce() {
        val s = CourseCatalog.specs[CourseCatalog.INFINITY]; assertEquals((0 until CourseCatalog.LANDS).toSet(), s.legs.toSet()); assertEquals(8, s.legs.size); assertEquals(s.legs.sumOf { CourseCatalog.specs[it].metres }, s.metres)
        // it has no ground of its own: the first course's is asked for
        assertSame(CourseWorlds.get(s.legs[0]), CourseWorlds.get(CourseCatalog.INFINITY)); assertTrue(CourseWorlds.ready(CourseCatalog.INFINITY))
    }

    @Test fun itIsOneRaceFromTheStartToTheFinish() {
        val s = race(3); val r = s.race; assertEquals(CourseCatalog.INFINITY, RaceTrack.index); assertEquals("Infinity", RaceTrack.name); assertEquals(8, RaceTrack.laps); var t = 0.0; var p = r.progress(); var leg = 0; var v = 0.0; val seen = ArrayList<String>().also { it += RaceTrack.world.spec.id }; val far = DoubleArray(3) { -1e9 }
        while (s.phase == Phase.RUNNING && t < 900) {
            stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60; t += 1.0 / 60; val q = r.progress(); assertTrue("at $t s from $p to $q", q > p - 30 && q < p + 60); p = q
            if (RaceTrack.leg != leg) { leg = RaceTrack.leg; seen += RaceTrack.world.spec.id; assertEquals(leg, r.lap); assertTrue("it came in at ${r.speed}, was at $v", abs(r.speed - v) < 6); assertTrue(r.crossed && RaceTrack.world.route.lines[r.orb.spot.line].half[r.orb.spot.i] > abs(r.orb.spot.side)) }; v = r.speed
            for ((k, rv) in s.rivals.withIndex()) { val a = rv.race.progress(); assertTrue("${rv.name} from ${far[k]} to $a", far[k] < -1e8 || a > far[k] - 130 && a < far[k] + 160); far[k] = a; if (!rv.race.finished) assertEquals("${rv.name} is seen on another stage", rv.race.lap == RaceTrack.leg, rv.race.away < 0); if (rv.race.away >= 0) assertTrue(rv.x > 1e6) }
        }
        println("infinity ${raceClock(r.finishTime)}: " + standings(s).joinToString { "${it.name} ${raceClock(it.finishTime)}" }); assertTrue(r.finished); assertEquals(CourseCatalog.specs[CourseCatalog.INFINITY].legs.map { CourseCatalog.specs[it].id }, seen); assertEquals(RaceTrack.total, r.progress(), .1)
        assertEquals(4, standings(s).count { it.finishTime > 0 })
        // the next race begins at its first stage again; another course is itself again
        assertEquals(-2, RaceTrack.standing); placeOnGrid(s); assertEquals(0, RaceTrack.leg); assertTrue(s.race.progress() < 0); RaceTrack.select(2); assertNull(RaceTrack.grand); assertEquals("gorge", RaceTrack.world.spec.id); assertEquals(3, RaceTrack.laps)
    }

    /** A friend on another stage is not to be seen, but counted; and a run of all the stages is kept and raced against. */
    @Test fun friendsAndGhostsAreOnTheirOwnStage() {
        val s = race(1); val rv = s.rivals[0]; val p = sampleOf(s, 1.0); place(rv, p.copy(lap = 3, index = 500)); assertTrue(rv.race.away > 900 && rv.x > 1e6); assertTrue(rv.race.progress() > RaceTrack.legsBefore(3)); place(rv, p); assertTrue(rv.race.away < 0 && abs(rv.x - s.x) < .1)
        val q = race(0); val tape = RaceTape(CourseCatalog.INFINITY, RaceTrack.laps); var t = 0.0
        while (q.phase == Phase.RUNNING && t < 900) { stepRace(q, lineSteer(q, 0.0, 16.0, 2.4), 1.0 / 60); q.elapsed += 1.0 / 60; t += 1.0 / 60; tape.note(q, "Me", 1) }
        val g = Ghost.of(tape, 1, "Me", 1, 5L)!!; val b = g.pack(); val h = Ghost.unpack(b, CourseCatalog.count)!!; println("a ghost of ${h.n} marks in ${b.size / 1000} kB"); assertEquals(g.timeMs, h.timeMs); assertTrue(b.size < 200_000); assertTrue(h.sample(h.time - 5).lap == 7)
        RaceTrack.select(CourseCatalog.INFINITY); val z = Rival(RivalSpec("ghost", "Me", RivalKind.GHOST, 1, 1)); ghostAt(z, h, 10.0); assertTrue(z.race.away < 0 && z.race.arc > 200); ghostAt(z, h, h.time * .5); assertTrue(z.race.away >= 0 && z.race.lap in 3..5)
    }
}
