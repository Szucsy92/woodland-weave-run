/*
 * Woodland Weave Run - gl/LightSlots.kt
 * The shader has room for a few lights only, and a cave has many crystals. The nearest ones get the places, and a place changes hands softly: the light in it goes out, then the next one comes up
 * in it. (They used to change hands from one frame to the next: the walls of the caves flickered with every crystal that was passed.) 5.9.0
 */
package com.woodlandweave.run.gl

import kotlin.math.max
import kotlin.math.min

class LightSlots {
    /** How many places there are now; whose each one is (-1: nobody's), and how far (0..1) its light is up. */
    var n = 0; private set
    val id = IntArray(4) { -1 }; val k = DoubleArray(4)
    private val near = IntArray(4); private val far = DoubleArray(4); private var step = 0.0

    /** A new frame of [dt] s, with [places] places. */
    fun start(dt: Double, places: Int) { n = min(places, 4); step = dt; near.fill(-1); far.fill(1e18); for (i in n until 4) { id[i] = -1; k[i] = 0.0 } }

    /** One that would like a place, [d2] (m2) off. Whoever has one keeps it until another is clearly nearer. */
    fun offer(who: Int, d2: Double) {
        if (n == 0) return
        var d = d2; for (i in 0 until n) if (id[i] == who) d *= .8
        if (d >= far[n - 1]) return
        var j = n - 1; while (j > 0 && far[j - 1] > d) { far[j] = far[j - 1]; near[j] = near[j - 1]; j-- }
        far[j] = d; near[j] = who
    }

    fun choose() {
        for (i in 0 until n) {
            if (id[i] >= 0 && (0 until n).any { near[it] == id[i] }) { k[i] = min(1.0, k[i] + step * 3.5); continue }
            k[i] = max(0.0, k[i] - step * 4.5); if (k[i] > 0) continue
            id[i] = (0 until n).firstOrNull { q -> near[q] >= 0 && (0 until n).none { id[it] == near[q] } }?.let { near[it] } ?: -1
        }
    }
}
