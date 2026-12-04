package com.woodlandweave.run.audio

import kotlin.math.PI
import kotlin.math.sin

/**
 * The Follow orb's voice: a low sub-bass drone, heard louder when the orb is near and quieter as it draws away.
 *
 * It is not a sample: it is built once from a few sines (the excerpt it imitates has its energy at ~34, 36 and 52 Hz, with weaker partials at 70-104 Hz that a phone
 * speaker can actually play; 34 and 36 Hz beat against each other twice a second, which is the slow pulse). Every frequency is a whole number of cycles in the
 * [SECONDS]-long table, so the table loops with no seam and no click, and the game just reads it round and round (see ForestAudio's loop thread).
 * The cost: one table of ~176 KB, built in a few ms, and one add and multiply per sample while the orb is on screen. No extra thread, no extra AudioTrack.
 */
object OrbDrone {
    const val SECONDS = 2
    /** Highest level the drone reaches relative to the table's full scale (it sits under the forest, not on top of it). */
    const val MAX_LEVEL = 0.55f
    /** Gap (m) at which it is loudest, and the gap at which it has faded out (the Follow orb is lost at 34 m). */
    const val NEAR_M = 3.0
    const val FAR_M = 34.0

    private val partials = arrayOf(      // Hz, amplitude
        34.0 to 1.0, 36.0 to 0.95, 52.0 to 0.6, 70.0 to 0.32, 86.0 to 0.22, 104.0 to 0.2,
    )

    /** Mono 16-bit PCM at [rate] Hz, [SECONDS] long, peak under 90 % of full scale, and periodic: the sample after the last one is the first one again. */
    fun table(rate: Int): ShortArray {
        val n = rate * SECONDS
        val norm = 0.9 / partials.sumOf { it.second }
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            var v = 0.0
            for ((f, a) in partials) v += a * sin(2 * PI * f * t)
            // a slow swell, one cycle per table, so it breathes instead of sitting still
            val swell = 0.85 + 0.15 * sin(2 * PI * t / SECONDS)
            out[i] = (v * norm * swell * 32767).toInt().toShort()
        }
        return out
    }

    /** 0..1: how loud the orb is for a gap in metres: 1 at [NEAR_M], 0 at [FAR_M], and a smooth curve between (it is heard from afar and swells near). */
    fun level(gap: Double): Float {
        val u = ((FAR_M - gap) / (FAR_M - NEAR_M)).coerceIn(0.0, 1.0)
        return (u * u).toFloat()
    }

    /** -1 (left) .. 1 (right): which side the orb is on, from the runner's right-hand component of the vector to it. */
    fun pan(rightComponent: Double, gap: Double): Float = if (gap < 1e-6) 0f else (rightComponent / gap).coerceIn(-1.0, 1.0).toFloat()
}
