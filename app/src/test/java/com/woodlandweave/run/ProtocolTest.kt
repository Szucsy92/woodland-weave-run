/*
 * Woodland Weave Run - ProtocolTest.kt
 * The multiplayer's language (net/Protocol.kt): every message there and back, nothing malformed let through, an orb's whole state, and the clock offset
 * from ping-pongs.
 */
package com.woodlandweave.run

import com.woodlandweave.run.net.*
import com.woodlandweave.run.sim.PodSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test fun codesAndNames() {
        assertTrue(validCode(newCode()) && validCode(newCode(12), 12))
        assertEquals("Racer", cleanName("  \u0007 ")); assertEquals(20, cleanName("x".repeat(50)).length)
    }

    @Test fun everyMessageThereAndBack() {
        val st = Start(newCode(), 1_766_000_000_000L, listOf(Entry(newCode(12), "Anna, the: fast", 0), Entry(newCode(12), "Bob", 1)), RaceRules(3, 1, 1, 4))
        assertEquals(st, parseStart(encodeStart(st)))
        assertEquals(123L, parsePing(encodePing(123)))
        assertEquals(1L to 2L, parsePong(encodePong(1, 2)))
    }

    @Test fun nothingMalformedGetsThrough() {
        assertNull(decodeKv("no-equals"))
        assertNull(decodeKv("a=b;" + "x".repeat(KV_MAX)))
        // a start with two pods on one slot, or none at all
        assertNull(parseStart(encodeStart(Start(newCode(), 1, listOf(Entry(newCode(12), "a", 0), Entry(newCode(12), "b", 0)), RaceRules(3, 1, 0)))))
        assertNull(parseStart(encodeKv(mapOf("id" to newCode(), "go" to "1", "laps" to "3", "diff" to "1", "course" to "0", "grid" to "bad"))))
    }

    @Test fun anOrbsWholeStateThereAndBack() {
        val p = PodSample(61.234, -120.5, 88.25, 2.5, 33.0, -4.5, 2, 1234, true, true, 61.2, 407.25, -12.5, .6, .0, .8, -.8, .0, .6, 1.25, 1.8, 0.0, .6, .2, .75, 1, 321, -7.5, true, 5)
        val b = encodeState(p, 77); assertEquals(STATE_BYTES, b.size)
        val (q, seq) = decodeState(b)!!; assertEquals(77, seq)
        assertEquals(p.t, q.t, .001); assertEquals(p.x, q.x, .001); assertEquals(p.y, q.y, .001); assertEquals(p.z, q.z, .001); assertEquals(p.heading, q.heading, 1e-3)
        assertEquals(p.vx, q.vx, .01); assertEquals(p.vy, q.vy, .01); assertEquals(p.vz, q.vz, .01); assertEquals(p.nx, q.nx, 1e-3); assertEquals(p.uz, q.uz, 1e-3); assertEquals(p.ux, q.ux, 1e-3)
        assertEquals(p.lap, q.lap); assertEquals(p.index, q.index); assertEquals(p.line, q.line); assertEquals(p.spot, q.spot); assertEquals(p.side, q.side, .01); assertTrue(q.crossed && q.turbo && q.held); assertEquals(5, q.resets)
        assertEquals(p.air, q.air, .001); assertEquals(p.turboLeft, q.turboLeft, .001); assertEquals(p.shotT, q.shotT, .001); assertEquals(p.caughtT, q.caughtT, .001); assertEquals(p.energy, q.energy, .01); assertEquals(61.2, q.finishTime, .001)
        assertEquals(-1.0, decodeState(encodeState(p.copy(finishTime = -1.0, shotT = -1.0), 1))!!.first.finishTime, 0.0)
        assertNull(decodeState(ByteArray(10))); val bad = b.copyOf(); bad[0] = 9; assertNull(decodeState(bad))
        assertNull(decodeState(encodeState(p.copy(x = Double.NaN), 1))); assertNull(decodeState(encodeState(p.copy(x = 1e7), 1)))
        assertEquals(12L to 34L, readPong(fastPong(fastPing(12), 34)!!)); assertNull(readPong(b)); assertNull(fastPong(b, 1))
    }

    @Test fun theClockOffsetFromPingPongs() {
        val c = ClockSync()
        // their clock is 5000 ms ahead; the one-way trips vary, the quickest round trips are the truest
        val trips = listOf(40L to 40L, 200L to 30L, 35L to 35L, 30L to 300L, 50L to 50L)
        var t = 1000L
        for ((out, back) in trips) { c.add(t, t + out + 5000, t + out + back); t += 500 }
        assertTrue("offset ${c.offset}", kotlin.math.abs(c.offset - 5000) <= 10)
        assertEquals(70L, c.rtt)
        c.add(10, 5, 5)   // a negative round trip: ignored
        assertEquals(5, c.count)
    }
}
