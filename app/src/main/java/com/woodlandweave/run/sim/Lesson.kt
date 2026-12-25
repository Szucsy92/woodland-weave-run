/*
 * Woodland Weave Run - sim/Lesson.kt
 * What a new player is shown, each thing once and never again (6.6.0; ui/LessonUi.kt draws it), and since 6.8.0 one thing at a time, when he needs it: in a run how he steers, and at his first hit what the
 * red ring round the pause button says; in a race the double tap that shoots him off the grid, the gas when that boost has burnt out, how he steers if he has not seen it, and the brake before a bend.
 * The game goes on in slow motion meanwhile, until he has done it himself. Tilt and touch have lessons of their own: who changes over is shown the other way, once. Pure Kotlin: LessonTest.
 */
package com.woodlandweave.run.sim

/** What has been shown already, as bits ([com.woodlandweave.run.data.Settings.taught]). 8 is what the versions before 6.8.0 wrote when they had shown a race's things all at once. */
const val TAUGHT_TILT = 1; const val TAUGHT_TOUCH = 2; const val TAUGHT_HIT = 4; const val TAUGHT_RACE = 8; const val TAUGHT_BOOST = 16; const val TAUGHT_GAS = 32; const val TAUGHT_BRAKE = 64; const val TAUGHT_DRAG = 128

/** The one thing on the screen. [bit]: what he knows after it. DRAG: touch steering in a race, where the finger that holds the gas steers too. */
enum class Card(val bit: Int, val race: Boolean?, val steers: Boolean = false) {
    TILT(TAUGHT_TILT, null, true), TOUCH(TAUGHT_TOUCH, false, true), HIT(TAUGHT_HIT, false), BOOST(TAUGHT_BOOST, true), GAS(TAUGHT_GAS, true), DRAG(TAUGHT_DRAG, true, true), BRAKE(TAUGHT_BRAKE, true);

    fun known(taught: Int) = taught and bit != 0 || taught and TAUGHT_RACE != 0 && (this == BOOST || this == GAS || this == BRAKE || this == DRAG && taught and TAUGHT_TOUCH != 0)
}

/** [held]: the game goes slowly and waits for him (not in a race with friends); [start]: on the grid, the double tap is the start; [hits]: how many he has taken; [done]: he has just done it. */
data class Lesson(val card: Card, val held: Boolean, val start: Boolean = false, val hits: Int = 0, val done: Boolean = false) {
    /** It is about the pause button's ring: the overlay draws that button itself, in full light. */
    val ring get() = card == Card.HIT || card == Card.BOOST
}

/**
 * What is going on right now. [hit]: he has just been hurt; [grid]: the countdown runs; [driving]: it is over (or there is none); [boosted]: a boost pushes him; [ready]: the boost's ring is full;
 * [bend]: he goes too fast for the bend ahead; [calm]: (s) since the last thing he was shown, or since he set off.
 */
class Situation(val hit: Boolean = false, val hits: Int = 0, val grid: Boolean = false, val driving: Boolean = false, val boosted: Boolean = false, val ready: Boolean = false, val bend: Boolean = false, val calm: Double = 99.0)

/** The one thing somebody who has seen [taught] needs at this moment [m]; null: nothing. [held]: the game can wait. */
fun lessonFor(race: Boolean, touch: Boolean, taught: Int, m: Situation, held: Boolean = true): Lesson? {
    fun new(c: Card) = !c.known(taught)
    val card = if (!race) { val steer = if (touch) Card.TOUCH else Card.TILT; if (new(steer)) steer else if (m.hit && new(Card.HIT)) Card.HIT else null }
    else {
        val steer = if (touch) Card.DRAG else Card.TILT
        when {
            // (alone the ring is filled for him, and his double tap is the start; friends do not wait, there the gas comes first)
            m.grid -> if (held) (if (new(Card.BOOST)) Card.BOOST else null) else if (new(Card.GAS)) Card.GAS else null
            !m.driving || m.boosted || m.calm < LESSON_BETWEEN -> null
            new(Card.GAS) -> Card.GAS
            new(steer) -> steer
            m.ready && new(Card.BOOST) -> Card.BOOST
            new(Card.BRAKE) && (m.bend || m.calm > LESSON_BRAKE) -> Card.BRAKE
            else -> null
        }
    } ?: return null
    return Lesson(card, held, start = card == Card.BOOST && m.grid, hits = m.hits)
}

/** How slowly the game goes meanwhile; while a race is counted down; and once that is over, until the double tap. */
const val LESSON_SLOW = .08; const val LESSON_COUNT = .45; const val LESSON_WAIT = .15
/** He has to have the time to read (s): nothing he does before counts. Then he has done it when he has steered this hard, or held the gas or the brake, for this long (s). */
const val LESSON_LEAST = 1.0; const val LESSON_TURN = .3; const val LESSON_TURNED = .35
/** At least so long (s) between two of them; the brake comes at the first bend that asks for it, or after so long. */
const val LESSON_BETWEEN = 1.0; const val LESSON_BRAKE = 9.0
/** A bend asks for the brake from this push to the side on (m/s2). */
const val LESSON_BEND = 40.0
/** With friends nothing waits: so long (s) each is there if he does not do it. */
const val LESSON_LIVE = 5.0
/** A phone that cannot tell how it is held must not keep him in it for ever (s). */
const val LESSON_LONGEST = 30.0

// ---- the first hit: the ring is shown filling up, stays full, and goes back to what it really is ----
/** (s) he is hurt first, then it slows down; the ring's steps; how long it is full; how long it is seen as it is. */
const val LESSON_HURT = .45; private const val RING_FROM = .9; private const val RING_STEP = .55; private const val RING_FULL = 2.2; private const val RING_BACK = 1.5
private const val RING_ALL = MAX_IMPACTS - 1   // (four quarters: the next hit is the last)
/** How many hits the ring shows [t] s into it, of [hits] real ones. */
fun ringAt(t: Double, hits: Int): Int { val n = hits.coerceIn(1, RING_ALL); return if (t < RING_FROM) n else if (t < ringBack(n)) (n + 1 + ((t - RING_FROM) / RING_STEP).toInt()).coerceAtMost(RING_ALL) else n }
/** When it goes back, and when it is over (s). */
fun ringBack(hits: Int): Double = RING_FROM + RING_STEP * (RING_ALL - 1 - hits.coerceIn(1, RING_ALL)).coerceAtLeast(0) + RING_FULL
fun ringOver(hits: Int): Double = ringBack(hits) + RING_BACK
