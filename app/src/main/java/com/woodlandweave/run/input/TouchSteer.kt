package com.woodlandweave.run.input

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Touch steering, made to feel like tilting: a finger on the left / right half only picks the SIDE; how hard he turns comes from the drag.
 * Holding alone turns gently (a soft ramp, never at once); dragging further out to that side adds to it up to full steering, dragging back
 * takes it off again. The result is not applied as it is: a spring follows it, so it builds up and lets go smoothly (no jerk, no sharp corner),
 * and a finger on the other side turns the wheel through the middle instead of snapping over.
 */
const val TOUCH_FULL_DRAG_DP = 90f     // a drag this far (dp) out to its side is full steering
const val TOUCH_DEAD_DP = 4f           // ...the first few dp of a drag are finger wobble
const val TOUCH_HOLD_BASE = 0.35       // holding alone builds up to this much (0..1) ...
const val TOUCH_HOLD_RAMP_S = 0.5      // ...over this long (s)
const val TOUCH_OMEGA_UP = 10.0        // how quickly the steering follows more of it (1/s, a critically damped spring: ~0.45 s to settle)
const val TOUCH_OMEGA_DOWN = 5.5       // ...and how slowly it lets go on release (~0.85 s)
const val TOUCH_OMEGA_CROSS = 8.0      // ...and goes over to the other side
const val TOUCH_CURVE = 1.4            // small amounts are finer than linear (half of the intensity is a third of the steering); full stays full

/** One finger as the UI sees it: [side] -1 left / +1 right, how far it has been dragged out to that side ([outwardDp], negative = back), and since when it is down. */
class TouchHold(val side: Int, val outwardDp: Float, val sinceMs: Long)

private fun smooth01(x: Double): Double { val t = x.coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }

/** The wanted turn of a finger, signed (-1 left .. +1 right). */
fun touchTarget(hold: TouchHold?, nowMs: Long): Double {
    if (hold == null || hold.side == 0) return 0.0
    val heldS = max(0L, nowMs - hold.sinceMs) / 1000.0
    val o = hold.outwardDp
    val drag = (if (o >= 0f) max(0f, o - TOUCH_DEAD_DP) else min(0f, o + TOUCH_DEAD_DP)) / TOUCH_FULL_DRAG_DP
    val intensity = (TOUCH_HOLD_BASE * smooth01(heldS / TOUCH_HOLD_RAMP_S) + drag).coerceIn(0.0, 1.0)
    return hold.side * intensity
}

class TouchSteer {
    private var x = 0.0
    private var v = 0.0

    fun reset() { x = 0.0; v = 0.0 }

    /** Follows [target] (-1..1) for [dt] seconds; returns the steering to use (-1..1). */
    fun step(target: Double, dt: Double): Double {
        val omega = when {
            target * x < -1e-6 -> TOUCH_OMEGA_CROSS
            abs(target) < abs(x) -> TOUCH_OMEGA_DOWN
            else -> TOUCH_OMEGA_UP
        }
        var left = min(dt, 0.05)
        while (left > 1e-9) {
            val h = min(left, 1.0 / 240)
            v += (omega * omega * (target - x) - 2 * omega * v) * h
            x += v * h
            left -= h
        }
        x = x.coerceIn(-1.0, 1.0)
        if (target == 0.0 && abs(x) < 0.01 && abs(v) < 0.05) reset()
        return if (x < 0) -(-x).pow(TOUCH_CURVE) else x.pow(TOUCH_CURVE)
    }
}
