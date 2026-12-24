package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/** What stands at a place is told by the place, never by the patch of ground he happens to be on (6.0.3); and a power-up hangs in the open. */
class SeamsTest {
    private val put = Footing::class.java.getDeclaredMethod("put", WildPatch::class.java).also { it.isAccessible = true }
    @After fun back() = Footing.none()
    private fun window(x: Double, z: Double) = treesAround(floor(x / CELL).toInt(), floor(z / CELL).toInt(), .57)
    private fun on(p: WildPatch) { put.invoke(Footing, p); Footing.low() }

    @Test fun noTreeComesOrGoesWithThePatch() {
        Wilds.wake(); val r = Random(5)
        // the border of the canyon and the volcano's land where it was seen, three others of the volcano's, and anywhere
        val places = ArrayList(listOf(775.0 to 603.0, 2022.0 to 656.0, -2015.0 to 1345.0, 578.0 to 1703.0)); repeat(60) { places += r.nextDouble() * 4096 - 2048 to r.nextDouble() * 4096 - 2048 }
        for ((x, z) in places) {
            val all = window(x, z); var first: Set<String>? = null
            for ((a, b) in listOf(0 to 0, 80 to -80, -80 to -80, 0 to 80)) { on(Footing.bake(x + a, z + b)); for (t in all) t.clear = 0
                val now = Footing.stand(all).round.map { it.id }.toSet(); if (first == null) first = now else assertEquals("at $x, $z on the patch $a, $b", first, now) }
        }
    }

    @Test fun aTreeBeyondTheEdgeStandsOnTheGround() {
        Wilds.wake(); var n = 0
        for ((x, z) in listOf(775.0 to 603.0, -1200.0 to 300.0, 1500.0 to -900.0, -600.0 to -1500.0)) {
            val far = Footing.bake(x - 130, z); val here = Footing.bake(x, z)
            for (t in window(x, z)) { on(far); if (far.terrain.inside(t.x, t.z)) continue; if (here.caves.any { hypot(t.x - it.sx - it.cave.x, t.z - it.sz - it.cave.z) < it.cave.len / 2 + WildCave.HILL }) continue
                val y = treeGround(t.x, t.z, false); on(here); n++; assertEquals("the tree at ${t.x}, ${t.z}", treeGround(t.x, t.z, false), y, 1.6) }
        }
        assertTrue("$n trees", n > 60)
    }

    @Test fun aPowerUpHangsInTheOpen() {
        Wilds.wake(); val r = Random(8); var n = 0; var none = 0; var old = 0
        val by = Wilds.cavesNear(0.0, 0.0, 1e5)
        for (k in 0 until 260) {
            val c = by[k % by.size]; val x = if (k % 2 == 0) r.nextDouble() * 4096 - 2048 else c.x + (r.nextDouble() - .5) * c.len; val z = if (k % 2 == 0) r.nextDouble() * 4096 - 2048 else c.z + (r.nextDouble() - .5) * c.len
            on(Footing.bake(x, z)); val s = Simulation(); s.mode = GameMode.CLASSIC; s.x = x; s.z = z; s.trees = Footing.stand(window(x, z)).round
            repeat(12) { val p = PowerUp(x + (r.nextDouble() - .5) * 90, z + (r.nextDouble() - .5) * 90, PowerUpType.BOOST, "p"); if (!PowerUpPlace.open(s, p.x, p.z)) old++
                n++; if (!PowerUpPlace.settle(s, p)) { none++; return@repeat }
                for (t in s.trees) { val d = hypot(t.x - p.x, t.z - p.z); assertTrue("$d m from ${t.id}, stone ${t.stone()}", d > (if (t.rock) t.outline.first - .16 else .45 * t.scale) + .8) }
                for (q in Footing.patch!!.caves) { val i = q.cave.place(p.x - q.sx, p.z - q.sz, WildCave.COVER); if (i >= 0) assertTrue("in a cave's wall", abs(q.cave.side) < q.cave.built.line.half[i] - 1) }
                assertTrue(Volcano.gap(p.x, p.z) >= 4) }
        }
        println("power-ups: $n, $old not at their first place, $none not at all"); assertTrue("$none of $n had no place", none < n / 5)
    }
}
