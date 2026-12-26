/*
 * Woodland Weave Run - TreeFacesTest.kt (unit test)
 * Tests: the trees without the faces that shape nothing (gl/TreeFaces.kt): the list belongs to today's shapes, and the surface stays where it was.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.gl.MeshData
import com.woodlandweave.run.gl.TreeFaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TreeFacesTest {
    private fun below(m: MeshData, y: Float): MeshData {
        val f = (0 until m.idx.size / 3).filter { t -> (0..2).all { m.pos[(m.idx[t * 3 + it].toInt() and 0xffff) * 3 + 1] < y } }
        return TreeFaces.pick(m, f.flatMap { t -> (0..2).map { m.idx[t * 3 + it].toInt() and 0xffff } }.toIntArray())
    }

    /** Fails when a tree's shape was changed and TreeBaker was not run again (the game would then draw the whole trees). */
    @Test fun everyTreeHasItsFacesAndFarFewerOfThem() {
        for (sp in 0..2) for (sh in 0 until TreeFaces.SHAPES) {
            val whole = Geo.treeBody(true, variant = sp, shape = sh); val near = TreeFaces.of(TreeFaces.body(sp, sh, false), whole); val far = TreeFaces.of(TreeFaces.body(sp, sh, true), whole)
            assertTrue("$sp/$sh near ${near.idx.size} of ${whole.idx.size}", near.idx.size < whole.idx.size * .75)
            assertTrue("$sp/$sh far ${far.idx.size} of ${whole.idx.size}", far.idx.size < whole.idx.size * .45)
            val plain = Geo.treeBody(false, variant = sp, shape = sh); assertTrue(TreeFaces.of(TreeFaces.body(sp, sh, false, false), plain).idx.size < plain.idx.size * .9)
            val limbs = TreeFaces.of(TreeFaces.limbs(sp, sh), plain).idx.size / 3; assertTrue("$sp $sh: $limbs", limbs in 90..240)   // (what throws the shadow limbs and all)
        }
        for (sp in 0..2) { val c = Geo.treeCanopy(2, 1, sp); assertTrue(TreeFaces.of(TreeFaces.crown(sp, false, true), c).idx.size < c.idx.size * .7)
            val f = Geo.treeCanopy(2, 2, sp); assertTrue(TreeFaces.of(TreeFaces.crown(sp, true, false), f).idx.size < f.idx.size * .95); assertTrue(TreeFaces.of(TreeFaces.crown(sp, true, true), f).idx.size < f.idx.size * .3) }
    }

    /** What can be seen of the stem from the ground (below the foliage) lies within 2.5 cm of where it was near by, 7 cm in the distance; nothing is torn open. */
    @Test fun theSurfaceStaysWhereItWas() {
        for (sp in 0..2) for (sh in 0 until TreeFaces.SHAPES) {
            val whole = Geo.treeBody(true, variant = sp, shape = sh); val low = below(whole, 7f)
            assertTrue("$sp/$sh", TreeBaker.off(low, TreeFaces.of(TreeFaces.body(sp, sh, false), whole)).max < .025)
            assertTrue("$sp/$sh", TreeBaker.off(low, TreeFaces.of(TreeFaces.body(sp, sh, true), whole)).max < .07)
        }
    }

    /** A list made for another shape is not used: the whole tree is drawn. */
    @Test fun aStrangerIsLeftWhole() {
        val m = Geo.treeBody(true, variant = 0, shape = 0); assertEquals(m.idx.size, TreeFaces.of(TreeFaces.body(2, 0, false), m).idx.size)
    }
}
