/*
 * Woodland Weave Run - gl/Beat.kt
 * Which of the screen's beats get a picture (6.0.2). A 120 Hz screen changes its rate as it likes: Android asks for 120 while the glass is touched and for less some seconds after, whatever the game has
 * asked for. The game drew at every beat, so a run was 120 pictures a second for a while, then 60, then 120 again. Now it draws at an even rate of its own: at every beat of a 60 Hz screen, at every
 * second one of a 120 Hz screen. Pure Kotlin (SmoothTest); the beats come from the Choreographer (gl/GameView.kt).
 */
package com.woodlandweave.run.gl

class Beat {
    /** So long (ns) a picture is to stand: 60 a second, 120, or 30. */
    @Volatile var target = 16_666_667L
    private val gaps = LongArray(4) { 16_666_667L }; private var k = 0; private var before = 0L; private var drawn = 0L
    /** How long the screen's own beat is (ns), as it has been of late. */
    @Volatile var period = 16_666_667L; private set
    /** How long a picture stands then, in whole beats of the screen. */
    val stands: Long get() { val p = period; var n = 1L; while (n * p <= target - p * 6 / 10) n++; return n * p }

    /** A beat of the screen at [t] (ns). True: this one gets a picture. */
    fun tick(t: Long): Boolean {
        val d = t - before; before = t
        if (d in 3_000_000L..60_000_000L) { gaps[k] = d; k = (k + 1) and 3; var p = gaps[0]; for (g in gaps) if (g < p) p = g; period = p }
        if (drawn != 0L && t - drawn <= target - period * 6 / 10) return false
        drawn = t; return true
    }
}
