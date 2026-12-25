/*
 * Woodland Weave Run - HillShadeTest.kt (unit test)
 * Tests: the hills' shadow (world/HillShade.kt): as long as the sun is low, away from the sun, whichever way that is, and none on open ground.
 */
package com.woodlandweave.run

import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.sim.Footing
import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.HillShade
import com.woodlandweave.run.world.Terrain
import com.woodlandweave.run.world.TerrainPatch
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HillShadeTest {
    private fun sun(compass: Double, high: Double) = floatArrayOf((sin(compass) * cos(high)).toFloat(), sin(high).toFloat(), (cos(compass) * cos(high)).toFloat())
    private fun deep(t: Terrain, s: FloatArray, x: Double, z: Double): Double { val i = Math.rint((x - t.x0) / Terrain.STEP).toInt(); val j = Math.rint((z - t.z0) / Terrain.STEP).toInt(); return s[j * t.nx + i] - t.h[j * t.nx + i].toDouble() }

    @Test fun openGroundHasNone() {
        val t = TerrainPatch.bake(0.0, 0.0, 4) { x, z -> 3 * sin(x / 60) + 2 * cos(z / 50) }
        for (c in 0 until 12) { val s = HillShade.bake(t, null, sun(c * PI / 6, .35)); for (i in s.indices) assertTrue(s[i] < t.h[i]) }
    }

    /** A round hill 20 m high: behind it, seen from the sun, its shadow ends where the sun looks over it; before and beside it there is none. */
    @Test fun aHillsShadowIsAsLongAsTheSunIsLow() {
        val t = TerrainPatch.bake(0.0, 0.0, 6) { x, z -> if (hypot(x, z) < 12) 20.0 else 0.0 }
        for (c in 0 until 16) for (high in doubleArrayOf(.25, .4)) {
            val a = c * PI / 8 + .1; val s = HillShade.bake(t, null, sun(a, high)); val long = 11 + 20 / tan(high)
            assertTrue("$c $high in", deep(t, s, -sin(a) * long * .85, -cos(a) * long * .85) > 0)
            assertTrue("$c $high out", deep(t, s, -sin(a) * long * 1.12, -cos(a) * long * 1.12) < 0)
            assertTrue("$c $high before", deep(t, s, sin(a) * 30, cos(a) * 30) < 0)
            assertTrue("$c $high beside", deep(t, s, cos(a) * 24, -sin(a) * 24) < 0)
            // (how high the shade stands: a tree at the hill's foot has its crown in the light when it looks out over it)
            assertEquals(20 - 18 * tan(high), deep(t, s, -sin(a) * 29, -cos(a) * 29), 2.0)
        }
    }

    /** On a real course at the hour it comes with: some of the way lies in the shade, most of it in the light, and it is quickly made. */
    @Test fun theForestCourseAtItsOwnHour() {
        val w = CourseWorld(0, CourseCatalog.specs[0]); val t = w.terrain; val s = HillShade.bake(w, floatArrayOf(.4508f, .3527f, -.8200f)); var way = 0; var shade = 0
        for (i in s.indices) if ((t.look[i * 4].toInt() and 255) < 120 && (t.look[i * 4 + 1].toInt() and 255) < 20) { way++; if (s[i] > t.h[i] + .3f) shade++ }
        assertTrue("$shade of $way", shade > way / 50 && shade < way / 4)
    }

    /** In the running modes (6.7.0): over a cave its hill throws the shade, by the cave's mouth lies some of it, and two pieces of the wilds say the same where both lie. */
    @Test fun theHillsOfTheWildsThrowTheirShade() {
        val c = Wilds.caves.maxBy { it.len }; val a = Footing.make(c.x, c.z); val b = Footing.make(c.x + 70, c.z - 70); val land = Footing.land(a); val i = c.built.line.let { l -> (c.built.first..c.built.last).first { l.dark[it] > .9 } }
        val gx = Math.rint((c.built.line.x[i] - a.terrain.x0) / Terrain.STEP).toInt(); val gz = Math.rint((c.built.line.z[i] - a.terrain.z0) / Terrain.STEP).toInt(); val at = gz * a.terrain.nx + gx
        assertTrue("no hill over the cave", land[at] > a.terrain.h[at] + 6); var shade = 0; var other = 0
        for (q in 0 until 8) { val s = sun(q * PI / 4, .45); val p = HillShade.over(a.terrain, land, s); val o = HillShade.over(b.terrain, Footing.land(b), s); val dx = Math.rint((a.terrain.x0 - b.terrain.x0) / Terrain.STEP).toInt(); val dz = Math.rint((a.terrain.z0 - b.terrain.z0) / Terrain.STEP).toInt()
            for (j in 0 until a.terrain.nz) for (k in 0 until a.terrain.nx) { val x = a.terrain.x0 + k * Terrain.STEP; val z = a.terrain.z0 + j * Terrain.STEP; if (hypot(x - c.x - 35, z - c.z + 35) > 90) continue
                val h = a.terrain.h[j * a.terrain.nx + k]; val u = p[j * a.terrain.nx + k] - h; val v = o[(j + dz) * b.terrain.nx + k + dx] - h; if (u > .7) shade++; if ((u > .7) != (v > .7)) other++ } }
        assertTrue("$shade places in the shade", shade > 500); assertTrue("$other of $shade places are shaded from one piece only", other < shade / 50)
    }
}
