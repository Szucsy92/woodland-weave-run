/*
 * Woodland Weave Run - SmoothTest.kt
 * What keeps the picture even (5.9.0): the time step of a frame (gl/FramePace.kt), the crystals' lights changing places (gl/LightSlots.kt), the matrices without arrays (gl/Mat.kt), two quick taps.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Beat
import com.woodlandweave.run.gl.FramePace
import com.woodlandweave.run.gl.LightSlots
import com.woodlandweave.run.gl.Mat
import com.woodlandweave.run.input.doubleTap
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class SmoothTest {
    @Test fun theStepIsEvenThoughTheClockIsNot() {
        for (hz in doubleArrayOf(59.94, 60.0, 30.0, 45.0)) {
            val p = FramePace(); val r = Random(4); var t = 0.0; var sum = 0.0; var lo = 9.0; var hi = 0.0; var off = 0.0
            for (i in 0 until 6000) { val at = i / hz + r.nextGaussian() * .0022; val d = at - t; t = at; val q = p.step(d); sum += q; if (i > 300) { lo = minOf(lo, q); hi = max(hi, q); off = max(off, abs(sum - t)) } }
            assertTrue("$hz: ${lo * 1000}..${hi * 1000} ms", hi - lo < .0025); assertTrue("$hz: it drifted by ${off * 1000} ms", off < 1.6 / hz)
        }
    }

    @Test fun aLeftOutFrameIsMadeUpForAndAPauseIsNot() {
        val p = FramePace(); repeat(200) { p.step(1.0 / 60) }
        assertEquals(2.0 / 60, p.step(2.0 / 60), .002); assertEquals(1.0 / 60, p.step(1.0 / 60), .002); assertEquals(3.0, p.step(3.0), 1e-9)
    }

    /** The screen goes over to another rate in the middle of a run: the game does not run ahead (until 6.0.1 it went at twice its pace for a quarter of a second, from 60 to 120, and never gave it back). */
    @Test fun aScreenThatChangesItsRateChangesNoPace() {
        val rates = doubleArrayOf(60.0, 120.0, 30.0)
        for (a in rates) for (b in rates) if (a != b) {
            val p = FramePace(); var off = 0.0; repeat(300) { off += p.step(1 / a) - 1 / a }; val o0 = off; var worst = 0.0; for (i in 0 until 600) { off += p.step(1 / b) - 1 / b; worst = max(worst, abs(off - o0)) }
            assertTrue("$a -> $b: ${worst * 1000} ms off", worst < 2.6 / minOf(a, b)); assertEquals("$a -> $b: made up for", o0, off, .002); assertEquals(1 / b, p.step(1 / b), .001)
        }
    }

    /** At whatever rate the screen beats, the pictures come at theirs (gl/Beat.kt). */
    @Test fun thePicturesComeAtAnEvenRate() {
        for ((want, screen, get) in listOf(Triple(60, 60, 60), Triple(60, 120, 60), Triple(60, 90, 90), Triple(60, 144, 72), Triple(30, 60, 30), Triple(30, 120, 30), Triple(120, 120, 120), Triple(120, 60, 60))) {
            val b = Beat(); b.target = 1_000_000_000L / want; var n = 0; val r = Random(5); for (i in 0 until screen * 10) if (b.tick(1_000_000_000L + i * 1_000_000_000L / screen + r.nextInt(200_000)) && i >= screen) n++
            assertEquals("$want on $screen", get * 9.0, n.toDouble(), 2.0); assertEquals("$want on $screen", 1e9 / get, b.stands.toDouble(), 1.2e6)
        }
        // 60 -> 120 -> 60 on the way: never two pictures close together, never one missing
        val b = Beat(); var t = 1_000_000_000L; var last = 0L; for (i in 0 until 900) { t += if (i / 150 % 2 == 0) 16_666_667L else 8_333_333L; if (b.tick(t)) { if (last != 0L) assertEquals("at $i", 16.67, (t - last) / 1e6, .01); last = t } }
    }

    @Test fun noLightJumps() {
        val s = LightSlots(); val r = Random(2); val at = DoubleArray(40) { it * 5.0 + r.nextDouble() * 3 }; val last = HashMap<Int, Double>(); var worst = 0.0; val seen = HashSet<Int>()
        for (f in 0 until 1200) {
            val x = f * .15; s.start(1.0 / 60, 3); for (i in at.indices) { val d = at[i] - x; if (abs(d) < 46) s.offer(i, d * d) }; s.choose()
            val now = HashMap<Int, Double>(); for (k in 0 until 3) if (s.id[k] >= 0) { assertNull("one place each", now.put(s.id[k], s.k[k])); seen += s.id[k] }
            for (i in now.keys + last.keys) worst = max(worst, abs((now[i] ?: 0.0) - (last[i] ?: 0.0))); last.clear(); last.putAll(now)
        }
        assertTrue("by $worst in one frame", worst < .09); assertTrue("they all had their turn: ${seen.size}", seen.size > 30)
    }

    @Test fun theMatrixIsTheProductOfItsTurns() {
        fun m(a: DoubleArray, b: DoubleArray) = DoubleArray(9) { i -> (0..2).sumOf { a[i / 3 * 3 + it] * b[it * 3 + i % 3] } }
        val r = Random(1); val o = FloatArray(16)
        repeat(200) { n ->
            val x = r.nextDouble() * 6; val y = r.nextDouble() * 6; val z = r.nextDouble() * 6
            val rx = doubleArrayOf(1.0, 0.0, 0.0, 0.0, cos(x), -sin(x), 0.0, sin(x), cos(x)); val ry = doubleArrayOf(cos(y), 0.0, sin(y), 0.0, 1.0, 0.0, -sin(y), 0.0, cos(y)); val rz = doubleArrayOf(cos(z), -sin(z), 0.0, sin(z), cos(z), 0.0, 0.0, 0.0, 1.0)
            val e = if (n % 2 == 0) m(m(rx, ry), rz) else m(m(ry, rx), rz); Mat.compose(o, 0, 1.0, 2.0, 3.0, x, y, z, if (n % 2 == 0) Mat.XYZ else Mat.YXZ, 1.0, 1.0, 1.0)
            for (a in 0..2) for (b in 0..2) assertEquals(e[a * 3 + b], o[b * 4 + a].toDouble(), 1e-5)
        }
    }

    @Test fun twoQuickTapsAndOnlyThey() {
        assertTrue(doubleTap(1000, 1080, 1200)); assertFalse("a hold let go and pressed again", doubleTap(1000, 5000, 5100)); assertFalse("too slow", doubleTap(1000, 1080, 1600)); assertFalse("none before", doubleTap(0, 0, 100)); assertFalse("still down", doubleTap(1000, 900, 1100))
    }
}
