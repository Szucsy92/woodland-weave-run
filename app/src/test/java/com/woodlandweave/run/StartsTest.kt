/*
 * Woodland Weave Run - StartsTest.kt
 * Tests: where a run begins (sim/Starts.kt): in the land that was asked for, on free ground with a free way before him, another land every time when it is random, and every mode gets off from there.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class StartsTest {
    @After fun tidy() = Footing.none()

    @Test fun everyLandHasItsStarts() {
        val r = Random(5)
        for (p in StartPlace.values()) {
            if (p == StartPlace.RANDOM || p == StartPlace.CHOOSE) continue
            val all = List(40) { Starts.pick(p, -1, r) }
            for (a in all) { assertEquals(p.label, p.land, a.land); assertEquals(p.label, p.land, Wilds.kind(a.x, a.z)); assertTrue(p.label, Wilds.free(a.x, a.z)) }
            if (p == StartPlace.CENTRE) assertTrue(all.all { it.x == 0.0 && it.z == 0.0 && it.heading == 0.0 })
            else assertTrue("${p.label}: ${all.distinctBy { it.x to it.z }.size} places", all.distinctBy { (it.x / 20).toInt() to (it.z / 20).toInt() }.size > 30)
        }
    }

    @Test fun aRandomStartIsInAnotherLandEveryTime() {
        val r = Random(9); var last = Wilds.WOOD; val seen = IntArray(Wilds.LANDS)
        repeat(200) { val a = Starts.pick(StartPlace.RANDOM, last, r); assertTrue("land $last twice running", a.land != last); last = a.land; seen[last]++ }
        println("starts by land: ${seen.toList()}"); assertTrue(seen.toList().toString(), seen.all { it >= 12 })
    }

    @Test fun theMenusRowGoesRound() {
        var p = StartPlace.RANDOM; val seen = LinkedHashSet<StartPlace>(); repeat(StartPlace.values().size) { seen += p; p = p.step(1) }
        assertEquals(StartPlace.RANDOM, p); assertEquals(StartPlace.values().size, seen.size); assertEquals(StartPlace.VOLCANO, StartPlace.RANDOM.step(-1))
    }

    /** From every kind of start, in every mode: he stands there, and straight on he hits nothing for the first seconds; in Follow the orb passes him and is before him. */
    @Test fun everyModeGetsOffFromThere() {
        val r = Random(21); val dt = 1.0 / 60
        for (p in StartPlace.values()) for (mode in listOf(GameMode.CLASSIC, GameMode.SURVIVE, GameMode.FOLLOW, GameMode.FREEROAM)) for (d in Difficulty.values()) {
            Footing.none(); val a = Starts.pick(p, -1, r); val s = Simulation(); s.start = a; s.reset(d, mode, Phase.MENU); beginRun(s); val what = "${p.label} $mode $d at ${a.x.toInt()}, ${a.z.toInt()}"
            assertEquals(what, a.x, s.x, 0.0); assertEquals(what, a.heading, s.heading, 0.0)
            var kx = Int.MIN_VALUE; var kz = 0; var lv = -1; var lost = false
            for (i in 0 until (if (mode == GameMode.FOLLOW) 300 else 180)) {
                Footing.forest(s.x, s.z); val cx = floor(s.x / CELL).toInt(); val cz = floor(s.z / CELL).toInt()
                if (cx != kx || cz != kz || lv != Footing.level) { kx = cx; kz = cz; lv = Footing.level; s.trees = Footing.stand(treesAround(cx, cz, levelOf(d).treeGap)).round }
                if (mode == GameMode.FOLLOW && i > 150) { s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0 }
                stepSimulation(s, 0.0, dt); Footing.track(s, dt); if (i < 150) assertEquals("$what: he hits something after ${i / 60.0} s", 0, s.hits); lost = lost || s.phase == Phase.FALLING
            }
            assertTrue(what, !lost); val dx = -sin(s.heading); val dz = -cos(s.heading); val gone = (s.x - a.x) * -sin(a.heading) + (s.z - a.z) * -cos(a.heading); assertTrue("$what: $gone m on", gone > 8)
            if (mode == GameMode.FOLLOW) { val on = (s.fox - s.x) * dx + (s.foz - s.z) * dz; assertTrue("$what: the orb is $on m before him", on > 4); assertTrue(what, abs(atan2(s.fox - s.x, s.foz - s.z)).isFinite()) }
        }
    }

    /** What a run starts with does not go by the way he faces: turned round, the orb of Follow comes from the same side behind him. */
    @Test fun theOrbComesFromBehindWhicheverWayHeFaces() {
        for (h in listOf(0.0, 1.1, 2.6, -2.0)) {
            val s = Simulation(); s.start = Start(300.0, -200.0, h, Wilds.WOOD); s.reset(Difficulty.NORMAL, GameMode.FOLLOW, Phase.MENU)
            assertTrue("in the menu it is before him", (s.fox - s.x) * -sin(h) + (s.foz - s.z) * -cos(h) > 5); beginRun(s)
            assertTrue((s.fox - s.x) * -sin(h) + (s.foz - s.z) * -cos(h) < 0); assertEquals(s.foLat0, (s.fox - s.x) * cos(h) + (s.foz - s.z) * -sin(h), 1e-9)
        }
    }

    /** The starts that are ready beforehand: one in every land, its ground with it; what is taken is gone and comes again. */
    @Test fun theShelfHasEveryLandReady() {
        var made = 0; val shelf = StartShelf { x, z -> made++; Footing.bake(x, z) }
        assertNull(shelf.take(StartPlace.DUNES, -1)); shelf.fill(StartPlace.DUNES) { true }
        assertEquals(StartPlace.values().size - 1, shelf.size); assertEquals(shelf.size, made)
        val a = shelf.take(StartPlace.CANYON, -1)!!; assertEquals(StartPlace.CANYON.land, a.start.land); assertEquals(a.start.x, a.ground.x, 1e-9); assertEquals(a.start.z, a.ground.z, 1e-9); assertNull(shelf.take(StartPlace.CANYON, -1))
        repeat(4) { val b = shelf.take(StartPlace.RANDOM, StartPlace.MOUNTAIN.land)!!; assertTrue(b.start.land != StartPlace.MOUNTAIN.land) }
        var more = 2; shelf.fill(StartPlace.CANYON) { more-- > 0 }; assertEquals("it stops when the menu closes", StartPlace.values().size - 1 - 5 + 2, shelf.size)
        shelf.clear(); assertEquals(0, shelf.size)
    }
}
