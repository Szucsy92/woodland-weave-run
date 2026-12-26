/*
 * Woodland Weave Run - OrbVoicesTest.kt
 * The hum of the orbs (audio/OrbVoices.kt): the Follow orb's, which does not climb with the speed as an engine does but follows it in a low, late arc (7.1.0); the own one softer with the speed, the others heard from their side and louder near;
 * six makes that differ, each a loop without a seam, with the same slow beat and equally loud.
 */
package com.woodlandweave.run

import com.woodlandweave.run.audio.OrbEar
import com.woodlandweave.run.audio.OrbVoices
import com.woodlandweave.run.audio.Pull
import com.woodlandweave.run.audio.VoiceCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

class OrbVoicesTest {
    @Test fun theOwnHumStepsBack() {
        var l = 9.0; for (i in 0..10) { val m = OrbEar.ownLevel(i / 10.0, false); assertTrue(m <= l); l = m }
        assertTrue(OrbEar.ownLevel(1.0, false) < OrbEar.ownLevel(0.0, false) * 0.5)
    }
    /** How strong [hz] is in [x]. */
    private fun tone(x: FloatArray, hz: Double, rate: Int): Double { var a = 0.0; var b = 0.0; for (i in x.indices) { val w = 2 * Math.PI * hz * i / rate; a += x[i] * Math.cos(w); b += x[i] * Math.sin(w) }; return sqrt(a * a + b * b) / x.size }
    /** By itself it hums the same tones, standing, racing or boosting: only [Pull] bends them. */
    @Test fun itHumsAtOnePitchHoweverFast() {
        val rate = 24000; val n = 480
        for (kind in 0 until OrbVoices.KINDS) {
            fun heard(k: Double, boost: Boolean): FloatArray { val v = OrbVoices(rate); v.set(arrayOf(OrbEar.own(kind, k, boost))); val out = FloatArray(rate * 2); val l = FloatArray(n); val r = FloatArray(n); repeat(100) { l.fill(0f); r.fill(0f); v.render(n, l, r) }
                for (c in 0 until out.size / n) { l.fill(0f); r.fill(0f); v.render(n, l, r); l.copyInto(out, c * n) }; return out }
            val rest = heard(0.0, false); val fast = heard(1.0, false); val boost = heard(1.4, true); val top = (20..300).sortedByDescending { tone(rest, it.toDouble(), rate) }.take(3)
            for (x in listOf(fast, boost)) assertEquals("make $kind", top.toSet(), (20..300).sortedByDescending { tone(x, it.toDouble(), rate) }.take(3).toSet())
        }
    }

    /** From a standstill to the top, along, and hard on the brake: up in one round arc and down in another, a few semitones, never a step. */
    @Test fun itFollowsTheSpeedInALowArc() {
        val p = Pull(); val dt = 1.0 / 60; var v = 0.0; var last = -1.0; var worst = 0.0; val heard = ArrayList<Double>(); val body = ArrayList<Double>()
        for (i in 0 until 720) { val t = i * dt; v = if (t < 4) 42 * (1 - Math.exp(-t / 1.1)) else if (t < 7) v else max(8.0, v - 22 * dt); p.step(v, 42.0, dt); val st = 12 * Math.log(p.pitch) / Math.log(2.0); if (last > -1) worst = max(worst, abs(st - heard.last())); last = st; heard += st; body += p.body }
        val rest = heard[0]; val top = heard.max(); val along = heard[410]; val end = heard.min()
        assertTrue("$rest $top $along $end", rest < -1 && top > along && along in 1.0..2.2 && top < 3.6 && end > -3.6 && heard[520] < along - 1.5); assertTrue("a step of $worst semitones", worst < .12)
        assertTrue("fuller while it pulls, softer as it slows", body[40] > 1.2 && abs(body[410] - 1) < .02 && body[480] < .85)
        // put somewhere else: no yelp
        val q = Pull(); repeat(100) { q.step(40.0, 42.0, dt) }; val a = q.pull; q.step(5.0, 42.0, dt); assertEquals(a, q.pull, .02)
    }
    /** The voice glides to its pitch: a bend makes no click. */
    @Test fun aBendDoesNotClick() {
        val rate = 44100; val n = 1024; val v = OrbVoices(rate); val l = FloatArray(n); val r = FloatArray(n); var last = 0f; var still = 0f; var bent = 0f
        for (k in 0 until 200) { l.fill(0f); r.fill(0f); v.set(arrayOf(VoiceCue(0, .6, .6, 1500.0, if (k < 100) 1.0 else if (k % 20 < 10) 1.25 else .85))); v.render(n, l, r); for (x in l) { if (k in 50..99) still = max(still, abs(x - last)) else if (k >= 100) bent = max(bent, abs(x - last)); last = x } }
        assertTrue("$still $bent", bent < still * 1.5f)
    }

    @Test fun theOthersAreHeardWhereTheyAre() {
        val right = OrbEar.other(1, 8.0, 0.0, 0.0, 0.8, false)!!; assertTrue(right.right > right.left * 2)
        val left = OrbEar.other(1, -8.0, 0.0, 0.0, 0.8, false)!!; assertTrue(left.left > left.right * 2)
        val near = OrbEar.other(1, 0.0, 6.0, 0.0, 0.8, false)!!; val far = OrbEar.other(1, 0.0, 60.0, 0.0, 0.8, false)!!; assertTrue(near.left > far.left * 4)
        assertTrue("duller behind", OrbEar.other(1, 0.0, -10.0, 0.0, 0.8, false)!!.cut < OrbEar.other(1, 0.0, 10.0, 0.0, 0.8, false)!!.cut)
        assertNull(OrbEar.other(1, 0.0, 200.0, 0.0, 0.8, false))
    }

    @Test fun sixMakesEachALoopWithoutASeam() {
        val rate = 24000
        for (k in 0 until OrbVoices.KINDS) {
            val t = OrbVoices.table(k, rate); var step = 0f; for (i in 1 until t.size - 1) step = max(step, abs(t[i] - t[i - 1]))
            assertTrue("a click at the seam", abs(t[t.size - 1] - t[t.size - 2]) <= step * 1.05f)
            for (j in 0 until k) { val u = OrbVoices.table(j, rate); var ab = 0.0; var aa = 0.0; var bb = 0.0; for (i in t.indices) { ab += t[i] * u[i]; aa += t[i] * t[i]; bb += u[i] * u[i] }; assertTrue("makes $j and $k are alike", abs(ab) / sqrt(aa * bb) < 0.8) }
        }
    }

    /** Every one of them beats twice a second and is about as loud as the others. */
    @Test fun theyAllHumAlike() {
        val rate = 24000; val loud = ArrayList<Double>()
        for (k in 0 until OrbVoices.KINDS) { val t = OrbVoices.table(k, rate); val x = FloatArray(rate * 2) { t[it] }; loud += sqrt(x.sumOf { (it * it).toDouble() } / x.size)
            val low = (10..120).maxByOrNull { val h = it / 2.0; tone(x, h, rate) + tone(x, h + 2, rate) - 1.5 * abs(tone(x, h, rate) - tone(x, h + 2, rate)) }!! / 2.0; assertTrue("make $k: no beat of two at $low", low in 25.0..60.0 && tone(x, low, rate) > .02 && tone(x, low + 2, rate) > .02) }
        assertTrue("$loud", loud.max() < loud.min() * 2)
    }

    @Test fun aVoiceComesAndGoesSoftly() {
        val v = OrbVoices(24000); val n = 480; val l = FloatArray(n); val r = FloatArray(n)
        v.set(arrayOf(VoiceCue(0, 0.5, 0.5, 2500.0))); var peak = 0f; repeat(60) { l.fill(0f); r.fill(0f); v.render(n, l, r); for (x in l) peak = max(peak, abs(x)) }
        assertTrue("it is heard: $peak", peak > 300f); assertTrue("and does not clip: $peak", peak < 20000f)
        v.set(arrayOf(null)); repeat(120) { l.fill(0f); r.fill(0f); v.render(n, l, r) }
        assertTrue(v.silent); assertEquals(0.0, v.level(0), 1e-3)
    }
}
