/*
 * Woodland Weave Run - sim/StageGlitch.kt
 * From one stage of Infinity into the next (8.2.2, his idea): for some 1.4 seconds the cave comes apart and is put together again as the new place. First every stone shifts its colour, then the rock and the
 * ground break up into blocks that flicker, slide and go out, from far ahead towards him, until there is only a dark lattice of light; in that moment the world is changed (sim/Race.kt), and the new one is
 * built up out of the same lattice, from him outwards. The lattice hangs in space and is the same in both worlds (MORPH in gl/CourseShaders.kt), so nothing leaps, nothing stands still and no old picture lies
 * over the new one. The way's edges, the orbs and the speed stay as they are all the while.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.ramp

class StageGlitch {
    /** How far the colours are shifted, and how far all has come apart (1: only the lattice is left); 0..1. */
    var colour = 0.0; private set
    var apart = 0.0; private set
    private var phase = 0; private var t = 0.0
    val on get() = phase != 0
    /** All is apart: now the world may be changed. */
    val open get() = phase == 1 && t >= APART
    /** A frame of [dt] seconds. [ready]: the next stage stands ready; [left]: in so many seconds he is in the middle of the passage (less than 0: he is past it). */
    fun step(dt: Double, ready: Boolean, left: Double) {
        if (phase == 0) { if (!ready || left > APART) return; phase = 1; t = 0.0 }
        t += dt
        if (phase == 1) { t = minOf(t, APART); colour = ramp(0.0, APART * .5, t); apart = ramp(APART * .25, APART * .92, t) }
        else { if (t >= BACK) { stop(); return }; apart = 1 - ramp(BACK * .06, BACK * .86, t); colour = 1 - ramp(BACK * .35, BACK, t) }
    }
    /** The world has been changed. */
    fun changed() { phase = 2; t = 0.0; colour = 1.0; apart = 1.0 }
    fun stop() { phase = 0; t = 0.0; colour = 0.0; apart = 0.0 }
    companion object { const val APART = .62; const val BACK = .78
        /** So far (m) before the middle the world may be changed already: whoever brakes does not have to wait in the dark. */
        const val EARLY = 60.0 }
}
