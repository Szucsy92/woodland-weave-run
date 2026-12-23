/*
 * Woodland Weave Run - PodBumpTest.kt
 * The pods are solid (sim/Race.kt): they cannot pass through each other, a hard touch is a hit that starts the Woodland catch (the orb slides
 * apart, then the lens kicks) and costs speed, and the pod that is rammed loses more and hurts for a while.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import org.junit.Assert.assertEquals

class PodBumpTest {
    /** The player on the grid and one remote pod [gap] m ahead of it (a remote pod is moved by the test, as the network moves it). */
    private fun pair(gap: Double): Pair<Simulation, Rival> {
        val s = Simulation()
        s.raceField = listOf(RivalSpec("r1", "Rem", RivalKind.REMOTE, slot = 1, colour = 1)); s.raceSlot = 0
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        val rv = s.rivals[0]
        val fx = -sin(s.heading); val fz = -cos(s.heading)
        rv.x = s.x + fx * gap; rv.z = s.z + fz * gap; rv.heading = s.heading
        rv.race.orb.placed = false; rv.race.y = groundHeight(rv.x, rv.z)
        s.race.countdown = 0.0
        return s to rv
    }

    @Test fun aFasterPodCannotPassThroughASlowerOne() {
        val (s, rv) = pair(6.0)
        val fx = -sin(s.heading); val fz = -cos(s.heading)
        s.race.vx = fx * 36.0; s.race.vz = fz * 36.0
        rv.race.vx = fx * 20.0; rv.race.vz = fz * 20.0
        var minGap = 99.0; var sawCatch = false; var lowest = 99.0
        for (i in 0 until 90) {
            rv.x += rv.race.vx / 60; rv.z += rv.race.vz / 60
            stepRace(s, 0.0, 1.0 / 60)
            minGap = min(minGap, hypot(s.x - rv.x, s.z - rv.z))
            if (rv.caughtT >= 0.0) sawCatch = true
            if (sawCatch) lowest = min(lowest, s.race.speed)
        }
        assertTrue("the pods went into each other: $minGap m", minGap > 1.2)
        assertTrue("a hard touch is a hit: the rival's orb slides apart", sawCatch)
        assertTrue("and the player's: the catch has started", s.foCaughtT >= 0.0)
        assertTrue("the hit costs speed: $lowest m/s", lowest < 30.0)
    }

    @Test fun thePodThatIsRammedIsHurt() {
        val (s, rv) = pair(-3.0)   // the rival is behind the player
        val fx = -sin(s.heading); val fz = -cos(s.heading)
        s.race.vx = fx * 20.0; s.race.vz = fz * 20.0
        rv.race.vx = fx * 36.0; rv.race.vz = fz * 36.0
        for (i in 0 until 10) {
            rv.x += rv.race.vx / 60; rv.z += rv.race.vz / 60
            stepRace(s, 0.0, 1.0 / 60)
        }
        assertTrue("rammed from behind: hurt", s.race.hurt > 0.0)
        assertTrue("the catch has started", s.foCaughtT >= 0.0)
        assertTrue("and the lens kicks with the glitch", s.foKick >= 0.0)
    }

    @Test fun aSoftTouchIsNoHit() {
        val (s, rv) = pair(2.5)
        val fx = -sin(s.heading); val fz = -cos(s.heading)
        s.race.vx = fx * 50.0; s.race.vz = fz * 50.0       // (the top speed: it does not pull away or run into the other)
        rv.race.vx = fx * 48.9; rv.race.vz = fz * 48.9
        for (i in 0 until 30) {
            rv.x += rv.race.vx / 60; rv.z += rv.race.vz / 60
            stepRace(s, 0.0, 1.0 / 60)
        }
        assertTrue("closing at 1.5 m/s is not a hit", s.foCaughtT < 0.0 && s.race.hurt == 0.0)
    }

    /** Two orbs side by side at [v] m/s on the first straight, 5 m apart; the player steers at the other with [steer] for a while. How far each was thrown across the way by the shove (m). */
    private fun swoop(mine: Boolean): Triple<Double, Double, Simulation> {
        val s = Simulation(); s.raceField = aiField(1, Difficulty.NORMAL); s.raceSlot = 0
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s); s.race.countdown = 0.0; s.trees = emptyList()
        val rv = s.rivals[0]; rv.teaseWait = 1e9
        val at = RaceTrack.line.at(60.0); putOnLine(s, 0, at, -1.7, 40.0); putOnLine(rv, 0, at, 1.7, 40.0)
        val a: PodBody = if (mine) s else rv; val rx = cos(s.heading); val rz = -sin(s.heading); val dir = if (mine) 1.0 else -1.0
        // (the one who comes has its nose turned to the other)
        a.race.orb.nose.add(com.woodlandweave.run.world.V3(rx * dir, 0.0, rz * dir), .22).unit(); a.race.orb.v.set(a.race.orb.nose).scale(40.0)
        var i = 0; while (s.race.shovedAt < 0 && i++ < 60) { stepRace(s, 0.0, 1.0 / 60); s.elapsed += 1.0 / 60 }
        assertTrue("they never touched", s.race.shovedAt >= 0)
        return Triple(hypot(s.race.shoveX, s.race.shoveZ), hypot(rv.race.shoveX, rv.race.shoveZ), s)
    }

    /** 5.5.0: who comes at the other in the bigger arc throws it aside and holds its own line; and it is the same when the player is the one it is done to. */
    @Test fun theOneWithTheBiggerArcShovesTheOtherAside() {
        val (me, it, _) = swoop(true); assertTrue("I came: mine $me, its $it", it > me * 2 && it > 2.0)
        val (me2, it2, s) = swoop(false); assertTrue("it came: mine $me2, its $it2", me2 > it2 * 2 && me2 > 2.0)
        // and it carries him aside, a little but so that it is felt
        val rx = cos(s.heading); val rz = -sin(s.heading); s.raceField = emptyList(); s.rivals.clear()
        val x0 = s.x; val z0 = s.z; var moved = 0.0; val v0 = s.race.speed
        repeat(40) { stepRace(s, 0.0, 1.0 / 60); s.elapsed += 1.0 / 60; moved = maxOf(moved, kotlin.math.abs((s.x - x0) * rx + (s.z - z0) * rz)) }
        assertTrue("moved $moved m", moved in 0.4..6.0); assertTrue("and it did not stop him: $v0 -> ${s.race.speed}", s.race.speed > v0 * 0.85)
    }

    /** The computer orbs play with whoever rides beside them: in a race there are shoves, and nobody is thrown off the course by them. */
    @Test fun thereIsPlayInARace() {
        var shoves = 0; var teases = 0; var resets = 0
        for (seed in 0 until 3) {
            val s = Simulation(); s.trackId = seed; s.raceField = aiField(3, Difficulty.NORMAL); s.raceSlot = 0
            s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s); s.race.countdown = 0.0; s.throttle = true
            val last = HashMap<PodBody, Double>(); val was = HashMap<Rival, PodBody?>(); val r0 = s.rivals.sumOf { it.race.resets } + s.race.resets
            for (i in 0 until 60 * 60) { drive(s); for (p in s.rivals + listOf<PodBody>(s)) { val t = p.race.shovedAt; if (t >= 0 && last[p] != t) { last[p] = t; shoves++ } }; for (p in s.rivals) { if (p.tease != null && was[p] == null) teases++; was[p] = p.tease } }
            resets += s.rivals.sumOf { it.race.resets } + s.race.resets - r0
        }
        println("PLAY: $teases teases, $shoves shoves in 3 minutes, $resets put back")
        assertTrue("teases $teases, shoves $shoves", teases > 5 && shoves > 5); assertTrue("$resets put back", resets <= 3)
    }

    @Test fun theComputerPodsKeepApart() {
        val s = Simulation()
        s.raceField = aiField(5, Difficulty.NORMAL); s.raceSlot = 0
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0
        var minGap = 99.0
        for (frame in 0 until 60 * 40) {
            stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60)
            if (frame < 120) continue   // (the grid itself: they start close, side by side)
            for (a in s.rivals.indices) for (b in a + 1 until s.rivals.size)
                minGap = min(minGap, hypot(s.rivals[a].x - s.rivals[b].x, s.rivals[a].z - s.rivals[b].z))
        }
        assertTrue("two computer pods went into each other: $minGap m", minGap > 0.8)
    }

    private fun drive(s: Simulation) { stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), 1.0 / 60); s.elapsed += 1.0 / 60 }

    @Test fun theOrbRunsOnByItselfAtTheWoodlandPaceAndTheAcceleratorIsAPlus() {
        val s = Simulation()
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0
        s.throttle = false; s.brake = false
        repeat(60 * 4) { drive(s) }
        val cruise = raceCruise(s)
        assertTrue("no pedal: it runs on by itself, about at the Woodland pace (the hills have their say): ${s.race.speed} m/s", s.race.speed > cruise * 0.7 && s.race.speed < cruise * 1.8)
        // the accelerator on top
        s.throttle = true
        repeat(60 * 6) { drive(s) }
        val fast = s.race.speed
        assertTrue("accelerating: $fast m/s", fast > cruise * 1.8)
        // let go (1.9.1): the speed reached is KEPT, nothing takes it back to the pace
        s.throttle = false
        repeat(60 * 2) { drive(s) }
        assertTrue("let go: the speed is kept, but for what the hills give and take: $fast -> ${s.race.speed}", s.race.speed > fast * 0.72)
    }

    @Test fun theTopSpeedIsAQuarterOverTheOldOne() {
        assertEquals(37.4 * 1.25, raceTop(Difficulty.EASY), 1e-9)
        assertEquals(41.8 * 1.25, raceTop(Difficulty.NORMAL), 1e-9)
        assertEquals(46.2 * 1.25, raceTop(Difficulty.HARD), 1e-9)
    }

    @Test fun theBrakeLowersTheSpeedOnlyAsFarAsItWasHeldAndTheSpeedThenStays() {
        val s = Simulation()
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0; s.throttle = true
        repeat(60 * 5) { drive(s) }
        val fast = s.race.speed
        s.throttle = false; s.brake = true
        repeat(30) { drive(s) }          // half a second of brake
        s.brake = false
        val level = s.race.speed
        assertTrue("the brake took speed off: $fast -> $level", level < fast - 3.0 && level > raceCruise(s) + 3.0)
        repeat(60) { drive(s) }
        assertEquals("released: the level the brake left is kept, but for the hills", level, s.race.speed, 10.0)
    }

    @Test fun aTrunkNeverSlowsThePod() {
        val s = Simulation()
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0; s.throttle = false
        val fx = -sin(s.heading); val fz = -cos(s.heading)
        val v = 30.0
        s.race.vx = fx * v; s.race.vz = fz * v
        // a trunk dead ahead, and one a little to the side of the way beyond it
        s.trees = listOf(Tree(s.x + fx * 15.0, s.z + fz * 15.0, 1.0, "t0"), Tree(s.x + fx * 45.0 + fz * 0.6, s.z + fz * 45.0 - fx * 0.6, 1.0, "t1"))
        var lowest = 99.0
        repeat(60 * 3) { drive(s); lowest = min(lowest, s.race.speed) }
        assertTrue("the pod touched a trunk: ${s.race.crashes} crashes", s.race.crashes >= 1)
        assertTrue("a trunk took speed: lowest $lowest m/s of $v", lowest > v * 0.90)
    }

    @Test fun theBrakeIsGentleAndTheOrbRunsBackToThePace() {
        val s = Simulation()
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0; s.throttle = true
        repeat(60 * 8) { drive(s) }
        val fast = s.race.speed
        s.throttle = false; s.brake = true
        repeat(60 * 10) { drive(s) }
        val floor = raceCruise(s) * RACE_BRAKE_FLOOR
        assertTrue("it never stops: ${s.race.speed} m/s (was $fast)", s.race.speed >= floor * 0.6 && s.race.speed < fast * 0.5)
        s.brake = false
        repeat(60 * 4) { drive(s) }
        assertTrue("released: back at the pace: ${s.race.speed}", s.race.speed > raceCruise(s) * 0.7)
    }

    @Test fun theAcceleratorSpeedsItUpPastTheWoodlandPace() {
        val s = Simulation()
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0; s.throttle = true
        repeat(60 * 2) { drive(s) }
        val v0 = s.race.speed
        repeat(60) { drive(s) }
        assertTrue("held: $v0 -> ${s.race.speed} m/s", s.race.speed > v0 + 3.0 && s.race.speed > raceCruise(s) + 3.0)
    }

    @Test fun aComputerPodWindsBetweenTheTrunks() {
        val s = Simulation()
        s.raceField = aiField(1, Difficulty.NORMAL); s.raceSlot = 0
        s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.MENU); beginRun(s)
        s.race.countdown = 0.0; s.throttle = false
        val l = RaceTrack.line; val r = com.woodlandweave.run.world.V3(); val trees = ArrayList<Tree>(); var n = 0
        for ((arc, shift) in listOf(60.0 to 0.0, 100.0 to 5.0, 140.0 to 0.0)) { val i = l.at(arc); l.right(i, r); for (lat in listOf(-10.0, 0.0, 10.0)) trees += Tree(l.x[i] + r.x * (lat + shift), l.z[i] + r.z * (lat + shift), 1.0, "w${n++}") }
        s.trees = trees
        val rv = s.rivals[0]; var touching = 0; var frames = 0
        while (rv.race.progress() < 200.0 && frames < 60 * 40) {
            stepRace(s, 0.0, 1.0 / 60); s.elapsed += 1.0 / 60; frames++
            for (t in trees) { val (ax, az) = t.collisionRadii; if (hypot(rv.x - t.x, rv.z - t.z) < (ax + az) / 2 + POD_RADIUS + 0.05) { touching++; break } }
        }
        assertTrue("did not get through the trunks: ${rv.race.progress()} m in $frames frames", rv.race.progress() >= 200.0)
        assertTrue("it drove at the trunks: touching in $touching frames", touching < 20)
    }
}
