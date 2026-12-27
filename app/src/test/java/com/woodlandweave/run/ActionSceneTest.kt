/*
 * Woodland Weave Run - ActionSceneTest.kt
 * The Action camera (7.0.0): the great leap of every course (7.8.0; it was every big one), and no other, is a scene in slow motion, once round the orb; the finger may look anywhere, and the view comes back straight; letting go costs nothing;
 * with friends nothing is slowed. And the ram under the boost.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ActionSceneTest {
    /** The dunes' chasm has a bridge beside it, where the middle of the way leads: who wants to leap keeps to this side. */
    private val LEAPING = -.4
    private fun race(c: Int, d: Difficulty = Difficulty.NORMAL): Simulation { val s = Simulation(); s.mode = GameMode.RACE; s.difficulty = d; s.trackId = c; s.raceField = emptyList(); s.raceSlot = 0; placeOnGrid(s); s.phase = Phase.RUNNING; s.race.countdown = 0.01; return s }

    private class Seen { var scenes = 0; var longest = 0.0; var shortest = 99.0; var leaps = 0; var turned = 0.0; var rate = 0.0; var jump = 0.0; var stuck = 0.0; var worst = ""; var missed = 0; val under = ArrayList<Double>(); var resets = 0; var slowest = 1.0; var nearest = 9.0; var nearAt = 0.0; val at = ArrayList<Double>(); val rounds = ArrayList<Double>(); val middles = ArrayList<Double>(); val edges = ArrayList<Double>() }
    /** A lap as the engine drives it: at 60 frames a second, the world as slow as the scene has it. */
    private fun drive(s: Simulation, live: Boolean = false, scenes: Boolean = true, finger: (ActionScene, Double) -> Pair<Double, Double> = { _, _ -> 0.0 to 0.0 }, gas: (ActionScene) -> Boolean = { true }, secs: Double = 170.0, lane: Double = 0.0): Seen {
        val a = ActionScene(); val rig = CameraRig(); val w = RaceTrack.world; val q = Seen(); val dt = 1.0 / 60; var t = 0.0; var air = 0.0; var began = 0.0; var count = 0; var had = false; val eye = V3(); var first = true; val e0 = V3(); val base = V3(); var was = 0.0; var sum = 0.0; var yaw = 0.0; var low = 9.0; var lowAt = 0.0; var firstSlow = -1.0; var lastSlow = 0.0; val r0 = s.race.resets
        while (t < secs && !s.race.finished && s.race.lap < 1) {
            val f = finger(a, t); val on = scenes && s.race.countdown <= 0
            a.step(s, dt, on, live, s.throttle, f.first, f.second)
            s.throttle = if (a.led) a.gas else gas(a); if (s.race.energy >= 1) s.race.fire()
            val raw = dt * a.pace; q.slowest = min(q.slowest, a.pace)
            stepRace(s, if (a.led) a.steer(s) else lineSteer(s, lane, 16.0, 2.4), raw); s.elapsed += raw; t += dt
            rig.update(s, w, CameraView.ACTION, raw, 0.0, 0.0, raceTop(s.difficulty), s.elapsed, emptyList(), true); e0.set(rig.eye); val n0 = V3().set(rig.target); rig.scene(a, s, w, emptyList(), raw)
            if (!a.on) { assertEquals(0.0, abs(rig.eye.x - e0.x) + abs(rig.target.x - n0.x), 0.0) }
            // how it moves round the orb from one frame to the next
            val x = V3(rig.eye.x - s.x, rig.eye.y - s.race.y, rig.eye.z - s.z)
            if (!first && a.on && s.race.resets == r0) { val m = V3(x.x - eye.x, x.y - eye.y, x.z - eye.z).len() - V3(e0.x - s.x - base.x, e0.y - s.race.y - base.y, e0.z - s.z - base.z).len(); if (m > q.jump) { q.jump = m; q.worst = "${w.spec.name} at ${s.race.arc.toInt()} ${a.kind} yaw ${a.yaw} t $t" } }
            eye.set(x); base.set(e0.x - s.x, e0.y - s.race.y, e0.z - s.z); first = false
            val g = w.terrain.height(rig.eye.x, rig.eye.z); assertTrue("under the ground ${rig.eye} $g", rig.eye.y > g + .3)
            if (a.kind == ActionScene.Kind.LEAP && a.far < q.nearest) { q.nearest = a.far; q.nearAt = abs(a.yaw) }
            if (a.count > count) { count = a.count; q.at += s.race.arc; began = t; q.scenes++; had = true; was = 0.0; sum = 0.0; yaw = a.yaw; low = 9.0; firstSlow = -1.0 }
            if (had && a.pace < .97 && s.race.air > 0) { if (firstSlow < 0) firstSlow = s.race.air; lastSlow = s.race.air }
            // how far it has turned in all (the round is over when the view is straight again), and where in the flight the world is slowest
            if (had) { var d = a.yaw - yaw; while (d > PI) d -= 2 * PI; while (d < -PI) d += 2 * PI; sum += d; yaw = a.yaw; if (a.kind == ActionScene.Kind.LEAP && a.pace < .5 && low > .5) q.under += abs(sum); if (a.kind == ActionScene.Kind.LEAP && a.pace < low) { low = a.pace; lowAt = s.race.air } }
            if (a.kind == ActionScene.Kind.LEAP) { val y = a.yaw; if (t > began + .6) q.rate = max(q.rate, abs(y - was) / dt); was = y; q.turned = max(q.turned, abs(y)) }
            if (had && !a.on) { had = false; q.rounds += abs(sum); q.longest = max(q.longest, t - began); q.shortest = min(q.shortest, t - began) }
            val now = s.race.air; if (now == 0.0 && air > EPIC_AIR + .12) q.leaps++; if (now == 0.0 && air > EPIC_AIR && low < 9 && a.kind == ActionScene.Kind.LEAP) { low = 9.0; q.missed++ } else if (now == 0.0 && air > EPIC_AIR && low < 9) { low = 9.0; q.middles += lowAt / air; q.edges += firstSlow / air; q.edges += lastSlow / air }; air = now
        }
        q.resets = s.race.resets - r0; return q
    }

    @Test fun theGreatLeapIsAScene() {
        for (c in CourseCatalog.specs.indices) {
            val s = race(c); val q = drive(s, lane = if (c == 1) LEAPING else 0.0); val n = RaceTrack.world.spec.name
            println("$n: ${q.leaps} leaps, ${q.scenes} scenes, ${"%.1f..%.1f s".format(q.shortest, q.longest)}, turned ${"%.2f".format(q.turned)}, ${"%.1f rad/s".format(q.rate)}, step ${"%.2f m".format(q.jump)} ${q.worst}, set back ${q.resets}, slowest ${q.slowest} rounds ${q.rounds.map { "%.2f".format(it) }} middles ${q.middles.map { "%.2f".format(it) }}")
            println("    at ${q.at.map { it.toInt() }}, as near as ${"%.2f".format(q.nearest)} at ${"%.2f".format(q.nearAt)} rad")
            assertEquals("$n: one a lap, of ${q.leaps} big ones", 1, q.scenes); assertTrue("$n has smaller ones too", q.leaps > 1)
            assertEquals("$n: as near as Close, half way round", ActionScene.CLOSE, q.nearest, .01); assertEquals(n, PI, q.nearAt, .5)
            assertTrue("$n: all the way round, ${q.turned}", q.turned > 2 * PI - .35)
            assertTrue("$n: not dizzy, ${q.rate}", q.rate < 5.6); assertTrue("$n: ${q.shortest}..${q.longest}", q.longest < 3.2)
            for (x in q.rounds) assertTrue("$n: every one all the way round, ${q.rounds}", abs(x - 2 * PI) < .1); // (where a flight goes as it was reckoned at the lip; one may skim a crest on its way)
            assertTrue("$n: slowest in the middle, ${q.middles}", q.middles.count { it !in 0.40..0.60 } <= 1)
            assertTrue("$n: ${q.missed} came down before they were over", q.missed <= 1)   // (one skims a crest it was to fly over)
            assertTrue("$n: at its own pace to the middle and from there on, ${q.edges}", q.edges.indices.count { k -> if (k % 2 == 0) q.edges[k] !in .24..0.40 else q.edges[k] !in .60..0.80 } <= 2)
            for (x in q.under) assertTrue("$n: it turns while the world slows, ${q.under}", x > .45)
            assertTrue("$n: slow, ${q.slowest}", q.slowest < .55); assertTrue("$n: a step of ${q.jump} (${q.worst})", q.jump < 2.0); assertEquals("$n set back", 0, q.resets)
        }
    }

    @Test fun lookingRoundCostsNothingAndComesBack() {
        val s = race(3); val b = race(3)
        // a finger drags wildly while a scene runs, and the accelerator is let go of meanwhile
        var asked = 0.0; val q = drive(s, finger = { a, t -> if (a.led) (30 * sin(t * 2)).also { asked += abs(it) } to 14.0 else 0.0 to 0.0 }, gas = { !it.led }); val time = s.race.lastLap
        assertTrue(asked > 500); assertEquals(0, q.resets); assertTrue("no cut on the way back: ${q.jump}", q.jump < 2.2)
        drive(b, scenes = false); assertTrue("looked round $time, driven ${b.race.lastLap}", time < b.race.lastLap + 1.0)
    }

    @Test fun withFriendsNothingIsSlowed() { val s = race(4); val q = drive(s, live = true); assertEquals(1.0, q.slowest, 0.0); assertEquals(1, q.scenes); assertTrue("${q.turned}", q.turned in 1.0..1.4) }

    /** On the hill over every cave, along its crest and beside it: hops there are no leap, however deep the way lies under them. */
    @Test fun onTopOfACaveThereIsNoScene() {
        var hops = 0
        for (c in CourseCatalog.specs.indices) { val s0 = race(c); val l = RaceTrack.line; val w = RaceTrack.world
            for (cave in s0.let { w.spec.caves }) for (side in listOf(-14.0, 0.0, 14.0)) { val s = race(c); s.race.countdown = 0.0; val i = l.atKnot(cave.from + (cave.to - cave.from) * .35); putOnLine(s, 0, i, side, 38.0); s.race.y = w.terrain.height(s.x, s.z) + .1; val a = ActionScene(); s.throttle = true; val r0 = s.race.resets
                var t = 0.0; while (t < 5.0) { a.step(s, 1.0 / 60, true, false, true, 0.0, 0.0); stepRace(s, lineSteer(s, 0.0, 16.0, 2.4), a.pace / 60); s.elapsed += a.pace / 60; t += 1.0 / 60; val o = s.race.orb; val over = o.y - l.y[o.spot.i]; if (o.air > .3 && over > 8) hops++; if (over > 6 && s.race.resets == r0) assertFalse("${w.spec.name} on the cave from ${cave.from}: ${a.kind}", a.kind == ActionScene.Kind.LEAP) } } }
        println("$hops frames in the air over a cave"); assertTrue(hops > 50)
    }

    /** Two orbs beside each other on a straight, mine going into the other with so much sideways (m/s). */
    private fun meet(turbo: Boolean, side: Double, hisTurbo: Boolean = false): Pair<Simulation, Rival> {
        val s = race(0); s.raceField = aiField(1, Difficulty.NORMAL); s.race.reset(); placeOnGrid(s); s.phase = Phase.RUNNING; s.race.countdown = 0.0
        val l = RaceTrack.line; val i = l.at(90.0); putOnLine(s, 0, i, 0.0, 40.0); val rv = s.rivals[0]; rv.race.countdown = 0.0; putOnLine(rv, 0, i, 1.6, 40.0); val right = l.right(i, V3())
        s.race.orb.v.add(right, side); if (turbo) s.race.turbo = 2.0; if (hisTurbo) { rv.race.turbo = 2.0; s.race.orb.v.add(right, -side); rv.race.orb.v.add(right, -side) }; s.elapsed = 50.0
        return s to rv
    }
    private fun flat(b: PodBody): Double { val l = RaceTrack.line; val i = b.race.orb.spot.i; return b.race.orb.v.x * l.tx[i] + b.race.orb.v.y * l.ty[i] + b.race.orb.v.z * l.tz[i] }

    @Test fun aRamUnderTheBoostHurts() {
        fun run(turbo: Boolean, his: Boolean = false): DoubleArray { val (s, rv) = meet(turbo, 9.0, his); s.throttle = true; val dt = 1.0 / 120; var shoved = 0.0; var slow = 1.0; val side0 = rv.race.orb.spot.side
            for (k in 0 until 14) { val was = flat(if (his) s else rv); stepRace(s, 0.0, dt); s.elapsed += dt; val hit = if (his) s.race.shovedAt else rv.race.shovedAt; val b: PodBody = if (his) s else rv; if (hit > 0) { slow = min(slow, flat(b) / was); shoved = max(shoved, hypot(b.race.shoveX, b.race.shoveZ)) } }
            return doubleArrayOf(1 - slow, shoved, if (his) s.race.hurtTop else rv.race.hurtTop, if (s.race.ramAt > 0) 1.0 else 0.0, side0) }
        val plain = run(false); val ram = run(true); val his = run(false, true)
        println("plain ${plain.toList()} ram ${ram.toList()} his ${his.toList()}")
        assertTrue("a plain shove costs next to nothing: ${plain[0]}", plain[0] < .05); assertTrue("a ram costs 5-10 %: ${ram[0]}", ram[0] in .045.. .125)
        assertTrue(ram[2] in .90.. .96); assertEquals(1.0, ram[3], 0.0); assertEquals(0.0, plain[3], 0.0)
        assertTrue("and throws him a little farther: ${ram[1]} against ${plain[1]}", ram[1] > plain[1] * 1.15 && ram[1] < plain[1] * 1.6)
        assertTrue("the same when it is me who is hit: ${his[0]}", his[0] in .045.. .125 && his[2] < .96 && his[3] == 0.0)
    }

    @Test fun aRamIsASceneThatLooksAtHim() {
        val (s, rv) = meet(true, 9.0); s.throttle = true; val a = ActionScene(); val rig = CameraRig(); val dt = 1.0 / 60; var least = 1.0; var seen = false; var t = 0.0; var towards = 0.0; var shot = false
        a.step(s, dt, true, false, true, 0.0, 0.0)
        while (t < 2.4) { a.step(s, dt, true, false, true, 0.0, 0.0); stepRace(s, if (a.led) a.steer(s) else 0.0, dt * a.pace); s.elapsed += dt * a.pace; t += dt; least = min(least, a.pace)
            rig.update(s, RaceTrack.world, CameraView.ACTION, dt * a.pace, 0.0, 0.0, 41.0, s.elapsed, emptyList()); rig.scene(a, s, RaceTrack.world, emptyList(), dt * a.pace)
            if (a.kind == ActionScene.Kind.RAM) { seen = true; assertSame(rv, a.other); val d = V3(rig.target.x - rig.eye.x, rig.target.y - rig.eye.y, rig.target.z - rig.eye.z).unit(); val to = V3(rv.x - rig.eye.x, rv.race.y + ORB_R - rig.eye.y, rv.z - rig.eye.z).unit(); towards = max(towards, d.dot(to)) }
            if (seen && s.race.shotT in 0.0..0.1) shot = true }
        assertTrue("seen", seen); assertTrue("slow $least", least < .3); assertTrue("he is in the middle of the picture: $towards", towards > cos(.28)); assertTrue("and off past him", shot); assertFalse("${a.kind} ${s.race.arc} ${a.count}", a.on); assertEquals(1.0, a.pace, 0.0)
    }
}
