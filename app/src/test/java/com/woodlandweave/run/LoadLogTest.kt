package com.woodlandweave.run

import com.woodlandweave.run.diag.LoadLog
import com.woodlandweave.run.diag.LoadLog.Load
import com.woodlandweave.run.diag.RunLog
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** The log of what is loaded in play and of the late frames (diag/LoadLog.kt). */
class LoadLogTest {
    private val log = RunLog(); private var at = 1_000_000_000L; private val was = LoadLog.later
    @Before fun setUp() { LoadLog.ON = true; LoadLog.reset(); LoadLog.later = { it() } }
    @After fun tearDown() { LoadLog.reset(); LoadLog.later = was; LoadLog.ON = false }
    /** The beginning of a frame, [ms] after the one before. */
    private fun frame(ms: Double, playing: Boolean = true, run: Boolean = playing, diary: Boolean = false) { at += (ms * 1e6).toLong(); LoadLog.frame(playing, run, 16.7, diary, { "mode=TEST" }, log, at) }
    private fun lines(mark: String) = log.text().lines().filter { mark in it }

    @Test fun aSecondIsALineWithThePiecesInIt() {
        frame(16.7, playing = false); LoadLog.load(Load.COURSE) { LoadLog.up(5_000_000) }; frame(16.7, playing = false); frame(16.7)
        repeat(61) { i -> LoadLog.up(20_480); if (i == 10 || i == 11) LoadLog.load(Load.GROUND) { LoadLog.up(30_720); LoadLog.load(Load.SOIL) { LoadLog.up(10_240) } }; LoadLog.work(2_000_000, 5_000_000); frame(16.7) }
        assertTrue(log.text(), log.text().startsWith("=== RUN ")); assertTrue(lines("before the start").single().contains("course 1x 4883 kB"))
        val l = lines("LOAD t=").single(); for (q in listOf("fps=59.9", "late=0", "ground 2x 80 kB (most 40 kB", "every frame 20 kB")) assertTrue("$q in $l", q in l); assertFalse(l.contains("soil")); assertTrue(lines("HITCH").isEmpty())
    }

    @Test fun aLateFrameTellsWhatItDid() {
        frame(16.7, playing = false); frame(16.7); repeat(20) { frame(16.7) }
        LoadLog.load(Load.CAVE) { LoadLog.up(102_400) }; LoadLog.work(3_000_000, 9_000_000); frame(16.7)
        LoadLog.work(1_000_000, 4_000_000); frame(50.0); repeat(20) { frame(16.7) }; frame(16.7, playing = false, run = true); frame(400.0, playing = false, run = true); frame(16.7, playing = false)
        val h = lines("HITCH").single(); assertTrue(h, "50.0 ms: game 1.0, drawing 4.0, waiting 45.0 | loaded nothing" in h); assertTrue(h, "the frame before cave 1x 100 kB" in h)
        assertTrue(lines("LOADS of the run").single().contains("1 late")); assertTrue(lines("nothing loaded").single().contains("late 1")); assertTrue(lines("cave: 1 pieces").single().contains("frames 1, late 0"))
    }

    @Test fun aSlowPhoneIsNotOneLongHitch() {
        frame(16.7, playing = false); frame(16.7); repeat(600) { frame(30.0) }; assertTrue("${lines("HITCH").size}", lines("HITCH").size < 60); assertTrue(lines("LOAD t=").last().contains("fps=33.3"))
    }

    @Test fun withTheDiaryOnThereIsNoSecondHeader() { frame(16.7, playing = false); frame(16.7, diary = true); assertFalse(log.text().contains("=== RUN")); assertTrue(log.text().contains("before the start")) }

    @Test fun theFileIsWrittenAside() {
        val f = File.createTempFile("run", ".txt"); val jobs = ArrayList<() -> Unit>(); val l = RunLog(f, aside = { jobs += it }); l.beginRun("a"); l.flush()
        assertEquals(0L, f.length()); jobs.forEach { it() }; assertTrue(f.readText().startsWith("=== RUN")); f.delete()
    }
}
