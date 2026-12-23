/*
 * Woodland Weave Run - gl/FramePace.kt
 * The time step of a frame. The picture comes up at the screen's even beat, but the clock at the start of a frame is read a few milliseconds early or late (measured in play: 16.7 ms on the
 * average, up to 24 ms one frame in twenty). Moving the world by those uneven steps makes an even picture judder. So the step is the beat, and the clock only steers it (5.9.0).
 */
package com.woodlandweave.run.gl

import kotlin.math.abs
import kotlin.math.max

class FramePace {
    private var beat = 1.0 / 60; private var owed = 0.0; private var mean = 1.0 / 60; private var wrong = 0
    fun reset() { owed = 0.0; mean = beat; wrong = 0 }

    /** The step (s) for a frame that began [real] s after the one before. In the long run the steps add up to the real time, and never drift from it by more than about one beat. */
    fun step(real: Double): Double {
        if (!(real > 0)) return beat
        // a real gap (a start, a stop, the app was away): nothing to even out
        if (real > .12) { owed = 0.0; return real }
        mean += (real - mean) * .06
        // which beat it is: 60 a second, or an even 30, 45, 90...: whatever the frames have kept to for a while
        if (abs(mean - beat) > beat * .12) { if (++wrong > 24) { beat = mean; wrong = 0; owed = 0.0 } } else { wrong = 0; beat += (mean - beat) * .02 }
        owed += real
        val n = max(1.0, Math.rint(owed / beat))          // (a frame left out: two beats at once, as the screen has it)
        val off = owed - n * beat
        val step = n * beat + (off * .08).coerceIn(-.0008, .0008)   // the clock's say: so little a frame that it is not seen
        owed -= step
        if (abs(owed) > beat * 1.5) owed = 0.0       // (lost count: start afresh)
        return step
    }
}
