/*
 * Woodland Weave Run - gl/ClipPlayer.kt
 * The menu's films (7.8.0): behind the menu runs a film that was made beforehand (assets/film, one for every land and every course; see docs/world.md), not the game itself. It is there
 * at once, and nothing of a world is worked out or drawn for it. The phone's own video decoder plays it into a texture; that is copied into an ordinary one ([tex], cut to the screen's shape, with its
 * smaller copies), and the last pass shows it as it shows the game (PostFx.film): with the glass panels, and going softly over from one to the next.
 * It is decoded here, not by a MediaPlayer (since 8.0.1): that one kept its own time, thirty pictures a second beside a screen with a beat of its own, so again and again a picture stood twice or was left out; and at
 * the end of the film it stopped for a moment. Now every picture is let out by the clock of the pictures that are drawn ([draw]), and the film goes into its beginning without the decoder noticing: it is one long film to it.
 * The decoder lives on a thread of its own; everything else here is the GL thread's. If a phone cannot play them ([failed]), the menu shows the game's own looks as before 7.8.0 (sim/Film.kt).
 */
package com.woodlandweave.run.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.opengl.GLES11Ext
import android.opengl.GLES30 as GL
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ClipPlayer(private val context: Context) {
    /** This phone does not play them. */
    @Volatile var failed = false; private set
    /** The film's picture as an ordinary texture, and its size. */
    var tex = 0; private set
    var fbo = 0; private set
    var w = 0; private set
    var h = 0; private set

    private val thread = HandlerThread("films").also { it.start() }
    private val on = Handler(thread.looper)
    private var now: Slot? = null; private var next: Slot? = null
    /** The newest picture has not been copied yet. */
    private var fresh = false
    private var prog = 0; private val m = FloatArray(16)

    /** One film: its decoder, and the texture it goes into. */
    private inner class Slot(val name: String) {
        val id = IntArray(1); val came = AtomicBoolean(false); private var shut = false
        private val st: SurfaceTexture; private val surface: Surface
        /** How far it is to be (us); and how far it is by the clock of the drawn pictures (s, the GL thread's). */
        @Volatile private var want = 0L; private var time = 0.0
        private val pump = Runnable { show() }
        // (all of these are the decoder thread's)
        private var film: MediaExtractor? = null; private var codec: MediaCodec? = null; private var trouble = 0
        private var round = 0L; private var last = 0L
        private val done = IntArray(64); private val at = LongArray(64); private var n = 0
        init {
            GL.glGenTextures(1, id, 0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, id[0])
            for ((k, v) in intArrayOf(GL.GL_TEXTURE_MIN_FILTER, GL.GL_TEXTURE_MAG_FILTER).map { it to GL.GL_LINEAR } + intArrayOf(GL.GL_TEXTURE_WRAP_S, GL.GL_TEXTURE_WRAP_T).map { it to GL.GL_CLAMP_TO_EDGE }) GL.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, v)
            st = SurfaceTexture(id[0]); st.setOnFrameAvailableListener({ came.set(true) }, on); surface = Surface(st)
            on.post { open() }
        }
        private fun open() {
            if (shut) return
            try {
                val x = MediaExtractor(); film = x
                context.assets.openFd("film/$name.mp4").use { x.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                val k = (0 until x.trackCount).first { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }; x.selectTrack(k); val f = x.getTrackFormat(k)
                // (it begins where the clock is: after some trouble in the middle too)
                round = want; last = 0; n = 0
                val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!); codec = c
                c.setCallback(Ear(), on); c.configure(f, surface, null, 0); c.start()
            } catch (_: Exception) { again() }
        }
        private inner class Ear : MediaCodec.Callback() {
            override fun onInputBufferAvailable(c: MediaCodec, index: Int) {
                val x = film; if (shut || c !== codec || x == null) return
                try {
                    val b = c.getInputBuffer(index) ?: return; var size = x.readSampleData(b, 0)
                    if (size < 0) { round += last + PICTURE; last = 0; x.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); b.clear(); size = x.readSampleData(b, 0) }   // (its end: on with its beginning)
                    if (size < 0) { again(); return }
                    val t = x.sampleTime; last = max(last, t); c.queueInputBuffer(index, 0, size, round + t, 0); x.advance()
                } catch (_: Exception) { again() }
            }
            override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                if (shut || c !== codec) return
                try { if (n == done.size) { c.releaseOutputBuffer(index, false); return }; done[n] = index; at[n++] = info.presentationTimeUs; show() } catch (_: Exception) { again() }
            }
            override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { if (!shut && c === codec) again() }
            override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) {}
        }
        /** The picture whose time has come goes to the texture; those that are late are left out. */
        private fun show() {
            val c = codec ?: return; if (shut) return
            try {
                val now = want + EARLY; var k = -1; while (k + 1 < n && at[k + 1] <= now) k++
                if (k < 0) return; for (i in 0..k) c.releaseOutputBuffer(done[i], i == k)
                n -= k + 1; System.arraycopy(done, k + 1, done, 0, n); System.arraycopy(at, k + 1, at, 0, n)
            } catch (_: Exception) { again() }
        }
        private fun drop() { val c = codec; codec = null; try { c?.release() } catch (_: Exception) { }; try { film?.release() } catch (_: Exception) { }; film = null; n = 0 }
        /** Something was wrong (the phone may have wanted its decoder for something else): once more, and after the third time not at all. */
        private fun again() { if (shut) return; drop(); if (++trouble >= 3) failed = true else on.postDelayed({ open() }, 300) }

        /** [dt] s further. The screen's beat is even, what is measured of it nearly: a whole number of sixtieths is taken for one. */
        fun go(dt: Double) {
            val k = dt * 60; val r = k.roundToInt(); time += if (r in 1..3 && abs(k - r) < .22) r / 60.0 else min(dt, .05)
            want = (time * 1e6).toLong(); on.removeCallbacks(pump); on.post(pump)
        }
        /** The newest picture into the texture. True: there was one. */
        fun take(): Boolean { if (!came.getAndSet(false)) return false; GL.glActiveTexture(GL.GL_TEXTURE0); st.updateTexImage(); return true }
        fun matrix(out: FloatArray) = st.getTransformMatrix(out)
        /** [gl]: its texture still belongs to this context. */
        fun close(gl: Boolean) { if (gl) GL.glDeleteTextures(1, id, 0); on.post { quit() } }
        fun quit() { if (shut) return; shut = true; drop(); surface.release(); st.release() }
    }

    /** A new GL context: what was on the old one is gone. */
    fun lost() { now?.close(false); next?.close(false); now = null; next = null; tex = 0; fbo = 0; w = 0; h = 0; prog = 0 }

    /** The screen's size: the picture has its shape, and is no finer than the film. */
    fun size(sw: Int, sh: Int) {
        val k = min(1f, WIDE.toFloat() / maxOf(sw, sh)); val nw = maxOf(2, (sw * k).toInt()); val nh = maxOf(2, (sh * k).toInt()); if (nw == w && nh == h && tex != 0) return
        if (tex != 0) { GL.glDeleteFramebuffers(1, intArrayOf(fbo), 0); GL.glDeleteTextures(1, intArrayOf(tex), 0) }
        val f = IntArray(1); val t = IntArray(1); GL.glGenTextures(1, t, 0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, t[0])
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, nw, nh, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null); GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glGenFramebuffers(1, f, 0); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, f[0]); GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, t[0], 0)
        GL.glClearColor(0f, 0f, 0f, 1f); GL.glClear(GL.GL_COLOR_BUFFER_BIT); GL.glGenerateMipmap(GL.GL_TEXTURE_2D); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        tex = t[0]; fbo = f[0]; w = nw; h = nh; fresh = now != null
    }

    /** This film is to be on show (null: none; the players are let go). It takes a moment; the one before it runs on till then. */
    fun want(name: String?) {
        if (failed || name == null) { if (now != null || next != null) { now?.close(true); next?.close(true); now = null; next = null }; return }
        if (next?.name == name) return
        next?.close(true); next = null; if (now?.name != name) next = Slot(name)
    }

    /** True once, when the film that was wanted has its first picture: from now on it is the one that is drawn. */
    fun arrived(): Boolean { val n = next ?: return false; if (!n.take()) return false; now?.close(true); now = n; next = null; fresh = true; return true }
    val showing get() = now != null

    /** The newest picture into [tex]; and [dt] s on from there (0: it stands still). */
    fun draw(dt: Double) {
        val s = now ?: return; if (dt > 0) s.go(dt); if (!s.take() && !fresh) return; fresh = false
        if (prog == 0) { prog = GlUtil.programOrNull(Shaders.POST_VS, FILM_FS); if (prog == 0) { failed = true; return } }
        s.matrix(m); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo); GL.glViewport(0, 0, w, h)
        GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST); GL.glColorMask(true, true, true, true)
        GL.glUseProgram(prog); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, s.id[0]); GL.glUniform1i(GL.glGetUniformLocation(prog, "uFilm"), 0)
        GL.glUniformMatrix4fv(GL.glGetUniformLocation(prog, "uM"), 1, false, m, 0)
        // (the middle of it, on a screen of another shape)
        val mine = w / h.toFloat(); val film = WIDE / HIGH.toFloat(); val x = min(1f, mine / film); val y = min(1f, film / mine)
        GL.glUniform4f(GL.glGetUniformLocation(prog, "uCut"), (1 - x) / 2, (1 - y) / 2, x, y)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        GL.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0); GL.glBindTexture(GL.GL_TEXTURE_2D, tex); GL.glGenerateMipmap(GL.GL_TEXTURE_2D); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glEnable(GL.GL_DEPTH_TEST)
    }

    /** The activity is gone (any thread): nothing of the GL is touched any more. */
    fun end() { val a = now; val b = next; on.post { a?.quit(); b?.quit(); thread.quitSafely() } }

    private companion object {
        /** How large the films are. */
        const val WIDE = 1280; const val HIGH = 576
        /** A picture's time (us), and so much early it may be let out. */
        const val PICTURE = 33_333L; const val EARLY = 3_000L
        const val FILM_FS = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
in vec2 vUv;
uniform samplerExternalOES uFilm;
uniform mat4 uM;
uniform vec4 uCut;
out vec4 o;
void main() { o = vec4(texture(uFilm, (uM * vec4(uCut.xy + vUv * uCut.zw, 0.0, 1.0)).xy).rgb, 1.0); }
"""
    }
}
