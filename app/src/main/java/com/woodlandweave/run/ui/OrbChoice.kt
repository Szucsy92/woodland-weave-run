/*
 * Woodland Weave Run - ui/OrbChoice.kt
 * The colours a player's orb can have in the Racer (the Follow orb has its own red, always).
 */
package com.woodlandweave.run.ui

/**
 * The colours a player's orb can have (five in Weave Racer 1.2.0; the pale white of the runner's own orb came with 6.1.0). The choice is kept in the settings (an index), sent to the other players
 * in a race with friends, and used for the computer orbs too (they take the ones left). Pure Kotlin, tested on the JVM.
 */
object OrbChoice {
    /** The runner's own pale white. */
    const val PALE = 0xe8e2d2
    /** 0xRRGGBB, sRGB: red (the Follow orb's own), blue, green, gold, violet, and the pale white. (New ones go to the end: the settings and the other phones know them by their number.) */
    val RGB = intArrayOf(0xff1a10, 0x2ea8ff, 0x3dff6a, 0xffc21a, 0xb04bff, PALE)
    val NAMES = listOf("Red", "Blue", "Green", "Gold", "Violet", "Pale")
    const val COUNT = 6
    /** Until he picks one: his own pale white (8.0.2; red before). The manifest has the same one switched on. */
    const val DEFAULT = 5
    /** The launcher icon of each colour: the activity-alias names in the manifest (one is enabled at a time; MainActivity.syncLauncherIcon). */
    val ALIASES = listOf("IconRed", "IconBlue", "IconGreen", "IconGold", "IconViolet", "IconPale")
    /**
     * What is to be switched for the icon of colour [want], when the aliases stand as [states] says (the system's numbers: 0 as in the manifest, where only the [DEFAULT] one is on; 1 on; otherwise off): which one, and 1 on or 2 off.
     * The new one is switched on before the others go off: never without an icon. Empty: all is as it should be.
     */
    fun iconSteps(states: List<Int>, want: Int): List<Pair<Int, Int>> {
        val w = clamp(want); fun on(i: Int) = states[i] == 1 || states[i] == 0 && i == DEFAULT
        return (if (on(w)) emptyList() else listOf(w to 1)) + states.indices.filter { it != w && on(it) }.map { it to 2 }
    }
    fun clamp(i: Int) = i.coerceIn(0, COUNT - 1)
    fun rgb(i: Int) = RGB[clamp(i)]
}
