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
    @Test fun lightsAreToldOnlyWhenTheyCost() {
        val r = report(600, 1.0, 4.0, 1.0, 1.0, 1.0)
        assertTrue("térbeli rácsot" !in text(r, .05))
        assertTrue("térbeli rácsot" in text(r, .5))
    }
}
