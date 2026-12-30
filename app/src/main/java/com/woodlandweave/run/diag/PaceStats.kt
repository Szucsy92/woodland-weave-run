/*
 * Woodland Weave Run - diag/PaceStats.kt
 * The frames as they were felt: how far apart they came and what our own work took. Pure Kotlin.
 */
package com.woodlandweave.run.diag

import java.util.Locale

class PaceStats {
    private val gaps = IntArray(400)   // (half-millisecond steps, up to 200 ms)
    var frames = 0; private set
    private var late = 0; private var gap = 0.0; private var worst = 0.0; private var sim = 0.0; private var draw = 0.0

    fun add(gapMs: Double, dueMs: Double, simMs: Double, drawMs: Double) {
        frames++; gap += gapMs; sim += simMs; draw += drawMs; if (gapMs > worst) worst = gapMs
        if (gapMs > dueMs * 1.45) late++
        gaps[(gapMs * 2).toInt().coerceIn(0, gaps.size - 1)]++
    }

    /** Hardly any of them came late (and there were enough to tell). */
    val onTime get() = frames > 200 && late < frames * .01

    fun clear() { gaps.fill(0); frames = 0; late = 0; gap = 0.0; worst = 0.0; sim = 0.0; draw = 0.0 }

    private fun at(part: Double): Double { var n = 0; for (i in gaps.indices) { n += gaps[i]; if (n >= frames * part) return (i + 1) / 2.0 }; return gaps.size / 2.0 }

    fun line(): String {
        if (frames == 0) return "    képütem: nincs adat"
        return String.format(Locale.US, "    képütem: %.1f fps, késő képkocka %.2f %%, képköz 95%%: %.1f ms, 99%%: %.1f ms, legrosszabb %.0f ms; CPU játék %.2f ms, rajzolás %.2f ms",
            1000.0 * frames / gap, 100.0 * late / frames, at(.95), at(.99), worst, sim / frames, draw / frames)
    }
}
