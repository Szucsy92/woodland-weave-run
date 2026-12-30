/*
 * Woodland Weave Run - gl/Weaver.kt
 * The picture is woven of the last ones (8.9.0). Every frame is drawn small, as before, but each a little beside the last one (less than a point of it); the pass before the last (Shaders.weaveFs) lays what it shows
 * onto the picture so far, at the screen's own size. A phone that draws a quarter of the screen's points in a frame has drawn all of them after a few, and the eye sees edges, twigs and bark as fine as if every
 * frame had been a full one. For that it must be known where everything was in the last picture: here, by how the eye has moved, and for his own orb, which goes along with the eye, by itself.
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL
import android.opengl.Matrix
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

internal class Weaver {
    private var n = 0
    private val turn = FloatArray(16); private val flat = FloatArray(16); private val back = FloatArray(16); private val then = FloatArray(16); private val moved = FloatArray(16)
    private val lastTurn = FloatArray(16); private val lastLens = FloatArray(16); private var lastX = 0.0; private var lastY = 0.0; private var lastZ = 0.0
    /** Has there been a last picture? */
    private var known = false
    private var hadOwn = false; private val own = FloatArray(3)

    /** A new surface, or something else than the world was on the screen: there is no last picture. */
    fun forget() { known = false; hadOwn = false }

    /**
     * How far this frame's points lie beside their places, -.5 to .5 of one ([PostParams.besideX]): the steps of the plastic number, which fill the square evenly however many of the last ones are looked at. It goes
     * into [lens], a copy of the plain [proj]. [on] false: nowhere (the pictures are not woven here).
     */
    fun shift(pp: PostParams, proj: FloatArray, lens: FloatArray, w: Int, h: Int, on: Boolean) {
        System.arraycopy(proj, 0, lens, 0, 16)
        if (!on) { pp.besideX = 0f; pp.besideY = 0f; pp.stir = 0f; return }
        n = (n + 1) and 0xFFFF; pp.besideX = (n * 0.7548776662466927 % 1.0 - .5).toFloat(); pp.besideY = (n * 0.5698402909980532 % 1.0 - .5).toFloat(); pp.stir = (n * 0.6180339887498949 % 1.0).toFloat()
        lens[8] -= 2f * pp.besideX / w; lens[9] -= 2f * pp.besideY / h
    }

    /**
     * Where a thing of this picture was in the last one ([PostParams.again]): seen from the eye at [x], [y], [z], that looks as [view] says through [proj] (without the shift). It is worked out relative to the eye: in
     * the world's own numbers the last digits get lost, and near things would tremble. [cut]: the last picture was another one; it is found out here too, by a leap no eye makes in [dt] seconds.
     */
    fun place(pp: PostParams, view: FloatArray, proj: FloatArray, x: Double, y: Double, z: Double, dt: Double, cut: Boolean) {
        System.arraycopy(view, 0, turn, 0, 16); turn[12] = 0f; turn[13] = 0f; turn[14] = 0f
        Matrix.multiplyMM(flat, 0, proj, 0, turn, 0); Matrix.invertM(back, 0, flat, 0)
        val gx = x - lastX; val gy = y - lastY; val gz = z - lastZ; val way = sqrt(gx * gx + gy * gy + gz * gz)
        val same = turn[2] * lastTurn[2] + turn[6] * lastTurn[6] + turn[10] * lastTurn[10]   // (how the two looks go together: 1: the same)
        pp.other = cut || !known || way > max(4.0, dt * 150) || same < .72f || abs(proj[5] - lastLens[5]) > .25f * lastLens[5]
        System.arraycopy(back, 0, pp.back, 0, 16)
        if (pp.other) { hadOwn = false; Matrix.setIdentityM(pp.again, 0) }
        else {
            System.arraycopy(lastTurn, 0, moved, 0, 16); for (i in 0..2) moved[12 + i] = (lastTurn[i] * gx + lastTurn[4 + i] * gy + lastTurn[8 + i] * gz).toFloat()
            Matrix.multiplyMM(then, 0, lastLens, 0, moved, 0); Matrix.multiplyMM(pp.again, 0, then, 0, back, 0); Matrix.multiplyMM(pp.then, 0, lastLens, 0, lastTurn, 0)
        }
        System.arraycopy(turn, 0, lastTurn, 0, 16); System.arraycopy(proj, 0, lastLens, 0, 16); lastX = x; lastY = y; lastZ = z; known = true
    }

    /** His own orb of [r] metres round, [x], [y], [z] from the eye of this picture ([place] comes first); [r] 0: he is not seen. */
    fun orb(pp: PostParams, x: Double, y: Double, z: Double, r: Double) {
        val w = (flat[3] * x + flat[7] * y + flat[11] * z).toFloat() + flat[15]
        if (r <= 0 || w < .05f) { pp.own.fill(0f); pp.ownWas.fill(0f); hadOwn = false; return }
        val u = ((flat[0] * x + flat[4] * y + flat[8] * z).toFloat() / w) * .5f + .5f; val v = ((flat[1] * x + flat[5] * y + flat[9] * z).toFloat() / w) * .5f + .5f; val wide = (r * lastLens[5]).toFloat() / w * .5f
        pp.own[0] = u; pp.own[1] = v; pp.own[2] = wide; pp.own[3] = OWN_WAY
        if (hadOwn) { pp.ownWas[0] = own[0]; pp.ownWas[1] = own[1]; pp.ownWas[2] = own[2] / wide } else { pp.ownWas[0] = u; pp.ownWas[1] = v; pp.ownWas[2] = 1f }
        own[0] = u; own[1] = v; own[2] = wide; hadOwn = true
    }

    private companion object {
        /** So much of his orb goes its own way all the same (what lives in it). */
        const val OWN_WAY = .15f
    }
}

/**
 * What is not where the depth says (8.9.0): sparks, snow, orbs, the rush of the air. Nothing of them is written into the depth, so the weaving would carry them along with what is behind them. Where the pictures are
 * woven, the scene's alpha says what a point is: 0: it is where the depth says (the clear leaves it, and everything solid writes it); above 0: so much of it goes its own way, and is shown as this frame alone has it
 * (what is drawn with [blend]); a little below 0 ([TREE]): a tree, which sways; more below 0: the picture of a tree or a fern far off, which is drawn nearer than it is, by that part of its way to the eye
 * (Shaders, vPull).
 */
internal object Stray {
    /** The alpha of a tree that stands where the depth says: it sways ([PostParams.wind]). */
    const val TREE = -0.0025f
    /** The scene is being drawn, for the weaving. */
    var on = false; private set
    fun begin(woven: Boolean) { on = woven }
    fun end() { on = false }
    /** How what comes is laid over what is there ([from], [to]), and how much of it goes its own way ([k], 0..1; 0: the alpha stays as it is). */
    fun blend(from: Int, to: Int, k: Float = 0f) {
        if (!on) { GL.glBlendFunc(from, to); return }
        if (k > 0f) GL.glBlendColor(0f, 0f, 0f, k); GL.glBlendFuncSeparate(from, to, if (k > 0f) GL.GL_CONSTANT_ALPHA else GL.GL_ZERO, GL.GL_ONE)
    }
}
