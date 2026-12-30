/*
 * Woodland Weave Run - gl/PostFx.kt
 * The full-screen effect pass (MSAA scene target): tone mapping, light shafts, depth of field, motion blur, bloom, the
 * hit glitch, lens kick, frost, shockwave rings, wormhole, hue, the Boost frame and the glass panels; quality tiers.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.gallery.Gallery
import android.opengl.GLES30 as GL
import com.woodlandweave.run.diag.FrameReport
import com.woodlandweave.run.sim.SHOCKWAVE_GAP
import com.woodlandweave.run.sim.SHOCKWAVE_RINGS
import com.woodlandweave.run.sim.SHOCKWAVE_SPEED
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** What the renderer hands the effect pass each frame (matrices, lights, the shadow map). */
class PostParams {
    val vp = FloatArray(16)
    val invVp = FloatArray(16)
    val proj = FloatArray(16)
    var camX = 0f; var camY = 0f; var camZ = 0f
    var tanHalf = 1f; var aspect = 1f
    var near = 0.1f; var far = 220f
    val moonDir = FloatArray(3)
    val moonCol = FloatArray(3)
    var shadowTex0 = 0
    val lightVp0 = FloatArray(16)
    var motion = 0f
    /** 0: no depth of field in this frame (a course). */
    var dofScale = 1f
    /** How bright the picture's corners stay (the runner's dark wood .46, the Racer's open courses .66). */
    var corners = .46f
    /** How high the land lies round the runner (m). */
    var base = 0f
    var tune = FxTuning()
    var bloomThreshold = 0.3f
    var sharpen = 0.3f
    /** Day/night adjustments, 1 = night. */
    var exposureScale = 1f; var bloomScale = 1f; var shaftScale = 1f
    /** The hour's colours (SettingsData.richColours): added to the dark and to the light of the picture, and to its saturation. */
    val gradeLow = FloatArray(3); val gradeHigh = FloatArray(3); var gradeSat = 0f
    /** How deep the eye is in a cave (0..1): beyond the shadow map's reach there is rock, not a mean of light and shade. */
    var cave = 0f
    /** 0 = every effect as designed. 1 = a shorter beam march. 2 = also no depth of field or motion blur. Raised by the adaptive scaler only on a device that cannot hold 60 fps at the lowest resolution. */
    var lite = 0
    /** A still menu / pause screen at 30 fps: the effect pass may reuse what cannot have changed (see PostFx.present). */
    var idle = false
    /** How long (s) this frame is. */
    var dt = 0.0
    // ---- the picture woven of the last ones (8.9.0, gl/Weaver.kt) ----
    /** How far this frame's points lie beside their places (in points of the scene). */
    var besideX = 0f; var besideY = 0f
    /** From where a thing is in this picture to where it was in the last one (both without that shift). */
    val again = FloatArray(16)
    /** From a point of the picture to its place, seen from the eye; and from such a place into the last picture. The wind: its time, and how far (m) it moves a tree's top in this frame at its quickest; the eye: where it is, y over the ground. */
    val back = FloatArray(16); val then = FloatArray(16); val wind = FloatArray(2); val eye = FloatArray(3)
    /** His own orb: its middle on the screen, how wide (in heights of the picture; 0: there is none), how much of it goes its own way; and where it was, and how much larger. */
    val own = FloatArray(4); val ownWas = FloatArray(4)
    /** Nothing of the last picture is in this one (a cut). */
    var other = true
    /** Another number (0..1) in every frame: what is drawn in dots or with few looks has others each time, and they melt together. */
    var stir = 0f
}

/**
 * Off-screen scene target (4x MSAA, like the web build's composer), resolved into a texture and drawn through the
 * effect shader. Linear RGBA16F like the web composer's half-float target; RGBA8 (gamma encoded) fallback.
 *
 * On higher tiers the same pass chain also resolves the depth buffer and runs bloom, SSAO, light shafts,
 * depth of field and film tone mapping. If a feature's shader fails to compile on a device, the tier silently
 * drops ([effective]) instead of crashing.
 */
class PostFx {
    /** True when the scene target is linear RGBA16F. Valid after [resize]. */
    var linear = false; private set
    /** The tier this device really runs (may be lower than requested). */
    var effective = Features(Quality.LOW); private set
    var depthSupported = true; private set

    private var program = 0
    private var plainProg = 0   // the last pass without the effects that are mostly off (Shaders.postFs, Q_PLAIN); 0: there is none, the whole one does it
    // The last pass in two (8.5.0). The effects and the colours are worked out at the scene's size, into [gradeTex]; what is done for every point of the SCREEN is only the enlarging ([upProg]; [upGlass]: with
    // the glass panels). Until then all of it was done for every point of the screen: on a middling phone half of a picture's time, however small the scene was drawn. [split] false: this phone cannot do it, all in one as before.
    private var split = true; private var upProg = 0; private var upGlass = 0
    private var gradeFbo = 0; private var gradeTex = 0; private var gather = false
    // The picture is woven of the last ones (8.9.0, Shaders.weaveFs): the pass before the last lays this frame onto what there is so far, at the SCREEN's size, and the last one only makes that a little clearer. [woven]: this
    // phone does it. Then the scene is drawn with one sample a point (the frames together smooth its edges, better than two samples did), its alpha says what goes its own way (gl/Weaver.kt, Stray), and there are
    // two of its depth, taken by turns: this frame's and the last one's.
    private var weaveProg = 0; private var wayProg = 0; private var wayFbo = 0; private var wayTex = 0; private var rangeTex = 0; private var noWeaving = false
    var woven = false; private set
    /** The switch of the measurements: false: as before, one frame enlarged. To be set before [configure]. */
    var weave = true
    private var cloth = IntArray(2); private var clothFbo = IntArray(2); private var clothNow = 0; private var clothW = 0; private var clothH = 0; private var clothOn = false
    private var otherDepth = 0; private var otherFbo = 0; private var otherKnown = false; private var wasBesideX = 0f; private var wasBesideY = 0f
    private var drawn = 0; private var drawnPanels = 0   // what the screen's picture was last drawn with (keep() draws it once more)
    private var drawnW = 1f; private var drawnH = 1f
    private var prepassProg = 0
    private var prepassFbo = 0; private var prepassTex = 0
    // The beams are marched and filtered at a quarter of the scene's pixels: [0] = the march, [1] = its depth-weighted 4x4 average.
    private var shaftProg = 0; private var shaftBlurProg = 0
    private var shaftFbo = IntArray(1); private var shaftTex = IntArray(1)
    private var shaftZTex = 0   // second attachment of the march target: the depth each beam texel was marched to
    private var shaftW = 2; private var shaftH = 2
    // Temporal accumulation: two history pairs (beams, and the depth they belong to), written alternately; [histCur] holds the latest.
    private var histFbo = IntArray(2); private var histTex = IntArray(2); private var histZ = IntArray(2)
    private var histCur = 0; private var histValid = false; private var jitterSeq = 0
    private val prevVp = FloatArray(16)
    private val beamCam = FloatArray(3)   // where the camera was when the beams were last marched
    private var idleTick = 0
    // The last picture, kept at a cut (gl/Dissolve.kt): the last pass drawn once more into a texture, while everything it read is still there.
    // The menu's film (gl/ClipPlayer.kt): the last pass in its plainest form, and the film's texture while it is what the last pass drew (0: the game).
    private var filmProg = 0; private var filmTex = 0; private val still = EffectState()
    private var overProg = 0; private var wasFbo = 0; private var wasTex = 0; private var wasW = 0; private var wasH = 0
    private var inPicture = 0; private var inAo = 0; private var inShadow = 0; private var whole = false; private val fading = Fading()
    private var shaftLowBroken = false   // a GL error in the small passes: the beams are marched at full size again, as before
    private var ssaoProg = 0; private var aoBlurProg = 0; private var bloomDownProg = 0; private var bloomUpProg = 0
    private var msaaFbo = 0; private var colorRb = 0; private var depthRb = 0
    private var resolveFbo = 0; private var resolveTex = 0; private var depthTex = 0
    private var aoFbo = IntArray(2); private var aoTex = IntArray(2)
    private var bloomFbo = IntArray(0); private var bloomTex = IntArray(0)
    private var bloomW = IntArray(0); private var bloomH = IntArray(0)
    private var sw = 1; private var sh = 1
    private var w = 1; private var h = 1
    /** Size of the scene target in pixels (the portal target is made from it). */
    val targetW: Int get() = w
    /** And of the screen. */
    val screenW: Int get() = sw
    val screenH: Int get() = sh
    val targetH: Int get() = h
    private var scale = 1f
    private val LEAST = .2f   // (it was .4: on a fine screen the last steps down, half of all there were, changed nothing, 6.2.0)
    private var hdrAllowed = true
    private var requested = Features(Quality.LOW)
    private var blitChecks = 3
    private val locs = android.util.SparseArray<HashMap<String, Int>>()
    private val glassRect = FloatArray(8)
    private val glassParam = FloatArray(8)


    fun create() {
        locs.clear()
        program = 0; plainProg = 0; upProg = 0; upGlass = 0; split = true; gradeFbo = 0; gradeTex = 0; drawn = 0; prepassProg = 0; prepassFbo = 0; prepassTex = 0
        shaftProg = 0; shaftBlurProg = 0; shaftFbo = IntArray(1); shaftTex = IntArray(1); shaftZTex = 0; shaftLowBroken = false
        histFbo = IntArray(2); histTex = IntArray(2); histZ = IntArray(2); histCur = 0; histValid = false
        ssaoProg = 0; aoBlurProg = 0; bloomDownProg = 0; bloomUpProg = 0
        msaaFbo = 0; colorRb = 0; depthRb = 0; resolveFbo = 0; resolveTex = 0; depthTex = 0
        aoFbo = IntArray(2); aoTex = IntArray(2); bloomFbo = IntArray(0); bloomTex = IntArray(0)
        weaveProg = 0; wayProg = 0; wayFbo = 0; wayTex = 0; rangeTex = 0; woven = false; cloth = IntArray(2); clothFbo = IntArray(2); clothW = 0; clothH = 0; clothOn = false; otherDepth = 0; otherFbo = 0; otherKnown = false
        filmProg = 0; filmTex = 0; kept = false; wasFbo = 0; wasTex = 0; wasW = 0; wasH = 0; whole = false; fading.stop(); overProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.OVER_FS)
        val ext = GL.glGetString(GL.GL_EXTENSIONS).orEmpty()
        val ver = GL.glGetString(GL.GL_VERSION).orEmpty()
        hdrAllowed = ext.contains("GL_EXT_color_buffer_float") || ver.contains("OpenGL ES 3.2")
        gather = Regex("OpenGL ES 3\\.[1-9]").containsMatchIn(ver)
        buildPrograms(requested)
    }

    /** Selects a tier. Returns the tier actually in effect. */
    fun configure(f: Features): Features {
        requested = f
        buildPrograms(f)
        if (sw > 2 || sh > 2) rebuild()
        return effective
    }

    private fun clampForDevice(f: Features): Features {
        var q = f.quality
        if (!hdrAllowed && q != Quality.LOW) q = Quality.LOW        // the extras need a linear float target
        if (!depthSupported && q.ordinal > Quality.MEDIUM.ordinal) q = Quality.MEDIUM
        // Beams need the resolved depth and a linear float target on every tier; without them the tier simply has no beams.
        val depthOk = depthSupported && hdrAllowed
        return if (q == f.quality && depthOk == f.depthOk) f else Features(q, depthOk)
    }

    private fun buildPrograms(f: Features) {
        whole = false
        var feat = clampForDevice(f)
        locs.clear()
        for (old in intArrayOf(upProg, upGlass, weaveProg, wayProg)) if (old != 0) GL.glDeleteProgram(old)
        upProg = 0; upGlass = 0; weaveProg = 0; wayProg = 0; woven = false
        if (split && weave && !noWeaving && hdrAllowed && depthSupported && feat.needsDepth) {
            if (gather) wayProg = GlUtil.programOrNull(Shaders.wayVs(true), Shaders.wayFs(true))
            if (wayProg == 0) wayProg = GlUtil.programOrNull(Shaders.wayVs(false), Shaders.wayFs(false))
            weaveProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.WEAVE_FS); woven = weaveProg != 0 && wayProg != 0
        }
        if (split) { upProg = enlarging(gather); if (upProg == 0 && gather) { gather = false; upProg = enlarging(false) }; if (upProg == 0) { split = false; woven = false } }
        var p = 0
        while (true) {
            p = GlUtil.programOrNull(Shaders.POST_VS, Shaders.postFs(SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED, feat.postDefines() + graded()))
            if (p != 0 || feat.quality == Quality.LOW) break
            feat = Features(Quality.values()[feat.quality.ordinal - 1], feat.depthOk)
        }
        if (p == 0) throw IllegalStateException("Effect shader failed to compile")
        if (split) {
            val g = gather && !woven
            upGlass = GlUtil.programOrNull(if (g) Shaders.POST_VS_31 else Shaders.POST_VS, Shaders.postFs(SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED, feat.postDefines() + "#define Q_UP\n" + ofCloth(), g))
            if (upGlass == 0) { split = false; GL.glDeleteProgram(p); buildPrograms(f); return }
        }
        program = p; drawn = p; drawnPanels = 0
        if (plainProg != 0) GL.glDeleteProgram(plainProg)
        plainProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.postFs(SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED, feat.postDefines() + graded() + "#define Q_PLAIN\n"))
        if (prepassProg != 0) GL.glDeleteProgram(prepassProg)
        prepassProg = if (feat.needsDepth) GlUtil.programOrNull(Shaders.POST_VS, Shaders.postFs(
            SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED, feat.postDefines() + "#define Q_PREPASS\n" + ofCloth()
        )) else 0
        if (shaftProg != 0) GL.glDeleteProgram(shaftProg)
        if (shaftBlurProg != 0) GL.glDeleteProgram(shaftBlurProg)
        shaftProg = 0; shaftBlurProg = 0
        if (feat.needsDepth && feat.shafts && !shaftLowBroken) {
            val base = feat.postDefines()
            shaftProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.postFs(SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED, base + "#define Q_SHAFTMARCH\n"))
            shaftBlurProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.postFs(SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED, base + "#define Q_SHAFTBLUR\n"))
            if (shaftProg == 0 || shaftBlurProg == 0) {
                if (shaftProg != 0) GL.glDeleteProgram(shaftProg)
                if (shaftBlurProg != 0) GL.glDeleteProgram(shaftBlurProg)
                shaftProg = 0; shaftBlurProg = 0
            }
        }
        ssaoProg = 0; aoBlurProg = 0; bloomDownProg = 0; bloomUpProg = 0
        if (feat.bloom) {
            bloomDownProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.BLOOM_DOWN_FS)
            bloomUpProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.BLOOM_UP_FS)
            if (bloomDownProg == 0 || bloomUpProg == 0) { bloomDownProg = 0; bloomUpProg = 0 }
        }
        if (feat.ssao) {
            ssaoProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.SSAO_FS.replace("#version 300 es\n", "#version 300 es\n#define SSAO_N ${feat.ssaoSamples}\n"))
            aoBlurProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.AO_BLUR_FS)
            if (ssaoProg == 0 || aoBlurProg == 0) { ssaoProg = 0; aoBlurProg = 0 }
        }
        effective = feat
    }

    private fun graded() = if (split) "#define Q_GRADE\n" + ofCloth() else ""
    private fun ofCloth() = if (woven) "#define Q_WOVEN\n" else ""
    private fun enlarging(gather: Boolean) = if (woven) GlUtil.programOrNull(Shaders.POST_VS, Shaders.upFs(false, true)) else GlUtil.programOrNull(if (gather) Shaders.POST_VS_31 else Shaders.POST_VS, Shaders.upFs(gather))
    /** This phone cannot do it after all: one frame enlarged, as before. */
    private fun unweave() { noWeaving = true; buildPrograms(requested) }

    fun resize(width: Int, height: Int, newScale: Float = scale) {
        sw = max(2, width); sh = max(2, height)
        scale = newScale.coerceIn(LEAST, 1f)
        rebuild()
    }

    /** 1 = render at the surface's resolution, below 1 = render smaller and scale up in the final pass. */
    /** Samples of the scene target (2 = the look; 1 = off, the last thing a very slow device gives up). Rebuilds the targets once when it changes. */
    var msaa = 2; private set
    fun setMsaa(n: Int) {
        if (n == msaa) return
        msaa = n
        rebuild()
    }

    /**
     * The scene target, the picture after the depth of field and the bloom are R11F_G11F_B10F (4 bytes a sample) instead of RGBA16F (8): half the memory traffic of the biggest
     * targets, the same HDR range; what it loses in precision stays under the last pass's dither. On eased devices since 4.0.9, on every device since 5.2.1.
     * A device that cannot render to it gets RGBA16F, for good.
     */
    private var packedOk = true
    private val packed get() = packedOk
    private val hdrFmt get() = if (packedOk) GL.GL_R11F_G11F_B10F else GL.GL_RGBA16F

    fun setScale(s: Float) {
        val c = s.coerceIn(LEAST, 1f)
        if (kotlin.math.abs(c - scale) < 0.01f) return
        scale = c
        rebuild()
    }

    private fun rebuild() {
        errorChecks = 90
        w = max(2, (sw * scale).toInt()); h = max(2, (sh * scale).toInt())
        var attempts = 0
        while (true) {
            destroyTargets()
            if (woven && !(hdrAllowed && effective.needsDepth && depthSupported)) unweave()
            val wantDepth = effective.needsDepth && depthSupported
            var ok = hdrAllowed && build(true, wantDepth)
            if (!ok && woven) { destroyTargets(); unweave(); ok = hdrAllowed && build(true, wantDepth) }
            if (!ok && hdrAllowed && packed) { destroyTargets(); packedOk = false; ok = build(true, wantDepth) }   // (no packed target here)
            if (ok) linear = true
            if (!ok && wantDepth) {
                destroyTargets()
                ok = hdrAllowed && build(true, false)
                if (ok) { linear = true; depthSupported = false }
            }
            if (!ok) {
                destroyTargets()
                hdrAllowed = false
                if (wantDepth) depthSupported = false
                ok = build(false, false); linear = false
            }
            if (!ok) throw IllegalStateException("Scene framebuffer is incomplete")
            // If the device cannot do the requested tier (no float target, no depth resolve), drop to what it can.
            val want = clampForDevice(requested)
            if ((want.quality == effective.quality && want.needsDepth == effective.needsDepth) || attempts++ >= 2) break
            buildPrograms(requested)
        }
        buildExtraTargets()
    }

    private fun destroyTargets() {
        whole = false; backKnown = false
        if (gradeTex != 0) { GL.glDeleteFramebuffers(1, intArrayOf(gradeFbo), 0); GL.glDeleteTextures(1, intArrayOf(gradeTex), 0) }
        gradeFbo = 0; gradeTex = 0; otherKnown = false
        if (otherFbo != 0) GL.glDeleteFramebuffers(1, intArrayOf(otherFbo), 0)
        if (otherDepth != 0) GL.glDeleteTextures(1, intArrayOf(otherDepth), 0)
        otherFbo = 0; otherDepth = 0
        if (wayFbo != 0) { GL.glDeleteFramebuffers(1, intArrayOf(wayFbo), 0); GL.glDeleteTextures(2, intArrayOf(wayTex, rangeTex), 0) }
        wayFbo = 0; wayTex = 0; rangeTex = 0
        if (msaaFbo != 0) {
            GL.glDeleteFramebuffers(if (msaaFbo == resolveFbo) 1 else 2, intArrayOf(msaaFbo, resolveFbo), 0)
            if (colorRb != 0) GL.glDeleteRenderbuffers(2, intArrayOf(colorRb, depthRb), 0)
            GL.glDeleteTextures(1, intArrayOf(resolveTex), 0)
            if (depthTex != 0) GL.glDeleteTextures(1, intArrayOf(depthTex), 0)
        }
        if (prepassTex != 0) {
            GL.glDeleteFramebuffers(1, intArrayOf(prepassFbo), 0)
            GL.glDeleteTextures(1, intArrayOf(prepassTex), 0)
        }
        destroyShaftTargets()
        if (aoTex[0] != 0) { GL.glDeleteFramebuffers(2, aoFbo, 0); GL.glDeleteTextures(2, aoTex, 0) }
        if (bloomTex.isNotEmpty() && bloomTex[0] != 0) { GL.glDeleteFramebuffers(bloomFbo.size, bloomFbo, 0); GL.glDeleteTextures(bloomTex.size, bloomTex, 0) }
        msaaFbo = 0; colorRb = 0; depthRb = 0; resolveFbo = 0; resolveTex = 0; depthTex = 0
        prepassFbo = 0; prepassTex = 0
        aoFbo = IntArray(2); aoTex = IntArray(2); bloomFbo = IntArray(0); bloomTex = IntArray(0)
    }

    private fun build(hdr: Boolean, withDepthTex: Boolean): Boolean {
        while (GL.glGetError() != GL.GL_NO_ERROR) { /* drop stale errors */ }
        val maxSamples = IntArray(1)
        GL.glGetIntegerv(GL.GL_MAX_SAMPLES, maxSamples, 0)
        // 2x MSAA retains clean silhouettes while halving the multisample colour/depth
        // traffic versus 4x. Resolution scaling handles the remaining low-end pressure.
        val samples = if (woven) 1 else min(msaa, maxSamples[0]).coerceAtLeast(1)
        val fmt = if (!hdr) GL.GL_RGBA8 else if (packed && !woven) GL.GL_R11F_G11F_B10F else GL.GL_RGBA16F   // (woven: with an alpha; what one sample saves, two bytes a colour more take)
        // (one sample: the scene is drawn straight into the textures the effects read, there is nothing to resolve, 8.5.0)
        val direct = samples == 1 && withDepthTex
        val ids = IntArray(2); var msaaOk = true
        if (!direct) {
        GL.glGenRenderbuffers(2, ids, 0)
        colorRb = ids[0]; depthRb = ids[1]
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, colorRb)
        // (one sample is a plain renderbuffer: a multisample storage of 1 is legal but some drivers refuse it)
        if (samples > 1) GL.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, samples, fmt, w, h) else GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, fmt, w, h)
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, depthRb)
        if (samples > 1) GL.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, samples, GL.GL_DEPTH_COMPONENT24, w, h) else GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT24, w, h)
        }
        val fb = IntArray(2)
        GL.glGenFramebuffers(if (direct) 1 else 2, fb, 0)
        msaaFbo = fb[0]; resolveFbo = if (direct) fb[0] else fb[1]
        if (!direct) {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, msaaFbo)
        GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_RENDERBUFFER, colorRb)
        GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, depthRb)
        msaaOk = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
        }

        val tex = IntArray(1)
        GL.glGenTextures(1, tex, 0)
        resolveTex = tex[0]
        GL.glBindTexture(GL.GL_TEXTURE_2D, resolveTex)
        // Full mip chain: the glass panels blur through the pre-filtered levels.
        val levels = 1 + floor(ln(max(w, h).toDouble()) / ln(2.0)).toInt()
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, levels, fmt, w, h)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, resolveFbo)
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, resolveTex, 0)
        fun depth(): Int {
            GL.glGenTextures(1, tex, 0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, tex[0])
            GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_DEPTH_COMPONENT24, w, h)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_TEXTURE_2D, tex[0], 0)
            return tex[0]
        }
        if (withDepthTex) depthTex = depth()
        var resolveOk = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
        if (woven && direct && resolveOk) {   // (the second depth, with the same picture)
            GL.glGenFramebuffers(1, fb, 0); otherFbo = fb[0]; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, otherFbo)
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, resolveTex, 0); otherDepth = depth()
            resolveOk = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        return msaaOk && resolveOk && GL.glGetError() == GL.GL_NO_ERROR
    }

    private fun smallTex(fmt: Int, tw: Int, th: Int, fbo: IntArray, tex: IntArray, i: Int, levels: Int = 1, small: Boolean = false): Boolean {
        val t = IntArray(1); val f = IntArray(1)
        GL.glGenTextures(1, t, 0); GL.glGenFramebuffers(1, f, 0)
        tex[i] = t[0]; fbo[i] = f[0]
        GL.glBindTexture(GL.GL_TEXTURE_2D, t[0])
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, levels, fmt, tw, th)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, if (small) GL.GL_LINEAR_MIPMAP_LINEAR else GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, f[0])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, t[0], 0)
        return GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
    }

    private fun destroyShaftTargets() {
        if (shaftTex[0] != 0) { GL.glDeleteFramebuffers(1, shaftFbo, 0); GL.glDeleteTextures(1, shaftTex, 0) }
        if (histTex[0] != 0 || histTex[1] != 0) {
            GL.glDeleteFramebuffers(2, histFbo, 0); GL.glDeleteTextures(2, histTex, 0); GL.glDeleteTextures(2, histZ, 0)
        }
        if (shaftZTex != 0) GL.glDeleteTextures(1, intArrayOf(shaftZTex), 0)
        shaftFbo = IntArray(1); shaftTex = IntArray(1); shaftZTex = 0
        histFbo = IntArray(2); histTex = IntArray(2); histZ = IntArray(2)
        histCur = 0; histValid = false
    }

    /** The march target's second attachment (see [shaftZTex]); the march writes the beams and their depth in one pass. */
    private fun shaftZTarget(): Boolean {
        val t = IntArray(1)
        GL.glGenTextures(1, t, 0)
        shaftZTex = t[0]
        GL.glBindTexture(GL.GL_TEXTURE_2D, t[0])
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_R16F, shaftW, shaftH)   // (a depth is one number: two bytes, they were eight)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, shaftFbo[0])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT1, GL.GL_TEXTURE_2D, t[0], 0)
        GL.glDrawBuffers(2, intArrayOf(GL.GL_COLOR_ATTACHMENT0, GL.GL_COLOR_ATTACHMENT1), 0)
        return GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
    }

    /** One history pair: the beams and the depth they belong to, as two colour attachments of one framebuffer. */
    private fun histTarget(i: Int): Boolean {
        val t = IntArray(2); val f = IntArray(1)
        GL.glGenTextures(2, t, 0); GL.glGenFramebuffers(1, f, 0)
        histTex[i] = t[0]; histZ[i] = t[1]; histFbo[i] = f[0]
        for (k in 0..1) {
            GL.glBindTexture(GL.GL_TEXTURE_2D, t[k])
            GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, if (k == 0) GL.GL_RGBA16F else GL.GL_R16F, shaftW, shaftH)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, f[0])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, t[0], 0)
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT1, GL.GL_TEXTURE_2D, t[1], 0)
        GL.glDrawBuffers(2, intArrayOf(GL.GL_COLOR_ATTACHMENT0, GL.GL_COLOR_ATTACHMENT1), 0)
        return GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
    }

    /** Bloom chain and AO targets for the current tier. */
    private fun buildExtraTargets() {
        while (GL.glGetError() != GL.GL_NO_ERROR) { /* drop stale errors */ }
        val f = effective
        if (split) {
            val gf = IntArray(1); val gt = IntArray(1); val ok = smallTex(GL.GL_RGBA8, w, h, gf, gt, 0); gradeFbo = gf[0]; gradeTex = gt[0]
            if (!ok) { split = false; buildPrograms(requested) }
        }
        if (woven && !(ways() && clothes())) { unweave(); rebuild(); return }
        if (f.bloom && bloomDownProg != 0 && linear) {
            // (a small picture has a level less: its lowest is then as large on the screen as the full picture's, and two passes fall away)
            val n = if (h < BLOOM_WHOLE) f.bloomLevels - 1 else f.bloomLevels
            bloomFbo = IntArray(n); bloomTex = IntArray(n); bloomW = IntArray(n); bloomH = IntArray(n)
            var ok = true
            for (i in 0 until n) {
                bloomW[i] = max(2, w shr (i + 1)); bloomH[i] = max(2, h shr (i + 1))
                var good = smallTex(hdrFmt, bloomW[i], bloomH[i], bloomFbo, bloomTex, i)
                if (!good && packedOk) {
                    // (no packed target here: this level again in RGBA16F, and every later one)
                    GL.glDeleteFramebuffers(1, bloomFbo, i); GL.glDeleteTextures(1, bloomTex, i)
                    packedOk = false
                    good = smallTex(hdrFmt, bloomW[i], bloomH[i], bloomFbo, bloomTex, i)
                }
                if (!good) ok = false
            }
            if (!ok) { bloomDownProg = 0; bloomUpProg = 0 }
        }
        if (prepassProg != 0 && linear && depthTex != 0) {
            val pf = IntArray(1); val pt = IntArray(1)
            // (with its smaller copies: the haze at a start is drawn from them, gl/Haze.kt)
            val sizes = 1 + floor(ln(max(w, h).toDouble()) / ln(2.0)).toInt(); var good = smallTex(hdrFmt, w, h, pf, pt, 0, sizes, true)
            if (!good && packedOk) { GL.glDeleteFramebuffers(1, pf, 0); GL.glDeleteTextures(1, pt, 0); packedOk = false; good = smallTex(hdrFmt, w, h, pf, pt, 0, sizes, true) }
            if (good) {
                prepassFbo = pf[0]; prepassTex = pt[0]
            } else {
                if (pf[0] != 0) GL.glDeleteFramebuffers(1, pf, 0)
                if (pt[0] != 0) GL.glDeleteTextures(1, pt, 0)
                prepassProg = 0
            }
        }
        if (prepassProg != 0 && shaftProg != 0 && shaftBlurProg != 0 && linear && depthTex != 0) {
            shaftW = max(2, w / 2); shaftH = max(2, h / 2)
            val ok = smallTex(GL.GL_RGBA16F, shaftW, shaftH, shaftFbo, shaftTex, 0) && shaftZTarget() && histTarget(0) && histTarget(1)
            if (!ok) {
                destroyShaftTargets()
                GL.glDeleteProgram(shaftProg); GL.glDeleteProgram(shaftBlurProg)
                shaftProg = 0; shaftBlurProg = 0
            }
        }
        if (f.ssao && ssaoProg != 0 && depthTex != 0) {
            val aw = max(2, w / 2); val ah = max(2, h / 2)
            var ok = true
            for (i in 0 until 2) if (!smallTex(GL.GL_R8, aw, ah, aoFbo, aoTex, i)) ok = false
            if (!ok) { ssaoProg = 0; aoBlurProg = 0 }
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
    }

    /** What the first half of the weaving writes, at the scene's size: where each point was, and what there is round it. */
    private fun ways(): Boolean {
        val f = IntArray(1); val t = IntArray(1); if (!smallTex(GL.GL_RGBA16F, w, h, f, t, 0)) { GL.glDeleteFramebuffers(1, f, 0); GL.glDeleteTextures(1, t, 0); return false }
        wayFbo = f[0]; wayTex = t[0]; val g = IntArray(1); val ok = smallTex(GL.GL_RGBA8, w, h, g, t, 0); rangeTex = t[0]; GL.glDeleteFramebuffers(1, g, 0); if (!ok) return false
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, wayFbo); GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT1, GL.GL_TEXTURE_2D, rangeTex, 0)
        GL.glDrawBuffers(2, intArrayOf(GL.GL_COLOR_ATTACHMENT0, GL.GL_COLOR_ATTACHMENT1), 0); return GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE
    }
    /** The two woven pictures, at the screen's size, taken by turns. They outlive a change of the scene's size: a step up or down is not seen as one. */
    private fun clothes(): Boolean {
        if (cloth[0] != 0 && clothW == sw && clothH == sh) return true
        if (cloth[0] != 0) { GL.glDeleteFramebuffers(2, clothFbo, 0); GL.glDeleteTextures(2, cloth, 0) }
        clothOn = false; clothNow = 0; clothW = sw; clothH = sh; var ok = true; for (i in 0..1) if (!smallTex(GL.GL_RGB10_A2, sw, sh, clothFbo, cloth, i)) ok = false
        if (!ok) { GL.glDeleteFramebuffers(2, clothFbo, 0); GL.glDeleteTextures(2, cloth, 0); cloth = IntArray(2); clothFbo = IntArray(2); clothW = 0; clothH = 0 }
        return ok
    }

    /** This frame ([gradeTex]) is laid onto the picture so far, carried along with what is in it (Shaders.weaveFs). */
    private fun weaveIn(pp: PostParams) {
        val from = clothNow; val to = 1 - from; val old = clothOn && !pp.other
        fun common(p: Int) {
            GL.glUseProgram(p); enlargingOf(p, false); GL.glUniform4f(loc(p, "uSize"), sw.toFloat(), sh.toFloat(), 1f / sw, 1f / sh); GL.glUniform4f(loc(p, "uAt"), pp.besideX, pp.besideY, wasBesideX, wasBesideY); GL.glUniform4f(loc(p, "uTune"), POINT, REST, MOVE, NEAR)
        }
        var p = wayProg; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, wayFbo); GL.glViewport(0, 0, w, h); anew(); common(p)
        tex(1, depthTex); tex(2, otherDepth); tex(0, gradeTex); GL.glUniform1i(loc(p, "uDepth"), 1); GL.glUniform1i(loc(p, "uWas"), 2)
        GL.glUniformMatrix4fv(loc(p, "uAgain"), 1, false, pp.again, 0); GL.glUniform4f(loc(p, "uNF"), pp.near, pp.far, if (otherKnown) 1f else 0f, pp.far / (pp.far - pp.near)); GL.glUniform1f(loc(p, "uOldOn"), if (old) 1f else 0f)
        GL.glUniformMatrix4fv(loc(p, "uBack"), 1, false, pp.back, 0); GL.glUniformMatrix4fv(loc(p, "uThen"), 1, false, pp.then, 0); GL.glUniform4f(loc(p, "uWind"), pp.wind[0], pp.wind[1], 0f, 0f); GL.glUniform3f(loc(p, "uEye"), pp.eye[0], pp.eye[1], pp.eye[2])
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        p = weaveProg; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, clothFbo[to]); GL.glViewport(0, 0, sw, sh); anew(); common(p)
        tex(1, wayTex); tex(2, rangeTex); tex(3, cloth[from]); tex(0, gradeTex); GL.glUniform1i(loc(p, "uWay"), 1); GL.glUniform1i(loc(p, "uRange"), 2); GL.glUniform1i(loc(p, "uOld"), 3)
        GL.glUniform4f(loc(p, "uOwn"), pp.own[0], pp.own[1], pp.own[2], pp.own[3]); GL.glUniform4f(loc(p, "uOwnWas"), pp.ownWas[0], pp.ownWas[1], pp.ownWas[2], pp.ownWas[3])
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4); clothNow = to; clothOn = true; wasBesideX = pp.besideX; wasBesideY = pp.besideY
    }
    // (what of the scene's depth was this frame's is the last one's from now on)
    private fun turnOver() { val d = depthTex; depthTex = otherDepth; otherDepth = d; val b = msaaFbo; msaaFbo = otherFbo; resolveFbo = otherFbo; otherFbo = b; otherKnown = true }
    /** How narrow a point's reach is (over its square distance, in points of the scene); how many frames the past weighs, at rest and in motion; how far it may lie from the mean of what is there now, in spreads. */
    var POINT = 8f; var REST = 5f; var MOVE = 1.2f; var NEAR = 1.25f
    /** What the last pass reads: the picture it brings to the screen. */
    private val finished get() = if (woven) cloth[clothNow] else gradeTex

    /** A scene lower than this (px) has one bloom level less; what the missing one gave, about, goes to the rest. */
    private val BLOOM_WHOLE = 460
    private val bloomLift get() = if (bloomTex.size in 1 until effective.bloomLevels) 1.10f else 1f

    fun bind() {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, msaaFbo)
        GL.glViewport(0, 0, w, h)
    }

    private fun loc(p: Int, n: String): Int {
        val m = locs.get(p) ?: HashMap<String, Int>().also { locs.put(p, it) }
        return m.getOrPut(n) { GL.glGetUniformLocation(p, n) }   // no per-call string building
    }
    private fun loc(n: String) = loc(program, n)

    private fun tex(unit: Int, id: Int) {
        GL.glActiveTexture(GL.GL_TEXTURE0 + unit)
        GL.glBindTexture(GL.GL_TEXTURE_2D, id)
    }

    private fun bloomPass(threshold: Float) {
        val n = bloomTex.size
        GL.glDisable(GL.GL_BLEND)
        GL.glUseProgram(bloomDownProg)
        GL.glUniform1i(loc(bloomDownProg, "uSrc"), 0)
        GL.glUniform1f(loc(bloomDownProg, "uThreshold"), threshold)
        for (i in 0 until n) {
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFbo[i])
            GL.glViewport(0, 0, bloomW[i], bloomH[i]); anew()
            val srcW = if (i == 0) w else bloomW[i - 1]; val srcH = if (i == 0) h else bloomH[i - 1]
            tex(0, if (i == 0) resolveTex else bloomTex[i - 1])
            GL.glUniform2f(loc(bloomDownProg, "uTexel"), 1f / srcW, 1f / srcH)
            GL.glUniform1f(loc(bloomDownProg, "uPre"), if (i == 0) 1f else 0f)
            GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        }
        GL.glUseProgram(bloomUpProg)
        GL.glUniform1i(loc(bloomUpProg, "uSrc"), 0)
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE)
        for (i in n - 2 downTo 0) {
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFbo[i])
            GL.glViewport(0, 0, bloomW[i], bloomH[i])
            tex(0, bloomTex[i + 1])
            GL.glUniform2f(loc(bloomUpProg, "uTexel"), 1f / bloomW[i + 1], 1f / bloomH[i + 1])
            GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        }
        GL.glDisable(GL.GL_BLEND)
    }

    private fun ssaoPass(pp: PostParams) {
        val aw = max(2, w / 2); val ah = max(2, h / 2)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, aoFbo[0])
        GL.glViewport(0, 0, aw, ah)
        GL.glUseProgram(ssaoProg)
        tex(0, depthTex)
        GL.glUniform1i(loc(ssaoProg, "uDepth"), 0)
        GL.glUniformMatrix4fv(loc(ssaoProg, "uProj"), 1, false, pp.proj, 0)
        GL.glUniform2f(loc(ssaoProg, "uNF"), pp.near, pp.far)
        GL.glUniform2f(loc(ssaoProg, "uTanAspect"), pp.tanHalf * pp.aspect, pp.tanHalf)
        GL.glUniform2f(loc(ssaoProg, "uTexel"), 1f / w, 1f / h)
        GL.glUniform1f(loc(ssaoProg, "uRadius"), effective.ssaoRadius)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)

        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, aoFbo[1])
        GL.glUseProgram(aoBlurProg)
        tex(0, aoTex[0]); tex(1, depthTex)
        GL.glUniform1i(loc(aoBlurProg, "uAoIn"), 0); GL.glUniform1i(loc(aoBlurProg, "uDepth"), 1)
        GL.glUniform2f(loc(aoBlurProg, "uTexel"), 1f / aw, 1f / ah)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
    }

    /**
     * The light beams, at a quarter of the scene's pixels: march (the same world-anchored steps and Bayer offsets as before), then a
     * depth-weighted 4x4 average that cancels the Bayer lattice exactly. The prepass upsamples the result with depth weights.
     * Returns false (and the prepass marches the beams itself, as before) if the small targets are missing or a GL call fails.
     */
    private fun shaftLowPass(pp: PostParams, f: Features, steps: Float): Boolean {
        if (shaftLowBroken || shaftProg == 0 || shaftBlurProg == 0 || shaftTex[0] == 0 || shaftZTex == 0 || histTex[0] == 0 || histTex[1] == 0 || depthTex == 0) return false
        dropErrors()
        GL.glViewport(0, 0, shaftW, shaftH)
        GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND)
        // 1. March.
        var p = shaftProg
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, shaftFbo[0]); anew()
        GL.glUseProgram(p)
        tex(1, depthTex); GL.glUniform1i(loc(p, "uDepth"), 1)
        GL.glUniform2f(loc(p, "uNF"), pp.near, pp.far)
        GL.glUniform2f(loc(p, "uTanAspect"), pp.tanHalf * pp.aspect, pp.tanHalf)
        GL.glUniformMatrix4fv(loc(p, "uInvVP"), 1, false, pp.invVp, 0)
        GL.glUniform3f(loc(p, "uCamPos"), pp.camX, pp.camY, pp.camZ)
        GL.glUniform1f(loc(p, "uBase"), pp.base); GL.glUniform3f(loc(p, "uMoonDir"), pp.moonDir[0], pp.moonDir[1], pp.moonDir[2])
        GL.glUniform3f(loc(p, "uMoonCol"), pp.moonCol[0], pp.moonCol[1], pp.moonCol[2])
        GL.glUniform2f(loc(p, "uShaftTexel"), 1f / shaftW, 1f / shaftH)
        // A different start offset every frame (golden-ratio sequence); the temporal blend averages them out.
        val jit = ((jitterSeq and 0xFFFFF) * 0.6180339887498949 % 1.0).toFloat()
        jitterSeq++
        GL.glUniform1f(loc(p, "uShaftTemporal"), 1f)
        GL.glUniform1f(loc(p, "uShaftJit"), jit)
        GL.glUniform1f(loc(p, "uShaftSteps"), steps)
        GL.glUniform1f(loc(p, "uShaftMax"), f.shaftMax)
        GL.glUniform1f(loc(p, "uFogDens"), f.fogDensity * pp.tune.shafts * pp.shaftScale); GL.glUniform1f(loc(p, "uShaftCave"), pp.cave)
        GL.glUniform1i(loc(p, "uShadowC0"), 4)
        if (f.shadows) {
            tex(4, pp.shadowTex0)
            GL.glUniformMatrix4fv(loc(p, "uLightVP0"), 1, false, pp.lightVp0, 0)
        }
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        // 2. Depth-weighted 4x4 average, blended with last frame's beams, into the other history pair.
        p = shaftBlurProg; val src = histCur; val dst = 1 - histCur
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, histFbo[dst]); anew()
        GL.glUseProgram(p)
        tex(1, depthTex); GL.glUniform1i(loc(p, "uDepth"), 1)
        tex(6, shaftTex[0]); GL.glUniform1i(loc(p, "uShaftTex"), 6)
        tex(9, shaftZTex); GL.glUniform1i(loc(p, "uShaftZ"), 9)
        GL.glUniform2f(loc(p, "uNF"), pp.near, pp.far)
        GL.glUniform2f(loc(p, "uShaftTexel"), 1f / shaftW, 1f / shaftH)
        GL.glUniform1i(loc(p, "uShadowC0"), 4)   // the shadow sampler must not share unit 0 with a sampler2D, even though it is not read here
        GL.glUniform1f(loc(p, "uShaftMax"), f.shaftMax)
        tex(7, histTex[src]); GL.glUniform1i(loc(p, "uShaftHist"), 7)
        tex(8, histZ[src]); GL.glUniform1i(loc(p, "uShaftHistZ"), 8)
        GL.glUniformMatrix4fv(loc(p, "uInvVP"), 1, false, pp.invVp, 0)
        GL.glUniformMatrix4fv(loc(p, "uPrevVP"), 1, false, prevVp, 0)
        GL.glUniform1f(loc(p, "uShaftHistOn"), if (histValid) 1f else 0f)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        if (!noError()) { shaftLowBroken = true; histValid = false; return false }
        histCur = dst; histValid = true
        System.arraycopy(pp.vp, 0, prevVp, 0, 16)
        beamCam[0] = pp.camX; beamCam[1] = pp.camY; beamCam[2] = pp.camZ
        return true
    }

    /** On a still screen every other frame is a "reuse" frame (see [present]); false in a run, where nothing is ever skipped. */
    private fun idleSkip(pp: PostParams): Boolean {
        if (!pp.idle) { idleTick = 0; return false }
        idleTick++
        return (idleTick and 1) == 0
    }

    /** The camera is where it was when the beams were last marched, to well under a pixel of the (quarter size) beam texture. */
    private fun sameViewAsLastMarch(pp: PostParams): Boolean {
        for (i in 0 until 12) if (kotlin.math.abs(pp.vp[i] - prevVp[i]) > 2e-3f) return false
        return kotlin.math.abs(pp.camX - beamCam[0]) < 0.03f && kotlin.math.abs(pp.camY - beamCam[1]) < 0.03f && kotlin.math.abs(pp.camZ - beamCam[2]) < 0.03f
    }

    /** DOF and volumetric shafts are evaluated once at the scene target's resolution, then bilinearly upscaled. */
    private fun depthPrepass(pp: PostParams, skipMarch: Boolean, plain: Boolean): Boolean {
        laid = false
        if (prepassProg == 0 || prepassFbo == 0 || prepassTex == 0 || depthTex == 0 || !linear) return false
        val f = effective
        // Nothing to do when both depth of field and the beams are off: skip the whole scene-resolution pass. The effect
        // pass then reads the resolved scene directly (same rule as for a failed prepass) and its own DOF/beam uniforms are 0.
        // (the element viewer is sharp all over, as the GameStudio game view: the element is never the focus of a runner's depth of field)
        val dofK = dofOf(pp)
        val shaftsOn = f.shafts && (!f.shadows || pp.shadowTex0 != 0) && pp.tune.shafts > 0.01f
        if (!shaftsOn) histValid = false   // the beams were skipped: the history is stale
        if (dofK <= 0.001f && !shaftsOn) return false
        val shaftSteps = if (shaftsOn) (if (pp.lite >= 1) kotlin.math.floor(f.shaftSteps * 0.6f) else f.shaftSteps.toFloat()) else 0f
        // On a still screen at 30 fps the beams are marched every other frame; in between the last result (the history texture the prepass reads
        // anyway) stands in, but only while the camera is where it was for that march. Moving or in a run, every frame is marched as before.
        val low = shaftsOn && ((skipMarch && histValid && sameViewAsLastMarch(pp)) || shaftLowPass(pp, f, shaftSteps))
        // Only the beams, and nothing moves the picture about: the pass that follows lays them over it itself.
        // (Nor does the depth of field keep it from that where the pictures are woven: it is four looks then, 8.9.0.)
        if (plain && split && motionOf(pp) <= .001f && (low && dofK <= .001f || woven && (low || !shaftsOn))) { laid = low; return false }
        dropErrors()
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, prepassFbo)
        GL.glViewport(0, 0, w, h); anew()
        GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND)
        GL.glUseProgram(prepassProg)
        tex(0, resolveTex); tex(1, depthTex)
        GL.glUniform1i(loc(prepassProg, "tDiffuse"), 0)
        GL.glUniform1i(loc(prepassProg, "uDepth"), 1)
        GL.glUniform1f(loc(prepassProg, "uSrcSrgb"), 0f)
        GL.glUniform2f(loc(prepassProg, "resolution"), w.toFloat(), h.toFloat())
        GL.glUniform1f(loc(prepassProg, "blur"), 0f); GL.glUniform1f(loc(prepassProg, "glitch"), 0f)
        GL.glUniform1f(loc(prepassProg, "lens"), 0f); GL.glUniform1f(loc(prepassProg, "warp"), 0f)
        GL.glUniform1f(loc(prepassProg, "wave"), 0f); GL.glUniform1f(loc(prepassProg, "flash"), 0f)
        GL.glUniform1f(loc(prepassProg, "uSharpen"), 0f); GL.glUniform1f(loc(prepassProg, "uChroma"), 0f)
        GL.glUniform4f(loc(prepassProg, "hole"), 0f, 0f, 0f, 0f)
        GL.glUniform2f(loc(prepassProg, "uNF"), pp.near, pp.far)
        GL.glUniform2f(loc(prepassProg, "uTanAspect"), pp.tanHalf * pp.aspect, pp.tanHalf)
        GL.glUniformMatrix4fv(loc(prepassProg, "uInvVP"), 1, false, pp.invVp, 0)
        GL.glUniformMatrix4fv(loc(prepassProg, "uVP"), 1, false, pp.vp, 0)
        GL.glUniform3f(loc(prepassProg, "uCamPos"), pp.camX, pp.camY, pp.camZ)
        GL.glUniform1f(loc(prepassProg, "uBase"), pp.base); GL.glUniform3f(loc(prepassProg, "uMoonDir"), pp.moonDir[0], pp.moonDir[1], pp.moonDir[2])
        GL.glUniform3f(loc(prepassProg, "uMoonCol"), pp.moonCol[0], pp.moonCol[1], pp.moonCol[2])
        GL.glUniform1f(loc(prepassProg, "uMotion"), 0f)
        GL.glUniform1f(loc(prepassProg, "uDofK"), dofK); if (woven) GL.glUniform1f(loc(prepassProg, "uStir"), pp.stir)
        GL.glUniform1f(loc(prepassProg, "uFocus"), f.focus)
        // The shadow sampler must never sit on unit 0 beside a sampler2D, even when the beams are not marched in this pass.
        GL.glUniform1i(loc(prepassProg, "uShadowC0"), 4)
        GL.glUniform1f(loc(prepassProg, "uShaftSteps"), if (low) 0f else shaftSteps)
        GL.glUniform1f(loc(prepassProg, "uShaftLow"), if (low) 1f else 0f)
        if (low) beamsFor(prepassProg)
        GL.glUniform1f(loc(prepassProg, "uShaftMax"), f.shaftMax)
        GL.glUniform1f(loc(prepassProg, "uFogDens"), f.fogDensity * pp.tune.shafts * pp.shaftScale); GL.glUniform1f(loc(prepassProg, "uShaftCave"), pp.cave)
        if (shaftsOn && !low && f.shadows) {
            tex(4, pp.shadowTex0)
            GL.glUniformMatrix4fv(loc(prepassProg, "uLightVP0"), 1, false, pp.lightVp0, 0)
        }
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        return noError()
    }

    /** The beams of this frame are not in the picture yet: the pass at the scene's size lays them over it (see [depthPrepass]). */
    private var laid = false
    /** The smaller copies of the picture, which the panels' glass is made from: are they of this target, and how old. */
    private var backKnown = false; private var backTick = 0
    private fun beamsFor(p: Int) {
        tex(6, histTex[histCur]); GL.glUniform1i(loc(p, "uShaftTex"), 6)
        tex(9, histZ[histCur]); GL.glUniform1i(loc(p, "uShaftZ"), 9)
        GL.glUniform2f(loc(p, "uShaftTexel"), 1f / shaftW, 1f / shaftH)
    }
    /** The depth of field: where the pictures are woven, on every step (few looks, turned round from picture to picture, 8.9.0); else not from the second one down. */
    private fun dofOf(pp: PostParams) = if (effective.dof && (woven || pp.lite < 2) && !Gallery.active) effective.dofStrength * pp.tune.dof * pp.dofScale else 0f
    private fun motionOf(pp: PostParams) = if (effective.motionBlur && pp.lite < 2 && !Gallery.active) pp.motion else 0f

    /** True when the depth resolve failed on this device: the renderer should drop to MEDIUM. */
    var depthFailed = false; private set

    // ---- what a phone's GPU need not carry to and from memory (6.2.0) ----
    // It draws in small tiles, and moves every target's old contents in before a pass and all of it out after, unless it is told that nobody wants them. So every pass that fills its whole target
    // begins with a clear (nothing is moved in), and the many-sampled scene is let go once it is resolved (nothing is moved out: it was the biggest single traffic of a frame). The picture is the same.
    private val letGo by lazy { val g = GL.glGetString(GL.GL_RENDERER) ?: ""; !Regex("Adreno.*\\b[34]\\d\\d\\b").containsMatchIn(g) }   // (drivers of the Adreno 300s and 400s are known to spoil targets by it)
    private val sceneParts = intArrayOf(GL.GL_COLOR_ATTACHMENT0, GL.GL_DEPTH_ATTACHMENT)
    private fun anew() { GL.glClear(GL.GL_COLOR_BUFFER_BIT) }
    /** The first frames with new targets are checked for errors; after that nobody asks (a question the driver may have to stop for). */
    private var errorChecks = 0
    private fun noError(): Boolean = errorChecks <= 0 || GL.glGetError() == GL.GL_NO_ERROR
    private fun dropErrors() { if (errorChecks > 0) while (GL.glGetError() != GL.GL_NO_ERROR) { /* isolate this pass's errors */ } }

    /**
     * The picture that is on the screen stays, and goes over [seconds] while the next ones are drawn. To be called before anything of the next one is drawn: what the last pass read is still as it
     * was, and so are its uniforms, so it is drawn just once more, into a texture. In the middle of one way over, what is left of the older picture goes in with it.
     */
    fun keep(seconds: Double) {
        if (!whole || overProg == 0) return
        if (kept && wasTex != 0 && wasW == sw && wasH == sh) { fading.begin(seconds); return }   // (asked twice before a new picture: it is there already, and what it was drawn from may be gone)
        if (wasTex == 0 || wasW != sw || wasH != sh) {
            if (wasTex != 0) { GL.glDeleteFramebuffers(1, intArrayOf(wasFbo), 0); GL.glDeleteTextures(1, intArrayOf(wasTex), 0) }
            val f = IntArray(1); val t = IntArray(1); val ok = smallTex(GL.GL_RGBA8, sw, sh, f, t, 0); wasFbo = f[0]; wasTex = t[0]; wasW = sw; wasH = sh; fading.stop()
            if (!ok) { GL.glDeleteProgram(overProg); overProg = 0; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); return }
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, wasFbo); GL.glViewport(0, 0, wasW, wasH)
        GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_SCISSOR_TEST); GL.glColorMask(true, true, true, true)
        if (fading.on) { GL.glEnable(GL.GL_BLEND); GL.glBlendColor(0f, 0f, 0f, 1f - fading.share); GL.glBlendFunc(GL.GL_CONSTANT_ALPHA, GL.GL_ONE_MINUS_CONSTANT_ALPHA) }
        else { GL.glDisable(GL.GL_BLEND); GL.glClearColor(0f, 0f, 0f, 1f); anew() }
        if (filmTex != 0) { GL.glUseProgram(filmProg); tex(5, filmTex); tex(0, filmTex) } else if (split) { GL.glUseProgram(drawn); tex(5, resolveTex); tex(0, finished) } else { GL.glUseProgram(drawn)
        tex(5, resolveTex); if (bloomTex.isNotEmpty()) tex(3, bloomTex[0]); if (depthTex != 0) { tex(1, depthTex); tex(2, inAo) }; if (inShadow != 0) tex(4, inShadow); tex(0, inPicture) }
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        if (filmTex == 0 && drawnPanels > 0) panelsOver()
        GL.glDisable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glEnable(GL.GL_DEPTH_TEST)
        fading.begin(seconds); kept = true; clothOn = false   // (what comes next is another picture: nothing of this one is woven into it)
    }
    private var kept = false
    /** The kept picture stands in front, wholly, until this is let go: behind it steps of the picture are tried that nobody is to see (gl/AutoTune.kt, 8.8.1). */
    var held = false

    /** After the plain pass: the glass panels, with the whole program, each in its own rectangle only. */
    private fun panelsOver() {
        GL.glUseProgram(if (split) upGlass else program); GL.glEnable(GL.GL_SCISSOR_TEST)
        val px = sw / drawnW; val py = sh / drawnH
        for (i in 0 until drawnPanels) {
            // (2 dp more all round: the panel's soft edge; the two programs draw the same outside the panel)
            val x = floor((glassRect[i * 4] - 2f) * px).toInt(); val y = floor((glassRect[i * 4 + 1] - 2f) * py).toInt()
            val r = ceil((glassRect[i * 4 + 2] + 2f) * px).toInt(); val t = ceil((glassRect[i * 4 + 3] + 2f) * py).toInt()
            GL.glScissor(x, y, max(0, r - x), max(0, t - y)); GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        }
        GL.glDisable(GL.GL_SCISSOR_TEST)
    }

    /** Is there nothing over the picture that only the whole program draws? A panel with a shadow reaches far out of its rectangle: then the whole one. */
    private fun plain(e: EffectState, pp: PostParams, panels: Int): Boolean {
        for (i in 0 until panels) if (glassParam[i * 4 + 2] > .5f) return false
        return e.blur < .001 && e.glitch < .001 && e.boostFx <= .001 && abs(e.lens) < .0005 && e.wave <= .001 && e.warp <= .001 &&
            e.flash <= .001 && e.frost <= .001 && e.hole[3] <= .001f && abs(e.gate[3]) <= .001f &&
            haze <= .001f && pp.sharpen <= .001f
    }

    /** What is left of the old picture, over the new one. */
    private fun over(dt: Double) {
        if (!fading.on) return
        if (!held) fading.step(dt); val k = fading.share; if (k <= .002f || wasW != sw || wasH != sh) { fading.stop(); return }
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA)
        GL.glUseProgram(overProg); tex(0, wasTex); GL.glUniform1i(loc(overProg, "uWas"), 0); GL.glUniform1f(loc(overProg, "uK"), k)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4); GL.glDisable(GL.GL_BLEND)
    }

    /** The haze over whatever is drawn, the game or a film (gl/Haze.kt). */
    var haze = 0f
    /** Is there a film where the game would be? */
    val filming get() = filmTex != 0
    /** What is on the screen now goes into [fbo] ([fw] x [fh]) as it is: a film that begins, begins from it. False: there is nothing yet. */
    fun into(fbo: Int, fw: Int, fh: Int): Boolean {
        if (!whole || overProg == 0) return false; keep(1.0); fading.stop(); if (wasTex == 0) return false
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo); GL.glViewport(0, 0, fw, fh); GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND)
        GL.glUseProgram(overProg); tex(0, wasTex); GL.glUniform1i(loc(overProg, "uWas"), 0); GL.glUniform1f(loc(overProg, "uK"), 1f); GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glEnable(GL.GL_DEPTH_TEST); return true
    }
    /** The menu's film instead of the game: [film], a picture as it is to be seen ([fw] x [fh], with its smaller copies), with the glass panels over it and what is left of the picture before. False: this phone has no such program. */
    fun film(film: Int, fw: Int, fh: Int, glass: GlassState?, dt: Double, time: Double): Boolean {
        if (filmProg == 0) { filmProg = GlUtil.programOrNull(Shaders.POST_VS, Shaders.postFs(SHOCKWAVE_RINGS, SHOCKWAVE_GAP, SHOCKWAVE_SPEED)); if (filmProg == 0) return false }
        val p = filmProg; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glViewport(0, 0, sw, sh); GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST)
        GL.glColorMask(true, true, true, true); GL.glClearColor(0f, 0f, 0f, 1f); anew()
        val n = panels(glass); tex(0, film); tex(5, film); GL.glUseProgram(p); GL.glUniform1i(loc(p, "tDiffuse"), 0); GL.glUniform1i(loc(p, "uBackdrop"), 5); GL.glUniform1i(loc(p, "uShadowC0"), 4)
        GL.glUniform1f(loc(p, "uSrcSrgb"), 1f); GL.glUniform1f(loc(p, "uHaze"), haze); GL.glUniform1f(loc(p, "uSharpen"), .18f); GL.glUniform1f(loc(p, "uVig"), 1f); GL.glUniform1f(loc(p, "gateSx"), 1f); GL.glUniform1f(loc(p, "time"), (time % 1000).toFloat())
        GL.glUniform1fv(loc(p, "reach"), still.reach.size, still.reach, 0); GL.glUniform1f(loc(p, "waveT"), -1f)
        GL.glUniform4f(loc(p, "hole"), still.hole[0], still.hole[1], still.hole[2], 0f); GL.glUniform4f(loc(p, "gate"), still.gate[0], still.gate[1], still.gate[2], 0f)
        GL.glUniform2f(loc(p, "resolution"), fw.toFloat(), fh.toFloat()); GL.glUniform2f(loc(p, "uRootDp"), glass?.rootWidthDp ?: 1f, glass?.rootHeightDp ?: 1f)
        GL.glUniform1f(loc(p, "uGlassCount"), n.toFloat()); GL.glUniform4fv(loc(p, "uGlassRect"), 2, glassRect, 0); GL.glUniform4fv(loc(p, "uGlassParam"), 2, glassParam, 0)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4); whole = true; kept = false; clothOn = false; filmTex = film; over(dt); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glEnable(GL.GL_DEPTH_TEST); return true
    }
    /** Which glass panels are on screen right now (Compose publishes them in dp, top left origin), into [glassRect] and [glassParam]; how many. */
    private fun panels(glass: GlassState?): Int {
        var n = 0; if (glass == null) return 0; val rootH = glass.rootHeightDp
        for (slot in 0 until GlassState.SLOTS) {
            val p = glass.get(slot) ?: continue
            if (p.alpha <= 0.003f || p.right <= p.left || p.bottom <= p.top) continue
            val k = n * 4
            glassRect[k] = p.left; glassRect[k + 1] = rootH - p.bottom; glassRect[k + 2] = p.right; glassRect[k + 3] = rootH - p.top
            glassParam[k] = p.blurDp; glassParam[k + 1] = p.saturate; glassParam[k + 2] = if (p.shadow && !noPanelShadow) 1f else 0f; glassParam[k + 3] = p.alpha
            n++
        }
        return n
    }

    /** Set by the renderer: it is told where each pass begins. */
    var timer: GpuTimer? = null
    /** The cost sweep's switch: panels without their shadow. */
    var noPanelShadow = false

    /** What keeps the plain pass away in this frame, one bit per cause, in the order of FrameReport.WHY. */
    private fun whyFull(e: EffectState, pp: PostParams, panels: Int, depthWork: Boolean): Int {
        var w = 0
        for (i in 0 until panels) if (glassParam[i * 4 + 2] > .5f) w = 1
        if (e.boostFx > .001) w = w or 2
        if (e.blur >= .001) w = w or 4
        if (haze > .001f) w = w or 8
        if (e.flash > .001) w = w or 16
        if (e.frost > .001) w = w or 32
        if (e.hole[3] > .001f || abs(e.gate[3]) > .001f) w = w or 64
        if (e.glitch >= .001 || abs(e.lens) >= .0005 || e.wave > .001 || e.warp > .001) w = w or 128
        if (pp.sharpen > .001f) w = w or 256
        if (depthWork) w = w or 512
        if (plainProg == 0) w = w or 1024
        return w
    }

    private fun enlargingOf(p: Int, cloth: Boolean = woven) {
        val a = if (cloth) sw else w; val b = if (cloth) sh else h
        GL.glUniform1i(loc(p, "uSmall"), 0); GL.glUniform4f(loc(p, "uSmallSize"), a.toFloat(), b.toFloat(), 1f / a, 1f / b); GL.glUniform1f(loc(p, "uCrisp"), if (cloth) CLEAR else CRISP)
    }
    /** How much clearer than its surroundings the enlarging makes a point; and the last pass one of the woven picture. */
    private val CRISP = .45f; var CLEAR = .8f

    fun present(e: EffectState, glass: GlassState?, pp: PostParams) {
        val f = effective; filmTex = 0; kept = false
        val resolve = msaaFbo != resolveFbo
        if (resolve) {
        GL.glBindFramebuffer(GL.GL_READ_FRAMEBUFFER, msaaFbo)
        GL.glBindFramebuffer(GL.GL_DRAW_FRAMEBUFFER, resolveFbo)
        if (blitChecks > 0) { while (GL.glGetError() != GL.GL_NO_ERROR) { /* attribute errors to the blit only */ } }
        val mask = GL.GL_COLOR_BUFFER_BIT or (if (depthTex != 0) GL.GL_DEPTH_BUFFER_BIT else 0)
        GL.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, mask, GL.GL_NEAREST)
        if (letGo) GL.glInvalidateFramebuffer(GL.GL_READ_FRAMEBUFFER, 2, sceneParts, 0)
        }
        timer?.let { if (it.measuring) GL.glFlush(); it.mark(FrameReport.Pass.FINAL) }   // (a tiled GPU does the scene's pixels only when they are asked for: that is the scene's time)
        if (resolve && blitChecks > 0) { blitChecks--; if (depthTex != 0 && GL.glGetError() != GL.GL_NO_ERROR) depthFailed = true }
        GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND)
        GL.glDisable(GL.GL_SCISSOR_TEST); GL.glColorMask(true, true, true, true); GL.glClearColor(0f, 0f, 0f, 1f)
        if (errorChecks > 0) errorChecks--

        val skip = idleSkip(pp)
        val t = pp.tune
        if (bloomDownProg != 0 && bloomTex.isNotEmpty() && t.bloom > 0.01f) { timer?.mark(FrameReport.Pass.BLOOM); bloomPass(pp.bloomThreshold); timer?.mark(FrameReport.Pass.FINAL) }
        val useAo = ssaoProg != 0 && aoTex[0] != 0 && depthTex != 0 && t.ao > 0.01f
        if (useAo && !skip) ssaoPass(pp)
        timer?.mark(FrameReport.Pass.SHAFTS)
        val glassCount = panels(glass); val rootW = glass?.rootWidthDp ?: 1f; val rootH = glass?.rootHeightDp ?: 1f
        var shadowed = false; for (i in 0 until glassCount) if (glassParam[i * 4 + 2] > .5f) shadowed = true
        val nothingOver = plainProg != 0 && !useAo && plain(e, pp, if (split) 0 else glassCount)   // (in two passes the panels are the second one's)
        val prepassed = depthPrepass(pp, skip, nothingOver)
        timer?.mark(FrameReport.Pass.FINAL)

        if (split) { GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, gradeFbo); GL.glViewport(0, 0, w, h) } else { GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glViewport(0, 0, sw, sh) }
        anew()

        inPicture = if (prepassed) prepassTex else resolveTex; inAo = if (useAo) aoTex[1] else resolveTex; inShadow = pp.shadowTex0
        tex(0, inPicture)
        tex(5, resolveTex)
        if (glassCount > 0) {
            GL.glActiveTexture(GL.GL_TEXTURE5)
            GL.glBindTexture(GL.GL_TEXTURE_2D, resolveTex)
            // (a still screen: the blur's mip chain may be a frame old. And in a run the only panel is the small button in the corner: for it the whole picture went through a dozen little passes in every frame. Its
            // glass is blurred, dark and more than half transparent: every fourth frame is enough, 8.5.0)
            if (!skip && (shadowed || !backKnown || (backTick++ and 3) == 0)) { GL.glGenerateMipmap(GL.GL_TEXTURE_2D); backKnown = true }
        } else backKnown = false
        if (haze > .001f && (inPicture != resolveTex || glassCount == 0 || skip)) { GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, inPicture); GL.glGenerateMipmap(GL.GL_TEXTURE_2D) }
        GL.glActiveTexture(GL.GL_TEXTURE0)
        fun uniforms(p: Int) {
            fun loc(n: String): Int = loc(p, n)
            GL.glUseProgram(p)
            GL.glUniform1i(loc("tDiffuse"), 0)
            GL.glUniform1i(loc("uBackdrop"), 5)
            // Same rule as in the lit shader: the shadow sampler must never sit on unit 0 beside a sampler2D.
            GL.glUniform1i(loc("uShadowC0"), 4)
            val full = f.rank >= 1
            if (full && bloomTex.isNotEmpty()) { tex(3, bloomTex[0]); GL.glUniform1i(loc("uBloom"), 3) }
            val depthFx = f.needsDepth && depthTex != 0
            if (depthFx) {
                tex(1, depthTex); GL.glUniform1i(loc("uDepth"), 1)
                tex(2, inAo); GL.glUniform1i(loc("uAO"), 2)
            }
            if (depthFx && f.shadows && pp.shadowTex0 != 0) {
                tex(4, pp.shadowTex0); GL.glUniform1i(loc("uShadowC0"), 4)
                GL.glUniformMatrix4fv(loc("uLightVP0"), 1, false, pp.lightVp0, 0)
            }
            GL.glActiveTexture(GL.GL_TEXTURE0)
            GL.glUniform1f(loc("uSrcSrgb"), if (prepassed || linear) 0f else 1f)
            GL.glUniform1f(loc("uHaze"), haze); GL.glUniform1f(loc("uSharpen"), pp.sharpen); GL.glUniform1f(loc("uVig"), pp.corners)
            GL.glUniform1f(loc("blur"), e.blur.toFloat()); GL.glUniform1f(loc("glitch"), e.glitch.toFloat()); GL.glUniform1f(loc("uBoostFx"), e.boostFx.toFloat())
            GL.glUniform1f(loc("frost"), e.frost.toFloat()); GL.glUniform1f(loc("lens"), e.lens.toFloat())
            GL.glUniform1f(loc("wave"), e.wave.toFloat()); GL.glUniform1f(loc("waveT"), e.waveT.toFloat()); GL.glUniform3f(loc("waveAt"), e.waveAt[0], e.waveAt[1], e.waveAt[2])
            GL.glUniform1f(loc("warp"), e.warp.toFloat()); GL.glUniform1f(loc("flash"), e.flash.toFloat())
            GL.glUniform1f(loc("hue"), e.hue.toFloat()); GL.glUniform1f(loc("time"), e.time.toFloat())
            GL.glUniform4f(loc("hole"), e.hole[0], e.hole[1], e.hole[2], e.hole[3]); GL.glUniform4f(loc("holeOwn"), e.holeOwn[0], e.holeOwn[1], e.holeOwn[2], e.holeOwn[3])
            GL.glUniform4f(loc("gate"), e.gate[0], e.gate[1], e.gate[2], e.gate[3]); GL.glUniform1f(loc("gateSx"), e.gateSx)
            GL.glUniform1fv(loc("reach"), e.reach.size, e.reach, 0)
            GL.glUniform2f(loc("resolution"), w.toFloat(), h.toFloat())
            GL.glUniform2f(loc("uRootDp"), rootW, rootH)
            GL.glUniform1f(loc("uGlassCount"), glassCount.toFloat())
            GL.glUniform4fv(loc("uGlassRect"), 2, glassRect, 0)
            GL.glUniform4fv(loc("uGlassParam"), 2, glassParam, 0)
            if (full) {
                GL.glUniform1f(loc("uTone"), if (f.tonemap) t.tone.coerceIn(0f, 1f) else 0f)
                GL.glUniform1f(loc("uExposure"), f.exposure * pp.exposureScale)
                GL.glUniform1f(loc("uBloomK"), if (bloomTex.isNotEmpty() && t.bloom > 0.01f) f.bloomStrength * t.bloom * pp.bloomScale * bloomLift else 0f)
                GL.glUniform3f(loc("uGradeLow"), pp.gradeLow[0], pp.gradeLow[1], pp.gradeLow[2])
                GL.glUniform3f(loc("uGradeHigh"), pp.gradeHigh[0], pp.gradeHigh[1], pp.gradeHigh[2])
                GL.glUniform1f(loc("uGradeSat"), pp.gradeSat)
                GL.glUniform1f(loc("uGrain"), f.grain)
                GL.glUniform1f(loc("uChroma"), f.chroma)
            }
            if (depthFx) {
                GL.glUniform2f(loc("uNF"), pp.near, pp.far)
                GL.glUniform2f(loc("uTanAspect"), pp.tanHalf * pp.aspect, pp.tanHalf)
                GL.glUniformMatrix4fv(loc("uInvVP"), 1, false, pp.invVp, 0)
                GL.glUniformMatrix4fv(loc("uVP"), 1, false, pp.vp, 0)
                GL.glUniform3f(loc("uCamPos"), pp.camX, pp.camY, pp.camZ)
                GL.glUniform1f(loc("uBase"), pp.base)
                GL.glUniform3f(loc("uMoonDir"), pp.moonDir[0], pp.moonDir[1], pp.moonDir[2])
                GL.glUniform3f(loc("uMoonCol"), pp.moonCol[0], pp.moonCol[1], pp.moonCol[2])
                GL.glUniform1f(loc("uAoK"), if (useAo) (f.ssaoStrength * t.ao).coerceAtMost(1f) else 0f)
                GL.glUniform1f(loc("uShaftSteps"), if (!prepassed && !laid && f.shafts && (!f.shadows || pp.shadowTex0 != 0) && t.shafts > 0.01f) minOf(f.shaftSteps, 20).toFloat() else 0f)
                GL.glUniform1f(loc("uShaftLow"), if (laid) 1f else 0f); if (laid) { beamsFor(p); GL.glActiveTexture(GL.GL_TEXTURE0) }
                GL.glUniform1f(loc("uShaftMax"), f.shaftMax)
                GL.glUniform1f(loc("uFogDens"), f.fogDensity * t.shafts * pp.shaftScale); GL.glUniform1f(loc("uShaftCave"), pp.cave)
                GL.glUniform1f(loc("uDofK"), if (!prepassed) dofOf(pp) else 0f); if (woven) GL.glUniform1f(loc("uStir"), pp.stir)
                GL.glUniform1f(loc("uFocus"), f.focus)
                GL.glUniform1f(loc("uMotion"), motionOf(pp))
            }
        }
        val dofHere = !prepassed && !woven && dofOf(pp) > 0f
        val beamsHere = !prepassed && !laid && f.shafts && t.shafts > .01f
        val simple = nothingOver && !dofHere && !beamsHere
        timer?.let { if (it.measuring) it.plain(simple, if (simple) 0 else whyFull(e, pp, glassCount, useAo || dofHere || beamsHere)) }
        drawnW = rootW; drawnH = rootH
        if (split) {
            uniforms(if (simple) plainProg else program)
            GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
            // And now to the screen: enlarged, with the panels (one with a shadow reaches far out of its rectangle: then the program with the panels does it all).
            timer?.mark(FrameReport.Pass.UP)
            if (woven) weaveIn(pp)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glViewport(0, 0, sw, sh); anew()
            drawn = if (shadowed) upGlass else upProg; drawnPanels = if (shadowed) 0 else glassCount
            tex(0, finished)
            if (glassCount > 0) { uniforms(upGlass); enlargingOf(upGlass) }
            GL.glUseProgram(upProg); enlargingOf(upProg); GL.glUniform1f(loc(upProg, "time"), e.time.toFloat()); GL.glUniform1f(loc(upProg, "uGrain"), if (f.rank >= 1) f.grain else 0f)
            GL.glUseProgram(drawn)
        } else {
            drawn = if (simple) plainProg else program; drawnPanels = if (simple) glassCount else 0
            if (drawnPanels > 0) uniforms(program)   // (for the panels, afterwards)
            uniforms(drawn)
        }
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        if (drawnPanels > 0) panelsOver()
        whole = true; over(pp.dt); if (woven) turnOver()
        GL.glEnable(GL.GL_DEPTH_TEST)
    }
}
