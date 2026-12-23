/*
 * Woodland Weave Run - ui/OrbChoice.kt
 * The colours a player's orb can have in the Racer (the Follow orb has its own red, always).
 */
package com.woodlandweave.run.ui

/**
 * The five colours a player's orb can have (Weave Racer 1.2.0). The choice is kept in the settings (an index), sent to the other players
 * in a race with friends, and used for the computer orbs too (they take the ones left). Pure Kotlin, tested on the JVM.
 */
object OrbChoice {
    /** 0xRRGGBB, sRGB: red (the Follow orb's own), blue, green, gold, violet. */
    val RGB = intArrayOf(0xff1a10, 0x2ea8ff, 0x3dff6a, 0xffc21a, 0xb04bff)
    val NAMES = listOf("Red", "Blue", "Green", "Gold", "Violet")
    const val COUNT = 5
    /** The launcher icon of each colour: the activity-alias names in the manifest (one is enabled at a time; MainActivity.syncLauncherIcon). */
    val ALIASES = listOf("IconRed", "IconBlue", "IconGreen", "IconGold", "IconViolet")
    fun clamp(i: Int) = i.coerceIn(0, COUNT - 1)
    fun rgb(i: Int) = RGB[clamp(i)]
}
