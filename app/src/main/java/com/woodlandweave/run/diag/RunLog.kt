package com.woodlandweave.run.diag

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The diary of the runs: every start of a game opens a "=== RUN" block and the engine writes into it (see [RunTrace]) until the run is over.
 * It is kept in memory and in a file of the app (it survives the app being closed), the oldest runs are dropped when it passes [maxChars],
 * and the settings can save all of it as a .txt (Run log, Save). Nothing leaves the phone by itself.
 */
class RunLog(private val file: File? = null, private val maxChars: Int = 400_000) {
    private val sb = StringBuilder()

    /** What the header of every run says about the app (set by the activity: version and build). */
    @Volatile var appInfo: String = ""

    init {
        try { if (file != null && file.exists()) sb.append(file.readText()) } catch (_: Exception) { /* a broken file starts a new diary */ }
    }

    @Synchronized fun beginRun(header: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.append("=== RUN ").append(stamp).append(' ').append(appInfo).append(' ').append(header).append('\n')
        trim()
    }

    @Synchronized fun line(text: String) { sb.append(text).append('\n') }

    /** Writes the diary to its file (at the end of a run, and when the game is paused). */
    @Synchronized fun flush() {
        if (file == null) return
        try { file.writeText(sb.toString()) } catch (_: Exception) { /* the diary is best effort */ }
    }

    @Synchronized fun text(): String = sb.toString()

    @Synchronized fun runs(): Int = RUN_MARK.let { m -> var n = 0; var i = sb.indexOf(m); while (i >= 0) { n++; i = sb.indexOf(m, i + m.length) }; n }

    /** "3 runs, 41 KB", for the settings. */
    @Synchronized fun summary(): String = "${runs()} runs, ${(sb.length + 512) / 1024} KB"

    @Synchronized fun clear() { sb.setLength(0); flush() }

    private fun trim() {
        if (sb.length <= maxChars) return
        // Drop whole runs from the oldest; never the one just begun.
        val last = sb.lastIndexOf(RUN_MARK)
        var cut = sb.indexOf(RUN_MARK, sb.length - maxChars * 3 / 4)
        if (cut < 0 || cut > last) cut = last
        if (cut > 0) sb.delete(0, cut)
    }

    private companion object { const val RUN_MARK = "=== RUN " }
}
