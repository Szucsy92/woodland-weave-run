package com.woodlandweave.run

import com.woodlandweave.run.data.Trials
import com.woodlandweave.run.sim.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The log of the time trials: what is kept, what goes, and that it is there again the next time (data/Trials.kt). And the run gone through unseen in the menu (sim/Rehearsal.kt). */
class TrialsTest {
    private fun dir() = File(System.getProperty("java.io.tmpdir"), "trials-${System.nanoTime()}")
    private fun ghost(track: Int, level: Int, ms: Int, at: Long) = Ghost(track, level, ms, ms / 3, "Me", 2, at, IntArray(40 * Ghost.F) { (it * 37) % 200 })

    @Test fun theBestStaysAndTheLogComesBack() {
        val d = dir(); val t = Trials(d)
        assertTrue(t.add(ghost(1, 1, 90_000, 1))); assertFalse(t.add(ghost(1, 1, 95_000, 2))); assertTrue(t.add(ghost(1, 1, 88_000, 3))); assertTrue(t.add(ghost(1, 2, 120_000, 4))); assertTrue(t.add(ghost(2, 1, 99_000, 5)))
        assertEquals(88_000, t.best(1, 1)!!.timeMs); assertEquals(listOf(5L, 4L, 3L, 2L, 1L), t.list().map { it.at }); assertEquals(listOf(5L, 4L, 3L), t.list().filter { it.best }.map { it.at })
        val again = Trials(d)
        assertEquals(t.list(), again.list()); assertEquals("Me", again.run(3)!!.name)
        again.remove(3); assertEquals(90_000, again.best(1, 1)!!.timeMs); assertTrue(Trials(d).list().none { it.at == 3L }); d.deleteRecursively()
    }

    @Test fun theOldGoButNeverTheBest() {
        val d = dir(); val t = Trials(d); t.add(ghost(3, 1, 50_000, 1))
        for (i in 2..60) t.add(ghost(3, 1, 60_000 + i, i.toLong()))
        assertEquals(Trials.KEEP + 1, t.list().size); assertEquals(1L, t.best(3, 1)!!.at); assertEquals(Trials.KEEP + 1, d.listFiles()!!.size); d.deleteRecursively()
    }

    @Test fun aBrokenFileIsPassedOver() {
        val d = dir(); Trials(d).add(ghost(0, 1, 70_000, 9)); File(d, "8.run").writeBytes(ByteArray(300) { (it * 7).toByte() }); File(d, "7.run").writeBytes(ByteArray(0))
        val b = File(d, "9.run").readBytes(); File(d, "6.run").writeBytes(b.copyOf(b.size / 2))
        assertEquals(listOf(9L), Trials(d).list().map { it.at }); d.deleteRecursively()
    }

    @Test fun theRehearsalLeavesTheGameAlone() {
        for (m in listOf(GameMode.RACE, GameMode.FREEROAM, GameMode.FOLLOW, GameMode.SURVIVE)) {
            if (m == GameMode.RACE) { RaceTrack.select(2); Footing.course() } else Footing.forest(0.0, 0.0)
            val s = Simulation(); s.mode = m; s.trackId = RaceTrack.index; s.trees = listOf(Tree(200.0, 200.0, 1.0, "a"))
            val x = s.x; val z = s.z; val h = s.heading; val on = RaceTrack.epoch; val ground = groundHeight(5.0, 5.0); val r = Rehearsal()
            repeat(1600) { r.step(s, { aiField(3, Difficulty.HARD, 0) }, 0) }
            assertEquals(x, s.x, 0.0); assertEquals(z, s.z, 0.0); assertEquals(h, s.heading, 0.0); assertEquals(Phase.MENU, s.phase); assertTrue(s.rivals.isEmpty())
            assertEquals(on, RaceTrack.epoch); assertEquals(ground, groundHeight(5.0, 5.0), 0.0)
        }
    }
}
