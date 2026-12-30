/*
 * Woodland Weave Run - gl/Undergrowth.kt
 * What grows on the floor of the woods (8.6.0, the life-like look): ferns, grass, young trees and toadstools round the runner, and the leaves that lie there (8.7.0). Every place has its own for good (it comes from the place's
 * numbers), and nothing of them is in anyone's way: they are only seen. Each kind is one mesh and one draw.
 * Far off, where they are a few points high, they come out of the air, each in a moment as it comes near enough (8.8.1; until then the farthest of them all stood there in dots, by how far off they were). A fern has
 * seventy-two faces near by; from [NEAR_FERN] on it is its own picture on a card of two, always the same side of it, and the real one is put there turned as the card showed it, like the trees (gl/TreeCards.kt).
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.sim.Footing
import com.woodlandweave.run.sim.groundHeight
import com.woodlandweave.run.sim.hash
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import android.opengl.GLES30 as GL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*

class Undergrowth {
    companion object {
        const val FERN = 0; const val GRASS = 1; const val YOUNG = 2; const val TOADSTOOL = 3; const val LEAVES = 4; const val KINDS = 5; const val FERN_CARD = 5
        /** The side of a cell (m). */
        const val CELL = 4.0
        /** By how much the phone can take ([AutoTune.Step.lite]): how far off they are seen (m), how many of them there are, from how far off (m) a fern is a card (in the middle of [SWAP] m more). */
        val REACH = doubleArrayOf(34.0, 33.0, 32.0, 30.0, 28.0); val PART = doubleArrayOf(1.0, 1.0, 1.0, .9, .8); val NEAR_FERN = doubleArrayOf(12.0, 11.0, 10.0, 9.0, 8.0); const val SWAP = 2.5
        /** So much of [REACH] each kind is seen, and at how much of that it comes out of the air. */
        private val SEEN = doubleArrayOf(1.0, .92, 1.0, .62, .46); const val FADE = .88
        /** That takes so long (s), and a fern so long to become its card or the other way; and so far (m) to both sides of either place nothing changes, so nothing goes to and fro. */
        private const val COMES = .35; private const val TURNS = .2; private const val BACK = .35
        /** A painted fern: its picture's size, and from how high over the ground it is painted. */
        private const val CARD_W = 128; private const val CARD_H = 72; private const val EYE = 2.2
        private const val MOST = 900
        /** So many places in a cell are asked whether something grows there. */
        private const val TRIES = 22
        private fun key(i: Int, j: Int) = (i.toLong() shl 32) xor (j.toLong() and 0xffffffffL)

        // ---- the shapes ----
        private class Build { val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val uv = ArrayList<Float>(); val idx = ArrayList<Short>()
            fun v(x: Double, y: Double, z: Double, nx: Double, ny: Double, nz: Double, light: Double, u: Double, w: Double): Int { val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6); pos += x.toFloat(); pos += y.toFloat(); pos += z.toFloat(); for (q in doubleArrayOf(nx, ny, nz)) nor += (q / l * light).toFloat(); uv += u.toFloat(); uv += w.toFloat(); return pos.size / 3 - 1 }
            fun quad(a: Int, b: Int, c: Int, d: Int) { for (k in intArrayOf(a, b, c, b, d, c)) idx += k.toShort() }
            fun mesh() = MeshData(pos.toFloatArray(), uv.toFloatArray(), idx.toShortArray()).also { nor.toFloatArray().copyInto(it.nor) } }

        /** A fern: fronds that rise from one foot and bow over (assets/real/undergrowth.png: the two strips on the left). */
        fun fern(): MeshData { val b = Build(); val n = 9
            for (i in 0 until n) { val a = i * 2.39996 + .3 * hash(i, 1, 71); val long = .92 + .36 * hash(i, 2, 71); val up = 1.05 + .35 * hash(i, 3, 71); val broad = .165 + .04 * hash(i, 4, 71); val col = if (hash(i, 5, 71) < .8) 0 else 1; val ca = cos(a); val sa = sin(a); var last = IntArray(2)
                for (r in 0..4) { val t = r / 4.0; val out = long * (t * .55 + t * t * .45); val y = up * (t * 1.05 - t * t * .62) * .72; val slope = up * (1.05 - 1.24 * t) * .72; val w = broad * (if (r == 0) .45 else 1.0)
                    val row = IntArray(2) { s -> val side = if (s == 0) -1.0 else 1.0; b.v(ca * out - sa * w * side, y - abs(side) * w * .18, sa * out + ca * w * side, -ca * slope * .5 - sa * side * .25, 1.0, -sa * slope * .5 + ca * side * .25, .42 + .58 * t.pow(.7), col * .25 + (if (s == 0) .006 else .244), .998 - .996 * t) }
                    if (r > 0) b.quad(last[0], last[1], row[0], row[1]); last = row } }
            return b.mesh() }

        /** The card of a fern: as broad and high as [form] says ([outline]). Its corners face up, as its fronds do. */
        fun card(form: FloatArray): MeshData { val b = Build(); val (w, y0, y1) = form.map { it.toDouble() }; val ru = 2.0 / CARD_W; val rv = 2.0 / CARD_H
            fun c(s: Int, t: Int) = b.v((s * 2 - 1) * w, if (t == 0) y0 else y1, 0.0, 0.0, 1.0, 0.0, 1.0, if (s == 0) ru else 1 - ru, if (t == 0) rv else 1 - rv)
            val p = c(0, 0); val q = c(1, 0); val r = c(0, 1); val s = c(1, 1); b.quad(p, q, r, s); return b.mesh() }
        /** How broad (half of it), how low and how high [m] is on the upright plane through its middle, seen from [dist] m on any of its painted sides. */
        fun outline(m: MeshData, dist: Double): FloatArray { var w = 0.0; var y0 = 1e9; var y1 = -1e9
            for (v in 0 until TreeCards.SIDES) { val a = v * 2 * PI / TreeCards.SIDES; for (i in 0 until m.vertexCount) { val x = m.pos[i * 3]; val z = m.pos[i * 3 + 2]; val k = 1 - (x * sin(a) + z * cos(a)) / dist; w = max(w, abs(x * cos(a) - z * sin(a)) / k); val y = EYE + (m.pos[i * 3 + 1] - EYE) / k; y0 = min(y0, y); y1 = max(y1, y) } }
            return floatArrayOf((w * 1.02).toFloat(), y0.toFloat() - .02f, y1.toFloat() + .02f) }

        /** [n] pictures that cross in the middle, standing; [x0]..[y1]: where the picture is in the atlas. */
        private fun crossed(n: Int, wide: Double, high: Double, x0: Double, y0: Double, x1: Double, y1: Double, lean: Double): MeshData { val b = Build()
            for (i in 0 until n) { val a = i * PI / n + .2; val ca = cos(a); val sa = sin(a); val q = if (i % 2 == 0) lean else -lean
                fun c(s: Int, t: Int): Int { val w = (s - .5) * wide; val o = if (t == 1) q else 0.0; return b.v(ca * w - sa * o, t * high, sa * w + ca * o, ca * w * .5, 1.0, sa * w * .5, if (t == 1) 1.0 else .45, if (s == 0) x0 else x1, if (t == 1) y0 else y1) }
                val p = c(0, 0); val r = c(1, 0); val s = c(0, 1); val u = c(1, 1); b.quad(p, r, s, u) }
            return b.mesh() }
        fun grass() = crossed(3, .95, .72, .502, .10, .998, .498, .10)
        fun young() = crossed(3, .80, 1.25, .502, .504, .748, .998, .08)
        fun toadstool() = crossed(2, .34, .34, .752, .502, .998, .748, .0)
        /** Fallen leaves: a handful that lie apart from each other, each a little raised on one side, of the four in the atlas (its lower right corner). */
        fun leaves(): MeshData { val b = Build()
            for (i in 0 until 9) { val a = i * 2.39996 + hash(i, 1, 73); val r = .12 + .52 * sqrt((i + .3) / 9.0); val x = cos(a) * r; val z = sin(a) * r; val s = .085 + .045 * hash(i, 2, 73); val t = hash(i, 3, 73) * 2 * PI; val pic = (hash(i, 4, 73) * 4).toInt().coerceIn(0, 3); val u = .75 + .125 * (pic % 2); val w = .75 + .125 * (pic / 2)
                val lift = .012 + .045 * hash(i, 5, 73); val light = .80 + .20 * hash(i, 6, 73)
                fun c(p: Int, q: Int): Int { val g = (p * 2 - 1) * s; val h = (q * 2 - 1) * s; return b.v(x + cos(t) * g - sin(t) * h, .010 + (if (p == 1) lift else 0.0) + (if (q == 1) lift * .5 else 0.0), z + sin(t) * g + cos(t) * h, -cos(t) * lift * 4 + sin(t) * lift * 2, 1.0, -sin(t) * lift * 4 - cos(t) * lift * 2, light, u + .002 + p * .121, w + .002 + q * .121) }
                val p = c(0, 0); val q = c(1, 0); val v = c(0, 1); val k = c(1, 1); b.quad(p, q, v, k) }
            return b.mesh() }
    }

    /** [away]: these ferns are so far off that they are cards; [mix]: how far they are on their way to it (0..1), [out]: how much of each plant is there already (below 0: nobody has asked yet). [shown]: when it was last looked at. */
    class Cell(val i: Int, val j: Int, val kind: IntArray, val m: FloatArray) { var seen = 0; var shown = -9; val away = BooleanArray(kind.size); val mix = FloatArray(kind.size) { -1f }; val out = FloatArray(kind.size) { -1f } }
    private val cells = HashMap<Long, Cell>(); private var tick = 0
    private var meshes = arrayOfNulls<Mesh>(KINDS + 1)
    private val bufs = Array(KINDS + 1) { ByteBuffer.allocateDirect(MOST * 64).order(ByteOrder.nativeOrder()).asFloatBuffer() }
    val counts = IntArray(KINDS + 1)
    /** So many plants are on their way right now, out of the air or over into a card. */
    var underway = 0; private set
    /** The painted fern (0: there is none yet, all of them are whole), and how far off (m) it was painted from. */
    var cardTex = 0; private set
    private var paintedFrom = 0.0; private val ferny by lazy { fern() }
    private val one = FloatArray(16); private val share = FloatArray(Wilds.LANDS)

    val made get() = meshes[FERN] != null
    fun create() { meshes = arrayOf(Mesh(ferny, MOST), Mesh(grass(), MOST), Mesh(young(), MOST), Mesh(toadstool(), MOST), Mesh(leaves(), MOST), null); cells.clear(); cardTex = 0; paintedFrom = 0.0 }
    /** A new surface: nothing of the old one is there any more. */
    fun lost() { meshes.fill(null); cardTex = 0; paintedFrom = 0.0 }

    /**
     * Paints the fern for a phone that takes so much, unless it is painted already: from all [TreeCards.SIDES] sides, three times as fine as its card, with the photograph [herbs] and the painter's program [paint]; [shrink] brings it
     * down to its size. What is drawn into afterwards has to be bound anew.
     */
    fun paint(lite: Int, herbs: Int, paint: Int, shrink: Int, tone: FloatArray, vao: Int) {
        val dist = NEAR_FERN[lite] + SWAP / 2; if (dist == paintedFrom || paint == 0 || shrink == 0 || herbs == 0) return
        paintedFrom = dist; val form = outline(ferny, dist); val sides = TreeCards.SIDES; val bw = CARD_W * 3; val bh = CARD_H * 3; val t = IntArray(2); val f = IntArray(2); val d = IntArray(1); GL.glGenTextures(2, t, 0); GL.glGenFramebuffers(2, f, 0); GL.glGenRenderbuffers(1, d, 0); GL.glActiveTexture(GL.GL_TEXTURE0)
        for (k in 0..1) { GL.glBindTexture(GL.GL_TEXTURE_2D, t[k]); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, (if (k == 0) bw else CARD_W) * sides, if (k == 0) bh else CARD_H, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null); TreeCards.plain(false)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, f[k]); GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, t[k], 0) }
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, d[0]); GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT24, bw * sides, bh); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, f[0]); GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, d[0])
        fun at(p: Int, n: String) = GL.glGetUniformLocation(p, n)
        GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST); GL.glDisable(GL.GL_CULL_FACE); GL.glColorMask(true, true, true, true); GL.glEnable(GL.GL_DEPTH_TEST); GL.glDepthMask(true); GL.glDepthFunc(GL.GL_LESS); GL.glViewport(0, 0, bw * sides, bh); GL.glClearColor(0f, 0f, 0f, 0f); GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        val sx = (1 - 4f / CARD_W) / form[0]; val sy = (1 - 4f / CARD_H) * 2 / (form[2] - form[1]); GL.glUseProgram(paint); GL.glUniform4f(at(paint, "uPlace"), sx, sy, -(form[1] + form[2]) / 2 * sy, dist.toFloat()); GL.glUniform1i(at(paint, "uPart"), 3); GL.glUniform1i(at(paint, "uTex"), 0); GL.glUniform2f(at(paint, "uCutTone"), tone[0], tone[1]); GL.glBindTexture(GL.GL_TEXTURE_2D, herbs)
        for (v in 0 until sides) { val a = v * 2 * PI / sides; GL.glViewport(v * bw, 0, bw, bh); GL.glUniform4f(at(paint, "uFrom"), sin(a).toFloat(), cos(a).toFloat(), EYE.toFloat(), 1f); meshes[FERN]?.drawOne(UNTURNED) }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, f[1]); GL.glDisable(GL.GL_DEPTH_TEST); GL.glViewport(0, 0, CARD_W * sides, CARD_H); GL.glUseProgram(shrink); GL.glUniform1i(at(shrink, "uPic"), 0); GL.glUniform1i(at(shrink, "uForm"), 0); GL.glUniform2f(at(shrink, "uAt"), 0f, 0f); GL.glBindTexture(GL.GL_TEXTURE_2D, t[0])
        GL.glBindVertexArray(vao); GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3); GL.glBindVertexArray(0); GL.glEnable(GL.GL_DEPTH_TEST); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, t[1]); GL.glGenerateMipmap(GL.GL_TEXTURE_2D); TreeCards.plain(true); GL.glBindTexture(GL.GL_TEXTURE_2D, 0); GL.glDeleteFramebuffers(2, f, 0); GL.glDeleteTextures(1, t, 0); GL.glDeleteRenderbuffers(1, d, 0)
        if (cardTex != 0) GL.glDeleteTextures(1, intArrayOf(cardTex), 0); cardTex = t[1]; meshes[FERN_CARD]?.release(); meshes[FERN_CARD] = Mesh(card(form), MOST)
    }
    private val UNTURNED = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
    /** Turns the plant at [o] in [m] so that the eye, ([dx], [dz]) from it, sees its painted side: upright and leaning with the ground as before ([grow]). */
    private fun turn(m: FloatArray, o: Int, dx: Double, dz: Double) {
        val a = side(m[o + 12].toDouble(), m[o + 14].toDouble()) * 2 * PI / TreeCards.SIDES - atan2(dx, dz); val c = cos(a).toFloat(); val s = sin(a).toFloat(); val size = m[o + 5]; val sx = -m[o + 4]; val sz = -m[o + 6]
        m[o] = c * size; m[o + 1] = sx * c + sz * s; m[o + 2] = s * size; m[o + 8] = -s * size; m[o + 9] = -sx * s + sz * c; m[o + 10] = c * size
    }
    private fun side(x: Double, z: Double) = floor(hash(floor(x * 8).toInt(), floor(z * 8).toInt(), 317) * TreeCards.SIDES).toInt().coerceIn(0, TreeCards.SIDES - 1)
    /** The world is another one, or the runner was set down somewhere else: what is known of the places may be wrong. */
    fun forget() = cells.clear()

    /** What grows in a cell. [stem]: is there a trunk or a stone within so many metres of a place? */
    fun grow(i: Int, j: Int, stem: (Double, Double, Double) -> Boolean): Cell {
        val kinds = IntArray(TRIES); val m = FloatArray(TRIES * 16); var n = 0
        Wilds.shares((i + .5) * CELL, (j + .5) * CELL, share)
        for (k in 0 until TRIES) {
            val x = (i + hash(i, j, 500 + k)) * CELL; val z = (j + hash(i, j, 540 + k)) * CELL; val r = hash(i, j, 580 + k); val s = hash(i, j, 620 + k)
            // it stands in patches: a hollow full of ferns, a glade of grass, and bare floor between them
            val patch = sin(x * .19 + sin(z * .13) * 1.9) * sin(z * .17 - sin(x * .11) * 1.7); val grove = sin(x * .43 + 1.3 + sin(z * .31)) * sin(z * .39 + .7)
            val kind = when { r < .30 -> if (patch > .02 || grove > .55) FERN else -1; r < .66 -> if (patch < .10) GRASS else -1; r < .72 -> YOUNG; r < .765 -> TOADSTOOL; else -> LEAVES }
            if (kind < 0) continue
            val wood = share[0]; val green = share.indices.sumOf { (share[it] * GREEN[it]).toDouble() }; val need = hash(i, j, 660 + k)
            if (need > (if (kind == GRASS) green else if (kind == TOADSTOOL) wood.toDouble() else if (kind == LEAVES) share.indices.sumOf { (share[it] * FALLEN[it]).toDouble() } else WET.indices.sumOf { (share[it] * WET[it]).toDouble() })) continue
            if (Footing.dark(x, z) > .02 || stem(x, z, if (kind == LEAVES) -.10 else .30)) continue
            val y = groundHeight(x, z); val dx = (groundHeight(x + .6, z) - groundHeight(x - .6, z)) / 1.2; val dz = (groundHeight(x, z + .6) - groundHeight(x, z - .6)) / 1.2; if (hypot(dx, dz) > .75) continue
            if (y < (Wilds.pondAt(x, z)?.level ?: -1e9) + .12 || Wilds.snow(y, share, x, z) > .30 || Footing.patch?.hot == true && Volcano.level(x, z).let { !it.isNaN() }) continue
            val size = (.72 + .62 * s) * (if (kind == TOADSTOOL) .75 + .5 * s else 1.0); val a = hash(i, j, 700 + k) * 2 * PI; val ca = cos(a) * size; val sa = sin(a) * size; val o = n * 16; val lie = if (kind == LEAVES) 1.0 else .35   // (the leaves lie as the ground does)
            // upright, leaning a little with the ground
            m[o] = ca.toFloat(); m[o + 1] = ((dx * cos(a) + dz * sin(a)) * lie * size).toFloat(); m[o + 2] = sa.toFloat(); m[o + 4] = (-dx * lie * size).toFloat(); m[o + 5] = size.toFloat(); m[o + 6] = (-dz * lie * size).toFloat()
            m[o + 8] = -sa.toFloat(); m[o + 9] = ((-dx * sin(a) + dz * cos(a)) * lie * size).toFloat(); m[o + 10] = ca.toFloat(); m[o + 12] = x.toFloat(); m[o + 13] = (y + (if (kind == LEAVES) .015 else -.02)).toFloat(); m[o + 14] = z.toFloat(); m[o + 15] = 1f
            kinds[n++] = kind
        }
        return Cell(i, j, kinds.copyOf(n), m.copyOf(n * 16))
    }

    /** How much grass grows in every land, how much of what needs the shade, and how many leaves have fallen. */
    private val FALLEN = floatArrayOf(.80f, .0f, .55f, .45f, .35f, .30f, .0f, .0f)
    private val GREEN = floatArrayOf(.85f, .10f, .35f, .25f, .55f, .30f, .0f, .05f); private val WET = floatArrayOf(1f, .0f, .25f, .10f, .30f, .20f, .0f, .0f)

    /** What is seen from the eye at ([ex], [ez]) looking along ([fx], [fz]), out to [reach]; [part] of it (0..1); a fern is whole up to [near] and [SWAP] m more; [pit]: a hole in the ground (x, z, radius: a day gate's), over which nothing stands. A few new cells a frame: they lie at the edge, where nothing is to be seen yet. [dt]: s since the last one; [once]: the eye was
     * put somewhere else: nothing is on its way. */
    fun gather(ex: Double, ez: Double, fx: Double, fz: Double, reach: Double, part: Double, near: Double, atOnce: Boolean, pit: DoubleArray?, dt: Double, once: Boolean, stem: (Double, Double, Double) -> Boolean) {
        val comes = (dt / COMES).toFloat(); val turns = (dt / TURNS).toFloat()
        counts.fill(0); underway = 0; tick++; var made = 0; val n = ceil((reach + 2) / CELL).toInt(); val ci = floor(ex / CELL).toInt(); val cj = floor(ez / CELL).toInt(); val l = hypot(fx, fz).coerceAtLeast(1e-6); val ux = fx / l; val uz = fz / l
        for (dj in -n..n) for (di in -n..n) {
            val mx = (ci + di + .5) * CELL - ex; val mz = (cj + dj + .5) * CELL - ez; val d = hypot(mx, mz); if (d > reach + 5) continue
            var c = cells[key(ci + di, cj + dj)]
            if (c == null) { if (!atOnce && made >= 3) continue; made++; c = grow(ci + di, cj + dj, stem); cells[key(ci + di, cj + dj)] = c }
            c.seen = tick
            val ahead = mx * ux + mz * uz; if (ahead < -4 || d > 7 && ahead < d * .30) continue
            val fresh = once || atOnce || c.shown != tick - 1; c.shown = tick
            for (k in c.kind.indices) { val kind = c.kind[k]; if (counts[kind] >= MOST) continue; if (part < 1 && (k * 7 + 3) % 10 >= part * 10) continue
                val o = k * 16; val x = c.m[o + 12] - ex; val z = c.m[o + 14] - ez; val far = hypot(x, z); val out = way(c.out, k, far < reach * SEEN[kind] * FADE + (if (c.out[k] > 0f) BACK else 0.0), comes, fresh); if (out <= 0f) continue
                if (pit != null && hypot(c.m[o + 12] - pit[0], c.m[o + 14] - pit[1]) < pit[2]) continue
                var mix = 0f
                if (kind == FERN && cardTex != 0) {
                    if (far >= near + SWAP / 2 + (if (c.away[k]) -BACK else BACK)) c.away[k] = true else if (c.away[k]) { c.away[k] = false; turn(c.m, o, -x, -z) }
                    mix = way(c.mix, k, c.away[k], turns, fresh)
                    if (mix > 0f && counts[FERN_CARD] < MOST) { put(FERN_CARD, c.m, o, mix, out, side(c.m[o + 12].toDouble(), c.m[o + 14].toDouble()).toFloat()); if (mix >= 1f) continue }
                }
                put(kind, c.m, o, mix, out, 0f) }
        }
        if (tick % 120 == 0) cells.values.removeAll { tick - it.seen > 240 }
    }

    /** One value a little further on its way to there ([on]) or not; at once if nobody has seen it before. */
    private fun way(of: FloatArray, k: Int, on: Boolean, step: Float, once: Boolean): Float {
        val to = if (on) 1f else 0f; val was = of[k]; if (was >= 0f && was != to && !once) underway++
        val v = if (was < 0f || once) to else if (was < to) min(to, was + step) else max(to, was - step); of[k] = v; return v
    }
    /** Into the batch of [kind]; what the shaders are told of it stands in the corners of its matrix that are always 0 (Shaders.CUT_VS): which side a card shows, how far a fern is on its way to it, how much of the plant is there. */
    private fun put(kind: Int, m: FloatArray, o: Int, mix: Float, out: Float, side: Float) {
        System.arraycopy(m, o, one, 0, 16); one[3] = side; one[7] = 1f + mix; one[11] = 1f + out; val b = bufs[kind]; b.position(counts[kind] * 16); b.put(one); counts[kind]++
    }

    fun draw(kind: Int) { meshes[kind]?.draw(bufs[kind], counts[kind]) }
    val any get() = counts.any { it > 0 }
}
