/*
 * Woodland Weave Run - AutoTuneTest.kt
 * The game sets itself to the phone (gl/AutoTune.kt): made-up phones, strong to very weak, hot, busy and uneven ones, play for half an hour each.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.AutoTune
import com.woodlandweave.run.gl.Beat
import com.woodlandweave.run.gl.Phone as Gpu
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class AutoTuneTest {
    /** [gpu], [cpu]: s a picture takes at the full look; [odd]: how often something else in the phone holds one up; [hot]: how much slower it is after so long; [hz]: the screen's beat (by the pace asked for). */
    private class Phone(val gpu: Double, val cpu: Double = .006, val odd: Double = 0.0, val hot: (Double) -> Double = { 1.0 }, val hz: (Int) -> Double = { 60.0 })
    private class Minute(var late: Int = 0, var n: Int = 0, var changes: Int = 0, var seen: Int = 0)

    /**
     * Runs of [long] s with [between] s between them: a panel stands before the still world then (held at 30 after 3 s, when there is nothing to be tried behind it). A run asks for more in one place than in another. Only what
     * he sees counts as late. [look]: s in which a try may begin there. The beats go through [Beat], as in the game.
     */
    private fun play(p: Phone, a: AutoTune, mins: Int, seed: Long = 1, long: Double = 70.0, between: Double = 9.0, look: Double = 99.0): List<Minute> {
        val r = Random(seed); val beat = Beat(); val out = List(mins) { Minute() }; var t = 0.0; var free = 0.0; var d0 = 0.0; var d1 = 0.0; var pending = -1.0; var last = -1.0; var stall = 0.0; var due = 1.0 / 60
        while (t < mins * 60) {
            val u = t % (long + between); val running = u >= between; val panel = !running && u > .4 && t > between && (a.looking || u < .4 + look); val still = !running && u > min(3.0, between * .5) && !a.learning && !a.curious; val v = 1 / p.hz(a.rate); t += v
            beat.target = if (still) 33_333_333L else 1_000_000_000L / a.rate
            if (beat.tick((t * 1e9).toLong())) pending = t
            if (pending < 0 || free >= t + v) continue
            val at = max(free, pending); val gap = if (last < 0) due else pending - last; last = pending; pending = -1.0
            val m = out[min(mins - 1, (t / 60).toInt())]; if (!still && !panel) { m.n++; if (gap > due * 1.45) m.late++ }
            if (a.picture(gap, due, running, !still, panel)) { m.changes++; stall = .06; if (running) m.seen++ }; due = beat.stands / 1e9
            val g = p.gpu * AutoTune.cost(a.step) * (1 + .16 * sin(t / 7) + .10 * sin(t / 2.3 + 1)) * p.hot(t) * (1 + .05 * r.nextGaussian())
            val sub = at + p.cpu * (1 + .06 * r.nextGaussian()) + (if (r.nextDouble() < p.odd) .012 + .02 * r.nextDouble() else 0.0) + stall; stall = 0.0
            val end = max(sub, d1) + g; free = max(sub, d0); d0 = d1; d1 = end
        }
        return out
    }
    private fun late(o: List<Minute>, a: Int, b: Int) = o.subList(a, b).let { q -> q.sumOf { it.late } / max(1, q.sumOf { it.n }).toDouble() }

    @Test fun aStrongPhoneIsLeftAlone() {
        for (p in listOf(Phone(.006), Phone(.012), Phone(.006, odd = .004), Phone(.007, odd = .12))) { val a = AutoTune(1.5f); val o = play(p, a, 40); assertEquals("changes", 0, o.sumOf { it.changes }); assertFalse(a.eased); assertEquals(60, a.rate) }
    }

    @Test fun aWeakOneIsSmoothWithinTheFirstMinuteAndStaysSo() {
        for (ms in listOf(16, 18, 20, 23, 28, 35, 45, 60, 90)) for (seed in 1L..3L) {
            val a = AutoTune(1.5f); val o = play(Phone(ms / 1000.0), a, 40, seed)
            assertTrue("$ms ms: ${late(o, 1, 5)} late in minutes 2-5", late(o, 1, 5) < .045); assertTrue("$ms ms: ${late(o, 5, 40)} late after", late(o, 5, 40) < .02)
            assertTrue("$ms ms: it does not settle: ${o.subList(10, 40).sumOf { it.seen }} changes he saw", o.subList(10, 40).sumOf { it.seen } <= 8); assertTrue(a.eased)
            assertEquals("$ms ms", if (ms < 70) 60 else 30, a.rate)
        }
    }

    @Test fun cleanRunningEarnsATryThatNobodySees() {
        val m = AutoTune.Memory(at60 = 5); val a = AutoTune(1.5f, false, m); val before = a.step
        repeat(60 * 60) { a.picture(1 / 60.0, 1 / 60.0, true) }
        assertSame("nothing is given back during a run", before, a.step); assertTrue(a.curious)
        a.picture(1 / 60.0, 1 / 60.0, false, true, true); assertTrue(a.looking); assertTrue(AutoTune.cost(a.step) > AutoTune.cost(before))
        // he goes on before it is decided: with what the last run had
        a.picture(1 / 60.0, 1 / 60.0, true); assertSame(before, a.step); assertFalse(a.looking)
    }

    /** The step that failed out of sight is known from then on: the next one tried lies between it and the one that holds, and the run never sees any of it. */
    @Test fun aTryThatFailsOutOfSightIsNeverSeen() {
        val m = AutoTune.Memory(at60 = 9); val a = AutoTune(1.5f, false, m); val tried = ArrayList<Int>(); fun at() = a.steps.indexOf(a.step)
        repeat(20 * 60) { a.picture(1 / 60.0, 1 / 60.0, true) }
        repeat(60 * 15) { val late = at() < 6; if (a.picture(if (late) .025 else 1 / 60.0, 1 / 60.0, false, true, true)) tried += at() }
        assertEquals("$tried", listOf(4, 9, 6, 5, 6, 8), tried); assertEquals("the best that failed", 5, m.no60); assertFalse(a.curious)   // (the last one: a run asks for more than a still world)
        a.picture(1 / 60.0, 1 / 60.0, true); assertEquals(8, at()); assertEquals(AutoTune.WAIT, m.wait, 0.0)
        // what held there is asked in a run after a while, and the one that failed last of all
        repeat(60 * 50) { a.picture(1 / 60.0, 1 / 60.0, true) }; a.picture(1 / 60.0, 1 / 60.0, false, true, true); assertEquals(7, at())
    }

    /** An A34 (8.7.0): pushed to the foot of the ladder while the world was loading, it stayed there for good, at an even 60 and with room to spare. */
    @Test fun theFootIsLeftAfterTheFirstRun() {
        for (ms in listOf(28, 32, 36, 40)) for (seed in 1L..3L) {
            val m = AutoTune.Memory(at60 = 11); val a = AutoTune(1.5f, false, m); val o = play(Phone(ms / 1000.0, .008), a, 2, seed, 40.0, 7.0)
            assertTrue("$ms ms: ${a.step.density} ${a.step.lite}", a.step.density >= .7f && (ms > 36 || a.step.lite <= 3)); assertTrue("${late(o, 0, 2)}", late(o, 0, 2) < .06)
        }
    }

    /** A race after a race: only the film before each start hides anything, long enough for one try. What was found so far is kept from start to start. */
    @Test fun oneTryAStartIsEnough() {
        for (ms in listOf(26, 34, 40)) for (seed in 1L..3L) {
            val a = AutoTune(1.5f, false, AutoTune.Memory(at60 = 11)); val o = play(Phone(ms / 1000.0, .008), a, 12, seed, 60.0, 3.0, .9); assertTrue("$ms ms: ${late(o, 0, 12)}", late(o, 0, 12) < .015); assertTrue("$ms ms: ${o.sumOf { it.seen }}", o.sumOf { it.seen } <= 6)
            val fits = a.steps.first { AutoTune.cost(it) * ms * 1.26 < 16.7 }; assertTrue("$ms ms: ${a.step.density} ${a.step.lite}", a.steps.indexOf(a.step) <= a.steps.indexOf(fits) + 1)
        }
    }

    /** Short runs, short pauses between them: it finds its step all the same, and seldom does he see it look for it. */
    @Test fun shortRunsAreEnough() {
        for (ms in listOf(20, 28, 36, 45)) for (seed in 1L..3L) {
            val a = AutoTune(1.5f); a.expect(true); val o = play(Phone(ms / 1000.0, .008), a, 30, seed, 25.0, 4.0)
            assertTrue("$ms ms: ${late(o, 0, 3)}", late(o, 0, 3) < .06); assertTrue("$ms ms: ${late(o, 3, 30)}", late(o, 3, 30) < .02); assertTrue("$ms ms: ${o.sumOf { it.seen }} changes he saw", o.sumOf { it.seen } <= 10)
            val fits = a.steps.first { AutoTune.cost(it) * ms * 1.26 < 16.7 }; assertTrue("$ms ms: ${a.step.density} ${a.step.lite}, it could hold ${fits.density} ${fits.lite}", a.steps.indexOf(a.step) <= a.steps.indexOf(fits) + 1)
        }
    }

    /** Right after an update the phone has not compiled the code yet: the thread itself is late, and no smaller picture would help it. */
    @Test fun aSlowThreadSaysNothingOfThePicture() {
        val a = AutoTune(1.5f); repeat(60 * 20) { a.picture(.030, 1 / 60.0, true, true, false, true) }; assertFalse(a.eased)
        val b = AutoTune(1.5f); repeat(60 * 20) { b.picture(.030, 1 / 60.0, true) }; assertTrue(b.eased)
        // (a thread that is always too slow gets its even 30 in the end)
        repeat(60 * 90) { a.picture(.030, 1 / 60.0, true, true, false, true) }; assertTrue(a.eased)
    }

    @Test fun aPhoneFoundAt120IsRememberedToo() {
        val m = AutoTune.Memory(); val a = AutoTune(1.5f, false, m); a.allow120 = true
        repeat(120 * 12) { a.picture(1 / 120.0, 1 / 120.0, true) }
        assertEquals(120, a.rate)
        assertTrue("the level is saved", m.at60 >= 0 && a.dirty)
    }

    @Test fun theNextStartBeginsWhereItWas() {
        val m = AutoTune.Memory(); play(Phone(.045), AutoTune(1.5f, false, m), 10); assertTrue(m.at60 > 3); val a = AutoTune(1.5f, false, m); val o = play(Phone(.045), a, 3); assertTrue("${late(o, 0, 1)}", late(o, 0, 1) < .02)
        val n = AutoTune.Memory(); play(Phone(.09), AutoTune(1.5f, false, n), 10); assertTrue(n.held30); assertEquals(30, AutoTune(1.5f, false, n).rate)
    }

    @Test fun theVeryFirstStartFindsItInTheMenu() { val a = AutoTune(1.5f); assertTrue(a.learning); var i = 0; while (a.learning && i++ < 2000) a.picture(1 / 60.0, 1 / 60.0, false); assertTrue("$i", i in 200..600); assertFalse(AutoTune(1.5f, false, AutoTune.Memory(at60 = 0)).learning) }

    @Test fun whatEasingDoesNotHelpKeepsItsPicture() {
        val a = AutoTune(1.5f); val o = play(Phone(.008, cpu = .024), a, 20); assertEquals(30, a.rate); assertEquals("the full picture at an even 30", 0, a.step.lite); assertEquals(1.5f, a.step.density, .01f); assertTrue(late(o, 2, 20) < .02)
    }

    @Test fun aHotPhoneIsEasedAndGetsItAllBack() {
        val a = AutoTune(1.5f); val o = play(Phone(.013, hot = { if (it in 600.0..1500.0) 1.6 else 1.0 }), a, 70); assertEquals(0, o.subList(0, 9).sumOf { it.changes }); assertTrue(late(o, 11, 24) < .02); assertFalse("${a.step.density} ${a.step.lite}", a.eased)
    }

    @Test fun oneHundredAndTwentyOnlyWhereItHolds() {
        val hz: (Int) -> Double = { 120.0 }
        val strong = AutoTune(1.5f).also { it.allow120 = true }; play(Phone(.005, .003, hz = hz), strong, 10); assertEquals(120, strong.rate); assertFalse(strong.eased)
        val fair = AutoTune(1.5f).also { it.allow120 = true }; val o = play(Phone(.012, .004, hz = hz), fair, 10); assertEquals("an even 60", 60, fair.rate); assertFalse(fair.eased); assertTrue(late(o, 1, 10) < .01)
        val weak = AutoTune(1.5f).also { it.allow120 = true }; val w = play(Phone(.030, hz = hz), weak, 20); assertEquals(60, weak.rate); assertTrue(weak.eased); assertTrue("${late(w, 2, 20)}", late(w, 2, 20) < .03)
        val off = AutoTune(1.5f); play(Phone(.005, .003, hz = hz), off, 5); assertEquals(60, off.rate)
    }

    @Test fun oneHitchSaysNothing() { val a = AutoTune(1.5f); repeat(600) { a.picture(1 / 60.0, 1 / 60.0, true) }; for (k in 0 until 40) { a.picture(.3, 1 / 60.0, true); repeat(120) { a.picture(1 / 60.0, 1 / 60.0, true) } }; assertFalse(a.eased) }

    /** No panel ever stands before the world (a race after a race): then what is long due is tried in the run, a single step. */
    @Test fun withoutAnyTimeOutOfSightItGoesStepByStep() {
        val m = AutoTune.Memory(at60 = 9); val a = AutoTune(1.5f, false, m); fun at() = a.steps.indexOf(a.step)
        repeat(60 * 75) { a.picture(1 / 60.0, 1 / 60.0, true) }; assertEquals(9, at()); a.picture(1 / 60.0, 1 / 60.0, false, false); a.picture(1 / 60.0, 1 / 60.0, true); assertEquals(8, at()); assertFalse(a.looking)
        var i = 0; while (!a.picture(.05, 1 / 60.0, true) && i++ < 600) {}
        assertEquals(9, at()); assertEquals(8, m.no60)
    }

    /** 8.5.0: held at 30, the full pace is tried before a finer picture, and that it had climbed a step at 30 does not make it wait anew. */
    @Test fun atThirtyTheFullPaceComesFirst() {
        val m = AutoTune.Memory(at60 = 8, at30 = 6, held30 = true); val a = AutoTune(1.5f, false, m); assertEquals(30, a.rate)
        repeat(30 * 50) { a.picture(1 / 30.0, 1 / 30.0, true) }; assertEquals("nothing during a run", 30, a.rate)
        a.picture(1 / 30.0, 1 / 30.0, false, true, true); assertEquals(60, a.rate); assertSame("with something in hand", a.steps[6], a.step)
        repeat(60 * 4) { a.picture(1 / 60.0, 1 / 60.0, false, true, true) }; assertEquals(60, a.rate); assertTrue("and then the picture", AutoTune.cost(a.step) > AutoTune.cost(a.steps[8]))
        // one that cannot hold it goes back to its 30 at once, with the picture it had there, and waits longer
        val n = AutoTune.Memory(at60 = 11, at30 = 6, held30 = true); val b = AutoTune(1.5f, false, n)
        repeat(30 * 50) { b.picture(1 / 30.0, 1 / 30.0, true) }; b.picture(1 / 30.0, 1 / 30.0, false, true, true); assertEquals(60, b.rate)
        var i = 0; while (b.rate == 60 && i++ < 200) b.picture(1 / 40.0, 1 / 60.0, false, true, true)
        assertEquals(30, b.rate); assertSame(b.steps[6], b.step); assertEquals(AutoTune.WAIT_RATE * 2, n.waitRate, 0.0)
    }

    /** A Galaxy A35 (8.8.1): nine minutes at the foot with next to nothing late, then a heavier place. */
    @Test fun oneHeavyPlaceDoesNotCostThePace() {
        val a = AutoTune(1.5f, false, AutoTune.Memory(at60 = 99)); val d = 1 / 60.0; repeat(60 * 90) { a.picture(d, d, true) }; assertEquals(60, a.rate); assertEquals(a.steps.last().density, a.step.density, 0f)
        var t = 0.0; while (t < 20) { a.picture(1 / 40.0, d, true); t += 1 / 40.0 }; assertEquals("twenty seconds of trouble", 60, a.rate)
        while (t < 120) { a.picture(1 / 40.0, d, true); t += 1 / 40.0 }; assertEquals("but not for good", 30, a.rate)
    }

    /** The smooth edges are the last thing to go: without them the enlarging (Shaders.enlarge) has only stairs to work with. */
    @Test fun theEdgesStaySmoothAlmostToTheFoot() { val s = AutoTune(1.5f).steps; assertTrue(s.count { it.lite >= 4 } <= 3); assertTrue(s.last { it.lite < 4 }.density <= .7f) }

    @Test fun aMiddlingPhoneBeginsInTheMiddleOfTheLadder() {
        for (g in listOf("Mali-G68 MC4", "Mali-G57 MC2", "Mali-T860", "Mali-G76 MC4", "Adreno (TM) 619", "Adreno (TM) 506", "Adreno (TM) 710", "PowerVR B-Series BXM-8-256", "Samsung Xclipse 540", "ANGLE (ARM, Mali-G68 MC4, OpenGL ES 3.2)")) assertTrue(g, Gpu.modest(g))
        for (g in listOf("ANGLE ((Samsung Xclipse 960) on Vulkan 1.4.304)", "Adreno (TM) 750", "Adreno (TM) 830", "Adreno (TM) 660", "Mali-G78 MP20", "Mali-G715 MC11", "Immortalis-G720 MC12", "Mali-G710 MC10", "stub", null)) assertFalse("$g", Gpu.modest(g))
        val a = AutoTune(1.5f); a.expect(true); assertEquals(1.0f, a.step.density, 0f); assertEquals(2, a.step.lite)
        val b = AutoTune(1.5f); b.expect(false); assertFalse(b.eased)
        val c = AutoTune(1.5f, false, AutoTune.Memory(at60 = 1)); c.expect(true); assertSame("what is known counts", c.steps[1], c.step)
    }

    @Test fun everyStepIsLessWork() { for (top in listOf(1.5f, 1.2f, 1.0f, .75f)) { val s = AutoTune(top).steps; for (i in 1 until s.size) { assertTrue(AutoTune.cost(s[i]) < AutoTune.cost(s[i - 1])); assertTrue(s[i].density <= s[i - 1].density && s[i].lite >= s[i - 1].lite) }; assertEquals(top, s[0].density, 0f); assertEquals(0, s[0].lite) } }
}
