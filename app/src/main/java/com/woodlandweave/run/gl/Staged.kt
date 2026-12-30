/*
 * Woodland Weave Run - gl/Staged.kt
 * A data texture that is replaced while the game runs (the ground's heights and look, the hills' shade): the new one goes up a few rows a frame into a second texture, and takes the first one's
 * place when all of it is there. No frame has the whole of it to do (5.9.0).
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.diag.LoadLog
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
        LoadLog.up(data.remaining() * when (data) { is java.nio.ByteBuffer -> 1; is java.nio.ShortBuffer -> 2; else -> 4 })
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

/**
 * A picture of the assets as a texture, unpacked on [on] and sent up a strip at a time. [kind]: what it is; [half]: at half its size.
 */
class StagedPicture(on: java.util.concurrent.Executor, context: android.content.Context, name: String, private val kind: Int = PLAIN, half: Boolean = false) {
    private val job = java.util.concurrent.FutureTask { val t = System.nanoTime(); GlUtil.pixels(context, name, kind, half).also { LoadLog.aside("picture", System.nanoTime() - t) } }.also { on.execute(it) }
    private var row = 0; private var gone = false
    /** The texture; it is whole once [step] has said so. */
    var id = 0; private set
    /** So many bytes of it are up. */
    var sent = 0; private set
    val whole get() = made; private var made = false

    /** More of it, some [bytes]; the texture when it is whole, else 0. [wait]: also for the unpacking. */
    fun step(bytes: Int, wait: Boolean): Int {
        if (made) return id
        if (gone || !wait && !job.isDone) return 0
        val p = job.get(); GL.glActiveTexture(GL.GL_TEXTURE0 + UNIT); val first = id == 0; val each = if (kind == GRAY) 1 else 4; val format = if (kind == GRAY) GL.GL_LUMINANCE else GL.GL_RGBA
        if (first) { val t = IntArray(1); GL.glGenTextures(1, t, 0); id = t[0] }
        GL.glBindTexture(GL.GL_TEXTURE_2D, id); GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, each)
        // Colours are held as they are in the file and read in linear light: averaged as light is, not as numbers.
        if (first) GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, if (kind == GRAY) GL.GL_LUMINANCE else if (kind == PLAIN) GL.GL_RGBA8 else GL.GL_SRGB8_ALPHA8, p.w, p.h, 0, format, GL.GL_UNSIGNED_BYTE, null)
        val n = (bytes / (p.w * each)).coerceIn(1, p.h - row); p.b.position(row * p.w * each); GL.glTexSubImage2D(GL.GL_TEXTURE_2D, 0, 0, row, p.w, n, format, GL.GL_UNSIGNED_BYTE, p.b); LoadLog.up(n * p.w * each); sent += n * p.w * each; row += n
        GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, 4); if (row >= p.h) { GlUtil.finish(repeat = kind != CUT, mipmaps = true); made = true }
        GL.glBindTexture(GL.GL_TEXTURE_2D, 0); GL.glActiveTexture(GL.GL_TEXTURE0)
        return if (made) id else 0
    }
    /** It is not wanted any more, whole or not. */
    fun release() { gone = true; job.cancel(false); if (id != 0) GL.glDeleteTextures(1, intArrayOf(id), 0); id = 0; made = false }

    companion object {
        /** Numbers (the slopes of a surface, how light it is); a colour; one number a point; a colour picture with holes in it. */
        const val PLAIN = 0; const val COLOUR = 1; const val GRAY = 2; const val CUT = 3
        /** A unit nothing else is bound to. */
        private const val UNIT = 14
    }
}
