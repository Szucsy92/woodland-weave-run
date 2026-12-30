/*
 * Woodland Weave Run - diag/FrameReport.kt
 * What each pass of a frame costs on the GPU, summed up, and what that says. Pure Kotlin (FrameReportTest).
 */
package com.woodlandweave.run.diag

import java.util.Locale

class FrameReport {
    enum class Pass(val label: String, val hint: String) {
        SHADOW("árnyéktérkép", "ritkább térképfrissítés, árnyék-LOD"),
        SCENE("fő kirajzolás", "olcsóbb távoli sziklák, kevesebb árnyékminta a térkép szélén (előtte: mennyit változik kisebb felbontáson)"),
        BLOOM("bloom", "kevesebb bloom-szint"),
        SHAFTS("fénysugarak és mélységélesség", "High szinten 20 helyett kb. 10 sugárlépés kipróbálása (erdőben a mélységélesség is itt mérődik)"),
        FINAL("összeállítás", "olcsóbb végső effektek vagy kisebb felbontás"),
        UP("felnagyítás a kijelzőre", "egyszerűbb élkeresés, vagy a rajzfelület kicsinyítése (a kijelző maga nagyít tovább)")
    }

    var frames = 0; private set
    private val sum = DoubleArray(Pass.values().size)
    private val worst = DoubleArray(Pass.values().size)
    private val drawn = IntArray(Pass.values().size)
    private var plains = 0
    private val whys = IntArray(WHY.size)
    private var over = 0; private var budgets = 0.0; private var scales = 0.0; private var lites = 0.0

    /** One measured frame: GPU milliseconds by [Pass] (0: the pass did not run). */
    fun add(ms: DoubleArray, budgetMs: Double, scale: Double, lite: Int, plain: Boolean = false, why: Int = 0) {
        for (i in whys.indices) if (why and (1 shl i) != 0) whys[i]++
        if (plain) plains++
        var total = 0.0
        for (i in sum.indices) { sum[i] += ms[i]; if (ms[i] > worst[i]) worst[i] = ms[i]; if (ms[i] > 0) drawn[i]++; total += ms[i] }
        frames++; if (total > budgetMs) over++; budgets += budgetMs; scales += scale; lites += lite
    }

    fun clear() { whys.fill(0); plains = 0; frames = 0; sum.fill(0.0); worst.fill(0.0); drawn.fill(0); over = 0; budgets = 0.0; scales = 0.0; lites = 0.0 }

    /** [onTime]: hardly any of these pictures came late. */
    fun lines(label: String, cpuDrawMs: Double, lightsMs: Double, onTime: Boolean = false): List<String> {
        if (frames < MIN_FRAMES) return listOf("  GPU $label: csak $frames mért képkocka, ebből nem érdemes következtetni")
        val total = sum.sum() / frames; val budget = budgets / frames
        val out = ArrayList<String>()
        out += "  GPU $label: $frames képkocka, átlag ${f(total)} ms a ${f(budget)} ms-os keretből, keret felett ${f(100.0 * over / frames)} %, felbontásszorzó ${f(scales / frames)}, lite ${f(lites / frames)}"
        for (p in Pass.values()) {
            val i = p.ordinal
            out += "    ${p.label}: ${f(sum[i] / frames)} ms/képkocka (${f(if (total > 0) 100.0 * sum[i] / frames / total else 0.0)} %), legrosszabb ${f(worst[i])} ms, futott ${drawn[i]} képkockában"
        }
        out += "    karcsú végső menet: a képkockák ${f(100.0 * plains / frames)} %-ában"
        val causes = WHY.indices.filter { whys[it] > 0 }.sortedByDescending { whys[it] }.joinToString { "${WHY[it]} ${f(100.0 * whys[it] / frames)} %" }
        if (causes.isNotEmpty()) out += "    teljes végső program oka (egy képkockán több is lehet): $causes"
        out += "    CPU: kirajzolás ${f(cpuDrawMs)} ms, ebből kristályfények ${f(lightsMs)} ms"
        // (a GPU that draws in tiles works on two passes at once, and each is timed from its first to its last: their sum is more than the frame took. An A34: 21 ms of 16.7, and every picture on time)
        out += "    ÉRTÉKELÉS: " + if (onTime && total > budget) "minden kép időben érkezik; a menetek egymásba nyúlnak, ezért több az összegük a keretnél. Hogy mennyi tartalék van, azt a fokok sora mutatja" else verdict(total, budget)
        if (lightsMs > LIGHTS_WORTH_MS) out += "    ÉRTÉKELÉS: a kristályfények keresése mérhető, érdemes térbeli rácsot kipróbálni"
        return out
    }

    private fun verdict(total: Double, budget: Double): String {
        val share = over.toDouble() / frames
        val eased = scales / frames < .99 || lites > 0 || budget > 20
        if (total < budget * ROOM && share < .05) return if (eased) "csak visszavett képpel (kisebb felbontás, kevesebb effekt vagy 30 fps) fér bele a keretbe: itt van mit optimalizálni"
            else "a GPU belefér a keretbe, grafikai átalakítás most nem indokolt"
        val p = Pass.values().maxByOrNull { sum[it.ordinal] }!!
        return "a legdrágább menet: ${p.label}. Következő próba: ${p.hint}"
    }

    private fun f(v: Double) = String.format(Locale.US, "%.2f", v)

    companion object {
        const val MIN_FRAMES = 300
        val WHY = arrayOf("üvegpanel árnyéka", "boost effekt", "menü-elmosás", "köd/pára", "villanás", "fagy", "lyuk/kapu", "torzítás", "élesítés", "sugár/mélység a végső menetben", "nincs karcsú program")
        const val ROOM = .75
        const val LIGHTS_WORTH_MS = .3
    }
}
