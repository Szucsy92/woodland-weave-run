/*
 * Woodland Weave Run - gl/ClipPlayer.kt
 * The menu's films (7.8.0): behind the menu runs a film that was made beforehand (assets/film, one for every land and every course; see docs/world.md), not the game itself. It is there
 * at once, and nothing of a world is worked out or drawn for it. The phone's own video decoder plays it into a texture; that is copied into an ordinary one ([tex], cut to the screen's shape, with its
 * smaller copies), and the last pass shows it as it shows the game (PostFx.film): with the glass panels, and going softly over from one to the next.
 * The player lives on a thread of its own; everything else here is the GL thread's. If a phone cannot play them ([failed]), the menu shows the game's own looks as before 7.8.0 (sim/Film.kt).
 */
package com.woodlandweave.run.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.opengl.GLES11Ext
import android.opengl.GLES30 as GL
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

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
    @Volatile private var held = false
    private var now: Slot? = null; private var next: Slot? = null
    /** The newest picture has not been copied yet. */
    private var fresh = false
    private var prog = 0; private val m = FloatArray(16)

    /** One film: its player, and the texture it plays into. */
    private inner class Slot(val name: String) {
        val id = IntArray(1); val came = AtomicBoolean(false); private var shut = false
        private val st: SurfaceTexture; private var player: MediaPlayer? = null; private val surface: Surface
        /** The player may be told to go (before that it answers with an error); it has been told to. */
        private var ready = false; private var goes = false; private var trouble = 0
        init {
            GL.glGenTextures(1, id, 0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, id[0])
            for ((k, v) in intArrayOf(GL.GL_TEXTURE_MIN_FILTER, GL.GL_TEXTURE_MAG_FILTER).map { it to GL.GL_LINEAR } + intArrayOf(GL.GL_TEXTURE_WRAP_S, GL.GL_TEXTURE_WRAP_T).map { it to GL.GL_CLAMP_TO_EDGE }) GL.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, v)
            st = SurfaceTexture(id[0]); st.setOnFrameAvailableListener({ came.set(true) }, on); surface = Surface(st)
            on.post { open() }
        }
        private fun open() {
            if (shut) return
            try {
                val p = MediaPlayer(); player = p
                context.assets.openFd("film/$name.mp4").use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                p.setSurface(surface); p.setVolume(0f, 0f); p.isLooping = true
                p.setOnErrorListener { _, _, _ -> again(); true }
                p.setOnPreparedListener { if (!shut && it === player) { ready = true; run(!held) } }
                p.prepareAsync()
            } catch (_: Exception) { again() }
        }
        /** Something was wrong (the phone's media service may have been started anew): once more, and after the third time not at all. */
        private fun again() {
            if (shut) return; try { player?.release() } catch (_: Exception) { }; player = null; ready = false; goes = false
            if (++trouble >= 3) failed = true else on.postDelayed({ open() }, 300)
        }
        /** (on the player's thread) */
        fun run(go: Boolean) { val p = player; if (p == null || !ready || go == goes) return; goes = go; if (go) p.start() else p.pause() }   // (not ready yet: it starts by itself when it is)
        /** The newest picture into the texture. True: there was one. */
        fun take(): Boolean { if (!came.getAndSet(false)) return false; GL.glActiveTexture(GL.GL_TEXTURE0); st.updateTexImage(); return true }
        fun matrix(out: FloatArray) = st.getTransformMatrix(out)
        /** [gl]: its texture still belongs to this context. */
        fun close(gl: Boolean) {
            if (gl) GL.glDeleteTextures(1, id, 0)
            on.post { quit() }
        }
        fun quit() { if (shut) return; shut = true; try { player?.release() } catch (_: Exception) { }; player = null; surface.release(); st.release() }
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

    /** The newest picture into [tex]. */
    fun draw() {
        val s = now ?: return; if (!s.take() && !fresh) return; fresh = false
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

    /** The app goes to the back ([away]) or comes again (any thread). */
    fun hold(away: Boolean) { held = away; val a = now; val b = next; on.post { a?.run(!away); b?.run(!away) } }

    /** The activity is gone (any thread): nothing of the GL is touched any more. */
    fun end() { val a = now; val b = next; on.post { a?.quit(); b?.quit(); thread.quitSafely() } }

    private companion object {
        /** How large the films are. */
        const val WIDE = 1280; const val HIGH = 576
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
