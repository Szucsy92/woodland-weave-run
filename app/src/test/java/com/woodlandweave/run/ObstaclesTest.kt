/*
 * Woodland Weave Run - ObstaclesTest.kt
 * Tests: everything that stands in the world has an outline, and the orbs keep to it (5.7.0). The Follow orb goes round standing stones and pillars, the caves' walls and crystals and the lava as it
 * goes round trunks, smoothly; the Racer's computer orbs look out for the boulders and the crystals, and no orb rolls through a cluster of crystals.
 */
package com.woodlandweave.run

import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.gl.TreeStand
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class ObstaclesTest {
    @After fun tidy() = Footing.none()

    /** How far a stone, as it is drawn, reaches from its middle between the heights the orb is seen at. */
    private fun drawn(t: Tree, high: Double): Double {
        val pillar = t.id[0] == 'p'; val mesh = Geo.standingStone(if (pillar || TreeStand.shape(t.x, t.z) < 2) 0 else 1, pillar); val m = FloatArray(32); TreeStand.composeStone(m, t.x, t.z, t.scale, high) { _, _ -> 0.0 }
        fun at(k: Int): DoubleArray { val x = mesh.pos[k * 3]; val y = mesh.pos[k * 3 + 1]; val z = mesh.pos[k * 3 + 2]; return doubleArrayOf((m[0] * x + m[4] * y + m[8] * z + m[12]).toDouble(), (m[1] * x + m[5] * y + m[9] * z + m[13]).toDouble(), (m[2] * x + m[6] * y + m[10] * z + m[14]).toDouble()) }
        var r = 0.0; val w = 13
        for (j in 0 until 11) for (c in 0..12) { val a = at(j * w + c); val b = at((j + 1) * w + c); for (e in 0..6) { val u = e / 6.0; val y = a[1] + (b[1] - a[1]) * u; if (y in 0.7..1.75) r = max(r, hypot(a[0] + (b[0] - a[0]) * u - t.x, a[2] + (b[2] - a[2]) * u - t.z)) } }
        return r
    }
    @Test fun aStonesOutlineIsWhatOneSees() {
        val r = Random(3); var spare = 0.0; var n = 0
        repeat(400) { k ->
            val x = -1300.0 + r.nextDouble() * 400; val z = -1300.0 + r.nextDouble() * 400; val t = Tree(x, z, .75 + r.nextDouble() * .9, if (k % 3 == 0) "p$k:1" else "$k:1"); if (!t.stone()) return@repeat
            val need = drawn(t, if (t.id[0] == 'p') 12.5 else 3.0 + 4 * r.nextDouble()); val has = t.outline.first - 0.16; n++
            assertTrue("${t.id}: outline $has m, it is drawn $need m wide", has > need - .08); spare += has - need
        }
        assertTrue("$n stones", n > 100); assertTrue("on average ${spare / n} m too wide", spare / n < .55)
        // a tree of the wood is what it was
        val tree = Tree(7.0, 40.0, 1.0, "1:6"); assertTrue(!tree.rock); assertEquals(tree.collisionRadii, tree.outline)
    }

    /** Follow, in every land: he runs after the orb, and where it is drawn there is nothing else. */
    @Test fun theFollowOrbGoesThroughNothing() {
        val coming = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }; val r = Random(77); val dt = 1.0 / 60
        var time = 0.0; var stone = 0.0; var wall = 0.0; var glass = 0.0; var lava = 0.0; var jolts = 0; var lost = 0; var inCave = 0.0
        for (place in StartPlace.values().drop(1)) for (run in 0 until 5) {
            val d = Difficulty.values()[run % 3]; Footing.none(); val s = Simulation(); s.start = Starts.pick(place, -1, r); s.reset(d, GameMode.FOLLOW, Phase.MENU); beginRun(s); s.foPhase = run * .371 + .13; s.foPlan = run % FOLLOW_PLANS
            var kx = Int.MIN_VALUE; var kz = 0; var lv = -1; var steer = 0.0; var px = 0.0; var pz = 0.0; var vx = 0.0; var vz = 0.0; var stones = emptyList<Tree>()
            for (i in 0 until 60 * 50) {
                Footing.forest(s.x, s.z); (coming.get(Footing) as java.util.concurrent.Future<*>?)?.get(); val cx = floor(s.x / CELL).toInt(); val cz = floor(s.z / CELL).toInt()
                if (cx != kx || cz != kz || lv != Footing.level) { kx = cx; kz = cz; lv = Footing.level; s.trees = Footing.stand(treesAround(cx, cz, levelOf(d).treeGap)).round; stones = s.trees.filter { it.stone() } }
                s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0
                var b = atan2(-(s.fox - s.x), -(s.foz - s.z)) - s.heading; b = atan2(sin(b), kotlin.math.cos(b)); steer += ((if (s.foIntro) 0.0 else (-b * 2).coerceIn(-1.0, 1.0)) - steer) * (1 - exp(-dt / .12))
                stepSimulation(s, steer, dt); Footing.track(s, dt); if (s.phase == Phase.FALLING) { lost++; break }; if (s.phase != Phase.RUNNING) continue
                time += dt; val x = s.foDrawX; val z = s.foDrawZ
                if (stones.any { hypot(it.x - x, it.z - z) < it.outline.first - .16 }) stone += dt
                if (Volcano.gap(x, z) < 0) lava += dt
                if (!Footing.orbTop) for (q in Footing.patch!!.caves) { val c = q.cave; val k = c.place(x - q.sx, z - q.sz, WildCave.COVER); if (k < 0) continue
                    if (c.roofed(k)) { inCave += dt; if (abs(c.side) > c.built.line.half[k] + 2.0) wall += dt }
                    if (c.built.placed.rocks.any { it.crystal && hypot(it.x + q.sx - x, it.z + q.sz - z) < it.r }) glass += dt }
                if (i > 260) { val ux = (x - px) / dt; val uz = (z - pz) / dt; if (hypot(ux - vx, uz - vz) > 8) jolts++; vx = ux; vz = uz } else { vx = (x - px) / dt; vz = (z - pz) / dt }; px = x; pz = z
            }
        }
        println("Follow: ${time.toInt()} s, ${inCave.toInt()} s in caves; in a stone %.2f s, a wall %.2f, crystals %.2f, lava %.2f; $jolts jolts, $lost lost".format(stone, wall, glass, lava))
        assertTrue("in stones for $stone s", stone < .1); assertTrue("in crystals for $glass s", glass < .1); assertTrue("in the lava for $lava s", lava < .1); assertTrue("in the caves' walls for $wall s", wall < time * .001)
        assertTrue("$jolts jolts in $time s", jolts < time / 12); assertTrue("$lost runs lost", lost <= 1)
    }

    /** Up on the hill over a cave the orb is on the hill while he is still before it, and in the cave it is in the cave. */
    @Test fun theOrbHasALevelOfItsOwn() {
        val c = Wilds.caves[0]; val l = c.built.line; val i = (c.built.first + 6); val h = hypot(l.tx[i], l.tz[i])
        for (low in listOf(true, false)) {
            Footing.none(); val s = Simulation(); s.mode = GameMode.FOLLOW; s.phase = Phase.RUNNING; val b = l.at(l.s[c.built.first] - 14); s.x = l.x[b]; s.z = l.z[b]; Footing.forest(s.x, s.z)
            // it comes along the way into the mouth, or down the hill from behind over it
            val from = if (low) l.at(l.s[c.built.first] - 5) else i; s.fox = l.x[from] + (if (low) 0.0 else -l.tz[from] / h * 40); s.foz = l.z[from] + (if (low) 0.0 else l.tx[from] / h * 40)
            for (k in 0..120) { val u = k / 120.0; s.fox = s.fox + (l.x[i] - s.fox) * u * .2; s.foz = s.foz + (l.z[i] - s.foz) * u * .2; Footing.track(s, 1.0 / 60) }
            if (low) { assertTrue(!Footing.orbTop); assertEquals(l.y[i], Footing.orbGround(s.fox, s.foz), 1.5) }
            else if (Footing.orbTop) assertTrue(Footing.orbGround(s.fox, s.foz) > l.y[i] + l.roof[i] * .8)
        }
    }

    /** He comes over the bank of a cave's open roof against the rock beside the way: it stops him, he is not swept into the cave. */
    @Test fun nobodyIsSweptThroughTheRock() {
        var worst = 0.0; var n = 0; val coming = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }
        for (c in Wilds.caves) { val l = c.built.line; val open = (c.built.first..c.built.last).filter { !c.roofed(it) }; if (open.isEmpty()) continue
            for (sg in listOf(-1, 1)) for (dir in listOf(-1, 1)) {
                val i = open[open.size / 2]; val h = hypot(l.tx[i], l.tz[i]); val s = Simulation(); s.mode = GameMode.CLASSIC; Footing.none(); val side = sg * (l.half[i] + 7)
                s.x = l.x[i] - l.tz[i] / h * side; s.z = l.z[i] + l.tx[i] / h * side; Footing.forest(s.x, s.z); n++
                for (k in 0 until 180) { val x = s.x; val z = s.z; s.x += l.tx[i] / h * dir * .2; s.z += l.tz[i] / h * dir * .2; Footing.forest(s.x, s.z); (coming.get(Footing) as java.util.concurrent.Future<*>?)?.get(); Footing.track(s, 1.0 / 60); worst = max(worst, hypot(s.x - x, s.z - z)) }
            }
        }
        assertTrue("$n banks", n > 20); assertTrue("moved $worst m in a step", worst < .5)
    }

    @Test fun theComputerOrbsLookOutForRocks() {
        val c = CourseCatalog.specs.indexOfFirst { it.id == "forest" }; val s = Simulation(); s.trackId = c; s.raceField = aiField(3, Difficulty.HARD); s.reset(Difficulty.HARD, GameMode.RACE, Phase.MENU); beginRun(s); s.throttle = false; s.brake = true
        val w = RaceTrack.world; val plants = w.placed.plants.map { Tree(it.x, it.z, it.scale, "c${it.x}") }; val on = HashSet<String>(); var hit = 0; var t = 0.0
        while (t < 200 && s.rivals.any { !it.race.finished }) {
            s.trees = plants.filter { p -> s.rivals.any { hypot(p.x - it.x, p.z - it.z) < 75 } }; stepRace(s, 0.0, 1.0 / 60); t += 1.0 / 60
            for ((k, v) in s.rivals.withIndex()) for ((i, q) in w.placed.rocks.withIndex()) if (hypot(q.x - v.x, q.z - v.z) < q.r + ORB_R && v.race.orb.air < .1) { if (on.add("$k:$i")) hit++ } else on.remove("$k:$i")
        }
        println("three computer orbs touched $hit rocks in three laps, ${s.rivals.map { it.race.finishTime.toInt() }}"); assertTrue("$hit touches", hit <= 32); assertTrue(s.rivals.all { it.race.finished && it.race.resets == 0 })
    }

    @Test fun noOrbRollsThroughCrystals() {
        val c = CourseCatalog.specs.indexOfFirst { it.id == "volcano" }; val s = Simulation(); s.trackId = c; s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true
        val l = RaceTrack.line; var n = 0; var worst = 9.0
        for (q in RaceTrack.world.placed.rocks.filter { it.crystal }.take(12)) {
            var i = 0; var b = 1e18; for (k in 0 until l.n) { val d = hypot(l.x[k] - q.x, l.z[k] - q.z); if (d < b) { b = d; i = k } }
            val j = l.at(l.s[i] - 9); val h = hypot(l.tx[i], l.tz[i]); val side = (-(q.x - l.x[i]) * l.tz[i] + (q.z - l.z[i]) * l.tx[i]) / h; putOnLine(s, 0, j, side.coerceIn(-l.half[j] + .4, l.half[j] - .4), 25.0); val had = s.race.resets
            var a = 9.0; for (k in 0 until 40) { stepRace(s, 0.0, 1.0 / 60); a = min(a, hypot(s.x - q.x, s.z - q.z) - q.r) }
            n++; worst = min(worst, a); assertEquals(had, s.race.resets)
        }
        assertTrue("$n clusters", n >= 6); assertTrue("an orb was $worst m from a crystal's outline", worst > ORB_R - .25)
    }
}
