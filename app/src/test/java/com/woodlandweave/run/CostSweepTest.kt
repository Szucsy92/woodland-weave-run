package com.woodlandweave.run

import com.woodlandweave.run.diag.CostSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CostSweepTest {
    @Test fun aPartsPriceIsTheDifferenceToTheFullPictureAroundIt() {
        val s = CostSweep()
        repeat(3 * 30 * 5) {
            val total = if (s.cut == CostSweep.Cut.COLOURS) 8.0 else 10.0
            s.gpu(s.tag, total, 5.0, 3.0)
            s.step(1.0 / 30)
        }
        assertTrue(s.lines("teszt").any { it.startsWith("    színhangulat + lombfény: GPU 2.00 ms") })
    }

    @Test fun aStoppedRunStartsAgainWithTheFullPicture() {
        val s = CostSweep()
        repeat(120) { s.step(1.0 / 30) }
        s.pause()
        assertEquals(CostSweep.Cut.NONE, s.cut)
        assertEquals(-1, s.tag)
    }
}
