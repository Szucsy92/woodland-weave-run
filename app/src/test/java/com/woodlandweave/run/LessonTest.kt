/*
 * Woodland Weave Run - LessonTest.kt
 * What a new player is shown (sim/Lesson.kt): each thing once, the steering in a race only if no run has shown it, and touch when somebody goes over to it.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonTest {
    @Test fun aRunFirstThenARace() {
        var known = 0
        val run = lessonFor(false, false, known)!!; assertEquals(Steer.TILT, run.steer); assertTrue(run.ring && !run.race && run.held); known = known or run.bits
        assertNull("once is enough", lessonFor(false, false, known))
        val race = lessonFor(true, false, known)!!; assertEquals("nothing of the steering again", Steer.NONE, race.steer); assertTrue(race.ring && race.race); known = known or race.bits
        assertNull(lessonFor(true, false, known)); assertNull(lessonFor(false, false, known))
        // he goes over to touch: that alone, once, wherever he is first
        for (inRace in booleanArrayOf(false, true)) { val touch = lessonFor(inRace, true, known)!!; assertEquals(Steer.TOUCH, touch.steer); assertFalse(touch.ring); assertNull(lessonFor(inRace, true, known or touch.bits)) }
    }
    @Test fun aRaceFirst() {
        val race = lessonFor(true, true, 0)!!; assertEquals(Steer.TOUCH, race.steer); assertTrue(race.ring)
        val run = lessonFor(false, true, race.bits)!!; assertEquals("the way he steers he knows, the red ring he does not", Steer.NONE, run.steer); assertTrue(run.ring)
        // the one way seen in a run, the other chosen before his first race: the race's own things and nothing else
        assertEquals(Steer.NONE, lessonFor(true, true, TAUGHT_TILT or TAUGHT_RUN)!!.steer)
        assertFalse("friends do not wait", lessonFor(true, false, 0, held = false)!!.held)
    }
}
