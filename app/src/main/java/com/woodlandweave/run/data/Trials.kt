/*
 * Woodland Weave Run - data/Trials.kt
 * The time trials (6.0.0): every one that was driven to its end is written down (when, which course, how hard, how long) and kept as a run that can be watched, raced against and sent (sim/Ghost.kt).
 * The best of every course and difficulty stays for good; of the others the newest [KEEP] are kept. A file each, some 4 kB. Also the runs friends have sent to be beaten. Plain files (TrialsTest).
 */
package com.woodlandweave.run.data

import com.woodlandweave.run.sim.Ghost
import com.woodlandweave.run.world.CourseCatalog
import java.io.File

class Trials(private val dir: File) {
    /** One line of the log. [best]: the quickest on its course at its difficulty. */
    data class Entry(val at: Long, val track: Int, val difficulty: Int, val timeMs: Int, val lapMs: Int, val best: Boolean)
    private val runs = ArrayList<Ghost>()
    @Volatile private var log: List<Entry> = emptyList()
    init { dir.mkdirs(); for (f in dir.listFiles { f -> f.name.endsWith(".run") } ?: emptyArray()) Ghost.unpack(f.readBytes(), CourseCatalog.count)?.let { runs += it }; note() }

    /** All of them, the newest first. */
    fun list(): List<Entry> = log
    @Synchronized fun run(at: Long): Ghost? = runs.firstOrNull { it.at == at }
    @Synchronized fun best(track: Int, difficulty: Int): Ghost? = runs.filter { it.track == track && it.difficulty == difficulty }.minByOrNull { it.timeMs }

    /** Writes [g] down. True: it is the best on its course so far. */
    @Synchronized fun add(g: Ghost): Boolean {
        val was = best(g.track, g.difficulty); runs += g; runCatching { File(dir, "${g.at}.run").writeBytes(g.pack()) }
        val stay = runs.filter { best(it.track, it.difficulty) === it }.toSet() + runs.sortedByDescending { it.at }.take(KEEP)
        for (r in runs.toList()) if (r !in stay) drop(r); note(); return was == null || g.timeMs < was.timeMs
    }
    @Synchronized fun remove(at: Long) { run(at)?.let { drop(it) }; note() }
    private fun drop(g: Ghost) { runs.remove(g); File(dir, "${g.at}.run").delete() }
    private fun note() { log = runs.sortedByDescending { it.at }.map { Entry(it.at, it.track, it.difficulty, it.timeMs, it.bestLapMs, best(it.track, it.difficulty) === it) } }
    companion object { const val KEEP = 40 }
}
