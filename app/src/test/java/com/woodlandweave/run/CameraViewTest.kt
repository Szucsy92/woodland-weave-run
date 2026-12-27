/*
 * Woodland Weave Run - CameraViewTest.kt
 * The race camera setting: the wide view behind the orb is the default (3.0.0: the courses are made to be seen); Woodland's own eye and the close view are still there.
 */
package com.woodlandweave.run

import com.woodlandweave.run.data.Settings
import com.woodlandweave.run.sim.CameraView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraViewTest {
    @Test fun theActionViewIsTheDefault() = assertEquals(CameraView.ACTION, Settings().cameraView)

    @Test fun theViewsGoFromTheEyeInTheOrbToTheWideOne() {
        assertEquals(0.0, CameraView.WOODLAND.back, 0.0)
        assertTrue(CameraView.WOODLAND.back < CameraView.NEAR.back && CameraView.NEAR.back < CameraView.CHASE.back && CameraView.CHASE.back == CameraView.ACTION.back)   // (Action rides where Far does, 7.8.0)
        assertTrue(CameraView.WOODLAND.up < CameraView.NEAR.up && CameraView.NEAR.up < CameraView.CHASE.up && CameraView.CHASE.up == CameraView.ACTION.up)
    }
}
