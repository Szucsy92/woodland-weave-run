/*
 * Woodland Weave Run - WorldMapTest.kt
 * The map one begins from (sim/WorldMap.kt, 7.9.0): what is under a finger stays under it, who comes near enough comes down to the ground and stands there, the orb begins where it is put or right by it,
 * and the map shows the world as it is (world/MapPaint.kt).
 */
package com.woodlandweave.run

import com.woodlandweave.run.input.TwoFingers
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class WorldMapTest {
    private fun rest(m: WorldMap, s: Double = 3.0) { var t = 0.0; while (t < s) { m.step(1.0 / 60); t += 1.0 / 60 } }

    @Test fun whatIsUnderTheFingerStaysThere() {
        val m = WorldMap(100.0, -200.0); rest(m, 5.0); assertFalse(m.live)
        for ((u, v) in listOf(.0 to .0, .4 to -.3, -.5 to .1)) { val p = m.pick(u, v)!!; val q = m.project(p.x, p.y, p.z, V3()); assertEquals(u, q.x, .003); assertEquals(v, q.y, .003) }
        val p = m.pick(.2, -.1)!!; for (k in 1..12) { m.drag(.2 - (k - 1) * .02, -.1 + (k - 1) * .01, .2 - k * .02, -.1 + k * .01); m.step(1.0 / 60) }; rest(m); val q = m.project(p.x, p.y, p.z, V3()); assertTrue("dragged to ${q.x} ${q.y}", hypot(q.x + .04, q.y - .02) < .06)
        val z = m.pick(-.3, .1)!!; val far = m.dist; repeat(10) { m.zoom(1.1, -.3, .1); m.step(1.0 / 60) }; rest(m); val r = m.project(z.x, z.y, z.z, V3()); assertTrue("nearer", m.dist < far * .45); assertTrue("zoomed to ${r.x} ${r.y}", hypot(r.x + .3, r.y - .1) < .12)
    }
    @Test fun itTiltsAndTurnsAllTheWay() {
        val m = WorldMap(0.0, 0.0); rest(m, 5.0); m.lean(-2.0); rest(m); assertEquals("from straight above", 0.0, m.tilt, .01); m.lean(3.0); rest(m); assertTrue("nearly level ${m.tilt}", m.tilt in .95..1.45)
        val t = m.turn; repeat(20) { m.twist(2 * PI / 20) }; rest(m); assertEquals(t + 2 * PI, m.turn, .01); m.north(); rest(m, 4.0); assertEquals(0.0, abs(Math.IEEEremainder(m.turn, 2 * PI)), .02)
        for (k in 0..200) { m.step(1.0 / 60); assertTrue(m.eye.y > Wilds.floor(m.eye.x, m.eye.z) + 1) }
    }
    @Test fun whoComesNearStandsOnTheGround() {
        val m = WorldMap(300.0, 200.0); rest(m, 5.0); var low = 0
        repeat(40) { m.zoom(1.25, 0.0, 0.0); m.step(1.0 / 60) }; rest(m, 1.0); assertFalse("not before its ground is there", m.live); assertTrue(m.dist >= WorldMap.DIVE - .5)
        m.ready = true; m.zoom(1.3, 0.0, 0.0); for (k in 0 until 180) { m.step(1.0 / 60); if (m.dist in 12.0..45.0) low++ }; assertTrue(m.live && m.looks); assertTrue("$low frames between the crowns", low in 5..70); assertEquals(Wilds.floor(m.x, m.z) + WorldMap.EYES, m.eye.y, .3)
        // one finger looks all the way round, and up into the crowns; the place stays
        val x = m.x; val t = m.turn; repeat(60) { m.drag(0.0, 0.0, .1, 0.0); m.step(1.0 / 60) }; rest(m, 1.0); assertTrue("round ${m.turn - t}", m.turn - t > 2 * PI); assertEquals(x, m.x, 1e-6); repeat(30) { m.drag(0.0, 0.0, 0.0, -.1); m.step(1.0 / 60) }; rest(m, 1.0); assertTrue("up ${m.tilt}", m.tilt > 2.2)
        m.drag(0.0, 0.0, 0.0, .75); rest(m, 1.0); val at = V3(m.x, 0.0, m.z); m.walk(0.0, -.2); rest(m); val gone = hypot(m.x - at.x, m.z - at.z); assertTrue("walked $gone m", gone in .5..45.5); assertTrue(m.looks)
        // the orb let go of before the sky falls to the ground under it; and while the view stands still the place under the finger is the place it comes to
        repeat(12) { m.drag(0.0, 0.0, 0.0, -.05) }; rest(m, 1.0); assertNull("the sky", m.pick(.1, .45)); val fallen = m.below(.1, .45); assertNotNull(fallen); val on = m.project(fallen!!.x, fallen.y, fallen.z, V3()); assertEquals(.1, on.x, .02); assertTrue(on.y < .45)
        m.zoom(.8, 0.0, 0.0); rest(m); assertFalse(m.live); assertEquals(WorldMap.UP, m.dist, 2.0)
    }
    @Test fun itFliesToTheOrb() {
        val m = WorldMap(1900.0, 0.0); rest(m, 5.0); m.flyTo(-1900.0, 60.0, 1.0, 4.0); var t = 0.0; var far = 0.0
        while (!m.landed && t < 6) { val x = m.x; m.step(1.0 / 60); far += abs(m.x - x); t += 1.0 / 60; if (t > 3) m.ready = true }; assertTrue("$t s", m.landed && t > 3); assertTrue("the short way round the world: $far m", far < 320); assertEquals(0.0, Wilds.near(m.x + 1900), .01); assertEquals(1.0, m.turn, .01); assertTrue(m.live)
    }
    @Test fun theOrbBeginsWhereItIsPut() {
        val r = Random(4); var n = 0; var near = 0; var no = 0
        repeat(400) { val x = (r.nextDouble() - .5) * 5000; val z = (r.nextDouble() - .5) * 5000; val h = r.nextDouble() * 6; val s = Starts.by(x, z, h) { no++ }; if (s != null) { n++; val d = hypot(Wilds.near(s.x - x), Wilds.near(s.z - z)); if (d < 6) near++; assertTrue("$d m off", d < 25)
            assertTrue(Wilds.deep(s.x, s.z) < 0 && Volcano.gap(s.x, s.z) > 5); assertTrue("in a trunk", treesAround(Math.floor(s.x / CELL).toInt(), Math.floor(s.z / CELL).toInt(), Difficulty.values().maxOf { levelOf(it).treeGap }, 2).none { hypot(it.x - s.x, it.z - s.z) < it.outline.first }) } }
        println("$n of 400 places can be begun at, $near of them right there, $no not"); assertTrue(n > 340 && near > n * .85)
        val p = Wilds.ponds.maxBy { it.reach }; var why: Starts.No? = null; Starts.by(Volcano.X, Volcano.Z, 0.0) { why = it }; assertEquals(Starts.No.LAVA, why); assertTrue(Wilds.deep(p.x, p.z) > -99)
    }
    /** Whoever comes down by a cave stands on its hill or before it, never in the rock; on foot he goes in by its mouth and stays between the walls (8.0.1). */
    @Test fun nobodyStandsInTheRock() {
        var n = 0; var wrong = 0; var deep = 0
        for (c in Wilds.caves.take(12)) { val p = Footing.bake(c.x, c.z); val near = treesAround(Math.floor(c.x / CELL).toInt(), Math.floor(c.z / CELL).toInt(), 1.2, 6); val foot = MapFoot({ p }) { _, _ -> near }; val l = c.built.line; val q = p.caves.first { it.cave === c }; val out = DoubleArray(1)
            for (i in -6..6) for (j in -6..6) { val g = foot.land(c.x + i * 11.0, c.z + j * 11.0); val x = g[0]; val z = g[1]; val y = foot.height(x, z); n++
                assertTrue("in a trunk", near.none { hypot(it.x - x, it.z - z) < it.outline.first + 1.0 }); if (y < p.terrain.height(x, z) - .01) wrong++
                val k = c.place(x - q.sx, z - q.sz, WildCave.COVER, out); if (k >= 0 && c.roofed(k)) { deep++; if (y < c.top(k, out[0], x - q.sx, z - q.sz) - .01) wrong++ } }
            // in by one mouth and out by the other, a few metres at a time, trying to go through the wall now and then
            val a = c.built.first; val b = c.built.last; var x = l.x[a] - l.tx[a] * 14 + q.sx; var z = l.z[a] - l.tz[a] * 14 + q.sz; foot.land(x, z); var dark = 0.0; var inside = 0
            for (k in a..b step 3) { val side = if (k % 7 == 0) 30.0 else 0.0; val g = foot.go(x, z, l.x[k] + q.sx + l.tz[k] * side, l.z[k] + q.sz - l.tx[k] * side); x = g[0]; z = g[1]; dark = maxOf(dark, foot.dark(x, z))
                val o = c.place(x - q.sx, z - q.sz, WildCave.COVER, out); if (o >= 0 && c.roofed(o) && !foot.top) { inside++; assertTrue("cave ${c.number}: ${out[0]} m aside of ${l.half[o]}", abs(out[0]) < l.half[o] + .5); assertEquals(p.terrain.height(x, z), foot.height(x, z), .8) } }
            assertTrue("cave ${c.number}: $inside in it, dark $dark", inside > 5 && dark > .3) }
        println("$n places round 12 caves, $deep of them on a hill over a vault, $wrong in the rock"); assertEquals(0, wrong); assertTrue(deep > 100)
    }
    @Test fun theNamesStayWithTheirPlaces() {
        val m = WorldMap(100.0, -200.0); rest(m, 5.0); val big = MapNames.all.filter { it.big }; println(big.joinToString { "${it.text} ${it.x.toInt()} ${it.z.toInt()}" })
        for (l in StartPlace.entries) if (l.land >= 0) assertTrue(l.label, big.any { it.text == l.label.uppercase() }); for (n in big) assertEquals(n.text, StartPlace.entries.first { it.label.uppercase() == n.text }.land, Wilds.kind(n.x, n.z))
        var seen = 0
        fun check() { val q = V3(); for (n in MapNames.all) { MapNames.at(m, n, q); if (q.z < .3 || abs(q.x) > .9 || abs(q.y) > .45) continue; seen++; val p = m.project(n.x, n.y, n.z, V3()); assertEquals(p.x, q.x, 1e-9); assertEquals(p.y, q.y, 1e-9)
            if (n.big) { val g = m.pick(q.x, q.y); if (g != null) assertTrue("${n.text} lies ${hypot(Wilds.near(g.x - n.x), Wilds.near(g.z - n.z))} m off", hypot(Wilds.near(g.x - n.x), Wilds.near(g.z - n.z)) < 260) } } }
        check(); val a = MapNames.at(m, big[0], V3()); m.drag(.0, .0, .25, -.1); rest(m); check(); val b = MapNames.at(m, big[0], V3()); assertTrue("it goes along", hypot(a.x - b.x, a.y - b.y) > .1); m.twist(1.2); rest(m); check(); m.zoom(1.5, .1, .1); rest(m); check(); repeat(30) { m.drag(.0, .0, .3, .1); rest(m, .3); check() }; assertTrue("$seen", seen > 60)
    }
    @Test fun twoFingersKnowWhatTheyDo() {
        val f = TwoFingers(20f); f.begin(100f, 500f, 400f, 500f); var m = f.move(101f, 490f, 401f, 492f); assertEquals(TwoFingers.Way.NONE, m.way); for (k in 1..10) m = f.move(100f, 490f - k * 10, 402f, 492f - k * 11); assertEquals(TwoFingers.Way.TILT, m.way); m = f.move(40f, 390f, 500f, 380f); assertEquals("a tilt stays one", 1f, m.zoom, 0f)
        f.begin(100f, 500f, 400f, 500f); var z = 1f; for (k in 1..10) { m = f.move(100f - k * 10, 500f, 400f + k * 10, 500f); z *= m.zoom }; assertEquals(TwoFingers.Way.PINCH, m.way); assertTrue("$z", z in 1.35f..1.7f)
        f.begin(100f, 500f, 400f, 500f); var t = 0f; for (k in 1..10) { val a = k * .1; m = f.move((250 - 150 * kotlin.math.cos(a)).toFloat(), (500 - 150 * kotlin.math.sin(a)).toFloat(), (250 + 150 * kotlin.math.cos(a)).toFloat(), (500 + 150 * kotlin.math.sin(a)).toFloat()); t += m.twist }; assertEquals(TwoFingers.Way.PINCH, m.way); assertTrue("$t", t in .7f..1.01f)
    }
    @Test fun theMapShowsTheWorld() {
        val t0 = System.nanoTime(); val p = MapPaint(); println("painted in ${(System.nanoTime() - t0) / 1000000} ms"); fun at(b: java.nio.ByteBuffer, x: Double, z: Double, c: Int): Int { val q = Wilds.SIZE / MapPaint.N; return b.get(((Math.floorMod(Math.round(z / q).toInt() + MapPaint.N / 2, MapPaint.N)) * MapPaint.N + Math.floorMod(Math.round(x / q).toInt() + MapPaint.N / 2, MapPaint.N)) * 4 + c).toInt() and 255 }
        assertTrue("lava in the crater", at(p.shape, Volcano.X, Volcano.Z, 2) > 200); assertTrue("none in the wood", at(p.shape, 0.0, 0.0, 2) == 0); assertTrue("trees there", at(p.shape, 60.0, 60.0, 3) > 60)
        for (q in Wilds.ponds) if (Wilds.land(q.x, q.z) < q.level - 1) assertTrue("water at ${q.x} ${q.z}", at(p.colour, q.x, q.z, 3) > 150)
        val g = Sights.all.first { it.kind == SightKind.SUMMIT && it.land == Wilds.MOUNTAIN }; assertTrue("snow on the mountain", at(p.colour, g.x, g.z, 2) > 60)
        // kept on the phone and read again it is the same; and a file that is broken does no harm
        val f = java.io.File.createTempFile("map-", ".t"); f.delete()
        try {
            MapPaint.store = f; val a = MapPaint.get(true); assertTrue(f.exists()); val b = MapPaint.get(true); for ((u, v, w) in listOf(Triple(p.colour, a.colour, b.colour), Triple(p.shape, a.shape, b.shape), Triple(p.leaves, a.leaves, b.leaves))) { for (q in listOf(v, w)) assertTrue(u.duplicate().clear() == q.duplicate().clear()) }
            assertTrue(p.height.contentEquals(b.height)); f.writeBytes(ByteArray(900)); assertTrue(p.height.contentEquals(MapPaint.get(true).height)); println("kept in ${f.length() / 1024} kB")
        } finally { MapPaint.store = null; f.delete() }
    }
}
