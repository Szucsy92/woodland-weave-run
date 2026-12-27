/*
 * Woodland Weave Run - sim/Harm.kt
 * What deep water and lava do to the runner in the running modes (5.8.0). Lava burns him at the first touch; in water he is safe as long as his head is out of it, and hurt when it closes
 * over him. Either hurts as much as a trunk does, and again every [Harm.EVERY] seconds for as long as he stays in.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import kotlin.math.max

enum class Peril { NONE, WATER, LAVA }

class Harm {
    /** What he is in now, and for how long (s). */
    var peril = Peril.NONE; private set
    var time = 0.0; private set
    /** How often it has hurt him in this run. */
    var count = 0; private set
    private var next = 0.0; private var out = 99.0

    fun reset() { peril = Peril.NONE; time = 0.0; count = 0; next = 0.0; out = 99.0 }

    /** One step of [dt] s; true when it hurts him now. */
    fun step(now: Peril, dt: Double): Boolean {
        next = max(0.0, next - dt)
        if (now == Peril.NONE) { peril = now; time = 0.0; out += dt; return false }
        // (dipping in and out at the edge is one stay, not one touch after the other: a new one begins only when he has been out for a moment)
        if (peril != now) { if (peril != Peril.NONE || out >= BREATH) next = 0.0; peril = now; time = 0.0 }
        out = 0.0; time += dt
        if (next > 0) return false
        next = EVERY; count++; return true
    }

    companion object {
        const val EVERY = 3.0
        private const val BREATH = 1.0
        /** How high his eyes are over the ground (m). */
        const val EYE = 1.6

        /** How far (m) the place (x, z) is inside the deep of a water or lava; less than 0 outside. */
        fun into(x: Double, z: Double): Double = max(Wilds.deep(x, z), -Volcano.gap(x, z))

        /** What the place (x, z) does to who runs there: his feet on [ground]. */
        fun at(x: Double, z: Double, ground: Double): Peril {
            if (Volcano.gap(x, z) < 0) return Peril.LAVA
            val p = Wilds.pondAt(x, z) ?: return Peril.NONE
            return if (ground + EYE < p.level && Wilds.deep(x, z) > -2) Peril.WATER else Peril.NONE
        }

        /** After a step of the running modes. Not in a black hole, not falling through a day gate, and not while the Ghost orb is on: then nothing touches him. */
        fun track(s: Simulation, dt: Double) {
            if (s.phase != Phase.RUNNING || s.pause == PauseState.PAUSED) return
            val safe = s.powerUp == PowerUpType.GHOST || s.warp >= 0 || s.warpOut >= 0 || s.dive >= 0 || s.holeIn >= 0 || Footing.top
            if (s.harm.step(if (safe) Peril.NONE else at(s.x, s.z, groundHeight(s.x, s.z)), dt * timeScale(s))) hurt(s, if (s.hits % 2 == 0) 1 else -1)
        }
    }
}
