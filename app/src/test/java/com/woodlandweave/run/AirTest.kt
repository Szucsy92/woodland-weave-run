/*
 * Woodland Weave Run - AirTest.kt (unit test)
 * Tests: the one air of the game: the panorama round a place (world/Horizon.kt), the colours of a land's sky (gl/Air.kt), and that every world shader takes its light and its fog from the one
 * place they are written in (gl/Light.kt).
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Air
import com.woodlandweave.run.gl.CourseShaders
import com.woodlandweave.run.gl.Shaders
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.world.Horizon
import com.woodlandweave.run.world.Wilds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot

class AirTest {
    /** One hill in a plain: it stands where it is, as high as it is, in the band of its distance, and nowhere else. */
    @Test fun aHillStandsAgainstTheSkyWhereItIs() {
        val hx = 210.0; val hz = -120.0; val hill = { x: Double, z: Double -> 60.0 * exp(-(hypot(x - hx, z - hz) / 40).let { it * it }) }
        val r = Horizon.bake(0.0, 1.6, 0.0, 0.0, 0.0, hill); val az = ((atan2(hx, hz) / (2 * PI) + 1) % 1.0 * Horizon.N).toInt()
        assertTrue("its crest: ${r[az * 4 + 1]}", r[az * 4 + 1] in .15f..(.32f)); assertTrue(r[az * 4 + 2] < .02f)
        val back = (az + Horizon.N / 2) % Horizon.N; for (b in 0..2) assertTrue("behind him: ${r[back * 4 + b]}", r[back * 4 + b] in -.04f..0f)
    }

    /** From the start one looks at the mountain in the north, not at a wall of fog. */
    @Test fun theMountainIsSeenFromTheStart() {
        val r = Horizon.bake(0.0, Wilds.floor(0.0, 0.0) + 1.6, 0.0, 0.0, 0.0, { x, z -> Wilds.land(x, z) })
        fun top(a: Double) = r[((a / (2 * PI) + 1) % 1.0 * Horizon.N).toInt() * 4 + 2]
        assertTrue("north ${top(PI)}", top(PI) > .12f); assertTrue("south ${top(0.001)}", top(0.001) < top(PI))
    }

    /** A new panorama goes over from the old one without a jump; a jump to another place shows its own at once. */
    @Test fun thePanoramaGoesOverSoftly() {
        val h = Horizon(); val land = { x: Double, z: Double -> Wilds.land(x, z) }; fun seen(i: Int) = h.rows[i] + (h.rows[Horizon.N * 4 + i] - h.rows[i]) * h.mix
        h.follow(this, 0.0, 2.0, 0.0, .016, 0.0, 1.0, land); var last = FloatArray(Horizon.N * 4) { seen(it) }; var worst = 0f; var made = 0; var v = h.version
        for (k in 1..600) { h.follow(this, 0.0, 2.0, -k * .2, .016, 0.0, 1.0, land); Thread.sleep(1); if (h.version != v) { v = h.version; made++ }
            val now = FloatArray(last.size) { seen(it) }; for (i in now.indices) worst = maxOf(worst, abs(now[i] - last[i])); last = now }
        assertTrue("only $made new ones on 120 m", made >= 4); assertTrue("a jump of $worst", worst < .03f)
        h.follow(this, 900.0, 60.0, -900.0, .016, 0.0, 1.0, land); assertEquals(v + 1, h.version); assertEquals(1f, h.mix, 0f)
    }

    @Test fun theLandsColoursStayLight() {
        for (s in CourseCatalog.specs) {
            val day = Air.open(s.look, 1f, 0f); val night = Air.open(s.look, 0f, 0f)
            assertTrue(Air.lum(day.fog) > 4 * Air.lum(night.fog)); assertTrue("${s.id}: a black shade by day", Air.lum(day.shade) > .1f)
            val t = Air.tint(floatArrayOf(.02f, .30f, .12f), day.fog, .5f); assertEquals("a tint keeps the brightness", Air.lum(floatArrayOf(.02f, .30f, .12f)), Air.lum(t), 1e-3f)
        }
    }

    /** Behind a cliff it is day too as long as it is day (8.8.0): what light gets there is nearly white, and there is none of it at night, at dawn or in the evening's lands. */
    @Test fun aShadeByDayIsNotTheEvening() {
        val sun = floatArrayOf(3.1f, 2.7f, 2.1f); for (k in listOf(0f, .2f, .38f)) assertEquals(0f, Air.lum(Air.fill(k, sun)), 0f)
        val noon = Air.fill(1f, sun); assertTrue("${noon.toList()}", noon.max() / noon.min() < 1.4f); assertTrue(Air.lum(noon) in .08f..Air.lum(sun) * .1f); var was = 0f; for (i in 0..20) { val d = Air.day(i / 20f); assertTrue(d >= was && d <= 1f); was = d }; assertEquals(1f, was, 0f)
    }

    @Test fun everyWorldShaderHasTheSameAir() {
        for (src in listOf(Shaders.litFs(""), CourseShaders.groundFs(""), CourseShaders.WATER_FS, CourseShaders.SKY_FS, Shaders.cardFs(""), CourseShaders.CRYSTAL_FS)) {
            assertEquals(1, Regex("vec3 behind\\(vec3 d\\)").findAll(src).count()); assertEquals(1, Regex("float mist\\(float r\\)").findAll(src).count())
        }
        for (src in listOf(Shaders.litFs("#define Q_SHADOW\n"), CourseShaders.groundFs("#define Q_SHADOW\n"))) { assertEquals(1, Regex("vec2 shadeAt\\(").findAll(src).count()); assertEquals(1, Regex("float falloff\\(").findAll(src).count()) }
    }
}
