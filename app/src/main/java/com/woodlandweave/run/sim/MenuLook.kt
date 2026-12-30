/*
 * Woodland Weave Run - sim/MenuLook.kt
 * How the game looks by the settings, for what was made beforehand: the menu's films and the pictures on the course cards are there in three looks (assets/film, assets/courses; 8.8.0), and the one is shown that the run will
 * begin in. So nothing leaps as a film goes over into the game, at Christmas neither.
 */
package com.woodlandweave.run.sim

import java.util.Calendar

/** Is it Christmas in the game? Switched on or off, or by the date: from 24 to 31 December. */
object Christmas {
    @Volatile private var seenAt = Long.MIN_VALUE; @Volatile private var there = false
    /** (The date is looked at once a minute, not every frame.) */
    fun on(mode: ChristmasMode, now: Long = System.currentTimeMillis()): Boolean = when (mode) {
        ChristmasMode.ON -> true; ChristmasMode.OFF -> false
        ChristmasMode.AUTO -> { if (seenAt == Long.MIN_VALUE || now - seenAt !in 0..60_000) { there = dated(now); seenAt = now }; there }
    }
    fun dated(now: Long): Boolean { val c = Calendar.getInstance(); c.timeInMillis = now; return c.get(Calendar.MONTH) == Calendar.DECEMBER && c.get(Calendar.DAY_OF_MONTH) >= 24 }
}

object MenuLook {
    const val PLAIN = "plain"; const val REAL = "real"; const val XMAS = "xmas"
    val ALL = listOf(PLAIN, REAL, XMAS)
    /** The folder its films and pictures are in. (There is one Christmas: under the snow the two looks are nearly the same, and it was filmed in the life-like one.) */
    fun of(lifeLike: Boolean, christmas: Boolean) = if (christmas) XMAS else if (lifeLike) REAL else PLAIN
}
