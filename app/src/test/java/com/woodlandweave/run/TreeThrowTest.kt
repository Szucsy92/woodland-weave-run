/*
 * Woodland Weave Run - TreeThrowTest.kt
 * The shockwave throws the trunks where the ground lets them go, and on the way they were hit (sim/TreeThrow.kt, 6.4.0).
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Mat
import com.woodlandweave.run.gl.TreeStand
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

    /** Every part of every kind of thing a wave can throw is moved and nothing else: it gets no longer and no thicker, and a stone keeps its mark (8.0.4: the stones shot up as trunks). */
    @Test fun whatFliesKeepsItsShape() {
        val by = FloatArray(16); val out = FloatArray(16); val m = FloatArray(48); val r = Random(3); var n = 0
        for (k in 0 until 600) { val x = r.nextDouble() * 4000 - 2000; val z = r.nextDouble() * 4000 - 2000; java.util.Arrays.fill(m, 0f); val stone = k % 2 == 0; val flat = { _: Double, _: Double -> 30.0 }
            if (stone) { TreeStand.composeStone(m, x, z, 1.1, 4.0, flat); m[3] = TreeStand.mark(k % 8, x, z); assertEquals(k % 8 + 1, m[3].toInt()) } else TreeStand.composeWood(m, x, z, 1.1, flat)
            Mat.compose(by, 0, 12.0, 3.0, -30.0, .8, .3, -.5, Mat.XYZ, .7, .7, .7)
            for (at in (if (stone) listOf(0) else listOf(0, 32))) { TreeStand.carry(out, by, m, at); for (p in listOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, -1f), floatArrayOf(-1f, 18f, 1f))) {
                fun put(a: FloatArray, o: Int, q: FloatArray) = FloatArray(3) { a[o + it] * q[0] + a[o + 4 + it] * q[1] + a[o + 8 + it] * q[2] + a[o + 12 + it] }
                val want = put(by, 0, put(m, at, p)); val got = put(out, 0, p); for (c in 0..2) assertEquals(want[c], got[c], .01f) }; assertEquals(m[at + 3], out[3], 0f); assertEquals(1f, out[15], 0f); n++ } }
        assertEquals(900, n)
    }

    /** By a cave: from outside what stands on its hill goes too, over the hill; and in it a pillar goes no farther than the wall. */
    @Test fun byACaveAndInIt() {
        val ground = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }; var over = 0; var pillars = 0
        for (c in Wilds.caves.take(6)) { Footing.none(); val s = Simulation(); s.reset(Difficulty.HARD, GameMode.CLASSIC, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.powerUp = PowerUpType.SHOCKWAVE; val l = c.built.line
            fun at(x: Double, z: Double, h: Double) { s.x = x; s.z = z; s.heading = h; for (k in 0..3) { Footing.forest(s.x, s.z); (ground.get(Footing) as java.util.concurrent.Future<*>?)?.get(); Footing.track(s, 1.0 / 60) }; s.cleared.clear(); s.clearedAt.clear(); s.thrown.clear()
                val st = Footing.stand(treesAround(kotlin.math.floor(x / CELL).toInt(), kotlin.math.floor(z / CELL).toInt(), levelOf(Difficulty.HARD).treeGap)); s.trees = st.round; s.treesOver = st.over; for (k in 0..260) { s.powerUpTime = k / 60.0; sweepShockwave(s) } }
            val a = c.built.first; at(l.x[a] - l.tx[a] * 14, l.z[a] - l.tz[a] * 14, kotlin.math.atan2(-l.tx[a], -l.tz[a]))
            if (Footing.inside == null) for (t in s.treesOver) s.thrown[t.id]?.let { w -> over++; assertTrue("into the hill: ${depth(w, t.x, t.z, 12.0) { x, z -> treeGround(x, z, false) }}", depth(w, t.x, t.z, 12.0) { x, z -> treeGround(x, z, false) } < 3) }
            val i = (c.built.first + c.built.last) / 2; at(l.x[i], l.z[i], kotlin.math.atan2(-l.tx[i], -l.tz[i])); assertTrue(Footing.inside != null); for (t in s.treesOver) assertTrue(t.id !in s.cleared)
            val side = DoubleArray(1); for (t in s.trees) if (t.id[0] == 'p') s.thrown[t.id]?.let { w -> pillars++; val o = DoubleArray(5); for (k in 0..20) { w.at(k / 20.0, o); val j = c.place(t.x + o[0] - c.shiftX(t.x), t.z + o[2] - c.shiftZ(t.z), 60.0, side); if (j >= 0 && c.roofed(j)) assertTrue("through the wall", kotlin.math.abs(side[0]) < l.half[j] + .5) else break } } }
        println("thrown from the hills: $over, pillars: $pillars"); assertTrue(over > 10); assertTrue(pillars > 3)
    }
}
