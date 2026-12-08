package com.woodlandweave.run

import com.woodlandweave.run.input.TOUCH_DEAD_DP
import com.woodlandweave.run.input.TOUCH_FULL_DRAG_DP
import com.woodlandweave.run.input.TOUCH_HOLD_BASE
import com.woodlandweave.run.input.TouchHold
import com.woodlandweave.run.input.TouchSteer
import com.woodlandweave.run.input.touchTarget
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchSteerTest {
    private val dt = 1.0 / 60

    @Test fun aFingerThatJustWentDownDoesNotTurnAtOnce() {
        assertEquals(0.0, touchTarget(TouchHold(-1, 0f, 1000), 1000), 1e-9)
    }

    @Test fun holdingAloneBuildsUpToAGentleTurnOnItsSide() {
        assertEquals(-TOUCH_HOLD_BASE, touchTarget(TouchHold(-1, 0f, 0), 2000), 1e-9)
        assertEquals(TOUCH_HOLD_BASE, touchTarget(TouchHold(1, 0f, 0), 2000), 1e-9)
    }

    @Test fun theDragOutToItsSideGivesTheStrengthAndDraggingBackTakesItOff() {
        val full = touchTarget(TouchHold(1, TOUCH_FULL_DRAG_DP + TOUCH_DEAD_DP, 0), 2000)
        assertEquals(1.0, full, 1e-9)
        assertEquals(-1.0, touchTarget(TouchHold(-1, TOUCH_FULL_DRAG_DP + TOUCH_DEAD_DP, 0), 2000), 1e-9)
        val half = touchTarget(TouchHold(1, TOUCH_FULL_DRAG_DP * 0.4f + TOUCH_DEAD_DP, 0), 2000)
        assertTrue(half > TOUCH_HOLD_BASE && half < 1.0)
        assertEquals(0.0, touchTarget(TouchHold(1, -60f, 0), 2000), 1e-9)   // dragged back past where it went down: straight
    }

    @Test fun theSteeringBuildsUpSmoothlyWithoutOvershoot() {
        val s = TouchSteer()
        var prev = 0.0; var first = 0.0; var peak = 0.0
        for (i in 0 until 120) {
            val v = s.step(1.0, dt)
            if (i == 0) first = v
            assertTrue("never goes back while building up", v >= prev - 1e-9)
            prev = v; peak = maxOf(peak, v)
        }
        assertTrue("no jump on the first frame: $first", first < 0.05)
        assertTrue("no overshoot: $peak", peak <= 1.0 + 1e-9)
        assertTrue("it gets there: $prev", prev > 0.98)
    }

    @Test fun releaseLetsGoGradually() {
        val s = TouchSteer()
        repeat(120) { s.step(1.0, dt) }
        var v = 1.0
        repeat(6) { v = s.step(0.0, dt) }            // 0.1 s after the release
        assertTrue("still turning: $v", v > 0.5)
        repeat(180) { v = s.step(0.0, dt) }
        assertEquals(0.0, v, 1e-9)                    // and finally straight, no tail
    }

    @Test fun aFingerOnTheOtherSideTurnsThroughTheMiddleWithoutASnap() {
        val s = TouchSteer()
        repeat(120) { s.step(-1.0, dt) }
        var prev = s.step(-1.0, dt); var worst = 0.0; var crossed = false
        repeat(90) {
            val v = s.step(1.0, dt)
            worst = maxOf(worst, abs(v - prev))
            if (v > 0) crossed = true
            prev = v
        }
        assertTrue("it does cross over", crossed)
        assertTrue("no frame jumps: $worst", worst < 0.14)
        assertTrue(prev > 0.95)
    }

    @Test fun smallIntensityIsFinerThanLinear() {
        val s = TouchSteer()
        repeat(240) { s.step(0.5, dt) }
        val v = s.step(0.5, dt)
        assertTrue("half the intensity is clearly under half the steering: $v", v < 0.45 && v > 0.25)
    }
}
