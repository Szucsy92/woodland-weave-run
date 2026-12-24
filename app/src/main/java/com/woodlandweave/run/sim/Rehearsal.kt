/*
 * Woodland Weave Run - sim/Rehearsal.kt
 * A run nobody sees, in the menu. After an update (or a fresh install) the phone has only the slow form of the game's code: it makes the quick one of what it sees used often, and until then the first
 * seconds of a run were the slowest. So the run's own reckoning is gone through while the menu stands: a little a frame, some seconds in all, once for each mode (6.0.0). It changes nothing of the
 * game's: it has a runner of its own, on the course and in the wood that are there anyway. Pure Kotlin.
 */
package com.woodlandweave.run.sim

import kotlin.math.sin

class Rehearsal {
    private var s: Simulation? = null; private var left = 0; private val gone = HashSet<GameMode>()

    /** Goes on with it for [ns] at most (one step at least). [live]: the game's own simulation, standing in the menu; [field]: the orbs that race with him. */
    fun step(live: Simulation, field: () -> List<RivalSpec>, ns: Long) {
        val until = System.nanoTime() + ns
        var r = s
        if (r == null || r.mode != live.mode) { if (live.mode in gone || live.trees.isEmpty()) { s = null; return }; r = begin(live, field) }
        do {
            if (left-- <= 0) { gone += r!!.mode; s = null; return }
            if (left % AGAIN == 0) r = begin(live, field)   // (from the start again: what is there is there only round the start)
            stepSimulation(r!!, sin(left * .05) * .5, 1.0 / 60)
        } while (System.nanoTime() < until)
    }

    private fun begin(live: Simulation, field: () -> List<RivalSpec>): Simulation {
        if (s?.mode != live.mode) left = STEPS
        val r = Simulation(); r.mode = live.mode; r.difficulty = live.difficulty; r.start = live.start; r.trackId = if (live.mode.pod) RaceTrack.index else live.trackId
        if (live.mode == GameMode.RACE) r.raceField = field()
        beginRun(r); r.trees = live.trees; r.props = live.props; s = r
        return r
    }

    private companion object { const val STEPS = 1500; const val AGAIN = 420 }
}
