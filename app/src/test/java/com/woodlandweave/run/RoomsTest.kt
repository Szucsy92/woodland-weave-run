/*
 * Woodland Weave Run - RoomsTest.kt
 * Rooms (net/Rooms.kt): codes read back from any text, the list there and back, what a greeting changes, pictures and runs in pieces; and a room's game played by two and three phones over a bad line:
 * the other one chooses first, then in turn, all start the same race, and a new one begins anew.
 */
package com.woodlandweave.run

import com.woodlandweave.run.net.*
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RoomsTest {
    @Test fun theCodeComesBackFromAnyText() {
        val r = SavedRoom(newCode(), "Árvíz & tükör", true, 5)
        assertEquals(r.code to r.name, readRoom(shareRoom(r))); assertEquals(r.code, readRoom("  ${showCode(r.code)} ")!!.first); assertEquals(r.code, readRoom("code: ${showCode(r.code).lowercase()}, come!")!!.first)
        assertEquals(r.code, readRoom(r.code.uppercase())!!.first); assertNull(readRoom("hello there everyone nice")); assertNull(readRoom("")); assertNull(readRoom("abcde-fghij"))
        val a = newCode(); val b = newCode(); assertEquals(friendRoom(a, b), friendRoom(b, a)); assertTrue(validCode(friendRoom(a, b)))
    }
    @Test fun theRoomsAreKept() {
        val l = listOf(SavedRoom(newCode(), "Esti\tkör", true, 7, listOf(Member(newCode(12), "Anna: ü,x", 3, markOf(byteArrayOf(1)), 99))), SavedRoom(newCode(), "", false, 8))
        assertEquals(l.map { it.copy(name = cleanRoom(it.name)) }, readRooms(writeRooms(l))); assertTrue(readRooms("junk\n\n\t\t").isEmpty())
    }
    @Test fun aGreetingBringsWhatHasChanged() {
        var r = SavedRoom(newCode(), "x", true, 0); val h = Hello(newCode(12), "Anna", 2, markOf(byteArrayOf(4))); assertEquals(h, parseHello(encodeHello(h)))
        var m = meet(r, h, 10) { false }; assertTrue(m.changed && m.askPicture); r = m.room
        m = meet(r, h, 20) { true }; assertFalse(m.changed); assertFalse(m.askPicture); assertEquals(20, m.room.members[0].seen)
        m = meet(r, h.copy(name = "Panni"), 30) { true }; assertTrue(m.changed); assertEquals("Panni", m.room.members.single().name)
        assertTrue(meet(r, h.copy(picture = markOf(byteArrayOf(5))), 30) { it == h.picture }.askPicture); assertNull(parseHello("dev=x")); assertEquals("", cleanMark("../../etc/passwd"))
    }
    @Test fun aPictureInPieces() {
        val b = Random(1).nextBytes(30_000); val p = cutBlob("pic", markOf(b), b); assertTrue(p.size > 3); val q = BlobIn(); var got: ByteArray? = null
        for (x in p.shuffled(Random(2)) ) q.add("a", parseBlob(x)!!)?.let { got = it }; assertArrayEquals(b, got); assertNull(parseBlob("k=pic;id=short;i=0;n=1;d=")); assertTrue(cutBlob("run", "x".repeat(20), ByteArray(900_000)).isEmpty())
    }
    @Test fun aDareThereAndBack() {
        val d = Dare(newCode(), newCode(12), newCode(12), "Anna", 1, 3, 2, 83_250); assertEquals(d, parseDare(encodeDare(d))); val r = DareResult(d.id, d.from, "Bob", 80_000, true); assertEquals(r, parseResult(encodeResult(r))); assertNull(parseDare(encodeDare(d.copy(ms = 5))))
    }

    /** Phones in one room, each message late and some lost. */
    private class Line(names: Int, val rnd: Random, val lost: Double) {
        val devs = List(names) { newCode(12) }; val play = devs.map { RoomPlay(it) }; var now = 1000L; private val air = ArrayList<Triple<Long, Int, String>>(); val started = Array(names) { ArrayList<String>() }; val on = BooleanArray(names) { true }; private val starts = ArrayList<Triple<Long, Int, Pair<String, Int>>>()
        fun step(prepare: Boolean = true) {
            now += 100
            for ((i, p) in play.withIndex()) if (on[i]) {
                p.tick(now); if (prepare && p.key.isNotEmpty()) p.prepared(p.key)
                if (p.go) { val id = newCode(); val n = p.round; start(i, id, n); for (k in play.indices) if (k != i && on[k] && play[k].mine.play) starts += Triple(now + 50 + rnd.nextLong(900), k, id to n) }   // (the start itself goes three times: it comes, but often after the word that the others are off)
                if (now % 500 == 0L) for (k in play.indices) if (k != i && on[k] && rnd.nextDouble() > lost) air += Triple(now + 50 + rnd.nextLong(400), k, encodeSeat(p.mine))
            }
            for (m in starts.filter { it.first <= now }) { starts.remove(m); start(m.second, m.third.first, m.third.second) }
            for (m in air.filter { it.first <= now }) { air.remove(m); if (on[m.second]) play[m.second].heard(parseSeat(m.third)!!, now) }
        }
        private fun start(i: Int, id: String, n: Int) { if (started[i].lastOrNull() != id) { started[i] += id; play[i].begin(id, n) } }
        fun run(s: Double, prepare: Boolean = true) = repeat((s * 10).toInt()) { step(prepare) }
    }

    @Test fun theOtherChoosesFirstThenInTurn() {
        for (seed in 1..20) {
            val l = Line(2, Random(seed), .3); val (a, b) = l.play; a.sit(l.now); l.run(3.0); assertNull(a.chooser); assertFalse(a.go)
            b.sit(l.now); l.run(6.0)
            for (race in 0 until 5) {
                val who = if (race % 2 == 0) b else a; val not = if (race % 2 == 0) a else b
                assertTrue("race $race", who.myTurn && !not.myTurn); assertEquals(a.chooser!!.dev, b.chooser!!.dev); assertFalse(not.choose(3, 1)); assertTrue(who.choose(race + 1, race % 3)); l.run(8.0)
                assertEquals(race + 1, l.started[0].size); assertEquals(l.started[0], l.started[1])
                l.run(3.0); a.end(); l.run(1.0); b.end(); l.run(6.0); assertFalse(a.go || b.go); a.next(); b.next(); l.run(3.0)
            }
        }
    }
    @Test fun nobodyIsStartedBeforeHeIsReady() {
        val l = Line(2, Random(5), .2); val (a, b) = l.play; a.sit(l.now); l.run(1.0); b.sit(l.now); l.run(5.0, false); assertTrue(b.choose(2, 0)); l.run(10.0, false); assertTrue(l.started[0].isEmpty())
        l.run(5.0); assertEquals(1, l.started[0].size)
        // after the race: only when both have said so
        a.end(); b.end(); l.run(4.0); assertTrue(a.choose(4, 1)); l.run(6.0); assertEquals(1, l.started[1].size); b.next(); l.run(6.0); assertEquals(2, l.started[1].size)
    }
    @Test fun whoComesNewBeginsAnew() {
        val l = Line(2, Random(9), .1); val (a, b) = l.play; a.sit(l.now); l.run(1.0); b.sit(l.now); l.run(5.0); b.choose(1, 1); l.run(6.0); a.end(); b.end(); a.next(); l.run(4.0); assertTrue(a.myTurn)
        b.stand(); a.left(l.devs[1]); l.on[1] = false; l.run(40.0); l.on[1] = true; b.clear(); b.sit(l.now); l.run(6.0); assertTrue(b.myTurn); assertFalse(a.myTurn); assertEquals(0, a.round)
    }
    @Test fun threeTakeTurns() {
        val l = Line(3, Random(3), .2); for (p in l.play) { p.sit(l.now); l.run(2.0) }; l.run(5.0); val order = ArrayList<Int>()
        repeat(6) { val i = l.play.indexOfFirst { it.myTurn }; order += i; assertTrue(l.play[i].choose(it, 1)); l.run(10.0); for (p in l.play) p.end(); l.run(4.0); for (p in l.play) p.next(); l.run(2.0) }
        assertEquals(listOf(1, 2, 0, 1, 2, 0), order); assertEquals(6, l.started[0].size); assertEquals(l.started[0], l.started[2])
    }
}
