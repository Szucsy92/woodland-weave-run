/*
 * Woodland Weave Run - MeshesTest.kt (unit test)
 * Tests: the trees' geometry (forks hidden in the foliage left out, the rest unchanged).
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Foliage
import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.gl.TreeFaces
import com.woodlandweave.run.gl.TreeStand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The trees' geometry: forks hidden inside the foliage are not built, and nothing else about the body or the shadow changes. Pure geometry, no GL. */
class MeshesTest {
    /** Fewer or equal triangles, never more than a fifth gone (forks are small), and the body below the crown is unchanged. */
    @Test fun forksInsideTheFoliageAreLeftOutAndTheRestStays() {
        for (sp in 0..2) for (shape in 0 until 4) {
            val full = Geo.treeBody(false, variant = sp, shape = shape, pruneForks = false)
            val cut = Geo.treeBody(false, variant = sp, shape = shape)
            assertTrue("species $sp shape $shape: not smaller", cut.idx.size <= full.idx.size)
            assertTrue("species $sp shape $shape: too much gone (${cut.idx.size} of ${full.idx.size})", cut.idx.size >= full.idx.size * 8 / 10)
            var lowFull = 0; var lowCut = 0
            for (v in 0 until full.vertexCount) if (full.pos[v * 3 + 1] < 6f) lowFull++
            for (v in 0 until cut.vertexCount) if (cut.pos[v * 3 + 1] < 6f) lowCut++
            assertEquals("species $sp shape $shape: the body below the crown changed", lowFull, lowCut)
        }
    }

    /** The stem ends inside the topmost bough of its crown: over its lower side, so the top does not float, and well under its top, so nothing sticks out (7.5.0). */
    @Test fun theStemReachesIntoItsTopAndNotThroughIt() {
        for (sp in 0..2) for (shape in 0 until TreeFaces.SHAPES) {
            val b = Geo.treeBody(true, variant = sp, shape = shape); var k = 0; for (v in 0 until b.vertexCount) if (b.pos[v * 3 + 1] > b.pos[k * 3 + 1]) k = v
            val x = b.pos[k * 3].toDouble(); val top = b.pos[k * 3 + 1].toDouble(); val z = b.pos[k * 3 + 2].toDouble(); val c = Foliage.mesh(sp, Foliage.NEAR); val over = ArrayList<Double>()
            for (t in 0 until c.idx.size / 3) {   // where a plumb line through the stem's end goes through the foliage
                fun at(i: Int, a: Int) = c.pos[(c.idx[t * 3 + i].toInt() and 0xffff) * 3 + a].toDouble()
                val d = (at(1, 2) - at(2, 2)) * (at(0, 0) - at(2, 0)) + (at(2, 0) - at(1, 0)) * (at(0, 2) - at(2, 2)); if (kotlin.math.abs(d) < 1e-12) continue
                val p = ((at(1, 2) - at(2, 2)) * (x - at(2, 0)) + (at(2, 0) - at(1, 0)) * (z - at(2, 2))) / d; val q = ((at(2, 2) - at(0, 2)) * (x - at(2, 0)) + (at(0, 0) - at(2, 0)) * (z - at(2, 2))) / d
                if (p >= 0 && q >= 0 && p + q <= 1) over += p * at(0, 1) + q * at(1, 1) + (1 - p - q) * at(2, 1)
            }
            over.sort(); val roof = over[over.size - 1]; val under = over[over.size - 2]
            assertTrue("$sp/$shape: the stem ends at $top, its top begins at $under", top > under + .3); assertTrue("$sp/$shape: $top of $roof", top < roof - .5)
        }
    }

    /** And so it is with the tree as it stands, in the woods and on a course, whatever its size: the stem is stretched as its crown is, from the ground on. */
    @Test fun stemAndCrownAreOfOneHeight() {
        val m = FloatArray(48)
        for (i in 0 until 60) for (wood in listOf(true, false)) {
            val x = i * 7.3; val z = i * -3.1; val size = .75 + i / 60.0 * .9
            if (wood) TreeStand.composeWood(m, x, z, size) { _, _ -> 4.0 } else TreeStand.compose(m, 0, x, z, size) { _, _ -> 4.0 }
            assertTrue("the foot is at the ground", kotlin.math.abs(m[13] + 1.1f * m[5] - 4f) < .1f)
            assertTrue("the crown sits where the stem has it", kotlin.math.abs((m[13] + 18.5f * m[5]) - (m[32 + 13] + 18.5f * m[32 + 5])) < .06f)
        }
    }
}
