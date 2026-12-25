/*
 * Woodland Weave Run - LessonTest.kt
 * What a new player is shown (sim/Lesson.kt): one thing at a time, when he needs it, each once; tilt and touch each have their own.
 */
package com.woodlandweave.run

import com.woodlandweave.run.sim.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonTest {
    private val run = Situation(); private val hurt = Situation(hit = true, hits = 1)
    private val grid = Situation(grid = true, calm = 0.0); private val shot = Situation(driving = true, boosted = true); private val drives = Situation(driving = true, calm = 2.0); private val bend = Situation(driving = true, bend = true, calm = 2.0)
    /** All he is shown in a race from the grid on, in order. */
    private fun race(touch: Boolean, from: Int): Pair<List<Card>, Int> {
        var known = from; val seen = ArrayList<Card>()
        for (m in listOf(grid, shot, drives, drives, drives, bend, bend, bend)) lessonFor(true, touch, known, m)?.let { seen += it.card; known = known or it.card.bit }
        return seen to known
    }

    @Test fun inARunTheSteeringThenTheFirstHit() {
        val first = lessonFor(false, false, 0, hurt)!!; assertEquals("how he steers comes first", Card.TILT, first.card); assertTrue(first.held && !first.ring)
        assertNull("nothing of the ring before he is hurt", lessonFor(false, false, TAUGHT_TILT, run))
        val hit = lessonFor(false, false, TAUGHT_TILT, hurt)!!; assertEquals(Card.HIT, hit.card); assertTrue(hit.ring); assertNull("once is enough", lessonFor(false, false, TAUGHT_TILT or TAUGHT_HIT, hurt))
    }
    @Test fun inARaceTheStartTheGasThenTheBrake() {
        val (seen, known) = race(false, TAUGHT_TILT); assertEquals(listOf(Card.BOOST, Card.GAS, Card.BRAKE), seen); assertEquals(emptyList<Card>(), race(false, known).first)
        assertTrue(lessonFor(true, false, 0, grid)!!.start)
        assertEquals("never run before: how he steers too, once he goes", listOf(Card.BOOST, Card.GAS, Card.TILT, Card.BRAKE), race(false, 0).first)
        assertNull("not one on the heels of the other", lessonFor(true, false, TAUGHT_BOOST, Situation(driving = true, calm = .5)))
        val b = TAUGHT_TILT or TAUGHT_BOOST or TAUGHT_GAS; assertNull("no bend, no brake", lessonFor(true, false, b, drives)); assertEquals("but not never", Card.BRAKE, lessonFor(true, false, b, Situation(driving = true, calm = 20.0))!!.card)
    }
    @Test fun touchHasItsOwn() {
        val all = TAUGHT_TILT or TAUGHT_HIT or TAUGHT_BOOST or TAUGHT_GAS or TAUGHT_BRAKE
        assertEquals(Card.TOUCH, lessonFor(false, true, all, run)!!.card); assertEquals("in a race the finger on the gas steers", listOf(Card.DRAG), race(true, all or TAUGHT_TOUCH).first)
        assertEquals(listOf(Card.BOOST, Card.GAS, Card.DRAG, Card.BRAKE), race(true, 0).first); assertEquals("and back to tilt", Card.TILT, lessonFor(false, false, all and TAUGHT_TILT.inv(), run)!!.card)
    }
    @Test fun friendsDoNotWait() {
        val gas = lessonFor(true, false, TAUGHT_TILT, grid, held = false)!!; assertEquals(Card.GAS, gas.card); assertFalse(gas.held || gas.start)
        val known = TAUGHT_TILT or TAUGHT_GAS; assertNull(lessonFor(true, false, known, drives, held = false)); val full = lessonFor(true, false, known, Situation(driving = true, ready = true), held = false)!!; assertEquals("the boost when its ring is full", Card.BOOST, full.card); assertFalse(full.start)
    }
    /** Who saw it all at once (6.6.0 to 6.7.0) is not shown it again. */
    @Test fun nothingComesAgainWithTheUpdate() { val old = 1 or 2 or 4 or 8; for (touch in booleanArrayOf(false, true)) { assertEquals(emptyList<Card>(), race(touch, old).first); assertNull(lessonFor(false, touch, old, hurt)) } }

    @Test fun theRingFillsAndGoesBack() {
        for (hits in 1..4) {
            var last = hits; assertEquals(hits, ringAt(0.0, hits)); var t = 0.0
            while (t < ringBack(hits)) { val n = ringAt(t, hits); assertTrue("a step at a time", n == last || n == last + 1); last = n; t += .01 }
            assertEquals("full", 4, last); assertEquals("full for a while", 4, ringAt(ringBack(hits) - 1.5, hits)); assertEquals("and what it is", hits, ringAt(ringBack(hits) + .01, hits)); assertTrue(ringOver(hits) - ringBack(hits) > 1 && ringOver(hits) < 7)
        }
    }
}
