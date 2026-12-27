/*
 * Woodland Weave Run - HoursTest.kt
 * Every land and course has the hour that suits its colours (LookSpec.hour, 7.8.0), and only Auto goes by the clock.
 */
package com.woodlandweave.run

import com.woodlandweave.run.data.Settings
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HoursTest {
    @Test fun everyPlaceHasItsOwn() {
        val h = CourseCatalog.specs.take(CourseCatalog.LANDS).map { it.look.hour }; assertTrue("$h", h.all { it in 0.0..1.0 }); assertEquals("no two alike: $h", h.size, h.distinct().size); assertEquals(Wilds.LANDS, h.size)
        assertTrue("the mountain by day", h[Wilds.MOUNTAIN] in .40..0.60); assertTrue("the gorge at sunset", h[Wilds.GORGE] in .66..0.78); assertTrue("the volcano in the dark", h[Wilds.VOLCANIC] > .82)
    }
    @Test fun onlyAutoGoesByTheClock() {
        assertEquals(.7, timeOfDayFor(ForestMood.MANUAL, .7, 12.5), 0.0); assertEquals(.5, timeOfDayFor(ForestMood.AUTO, .7, 12.5), 1e-9)
        assertTrue("nothing else sets one", Settings().timeOfDay < 0 && Settings().raceTimeOfDay < 0)
    }
    /** The cards say how long a course is without building it. */
    @Test fun theCardsSayTheLength() { for (c in 0..CourseCatalog.NOMAD) { val w = CourseWorlds.get(c); assertEquals(w.spec.name, (if (w.spec.closed) w.route.main.length else w.goal).toInt(), w.spec.metres) } }
}
