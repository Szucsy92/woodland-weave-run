package com.woodlandweave.run

import com.woodlandweave.run.gl.Geo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The trees' geometry: the canopy sits on the stem (no floating lobes) and the wood that only lives inside the foliage is dropped
 * without touching the shadow body. Pure geometry, no GL.
 */
class MeshesTest {
    private fun maxY(m: com.woodlandweave.run.gl.MeshData): Float { var y = -1e9f; for (v in 0 until m.vertexCount) y = maxOf(y, m.pos[v * 3 + 1]); return y }

    /** [Geo.trunkTop] (what the renderer anchors the canopy to) is the same as the top of the stem [Geo.treeBody] really builds. */
    @Test fun trunkTopIsTheTopOfTheBuiltStem() {
        for (sp in 0..2) for (shape in 0 until Geo.TREE_SHAPES) {
            val built = maxY(Geo.treeBody(false, variant = sp, shape = shape, pruneWood = false))
            assertEquals("species $sp shape $shape", Geo.trunkTop(sp, shape) + .25, built.toDouble(), 0.02)
        }
    }

    /** The shapes of a species end at different heights, yet none is more than the lift limit (5 m) from the average the lobes were drawn for. */
    @Test fun everyStemIsWithinReachOfItsCanopy() {
        for (sp in 0..2) {
            val mean = Geo.trunkTopMean(sp)
            for (shape in 0 until Geo.TREE_SHAPES) assertTrue("species $sp shape $shape", Math.abs(Geo.trunkTop(sp, shape) - mean) <= 5.0)
        }
    }

    /** The wood inside the foliage is dropped: fewer triangles, but most of the body stays, and the stem's lower part is untouched. */
    @Test fun woodInsideTheFoliageIsDroppedAndTheRestStays() {
        for (sp in 0..2) for (shape in 0 until Geo.TREE_SHAPES) {
            val full = Geo.treeBody(false, variant = sp, shape = shape, pruneWood = false)
            val cut = Geo.treeBody(false, variant = sp, shape = shape)
            assertTrue("species $sp shape $shape: not smaller", cut.idx.size <= full.idx.size)
            assertTrue("species $sp shape $shape: too much gone (${cut.idx.size} of ${full.idx.size})", cut.idx.size >= full.idx.size * 6 / 10)
            assertEquals(cut.vertexCount * 3, cut.nor.size)
            for (i in cut.idx) assertTrue((i.toInt() and 0xFFFF) < cut.vertexCount)
            var lowFull = 0; var lowCut = 0
            for (v in 0 until full.vertexCount) if (full.pos[v * 3 + 1] < 5f) lowFull++
            for (v in 0 until cut.vertexCount) if (cut.pos[v * 3 + 1] < 5f) lowCut++
            assertEquals("species $sp shape $shape: the stem below the crown changed", lowFull, lowCut)
        }
    }

    /** The shadow body is never pruned: the shadow keeps its shape. */
    @Test fun shadowBodyIsNotPruned() {
        for (sp in 0..2) {
            val a = Geo.treeBody(true, shadow = true, variant = sp, shape = 1)
            val b = Geo.treeBody(true, shadow = true, variant = sp, shape = 1, pruneWood = false)
            assertEquals(a.idx.size, b.idx.size)
        }
    }
}
