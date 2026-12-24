/*
 * Woodland Weave Run - TreeThrowTest.kt
 * The shockwave throws the trunks where the ground lets them go, and on the way they were hit (sim/TreeThrow.kt, 6.4.0).
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.*

class TreeThrowTest {
    @After fun tidy() = Footing.none()

    /** How deep (m) a thing of height [tall] thrown by [w] from (x, z) goes into the ground, at the worst. */
    private fun depth(w: TreeThrow, x: Double, z: Double, tall: Double, ground: (Double, Double) -> Double): Double {
        val o = DoubleArray(5); val g0 = ground(x, z); var worst = -99.0
        for (q in 6..19) { w.at(q / 20.0, o); for (e in doubleArrayOf(0.0, .5, 1.0)) { val up = tall * e * o[4]; val px = x + o[0] + w.fx * sin(o[3]) * up; val pz = z + o[2] + w.fz * sin(o[3]) * up; worst = max(worst, ground(px, pz) - (g0 + o[1] + cos(o[3]) * up)) } }
        return worst
    }

    @Test fun upAHillAndDownAHill() {
        for (deg in -45..45 step 5) { val m = tan(Math.toRadians(deg.toDouble())); val hill = { _: Double, z: Double -> -z * m }   // (he runs along -z: up it, if m > 0)
            for (id in listOf("a1", "b27", "c314", "d9")) for (side in listOf(-9.0, 0.0, 6.0)) {
                val w = treeThrow(id, side, -12.0, 0.0, 0.0, 0.0, hill); assertTrue("$deg degrees: ${depth(w, side, -12.0, 18.0, hill)} m deep", depth(w, side, -12.0, 18.0, hill) < 0)
                val o = DoubleArray(5); w.at(.7, o); val high = o[1] - (hill(side + o[0], -12.0 + o[2]) - hill(side, -12.0)); assertTrue("$deg degrees: $high m over the ground", high in 1.0..4.5)   // (it goes along the hill, not off it)
                assertTrue("away from him", w.fz < -.9); assertEquals("aside the way it stood", sign(side), sign(round(w.fx * 100)), 0.0)
            } }
    }

    @Test fun overTheRealHills() {
        Wilds.wake(); Footing.none(); val r = Random(5); var n = 0; var deep = 0; var flat = 0
        for (k in 0 until 400) { val x = r.nextDouble() * 4096; val z = r.nextDouble() * 4096; val h = r.nextDouble() * 6.28; val sx = x + sin(h) * 15; val sz = z + cos(h) * 15
            val w = treeThrow("t$k", x, z, sx, sz, h, ::groundHeight); n++; if (depth(w, x, z, 14.0, ::groundHeight) > .8) deep++
            val old = TreeThrow(w.fx, w.fz, w.far, 0.0, .7 + (k % 7) * .1, w.lift); if (depth(old, x, z, 14.0, ::groundHeight) > .8) flat++ }
        if (System.getProperty("say") != null) println("of $n thrown $deep go into the ground; level, as before 6.4.0: $flat"); assertTrue("$deep of $n into the ground", deep < n / 50)
    }

    @Test fun itFliesOnTheWayItWasHit() {
        Wilds.wake(); Footing.none(); val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.CLASSIC, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.x = 0.0; s.z = 0.0; s.heading = .4; s.powerUp = PowerUpType.SHOCKWAVE; s.powerUpTime = .5
        s.trees = listOf(Tree(-sin(.4) * 9, -cos(.4) * 9, 1.0, "q1")); sweepShockwave(s); val w = s.thrown["q1"]!!; assertTrue("q1" in s.clearedAt)
        s.heading = 2.4; s.x = 5.0; sweepShockwave(s); assertSame("he turned: it does not", w, s.thrown["q1"]); assertEquals(-sin(.4), w.fx, .02); assertEquals(-cos(.4), w.fz, .02)
        s.reset(Difficulty.NORMAL, GameMode.CLASSIC, Phase.MENU); assertTrue(s.thrown.isEmpty())
    }
}
