/*
 * Woodland Weave Run - diag/LoadLog.kt
 * For the hunt after the hitches (6.0.1, 6.0.2). They are found, so it is off since 6.0.3 ([ON]): nothing is measured or written any more.
 * While it is on it writes, in play, into the run log, whether the diary is switched on or not:
 *  - a line a second: the pictures a second, the slowest frame, how many were late, and what was loaded, in how many pieces, how big the biggest was and how long it took;
 *  - a line for every late frame (HITCH): how long it took, how much of that was the game's reckoning, the drawing and the waiting for the GPU or the phone, and what was loaded in it and just before;
 *  - at the end of the run a table: of the frames in which a thing was loaded, how many were late, next to those in which nothing was. That tells which load it is, or that it is none.
 * The game's thread only adds up numbers; the lines are made and written on a thread of their own, so the log makes no hitch itself. Pure Kotlin (LoadLogTest).
 */
package com.woodlandweave.run.diag

import java.util.concurrent.Executors
import kotlin.math.max

object LoadLog {
    /** Off since 6.0.3: the hitches are found, nothing is measured or written. (true: all of it is back.) */
    @JvmField var ON = false

    enum class Load(val label: String) {
        GROUND("ground"), HILLS("hill shade"), HORIZON("far hills"), CAVE("cave"), LAVA("lava"), LAKE("lake"), COURSE("course"), SOIL("soil texture"), WINDOW("trees chosen"), TREES("trees placed"),
        MESH("shapes"), SHADER("shaders"), TARGET("picture size"), WAIT("WAITED for ground")
    }

    /** Sums over some frames. */
    class Tally {
        val n = IntArray(KINDS); val bytes = LongArray(KINDS); val ns = LongArray(KINDS); val mostB = LongArray(KINDS); val mostNs = LongArray(KINDS)
        /** Frames in which this kind was loaded, and how many of them were late. */
        val frames = IntArray(KINDS); val late = IntArray(KINDS)
        var count = 0; var time = 0.0; var worst = 0.0; var lates = 0; var bare = 0; var bareLate = 0; var game = 0.0; var draw = 0.0; var steady = 0L; var mostFrame = 0L
        fun copy() = Tally().also { o -> n.copyInto(o.n); bytes.copyInto(o.bytes); ns.copyInto(o.ns); mostB.copyInto(o.mostB); mostNs.copyInto(o.mostNs); frames.copyInto(o.frames); late.copyInto(o.late)
            o.count = count; o.time = time; o.worst = worst; o.lates = lates; o.bare = bare; o.bareLate = bareLate; o.game = game; o.draw = draw; o.steady = steady; o.mostFrame = mostFrame }
        fun clear() { n.fill(0); bytes.fill(0); ns.fill(0); mostB.fill(0); mostNs.fill(0); frames.fill(0); late.fill(0)
            count = 0; time = 0.0; worst = 0.0; lates = 0; bare = 0; bareLate = 0; game = 0.0; draw = 0.0; steady = 0; mostFrame = 0 }
        fun add(f: Tally, ms: Double, isLate: Boolean) {
            count++; time += ms; worst = max(worst, ms); if (isLate) lates++; game += f.game; draw += f.draw; steady += f.steady; var any = false; var b = 0L
            for (k in 0 until KINDS) if (f.n[k] > 0) { any = true; b += f.bytes[k]; n[k] += f.n[k]; bytes[k] += f.bytes[k]; ns[k] += f.ns[k]; mostB[k] = max(mostB[k], f.mostB[k]); mostNs[k] = max(mostNs[k], f.mostNs[k]); frames[k]++; if (isLate) late[k]++ }
            if (!any) { bare++; if (isLate) bareLate++ }; mostFrame = max(mostFrame, b)
        }
        val fps get() = if (time > 0) count * 1000.0 / time else 0.0
        /** "ground 3x 96 kB (32 kB, 0.4 ms)": pieces, all of it, the biggest piece and the slowest. */
        fun loads(): String { val o = StringBuilder(); for (k in 0 until KINDS) if (n[k] > 0) { if (o.isNotEmpty()) o.append(", "); o.append(Load.entries[k].label).append(' ').append(n[k]).append('x')
            if (bytes[k] > 0) o.append(' ').append(kb(bytes[k])); o.append(" (most ").append(if (mostB[k] > 0) kb(mostB[k]) + ", " else "").append(f1(mostNs[k] / 1e6)).append(" ms)") }; return if (o.isEmpty()) "nothing" else o.toString() }
    }
    private val KINDS get() = Load.entries.size

    /** What the phone says of itself ("gc=1/4ms heat=0"); set by the activity, asked on the log's thread. */
    @Volatile var phone: () -> String = { "" }
    /** Where the lines are made: a thread of its own (the tests: at once). */
    @Volatile var later: (() -> Unit) -> Unit = { job -> writer.execute { runCatching(job) } }
    private val writer by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "loadlog").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } } }

    // ---- what is loaded (the game's thread) ----
    private var what = -1; private var piece = 0L; private var now = Tally(); private var before = Tally()

    /** [body] loads (a piece of) [kind]: what it sends up and how long it takes is put down to that. Within another load it counts as part of that one. */
    inline fun <T> load(kind: Load, body: () -> T): T { if (!ON || !begin(kind)) return body(); val t = System.nanoTime(); try { return body() } finally { end(System.nanoTime() - t) } }
    fun begin(kind: Load): Boolean { if (what >= 0) return false; what = kind.ordinal; piece = 0; return true }
    fun end(ns: Long) {
        val k = what; what = -1; if (piece == 0L && ns < 50_000L) return   // (it was there already)
        now.n[k]++; now.bytes[k] += piece; now.ns[k] += ns; now.mostB[k] = max(now.mostB[k], piece); now.mostNs[k] = max(now.mostNs[k], ns)
    }
    /** So many bytes go to the GPU. Outside a [load] they are what every frame sends (the trees' and sprites' places). */
    fun up(bytes: Int) { if (!ON) return; if (what >= 0) piece += bytes else now.steady += bytes }

    /** Something big was worked out on another thread: it can still take a core away from the game. Any thread. */
    fun aside(label: String, ns: Long) { if (ON) synchronized(asides) { if (asides.length < 300) asides.append(' ').append(label).append(' ').append(f1(ns / 1e6)).append("ms") } }
    private val asides = StringBuilder()
    private fun takeAsides(): String = synchronized(asides) { val s = asides.toString(); asides.setLength(0); s }

    // ---- the frames ----
    private var last = 0L; private var beat = 16.7; private var inRun = false; private var t = 0.0; private var mean = 16.7; private var lines = 0
    private val second = Tally(); private val run = Tally(); private val menu = Tally()
    /** How the picture is drawn just now, and where he is: for the line. */
    var hz = 60.0; var scale = 1.0; var lite = 0; var x = 0.0; var z = 0.0; var v = 0.0

    /** How long the frame's two halves took (ns). */
    fun work(gameNs: Long, drawNs: Long) { now.game = gameNs / 1e6; now.draw = drawNs / 1e6 }

    /**
     * Once a frame, at its very beginning: the one before it is over. [playing]: he is running; [stillRun]: or the run is only paused. [frameMs]: how long a frame may take. [diary]: the run log is written
     * anyway (else the run gets a header here).
     */
    fun frame(playing: Boolean, stillRun: Boolean, frameMs: Double, diary: Boolean, header: () -> String, log: RunLog, clock: Long = System.nanoTime()) {
        if (!ON) return
        val ms = (clock - last) / 1e6; val ok = last != 0L && ms < 5000; last = clock; val allowed = beat; beat = frameMs
        if (stillRun && !inRun) {
            inRun = true; t = 0.0; lines = 0; run.clear(); second.clear(); mean = frameMs; val m = menu.copy(); menu.clear(); val h = if (diary) null else header(); val a = takeAsides()
            later { if (h != null) log.beginRun("$h (loading and frame times only)"); log.line("  LOADED before the start: ${m.loads()}; most in one frame ${kb(m.mostFrame)}; ${m.lates} late of ${m.count}, worst ${f1(m.worst)} ms; aside:${a.ifEmpty { " nothing" }}") }
        }
        val f = now; now = before; before = f; now.clear()   // ([f]: the frame that is over; [now], from here on, the new one)
        if (inRun && !stillRun) { close(log); return }
        if (!ok) return
        if (!playing) { if (!inRun) menu.add(f, ms, ms > 1.5 * allowed); return }
        t += ms / 1000
        val late = ms > max(1.5 * allowed, 1.5 * mean); mean += (minOf(ms, 60.0) - mean) * .05
        second.add(f, ms, late); run.add(f, ms, late)
        if (late && lines++ < LINES) { val at = t; val own = f.copy(); val prev = earlier; later {
            log.line("  HITCH t=${f2(at)} ${f1(ms)} ms: game ${f1(own.game)}, drawing ${f1(own.draw)}, waiting ${f1(max(0.0, ms - own.game - own.draw))} | loaded ${own.loads()} | the frame before ${prev?.loads() ?: "nothing"}") } }
        earlier = if (f.any()) f.copy() else null
        if (second.time >= 1000) tell(log)
    }
    private var earlier: Tally? = null
    private fun Tally.any() = n.any { it > 0 }

    private fun tell(log: RunLog) {
        val s = second.copy(); second.clear(); val at = t; val screen = hz; val q = scale; val l = lite; val px = x; val pz = z; val pv = v; val a = takeAsides()
        later { log.line("  LOAD t=${f1(at)} fps=${f1(s.fps)} worst=${f1(s.worst)}ms late=${s.lates} game=${f1(s.game / s.count)} drawing=${f1(s.draw / s.count)} | loaded ${s.loads()} | every frame ${kb(s.steady / s.count)}" +
            (if (a.isEmpty()) "" else " | aside$a") + " | screen=${Math.round(screen)}Hz scale=${f2(q)} lite=$l ${phone()} at=(${f1(px)},${f1(pz)}) v=${f1(pv)}") }
    }

    private fun close(log: RunLog) {
        inRun = false; if (second.count > 0) tell(log); earlier = null; val r = run.copy(); val more = lines - LINES; if (r.count == 0) return
        later {
            log.line("  LOADS of the run: ${r.count} frames, ${f1(r.fps)} fps, ${r.lates} late (${pc(r.lates, r.count)}), worst ${f1(r.worst)} ms, most in one frame ${kb(r.mostFrame)}" + if (more > 0) "; $more late frames without a line" else "")
            log.line("    frames with nothing loaded: ${r.bare}, late ${r.bareLate} (${pc(r.bareLate, r.bare)})")
            for (k in 0 until KINDS) if (r.n[k] > 0) log.line("    ${Load.entries[k].label}: ${r.n[k]} pieces, ${kb(r.bytes[k])}, biggest ${kb(r.mostB[k])}, slowest ${f1(r.mostNs[k] / 1e6)} ms; frames ${r.frames[k]}, late ${r.late[k]} (${pc(r.late[k], r.frames[k])})")
            log.flush()
        }
    }

    /** Back to the beginning (the tests). */
    fun reset() { what = -1; now.clear(); before.clear(); second.clear(); run.clear(); menu.clear(); last = 0; inRun = false; t = 0.0; earlier = null; beat = 16.7; mean = 16.7; lines = 0; takeAsides() }

    private const val LINES = 150
    private fun kb(b: Long) = if (b >= 10_240_000) "${b / 1_048_576} MB" else "${(b + 512) / 1024} kB"
    private fun f1(v: Double) = tenths(v, 10); private fun f2(v: Double) = tenths(v, 100)
    /** (String.format is slow on a phone) */
    private fun tenths(v: Double, by: Int): String { val q = Math.round(v * by); val a = Math.abs(q); return (if (q < 0) "-" else "") + a / by + "." + (a % by).toString().padStart(if (by == 10) 1 else 2, '0') }
    private fun pc(a: Int, b: Int) = if (b == 0) "-" else f1(100.0 * a / b) + " %"
}
