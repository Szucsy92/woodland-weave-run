/*
 * Woodland Weave Run - gl/GameView.kt
 * The 3D surface (GLSurfaceView): buffer density, the even rate of the pictures on screens of any rate (6.0.2: at the screen's beats, gl/Beat.kt), input forwarding.
 */
package com.woodlandweave.run.gl

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import com.woodlandweave.run.GameEngine
import kotlin.math.min

/**
 * The 3D surface. Its buffer is at most [MAX_DENSITY]x density ([Phone.MODEST_DENSITY] on a middling GPU); the renderer's effect pass adapts the actual draw
 * resolution (starting at 1.5x) to what the device can hold at 60 fps.
 */
class GameView(context: Context, engine: GameEngine) : GLSurfaceView(context) {
    companion object { const val MAX_DENSITY = 3.0f }

    // True while the renderer holds a still menu / pause screen at 30 fps: the display is asked for the same rate (see applyFrameRate).
    private var idleRate = false
    private val renderer: GameRenderer

    /** How fine the surface is at most: less on a middling GPU (gl/Quality.kt, Phone), as soon as that is known; from the second start on it is known beforehand. */
    private var most = MAX_DENSITY

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)  // the scene is drawn into the effect pass's own target; the window needs no depth
        preserveEGLContextOnPause = true
        renderer = GameRenderer(context.applicationContext, engine)
        renderer.onIdleChanged = { idle -> post { idleRate = idle; applyFrameRate() } }
        renderer.onRateChanged = { post { applyFrameRate() } }
        most = min(MAX_DENSITY, renderer.finest)
        renderer.onFinest = { d -> post { if (d < most) { most = d; fit(width, height) } } }
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    // ---- the screen's beats ----
    // They are heard on a thread of their own, so a busy interface holds up no picture. Should they stay away (a phone that does not send them), the surface goes on by itself, as it did before 6.0.2.
    private var ear: HandlerThread? = null
    private inner class Ear(private val on: Handler) : Choreographer.FrameCallback {
        @Volatile var open = true; private var heard = 0L; private var free = false
        private val watch = object : Runnable { override fun run() {
            if (!open) return
            if (System.nanoTime() - heard > 700_000_000L && !free) { free = true; renderer.tick = 0L; renderMode = RENDERMODE_CONTINUOUSLY }
            on.postDelayed(this, 700)
        } }
        fun start() { on.post { heard = System.nanoTime(); Choreographer.getInstance().postFrameCallback(this); on.postDelayed(watch, 700) } }
        override fun doFrame(t: Long) {
            if (!open) return
            Choreographer.getInstance().postFrameCallback(this); heard = System.nanoTime()
            if (free) { free = false; renderMode = RENDERMODE_WHEN_DIRTY }
            if (renderer.beat.tick(t)) { renderer.tick = t; requestRender() }
        }
    }
    private var ears: Ear? = null
    override fun onResume() {
        super.onResume(); if (ear != null) return
        val h = HandlerThread("beat", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }; ear = h
        renderMode = RENDERMODE_WHEN_DIRTY; ears = Ear(Handler(h.looper)).also { it.start() }
    }
    /** The activity is gone. */
    fun end() = renderer.clips.end()
    override fun onPause() { ears?.open = false; ears = null; ear?.quitSafely(); ear = null; super.onPause() }

    override fun surfaceCreated(h: SurfaceHolder) {
        super.surfaceCreated(h)
        applyFrameRate()
    }

    /**
     * A 90 or 120 Hz screen would otherwise ask for 90-120 renders a second of this scene (more heat, more load, a less
     * steady frame time); 60 is what it is tuned for (120 if he has set it so), and 30 on a still menu / pause screen. It is only a wish: whatever the screen does, gl/Beat.kt keeps the pictures even.
     */
    private fun applyFrameRate() {
        askFor60()
        if (Build.VERSION.SDK_INT >= 30 && holder.surface.isValid) {
            holder.surface.setFrameRate(if (idleRate) 30f else if (renderer.fast) 120f else 60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        }
    }

    /** A 90 or 144 Hz screen shows 60 even pictures a second only if it runs at 60 itself (they are not whole beats of it): it is asked to, when it can. A 120 Hz one is left alone: 60 is every second beat of it. */
    private var asked = false
    private fun askFor60() {
        val w = (context as? android.app.Activity)?.window ?: return; val d = display ?: return
        val now = d.refreshRate; val odd = kotlin.math.abs(now / 60f - Math.round(now / 60f)) > .04f; val can = d.supportedModes.any { kotlin.math.abs(it.refreshRate - 60f) < 1.5f }
        val want = !renderer.fast && can && (odd || asked); if (want == asked) return
        asked = want; w.attributes = w.attributes.apply { preferredRefreshRate = if (want) 60f else 0f }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh); fit(w, h)
    }

    /** The surface's own size: that of the view, or smaller (the display enlarges it then, which costs the GPU nothing). */
    private fun fit(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        renderer.viewWidth = w; val d = resources.displayMetrics.density
        if (d > most) holder.setFixedSize((w * most / d).toInt(), (h * most / d).toInt())
    }
}
