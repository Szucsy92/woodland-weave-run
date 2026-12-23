/*
 * Woodland Weave Run - gl/Mat.kt
 * Column-major 4x4 matrix helpers that mirror three.js Euler composition (XYZ and YXZ orders).
 */
package com.woodlandweave.run.gl

import kotlin.math.cos
import kotlin.math.sin

/** Column-major 4x4 helpers that mirror three.js Euler composition (orders XYZ and YXZ). */
object Mat {
    const val XYZ = 0
    const val YXZ = 1

    /** M = T * R(euler, order) * S, written at out[offset .. offset+15]. */
    fun compose(
        out: FloatArray, offset: Int,
        px: Double, py: Double, pz: Double,
        ex: Double, ey: Double, ez: Double, order: Int,
        sx: Double, sy: Double, sz: Double,
    ) {
        val a = cos(ex); val b = sin(ex); val c = cos(ey); val d = sin(ey); val e = cos(ez); val f = sin(ez)
        // the rotation, row by row, written out (no arrays: this runs for every piece drawn)
        val r0: Double; val r1: Double; val r2: Double; val r3: Double; val r4: Double; val r5: Double; val r6: Double; val r7: Double; val r8: Double
        if (order == YXZ) {
            r0 = c * e + d * b * f; r1 = -c * f + d * b * e; r2 = d * a
            r3 = a * f; r4 = a * e; r5 = -b
            r6 = -d * e + c * b * f; r7 = d * f + c * b * e; r8 = c * a
        } else {
            r0 = c * e; r1 = -c * f; r2 = d
            r3 = b * d * e + a * f; r4 = -b * d * f + a * e; r5 = -b * c
            r6 = -a * d * e + b * f; r7 = a * d * f + b * e; r8 = a * c
        }
        val o = offset
        out[o] = (r0 * sx).toFloat(); out[o + 1] = (r3 * sx).toFloat(); out[o + 2] = (r6 * sx).toFloat(); out[o + 3] = 0f
        out[o + 4] = (r1 * sy).toFloat(); out[o + 5] = (r4 * sy).toFloat(); out[o + 6] = (r7 * sy).toFloat(); out[o + 7] = 0f
        out[o + 8] = (r2 * sz).toFloat(); out[o + 9] = (r5 * sz).toFloat(); out[o + 10] = (r8 * sz).toFloat(); out[o + 11] = 0f
        out[o + 12] = px.toFloat(); out[o + 13] = py.toFloat(); out[o + 14] = pz.toFloat(); out[o + 15] = 1f
    }

}
