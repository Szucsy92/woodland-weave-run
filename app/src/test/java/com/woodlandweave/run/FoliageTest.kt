/*
 * Woodland Weave Run - FoliageTest.kt
 * The crowns of the trees (gl/Foliage.kt): few faces, sound ones, and the same crown at every distance.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Foliage
import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.gl.MeshData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class FoliageTest {
    private fun faces(m: MeshData) = m.idx.size / 3
    private fun y(m: MeshData) = (0 until m.vertexCount).map { m.pos[it * 3 + 1] }
    private fun wide(m: MeshData) = (0 until m.vertexCount).maxOf { hypot(m.pos[it * 3], m.pos[it * 3 + 2]) }

    /** What a crown costs: near 400, 559 and 520 faces until 7.5.0, 190 to 348 farther off, 110 to 161 and 46 to 70 in the Racer's distance, 100 to 151 for its shade. */
    @Test fun aCrownIsMadeOfFewFaces() {
        for ((level, most) in listOf(Foliage.NEAR to 380, Foliage.FAR to 250, Foliage.DISTANT to 75, Foliage.SPECK to 50, Foliage.SHADE to 90)) for (sp in 0..2) {
            val n = faces(Foliage.mesh(sp, level)); assertTrue("$sp level $level: $n", n in 15..most)
        }
        for (sp in 0..2) { val (_, ix) = Geo.farTree(sp, 1); assertEquals(faces(Foliage.mesh(sp, Foliage.DISTANT)) + 8, ix.size / 3) }
    }

    /** One mesh gives way to the next (a screen of dots): the crown has to be as high, as low and as wide in each. */
    @Test fun itIsTheSameCrownAtEveryDistance() {
        for (sp in 0..2) { val near = Foliage.mesh(sp, Foliage.NEAR)
            for (level in 1..4) { val m = Foliage.mesh(sp, level)
                assertEquals("$sp $level top", y(near).max(), y(m).max(), .01f); assertEquals("$sp $level foot", y(near).min(), y(m).min(), 1.1f); assertEquals("$sp $level width", wide(near), wide(m), 1.0f) } }
    }

    /** Every face looks outwards (the back of it is not drawn), none is a line, and the light at a corner is between dark and all of it. */
    @Test fun theFacesAreSound() {
        for (sp in 0..2) for (level in 0..4) { val m = Foliage.mesh(sp, level); var wrong = 0
            for (i in 0 until m.vertexCount) { val l = sqrt(m.nor[i * 3] * m.nor[i * 3] + m.nor[i * 3 + 1] * m.nor[i * 3 + 1] + m.nor[i * 3 + 2] * m.nor[i * 3 + 2]); assertTrue("$sp $level light $l", l > .05f && l <= 1.001f) }
            for (t in 0 until faces(m)) { val q = IntArray(3) { m.idx[t * 3 + it].toInt() and 0xffff }; fun e(a: Int, k: Int) = (m.pos[q[a] * 3 + k] - m.pos[q[0] * 3 + k]).toDouble()
                val n = doubleArrayOf(e(1, 1) * e(2, 2) - e(1, 2) * e(2, 1), e(1, 2) * e(2, 0) - e(1, 0) * e(2, 2), e(1, 0) * e(2, 1) - e(1, 1) * e(2, 0)); assertTrue("$sp $level: a face of nothing", n.sumOf { abs(it) } > 1e-3)
                if ((0..2).sumOf { a -> (0..2).sumOf { k -> n[k] * m.nor[q[a] * 3 + k] } } < 0 && !(level in 2..3 && n[1] < 0)) wrong++ }   // (in the distance the flat underside shares its rim's normals)
            assertTrue("$sp level $level: $wrong of ${faces(m)} faces look inwards", wrong <= faces(m) / 12) }
    }
}
