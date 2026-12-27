/*
 * Woodland Weave Run - SignsTest.kt
 * The signs in the stones (gl/Signs.kt, 8.0.0): every land has its orb's colour, as bright to the eye as the others, and one of the three patterns; and the light a stone throws never jumps.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Signs
import com.woodlandweave.run.world.Wilds
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

class SignsTest {
    private fun of(land: Int) = FloatArray(3) { Signs.table[land * 4 + it] }

    @Test fun everyLandHasItsColour() {
        assertEquals(Wilds.LANDS * 4, Signs.table.size)
        for (l in 0 until Wilds.LANDS) { val c = of(l); assertTrue("land $l: ${c.toList()}", c.all { it in 0f..1.75f } && Signs.eye(c) in .14f.. .46f); assertTrue(Signs.table[l * 4 + 3] in listOf(0f, 1f, 2f)) }
        fun most(l: Int) = of(l).let { c -> (0..2).maxByOrNull { c[it] }!! }
        val red = of(Wilds.VOLCANIC); assertTrue("red by the volcano ${red.toList()}", red[0] > 5 * red[1] && red[0] > 5 * red[2]); assertEquals("blue on the mountain", 2, most(Wilds.MOUNTAIN)); assertEquals("green in the canyon", 1, most(Wilds.CANYON))
        val violet = of(Wilds.DUSK); assertTrue(violet[2] > 4 * violet[1] && violet[0] > 4 * violet[1]); val gold = of(Wilds.DUNES); assertTrue(gold[0] > 3 * gold[2] && gold[1] > 3 * gold[2]); val pale = of(Wilds.WOOD); assertTrue(pale.max() < 1.6f * pale.min())
    }
    @Test fun theLightNeverJumps() {
        assertEquals(0.0, Signs.light(Signs.WAKES), 1e-9); assertEquals(1.0, Signs.light(1.0), 1e-9); assertEquals(0.0, Signs.weight(Signs.WAKES + 1), 0.0); assertTrue("the nearest one counts", Signs.weight(3.0) > 8 * Signs.weight(7.0))
        // past one stone and on to the next, 10 m on: where the light stands and how strong it is go softly
        fun at(x: Double): Pair<Double, Double> { val a = Signs.far(x, 3.0, 0.0, 0.0); val b = Signs.far(x, 3.0, 10.0, 0.0); val p = Signs.weight(a); val q = Signs.weight(b); return 10 * q / (p + q) to Signs.light(minOf(a, b)) }
        var was = at(-8.0); var x = -8.0; while (x < 18) { x += .14; val n = at(x); assertTrue("at $x", abs(n.first - was.first) < .8 && abs(n.second - was.second) < .03); was = n }
    }
    /** The picture goes round without a seam: across it the lines go on as anywhere. */
    @Test fun thePatternsGoRound() {
        val i = ImageIO.read(listOf("src/main/assets/signs.png", "app/src/main/assets/signs.png", "/home/claude/ww/app/src/main/assets/signs.png").map { File(it) }.first { it.exists() }); val n = i.width; assertEquals(n, i.height)
        for (c in 0..2) { fun at(x: Int, y: Int): Int { return (i.getRGB(x, y) shr (16 - 8 * c)) and 255 }; var most = 0; var within = 0
            for (k in 0 until n) { most = maxOf(most, abs(at(0, k) - at(n - 1, k)), abs(at(k, 0) - at(k, n - 1))); within = maxOf(within, abs(at(n / 2, k) - at(n / 2 + 1, k)), abs(at(k, n / 2) - at(k, n / 2 + 1))) }
            assertTrue("pattern $c: $most over the seam, $within elsewhere", most <= within + 12) }
    }
}
