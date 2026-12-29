/*
 * Woodland Weave Run - gl/AutoTune.kt
 * The game sets itself to the phone (6.2.0): how fine the picture is and how many pictures a second there are, with nothing to set by hand. It watches one thing only, whether the pictures come on time.
 *  - LATE pictures ease it, by as much as they are late: a phone at half the pace goes down several steps at once. Also a few late ones, if they keep coming: until 6.1.1 a phone at 45-53 pictures a second
 *    was "not slow enough", and stuttered on for good.
 *  - EASE is a ladder ([LADDER]): first pixels, then what is seen least. What cannot hold an even 60 at its foot is held at an even 30, and gets a better picture again for the time it has then.
 *  - It gives back only what it has reason to: after some time without a late picture, only between two runs, one try at a time; a try that fails goes back at once to what was known to hold, and the next one
 *    waits four times as long. (Until 6.1.1 it gave an effect back every 8 s and took it away again, over and over.)
 *  - If easing does not help, it is not the picture that is late (something else is busy in the phone): the picture is given back.
 *  - What was found is kept ([Memory]): the next start begins there. The first start of all finds it in the menu, before the first run.
 * Pure Kotlin: AutoTuneTest runs it on made-up phones, from strong to very weak, hot, busy and uneven ones.
 */
package com.woodlandweave.run.gl

import kotlin.math.max
import kotlin.math.min

class AutoTune(private val top: Float, weak: Boolean = false, private val memory: Memory = Memory()) {
    /** What outlives the app: the steps found for 60 and for 30 pictures a second, whether it is at 30, and how long (s of clean running) the next tries wait. */
    class Memory(var at60: Int = -1, var at30: Int = -1, var held30: Boolean = false, var wait: Double = WAIT, var waitRate: Double = WAIT_RATE)
    class Step(val density: Float, val lite: Int)

    companion object {
        /** Density: pixels per dp of the scene's picture (1.5: the look); lite: see docs/performance.md. Every step costs less than the one before. */
        private val LADDER = listOf(Step(1.5f, 0), Step(1.375f, 0), Step(1.25f, 0), Step(1.125f, 1), Step(1.0f, 1), Step(1.0f, 2), Step(.9f, 2), Step(.9f, 3), Step(.8f, 3), Step(.7f, 3), Step(.7f, 4), Step(.6f, 4))   // (8.5.0: the smooth edges, lite 4, go last: the enlarging makes a fine line of a soft edge, but not of a stair)
        const val WAIT = 45.0; const val WAIT_RATE = 40.0; private const val WAIT_MOST = 3600.0
        /** A run this long (s) after a try decides it. */
        private const val TRIAL = 40.0
        /** And one that is regretted within this time (s of running) was one too many as well: the next waits longer. */
        private const val PROOF = 600.0
        /** From this far down (near the foot of the ladder) a clean phone is given back half of the way in one try. */
        private const val FAR = 6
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
    /** Nothing is known of this phone yet: the menu stays at the full rate till it is (a few seconds at most). */
    val learning get() = memory.at60 < 0 && known < 2.5 && seen < 15.0
    /** It has changed since this was last set false: worth keeping. */
    var dirty = false
    /** Changes so far (for the tests and the diary). */
    var changes = 0; private set
    /** What the last [picture] eased for (for the diary); empty if it did not. */
    var why = ""; private set
    private var leap = false; private var noLeap = false   // the open try is several steps at once; one such has failed

    private var settle = 2.5; private var known = 0.0; private var seen = 0.0
    private var clean = 0.0                              // s of running without trouble at this step
    private var held = 0.0                               // and at an even 30, whatever the step
    private var trial = 0.0; private var good = 0; private var goodRate = 60; private var stride = 1; private var since = -1.0   // (s of running since the last try; -1: none open)
    private var no120 = false; private var level120 = 0
    // the two looks back: a short one for plain trouble, a long one for the odd late picture that keeps coming
    private var n1 = 0; private var late1 = 0; private var sum1 = 0.0; private var n2 = 0; private var late2 = 0; private var sum2 = 0.0; private var long = 0
    private var strikes = 0; private var calm = 0
    // does easing help at all?
    private var fromLevel = -1; private var fromShare = 0.0; private var fromCost = 0.0; private var deaf = 0.0; private var deafFor = 180.0

    private fun fresh(wait: Double) { settle = max(settle, wait); n1 = 0; late1 = 0; sum1 = 0.0; n2 = 0; late2 = 0; sum2 = 0.0; long = 0 }
    /** The app comes back, the world is made anew: the next moments say nothing. */
    fun pardon(s: Double = 1.0) = fresh(s)

    private fun go(to: Int, atRate: Int = rate) {
        val was = level; val wasRate = rate; level = to.coerceIn(0, last); rate = atRate; clean = 0.0; if (was != level || wasRate != rate) { changes++; dirty = true }
        if (rate == 60) memory.at60 = level else if (rate == 30) memory.at30 = level; memory.held30 = rate == 30
        fresh(if (wasRate != rate) 1.0 else .5)
    }

    /**
     * One picture: it stood [gap] s, and should have stood [due] s. [running]: a run is on (nothing is given back then). [judged]: false while the picture is held at 30 by a still menu, or the world is
     * being loaded. True when [step] or [rate] has changed.
     */
    fun picture(gap: Double, due: Double, running: Boolean, judged: Boolean = true): Boolean {
        val before = changes; why = ""
        if (!running && settle <= 0) giveBack()
        if (changes != before) return true
        if (!judged) { n1 = 0; late1 = 0; sum1 = 0.0; return false }
        if (allow120 && !no120 && rate == 60 && !memory.held30 && level <= 2) { level120 = level; rate = 120; fresh(1.0); clean = 0.0; return true }
        if (!allow120 && rate == 120) { rate = 60; fresh(1.0); return true }
        val d = gap.coerceIn(.001, .5); seen += d
        if (settle > 0) { settle -= d; return false }
        if (deaf > 0) deaf -= d
        // one long gap is a hitch (something was loaded), and says nothing of the picture; one after the other they do
        if (gap > due * 4) { if (++long < 4) return false } else long = 0
        val late = gap > due * 1.45
        n1++; sum1 += d; n2++; sum2 += d; if (late) { late1++; late2++ }
        if (sum1 >= .8 && n1 >= 6) {
            val share = late1 / n1.toDouble(); val load = sum1 / n1 / due
            if (share >= .25 && load > 1.12) { ease(load, share); return changes != before }
            n1 = 0; late1 = 0; sum1 = 0.0; known += .8
            if (running && since >= 0) { since += .8; if (since > PROOF) proven() }
            if (running && share < .05) { clean += .8; if (rate == 30) held += .8; if (trial > 0) { trial -= .8; if (trial <= 0) passed() } }
        }
        if (sum2 >= 5.0) {
            val share = late2 / n2.toDouble(); val load = sum2 / n2 / due; n2 = 0; late2 = 0; sum2 = 0.0
            // (one bad stretch is chance; two of them, with no good one between, are not)
            if (share > .06) { clean = 0.0; calm = 0; if (++strikes >= 2) { strikes = 0; if (deaf <= 0) ease(load, share) } }
            else { if (share < .03) strikes = 0; if (share < .02 && ++calm >= 6) fromLevel = -1; if (memory.at60 < 0 && rate >= 60) { memory.at60 = level; dirty = true } }   // (120 has no slot: what holds there holds at 60)
        }
        return changes != before
    }

    /** The try has held for now; and it has held for good: the next may come sooner again. */
    private fun passed() { stride = min(3, stride + 1); leap = false; dirty = true }
    private fun proven() { since = -1.0; noLeap = false; memory.wait = WAIT; if (goodRate == 30 && rate == 60) memory.waitRate = WAIT_RATE; dirty = true }
    private fun regret() { stride = 1; since = -1.0; if (goodRate != rate) memory.waitRate = min(WAIT_MOST, memory.waitRate * 4) else memory.wait = min(WAIT_MOST, memory.wait * 4) }

    private fun ease(load: Double, share: Double) {
        why = "load ${Math.round(load * 100)} %, késő ${Math.round(share * 100)} %"
        if (rate == 120) {   // (a little, and else an even 60 with the picture it has there)
            if (level < 2 && load < 1.35) { level++; changes++; fresh(.5) } else { no120 = true; rate = 60; level = level120; changes++; fresh(1.0) }
            return
        }
        // a try that fails: back to what held, and longer till the next
        if (trial > 0) {   // (a leap that fails costs no longer wait: the next try is a single step)
            trial = 0.0; if (leap) { leap = false; noLeap = true; stride = 1; since = -1.0 } else regret(); go(good, goodRate); return
        }
        if (since >= 0) regret()
        calm = 0; if (fromLevel < 0) { fromLevel = level; fromShare = share; fromCost = cost(step) }
        else if (cost(step) < fromCost * .72 && share > fromShare * .75 && load < 1.6) {
            // a good quarter less work, and as late as before: it is not the picture
            val b = fromLevel; val s = share; fromLevel = -1; deaf = deafFor; deafFor = min(WAIT_MOST, deafFor * 4)
            if (s > .12 && rate == 60) go(b, 30) else go(b); return
        }
        val aim = cost(step) / load * .94
        var to = level + 1; while (to < last && cost(steps[to]) > aim) to++
        if (level < last) { go(min(to, last)); return }
        if (rate == 60 && share > .12) {   // the foot of the ladder, and still late: an even 30, and the best picture there is time for then
            val room = cost(step) / load * 2 * .80; var best = last; for (i in last downTo 0) if (cost(steps[i]) <= room) best = i
            fromLevel = -1; go(best, 30)
        } else deaf = 120.0
    }

    /** This one is in use from now on (the woods and the course each have their own): it takes what it has earned, and the first moments say nothing. */
    fun enter() { giveBack(); pardon(.6) }

    /** Between two runs: a step back towards the full picture, if it has earned it. */
    private fun giveBack() {
        if (trial > 0 || rate == 120) return
        // (at 30 the full pace comes before a finer picture, 8.5.0: until then it had to climb the whole ladder at 30 first)
        if (rate == 30 && held >= memory.waitRate) { good = level; goodRate = 30; leap = false; held = 0.0; go(if (memory.at60 >= 0) memory.at60 else last, 60); trial = TRIAL; since = 0.0 }
        else if (level > 0 && clean >= memory.wait) { good = level; goodRate = rate; val n = if (!noLeap && level >= FAR) max(stride, level / 2) else stride; leap = n > stride; go(level - n); trial = TRIAL; since = 0.0 }
    }
}
