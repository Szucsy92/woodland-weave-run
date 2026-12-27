/*
 * Woodland Weave Run - world/HillShade.kt
 * The shadow a hill throws. Over every node of a course's ground, and since 6.7.0 of the piece of the wilds he is on: how high the shadow of the land towards the sun stands there. One walk over the grid, from the sun's side
 * away, each node taking over what the ones before it leave (a hundredth of a second), so it reaches as far as the course does and nothing is drawn for it. What stands
 * lower than that height is in the shade: the ground, a tree's foot, its crown when it does not look out over it. The trees' own shadows stay with the shadow map.
 */
package com.woodlandweave.run.world

import com.woodlandweave.run.diag.LoadLog
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

class HillShade {
    companion object {
        /** So deep under the ground the height is let go: between a node in the shade and one in the light the edge runs evenly. */
        const val UNDER = 6f
        /** The sun has to go this far (of the unit circle: a third of a degree) before the shade is made anew. */
        private const val MOVED = .006f
        /** On a course on which the day goes by while one rides (Regions.kt; and its ground is the biggest): a degree. */
        private const val MOVED_FAR = .018f

        /** The height (m) of the shadow at every node of [w]'s ground, the light coming from [sun] (a unit vector towards it). */
        fun bake(w: CourseWorld, sun: FloatArray): FloatArray = bake(w.terrain, w.ground.bare, sun)
        // (the land as it stands: over a cave its hill, not the cave's floor)
        fun bake(t: Terrain, bare: FloatArray?, sun: FloatArray): FloatArray = over(t, FloatArray(t.nx * t.nz) { val h = t.h[it]; if (bare != null && (t.look[it * 4 + 1].toInt() and 255) > 20) max(h, bare[it]) else h }, sun)
        /** The same for ground [t] over which the land stands as high as [land]. */
        fun over(t: Terrain, land: FloatArray, sun: FloatArray): FloatArray {
            val n = t.nx; val m = t.nz; val s = FloatArray(n * m)
            val along = max(abs(sun[0]), abs(sun[2])); if (sun[1] <= .01f || along < 1e-4f) { for (i in s.indices) s[i] = t.h[i] - UNDER; return s }
            val byX = abs(sun[0]) >= abs(sun[2]); val a1 = if (byX) n else m; val b1 = if (byX) m else n
            val dir = if ((if (byX) sun[0] else sun[2]) > 0) 1 else -1; val side = (if (byX) sun[2] else sun[0]) / along; val drop = (sun[1] / along * Terrain.STEP).toFloat()
            val f = floor(side).toInt(); val k = side - f
            // [s] holds the shadow alone, a node's own height comes in when the next one asks
            for (q in 0 until a1) {
                val a = if (dir > 0) a1 - 1 - q else q; val p = a + dir
                for (b in 0 until b1) {
                    val i = if (byX) b * n + a else a * n + b
                    if (p < 0 || p >= a1) { s[i] = land[i] - UNDER; continue }
                    val c = (b + f).coerceIn(0, b1 - 1); val d = (b + f + 1).coerceIn(0, b1 - 1); val u = if (byX) c * n + p else p * n + c; val v = if (byX) d * n + p else p * n + d
                    s[i] = max(s[u], land[u]) * (1 - k) + max(s[v], land[v]) * k - drop
                }
            }
            for (i in s.indices) s[i] = max(s[i], t.h[i] - UNDER)
            return s
        }
        private val maker by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "hillshade").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 2 } } }
    }

    /** What is shown: the heights, whose they are, and how much of the shade is there (0..1: it comes in softly after a start). */
    var heights: FloatArray? = null; private set
    var world: Any? = null; private set
    var strength = 0f; private set
    /** Counts up when [heights] has changed and has to go to the GPU again. */
    var version = 0; private set
    private val sun = FloatArray(3); private val going = FloatArray(3); private var coming: Future<FloatArray>? = null; private var goes: Any? = null

    /** Once a frame. */
    fun follow(w: CourseWorld, light: FloatArray, dt: Double) = follow(w, light, dt, false, if (w.regions != null) MOVED_FAR else MOVED) { bake(w, it) }
    /** [w]: whose shade it is; [on]: it goes on from the one before (the next piece of the wilds: where both lie they are the same, so nothing has to come in softly); [make] works it out, on a thread of its own. */
    fun follow(w: Any, light: FloatArray, dt: Double, on: Boolean, moved: Float = MOVED, make: (FloatArray) -> FloatArray) {
        coming?.let { c ->
            if (c.isDone) { coming = null; if (goes === w) { if (world !== w && !on) strength = 0f; heights = c.get(); world = w; System.arraycopy(going, 0, sun, 0, 3); version++ } }
        }
        val far = world !== w || max(abs(light[0] - sun[0]), max(abs(light[1] - sun[1]), abs(light[2] - sun[2]))) > moved
        if (far && coming == null) { System.arraycopy(light, 0, going, 0, 3); goes = w; val l = light.copyOf(); coming = maker.submit(Callable { val t = System.nanoTime(); make(l).also { LoadLog.aside("hill shade", System.nanoTime() - t) } }) }
        if (world === w || on) strength = minOf(1f, strength + (dt / .6).toFloat())
    }
}
