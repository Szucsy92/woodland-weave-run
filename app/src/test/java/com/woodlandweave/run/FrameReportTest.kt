package com.woodlandweave.run

import com.woodlandweave.run.diag.FrameReport
import org.junit.Assert.assertTrue
import org.junit.Test

/** The evaluation of the measured GPU times (diag/FrameReport.kt). */
class FrameReportTest {
    private fun report(n: Int, vararg ms: Double) = FrameReport().also { r -> repeat(n) { r.add(ms.copyOf(FrameReport.Pass.values().size), 16.7, 1.0, 0) } }
    private fun text(r: FrameReport, lights: Double = 0.0) = r.lines("teszt", 3.0, lights).joinToString("\n")

    @Test fun fewFramesGiveNoVerdict() = assertTrue("nem érdemes" in text(report(10, 1.0, 2.0, 1.0, 1.0, 1.0)))
    @Test fun roomInTheBudget() = assertTrue("nem indokolt" in text(report(600, 1.0, 4.0, 1.0, 1.0, 1.0)))
    @Test fun dearestPassIsNamed() = assertTrue("menet: fénysugarak" in text(report(600, 1.0, 4.0, 1.0, 9.0, 1.0)))
    /** An A34 (8.8.0): the passes add up to 21 ms of the 16.7 there are, and every picture is on time: they are worked on at once. */
    @Test fun passesThatOverlapAreNoTrouble() {
        val r = report(600, .4, 4.5, 5.2, 1.7, 5.4, 4.3); assertTrue("időben" in r.lines("teszt", 6.0, 0.0, true).joinToString()); assertTrue("legdrágább" in r.lines("teszt", 6.0, 0.0, false).joinToString())
    }
    @Test fun lightsAreToldOnlyWhenTheyCost() {
        val r = report(600, 1.0, 4.0, 1.0, 1.0, 1.0)
        assertTrue("térbeli rácsot" !in text(r, .05))
        assertTrue("térbeli rácsot" in text(r, .5))
    }
}
