/*
 * Woodland Weave Run - sim/PowerUpPlace.kt
 * Where a power-up hangs: in the open, all of it. Until 6.0.2 it was moved off a trunk by a trunk's width, and off a standing stone by no more, though a stone is much thicker; and nobody asked about
 * the rock of a cave or a steep bank: it hung half in the rock (6.0.3). Pure Kotlin.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

object PowerUpPlace {
    /** So much room (m) there is between it and a stone or a wall, from its middle; and how much higher the ground beside it may be. */
    const val ROOM = 1.3; private const val BANK = .5
    /** The tries, further and further round the first place, and how far the last is (m). */
    private const val TRIES = 40; private const val WIDE = 11.0

    /** Moves [p] to the nearest open place; false: there is none about (it comes a little later, somewhere else). [also]: what else must be so there. */
    fun settle(s: Simulation, p: PowerUp, also: (Double, Double) -> Boolean = { _, _ -> true }): Boolean {
        val x = p.x; val z = p.z
        for (k in 0..TRIES) {
            val r = WIDE * sqrt(k / TRIES.toDouble()); val a = k * 2.399963
            p.x = x + r * cos(a); p.z = z + r * sin(a)
            if (open(s, p.x, p.z) && also(p.x, p.z)) return true
        }
        p.x = x; p.z = z; return false
    }

    fun open(s: Simulation, x: Double, z: Double): Boolean {
        if (Volcano.gap(x, z) < 4 || Wilds.deep(x, z) > 0) return false   // (none over lava or deep water)
        for (t in s.trees) {
            val dx = x - t.x; val dz = z - t.z; if (abs(dx) > 9 || abs(dz) > 9) continue
            // (a stone's outline has the runner's own radius in it)
            val need = if (t.rock) t.outline.first - PLAYER_COLLISION_RADIUS + ROOM else .45 * t.scale + .22 + ROOM
            if (dx * dx + dz * dz < need * need) return false
        }
        Footing.patch?.let { for (q in it.caves) {
            val c = q.cave; if (hypot(x - q.sx - c.x, z - q.sz - c.z) > c.len / 2 + 120) continue
            // (its crystals, its boulders)
            for (r in c.built.placed.rocks) if (hypot(x - q.sx - r.x, z - q.sz - r.z) < r.r + ROOM) return false
            val i = c.place(x - q.sx, z - q.sz, WildCave.COVER + 2); if (i < 0) continue
            // in a cave or its cutting: on the way, well clear of the walls and of what stands along them; on the hill over it none
            if (Footing.top || abs(c.side) > max(1.0, c.built.line.half[i] * .6 - .5)) return false
        } }
        val y = groundHeight(x, z)
        for (k in 0 until 8) { val a = k * PI_4; if (groundHeight(x + 1.1 * cos(a), z + 1.1 * sin(a)) - y > BANK) return false }
        return true
    }
    private const val PI_4 = Math.PI / 4
}
