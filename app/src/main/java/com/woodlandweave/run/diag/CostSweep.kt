/*
 * Woodland Weave Run - diag/CostSweep.kt
 * What each part of the picture costs on this phone: during a run one part at a time is switched off for a few seconds,
 * with the full picture before and after it, and the difference is that part's price. Pure Kotlin (CostSweepTest).
 */
package com.woodlandweave.run.diag

import java.util.Locale

class CostSweep {
    enum class Cut(val label: String) {
        NONE("teljes kép"), COLOURS("színhangulat + lombfény"), BLOOM("bloom"), SHAFTS("fénysugarak"), DOF("mélységélesség"), MOTION("mozgáselmosás"),
        SHADOWS("árnyékok"), SWAY("lombmozgás"), TREES("fák (teljes kirajzolás)"), GROUND("talaj"), SPRITES("részecskék, fények, pára"), MSAA("élsimítás (MSAA)"), SMALL("felbontás 70 %-ra"), GLASS("üvegpanelek árnyéka")
    }

    private class Sum { var n = 0; var gpu = 0.0; var scene = 0.0; var last = 0.0; var frames = 0; var gap = 0.0; var cpu = 0.0 }
    private val segments = HashMap<Int, Sum>()
    private var segment = 0; private var t = 0.0; private var run = 0

    var cycles = 0; private set
    private var clock = 0.0

    /** Part of the run log: a stretch of plain running (measured as it is), then a full round of switching off, and so on, over all runs. */
    fun due(dt: Double): Boolean { clock += dt.coerceIn(0.0, .25); return clock % (PLAIN + ROUND) >= PLAIN }
    val empty get() = segments.isEmpty()
    /** What is off right now (every other segment is the full picture). */
    val cut: Cut get() = cutOf(segment)
    /** What a frame drawn now is counted under; -1 while the change is still settling. */
    val tag get() = if (t < SETTLE) -1 else run * RUN + segment

    private fun cutOf(i: Int) = if (i % 2 == 0) Cut.NONE else Cut.values()[1 + (i / 2) % (Cut.values().size - 1)]

    /** [dt]: seconds of running. True when every part has just had its turn once more. */
    fun step(dt: Double): Boolean {
        t += dt.coerceIn(0.0, .25)
        if (t < LENGTH) return false
        t = 0.0; segment++
        val whole = segment % (2 * (Cut.values().size - 1)) == 0
        if (whole) cycles++
        return whole
    }

    /** A run has stopped: the next one starts with the full picture, so that no difference is taken across the gap. */
    fun pause() { if (t > 0 || segment % 2 != 0) { if (segment % 2 != 0) segment--; run++; t = 0.0 } }

    private fun at(i: Int) = segments.getOrPut(i) { Sum() }
    fun gpu(tag: Int, total: Double, scene: Double, last: Double) { if (tag < 0) return; val s = at(tag); s.n++; s.gpu += total; s.scene += scene; s.last += last }
    /** The frame as it was felt: [gapMs] since the one before, [cpuMs] of our own work. */
    fun frame(tag: Int, gapMs: Double, cpuMs: Double) { if (tag < 0) return; val s = at(tag); s.frames++; s.gap += gapMs; s.cpu += cpuMs }

    fun clear() { segments.clear(); segment = 0; t = 0.0; cycles = 0; run = 0 }

    /** What is saved with each part off, against the full picture on both sides of it; the dearest first. */
    fun lines(label: String): List<String> {
        class Saved(val cut: Cut) { var n = 0; var gpu = 0.0; var scene = 0.0; var last = 0.0; var nf = 0; var gap = 0.0; var cpu = 0.0 }
        val all = Cut.values().drop(1).map { Saved(it) }
        for ((i, s) in segments) {
            if (i % 2 == 0) continue
            val out = all[cutOf(i % RUN).ordinal - 1]
            val near = listOfNotNull(segments[i - 1], segments[i + 1])
            val g = near.filter { it.n >= MIN }
            if (s.n >= MIN && g.isNotEmpty()) {
                out.n++; out.gpu += g.sumOf { it.gpu / it.n } / g.size - s.gpu / s.n
                out.scene += g.sumOf { it.scene / it.n } / g.size - s.scene / s.n; out.last += g.sumOf { it.last / it.n } / g.size - s.last / s.n
            }
            val f = near.filter { it.frames >= MIN }
            if (s.frames >= MIN && f.isNotEmpty()) {
                out.nf++; out.gap += f.sumOf { it.gap / it.frames } / f.size - s.gap / s.frames; out.cpu += f.sumOf { it.cpu / it.frames } / f.size - s.cpu / s.frames
            }
        }
        val base = segments.filterKeys { it % 2 == 0 }.values
        val n = base.sumOf { it.n }; val frames = base.sumOf { it.frames }
        val out = ArrayList<String>()
        out += "  KÖLTSÉGMÉRÉS $label, $cycles teljes kör. Teljes kép: GPU ${f(if (n > 0) base.sumOf { it.gpu } / n else 0.0)} ms, képköz ${f(if (frames > 0) base.sumOf { it.gap } / frames else 0.0)} ms, CPU ${f(if (frames > 0) base.sumOf { it.cpu } / frames else 0.0)} ms"
        out += "    (megtakarítás az adott rész nélkül; + = ennyibe kerül. Egy-két minta még csak tájékoztató.)"
        for (s in all.sortedByDescending { if (it.n > 0) it.gpu / it.n else if (it.nf > 0) it.gap / it.nf else -1e9 }) {
            if (s.n == 0 && s.nf == 0) continue
            val g = if (s.n > 0) "GPU ${f(s.gpu / s.n)} ms (ebből fő kirajzolás ${f(s.scene / s.n)}, végső menet ${f(s.last / s.n)})" else "GPU nincs adat"
            val r = if (s.nf > 0) "képköz ${f(s.gap / s.nf)} ms, CPU ${f(s.cpu / s.nf)} ms" else "képköz nincs adat"
            out += "    ${s.cut.label}: $g, $r, ${maxOf(s.n, s.nf)} minta"
        }
        return out
    }

    private fun f(v: Double) = String.format(Locale.US, "%.2f", v)

    companion object { const val LENGTH = 3.0; const val SETTLE = 1.0; const val MIN = 10; const val RUN = 10000; const val PLAIN = 30.0; val ROUND = LENGTH * 2 * (Cut.values().size - 1) }
}
