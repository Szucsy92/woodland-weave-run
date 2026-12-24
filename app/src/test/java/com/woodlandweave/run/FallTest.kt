package com.woodlandweave.run

import com.woodlandweave.run.gl.Geo
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Wilds
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/** He fell off a rock (6.0.3): at its foot he looks where he steers, and the orb that stayed up there comes down to him. And no stone is open underneath. */
class FallTest {
    @After fun tidy() = Footing.none()
    private fun priv(n: String, v: Any?) = Footing::class.java.getDeclaredField(n).also { it.isAccessible = true }.set(Footing, v)

    @Test fun atAWallHeLooksWhereHeSteers() {
        Wilds.wake(); val r = Random(4); var n = 0
        while (n < 40) {
            val c = Wilds.caves[r.nextInt(Wilds.caves.size)]; val x = c.x + (r.nextDouble() - .5) * c.len * 1.3; val z = c.z + (r.nextDouble() - .5) * c.len * 1.3; Footing.none(); Footing.forest(x, z)
            val gx = groundHeight(x + 1, z) - groundHeight(x - 1, z); val gz = groundHeight(x, z + 1) - groundHeight(x, z - 1); if (hypot(gx, gz) / 2 !in 1.9..5.0) continue; n++
            for (steer in doubleArrayOf(-.7, .7)) {
                val s = Simulation(); s.reset(Difficulty.EASY, GameMode.FREEROAM, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.x = x - gx / hypot(gx, gz) * 3; s.z = z - gz / hypot(gx, gz) * 3; s.heading = atan2(-gx, -gz); s.trees = emptyList(); Footing.track(s, 1.0 / 60)
                val h = s.heading; for (i in 0 until 60) { stepSimulation(s, steer, 1.0 / 60); Footing.track(s, 1.0 / 60) }
                assertTrue("steering $steer at the wall at $x, $z turned him by ${s.heading - h}", (s.heading - h) * -steer > 0.7 * .7)
            }
        }
    }

    /** The end of a run of 6.0.2 (build 986, 15:56:26): he is down before the mouth of cave 27, the orb up on its hill. */
    @Test fun theOrbComesDownToHim() {
        Wilds.wake(); val s = Simulation(); s.reset(Difficulty.HARD, GameMode.FOLLOW, Phase.MENU); beginRun(s); s.phase = Phase.RUNNING; s.foIntro = false; s.distance = 872.0; s.foAge = 40.0
        s.x = 1183.6; s.z = 1079.3; s.heading = 155 * PI / 180; s.fox = 1195.8; s.foz = 1100.2; s.foh = -157 * PI / 180; s.fov = 16.0
        Footing.forest(s.x, s.z); Footing.track(s, .016); priv("orbTop", true); priv("orbY", 66.0); priv("orbX", s.fox); priv("orbZ", s.foz); assertTrue(OrbLeap.above(s))
        var steer = 0.0; var leapt = false; var widest = 0.0
        for (i in 0 until 60 * 12) {
            s.powerUp = PowerUpType.GHOST; s.powerUpTime = 0.0; if (i % 10 == 0) { Footing.forest(s.x, s.z); s.trees = Footing.stand(treesAround(floor(s.x / CELL).toInt(), floor(s.z / CELL).toInt(), .69)).round }
            var b = atan2(-(s.fox - s.x), -(s.foz - s.z)) - s.heading; b = atan2(sin(b), cos(b)); steer += ((-b * 1.6).coerceIn(-1.0, 1.0) - steer) * .1
            stepSimulation(s, steer, 1.0 / 60); Footing.track(s, 1.0 / 60); leapt = leapt || s.foLeapT >= 0; widest = maxOf(widest, hypot(s.fox - s.x, s.foz - s.z)); assertEquals("after ${i / 60.0} s", Phase.RUNNING, s.phase)
        }
        assertTrue("it never came down", leapt); assertTrue("the gap was $widest", widest < FOLLOW_FAIL); assertTrue(abs(Footing.orbGround(s.fox, s.foz) - groundHeight(s.x, s.z)) < 12); assertTrue(Footing.leapY.isNaN())
    }

    @Test fun noStoneIsOpenUnderneath() {
        for ((v, p) in listOf(0 to false, 1 to false, 0 to true)) {
            val m = Geo.standingStone(v, p); val at = HashMap<String, Int>(); fun id(i: Int) = at.getOrPut((0..2).map { Math.round(m.pos[i * 3 + it] * 1e4) }.toString()) { at.size }
            val edges = HashMap<Pair<Int, Int>, Int>(); for (t in 0 until m.idx.size / 3) { val q = IntArray(3) { id(m.idx[t * 3 + it].toInt()) }; for (e in 0..2) { val a = q[e]; val b = q[(e + 1) % 3]; if (a != b) edges.merge(minOf(a, b) to maxOf(a, b), 1, Int::plus) } }
            assertTrue("an open edge", edges.values.all { it == 2 }); assertTrue(m.pos.filterIndexed { i, _ -> i % 3 == 1 }.min() < -.1f)
        }
    }
}
