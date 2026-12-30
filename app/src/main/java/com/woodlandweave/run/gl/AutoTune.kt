/*
 * Woodland Weave Run - gl/AutoTune.kt
 * The game sets itself to the phone (6.2.0): how fine the picture is and how many pictures a second there are, with nothing to set by hand. It watches one thing only, whether the pictures come on time.
 *  - LATE pictures ease it, by as much as they are late: a phone at half the pace goes down several steps at once. Also a few late ones, if they keep coming: until 6.1.1 a phone at 45-53 pictures a second
 *    was "not slow enough", and stuttered on for good.
 *  - EASE is a ladder ([LADDER]): first pixels, then what is seen least. What cannot hold an even 60 at its foot is held at an even 30, and gets a better picture again for the time it has then.
 *  - It gives back only what it has reason to, and not in the middle of a run. It keeps in mind the best step that was seen not to hold ([Memory.no60], 8.8.1): the steps between that one and its own have nothing against them,
 *    and after a run that went well it tries the one in the middle of them; the one that failed is asked again after a good while, and each time it fails again that gets longer. (Until 8.8.0 every single step took 45 s of
 *    clean running: a phone that had been pushed to the foot of the ladder once stayed there. An A34 ran at an even 60, with a twenty-second part of its screen's points and stairs for edges.)
 *  - A try is made where nobody sees how the pictures come ([curious]): behind the result of a run or a pause, or behind the film of a start. One that fails there goes back at once; one that holds still has to hold in the run.
 *  - What is late because the thread itself was slow says nothing of the picture (8.8.1): so it is in the first minute after an update, before the phone has compiled the code. Nor does what is late while the world is loaded.
 *  - If easing does not help, it is not the picture that is late (something else is busy in the phone): the picture is given back.
 *  - What was found is kept ([Memory]): the next start begins there. The first start of all finds it behind the film, before the first run.
 * Pure Kotlin: AutoTuneTest runs it on made-up phones, from strong to very weak, hot, busy and uneven ones.
 */
package com.woodlandweave.run.gl

import kotlin.math.max
import kotlin.math.min

class AutoTune(private val top: Float, weak: Boolean = false, private val memory: Memory = Memory()) {
    /** What outlives the app: the steps found for 60 and for 30 pictures a second, whether it is at 30, and how long (s of clean running) a step (a pace) that has failed waits for the next try. */
    class Memory(var at60: Int = -1, var at30: Int = -1, var held30: Boolean = false, var wait: Double = WAIT, var waitRate: Double = WAIT_RATE,
        /** The best step that was seen not to hold at 60, and at 30, and the best that did out of sight (-1: none was); and how long (s) it has run cleanly at the step it is at. */
        var no60: Int = -1, var no30: Int = -1, var ok60: Int = -1, var ok30: Int = -1, var clean: Double = 0.0)
    class Step(val density: Float, val lite: Int)

    companion object {
        /** Density: pixels per dp of the scene's picture (1.5: the look); lite: see docs/performance.md. Every step costs less than the one before. */
        private val LADDER = listOf(Step(1.5f, 0), Step(1.375f, 0), Step(1.25f, 0), Step(1.125f, 1), Step(1.0f, 1), Step(1.0f, 2), Step(.9f, 2), Step(.9f, 3), Step(.8f, 3), Step(.7f, 3), Step(.7f, 4), Step(.6f, 4), Step(.5f, 4))   // (8.5.0: the smooth edges, lite 4, go last: the enlarging makes a fine line of a soft edge, but not of a stair)
        const val WAIT = 45.0; const val WAIT_RATE = 40.0; private const val WAIT_MOST = 1800.0
        /** So long (s) it runs cleanly before a step is tried that nothing is known against. */
        const val QUICK = 12.0
        /** A run this long (s) after a try decides it. */
        private const val TRIAL = 40.0
        /** And one that is regretted within this time (s of running) was one too many as well: the next waits longer. */
        private const val PROOF = 600.0
        /** So many steps below the best that held out of sight it goes on: the world stands still there, and a run asks for more in many a place. */
        const val SPARE = 2
        /** So long (s) a try is looked at while nobody sees how the pictures come. */
        private const val LOOK = .8
        /** The foot of the ladder has held for so many pictures, with no more than so large a part of them late: then it takes so much trouble (s, less what went well since) before 60 is given up (8.9.0). */
        private const val PROVEN = 3000.0; private const val FEW = .04; private const val HARD = 40.0
        /** So long (s) after the app has opened its code may still be slow: a picture its own thread was late with does not count. */
        private const val YOUNG = 75.0
        private val LITE_COST = doubleArrayOf(1.0, .95, .85, .80, .66)
        /** About what a step costs against the first (measured on the real renderer): a part that goes with the pixels, a part that does not. */
        fun cost(s: Step) = (.30 + .70 * (s.density / 1.5) * (s.density / 1.5)) * LITE_COST[s.lite]
    }
    val steps: List<Step> = LADDER.map { Step(min(it.density, top), it.lite) }.let { l -> l.filterIndexed { i, s -> i == 0 || s.density < l[i - 1].density || s.lite > l[i - 1].lite } }
    private val last = steps.size - 1
    /** Where a middling phone begins that nothing is known of yet: fine edges, a somewhat smaller picture, no blur. */
    private val modestStep get() = steps.indexOfFirst { it.lite >= 2 }.coerceAtLeast(0)
    /** What kind of GPU it is, as soon as that is known (gl/Quality.kt, Phone): only a first guess, for a phone nothing has been found out about. */
    fun expect(modest: Boolean) { if (modest && memory.at60 < 0 && memory.at30 < 0 && changes == 0) level = max(level, modestStep) }
    /** May it run at 120 (the player's switch)? If they are not kept up there it is 60, by itself. */
    var allow120 = false
    /** Pictures a second: 30, 60 or 120. */
    var rate = if (memory.held30) 30 else 60; private set
    private var level = (if (rate == 30) memory.at30 else memory.at60).let { if (it < 0) (if (weak) modestStep else 0) else it.coerceIn(0, last) }
    val step get() = steps[level]
    val eased get() = level > 0 || rate == 30
    /** Nothing was known of this phone as the app opened, and it has not held a step for a while yet: the film stays in front of the first run so long (a few seconds at most). */
    val learning get() = new && known < 1.5 && seen < 9.0
    private val new = memory.at60 < 0 && memory.at30 < 0
    /** A step is being tried where nobody sees how the pictures come; or one is due to be, as soon as nobody does. */
    val looking get() = trial > 0 && looked < LOOK
    val curious get() = looking || spend || rate == 30 && held >= memory.waitRate || next() >= 0
    /** It has changed since this was last set false: worth keeping. */
    var dirty = false
    /** Changes so far (for the tests and the diary). */
    var changes = 0; private set
    /** What the last [picture] eased for (for the diary); empty if it did not. */
    var why = ""; private set
    /** How every step has done at 60 since the app opened: pictures, late ones, seconds (for the diary: [told]). */
    private val tally = Array(steps.size) { DoubleArray(3) }

    private var settle = 2.5; private var known = 0.0; private var seen = 0.0
    private var clean by memory::clean                   // s of running without trouble at this step
    private var held = 0.0                               // and at an even 30, whatever the step
    /** The best step that is known not to hold, at the pace it is at; and the best that has held out of sight. */
    private var no: Int get() = if (rate == 30) memory.no30 else memory.no60; set(v) { if (rate == 30) memory.no30 = v else memory.no60 = v; if (ok <= v) ok = -1 }
    private var ok: Int get() = if (rate == 30) memory.ok30 else memory.ok60; set(v) { if (rate == 30) memory.ok30 = v else memory.ok60 = v }
    // A try: so long (s of running) till it is decided, so long it has been looked at out of sight. Where it was before it; what the last run held; did that step (that pace) fail before?
    private var trial = 0.0; private var looked = 0.0; private var was60 = -1; private var from = 0; private var fromRate = 60; private var good = 0; private var goodRate = 60; private var again = false
    private var spend = false; private var since = -1.0  // (what the last runs have earned is being spent; s of running since the last try, -1: none open)
    private var ran = false
    private var no120 = false; private var level120 = 0
    // the two looks back: a short one for plain trouble, a long one for the odd late picture that keeps coming
    private var n1 = 0; private var late1 = 0; private var sum1 = 0.0; private var n2 = 0; private var late2 = 0; private var sum2 = 0.0; private var long = 0
    private var strikes = 0; private var calm = 0; private var hard = 0.0; private var tough = false   // (tough: as the trouble began, the foot had held)
    // does easing help at all?
    private var fromLevel = -1; private var fromNo = -1; private var fromShare = 0.0; private var fromCost = 0.0; private var deaf = 0.0; private var deafFor = 180.0

    private fun fresh(wait: Double) { settle = max(settle, wait); n1 = 0; late1 = 0; sum1 = 0.0; n2 = 0; late2 = 0; sum2 = 0.0; long = 0 }
    /** All that is to be drawn is there now: the pictures count from here on. */
    fun ready() { settle = min(settle, .4) }
    /** The app comes back, the world is made anew: the next moments say nothing. */
    fun pardon(s: Double = 1.0) = fresh(s)

    private fun go(to: Int, atRate: Int = rate) {
        val was = level; val wasRate = rate; level = to.coerceIn(0, last); rate = atRate; clean = 0.0; known = 0.0; if (was != level || wasRate != rate) { changes++; dirty = true }
        if (rate == 60) memory.at60 = level else if (rate == 30) memory.at30 = level; memory.held30 = rate == 30
        fresh(if (wasRate != rate) 1.0 else .5)
    }

    /**
     * One picture: it stood [gap] s, and should have stood [due] s. [running]: a run is on. [judged]: false while the picture is held at 30 by a still menu, or the world is being loaded. [unseen]: something
     * stands before the world, the film of a start or the still picture of a pause: now steps are tried. [busy]: this thread's own work took nearly all of the time there was for it.
     * True when [step] or [rate] has changed.
     */
    fun picture(gap: Double, due: Double, running: Boolean, judged: Boolean = true, unseen: Boolean = false, busy: Boolean = false): Boolean {
        val before = changes; why = ""
        if (unseen) { if (judged && settle <= 0 && !looking) giveBack() }
        else if (looking || spend) rest() else if (running && !ran && judged) dare()
        ran = running && !unseen
        if (changes != before) return true
        if (!judged) { n1 = 0; late1 = 0; sum1 = 0.0; return false }
        if (allow120 && !no120 && rate == 60 && !memory.held30 && level <= 2 && trial <= 0 && !learning) { level120 = level; rate = 120; fresh(1.0); clean = 0.0; return true }
        if (!allow120 && rate == 120) { rate = 60; fresh(1.0); return true }
        val d = gap.coerceIn(.001, .5); seen += d
        if (settle > 0) { settle -= d; return false }
        if (deaf > 0) deaf -= d
        // one long gap is a hitch (something was loaded), and says nothing of the picture; one after the other they do
        if (gap > due * 4) { if (++long < 4) return false } else long = 0
        if (busy && seen < YOUNG) return false
        val late = gap > due * 1.45
        n1++; sum1 += d; n2++; sum2 += d; if (late) { late1++; late2++ }
        if (rate == 60) { val t = tally[level]; t[0]++; if (late) t[1]++; t[2] += d }
        if (sum1 >= .8 && n1 >= 6) {
            val share = late1 / n1.toDouble(); val load = sum1 / n1 / due
            // (a try out of sight is judged more strictly: the world stands still there, a run asks more of the phone)
            if (share >= .25 && load > 1.12 || (looking || learning && level > 0) && share > .05) { ease(load, share, sum1); return changes != before }
            n1 = 0; late1 = 0; sum1 = 0.0; known += .8; if (trial > 0) { looked += .8; if (unseen && looked >= LOOK && (ok < 0 || level < ok)) ok = level }
            if (running && since >= 0) { since += .8; if (since > PROOF) proven() }
            if (running && share < .05) { clean += .8; if (rate == 30) held += .8; if (trial > 0) { trial -= .8; if (trial <= 0) passed() } }
        }
        if (sum2 >= 5.0) {
            val share = late2 / n2.toDouble(); val load = sum2 / n2 / due; n2 = 0; late2 = 0; sum2 = 0.0
            // (one bad stretch is chance; two of them, with no good one between, are not, nor is one at a step that is only being tried)
            if (share > .06) { clean = 0.0; calm = 0; if (++strikes >= 2 || trial > 0) { strikes = 0; if (deaf <= 0) ease(load, share, 10.0) } }
            else { hard = max(0.0, hard - 5)
                if (share < .03) strikes = 0; if (share < .02 && ++calm >= 6) fromLevel = -1; if (memory.at60 < 0 && rate >= 60) { memory.at60 = level; dirty = true } }   // (120 has no slot: what holds there holds at 60)
        }
        return changes != before
    }

    /** The try has held through a run. If that step had failed before, what was known is out of date (the phone was hot then, or the game dearer): nothing is known against the better ones any more. */
    private fun passed() { if (no >= level) no = -1; dirty = true }
    /** And it has held for good: the next may come sooner again. */
    private fun proven() { since = -1.0; memory.wait = WAIT; if (goodRate == 30 && rate == 60) memory.waitRate = WAIT_RATE; dirty = true }
    /** It has not: what failed waits longer before it is asked again, much longer if he had to see it ([seen]). A step nobody had tried before costs nothing: now it is known. */
    private fun regret(seen: Boolean, pace: Boolean) {
        val k = if (seen) 4 else 2; since = -1.0
        if (pace) memory.waitRate = min(WAIT_MOST, memory.waitRate * k) else if (again) memory.wait = min(WAIT_MOST, memory.wait * k)
    }
    /** The step that costs as much less than this one as the pictures were late. */
    private fun fitting(load: Double): Int { val aim = cost(step) / load * .94; var to = level + 1; while (to < last && cost(steps[to]) > aim) to++; return min(to, last) }

    /** [span]: so long (s) it was late. */
    private fun ease(load: Double, share: Double, span: Double) {
        why = "load ${Math.round(load * 100)} %, késő ${Math.round(share * 100)} %"
        if (rate == 120) {   // (a little, and else an even 60 with the picture it has there)
            if (level < 2 && load < 1.35) { level++; changes++; fresh(.5) } else { no120 = true; rate = 60; level = level120; changes++; fresh(1.0) }
            return
        }
        // A try that fails: back to where it was, if it was out of sight; in a run by as much as it is late, at the most to what the last one held (and to its even 30 only from the foot).
        if (trial > 0) {
            val hidden = looking; val pace = if (hidden) fromRate != rate else goodRate != rate && level == last
            regret(!hidden, pace); if (!pace) no = max(no, level)
            if (hidden) undo() else if (pace) { trial = 0.0; go(good, goodRate) } else if (goodRate != rate) go(fitting(load)) else { trial = 0.0; go(min(fitting(load), good)) }
            return
        }
        if (since >= 0) regret(true, goodRate != rate && level == last)
        calm = 0; if (fromLevel < 0) { fromLevel = level; fromNo = no; fromShare = share; fromCost = cost(step) }
        else if (cost(step) < fromCost * .72 && share > fromShare * .75 && load < 1.6) {
            // a good quarter less work, and as late as before: it is not the picture
            val b = fromLevel; val s = share; no = fromNo; fromLevel = -1; deaf = deafFor; deafFor = min(3600.0, deafFor * 4)
            if (s > .12 && rate == 60) go(b, 30) else go(b); return
        }
        no = max(no, level); if (level < last) { go(fitting(load)); return }
        // (An A35 had held it for nine minutes with one picture in 170 late, came to a heavier place, and was at 30 for good after ten seconds of that: one heavy place is no reason to give up a pace that holds elsewhere.)
        if (hard <= 0) tough = tally[last].let { it[0] >= PROVEN && it[1] < it[0] * FEW }
        if (rate == 60 && tough && hard < HARD) { hard += span; fresh(.4); return }
        if (rate == 60 && share > .12) {   // the foot of the ladder, and still late: an even 30, and the best picture there is time for then
            val room = cost(step) / load * 2 * .80; var best = last; for (i in last downTo 0) if (cost(steps[i]) <= room) best = i
            fromLevel = -1; hard = 0.0; go(best, 30)
        } else deaf = 120.0
    }

    /** This one is in use from now on (the woods and the course each have their own): the first moments say nothing. */
    fun enter() = pardon(.6)

    /**
     * The step to be tried next, -1: none. Those that nothing is known against: the one in the middle of them, soon. The one right after the best that failed, and that one itself: after a good while (a run asks more of
     * the phone than the still world the tries are made with, so the last one that held there would not hold in every place of a run).
     */
    private fun next(): Int {
        if (rate == 120 || level == 0) return -1
        val low = min(no, level - 1); val high = if (ok in low + 1 until level) ok else level
        return if (high - low > 1 && (spend || level - low > SPARE + 1 && clean >= QUICK)) max(0, (low + high) / 2) else if (clean >= memory.wait) level - 1 else -1
    }

    /** Nobody sees now how the pictures come: a better one, if it has earned it. */
    private fun giveBack() {
        if (rate == 120) return
        // (at 30 the full pace comes before a finer picture, 8.5.0: until then it had to climb the whole ladder at 30 first. With two steps more than it had there: rather an even 30 than an uneven 60)
        if (rate == 30 && held >= memory.waitRate) { attempt(max(0, (if (memory.at60 >= 0) memory.at60 else last) - 2), 60, 0.0); spend = true; return }
        val to = next(); if (to < 0) { rest(); return }
        val bold = spend || clean < memory.wait || level - to > 1; attempt(to, rate, 0.0); again = !bold; spend = bold
    }
    /** The try starts out from here; [seen]: s it counts as looked at already ([LOOK]: it is made in the run, before his eyes). What comes after one that held out of sight goes back to that, but the run's own step stays what a run goes back to. */
    private fun attempt(to: Int, atRate: Int, seen: Double) {
        if (trial <= 0) { good = level; goodRate = rate }
        from = level; fromRate = rate; again = atRate != rate; if (again) { held = 0.0; was60 = memory.at60 }
        go(to, atRate); trial = TRIAL; looked = seen; since = 0.0
    }
    /** The tries out of sight are over, all is known or he goes on: with the last but one of those that held. */
    private fun rest() {
        if (looking) undo()
        if (spend && trial > 0) { if (goodRate != rate) { if (level < last) go(level + 1) } else if (level < good && no >= 0) { val to = (if (ok in 0 until level) ok else level) + SPARE; if (to < good) go(to) else { trial = 0.0; since = -1.0; go(good) } } }
        spend = false
    }
    /** He goes on before it was decided, or it was too much: as it was. */
    private fun undo() {
        val open = from != good || fromRate != goodRate; val pace = fromRate != rate; go(from, fromRate); if (pace) memory.at60 = was60; trial = if (open) TRIAL else 0.0; looked = LOOK; if (!open) since = -1.0
    }
    /** A run begins, and there was no time out of sight for what is long due: a single step, in the run itself. */
    private fun dare() {
        if (rate == 120 || trial > 0) return
        if (rate == 30 && held >= memory.waitRate * 1.5) attempt(if (memory.at60 >= 0) memory.at60 else last, 60, LOOK)
        else if (level > 0 && clean >= max(memory.wait, WAIT) * 1.5) { val known = level - 1 <= no; attempt(level - 1, rate, LOOK); again = known }
    }

    /** How the steps have done, for the diary (empty: there is nothing to tell). */
    fun told(): String = steps.indices.filter { tally[it][0] >= 20 }.joinToString("; ") { i -> val t = tally[i]
        String.format(java.util.Locale.US, "%.2f/%d: %d kép, %.1f %% késő, átlag %.1f ms", steps[i].density, steps[i].lite, t[0].toInt(), 100 * t[1] / t[0], 1000 * t[2] / t[0]) } +
        String.format(java.util.Locale.US, " | most %.2f/%d, a legjobb, amit nem bírt: %s, tiszta futás %.0f s", step.density, step.lite, if (no < 0) "nincs" else "%.2f/%d".format(java.util.Locale.US, steps[min(no, last)].density, steps[min(no, last)].lite), clean)
}
