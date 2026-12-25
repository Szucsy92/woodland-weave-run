/*
 * Woodland Weave Run - sim/Lesson.kt
 * What a new player is shown, once and never again (6.6.0; ui/LessonUi.kt draws it): in his first run how he steers and what the red ring round the pause button says; in his first race the gas, the
 * brake, the boost and its ring. The game goes on in slow motion meanwhile, until he has done it himself: steered, or, on the grid of a race, fired the boost with a double tap, which is his start. How to steer is in the race only if no run has shown it. Who goes over to touch later is shown that, once. Pure Kotlin: LessonTest.
 */
package com.woodlandweave.run.sim

/** What has been shown already, as bits ([com.woodlandweave.run.data.Settings.taught]). */
const val TAUGHT_TILT = 1; const val TAUGHT_TOUCH = 2; const val TAUGHT_RUN = 4; const val TAUGHT_RACE = 8

enum class Steer { NONE, TILT, TOUCH }

/** [ring]: the pause button and the ring round it; [race]: it is the Racer's (then [ring] brings the gas, the brake and the boost with it); [held]: the game goes slowly and waits for him; [bits]: what he knows after it; [done]: he has just done it. */
data class Lesson(val steer: Steer, val ring: Boolean, val race: Boolean, val held: Boolean, val bits: Int, val done: Boolean = false) {
    /** On the grid: the double tap is the start. */
    val start get() = race && ring && held
}

/** What there is to be shown now to somebody who has seen [taught]; null: nothing. [held]: the game can wait (not in a race with friends). */
fun lessonFor(race: Boolean, touch: Boolean, taught: Int, held: Boolean = true): Lesson? {
    val own = if (touch) TAUGHT_TOUCH else TAUGHT_TILT; val part = if (race) TAUGHT_RACE else TAUGHT_RUN
    val ring = taught and part == 0
    // (his first race: nothing of the steering if he has seen either way of it)
    val steer = if (race && ring) taught and (TAUGHT_TILT or TAUGHT_TOUCH) == 0 else taught and own == 0
    if (!ring && !steer) return null
    return Lesson(if (!steer) Steer.NONE else if (touch) Steer.TOUCH else Steer.TILT, ring, race, held, (if (steer) own else 0) or (if (ring) part else 0))
}

/** How slowly the game goes meanwhile: in a run; while a race is counted down; and once that is over, until the double tap. */
const val LESSON_SLOW = .08; const val LESSON_COUNT = .45; const val LESSON_WAIT = .15
/** He has to have the time to read (s): nothing he does before counts. Then he has done it when he has steered this hard for this long (s). */
const val LESSON_LEAST = 1.0; const val LESSON_TURN = .3; const val LESSON_TURNED = .35
/** The red ring alone, with nothing to be done, stays so long (s); over a race with friends all of it. */
const val LESSON_WORDS = 6.0; const val LESSON_LIVE = 7.0
/** A phone that cannot tell how it is held must not keep him in it for ever (s). */
const val LESSON_LONGEST = 30.0
