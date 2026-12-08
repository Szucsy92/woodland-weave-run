package com.woodlandweave.run.input

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Touch steering, made to feel like tilting and to work with one thumb: the finger is a small joystick laid down wherever it touches. Dragging
 * right turns right, dragging left turns left, from the point where it went down, so either side of the screen steers both ways. Its start
 * side adds a quick gentle turn on holding (the left half leans left, the right half right) that melts away as the drag takes over, and the
 * anchor trails the finger once it is dragged to full: turning back needs only a short move. The result is not applied as it is: a spring follows
 * it, so it builds up and lets go smoothly (no jerk, no sharp corner).
 */
const val TOUCH_FULL_DRAG_DP = 48f     // a drag this far (dp) from the anchor is full steering (the anchor then trails the finger)
const val TOUCH_DEAD_DP = 2.5f           // ...the first few dp of a drag are finger wobble
const val TOUCH_HOLD_BASE = 0.5        // holding alone, on one side, builds up to this much (0..1) toward that side ...
const val TOUCH_HOLD_RAMP_S = 0.25     // ...over this long (s); a drag across it takes it off again (it is gone at half a drag)
const val TOUCH_OMEGA_UP = 16.0        // how quickly the steering follows more of it (1/s, a critically damped spring: ~0.3 s to settle)
const val TOUCH_OMEGA_DOWN = 9.0       // ...and how quickly it lets go on release (~0.5 s)
const val TOUCH_OMEGA_CROSS = 14.0     // ...and goes over to the other side
const val TOUCH_CURVE = 1.15           // almost linear: small amounts are a little finer, full stays full

/** One finger as the UI sees it: the side it went down on ([side] -1 left / +1 right), its drag from the anchor in dp (+ = right), and since when it is down. */
class TouchHold(val side: Int, val dragDp: Float, val sinceMs: Long)

/** The finger's anchor: where it went down, trailing the finger once it is dragged further than [fullPx] from it. */
class TouchFinger(val side: Int, x0: Float, val since: Long) {
    var anchor = x0; private set
    var x = x0; private set
    fun move(nx: Float, fullPx: Float) {
        x = nx
        if (x - anchor > fullPx) anchor = x - fullPx else if (anchor - x > fullPx) anchor = x + fullPx
    }
    fun dragDp(density: Float) = (x - anchor) / density
}

private fun smooth01(x: Double): Double { val t = x.coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }

/** The wanted turn of a finger, signed (-1 left .. +1 right). */
fun touchTarget(hold: TouchHold?, nowMs: Long): Double {
    if (hold == null) return 0.0
    val heldS = max(0L, nowMs - hold.sinceMs) / 1000.0
    val o = hold.dragDp
    val drag = (if (o >= 0f) max(0f, o - TOUCH_DEAD_DP) else min(0f, o + TOUCH_DEAD_DP)) / TOUCH_FULL_DRAG_DP
    val lean = hold.side * TOUCH_HOLD_BASE * smooth01(heldS / TOUCH_HOLD_RAMP_S) * (1.0 - min(1.0, abs(drag) / 0.5))
    return (lean + drag).coerceIn(-1.0, 1.0)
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
