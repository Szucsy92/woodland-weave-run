/*
 * Woodland Weave Run - CourseWorldsTest.kt
 * Paging through the course cards (7.0.0): one that stands is there at once, even while another is being built; one that was only passed by is not built at all.
 */
package com.woodlandweave.run

import com.woodlandweave.run.world.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class CourseWorldsTest {
    @Test fun whatStandsIsThereAtOnceAndWhatWasPassedByIsNotBuilt() {
        val a = CourseWorlds.get(1); assertSame(a, CourseWorlds.standing(1)); assertSame(a, CourseWorlds.get(1))
        for (k in 3..5) CourseWorlds.get(k); assertFalse(CourseWorlds.ready(1)); assertNull(CourseWorlds.standing(1))   // (the last three are kept)
        val five = CourseWorlds.standing(5)!!; val inside = CountDownLatch(1); val go = CountDownLatch(1); val asked = java.util.concurrent.atomic.AtomicInteger()
        val other = thread { CourseWorlds.build(1) { inside.countDown(); go.await(20, TimeUnit.SECONDS); true } }
        assertTrue(inside.await(20, TimeUnit.SECONDS)); val t = System.nanoTime(); assertSame(five, CourseWorlds.get(5)); assertTrue("it waited", System.nanoTime() - t < 200_000_000L)
        val passed = thread { if (CourseWorlds.build(2) { false } != null) asked.incrementAndGet() }; go.countDown(); other.join(); passed.join(); assertEquals(0, asked.get()); assertTrue(CourseWorlds.ready(1)); assertFalse(CourseWorlds.ready(2))
    }
    /** The noise remembers the corners of its cells: the same numbers whatever was asked before, on any thread. */
    @Test fun theNoiseIsTheSameInAnyOrder() {
        val r = java.util.Random(5); val at = List(4000) { Triple(r.nextDouble() * 900 - 450, r.nextDouble() * 900 - 450, r.nextInt(400)) }; val first = at.map { Noise.fbm(it.first, it.second, it.third, 4) }
        for (i in at.indices.reversed()) assertEquals(first[i], Noise.fbm(at[i].first, at[i].second, at[i].third, 4), 0.0)
        val out = DoubleArray(at.size); thread { for (i in at.indices) out[i] = Noise.fbm(at[i].first, at[i].second, at[i].third, 4) }.join(); for (i in at.indices) assertEquals(first[i], out[i], 0.0)
    }
}
