/*
 * Woodland Weave Run - TreeCardsTest.kt (unit test)
 * The trees far off, each as one picture (gl/TreeCards.kt, 8.8.0): the card covers the tree, a tree always shows the same side, and the real one is put there with just that side to the eye. And the same of the ferns.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Foliage
import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.gl.MeshData
import com.woodlandweave.run.gl.TreeCards
import com.woodlandweave.run.gl.TreeStand
import com.woodlandweave.run.gl.Undergrowth
import org.junit.Assert.*
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.*
import kotlin.random.Random

class TreeCardsTest {
    private fun off(a: Double, b: Double): Double { val d = abs(a - b) % (2 * PI); return min(d, 2 * PI - d) }
    private fun len(m: FloatArray, o: Int) = sqrt((m[o] * m[o] + m[o + 1] * m[o + 1] + m[o + 2] * m[o + 2]).toDouble())

    @Test fun everyTreeHasASideOfItsOwnForGood() {
        val r = Random(3); val n = IntArray(TreeCards.SIDES)
        repeat(4000) { val x = r.nextDouble(-900.0, 900.0); val z = r.nextDouble(-900.0, 900.0); val s = TreeCards.side(x, z); assertEquals(s, TreeCards.side(x, z)); n[s]++ }
        for (k in n) assertTrue(n.joinToString(), k in 850..1150)
    }

    /** As it takes its card's place the painted side of it looks at the eye; it stands where it stood, as upright, as thick, as high. */
    @Test fun itIsPutThereAsItsCardShowedIt() {
        val r = Random(9); val m = FloatArray(48); val to = FloatArray(48)
        repeat(400) {
            val x = r.nextDouble(-500.0, 500.0); val z = r.nextDouble(-500.0, 500.0); TreeStand.composeWood(m, x, z, r.nextDouble(.6, 1.6)) { a, b -> sin(a * .05) * 3 + cos(b * .04) * 2 }
            val dx = r.nextDouble(-30.0, 30.0); val dz = r.nextDouble(-30.0, 30.0); val side = TreeCards.side(x, z); TreeCards.turn(to, m, dx, dz, side)
            for (o in intArrayOf(0, 32)) {
                for (c in 0..2) { assertEquals(len(m, o + c * 4), len(to, o + c * 4), 1e-3); assertEquals("its place", m[o + 12 + c], to[o + 12 + c], 0f); assertEquals("its lean", m[o + 4 + c], to[o + 4 + c], 0f) }
                // where the eye is in the tree's own measure: the painter stood at (sin, cos) of the side's angle
                val lx = (to[o] * dx + to[o + 2] * dz) / len(to, o); val lz = (to[o + 8] * dx + to[o + 10] * dz) / len(to, o + 8); assertTrue("side $side", off(atan2(lx, lz), side * 2 * PI / TreeCards.SIDES) < .06)
            }
            for (k in 16 until 32) assertEquals(m[k], to[k], 0f)
        }
    }

    /** Nothing of a tree reaches over its card's edge, seen from any of its painted sides, and the card is not much bigger than the tree. */
    @Test fun theCardCoversTheTree() {
        for (dist in doubleArrayOf(16.0, 29.0, 75.0)) for (sp in 0..2) for (sh in 0 until TreeStand.SHAPES step 3) {
            val girth = TreeStand.GIRTH[sp]; val parts = listOf(Geo.treeBody(false, variant = sp, shape = sh) to girth, Foliage.mesh(sp, Foliage.NEAR, .66) to 1.0, Foliage.boughs(sp) to 1.0)
            val (foot, stem, wide, top) = TreeCards.outline(parts, dist).map { it.toDouble() }; var w = 0.0; var h = 0.0; assertTrue("$sp $sh: the stem alone up to $stem", stem in 3.0..top - 3)
            for (v in 0 until TreeCards.SIDES) { val a = v * 2 * PI / TreeCards.SIDES
                for ((m, g) in parts) for (i in 0 until m.vertexCount) { val px = m.pos[i * 3] * g; val py = m.pos[i * 3 + 1].toDouble(); val pz = m.pos[i * 3 + 2] * g; val k = 1 - (px * sin(a) + pz * cos(a)) / dist; val x = abs((px * cos(a) - pz * sin(a)) / k); val y = TreeCards.EYE + (py - TreeCards.EYE) / k
                    assertTrue("$sp $sh from $dist m: ($x, $y) is outside $foot $stem $wide $top", y <= top && x <= (if (y < stem) foot else wide) + 1e-6); w = max(w, x); h = max(h, y) } }
            assertTrue(wide < w * 1.1 + .1 && top < h + .2)
        }
    }

    /** Thirteen corners, ten faces that all look the same way, and nothing left out between them. */
    @Test fun theCardIsWhole() {
        val c = TreeCards.CORNERS; val y = doubleArrayOf(0.0, 4.0, 4.0, 6.0, 20.0); var all = 0.0
        fun at(i: Int) = doubleArrayOf(c[i * 2] * (if (c[i * 2 + 1] < 1.5f) 1.0 else 5.0), y[c[i * 2 + 1].toInt()])
        for (t in TreeCards.FACES.toList().chunked(3)) { val (p, q, s) = t.map { at(it.toInt()) }; val a = ((q[0] - p[0]) * (s[1] - p[1]) - (q[1] - p[1]) * (s[0] - p[0])) / 2; assertTrue("$t", a > 0); all += a }
        assertEquals(2.0 * 4 + 10.0 * 16, all, 1e-6); assertEquals(13, c.size / 2); assertTrue(TreeCards.FACES.all { it in 0..12 })
    }

    @Test fun theCardKnowsItsTree() {
        val m = FloatArray(48); val b = FloatBuffer.allocate(TreeCards.FLOATS); val x = 40.3; val z = -77.8; TreeStand.composeWood(m, x, z, 1.1) { _, _ -> 5.0 }; TreeCards.put(b, m, 0, TreeStand.species(x, z), TreeStand.shape(x, z), 2)
        assertEquals(TreeCards.FLOATS, b.position()); assertEquals(m[44], b[0], 0f); assertEquals(m[45], b[1], 0f); assertEquals(m[46], b[2], 0f); assertEquals("its crown's height", len(m, 36).toFloat(), b[7], 1e-4f)
        assertEquals((TreeStand.species(x, z) * TreeStand.SHAPES + TreeStand.shape(x, z)).toFloat(), b[8], 0f); assertEquals(2f, b[9], 0f)
    }

    @Test fun theFernsCardCoversTheFern() {
        val m = Undergrowth.fern()
        for (dist in Undergrowth.NEAR_FERN.map { it + Undergrowth.SWAP / 2 }) { val f = Undergrowth.outline(m, dist); val c = Undergrowth.card(f)
            fun ys(q: MeshData) = (0 until q.vertexCount).map { q.pos[it * 3 + 1] }
            assertEquals(4, c.vertexCount); assertTrue("as broad as the fern", f[0] >= (0 until m.vertexCount).maxOf { hypot(m.pos[it * 3], m.pos[it * 3 + 2]) } * .7f); assertTrue(ys(c).max() >= ys(m).max() - .02f && ys(c).max() < ys(m).max() + .5f); assertTrue(ys(c).min() <= .0f) }
        // the nearer ones are whole on every phone, and what is far off is still there when the nearer ones become cards
        for (k in Undergrowth.REACH.indices) assertTrue(Undergrowth.NEAR_FERN[k] + Undergrowth.SWAP < Undergrowth.REACH[k] * Undergrowth.FADE)
    }
}
