/*
 * Woodland Weave Run - gl/BulbLight.kt
 * The light of the Christmas bulbs on the ground (8.8.0): a little picture of it from above, which repeats itself every [SIDE] metres over the land. The ground and what grows on it ask it at their own
 * places and are lit by it as by any other light: the snow keeps its grain, the fern its fronds, a slope its slope. (Until then coloured patches lay over the ground.) It costs one look into a very small
 * picture, however many bulbs there are.
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

class BulbLight {
    companion object {
        /** So many points wide is the picture, and so many metres of the land; and so far (m) one bulb's light reaches on the ground. */
        const val N = 64; const val SIDE = 80.0; const val REACH = 3.7
        const val UNIT = 17   // (none that another pass uses: a colour picture left where one asks for a shadow would undo that pass)
        /** What the shaders ask it with: what a white thing sends back of it at [w] (it is kept as the root, so that the faint rim of a pool has steps enough). */
        const val GLSL = "uniform sampler2D uBulbT; uniform float uBulbs;\nvec3 bulbsAt(vec3 w) { vec3 b = textureLod(uBulbT, w.xz * ${1 / SIDE}, 0.0).rgb; return b * b * uBulbs; }\n"
    }

    /** The light, three numbers a point. */
    val sum = FloatArray(N * N * 3)
    private val bytes = ByteBuffer.allocateDirect(N * N * 4).order(ByteOrder.nativeOrder())
    var tex = 0; private set
    /** Is there any? */
    var any = false; private set

    fun begin() { sum.fill(0f); any = false }

    /** A bulb over the ground at ([x], [z]): its colour, and how bright the middle of its pool is. */
    fun add(x: Double, z: Double, colour: FloatArray, bright: Double) {
        if (bright < .004) return
        any = true; val cell = SIDE / N
        for (j in ceil((z - REACH) / cell - .5).toInt()..floor((z + REACH) / cell - .5).toInt()) { val dz = (j + .5) * cell - z
            for (i in ceil((x - REACH) / cell - .5).toInt()..floor((x + REACH) / cell - .5).toInt()) { val dx = (i + .5) * cell - x
                val q = 1 - (dx * dx + dz * dz) / (REACH * REACH); if (q <= 0) continue
                val w = (q * q * bright).toFloat(); val o = (Math.floorMod(j, N) * N + Math.floorMod(i, N)) * 3; for (k in 0..2) sum[o + k] += colour[k] * w } }
    }

    fun send() {
        bytes.clear(); for (o in 0 until N * N) { for (k in 0..2) bytes.put((sqrt(min(sum[o * 3 + k], 1f)) * 255f + .5f).toInt().toByte()); bytes.put(-1) }; bytes.position(0)
        GL.glActiveTexture(GL.GL_TEXTURE0 + UNIT)
        if (tex == 0) { val t = IntArray(1); GL.glGenTextures(1, t, 0); tex = t[0]; GL.glBindTexture(GL.GL_TEXTURE_2D, tex); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, N, N, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, bytes)
            for (p in intArrayOf(GL.GL_TEXTURE_MIN_FILTER, GL.GL_TEXTURE_MAG_FILTER)) GL.glTexParameteri(GL.GL_TEXTURE_2D, p, GL.GL_LINEAR); for (p in intArrayOf(GL.GL_TEXTURE_WRAP_S, GL.GL_TEXTURE_WRAP_T)) GL.glTexParameteri(GL.GL_TEXTURE_2D, p, GL.GL_REPEAT)
        } else { GL.glBindTexture(GL.GL_TEXTURE_2D, tex); GL.glTexSubImage2D(GL.GL_TEXTURE_2D, 0, 0, 0, N, N, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, bytes) }
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }
    /** For the pass that is drawn next. */
    fun bind() { GL.glActiveTexture(GL.GL_TEXTURE0 + UNIT); GL.glBindTexture(GL.GL_TEXTURE_2D, tex); GL.glActiveTexture(GL.GL_TEXTURE0) }
    /** A new surface: the picture is gone with the old one. */
    fun lost() { tex = 0; any = false }
}
