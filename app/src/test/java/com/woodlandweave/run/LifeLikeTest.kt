/*
 * Woodland Weave Run - LifeLikeTest.kt
 * The life-like look (8.6.0): the photographed boughs round the crowns (gl/Foliage.kt) and what grows on the floor of the woods (gl/Undergrowth.kt).
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Foliage
import com.woodlandweave.run.gl.MeshData
import com.woodlandweave.run.gl.Undergrowth
import com.woodlandweave.run.sim.Footing
import com.woodlandweave.run.sim.groundHeight
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.world.Wilds
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class LifeLikeTest {
    private fun wide(m: MeshData) = (0 until m.vertexCount).maxOf { hypot(m.pos[it * 3], m.pos[it * 3 + 2]) }
    private fun y(m: MeshData) = (0 until m.vertexCount).map { m.pos[it * 3 + 1] }
    private fun sound(name: String, m: MeshData) {
        assertEquals(name, 0, m.idx.size % 3); assertTrue(name, m.idx.all { it.toInt() and 0xffff < m.vertexCount })
        for (i in 0 until m.vertexCount) { val l = sqrt(m.nor[i * 3] * m.nor[i * 3] + m.nor[i * 3 + 1] * m.nor[i * 3 + 1] + m.nor[i * 3 + 2] * m.nor[i * 3 + 2]); assertTrue("$name: light $l", l in .05f..1.35f)
            assertTrue("$name: uv", m.uv[i * 2] in 0f..1f && m.uv[i * 2 + 1] in 0f..1f) }
        assertTrue(name, m.pos.none { it.isNaN() })
    }

    /** What the boughs cost, and that they hang where the crown is: a tree is no wider or higher than the crown it had, give or take a leaf's length. */
    @Test fun theBoughsBelongToTheirCrown() {
        for (sp in 0..2) { val crown = Foliage.mesh(sp, Foliage.NEAR); val near = Foliage.boughs(sp); sound("$sp", near); assertTrue("$sp: ${near.idx.size / 3} faces", near.idx.size / 3 in 100..1100)
            assertEquals("$sp wide", wide(crown), wide(near), wide(crown) * .55f); assertEquals("$sp top", y(crown).max(), y(near).max(), 3.2f); assertTrue("$sp foot ${y(crown).min()} ${y(near).min()}", y(near).min() > y(crown).min() - 3.5f)
            // each card lies in one of the four pictures: none shows the edge of the next one
            for (c in 0 until near.vertexCount / 6) { val u = (0..5).map { near.uv[(c * 6 + it) * 2] }; val v = (0..5).map { near.uv[(c * 6 + it) * 2 + 1] }; assertEquals(floor(u.min() * 2), floor(u.max() * 2)); assertEquals(floor(v.min() * 2), floor(v.max() * 2)) }
        }
    }

    /** The clumps under the boughs are the inside of the crown: smaller, of as many faces. */
    @Test fun theInsideOfTheCrownIsSmaller() {
        for (sp in 0..2) { val whole = Foliage.mesh(sp, Foliage.NEAR); val core = Foliage.mesh(sp, Foliage.NEAR, .66); assertEquals(whole.idx.size.toFloat(), core.idx.size.toFloat(), whole.idx.size * .05f)
            assertTrue("$sp", wide(core) < wide(whole) * .95f) }
    }

    @Test fun theHerbsAreSound() { sound("fern", Undergrowth.fern()); sound("grass", Undergrowth.grass()); sound("young", Undergrowth.young()); sound("toadstool", Undergrowth.toadstool()); sound("leaves", Undergrowth.leaves()); assertTrue(Undergrowth.leaves().idx.size / 3 <= 20) }

    /** Every place has its own for good; nothing grows in the water, in a cave, in the snow, on a steep bank or in a trunk; it stands on the ground. */
    @Test fun whatGrowsStandsWhereItCan() {
        Footing.none(); Footing.prepare(); val u = Undergrowth(); var all = 0; val kinds = IntArray(Undergrowth.KINDS); val share = FloatArray(Wilds.LANDS)
        for (i in -40..40 step 5) for (j in -40..40 step 5) {
            val a = u.grow(i, j) { _, _, _ -> false }; val b = Undergrowth().grow(i, j) { _, _, _ -> false }; assertArrayEquals(a.kind, b.kind); assertArrayEquals(a.m, b.m, 0f); assertEquals(0, u.grow(i, j) { _, _, _ -> true }.kind.size)
            for (k in a.kind.indices) { val o = k * 16; val x = a.m[o + 12].toDouble(); val y = a.m[o + 13].toDouble(); val z = a.m[o + 14].toDouble(); all++; kinds[a.kind[k]]++
                assertTrue(x >= i * Undergrowth.CELL - .01 && x <= (i + 1) * Undergrowth.CELL + .01 && z >= j * Undergrowth.CELL - .01 && z <= (j + 1) * Undergrowth.CELL + .01); assertEquals(groundHeight(x, z), y, .05); assertTrue(a.m[o + 5] in .4f..1.8f)
                Wilds.pondAt(x, z)?.let { assertTrue("in the water at $x, $z", y > it.level) }; assertTrue(Footing.dark(x, z) <= .02); Wilds.shares(x, z, share); assertTrue(Wilds.snow(y, share, x, z) < .45) }
        }
        assertTrue("$all plants", all > 1500); assertTrue(kinds.joinToString(), kinds.all { it > 20 } && kinds[Undergrowth.TOADSTOOL] < kinds[Undergrowth.FERN])
    }

    /** Over a day gate's hole there is no floor, so nothing grows there; farther off than a kind is seen there is none of it, and on foot nothing comes up all at once. */
    @Test fun nothingStandsOverAHole() {
        Footing.none(); Footing.prepare(); val u = Undergrowth(); fun all(pit: DoubleArray?, reach: Double = 25.0): Int { u.gather(0.0, 0.0, 0.0, 1.0, reach, 1.0, 9.0, true, pit, 1 / 60.0, true) { _, _, _ -> false }; return u.counts.sum() }
        val open = all(null); assertTrue("$open plants", open > 60); assertTrue(all(doubleArrayOf(0.0, 9.0, 6.0)) < open); assertEquals(0, all(doubleArrayOf(0.0, 0.0, 60.0))); assertTrue(all(null, 12.0) < open)
    }

    /** Each plant comes out of the air by itself, in a moment, as he comes near enough; whoever stands still sees none of them half there (8.8.1). */
    @Test fun whoeverStandsStillSeesNothingHalfThere() {
        Footing.none(); Footing.prepare(); val u = Undergrowth(); var z = 0.0; var most = 0; fun go(by: Double, once: Boolean = false) { z += by; u.gather(0.0, z, 0.0, 1.0, 28.0, 1.0, 9.0, once, null, 1 / 60.0, once) { _, _, _ -> false } }
        go(0.0, true); assertEquals("all there at once where he is set down", 0, u.underway); val before = u.counts.sum()
        repeat(60) { go(.17); most = maxOf(most, u.underway) }; assertTrue("some come as he runs: $most", most > 0); assertTrue("but few at a time: $most of ${u.counts.sum()}", most < u.counts.sum() * .25)
        repeat(30) { go(0.0) }; assertEquals("and then he stands", 0, u.underway); assertTrue(before > 60)
        // to and fro over the same place: nothing goes over and over
        var turns = 0; repeat(40) { go(if (it % 2 == 0) .15 else -.15); turns = maxOf(turns, u.underway) }; assertTrue("$turns", turns <= 3)
    }

    /** Every land has a ground of its own to be read under the life-like look, all but the Dusk's crystal floor, which is drawn. */
    @Test fun everyGroundHasItsPicture() {
        val at = java.io.File("src/main/assets"); if (!at.exists()) return   // (run from the app module by Gradle)
        for (s in CourseCatalog.specs.map { it.look.soil }.distinct()) { assertTrue(s, java.io.File(at, "$s.jpg").exists()); if (s != "soil_neon") assertTrue(s, java.io.File(at, "real/$s.jpg").exists()) }
        for (f in listOf("boughs.png", "undergrowth.png", "bark.jpg", "bark-normal.jpg", "bark-rough.jpg", "ground-normal.jpg", "rock.jpg", "snow.jpg", "LICENSE.txt")) assertTrue(f, java.io.File(at, "real/$f").exists())
    }
}
