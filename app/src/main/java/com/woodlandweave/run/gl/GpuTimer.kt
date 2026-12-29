/*
 * Woodland Weave Run - gl/GpuTimer.kt
 * GPU time of the passes of a frame (GL_EXT_disjoint_timer_query). The answers come a few frames late, so they are
 * kept in a small ring and read when ready: nothing ever waits for the GPU. Only while the run log is on.
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL
import com.woodlandweave.run.diag.CostSweep
import com.woodlandweave.run.diag.FrameReport

class GpuTimer {
    private class Slot { val id = IntArray(SEGMENTS); val pass = IntArray(SEGMENTS); var n = 0; var busy = false; var budget = 0.0; var scale = 1.0; var lite = 0; var epoch = 0; var plain = false; var why = 0; var tag = NOT_SWEEPING }
    private val slots = Array(RING) { Slot() }
    private var next = 0; private var now: Slot? = null; private var open = false; private var epoch = 0
    var supported = false; private set
    private val got = IntArray(1); private val ms = DoubleArray(FrameReport.Pass.values().size)

    /** On the GL thread, once per new context (the old query names died with the old one). */
    fun create() {
        supported = GL.glGetString(GL.GL_EXTENSIONS)?.contains("GL_EXT_disjoint_timer_query") == true
        now = null; open = false; next = 0
        for (s in slots) { s.busy = false; s.n = 0; if (supported) GL.glGenQueries(SEGMENTS, s.id, 0) }
        if (supported) GL.glGetIntegerv(GPU_DISJOINT, got, 0)
    }

    /** Results still under way belong to what was measured before: they are thrown away. */
    fun forget() { epoch++ }

    val measuring get() = now != null

    /** Was this frame's last pass the plain one? */
    fun plain(on: Boolean, why: Int) { now?.let { it.plain = on; it.why = why } }

    fun begin(budgetMs: Double, scale: Double, lite: Int, tag: Int = NOT_SWEEPING) {
        if (!supported) return
        val s = slots[next]
        if (s.busy) return   // (the GPU is far behind: this frame goes unmeasured)
        s.n = 0; s.budget = budgetMs; s.scale = scale; s.lite = lite; s.epoch = epoch; s.plain = false; s.why = 0; s.tag = tag; now = s
    }

    /** From here on the GPU's time is [pass]'s, until the next mark or [end]. */
    fun mark(pass: FrameReport.Pass) {
        val s = now ?: return
        stop()
        if (s.n >= SEGMENTS) return
        GL.glBeginQuery(TIME_ELAPSED, s.id[s.n]); s.pass[s.n] = pass.ordinal; s.n++; open = true
    }

    private fun stop() { if (open) { GL.glEndQuery(TIME_ELAPSED); open = false } }

    fun end() {
        val s = now ?: return
        stop(); now = null
        if (s.n > 0) { s.busy = true; next = (next + 1) % RING }
    }

    /** Adds what is ready to [report]. */
    fun collect(report: FrameReport, sweep: CostSweep) {
        if (!supported) return
        GL.glGetIntegerv(GPU_DISJOINT, got, 0)   // (the clock was disturbed: what is pending is worthless)
        if (got[0] != 0) forget()
        for (k in 0 until RING) {
            val s = slots[(next + k) % RING]   // oldest first
            if (!s.busy) continue
            GL.glGetQueryObjectuiv(s.id[s.n - 1], GL.GL_QUERY_RESULT_AVAILABLE, got, 0)
            if (got[0] == 0) return
            ms.fill(0.0)
            for (i in 0 until s.n) { GL.glGetQueryObjectuiv(s.id[i], GL.GL_QUERY_RESULT, got, 0); ms[s.pass[i]] += (got[0].toLong() and 0xffffffffL) / 1e6 }
            s.busy = false
            if (s.epoch != epoch) continue
            if (s.tag == NOT_SWEEPING) report.add(ms, s.budget, s.scale, s.lite, s.plain, s.why)
            else sweep.gpu(s.tag, ms.sum(), ms[FrameReport.Pass.SCENE.ordinal], ms[FrameReport.Pass.FINAL.ordinal] + ms[FrameReport.Pass.UP.ordinal])
        }
    }

    companion object {
        const val NOT_SWEEPING = -2
        private const val RING = 6; const val SEGMENTS = 12
        private const val TIME_ELAPSED = 0x88BF; private const val GPU_DISJOINT = 0x8FBB
    }
}
