/*
 * Woodland Weave Run - MenuLookTest.kt (unit test)
 * What was made beforehand is there in every look of the game (sim/MenuLook.kt, 8.8.0), and the one is shown that the run will begin in. And Christmas: its days, its lights on the trees and on the ground.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.BulbLight
import com.woodlandweave.run.gl.Foliage
import com.woodlandweave.run.sim.Christmas
import com.woodlandweave.run.sim.ChristmasMode
import com.woodlandweave.run.sim.MenuLook
import com.woodlandweave.run.sim.StartPlace
import com.woodlandweave.run.world.CourseCatalog
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Calendar
import kotlin.math.*

class MenuLookTest {
    private fun day(month: Int, day: Int, hour: Int = 12): Long = Calendar.getInstance().apply { clear(); set(2026, month, day, hour, 0) }.timeInMillis

    @Test fun christmasHasItsDays() {
        assertFalse(Christmas.dated(day(Calendar.DECEMBER, 23, 23))); assertTrue(Christmas.dated(day(Calendar.DECEMBER, 24, 0))); assertTrue(Christmas.dated(day(Calendar.DECEMBER, 31, 23))); assertFalse(Christmas.dated(day(Calendar.JANUARY, 1, 0)))
        assertTrue(Christmas.on(ChristmasMode.ON, day(Calendar.JULY, 1))); assertFalse(Christmas.on(ChristmasMode.OFF, day(Calendar.DECEMBER, 25)))
        // by the date: it changes while the app is open
        assertFalse(Christmas.on(ChristmasMode.AUTO, day(Calendar.DECEMBER, 23))); assertTrue(Christmas.on(ChristmasMode.AUTO, day(Calendar.DECEMBER, 24))); assertFalse(Christmas.on(ChristmasMode.AUTO, day(Calendar.JANUARY, 2)))
    }

    @Test fun theMenuLooksAsTheRunWill() {
        assertEquals(MenuLook.REAL, MenuLook.of(lifeLike = true, christmas = false)); assertEquals(MenuLook.PLAIN, MenuLook.of(lifeLike = false, christmas = false)); assertEquals(MenuLook.XMAS, MenuLook.of(lifeLike = true, christmas = true)); assertEquals(MenuLook.XMAS, MenuLook.of(lifeLike = false, christmas = true))
    }

    /** A film for every land and every course, and a picture for every course's card, in every look. */
    @Test fun everyFilmIsThereInEveryLook() {
        val at = File("src/main/assets"); if (!at.exists()) return   // (run from the app module by Gradle)
        val lands = StartPlace.entries.filter { it.ordinal >= StartPlace.CENTRE.ordinal }; assertEquals(8, lands.size)
        for (look in MenuLook.ALL) {
            val want = lands.map { "land-${it.name.lowercase()}.mp4" } + CourseCatalog.specs.map { "course-${it.id}.mp4" }
            for (f in want) { val q = File(at, "film/$look/$f"); assertTrue("$q", q.exists()); assertTrue("$q: ${q.length()}", q.length() in 150_000..2_600_000); assertEquals("$q is no film", "ftyp", String(q.inputStream().use { i -> ByteArray(8).also { i.read(it) } }, 4, 4)) }
            assertEquals("$look: films nobody asks for", want.toSet(), File(at, "film/$look").list()!!.toSet()); for (c in CourseCatalog.specs) assertTrue("$look ${c.id}", File(at, "courses/$look/${c.id}.jpg").length() > 10_000)
        }
        assertEquals(MenuLook.ALL.toSet(), File(at, "film").list()!!.toSet()); assertEquals(MenuLook.ALL.toSet(), File(at, "courses").list()!!.toSet())
    }

    /** The string of lights hangs on the pine's boughs, in either look: well out on them, all round, fewer the higher. */
    @Test fun theLightsHangOnTheBoughs() {
        for (leafy in listOf(false, true)) {
            val p = Foliage.lights(leafy); val n = p.size / 3; assertEquals(14, n); val m = if (leafy) Foliage.boughs(1) else Foliage.mesh(1, Foliage.NEAR); val low = p[1]
            for (k in 0 until n) { val x = p[k * 3]; val y = p[k * 3 + 1]; val z = p[k * 3 + 2]
                var near = 1e9; for (t in 0 until m.idx.size / 3) { val c = FloatArray(3); for (e in 0..2) for (q in 0..2) c[q] += m.pos[(m.idx[t * 3 + e].toInt() and 0xffff) * 3 + q] / 3; for (e in 0..2) { val v = (m.idx[t * 3 + e].toInt() and 0xffff) * 3; near = min(near, sqrt(((m.pos[v] - x).pow(2) + (m.pos[v + 1] - y).pow(2) + (m.pos[v + 2] - z).pow(2)).toDouble())) }; near = min(near, sqrt(((c[0] - x).pow(2) + (c[1] - y).pow(2) + (c[2] - z).pow(2)).toDouble())) }
                assertTrue("$leafy $k: $near m from the nearest leaf", near < 1.3); assertTrue("not above the ones after it by much", y > low - 2.2f); assertTrue("$k in the stem", hypot(x, z) > (if (k == n - 1) .3f else 1.2f)) }
            for (tier in 0..1) { val a = (tier * 4 until tier * 4 + 4).map { atan2(p[it * 3].toDouble(), p[it * 3 + 2].toDouble()) }.sorted(); val gaps = a.indices.map { ((a[(it + 1) % 4] - a[it]) + 2 * PI) % (2 * PI) }; assertTrue("$leafy: ${gaps.map { it * 180 / PI }}", gaps.max() < 150 * PI / 180) }
        }
    }

    /** Their light on the ground: a pool round the place below, nothing beyond its reach, and the picture repeats itself over the land without a seam. */
    @Test fun theirLightLiesWhereItFalls() {
        val c = floatArrayOf(1f, .5f, .25f); val b = BulbLight(); val cell = BulbLight.SIDE / BulbLight.N; b.begin(); assertFalse(b.any)
        for ((x, z) in listOf(3.0 to 11.0, 79.6 to .3, -912.4 to 377.7)) {
            b.begin(); b.add(x, z, c, 1.0); assertTrue(b.any); var n = 0
            for (j in 0 until BulbLight.N) for (i in 0 until BulbLight.N) { val v = b.sum[(j * BulbLight.N + i) * 3]; fun apart(k: Int, p: Double): Double { val d = abs((k + .5) * cell - p).rem(BulbLight.SIDE); return min(d, BulbLight.SIDE - d) }
                val d = hypot(apart(i, x), apart(j, z)); if (d >= BulbLight.REACH) assertEquals("$d m off", 0f, v, 0f) else { n++; assertEquals((1 - (d / BulbLight.REACH).pow(2)).pow(2).toFloat(), v, 1e-4f) }; assertEquals(v * .5f, b.sum[(j * BulbLight.N + i) * 3 + 1], 1e-5f) }
            assertTrue("$n points", n in 20..40)
        }
        b.begin(); assertTrue(b.sum.all { it == 0f }); assertTrue(BulbLight.GLSL, BulbLight.GLSL.contains("w.xz * ${1 / BulbLight.SIDE}"))
    }
}
