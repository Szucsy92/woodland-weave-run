/*
 * Woodland Weave Run - world/Horizon.kt
 * The panorama: how high the land stands against the sky all round a place, in three distances. Nothing of it is ever drawn as land; the air's shader (gl/Light.kt) paints the
 * silhouettes where nothing nearer stands, and lets everything far off fade into them. 384 looks round the compass take a millisecond or two, on a thread of their own.
 */
package com.woodlandweave.run.world

import com.woodlandweave.run.diag.LoadLog
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class Horizon {
    companion object {
        const val N = 384
        /** Where the three bands begin and end (m). */
        val BANDS = doubleArrayOf(46.0, 130.0, 420.0, 1600.0)
        private val STEPS = intArrayOf(14, 16, 20)
        /** The next one is made when the eye has gone this far (m), and it goes over in this time (s). */
        private const val EVERY = 12.0; private const val EASE = 0.9

        /** The sine of the height of the land's crest round (x, y, z), three bands for each of [N] directions; [out] four floats each (the last unused). [first]: where the nearest band begins. */
        fun bake(x: Double, y: Double, z: Double, first: Double, trees: Double, height: (Double, Double) -> Double, out: FloatArray = FloatArray(N * 4)): FloatArray {
            for (i in 0 until N) {
                val a = (i + .5) / N * 2 * PI; val dx = sin(a); val dz = cos(a)     // (as the shader reads it: atan(d.x, d.z))
                for (b in 0..2) {
                    val from = maxOf(first, BANDS[b]); val to = maxOf(from + 1, BANDS[b + 1]); var top = -9.0; val n = STEPS[b]; val g = to / from
                    for (k in 0 until n) {
                        val r = from * Math.pow(g, (k + .5) / n); val px = x + dx * r; val pz = z + dz * r
                        var h = height(px, pz) - y
                        // a wood stands on it: its tops are ragged
                        if (trees > 0 && b < 2) h += trees * (5 + 6 * Noise.value(px / 11, pz / 11, 91))
                        val e = h / r; if (e > top) top = e
                    }
                    out[i * 4 + b] = (top / sqrt(1 + top * top)).toFloat()
                }
                out[i * 4 + 3] = 0f
            }
            return out
        }
        private val maker by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "horizon").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 2 } } }
    }

    /** What is shown: the row it goes over from and the one it goes over to, [mix] between them. */
    val rows = FloatArray(2 * N * 4); var mix = 1f; private set
    /** Counts up when [rows] has changed and has to go to the GPU again. */
    var version = 0; private set
    private var atX = 1e18; private var atZ = 0.0; private var key: Any? = null
    private var cut = false; private var coming: Future<FloatArray>? = null; private var goX = 0.0; private var goZ = 0.0

    /** Once a frame. [land]: whose heights they are (a cut to another land, or a jump, shows the new panorama at once). [wait]: at a cut the new one is
     *  waited for, else it is there some frames later (in a run, where a cut is a throw under a flash, a late frame would be worse than old hills for a moment). */
    fun follow(land: Any, x: Double, y: Double, z: Double, dt: Double, first: Double, trees: Double, height: (Double, Double) -> Double, wait: Boolean = true) {
        if (land !== key || hypot(x - atX, z - atZ) > 160) { key = land; atX = x; atZ = z; goX = x; goZ = z; coming = maker.submit(Callable { val t = System.nanoTime(); bake(x, y, z, first, trees, height).also { LoadLog.aside("far hills", System.nanoTime() - t) } }); cut = true; mix = 1f }
        if (cut) { val c = coming ?: return; if (!wait && !c.isDone && version > 0) return; val r = c.get(); System.arraycopy(r, 0, rows, 0, r.size); System.arraycopy(r, 0, rows, r.size, r.size); mix = 1f; version++; coming = null; cut = false; return }
        mix = (mix + dt / EASE).coerceAtMost(1.0).toFloat()
        val c = coming
        if (c != null) { if (mix >= 1f && c.isDone) {
            val r = c.get(); System.arraycopy(rows, N * 4, rows, 0, N * 4); System.arraycopy(r, 0, rows, N * 4, N * 4)
            mix = 0f; version++; coming = null; atX = goX; atZ = goZ } }
        else if (hypot(x - atX, z - atZ) > EVERY) { goX = x; goZ = z; coming = maker.submit(Callable { val t = System.nanoTime(); bake(x, y, z, first, trees, height).also { LoadLog.aside("far hills", System.nanoTime() - t) } }) }
    }
}
