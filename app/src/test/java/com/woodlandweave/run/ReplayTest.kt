/*
 * Woodland Weave Run - ReplayTest.kt
 * The tape of a race (sim/Tape.kt), what is cut from it, the eyes that see it again (sim/Replay.kt), and a run as a ghost (sim/Ghost.kt): packed, sent, unpacked and driven again.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

class ReplayTest {
    private class Raced(val s: Simulation, val tape: RaceTape)
    private fun race(c: Int): Raced {
        val s = Simulation(); s.trackId = c; s.raceField = aiField(3, Difficulty.NORMAL); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); val tape = RaceTape(c, RaceTrack.laps); s.race.countdown = 1.5; s.throttle = true; var n = 0
        while (s.phase == Phase.RUNNING && n++ < 60 * 400) { if (n % 600 == 0) s.race.fire(); stepSimulation(s, lineSteer(s, .1, 16.0, 2.4), 1.0 / 60); tape.note(s, "Me", 0) }
        return Raced(s, tape)
    }
    @Test fun everyCourseIsSeenAgain() {
        for (c in 0 until CourseCatalog.count) {
            val q = race(c); val name = RaceTrack.world.spec.name; assertTrue("$name: not over the line", q.s.race.finished); val best = q.tape.best(); assertTrue("$name: ${best.size} scenes", best.size >= 3); assertEquals(Moment.FINISH, best.last().kind)
            for (k in 1 until best.size) assertTrue(best[k].from >= best[k - 1].to); assertEquals(RaceTrack.laps, q.tape.lapScenes().size)
            println("$name (${q.tape.pods[0].n} states, ${"%.0f".format(q.tape.to)} s): " + best.joinToString { "${it.kind} ${it.at.toInt()}" })
            val w = RaceTrack.world; val hit = Touch(); val work = Collision.Work()
            for ((scenes, slow) in listOf(best to true, q.tape.lapScenes() to false)) {
                val near = HashMap<Long, ArrayList<Tree>>(); for (p in w.placed.plants) near.getOrPut((kotlin.math.floor(p.x / 24).toLong() shl 32) xor (kotlin.math.floor(p.z / 24).toLong() and 0xffffffffL)) { ArrayList() }.add(Tree(p.x, p.z, p.scale, "t"))
                val r = Replay(q.tape, w, scenes, slow, false, { x, z -> val o = ArrayList<Tree>(); for (i in -1..1) for (j in -1..1) near[((kotlin.math.floor(x / 24).toLong() + i) shl 32) xor ((kotlin.math.floor(z / 24).toLong() + j) and 0xffffffffL)]?.let { o += it }; o })
                val was = V3(); var cut = -1; var n = 0; var blind = 0; var worst = 0.0; val cams = HashMap<ActionCam, Int>(); var bad = ""; var far = 0
                while (!r.over && n++ < 60 * 400) {
                    r.step(1.0 / 60); val p = q.tape.pods[0].at(r.t)!!; if (r.over) break
                    val d = V3(r.eye.x - was.x, r.eye.y - was.y, r.eye.z - was.z).len(); if (cut == r.cuts && d > worst) { worst = d; bad = "${r.cam} at ${"%.1f".format(r.t)} ${w.route.lines[p.line].way[p.spot]}" }; cut = r.cuts; was.set(r.eye); cams[r.cam] = (cams[r.cam] ?: 0) + 1
                    assertTrue("$name: no eye", r.eye.x.isFinite() && r.fov in 20.0..110.0); if (w.collision.sweep(p.x, p.y + ORB_R, p.z, r.eye.x, r.eye.y, r.eye.z, .1, hit, work) < .97) blind++; if (hypot(p.x - r.eye.x, p.z - r.eye.z) > 75) far++
                }
                println("   ${if (slow) "best" else "whole"}: ${n / 60} s, cuts ${r.cuts}, unseen ${100 * blind / n}, far ${100 * far / n} in 100, fastest ${"%.2f".format(worst)} m a frame ($bad), $cams")
                assertTrue("$name: over", r.over || n >= 60 * 400); assertTrue("$name: hidden $blind of $n", blind < n * .06); assertTrue("$name: a jump of $worst ($bad)", worst < 4.0); assertTrue("$name: eyes $cams", cams.size >= 4)
            }
        }
    }
    @Test fun aRunIsPackedAndDrivenAgain() {
        for (c in intArrayOf(0, 6)) {
            val q = race(c); val g = Ghost.of(q.tape, 1, "Anna", 2, 77)!!; assertEquals(q.s.race.finishTime, g.time, .002); val b = g.pack(); println("${RaceTrack.name}: ${b.size} bytes for ${"%.0f".format(g.time)} s"); assertTrue(b.size < 60_000)
            val h = Ghost.unpack(b, CourseCatalog.count)!!; assertEquals("Anna", h.name); assertEquals(2, h.colour); assertEquals(g.timeMs, h.timeMs); assertEquals(77L, h.at)
            val rv = Rival(RivalSpec("g", "g", RivalKind.GHOST, 1, 1)); val off = ArrayList<Double>(); var t = 0.0; var arc = 0.0
            while (t < g.time) { ghostAt(rv, h, t); val p = q.tape.pods[0].at(t)!!; off += hypot(p.x - rv.x, p.z - rv.z) + abs(p.y - rv.race.y); arc = max(arc, rv.race.progress()); t += .037 }
            off.sort(); println("   off its way: middle %.3f m, 99%% %.2f m".format(off[off.size / 2], off[off.size * 99 / 100])); assertTrue(off[off.size / 2] < .05); assertTrue(off[off.size * 99 / 100] < .8); assertTrue("$arc of ${RaceTrack.total}", arc > RaceTrack.total * .97)
            ghostAt(rv, h, g.time + .1); assertTrue(rv.race.finished); val tape = h.tape(); assertTrue(tape.any); assertEquals(RaceTrack.laps, tape.lapScenes().size); assertTrue(Replay(tape, RaceTrack.world, tape.lapScenes(), false, false).also { it.step(.1) }.eye.x.isFinite())
            assertNull(Ghost.unpack(b.copyOf(b.size / 2), 8)); assertNull(Ghost.unpack(ByteArray(40), 8)); assertNull(Ghost.unpack(b, c)); assertNotNull(h)
        }
    }
}
