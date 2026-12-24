/*
 * Woodland Weave Run - gl/FramePace.kt
 * The time step of a frame. The picture comes up at the screen's even beat, but the clock at the start of a frame is read a few milliseconds early or late (measured in play: 16.7 ms on the
 * average, up to 24 ms one frame in twenty). Moving the world by those uneven steps makes an even picture judder. So the step is the beat, and the clock only steers it (5.9.0).
 * Since 6.0.2 the screen's own beats are heard (gl/Beat.kt), and their times are even: the step is simply the time between them. This is for a phone that does not send them.
 */
package com.woodlandweave.run.gl

import kotlin.math.abs
import kotlin.math.max

class FramePace {
    private var beat = 1.0 / 60; private var owed = 0.0; private var mean = 1.0 / 60; private var wrong = 0
    private val of = DoubleArray(7) { 1.0 / 60 }; private val sorted = DoubleArray(7); private var k = 0
    fun reset() { owed = 0.0; mean = beat; wrong = 0; of.fill(beat) }

    /**
     * The step (s) for a frame that began [real] s after the one before. In the long run the steps add up to the real time, and never drift from it by more than about one beat; when the screen goes
     * over to another rate, by two at most, which is made up for bit by bit. (Until 6.0.1 the old beat's step went on for some 25 frames then: from 60 to 120 a second the game ran at double speed for a quarter of a second.)
     */
    fun step(real: Double): Double {
        if (!(real > 0)) return beat
        // a real gap (a start, a stop, the app was away): nothing to even out
        if (real > .12) { owed = 0.0; return real }
        mean += (real - mean) * .06; of[k] = real; k = (k + 1) % of.size
        // another beat (60, 120, an even 30...): four frames of the last seven have it
        of.copyInto(sorted); sorted.sort(); val mid = sorted[3]
        if (abs(mid - beat) > beat * .42 || abs(mean - beat) > beat * .12 && ++wrong > 24) { beat = if (abs(mid - beat) > beat * .42) mid else mean; mean = beat; wrong = 0 }
        else if (abs(mean - beat) <= beat * .12) { wrong = 0; beat += (mean - beat) * .02 }
        owed += real
        val n = max(1.0, Math.rint(owed / beat))          // (a frame left out: two beats at once, as the screen has it)
        val off = owed - n * beat
        val step = n * beat + (off * .08).coerceIn(-.0008, .0008)   // the clock's say: so little a frame that it is not seen
        owed -= step
        return step
    }
}
