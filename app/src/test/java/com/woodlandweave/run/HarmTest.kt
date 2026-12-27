/*
 * Woodland Weave Run - HarmTest.kt
 * Deep water and lava (sim/Harm.kt, 5.8.0): the first touch hurts as a trunk does, then every three seconds; in water only once it closes over his head; a dip in and out is one stay; the Ghost
 * orb keeps it off; the Follow orb never leads into either.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

class HarmTest {
    private val dt = 1.0 / 60

    @Test fun atOnceAndThenEveryThreeSeconds() {
        val h = Harm(); val at = ArrayList<Double>(); for (i in 0 until 60 * 10) if (h.step(Peril.LAVA, dt)) at += i * dt
        assertEquals(4, at.size); for ((k, t) in at.withIndex()) assertEquals(k * 3.0, t, .06)
    }

    @Test fun aDipInAndOutIsOneStay() {
        val h = Harm(); var n = 0; for (i in 0 until 60 * 2) if (h.step(if (i / 12 % 2 == 0) Peril.WATER else Peril.NONE, dt)) n++
        assertEquals(1, n); for (i in 0 until 90) h.step(Peril.NONE, dt); assertTrue("back in after a breath: a new one", h.step(Peril.WATER, dt))
    }

    private fun run(x: Double, z: Double, heading: Double, seconds: Int, power: PowerUpType? = null, each: (Simulation, Double) -> Unit = { _, _ -> }): Simulation {
        Footing.none(); val s = Simulation(); s.reset(Difficulty.NORMAL, GameMode.CLASSIC, Phase.RUNNING); s.x = x; s.z = z; s.heading = heading; s.trees = emptyList()
        for (i in 0 until 60 * seconds) { if (s.phase != Phase.RUNNING) break; if (power != null) { s.powerUp = power; s.powerUpTime = 0.0 }; Footing.forest(s.x, s.z); s.trees = emptyList(); stepSimulation(s, 0.0, dt); Footing.track(s, dt); each(s, i * dt) }
        return s
    }

    @Test fun heRunsThroughTheLavaLakeAndItCostsHimDearly() {
        var first = -1.0; var out = -1.0
        val s = run(Volcano.X - 130, Volcano.Z, atan2(-1.0, 0.0), 20) { q, t -> if (first < 0 && q.hits > 0) { first = t; assertTrue("hurt ${Volcano.gap(q.x, q.z)} m from the lava", Volcano.gap(q.x, q.z) < .5); val l = Volcano.level(q.x, q.z); assertTrue("he goes on its crust", groundHeight(q.x, q.z) > l - .6) }; if (first >= 0 && out < 0 && Volcano.gap(q.x, q.z) > 1) out = t }
        println("lava: first hurt after $first s, ${s.hits} hits, ${s.phase}"); assertTrue(first > 0); assertTrue("only ${s.hits}", s.hits >= 3)
        assertEquals("the Ghost orb keeps it off", 0, run(Volcano.X - 130, Volcano.Z, atan2(-1.0, 0.0), 14, PowerUpType.GHOST).hits)
    }

    @Test fun inWaterOnlyOnceHisHeadIsUnder() {
        for (p in Wilds.ponds) {
            var shallow = 0.0; var first = -1.0
            val s = run(p.x - p.reach + 2, p.z, atan2(-1.0, 0.0), 40) { q, t -> val d = p.level - groundHeight(q.x, q.z); if (q.hits == 0 && d > 0) shallow += dt; if (first < 0 && q.hits > 0) { first = t; assertTrue("hurt in $d m of water", d > Harm.EYE - .05) } }
            println("water at ${p.x.toInt()}, ${p.z.toInt()}: waded $shallow s, first hurt after $first s, ${s.hits} hits, ${s.phase}")
            assertTrue("never under", first > 0); assertTrue("waded only $shallow s", shallow > .6)
        }
    }

    /** Whole Follow runs from place to place: who follows the orb gets neither burnt nor drowned. */
    @Test fun theFollowOrbLeadsHimIntoNeither() {
        val ground = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }; val r = kotlin.random.Random(5); var bad = 0; var near = 0; var orb = 0
        for (run in 0 until 16) {
            val p = Wilds.ponds[run % Wilds.ponds.size]; Footing.none(); val s = Simulation(); s.reset(Difficulty.values()[run % 3], GameMode.FOLLOW, Phase.MENU); beginRun(s); s.foPhase = r.nextDouble() * 6; s.foIntro = false
            val a = r.nextDouble() * 6.28; val e = p.reach + 60; s.x = p.x - cos(a) * e; s.z = p.z - sin(a) * e; if (run >= 12) { s.x = Volcano.X - cos(a) * 260; s.z = Volcano.Z - sin(a) * 260 }
            s.heading = atan2(-cos(a), -sin(a)); s.fox = s.x - sin(s.heading) * 14; s.foz = s.z - cos(s.heading) * 14; s.foh = s.heading
            var kx = Int.MIN_VALUE; var kz = 0; var lv = -1; var steer = 0.0
            for (i in 0 until 60 * 60) {
                Footing.forest(s.x, s.z); (ground.get(Footing) as java.util.concurrent.Future<*>?)?.get(); val cx = floor(s.x / CELL).toInt(); val cz = floor(s.z / CELL).toInt()
                if (cx != kx || cz != kz || lv != Footing.level) { kx = cx; kz = cz; lv = Footing.level; s.trees = Footing.stand(treesAround(cx, cz, levelOf(s.difficulty).treeGap)).round }
                s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0
                var off = atan2(-(s.fox - s.x), -(s.foz - s.z)) - s.heading; off = atan2(sin(off), cos(off)); steer += ((-off * 2).coerceIn(-1.0, 1.0) - steer) * (1 - exp(-dt / .12))
                stepSimulation(s, steer, dt); Footing.track(s, dt); if (s.phase == Phase.FALLING) break; if (s.phase != Phase.RUNNING) continue
                if (Harm.at(s.x, s.z, groundHeight(s.x, s.z)) != Peril.NONE) bad++; if (Harm.at(s.fox, s.foz, Footing.orbGround(s.fox, s.foz)) != Peril.NONE) orb++
                if (Wilds.deep(s.x, s.z) > -12 || Volcano.gap(s.x, s.z) < 12) near++
            }
        }
        println("Follow: ${near / 60} s by deep water or lava, in it ${bad / 60.0} s, the orb ${orb / 60.0} s"); assertTrue("hardly ever by it", near > 60 * 20); assertTrue("he was in it ${bad / 60.0} s", bad < 60 * 3); assertTrue("the orb was in it ${orb / 60.0} s", orb < 30)
    }

    /** He and the orb are in the middle of it (he ran in, or was set down there): it makes for the shore and leads him out (8.0.3: it was fenced in by the outlines that keep it out). */
    @Test fun outOfTheDeepTheOrbLeadsHim() {
        val ground = Footing::class.java.getDeclaredField("coming").also { it.isAccessible = true }; val r = kotlin.random.Random(7); var n = 0; var late = 0; var lost = 0; var sum = 0.0; var worst = 0.0; var least = 0.0
        fun one(x: Double, z: Double, hot: Boolean) {
            val a = r.nextDouble() * 6.28; Footing.none(); val s = Simulation(); s.reset(Difficulty.values()[n % 3], GameMode.FOLLOW, Phase.MENU); beginRun(s); s.foPhase = r.nextDouble() * 6; s.foIntro = false; s.x = x; s.z = z
            s.heading = a; s.fox = s.x - sin(a) * 14; s.foz = s.z - cos(a) * 14; s.foh = a; var kx = Int.MIN_VALUE; var kz = 0; var lv = -1; var steer = 0.0; var out = -1.0; var dry = 0.0; var near = 1e9; for (k in 0 until 40) { var d = 0.0; while (d < 400 && Harm.into(x - sin(k * .157) * d, z - cos(k * .157) * d) > 0) d += 2; near = minOf(near, d) }
            for (i in 0 until 60 * 45) {
                Footing.forest(s.x, s.z); (ground.get(Footing) as java.util.concurrent.Future<*>?)?.get(); val cx = floor(s.x / CELL).toInt(); val cz = floor(s.z / CELL).toInt()
                if (cx != kx || cz != kz || lv != Footing.level) { kx = cx; kz = cz; lv = Footing.level; s.trees = Footing.stand(treesAround(cx, cz, levelOf(s.difficulty).treeGap)).round }
                s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0
                var off = atan2(-(s.fox - s.x), -(s.foz - s.z)) - s.heading; off = atan2(sin(off), cos(off)); steer += ((-off * 2).coerceIn(-1.0, 1.0) - steer) * (1 - exp(-dt / .12))
                stepSimulation(s, steer, dt); Footing.track(s, dt); if (s.phase == Phase.FALLING) break
                if (Harm.into(s.x, s.z) > 0) dry = 0.0 else dry += dt; if (dry > 2) { out = i * dt - 2; break }
            }
            n++; if (out < 0) { if (s.phase == Phase.FALLING) lost++ else late++; println("not out: from ${x.toInt()}, ${z.toInt()} ${if (hot) "lava" else "water"} ${s.phase} the orb ${Harm.into(s.fox, s.foz)} he ${Harm.into(s.x, s.z)}") } else { sum += out; least += near / 10; worst = maxOf(worst, out) }
        }
        for (p in Wilds.ponds) for (k in 0 until 4) { var x = 0.0; var z = 0.0; var q = 0; do { val a = r.nextDouble() * 6.28; val e = r.nextDouble() * p.reach; x = p.x + cos(a) * e; z = p.z + sin(a) * e } while (Harm.into(x, z) < 6 && q++ < 400); if (Harm.into(x, z) >= 6) one(x, z, false) }
        for (k in 0 until 8) { val a = k * .785; one(Volcano.X + cos(a) * 20, Volcano.Z + sin(a) * 20, true) }
        println("out of the deep: $n tries, $late not in 45 s, $lost lost; on average ${"%.1f".format(sum / (n - late - lost).coerceAtLeast(1))} s (the nearest shore ${"%.1f".format(least / (n - late - lost).coerceAtLeast(1))} s off), at the worst ${"%.1f".format(worst)} s"); assertEquals(0, lost); assertEquals(0, late); assertTrue("$worst s", worst < 25)
    }
}
