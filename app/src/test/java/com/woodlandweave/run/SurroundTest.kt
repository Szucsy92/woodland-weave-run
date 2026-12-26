/*
 * Woodland Weave Run - SurroundTest.kt
 * What the place sounds like (7.0.0): the falls and the lava louder as they come and softer behind, from their side; the pipe's ring; the water over the ear; and nothing that clicks.
 */
package com.woodlandweave.run

import com.woodlandweave.run.audio.*
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SurroundTest {
    private val n = 1024; private val rate = 44100
    private fun loud(x: FloatArray) = sqrt(x.sumOf { (it * it).toDouble() } / x.size)
    private fun run(s: Surround, a: Around, chunks: Int, tone: (Int) -> Float = { 0f }, effects: Boolean = true): Pair<FloatArray, FloatArray> {
        val l = FloatArray(n * chunks); val r = FloatArray(n * chunks); val cl = FloatArray(n); val cr = FloatArray(n)
        for (k in 0 until chunks) { for (i in 0 until n) { cl[i] = tone(k * n + i); cr[i] = cl[i] }; s.set(a); s.process(cl, cr, n, effects); cl.copyInto(l, k * n); cr.copyInto(r, k * n) }; return l to r
    }
    private fun hz(f: Double, g: Float = 8000f): (Int) -> Float = { (g * sin(2 * PI * f * it / rate)).toFloat() }
    private fun tail(x: FloatArray) = x.copyOfRange(x.size * 2 / 3, x.size)

    @Test fun nothingIsTouchedWhereNothingIs() { val s = Surround(rate); val t = hz(440.0); val (l, r) = run(s, Around.NONE, 4, t); for (i in l.indices) { assertEquals(t(i), l[i], 0f); assertEquals(t(i), r[i], 0f) }; assertTrue(s.idle) }

    @Test fun aFallIsLouderTheNearerAndFromItsSide() {
        fun at(v: Float, p: Float) = run(Surround(rate), Around(fall = v, fallPan = p), 60).let { loud(tail(it.first)) to loud(tail(it.second)) }
        val far = at(.1f, 0f); val half = at(.5f, 0f); val here = at(1f, 0f); assertTrue("$far $half $here", far.first > 20 && half.first > far.first * 3 && here.first > half.first * 1.6 && here.first < 9000)
        val left = at(.3f, -1f); assertTrue("$left", left.first > left.second * 2.5); assertEquals(0.0, loud(run(Surround(rate), Around(fall = 1f, lava = 1f), 8, effects = false).first), 0.0)
    }

    @Test fun lavaIsDeep() {
        val (l, _) = run(Surround(rate), Around(lava = 1f), 260); val x = tail(l); assertTrue("${loud(x)}", loud(x) in 900.0..8000.0); assertTrue(x.maxOf { abs(it) } < 32767f)
        var lp = 0f; val a = 1 - exp(-2 * PI.toFloat() * 500 / rate); val low = FloatArray(x.size) { lp += a * (x[it] - lp); lp }; assertTrue("most of it below 500 Hz", loud(low) > .8 * loud(x))
    }

    @Test fun underWaterTheHighsGoAndTheyComeBack() {
        val s = Surround(rate); val t = hz(3000.0); val dull = loud(tail(run(s, Around(under = 1f), 60, t, false).first)); assertTrue("$dull", dull < .03 * loud(FloatArray(8192) { t(it) }))
        val deep = loud(tail(run(Surround(rate), Around(under = 1f), 60, hz(100.0), false).first)); assertTrue("$deep", deep > .7 * 8000 / sqrt(2.0))
        val back = loud(tail(run(s, Around.NONE, 120, t, false).first)); assertEquals(8000 / sqrt(2.0), back, 200.0)
    }

    /** A cave: only just to be heard. */
    @Test fun aCaveDullsHardlyAnything() {
        fun at(a: Around, f: Double): Double { return loud(tail(run(Surround(rate), a, 90, hz(f), false).first)) }
        val low = at(Around(cave = 1f), 300.0) / at(Around.NONE, 300.0); val high = at(Around(cave = 1f), 4000.0) / at(Around.NONE, 4000.0)
        assertTrue("$low", low in 0.85..1.15); assertTrue("$high", high in .40.. .85)
        val s = Surround(rate); run(s, Around(cave = 1f), 60, hz(300.0)); val ring = loud(run(s, Around.NONE, 8).first); val p = Surround(rate); run(p, Around(pipe = 1f), 60, hz(300.0)); val pipe = loud(run(p, Around.NONE, 8).first); assertTrue("$ring $pipe", ring > 20 && ring < pipe * .3)
    }

    @Test fun thePipeRingsAndDiesAway() {
        val s = Surround(rate); run(s, Around(pipe = 1f), 60, hz(300.0)); val after = run(s, Around.NONE, 300).first; val early = loud(after.copyOfRange(0, 8000)); val late = loud(after.copyOfRange(after.size - 8000, after.size))
        assertTrue("$early $late", early > 300 && late < 3.0); assertTrue(s.idle)
    }

    /** The music goes through a pipe and a cave as if there were none, clear and dry; under water it is dull with all the rest. */
    @Test fun noPipeAndNoCaveTouchesTheMusic() {
        fun heard(a: Around, f: Double): FloatArray { val s = Surround(rate); val out = FloatArray(n * 60); val m = hz(f); val l = FloatArray(n); val r = FloatArray(n); val x = FloatArray(n)
            for (k in 0 until 60) { l.fill(0f); r.fill(0f); for (i in 0 until n) x[i] = m(k * n + i); s.set(a); s.process(l, r, n, false, x, x); l.copyInto(out, k * n) }; return out }
        for (f in listOf(200.0, 3000.0, 9000.0)) { val m = hz(f); for (a in listOf(Around.NONE, Around(pipe = 1f), Around(cave = 1f), Around(pipe = 1f, cave = 1f))) { val h = heard(a, f); for (i in h.indices step 7) assertEquals(m(i), h[i], .01f) } }
        assertTrue(loud(tail(heard(Around(under = 1f), 3000.0))) < .05 * 8000)
        // and what is not music still rings
        val s = Surround(rate); val none = FloatArray(n); val l = FloatArray(n); val r = FloatArray(n); val t = hz(300.0); for (k in 0 until 60) { for (i in 0 until n) { l[i] = t(k * n + i); r[i] = l[i] }; s.set(Around(pipe = 1f)); s.process(l, r, n, true, none, none) }
        l.fill(0f); r.fill(0f); s.set(Around.NONE); s.process(l, r, n, true, none, none); assertTrue(loud(l) > 200)
    }

    /** A fall is a weight of water: most of what one hears of it lies low, also right in it. */
    @Test fun aFallIsDeep() {
        for (v in listOf(.2f, .6f, 1f)) { val x = tail(run(Surround(rate), Around(fall = v), 120).first); var a = 0f; var b = 0f; val p = 1 - exp(-2 * PI.toFloat() * 700 / rate); val low = FloatArray(x.size) { a += p * (x[it] - a); b += p * (a - b); b }; assertTrue("$v: ${loud(low) / loud(x)}", loud(low) > .75 * loud(x)) }
    }

    @Test fun nothingClicks() {
        // a steady tone while everything comes and goes: from one sample to the next it never steps farther than the tone's own slope and the noise of the place
        val s = Surround(rate); val t = hz(200.0, 12000f); var worst = 0f; var last = 0f; val cl = FloatArray(n); val cr = FloatArray(n)
        for (k in 0 until 300) { val on = (k / 25) % 2 == 0; for (i in 0 until n) { cl[i] = t(k * n + i); cr[i] = cl[i] }; s.set(if (on) Around(pipe = if (k % 100 < 50) 1f else 0f, under = if (k % 150 < 75) 1f else 0f, slow = 1f) else Around.NONE); s.process(cl, cr, n, false); for (v in cl) { if (k > 0) worst = max(worst, abs(v - last)); last = v } }
        assertTrue("$worst", worst < 1400f)
    }

    @Test fun divingAndComingUpAreShortAndQuiet() { for (d in listOf(Surround.dive(rate), Surround.rise(rate))) { val top = d.maxOf { abs(it.toInt()) }; assertTrue("$top", top in 1500..16000); assertTrue(d.size < rate * 1.4); assertTrue("ends in silence", d.takeLast(200).all { abs(it.toInt()) < 60 }); assertTrue(abs(d[0].toInt()) < 400) } }

    /** Along every course: where there are falls they are heard coming, at their loudest as one goes through, and going; and lava only where there is some. */
    @Test fun theCoursesAreHeard() {
        var falls = 0
        for (c in CourseCatalog.specs.indices) { RaceTrack.select(c); val w = RaceTrack.world; val q = Surroundings(); val l = w.main; val e = V3(); val right = V3()
            var lava = 0.0; val top = DoubleArray(w.placed.falls.size)
            for (i in 0 until l.n step 2) { l.point(i, 0.0, 1.0, e); l.right(i, right); q.course(w, e.x, e.y, e.z, right.x, right.z); assertTrue(q.fall in 0.0..1.0 && q.lava in 0.0..1.0 && abs(q.fallSide) <= 1 && abs(q.lavaSide) <= 1); lava = max(lava, q.lava)
                for ((k, f) in w.placed.falls.withIndex()) if (hypot(e.x - f.x, e.z - f.z) < 4 && e.y in f.y - 1.0..f.top) top[k] = max(top[k], q.fall) }
            for (v in top) { assertTrue("${w.spec.name} $v", v > .7); falls++ }; assertEquals(w.spec.name, w.lava != null, lava > .3)
        }
        assertTrue(falls >= 8)
    }

    @Test fun theWildsAreHeard() {
        val q = Surroundings(); val r = Volcano.RIM - 6; Footing.forest(Volcano.X + r, Volcano.Z); q.wilds(Volcano.X + Volcano.RIM - 4, 40.0, Volcano.Z, 1.0, 0.0); assertTrue("by the crater ${q.lava}", q.lava > .5)
        val p = Wilds.ponds.first { it.rim.isNotEmpty() }; val e = p.rim[p.rim.size / 2]; Footing.forest(e[0], e[1]); q.wilds(e[0], p.level - 1.0, e[1], 1.0, 0.0); assertTrue("under", q.under); q.wilds(e[0], p.level + 1.0, e[1], 1.0, 0.0); assertFalse("over", q.under); Footing.none()
    }
}
