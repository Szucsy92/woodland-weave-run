/*
 * Woodland Weave Run - gl/Staged.kt
 * A data texture that is replaced while the game runs (the ground's heights and look, the hills' shade): the new one goes up a few rows a frame into a second texture, and takes the first one's
 * place when all of it is there. No frame has the whole of it to do (5.9.0).
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL
import java.nio.Buffer

/** [unit]: the texture unit it is bound to while it goes up: its own, so nothing else that is bound is lost (see [bind]). */
class Staged(private val unit: Int, private val internal: Int, private val format: Int, private val type: Int, private val smooth: Boolean = false) {
    private var a = 0; private var b = 0
    private var aw = 0; private var ah = 0; private var bw = 0; private var bh = 0
    /** The texture in use (0: none yet). */
    val tex: Int get() = a

    /** A new GL context: the textures of the old one are gone. */
    fun lost() { a = 0; b = 0; aw = 0; ah = 0; bw = 0; bh = 0 }

    /** A new content of [w] x [h] is about to come. */
    fun begin(w: Int, h: Int) {
        if (b != 0 && bw == w && bh == h) return
        if (b != 0) GL.glDeleteTextures(1, intArrayOf(b), 0)
        val id = IntArray(1); GL.glGenTextures(1, id, 0); b = id[0]; bw = w; bh = h
        bind(b)
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, null)
        val f = if (smooth) GL.GL_LINEAR else GL.GL_NEAREST
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, f); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, f)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    /** [n] rows of it, from the row [from] on. */
    fun rows(from: Int, n: Int, data: Buffer) {
        GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, 4); bind(b)
        GL.glTexSubImage2D(GL.GL_TEXTURE_2D, 0, 0, from, bw, n, format, type, data)
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    /** The new content is whole: it is the one in use from now on. The old one is kept for the next, unless it is of another size. */
    fun swap() {
        val t = a; val w = aw; val h = ah; a = b; aw = bw; ah = bh; b = t; bw = w; bh = h
        if (b != 0 && (bw != aw || bh != ah)) { GL.glDeleteTextures(1, intArrayOf(b), 0); b = 0; bw = 0; bh = 0 }
    }

    /**
     * On its own unit. (Until 5.8.0 the ground went up on whichever unit was the active one, in the middle of drawing: the forest floor's texture was thrown out of its place, and for one frame, at
     * every new piece of ground some 40 m apart, the whole ground flashed up red.)
     */
    private fun bind(id: Int) { GL.glActiveTexture(GL.GL_TEXTURE0 + unit); GL.glBindTexture(GL.GL_TEXTURE_2D, id) }
}
