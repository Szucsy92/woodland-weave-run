/*
 * Woodland Weave Run - gl/TreeCards.kt
 * The trees farther off, each as one picture (8.8.0). From some thirty metres on a tree used to be a coarser one, with fewer and larger boughs: it was seen to fill up as one came nearer, and it still was half of all
 * the faces of the frame. Now the whole tree as it is near by, with every bough and root, is painted once (twelve kinds, [SIDES] sides of each), from just so far off as it takes the place of the real one, and
 * a far tree is that picture on a card of ten faces that turns with the eye. It always shows one and the same side, so there is nothing about it that could change; and when one comes near, the real tree is put there turned
 * just so that this side of it is seen ([turn]): the one goes over into the other and nothing moves. What is painted is no light: how bright and of what hue each spot of it is, which way it faces, how much light gets there. So the card is lit where it
 * stands, by the hour and the land it is in, as the real tree is (Shaders.CARD_FS).
 * It is painted by the phone itself, from the meshes and pictures of the look that is on: both looks have it, nothing has to be kept in step, no file is needed.
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*

class TreeCards {
    companion object {
        /** How many sides of a tree are painted. (More of them would only be more kinds of trees: each tree shows one.) */
        const val SIDES = 4
        const val KINDS = 3 * TreeStand.SHAPES
        /** Numbers of a tree in the buffer: where it stands and how it is turned (for its shade: CourseShaders.TREE_SHADE_VS); its girth, stem, breadth and height; which kind, which side of it, its lean. */
        const val FLOATS = 12
        /** So high up in the tree's own measure is the ground, and so high the eye that paints it. */
        const val GROUND = 1.1f; const val EYE = 3.9f
        /** The lowest thing on a card: the roots before the stem reach down below the ground line of the card itself. */
        const val FOOT = .45f
        /** So many times finer than the card it is painted, each way. */
        private const val FINE = 3
        /** A leaf is painted so much darker than it is: about as dark as it is in the end, beside the bark. */
        const val LEAF = .3f
        /** Empty columns and rows round every picture, so that in its smaller sizes no neighbour shows. */
        const val RIM = 6f
        const val MOST = 512

        /** Which side of itself the tree at (x, z) shows from afar: always the same. */
        fun side(x: Double, z: Double) = floor(com.woodlandweave.run.sim.hash(floor(x).toInt(), floor(z).toInt(), 316) * SIDES).toInt().coerceIn(0, SIDES - 1)
        private fun len(m: FloatArray, o: Int) = sqrt(m[o] * m[o] + m[o + 1] * m[o + 1] + m[o + 2] * m[o + 2])
        /** What the card needs to know of a tree that stands as [m] says (gl/TreeStand.kt: its body's matrix at [at], its crown's at [at] + 32). */
        fun put(b: FloatBuffer, m: FloatArray, at: Int, species: Int, shape: Int, side: Int) {
            val c = at + 32; val high = len(m, c + 4); val a = side * 2 * PI / SIDES   // (no stem is quite round: it is as thick as it is from this side)
            b.put(m[c + 12]).put(m[c + 13]).put(m[c + 14]).put(atan2(m[c + 8], m[c + 10]))
            b.put((hypot(len(m, at) * cos(a), len(m, at + 8) * sin(a)) / TreeStand.GIRTH[species]).toFloat()).put(len(m, at + 4)).put(len(m, c)).put(high)
            b.put((species * TreeStand.SHAPES + shape).toFloat()).put(side.toFloat()).put(m[c + 4] / high).put(m[c + 6] / high)
        }
        /** The tree that stands as [m] says turned about its own axis until the eye, which is ([dx], [dz]) from it, sees its [side]: into [to] (its body at 0, its crown at 32; what is between them stays). */
        fun turn(to: FloatArray, m: FloatArray, dx: Double, dz: Double, side: Int) {
            m.copyInto(to); val by = atan2(dx, dz) - side * 2 * PI / SIDES - atan2(m[40].toDouble(), m[42].toDouble()); val c = cos(by).toFloat(); val s = sin(by).toFloat()
            for (o in intArrayOf(0, 32)) { val l = len(m, o + 4); val ux = m[o + 4] / l; val uy = m[o + 5] / l; val uz = m[o + 6] / l
                for (k in intArrayOf(o, o + 8)) { val x = m[k]; val y = m[k + 1]; val z = m[k + 2]; to[k] = x * c + (uy * z - uz * y) * s; to[k + 1] = y * c + (uz * x - ux * z) * s; to[k + 2] = z * c + (ux * y - uy * x) * s } }
        }

        /**
         * What a card has to cover, for a tree of these [parts] painted from [dist] m: half the breadth of its foot, how high that goes, half the breadth of the rest, and its top (all on the card, in the tree's
         * own measure). Below the crown there is only the stem: a card as wide as the crown down to the ground would be mostly air, and air on a card costs as much as leaves.
         */
        fun outline(parts: List<Pair<MeshData, Double>>, dist: Double, eye: Double = EYE.toDouble()): FloatArray {
            var foot = 0.0; var wide = 0.0; var top = 0.0; var from = 1e9
            for (pass in 0..1) for ((m, girth) in parts) {
                val x = DoubleArray(m.vertexCount); val y = DoubleArray(m.vertexCount)
                for (v in 0 until SIDES) {
                    val a = v * 2 * PI / SIDES; val fx = sin(a); val fz = cos(a)
                    for (i in x.indices) { val px = m.pos[i * 3] * girth; val py = m.pos[i * 3 + 1].toDouble(); val pz = m.pos[i * 3 + 2] * girth; val w = 1 - (px * fx + pz * fz) / dist; x[i] = abs((px * fz - pz * fx) / w); y[i] = eye + (py - eye) / w
                        if (pass == 0) { wide = max(wide, x[i]); top = max(top, y[i]); if (y[i] < 3.4) foot = max(foot, x[i]) } }
                    if (pass == 1) for (t in 0 until m.idx.size / 3) for (e in 0..2) { val p = m.idx[t * 3 + e].toInt() and 0xffff; val q = m.idx[t * 3 + (e + 1) % 3].toInt() and 0xffff
                        if (x[q] > foot) from = min(from, if (x[p] >= foot) y[q] else y[q] + (y[p] - y[q]) * (x[q] - foot) / (x[q] - x[p])) }
                }
                if (pass == 0) continue
            }
            return floatArrayOf((foot * 1.04 + .06).toFloat(), min(from, top - 3).toFloat() - .1f, (wide * 1.02 + .05).toFloat(), top.toFloat() + .1f)
        }

        /** How the texture that is bound is read: with its smaller sizes, or point by point. */
        fun plain(mips: Boolean) {
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, if (mips) GL.GL_LINEAR_MIPMAP_LINEAR else GL.GL_NEAREST); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, if (mips) GL.GL_LINEAR else GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        }

        /** The corners of a card: which side (-1, 0, 1), which row (0..4: the foot, the end of the stem alone, the same as wide as the crown, a little higher, the top). */
        val CORNERS = floatArrayOf(-1f, 0f, 1f, 0f, -1f, 1f, 1f, 1f, -1f, 2f, 0f, 2f, 1f, 2f, -1f, 3f, 0f, 3f, 1f, 3f, -1f, 4f, 0f, 4f, 1f, 4f)
        /** Its faces: from the crown on a middle line keeps the stem where it is, for the stem and the crown of a tree are not stretched alike. */
        val FACES = shortArrayOf(0, 1, 2, 2, 1, 3, 4, 5, 7, 7, 5, 8, 5, 6, 8, 8, 6, 9, 7, 8, 10, 10, 8, 11, 8, 9, 11, 11, 9, 12)
    }

    private var bakeP = 0; private var shrinkP = 0; private val at = HashMap<Int, HashMap<String, Int>>()
    private fun loc(p: Int, n: String) = at.getOrPut(p) { HashMap() }.getOrPut(n) { GL.glGetUniformLocation(p, n) }
    /** The painted trees: [pic]: their own brightness and hue and where they are; [form]: which way each spot faces, how much light gets there, whether it is a leaf. */
    val tex = IntArray(2)
    val forms = FloatArray(KINDS * 4)
    /** From so far off (m) they are painted; 0: there are none. */
    var from = 0f; private set
    var cellW = 0; private set; var cellH = 0; private set
    val ready get() = from > 0f
    /** The programs that paint them and bring them to their size, and a mesh of nothing for the second (0: not made yet). */
    val painter get() = bakeP; val shrinker get() = shrinkP; val nothing get() = emptyVao
    private var vao = 0; private val buf = IntArray(3); private var emptyVao = 0

    /** A new surface: nothing of the old one is there any more. */
    fun lost() { bakeP = 0; shrinkP = 0; at.clear(); tex.fill(0); from = 0f; vao = 0; emptyVao = 0; work = null }

    /** The card's mesh with room for so many trees of the frame; [bind]: the attributes of the trees from byte [o] of the buffer that is bound. */
    fun bindTrees(o: Int) { for (k in 0..2) GL.glVertexAttribPointer(1 + k, 4, GL.GL_FLOAT, false, FLOATS * 4, o + k * 16) }
    /** A card's corners and faces on the GPU, in a vertex array of its own: [vao]; the trees' attributes are switched on and still to be pointed at a buffer. */
    fun mesh(vao: Int) {
        if (buf[0] == 0 || this.vao == 0) { GL.glGenBuffers(3, buf, 0); val c = GlUtil.floatBuffer(CORNERS.size); c.put(CORNERS).position(0); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[0]); GL.glBufferData(GL.GL_ARRAY_BUFFER, CORNERS.size * 4, c, GL.GL_STATIC_DRAW)
            GL.glBindVertexArray(0); val f = ByteBuffer.allocateDirect(FACES.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer(); f.put(FACES).position(0); GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buf[1]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, FACES.size * 2, f, GL.GL_STATIC_DRAW); GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, 0) }
        GL.glBindVertexArray(vao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[0]); GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 8, 0); GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buf[1])
        for (k in 1..3) { GL.glEnableVertexAttribArray(k); GL.glVertexAttribDivisor(k, 1) }
    }

    /** Draws the [n] trees of [b] with the program that is in use. */
    fun draw(b: FloatBuffer, n: Int) {
        if (n == 0) return
        if (vao == 0) { val id = IntArray(1); GL.glGenVertexArrays(1, id, 0); mesh(id[0]); vao = id[0]; GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[2]); bindTrees(0) }
        GL.glBindVertexArray(vao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[2]); b.position(0); b.limit(n * FLOATS); GL.glBufferData(GL.GL_ARRAY_BUFFER, n * FLOATS * 4, b, GL.GL_STREAM_DRAW); b.limit(b.capacity())
        GL.glDrawElementsInstanced(GL.GL_TRIANGLES, FACES.size, GL.GL_UNSIGNED_SHORT, 0, n); GL.glBindVertexArray(0)
    }

    /** The painting that is under way: aside, one kind after the other, while the one before it is still in use. */
    private class Work(val dist: Float, val cw: Int, val ch: Int) { val tex = IntArray(2); val big = IntArray(2); val fbo = IntArray(2); val depth = IntArray(1); val forms = FloatArray(KINDS * 4); var next = 0 }
    private var work: Work? = null
    /** Is one under way? */
    val busy get() = work != null

    /** Begins to paint them anew. [dist]: from how far off (m); [high]: how many points a picture has from the foot to the top. False: this phone cannot (then every tree stays whole). */
    fun begin(dist: Float, high: Int): Boolean {
        drop(); if (bakeP == 0) bakeP = GlUtil.programOrNull(Shaders.PAINT_VS, Shaders.PAINT_FS); if (shrinkP == 0) shrinkP = GlUtil.programOrNull(Shaders.PORTAL_SKY_VS, Shaders.SHRINK_FS); if (bakeP == 0 || shrinkP == 0) return false
        val w = Work(dist, high * 3 / 4, high); val both = intArrayOf(GL.GL_COLOR_ATTACHMENT0, GL.GL_COLOR_ATTACHMENT1); val bw = w.cw * FINE * SIDES; val bh = w.ch * FINE; var ok = true
        GL.glGenTextures(2, w.tex, 0); GL.glGenTextures(2, w.big, 0); GL.glGenFramebuffers(2, w.fbo, 0); GL.glGenRenderbuffers(1, w.depth, 0); GL.glActiveTexture(GL.GL_TEXTURE0)
        for (k in 0..1) { GL.glBindTexture(GL.GL_TEXTURE_2D, w.tex[k]); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, w.cw * SIDES, w.ch * KINDS, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null); plain(false)
            GL.glBindTexture(GL.GL_TEXTURE_2D, w.big[k]); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, bw, bh, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null); plain(false) }
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, w.depth[0]); GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT24, bw, bh)
        for (f in 0..1) { GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, w.fbo[f]); val to = if (f == 0) w.big else w.tex; for (k in 0..1) GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, both[k], GL.GL_TEXTURE_2D, to[k], 0)
            if (f == 0) GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, w.depth[0]); GL.glDrawBuffers(2, both, 0); ok = ok && GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glBindTexture(GL.GL_TEXTURE_2D, 0); work = w; if (!ok) drop(); return ok
    }
    /** The painting under way is given up. */
    fun drop() { val w = work ?: return; work = null; if (w.tex[0] != 0) GL.glDeleteTextures(2, w.tex, 0); leave(w) }
    private fun leave(w: Work) { GL.glDeleteFramebuffers(2, w.fbo, 0); GL.glDeleteTextures(2, w.big, 0); GL.glDeleteRenderbuffers(1, w.depth, 0) }

    /**
     * Paints the next kind of tree; after the last of them they all take the place of those before. [outline]: what its card has to cover ([outline]); [parts] draws it with the program it is given: the bark (0), the
     * clumps of leaves (1), the boughs (2, the life-like look only), each after its pictures are bound. What is drawn into afterwards has to be bound anew.
     */
    fun step(outline: (Int) -> FloatArray, parts: (Int, Int) -> Unit) {
        val w = work ?: return; val k = w.next++; val o = k * 4; outline(k).copyInto(w.forms, o); val cw = w.cw; val ch = w.ch; val bw = cw * FINE * SIDES; val bh = ch * FINE
        GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST); GL.glColorMask(true, true, true, true); GL.glClearColor(0f, 0f, 0f, 0f); if (emptyVao == 0) { val id = IntArray(1); GL.glGenVertexArrays(1, id, 0); emptyVao = id[0] }
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, w.fbo[0]); GL.glEnable(GL.GL_DEPTH_TEST); GL.glDepthMask(true); GL.glDepthFunc(GL.GL_LESS); GL.glViewport(0, 0, bw, bh); GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
            // from metres on the card to its place in the picture: the rim left free all round
            val wide = w.forms[o + 2]; val top = w.forms[o + 3]; val sx = (1 - 2 * RIM / cw) / wide; val sy = (1 - 2 * RIM / ch) * 2 / (top - FOOT); GL.glUseProgram(bakeP); GL.glUniform4f(loc(bakeP, "uPlace"), sx, sy, -(FOOT + top) / 2 * sy, w.dist)
            for (part in 0..2) for (v in 0 until SIDES) { val a = v * 2 * PI / SIDES; GL.glViewport(v * cw * FINE, 0, cw * FINE, bh)
                GL.glUniform4f(loc(bakeP, "uFrom"), sin(a).toFloat(), cos(a).toFloat(), EYE, if (part == 0) TreeStand.GIRTH[k / TreeStand.SHAPES].toFloat() else 1f); GL.glUniform1i(loc(bakeP, "uPart"), part); parts(k, part) }
            // and down to its own size: every point of it out of nine, what is not there does not count
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, w.fbo[1]); GL.glDisable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_CULL_FACE); GL.glViewport(0, k * ch, SIDES * cw, ch); GL.glUseProgram(shrinkP)
            GL.glUniform1i(loc(shrinkP, "uPic"), 0); GL.glUniform1i(loc(shrinkP, "uForm"), 1); GL.glUniform2f(loc(shrinkP, "uAt"), 0f, (k * ch).toFloat()); for (t in 0..1) { GL.glActiveTexture(GL.GL_TEXTURE0 + t); GL.glBindTexture(GL.GL_TEXTURE_2D, w.big[t]) }
            GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindVertexArray(emptyVao); GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3); GL.glBindVertexArray(0)
        GL.glActiveTexture(GL.GL_TEXTURE1); GL.glBindTexture(GL.GL_TEXTURE_2D, 0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); GL.glEnable(GL.GL_DEPTH_TEST)
        if (w.next == KINDS) {
            for (t in w.tex) { GL.glBindTexture(GL.GL_TEXTURE_2D, t); GL.glGenerateMipmap(GL.GL_TEXTURE_2D); plain(true) }
            if (tex[0] != 0) GL.glDeleteTextures(2, tex, 0); w.tex.copyInto(tex); w.forms.copyInto(forms); from = w.dist; cellW = cw; cellH = ch; work = null; leave(w)
        }
        GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
    }
}
