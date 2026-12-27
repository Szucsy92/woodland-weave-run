/*
 * Woodland Weave Run - gl/Signs.kt
 * The signs in the standing stones and the pillars of the caves (8.0.0): cut deep into the rock, dark grooves until someone comes near; then they light up from the foot upwards, and go out again behind him.
 * Every land has the colour of the orb that belongs to it, and mostly the pattern that goes with it. The patterns are our own (tools/make_signs.py -> assets/signs.png); Shaders.LIT_FS (uMode 7) draws them.
 * Pure Kotlin (SignsTest).
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.world.Wilds
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object Signs {
    /** The patterns, as the texture's channels: ferns unrolling, hair and water, moons and eyes. */
    const val FERN = 0; const val WATER = 1; const val MOON = 2
    /** From so far off (m) they begin to wake, and nearer than this they are at their brightest. */
    const val WAKES = 15.0; const val FULL = 3.0

    private class Kind(val land: Int, val orb: FloatArray, val mark: Int)
    /** The red of the orb one follows by the volcano; the runner's own pale white where he wakes and in the highland; the relics' in the red gorge; else a power-up's. */
    private val kinds = listOf(Kind(Wilds.WOOD, Palette.runner, FERN), Kind(Wilds.DUNES, Palette.boost, MOON), Kind(Wilds.GORGE, Palette.secret, WATER), Kind(Wilds.CANYON, Palette.ghost, FERN),
        Kind(Wilds.MOUNTAIN, Palette.freezer, WATER), Kind(Wilds.HIGHLAND, Palette.runner, FERN), Kind(Wilds.DUSK, Palette.shock, MOON), Kind(Wilds.VOLCANIC, Palette.followOrb, MOON))

    /** By land, four numbers each: the colour of the glow (linear) and the pattern most of its stones have. As the shader takes them. */
    val table: FloatArray = FloatArray(Wilds.LANDS * 4).also { t ->
        for (k in kinds) { val c = k.orb.copyOf()
            // (deeper than the pale thing on the relic, warmer than the orb, or they are lost on the rock of their land)
            if (k.land == Wilds.GORGE) { c[0] *= .15f; c[2] *= 1.25f }; if (k.land == Wilds.DUNES) c[0] *= 1.4f
            // as bright to the eye as one another, and none so bright that its hue is gone
            val f = min(.42f / max(.02f, eye(c)), 1.55f / max(c[0], max(c[1], c[2]))); for (q in 0..2) t[k.land * 4 + q] = c[q] * f; t[k.land * 4 + 3] = k.mark.toFloat() }
    }
    fun eye(c: FloatArray) = c[0] * .30f + c[1] * .50f + c[2] * .20f

    /** How much light an awake stone throws before it (0..1), [d] m off. */
    fun light(d: Double): Double { val u = ((WAKES - d) / (WAKES - FULL)).coerceIn(0.0, 1.0); return u * u * (3 - 2 * u) }
    /** How much one of several stands for the one light they have together: the nearest by far the most, and it goes softly from one to the next. */
    fun weight(d: Double): Double { val u = max(0.0, WAKES - d) / WAKES; return u * u * u * u * u * u }
    fun far(x: Double, z: Double, px: Double, pz: Double) = hypot(x - px, z - pz)
}
