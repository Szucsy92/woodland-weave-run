package com.woodlandweave.run.diag

import com.woodlandweave.run.sim.RaceTrack

/**
 * Frame times of play, one line in the run log every [N] frames: the baseline to compare changes against. And one line for a frame that was late (6.0.0): how long it took, how much of it was the
 * game's own reckoning and how much the drawing, and what was loaded in it. With neither long, the phone itself was busy (its GPU, its memory, another app).
 */
object FrameStats {
    private const val N = 300
    private const val LATE = 34f
    private const val LINES = 40
    private val ms = FloatArray(N)
    private var n = 0
    private var last = 0L
    private var engine = 0f; private var draw = 0f; private var lines = 0
    private val did = ArrayList<String>(8)

    /** Something was loaded or worked out in this frame that is not in every frame. */
    fun did(what: String) { if (did.size < 8) did += what }

    /** How long the frame's two halves took (ns). */
    fun work(engineNs: Long, drawNs: Long) { engine = engineNs / 1e6f; draw = drawNs / 1e6f }

    fun frame(running: Boolean, log: RunLog) {
        val now = System.nanoTime(); val d = (now - last) / 1e6f
        val ok = running && last != 0L && d < 500f
        last = if (running) now else 0L
        if (!running) lines = 0
        if (ok && d > LATE && lines < LINES) { lines++; log.line("late %.0fms: game %.1f, drawing %.1f, loaded %s".format(d, engine, draw, if (did.isEmpty()) "nothing" else did.joinToString("+"))) }
        did.clear()
        if (!ok) return
        ms[n++] = d
        if (n < N) return
        n = 0
        ms.sort()
        val used = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / 1048576 }
        log.line("frames course=${RaceTrack.index} avg=%.1fms p95=%.1fms heap=${used}MB".format(ms.average(), ms[N * 95 / 100]))
    }
}
