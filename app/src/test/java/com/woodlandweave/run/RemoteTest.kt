/*
 * Woodland Weave Run - RemoteTest.kt
 * Another player's orb, live (sim/Remote.kt): a computer orb's race sent through a line that is late, uneven and loses some, and drawn on the other side. How far it is from where it really is then,
 * and that it does not jerk.
 */
package com.woodlandweave.run

import com.woodlandweave.run.net.decodeState
import com.woodlandweave.run.net.encodeState
import com.woodlandweave.run.sim.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

class RemoteTest {
    private fun line(c: Int, trip: Double, uneven: Double, lost: Double, every: Double): DoubleArray {
        val s = Simulation(); s.trackId = c; s.raceField = aiField(1, Difficulty.HARD); s.reset(Difficulty.HARD, GameMode.RACE, Phase.RUNNING); s.race.countdown = .01; val rnd = Random(c + 3)
        val there = s.rivals[0]; val here = Rival(RivalSpec("dev", "x", RivalKind.REMOTE, 1, 1)); val track = RemoteTrack().also { it.oneWay = trip }; val air = ArrayList<Pair<Double, ByteArray>>(); var next = 0.0; val off = ArrayList<Double>(); var jerk = 0.0; var px = 0.0; var pz = 0.0; var py = 0.0; var cut = 0
        val skew = 1234.5
        for (k in 0 until 60 * 45) {
            val now = k / 60.0; stepSimulation(s, 0.0, 1.0 / 60); val t = there.race.time
            if (now >= next) { next = now + every - 1e-6; if (rnd.nextDouble() >= lost) air += now + trip + uneven * rnd.nextDouble() * rnd.nextDouble() to encodeState(sampleOf(there, t), k) }
            for (m in air.filter { it.first <= now }.sortedBy { it.first }) { air.remove(m); track.push(decodeState(m.second)!!.first, m.first + skew) }
            applyRemote(here, track, now + skew, t); if (now < 3) { px = here.x; pz = here.z; py = here.race.y; continue }
            val e = sqrt((here.x - there.x).let { it * it } + (here.z - there.z).let { it * it } + (here.race.y - there.race.y).let { it * it })
            if (there.race.resets != cut) { cut = there.race.resets; continue }
            off += e; val step = hypot(here.x - px, here.z - pz); val real = there.race.speed / 60; jerk = maxOf(jerk, if (e < 8) kotlin.math.abs(sqrt(step * step + (here.race.y - py).let { it * it }) - real) else 0.0); px = here.x; pz = here.z; py = here.race.y
        }
        off.sort(); println("course $c trip ${(trip * 1000).toInt()} ms: middle %.2f m, 95%% %.2f m, 99%% %.2f m, jerk %.2f m".format(off[off.size / 2], off[off.size * 95 / 100], off[off.size * 99 / 100], jerk)); return doubleArrayOf(off[off.size / 2], off[off.size * 95 / 100], jerk)
    }
    @Test fun aFriendIsWhereHeReallyIs() {
        for (c in intArrayOf(0, 3, 4, 6)) { val (mid, most, _) = line(c, .035, .02, .03, 1.0 / 60); assertTrue("$c: $mid", mid < .25); assertTrue("$c: $most", most < 1.2) }
    }
    @Test fun overABadLineToo() { for (c in intArrayOf(0, 4)) { val (mid, most, _) = line(c, .11, .09, .10, 1.0 / 60); assertTrue("$c: $mid", mid < 1.0); assertTrue("$c: $most", most < 4.0) } }
    @Test fun andOverTheRelays() { val (mid, _, _) = line(0, .25, .2, .05, .4); assertTrue("$mid", mid < 4.0) }

    @Test fun lateOnesAreDroppedAndItWaits() {
        val t = RemoteTrack(); fun p(at: Double, z: Double) = PodSample(at, 0.0, z, 0.0, 0.0, -30.0, 0, 10, false, false, -1.0, air = 1.0)
        t.push(p(1.0, 0.0), 1.0); t.push(p(1.1, -3.0), 1.1); t.push(p(1.05, 9.0), 1.12); assertEquals(2, t.size)
        assertEquals(-3.0 - 30 * .05, t.live(1.15)!!.z, .2); val far = t.live(9.0)!!.z; assertTrue("$far", far > -3.0 - 30 * (REMOTE_CARRY + .31)); assertEquals(far, t.live(20.0)!!.z, .01)
        // across the seam of the angle the short way
        val h = blend(p(0.0, 0.0).copy(heading = 3.1), p(1.0, 0.0).copy(heading = -3.1), .5).heading; assertTrue("$h", kotlin.math.abs(kotlin.math.abs(h) - Math.PI) < .01)
    }
}
