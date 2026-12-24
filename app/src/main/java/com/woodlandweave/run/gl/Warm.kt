/*
 * Woodland Weave Run - gl/Warm.kt
 * Every shader program is drawn with once in the menu, one a frame. A graphics driver leaves part of a program's compiling to its first draw: the lake's, the falls', the glass's, the lava's first
 * draw came in the middle of a run, and the frame it came in was late (6.0.0). What is drawn is one triangle, let through to a single pixel, before the picture is cleared: nothing of it is seen (some programs
 * make a triangle over the whole screen by themselves, so it must be held back).
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL

internal class Warm {
    private var next = 0; private var vao = 0; private var made: List<Int> = emptyList()
    private val n = IntArray(1); private val size = IntArray(1); private val type = IntArray(1); private val old = IntArray(1)

    /** A new surface: all programs are new. */
    fun reset() { next = 0; vao = 0; GlUtil.made.clear() }

    /** Is there anything left to draw with? */
    val done get() = next >= GlUtil.made.size

    /** One program, into the target that is bound (the scene's: a driver may make another variant for another kind of target). */
    fun step() {
        while (!done) { val p = GlUtil.made[next++]; if (GL.glIsProgram(p)) { draw(p); return } }
    }

    private fun draw(p: Int) {
        if (vao == 0) { GL.glGenVertexArrays(1, n, 0); vao = n[0] }
        GL.glUseProgram(p)
        // Samplers of different kinds must not share a unit, or the draw is refused; a program's own units are set only when it is really drawn. So each gets a unit for the moment, and its old one back.
        val loc = ArrayList<Int>(); val was = ArrayList<Int>()
        GL.glGetProgramiv(p, GL.GL_ACTIVE_UNIFORMS, n, 0)
        for (i in 0 until n[0]) {
            val name = GL.glGetActiveUniform(p, i, size, 0, type, 0) ?: continue
            if (type[0] !in SAMPLERS) continue
            for (k in 0 until size[0]) {
                val at = GL.glGetUniformLocation(p, if (size[0] > 1) name.substringBefore('[') + "[$k]" else name); if (at < 0) continue
                GL.glGetUniformiv(p, at, old, 0); loc += at; was += old[0]; GL.glUniform1i(at, FIRST_UNIT + SAMPLERS.indexOf(type[0]))
            }
        }
        GL.glEnable(GL.GL_SCISSOR_TEST); GL.glScissor(0, 0, 1, 1); GL.glBindVertexArray(vao)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE); GL.glDepthMask(false)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST); GL.glBindVertexArray(0)
        for (i in loc.indices) GL.glUniform1i(loc[i], was[i])
        for (i in 0 until 4) if (GL.glGetError() == GL.GL_NO_ERROR) break   // (a refused draw has done no harm)
    }

    private companion object {
        /** Units nothing is bound to, so a target that is being drawn to is not read. */
        const val FIRST_UNIT = 14
        val SAMPLERS = intArrayOf(GL.GL_SAMPLER_2D, GL.GL_SAMPLER_2D_SHADOW)
    }
}
