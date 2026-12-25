/*
 * Woodland Weave Run - WildsTest.kt (unit test)
 * Tests: the world of the running modes (world/Wilds.kt, sim/Footing.kt): it closes on itself, it can be run everywhere, the start is the old level wood, all eight lands
 * are there, the waters are shallow and lie in their shores, the caves are open from end to end and keep the runner inside, their hills carry him.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.Footing
import com.woodlandweave.run.sim.GameMode
import com.woodlandweave.run.sim.Simulation
import com.woodlandweave.run.sim.Tree
import com.woodlandweave.run.sim.dayGatesAround
import com.woodlandweave.run.sim.gatesAround
import com.woodlandweave.run.sim.groundHeight
import com.woodlandweave.run.sim.holesAround
import com.woodlandweave.run.sim.secretsAround
import com.woodlandweave.run.sim.stone
import com.woodlandweave.run.sim.treeGround
import com.woodlandweave.run.sim.treesAround
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

class WildsTest {
    @After fun tidy() = Footing.none()

    @Test fun theWorldHasNoEdge() {
        var worst = 0.0
        for (k in 0 until 2048) { val a = -2048.0 + k * 2
            worst = max(worst, max(abs(Wilds.land(-2048.0 - .01, a) - Wilds.land(-2048.0 + .01, a)), abs(Wilds.land(a, 2048.0 - .01) - Wilds.land(a, 2048.0 + .01))))
            assertEquals(Wilds.land(a, 137.0), Wilds.land(a + Wilds.SIZE, 137.0 - Wilds.SIZE), 1e-9) }
        assertTrue("a step of $worst m at the seam", worst < .05)
    }

    @Test fun itCanBeRunEverywhere() {
        var steep = 0; var n = 0; var worst = 0.0
        for (j in 0 until 1024) for (i in 0 until 1024) { val x = i * 4.0 - 2048; val z = j * 4.0 - 2048; val y = Wilds.land(x, z); val g = hypot(Wilds.land(x + 1, z) - y, Wilds.land(x, z + 1) - y); n++; if (g > .8) steep++; worst = max(worst, g) }
        assertTrue("$steep of $n places are steeper than 0.8", steep < n / 200); assertTrue("a wall of $worst", worst < 2.0)
    }

    @Test fun theStartIsTheOldLevelWood() {
        for (k in 0 until 400) { val a = k * .37; val r = k * .28; val x = r * cos(a); val z = r * sin(a)
            assertEquals(Wilds.bumps(x, z), Wilds.floor(x, z), 1e-9); assertEquals(Wilds.WOOD, Wilds.kind(x, z)) }
        for (t in treesAround(0, 0)) if (hypot(t.x, t.z) < 100) assertFalse(Wilds.stoneAt(t.x, t.z))
    }

    @Test fun allEightLandsAreThere() {
        val n = IntArray(Wilds.LANDS); for (j in 0 until 256) for (i in 0 until 256) n[Wilds.kind(i * 16.0 - 2048, j * 16.0 - 2048)]++
        for (q in n.indices) assertTrue("land $q has only ${n[q]} of 65536", n[q] > 65536 / 14)
        val s = FloatArray(Wilds.LANDS); for (k in 0 until 3000) { Wilds.shares(k * 13.7 - 2048, k * 7.9 - 2048, s); assertEquals(1f, s.sum(), 1e-4f) }
        var high = -1e9; for (j in 0 until 256) for (i in 0 until 256) high = max(high, Wilds.land(i * 16.0 - 2048, j * 16.0 - 2048)); assertTrue("the summit is at $high m", high > 200)
    }

    @Test fun theWatersAreShallowByTheirShoresAndDeepInTheMiddle() {
        assertTrue(Wilds.ponds.size >= 10)
        for (p in Wilds.ponds) {
            var wet = 0; var under = 0
            for (i in -40..40) for (j in -40..40) { val x = p.x + i * p.reach / 40; val z = p.z + j * p.reach / 40; val d = hypot(x - p.x, z - p.z); if (d >= p.reach - .5) continue
                val deep = p.level - Wilds.floor(x, z); val inn = Wilds.deep(x, z); if (inn < -1) assertTrue("$deep m deep where one wades", deep < .55); assertTrue("$deep m deep", deep < 5); if (deep > 0) wet++; if (deep > com.woodlandweave.run.sim.Harm.EYE) under++ }
            assertTrue("hardly any water at ${p.x}, ${p.z}", wet > 1000); assertTrue("no deep at ${p.x}, ${p.z}", under > 200)
            for (k in 0 until 90) { val a = k * .0698; assertTrue("the water at ${p.x}, ${p.z} is cut off at its reach", Wilds.floor(p.x + cos(a) * (p.reach - 1), p.z + sin(a) * (p.reach - 1)) > p.level - .1) }
        }
    }

    private fun simAt(x: Double, z: Double, mode: GameMode = GameMode.FREEROAM) = Simulation().also { it.mode = mode; it.x = x; it.z = z }

    @Test fun everyCaveIsOpenFromEndToEndAndKeepsTheRunnerInside() {
        assertTrue(Wilds.caves.size >= 20)
        for (c in Wilds.caves) {
            val b = c.built; val l = b.line
            for (i in b.first..b.last) { val y = b.ground.terrain.height(l.x[i], l.z[i]); assertTrue("cave ${c.number}: its floor is ${y - l.y[i]} m off its line", abs(y - l.y[i]) < 1.2); assertTrue("cave ${c.number} is only ${l.roof[i]} m high", l.roof[i] > 6.0) }
            // he runs through it, always pushing against the right wall
            Footing.none(); val s = simAt(l.x[0], l.z[0]); Footing.forest(s.x, s.z); var last = Double.NaN; var inside = 0
            var i = 0
            while (i < l.n - 6) {
                val t = minOf(l.n - 1, i + 6); val h = atan2(l.tz[i], l.tx[i]) + (if (i in b.first + 6..b.last - 6) .35 else 0.0); val gx = if (i in b.first + 6..b.last - 6) cos(h) else (l.x[t] - s.x) / hypot(l.x[t] - s.x, l.z[t] - s.z); val gz = if (i in b.first + 6..b.last - 6) sin(h) else (l.z[t] - s.z) / hypot(l.x[t] - s.x, l.z[t] - s.z)
                s.x += gx * .25; s.z += gz * .25; Footing.forest(s.x, s.z); Footing.track(s, 1.0 / 60)
                assertFalse("cave ${c.number}: he came to stand on its hill", Footing.top)
                val y = groundHeight(s.x, s.z); if (!last.isNaN()) assertTrue("cave ${c.number}: a step of ${y - last} m at $i", abs(y - last) < .7); last = y
                val k = c.place(s.x, s.z, 6.0); if (k >= 0) { inside++; assertTrue("cave ${c.number}: ${c.side} m aside where it is ${l.half[k]} m wide", abs(c.side) < l.half[k] + WildCave.WALL + 1.2) }
                var best = 1e9; for (q in maxOf(0, i - 3)..minOf(l.n - 1, i + 8)) { val d = hypot(l.x[q] - s.x, l.z[q] - s.z); if (d < best) { best = d; i = q } }
            }
            assertTrue(inside > 200)
        }
    }

    @Test fun theHillOverACaveCarriesHim() {
        for (c in Wilds.caves) {
            val b = c.built; val l = b.line; val i = (b.first..b.last).first { l.dark[it] > .9 }; val h = hypot(l.tx[i], l.tz[i]); val nx = -l.tz[i] / h; val nz = l.tx[i] / h
            Footing.none(); val s = simAt(l.x[i] - nx * 95, l.z[i] - nz * 95); Footing.forest(s.x, s.z); var over = 0; var last = Double.NaN
            for (k in 0 until 760) { s.x += nx * .25; s.z += nz * .25; Footing.forest(s.x, s.z); Footing.track(s, 1.0 / 60); val y = groundHeight(s.x, s.z)
                if (!last.isNaN()) assertTrue("cave ${c.number}: a step of ${y - last} m on its hill", abs(y - last) < .75); last = y; if (Footing.top && c.place(s.x, s.z, 0.0) >= 0) { over++; assertTrue(y > l.y[i] + l.roof[i]) } }
            assertTrue("cave ${c.number}: he never stood over it", over > 40)
        }
    }

    @Test fun treesByACave() {
        val c = Wilds.caves[1]; val l = c.built.line; val i = (c.built.first..c.built.last).first { l.dark[it] > .9 }
        Footing.none(); Footing.forest(l.x[i], l.z[i]); val s = simAt(l.x[i], l.z[i]); Footing.track(s, .016)
        val cell = 6.0; val all = treesAround((l.x[i] / cell).toInt(), (l.z[i] / cell).toInt()); val st = Footing.stand(all)
        assertTrue(st.over.isNotEmpty()); for (t in st.over) assertTrue(treeGround(t.x, t.z, false) > l.y[i] + 6)
        for (t: Tree in st.round) { val k = c.place(t.x, t.z, 0.0); if (k >= 0 && c.roofed(k)) assertEquals('p', t.id[0]) }
        for (t in st.round) assertFalse(c.beforeMouth(t.x, t.z) && c.place(t.x, t.z, 10.0) < 0)
    }

    /** No trunk and no stone sticks out over the edge of a cave's hill, at its mouths, at the openings of its roof, or over the cutting beside it (6.7.0). */
    @Test fun nothingHangsOverTheEdgeOfAHill() {
        val out = DoubleArray(1); var over = 0; var n = 0
        for (c in Wilds.caves.filter { it.number % 3 == 0 }) {
            Footing.none(); Footing.forest(c.x, c.z); val p = Footing.patch!!; val st = Footing.stand(treesAround((c.x / 6).toInt(), (c.z / 6).toInt(), .57, 26)); over += st.over.size
            for (t in st.over + st.round) { if (t.id[0] == 'p' || hypot(t.x - c.x, t.z - c.z) > c.len / 2 + 60) continue; n++; val r = max(t.collisionRadii.first, if (t.stone()) t.outline.first else 0.0) + .4; val y = treeGround(t.x, t.z, false)
                for (k in 0 until 16) { val x = t.x + cos(k * .3927) * r; val z = t.z + sin(k * .3927) * r; val i = c.place(x, z, WildCave.COVER, out); val under = if (i >= 0 && c.roofed(i)) max(c.top(i, out[0], x, z), p.terrain.height(x, z)) else p.terrain.height(x, z)
                    assertTrue("cave ${c.number}, ${t.id}: ${y - under} m of air under its foot", y - under < 1.3 + r) } }
        }
        assertTrue("$over trees on the hills, $n looked at", over > 300)
    }

    @Test fun nothingOfTheGameIsPutIntoWaterOrACave() {
        for (k in 0 until 400) { val x = (k % 20) * 205.0 - 2048; val z = (k / 20) * 205.0 - 2048
            for (g in gatesAround(x, z)) assertTrue(Wilds.free(g.x, g.z)); for (g in dayGatesAround(x, z)) assertTrue(Wilds.free(g.x, g.z)); for (g in holesAround(x, z)) assertTrue(Wilds.free(g.x, g.z)); for (g in secretsAround(x, z)) assertTrue(Wilds.free(g.x, g.z)) }
    }

    /** The ground drawn and stood on is the same from every patch, and level under a day gate. */
    @Test fun patchesAgreeAndGatesLieLevel() {
        val a = Footing.bake(-900.0, -1300.0); val b = Footing.bake(-830.0, -1250.0)
        for (k in 0 until 2000) { val x = -950.0 + (k % 50) * 3.1; val z = -1370.0 + (k / 50) * 4.3; assertEquals(a.terrain.height(x, z), b.terrain.height(x, z), 1e-4) }
        val g = dayGatesAround(-900.0, -1300.0).minByOrNull { hypot(it.x + 900, it.z + 1300) }!!; val p = Footing.bake(g.x, g.z).terrain; val y = p.height(g.x, g.z)
        for (k in 0 until 40) assertEquals(y, p.height(g.x + cos(k * .5) * 4.5, g.z + sin(k * .5) * 4.5), .35)
    }

    /** The pull of a black hole bends the picture far round it: none opens by a survive gate, and there are as many of them as there were. */
    @Test fun noBlackHoleStandsByASurviveGate() {
        val holes = HashMap<String, com.woodlandweave.run.sim.BlackHole>()
        for (i in -18..18) for (j in -18..18) for (h in holesAround(i * 440.0, j * 440.0)) holes[h.id] = h
        for (h in holes.values) assertTrue(h.id, gatesAround(h.x, h.z).none { kotlin.math.hypot(it.x - h.x, it.z - h.z) < 89.9 })
        assertTrue("only ${holes.size}", holes.size > 900)
    }
}
