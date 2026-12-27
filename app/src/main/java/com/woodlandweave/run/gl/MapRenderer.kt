/*
 * Woodland Weave Run - gl/MapRenderer.kt
 * Draws the world's map (sim/WorldMap.kt) as long as the eye is over the land: the land itself out of its heights (a grid that is finer the nearer it is), in the colours world/MapPaint.kt has worked
 * out, with moving water, glowing lava and the shadows of clouds; the wood as single trees near the eye and as a pelt of crowns farther off; clouds under a high eye, and a sea of them round the edge,
 * where the world begins again on its other side. Nearer than WorldMap.LAND the game's own picture takes its place.
 * It is drawn into a picture of its own ([tex]), and the last pass shows that (PostFx.film), with the glass panels and going softly over.
 */
package com.woodlandweave.run.gl

import android.opengl.GLES30 as GL
import android.opengl.Matrix
import com.woodlandweave.run.sim.CELL
import com.woodlandweave.run.sim.WorldMap
import com.woodlandweave.run.sim.hash
import com.woodlandweave.run.sim.treeOfCell
import com.woodlandweave.run.sim.stone
import com.woodlandweave.run.world.MapPaint
import com.woodlandweave.run.world.Wilds
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class MapRenderer {
    var tex = 0; private set
    var w = 0; private set
    var h = 0; private set
    private var fbo = 0; private var msFbo = 0; private var colorRb = 0; private var depthRb = 0
    private var landP = 0; private var skyP = 0; private var treeP = 0; private var beamP = 0; private var broken = false
    private var gridVao = 0; private var gridVbo = 0; private var gridIbo = 0; private var tileVbo = 0; private var gridN = 0; private var empty = 0
    private var treeVao = 0; private var treeVbo = 0; private var instVbo = 0; private val part = IntArray(5); private val count = IntArray(4)
    private var heightT = 0; private var colourT = 0; private var shapeT = 0; private var leafT = 0
    private var painted: MapPaint? = null
    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16); private val planes = FloatArray(24)
    private var tiles: FloatBuffer = floats(4 * MOST); private var tileN = 0

    /** A new GL context. */
    fun lost() { tex = 0; w = 0; h = 0; fbo = 0; msFbo = 0; colorRb = 0; depthRb = 0; landP = 0; skyP = 0; treeP = 0; beamP = 0; broken = false; gridVao = 0; treeVao = 0; heightT = 0; painted = null; grown = null; empty = 0 }
    /** Everything but the programs is given back (the map was closed). */
    fun rest() {
        if (tex != 0) { GL.glDeleteTextures(1, intArrayOf(tex), 0); GL.glDeleteFramebuffers(2, intArrayOf(fbo, msFbo), 0); GL.glDeleteRenderbuffers(2, intArrayOf(colorRb, depthRb), 0); tex = 0; w = 0; h = 0 }
        if (heightT != 0) { GL.glDeleteTextures(4, intArrayOf(heightT, colourT, shapeT, leafT), 0); heightT = 0; painted = null }; grown = null; growing = null
    }

    private fun floats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private fun gen(f: (IntArray) -> Unit): Int { val a = IntArray(1); f(a); return a[0] }
    private val locs = HashMap<Long, Int>()
    private fun loc(p: Int, n: String): Int = locs.getOrPut(p.toLong() * 1000003 + n.hashCode()) { GL.glGetUniformLocation(p, n) }

    private fun size(sw: Int, sh: Int): Boolean {
        val k = min(1f, 1600f / max(sw, sh)); val nw = max(2, (sw * k).toInt()); val nh = max(2, (sh * k).toInt()); if (tex != 0 && nw == w && nh == h) return true
        if (tex != 0) { GL.glDeleteTextures(1, intArrayOf(tex), 0); GL.glDeleteFramebuffers(2, intArrayOf(fbo, msFbo), 0); GL.glDeleteRenderbuffers(2, intArrayOf(colorRb, depthRb), 0) }
        w = nw; h = nh; tex = gen { GL.glGenTextures(1, it, 0) }; GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, tex); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, w, h, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null); GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        fbo = gen { GL.glGenFramebuffers(1, it, 0) }; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo); GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, tex, 0)
        msFbo = gen { GL.glGenFramebuffers(1, it, 0) }; colorRb = gen { GL.glGenRenderbuffers(1, it, 0) }; depthRb = gen { GL.glGenRenderbuffers(1, it, 0) }; val most = IntArray(1); GL.glGetIntegerv(GL.GL_MAX_SAMPLES, most, 0); val ms = min(4, max(1, most[0]))
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, msFbo); GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, colorRb); GL.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, ms, GL.GL_RGBA8, w, h); GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_RENDERBUFFER, colorRb)
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, depthRb); GL.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, ms, GL.GL_DEPTH_COMPONENT24, w, h); GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, depthRb)
        val ok = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE; GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0); return ok
    }

    private fun make() {
        landP = GlUtil.programOrNull(LAND_VS, LAND_FS); skyP = GlUtil.programOrNull(SKY_VS, SKY_FS); treeP = GlUtil.programOrNull(TREE_VS, TREE_FS); beamP = GlUtil.programOrNull(BEAM_VS, BEAM_FS); if (landP == 0 || skyP == 0 || treeP == 0 || beamP == 0) { broken = true; return }
        // a square of 32 x 32, and a hem hanging down all round it, so that no gap opens to a coarser neighbour
        val s = GRID + 1; val v = ArrayList<Float>(); val e = ArrayList<Short>(); for (j in 0 until s) for (i in 0 until s) { v += i / GRID.toFloat(); v += j / GRID.toFloat(); v += 0f }
        fun quad(a: Int, b: Int, c: Int, d: Int) { for (q in intArrayOf(a, b, c, b, d, c)) e += q.toShort() }
        for (j in 0 until GRID) for (i in 0 until GRID) { val a = j * s + i; quad(a, a + 1, a + s, a + s + 1) }
        fun hem(at: (Int) -> Int) { val from = v.size / 3; for (i in 0 until s) { val k = at(i); v += v[k * 3]; v += v[k * 3 + 1]; v += 1f }; for (i in 0 until GRID) quad(at(i), at(i + 1), from + i, from + i + 1) }
        hem { it }; hem { GRID * s + it }; hem { it * s }; hem { it * s + GRID }
        val fb = floats(v.size); for (q in v) fb.put(q); fb.position(0); val sb = ByteBuffer.allocateDirect(e.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer(); for (q in e) sb.put(q); sb.position(0); gridN = e.size
        gridVao = gen { GL.glGenVertexArrays(1, it, 0) }; gridVbo = gen { GL.glGenBuffers(1, it, 0) }; gridIbo = gen { GL.glGenBuffers(1, it, 0) }; tileVbo = gen { GL.glGenBuffers(1, it, 0) }
        GL.glBindVertexArray(gridVao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, gridVbo); GL.glBufferData(GL.GL_ARRAY_BUFFER, v.size * 4, fb, GL.GL_STATIC_DRAW); GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, 12, 0)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, tileVbo); GL.glBufferData(GL.GL_ARRAY_BUFFER, MOST * 16, null, GL.GL_STREAM_DRAW); GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 4, GL.GL_FLOAT, false, 16, 0); GL.glVertexAttribDivisor(1, 1)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, gridIbo); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, e.size * 2, sb, GL.GL_STATIC_DRAW); GL.glBindVertexArray(0); empty = gen { GL.glGenVertexArrays(1, it, 0) }
        // the trees: a fir, a broad one, a high one, a standing stone (each corner: where, its own way out, how much of it is stem)
        val t = ArrayList<Float>(); fun p(x: Double, y: Double, z: Double, nx: Double, ny: Double, nz: Double, stem: Float) { t += x.toFloat(); t += y.toFloat(); t += z.toFloat(); t += nx.toFloat(); t += ny.toFloat(); t += nz.toFloat(); t += stem }
        fun ring(y0: Double, r0: Double, y1: Double, r1: Double, n: Int, stem: Float, lift: Double) { for (i in 0 until n) { val a = 2 * PI * i / n; val b = 2 * PI * (i + 1) / n; fun c(q: Double, y: Double, r: Double) { p(sin(q) * r, y, cos(q) * r, sin(q), lift, cos(q), stem) }; c(a, y0, r0); c(b, y0, r0); c(a, y1, r1); c(b, y0, r0); c(b, y1, r1); c(a, y1, r1) } }
        fun blob(x: Double, y: Double, z: Double, r: Double, hgt: Double, n: Int) { for (j in 0 until 3) { val a0 = -.9 + j * .82; val a1 = a0 + .82; val from = t.size; ring(sin(a0) * hgt, cos(a0) * r, sin(a1) * hgt, max(0.0, cos(a1)) * r, n, 0f, sin((a0 + a1) / 2) * 1.2); for (k in from until t.size step 7) { t[k] += x.toFloat(); t[k + 1] += y.toFloat(); t[k + 2] += z.toFloat() } } }
        part[0] = 0; ring(0.0, .55, 6.0, .35, 5, 1f, 0.0); for (q in 0..3) ring(4.6 + q * 4.4, 4.6 - q * .95, 10.6 + q * 4.6, .15, 7, 0f, .55); part[1] = t.size / 7
        ring(0.0, .8, 9.0, .45, 5, 1f, 0.0); blob(0.0, 13.0, 0.0, 6.8, 4.6, 8); blob(1.6, 17.2, -1.0, 4.6, 3.6, 7); part[2] = t.size / 7
        ring(0.0, .7, 11.0, .4, 5, 1f, 0.0); blob(0.0, 12.4, 0.0, 6.0, 2.2, 8); blob(-.8, 16.6, .9, 5.0, 2.2, 7); blob(.6, 20.4, -.4, 3.4, 2.4, 7); part[3] = t.size / 7
        blob(0.0, 1.9, 0.0, 1.5, 3.2, 7); part[4] = t.size / 7
        val tb = floats(t.size); for (q in t) tb.put(q); tb.position(0); treeVao = gen { GL.glGenVertexArrays(1, it, 0) }; treeVbo = gen { GL.glGenBuffers(1, it, 0) }; instVbo = gen { GL.glGenBuffers(1, it, 0) }
        GL.glBindVertexArray(treeVao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, treeVbo); GL.glBufferData(GL.GL_ARRAY_BUFFER, t.size * 4, tb, GL.GL_STATIC_DRAW); GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, 28, 0); GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 4, GL.GL_FLOAT, false, 28, 12)
        for (q in 2..3) { GL.glEnableVertexAttribArray(q); GL.glVertexAttribDivisor(q, 1) }; GL.glBindVertexArray(0)
    }

    private fun texture(unit: Int, id: Int) { GL.glActiveTexture(GL.GL_TEXTURE0 + unit); GL.glBindTexture(GL.GL_TEXTURE_2D, id) }
    private fun paint(p: MapPaint) {
        if (painted === p) return; if (heightT != 0) GL.glDeleteTextures(4, intArrayOf(heightT, colourT, shapeT, leafT), 0); painted = p; val t = IntArray(4); GL.glGenTextures(4, t, 0); heightT = t[0]; colourT = t[1]; shapeT = t[2]; leafT = t[3]; GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, 4)
        texture(0, heightT); val b = floats(p.height.size); b.put(p.height).position(0); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_R32F, Wilds.N, Wilds.N, 0, GL.GL_RED, GL.GL_FLOAT, b); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
        fun up(id: Int, n: Int, d: ByteBuffer) { texture(0, id); d.position(0); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, n, n, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, d); GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_REPEAT); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_REPEAT) }
        up(colourT, MapPaint.N, p.colour); up(shapeT, MapPaint.N, p.shape); up(leafT, Wilds.N / 2, p.leaves)
    }

    // ---- the trees near the eye: worked out off the GL thread, taken when they are there ----
    private class Grown(val x: Double, val z: Double, val far: Double, val data: FloatBuffer, val count: IntArray)
    @Volatile private var ripe: Grown? = null; private var grown: Grown? = null; private var growing: Triple<Double, Double, Double>? = null
    private val gardener by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "map").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    private fun grow(m: WorldMap, p: MapPaint, keep: Double) {
        ripe?.let { g -> ripe = null; growing = null; grown = g; GL.glBindBuffer(GL.GL_ARRAY_BUFFER, instVbo); GL.glBufferData(GL.GL_ARRAY_BUFFER, g.data.capacity() * 4, g.data, GL.GL_STREAM_DRAW); System.arraycopy(g.count, 0, count, 0, 4) }
        if (m.dist > TREES || growing != null) return
        val far = min(REACH, 110 + m.dist * .75); val g = grown; if (g != null && hypot(m.x - g.x, m.z - g.z) < 18 && abs(g.far - far) < 45) return
        val x = m.x; val z = m.z; growing = Triple(x, z, far); gardener.execute { ripe = plant(x, z, far, p, keep) }
    }
    private fun plant(x: Double, z: Double, far: Double, p: MapPaint, keep: Double): Grown {
        val all = Array(4) { ArrayList<Float>() }; val r = (far / CELL).toInt() + 1; val cx = floor(x / CELL).toInt(); val cz = floor(z / CELL).toInt(); val c = FloatArray(3)
        for (i in -r..r) for (j in -r..r) { val t = treeOfCell(cx + i, cz + j, keep) ?: continue; if (hypot(t.x - x, t.z - z) > far || t.isSunk || !t.offLava || t.isBare) continue
            val st = t.stone(); val k = if (st) 3 else min(2, floor(hash(floor(t.x).toInt(), floor(t.z).toInt(), 200) * 3).toInt()); if (st) { p.groundAt(t.x, t.z, c); for (q in 0..2) c[q] = c[q] * 1.25f + .012f } else p.leafAt(t.x, t.z, c)
            val d = all[k]; d += t.x.toFloat(); d += (Wilds.floor(t.x, t.z) - .2).toFloat(); d += t.z.toFloat(); d += t.scale.toFloat(); val v = (.82 + .36 * hash(floor(t.x).toInt(), floor(t.z).toInt(), 31)).toFloat(); d += c[0] * v; d += c[1] * v; d += c[2] * v; d += (hash(floor(t.x).toInt(), floor(t.z).toInt(), 57) * 6.283).toFloat() }
        val b = floats(all.sumOf { it.size }.coerceAtLeast(8)); for (a in all) for (q in a) b.put(q); b.position(0); return Grown(x, z, far, b, IntArray(4) { all[it].size / 8 })
    }

    // ---- the land in squares, the nearer the smaller ----
    private fun square(m: WorldMap, x: Double, z: Double, s: Double) {
        val mx = x + s / 2; val mz = z + s / 2; val r = s * .71 + 90; for (k in 0 until 5) if (planes[k * 4] * mx + planes[k * 4 + 1] * 60 + planes[k * 4 + 2] * mz + planes[k * 4 + 3] < -r) return
        if (max(0.0, hypot(mx - m.x, mz - m.z) - s * .71) > EDGE) return
        val d = hypot(hypot(max(abs(m.eye.x - mx) - s / 2, 0.0), max(abs(m.eye.z - mz) - s / 2, 0.0)), max(m.eye.y - 60, 0.0))
        if (s > 32 && d < s * 1.5) { val q = s / 2; square(m, x, z, q); square(m, x + q, z, q); square(m, x, z + q, q); square(m, x + q, z + q, q); return }
        if (tileN < MOST) { tiles.put((x - bx).toFloat()).put((z - bz).toFloat()).put(s.toFloat()).put(d.toFloat()); tileN++ }
    }
    /** What everything is measured from on the GPU: near the eye, so that no place of the world is shaky. */
    // (it goes on over the seam of the world and never springs back: the land comes round again by itself, but the clouds and the grain of the wood do not, and all of them were others at once, 7.9.1)
    private var bx = 0.0; private var bz = 0.0

    /** The map as [m] sees it; [keep]: how thick the wood is. [mark]: where the orb would be put (x, y, z, how plainly it is shown), in the colour [tint]. False: this phone cannot draw it. */
    fun draw(m: WorldMap, p: MapPaint, sw: Int, sh: Int, keep: Double, mark: DoubleArray?, tint: FloatArray): Boolean {
        if (broken) return false; if (landP == 0) make(); if (broken || !size(sw, sh)) return false; paint(p); grow(m, p, keep)
        bx = floor(m.x / 256) * 256; bz = floor(m.z / 256) * 256; val e = m.eye; val far = (EDGE * 2 + m.dist * 1.6).toFloat(); val near = max(.5, m.dist * .02).toFloat()
        Matrix.perspectiveM(proj, 0, Math.toDegrees(WorldMap.FOV).toFloat(), w / h.toFloat(), near, far); val u = m.upward
        Matrix.setLookAtM(view, 0, (e.x - bx).toFloat(), e.y.toFloat(), (e.z - bz).toFloat(), (m.target.x - bx).toFloat(), m.target.y.toFloat(), (m.target.z - bz).toFloat(), u.x.toFloat(), u.y.toFloat(), u.z.toFloat()); Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        // (the planes in the world's own metres)
        for (k in 0 until 6) { val s = if (k % 2 == 0) 1f else -1f; val a = k / 2; val n = FloatArray(4) { vp[it * 4 + 3] + s * vp[it * 4 + a] }; val l = kotlin.math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]); for (c in 0..3) planes[k * 4 + c] = n[c] / l; planes[k * 4 + 3] -= (planes[k * 4] * bx + planes[k * 4 + 2] * bz).toFloat() }
        tiles.position(0); tileN = 0; val x0 = floor(m.x / 1024) * 1024; val z0 = floor(m.z / 1024) * 1024; for (j in -3..3) for (i in -3..3) square(m, x0 + i * 1024, z0 + j * 1024, 1024.0)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, msFbo); GL.glViewport(0, 0, w, h); GL.glColorMask(true, true, true, true); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST); GL.glDisable(GL.GL_CULL_FACE); GL.glEnable(GL.GL_DEPTH_TEST); GL.glClearColor(.1f, .12f, .2f, 1f); GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        val time = (m.time % 3600).toFloat(); val trees = grown != null; val shown = if (!trees) 0f else (1 - (m.dist - TREES * .62) / (TREES * .38)).coerceIn(0.0, 1.0).toFloat(); val reach = (grown?.far ?: 0.0).toFloat()
        fun common(q: Int) { GL.glUseProgram(q); GL.glUniformMatrix4fv(loc(q, "uVP"), 1, false, vp, 0); GL.glUniform3f(loc(q, "uEye"), (e.x - bx).toFloat(), e.y.toFloat(), (e.z - bz).toFloat()); GL.glUniform2f(loc(q, "uBase"), bx.toFloat(), bz.toFloat()); GL.glUniform4f(loc(q, "uMid"), (m.x - bx).toFloat(), (m.z - bz).toFloat(), EDGE.toFloat(), m.dist.toFloat()); GL.glUniform1f(loc(q, "uTime"), time)
            GL.glUniform4f(loc(q, "uTrees"), ((grown?.x ?: 0.0) - bx).toFloat(), ((grown?.z ?: 0.0) - bz).toFloat(), reach, shown) }
        common(landP); texture(0, heightT); texture(1, colourT); texture(2, shapeT); texture(3, leafT); GL.glUniform1i(loc(landP, "uHeight"), 0); GL.glUniform1i(loc(landP, "uColour"), 1); GL.glUniform1i(loc(landP, "uShape"), 2); GL.glUniform1i(loc(landP, "uLeaves"), 3)
        val k = mark?.get(3)?.toFloat() ?: 0f; GL.glUniform4f(loc(landP, "uMark"), ((mark?.get(0) ?: 0.0) - bx).toFloat(), ((mark?.get(2) ?: 0.0) - bz).toFloat(), max(1.6, m.dist * .035).toFloat(), k); GL.glUniform3f(loc(landP, "uTint"), tint[0], tint[1], tint[2])
        GL.glBindVertexArray(gridVao); tiles.position(0); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, tileVbo); GL.glBufferData(GL.GL_ARRAY_BUFFER, max(1, tileN) * 16, tiles, GL.GL_STREAM_DRAW); GL.glDrawElementsInstanced(GL.GL_TRIANGLES, gridN, GL.GL_UNSIGNED_SHORT, 0, tileN)
        if (trees && shown > .01f) { common(treeP); GL.glBindVertexArray(treeVao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, instVbo); var from = 0
            GL.glUniform2f(loc(treeP, "uFrom"), bx.toFloat(), bz.toFloat())
            for (q in 0..3) { if (count[q] > 0) { GL.glVertexAttribPointer(2, 4, GL.GL_FLOAT, false, 32, from * 32); GL.glVertexAttribPointer(3, 4, GL.GL_FLOAT, false, 32, from * 32 + 16); GL.glDrawArraysInstanced(GL.GL_TRIANGLES, part[q], part[q + 1] - part[q], count[q]) }; from += count[q] } }
        GL.glDepthFunc(GL.GL_LEQUAL); common(skyP); val r = m.upward; val f = m.target; val t = kotlin.math.tan(WorldMap.FOV / 2); val fx = (f.x - e.x) / 20; val fy = (f.y - e.y) / 20; val fz = (f.z - e.z) / 20; val rx = fy * r.z - fz * r.y; val ry = fz * r.x - fx * r.z; val rz = fx * r.y - fy * r.x; val a = w / h.toDouble()
        GL.glUniform3f(loc(skyP, "uF"), fx.toFloat(), fy.toFloat(), fz.toFloat()); GL.glUniform3f(loc(skyP, "uR"), (rx * t * a).toFloat(), (ry * t * a).toFloat(), (rz * t * a).toFloat()); GL.glUniform3f(loc(skyP, "uU"), (r.x * t).toFloat(), (r.y * t).toFloat(), (r.z * t).toFloat()); GL.glBindVertexArray(empty); GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3); GL.glDepthFunc(GL.GL_LESS)
        if (k > .01f) { common(beamP); GL.glUniform4f(loc(beamP, "uAt"), (mark!![0] - bx).toFloat(), mark[1].toFloat(), (mark[2] - bz).toFloat(), max(1.0, m.dist * .018).toFloat()); GL.glUniform4f(loc(beamP, "uTint"), tint[0], tint[1], tint[2], k)
            GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE); GL.glDepthMask(false); GL.glDrawArrays(GL.GL_TRIANGLES, 0, 12); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA) }
        GL.glBindVertexArray(0); GL.glBindFramebuffer(GL.GL_READ_FRAMEBUFFER, msFbo); GL.glBindFramebuffer(GL.GL_DRAW_FRAMEBUFFER, fbo); GL.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL.GL_COLOR_BUFFER_BIT, GL.GL_NEAREST); GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        texture(0, tex); GL.glGenerateMipmap(GL.GL_TEXTURE_2D); return true
    }

    private companion object {
        const val GRID = 32; const val MOST = 640
        /** So far (m) from the place one looks at the world is shown: each place of it once. */
        const val EDGE = 2300.0
        /** Nearer than this (m) single trees are seen, so far round the place at the most. */
        const val TREES = 620.0; const val REACH = 330.0

        const val NOISE = """
float h21(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(h21(i), h21(i + vec2(1, 0)), f.x), mix(h21(i + vec2(0, 1)), h21(i + vec2(1, 1)), f.x), f.y); }
float fbm(vec2 p) { float s = 0.0, a = 0.5; for (int i = 0; i < 4; i++) { s += a * vn(p); p = mat2(1.6, 1.2, -1.2, 1.6) * p + 7.3; a *= 0.5; } return s; }
vec3 enc(vec3 c) { return pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2)); }
vec3 dec(vec3 c) { return pow(c, vec3(2.2)); }
// the sea of clouds round the world: seen from above, lit warm from one side
vec3 sea(vec2 p) { float a = fbm(p / 420.0 + uTime * 0.006); float b = fbm(p / 420.0 + vec2(0.16, 0.14) + uTime * 0.006); float d = fbm(p / 130.0 - uTime * 0.01); float l = clamp(0.5 + (a - b) * 3.4, 0.0, 1.0); return mix(vec3(0.20, 0.25, 0.42), vec3(0.98, 0.86, 0.80), 0.25 + 0.55 * l * smoothstep(0.2, 0.7, a + d * 0.25)); }
vec3 skyOf(vec3 d) { return mix(vec3(0.80, 0.74, 0.78), vec3(0.22, 0.36, 0.66), smoothstep(0.0, 0.55, d.y)); }
"""
        const val HEAD = "#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\nuniform mat4 uVP;\nuniform vec3 uEye;\nuniform vec2 uBase;\nuniform vec4 uMid;\nuniform vec4 uTrees;\nuniform float uTime;\n"
        const val LAND_VS = HEAD + """
layout(location = 0) in vec3 aAt;
layout(location = 1) in vec4 aTile;
uniform sampler2D uHeight;
out vec3 vP;
float at(ivec2 p) { return texelFetch(uHeight, p & 511, 0).r; }
vec4 cr(float t) { return vec4(((-t + 2.0) * t - 1.0) * t, ((3.0 * t - 5.0) * t) * t + 2.0, ((-3.0 * t + 4.0) * t + 1.0) * t, ((t - 1.0) * t) * t) * 0.5; }
float land(vec2 p) {
  vec2 u = p / 8.0 + 256.0; vec2 f = floor(u); vec2 r = u - f; ivec2 i = ivec2(f); vec4 a = cr(r.x), b = cr(r.y); float s = 0.0;
  for (int k = 0; k < 4; k++) { ivec2 q = i + ivec2(0, k - 1); s += b[k] * dot(a, vec4(at(q + ivec2(-1, 0)), at(q), at(q + ivec2(1, 0)), at(q + ivec2(2, 0)))); }
  return s;
}
void main() {
  vec2 p = aTile.xy + aAt.xy * aTile.z; float y = land(p + uBase);
  vP = vec3(p.x, y, p.y); gl_Position = uVP * vec4(p.x, y - aAt.z * aTile.z * 0.12, p.y, 1.0);
}
"""
        const val LAND_FS = HEAD + NOISE + """
in vec3 vP;
uniform sampler2D uColour, uShape, uLeaves;
uniform vec4 uMark; uniform vec3 uTint;
out vec4 o;
void main() {
  vec2 w = vP.xz + uBase; vec2 uv = w / 4096.0 + 0.5 + 0.5 / 1024.0; float px = length(fwidth(vP.xz)) * 0.7;
  vec4 c = texture(uColour, uv); vec4 m = texture(uShape, uv); vec4 lf = texture(uLeaves, w / 4096.0 + 0.5 + 0.5 / 256.0); vec3 n = vec3(m.x * 2.0 - 1.0, 0.0, m.y * 2.0 - 1.0); n.y = sqrt(max(0.05, 1.0 - n.x * n.x - n.z * n.z));
  vec3 v = normalize(uEye - vP); vec3 sun = normalize(vec3(-0.52, 0.66, -0.54)); float night = lf.a;
  vec3 col = dec(c.rgb);
  // the grain of the ground, as far as it can be seen
  float g1 = 1.0 - smoothstep(0.8, 4.0, px), g2 = 1.0 - smoothstep(4.0, 22.0, px);
  col *= 1.0 + (vn(w * 0.9) - 0.5) * 0.55 * g1 + (fbm(w * 0.11) - 0.47) * 0.75 * g2;
  // the wood: single crowns where the pictures' points are fine enough, else what they make together
  vec2 q = w / 6.0; vec2 i = floor(q); float top = 0.0, lit = 0.0;
  if (px < 9.0) for (int b = -1; b <= 1; b++) for (int a = -1; a <= 1; a++) { vec2 k = i + vec2(a, b); float r = h21(k + 3.7); if (r > m.a * 0.66 + 0.02) continue; vec2 d = q - k - 0.5 - (vec2(h21(k), h21(k + 9.1)) - 0.5) * 0.7; float R = 0.55 + 0.5 * h21(k + 5.5); float e = 1.0 - dot(d, d) / (R * R); if (e > 0.0) { float z = sqrt(e) * (0.7 + 0.6 * r); if (z > top) { top = z; lit = 0.55 + 0.75 * clamp(0.5 - (d.x * 0.6 + d.y * 0.6) / R * 0.7, 0.0, 1.0); lit *= 0.75 + 0.5 * h21(k + 1.3); } } }
  float near = 1.0 - smoothstep(2.5, 9.0, px); float cover = mix(min(1.0, m.a * 0.92), step(0.001, top), near); float bright = mix(0.86 + (fbm(w * 0.05) - 0.47) * 0.7, lit, near);
  float drawn = uTrees.w * (1.0 - smoothstep(uTrees.z - 45.0, uTrees.z - 8.0, length(vP.xz - uTrees.xy)));   // (there they stand for themselves, and only their shade is on the ground)
  vec3 shade = col * (1.0 - 0.42 * m.a * drawn); col = mix(shade, dec(lf.rgb) * bright * (0.55 + 0.6 * clamp(dot(n, sun) * 1.1, 0.0, 1.0)), cover * (1.0 - drawn));
  // water
  float wet = smoothstep(0.42, 0.62, c.a + (vn(w * 0.16) - 0.5) * 0.10);
  if (wet > 0.0) { vec2 s = w * 0.10; float r1 = vn(s + uTime * 0.35) - vn(s + vec2(0.6, 0.0) + uTime * 0.35), r2 = vn(s * 1.7 - uTime * 0.3) - vn(s * 1.7 + vec2(0.0, 0.6) - uTime * 0.3); vec3 wn = normalize(vec3(r1 * 0.22, 1.0, r2 * 0.22)); float fr = 0.06 + 0.94 * pow(1.0 - max(dot(wn, v), 0.0), 4.0);
    vec3 deep = mix(vec3(0.035, 0.19, 0.22), vec3(0.02, 0.05, 0.13), night); vec3 sk = mix(vec3(0.45, 0.58, 0.74), vec3(0.10, 0.11, 0.24), night); vec3 wc = mix(deep, sk, fr) + vec3(1.0, 0.9, 0.7) * pow(max(dot(reflect(-v, wn), sun), 0.0), 90.0) * 0.9; float rim = smoothstep(0.62, 0.50, c.a) * wet; col = mix(col, wc + vec3(0.35) * rim * 0.4, wet); }
  // lava, and its glow on what is round it
  float hot = m.b; if (hot > 0.01) { float f = fbm(w * 0.16 + vec2(uTime * 0.05, -uTime * 0.03)); float crust = smoothstep(0.44, 0.62, f); vec3 fire = mix(vec3(2.4, 0.75, 0.10), vec3(0.55, 0.06, 0.01), crust) * (0.85 + 0.15 * sin(uTime * 1.3 + f * 9.0)); col += vec3(0.75, 0.16, 0.02) * smoothstep(0.0, 0.5, hot) * 0.5; col = mix(col, fire, smoothstep(0.40, 0.62, hot)); }
  // the clouds' shadows, the air, the clouds themselves under a high eye, and the sea of them at the edge
  float up = smoothstep(260.0, 1100.0, uEye.y - vP.y); vec2 sh = w + sun.xz / sun.y * 260.0; col *= 1.0 - 0.34 * smoothstep(0.50, 0.68, fbm(sh / 520.0 + uTime * 0.008)) * up;
  float d = length(vP - uEye); vec3 air = skyOf(-v); col = mix(col, air, (1.0 - exp(-d * d / (uMid.w * uMid.w * 26.0 + 900000.0))) * 0.75);
  if (up > 0.0) { vec2 cp = uEye.xz + (vP.xz - uEye.xz) * clamp((uEye.y - 270.0) / max(uEye.y - vP.y, 1.0), 0.0, 1.0) + uBase; float cl = fbm(cp / 520.0 + uTime * 0.008); float cb = fbm(cp / 520.0 + vec2(0.05, 0.05) + uTime * 0.008); float ca = smoothstep(0.56, 0.80, cl) * up * 0.50; col = mix(col, mix(vec3(0.62, 0.64, 0.78), vec3(1.0, 0.95, 0.90), clamp(0.55 + (cl - cb) * 7.0, 0.0, 1.0)), ca); }
  float away = length(vP.xz - uMid.xy) + (fbm(w / 210.0) - 0.47) * 340.0; col = mix(col, sea(w), smoothstep(uMid.z - 520.0, uMid.z - 150.0, away));
  // where the orb would be put
  if (uMark.w > 0.0) { float r = length(vP.xz - uMark.xy) / uMark.z; float ring = smoothstep(0.16, 0.0, abs(r - 1.0)) + 0.6 * smoothstep(0.10, 0.0, abs(r - 0.35 - 0.65 * fract(uTime * 0.7))) * (1.0 - fract(uTime * 0.7)); col = mix(col, uTint * 1.5 + 0.12, clamp(ring + 0.28 * smoothstep(1.0, 0.0, r), 0.0, 1.0) * uMark.w); }
  o = vec4(enc(col), 1.0);
}
"""
        const val SKY_VS = "#version 300 es\nout vec2 vUv;\nvoid main() { vUv = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)) * 2.0 - 1.0; gl_Position = vec4(vUv, 1.0, 1.0); }\n"
        const val SKY_FS = HEAD + NOISE + """
in vec2 vUv;
uniform vec3 uF, uR, uU;
out vec4 o;
void main() { vec3 d = normalize(uF + uR * vUv.x + uU * vUv.y); vec3 c = skyOf(d); if (d.y < -0.002) { float t = (uEye.y - 30.0) / -d.y; vec2 p = uEye.xz + d.xz * t; c = mix(sea(p + uBase), c, 1.0 - exp(-t * t / (uMid.w * uMid.w * 26.0 + 14000000.0))); } o = vec4(enc(c), 1.0); }
"""
        const val TREE_VS = HEAD + """
layout(location = 0) in vec3 aAt;
layout(location = 1) in vec4 aOut;
layout(location = 2) in vec4 aTree;
layout(location = 3) in vec4 aLeaf;
uniform vec2 uFrom;
out vec3 vC; out float vFar; out vec4 vQ;
void main() {
  vec2 at = aTree.xz - uFrom; float gone = smoothstep(uTrees.z, uTrees.z - 30.0, length(at - uTrees.xy)) * uTrees.w; gone *= smoothstep(16.0, 42.0, length(vec3(at.x, aTree.y + 12.0 * aTree.w, at.y) - uEye));   // (what is right before the eye makes room)
  float s = sin(aLeaf.w), c = cos(aLeaf.w); float k = aTree.w * gone;
  vec3 p = vec3(aAt.x * c + aAt.z * s, aAt.y, -aAt.x * s + aAt.z * c); vec3 n = normalize(vec3(aOut.x * c + aOut.z * s, aOut.y, -aOut.x * s + aOut.z * c));
  p.xz += vec2(sin(uTime * 0.9 + aTree.x), cos(uTime * 0.8 + aTree.z)) * 0.0011 * p.y * p.y * (1.0 - aOut.w);
  float l = 0.26 + 0.95 * max(dot(n, normalize(vec3(-0.52, 0.66, -0.54))), 0.0); vC = mix(aLeaf.rgb * l * (0.50 + 0.032 * aAt.y), vec3(0.055, 0.032, 0.02) * (0.6 + l), aOut.w);
  vec3 q = vec3(at.x, aTree.y, at.y) + p * k; vFar = length(q - uEye); vQ = vec4(q.xz + uBase, q.y, aOut.w); gl_Position = uVP * vec4(q, 1.0);
}
"""
        const val TREE_FS = HEAD + NOISE + """
in vec3 vC; in float vFar; in vec4 vQ;
out vec4 o;
void main() { float k = 1.0 - smoothstep(60.0, 190.0, vFar); vec2 a = vQ.xz * 1.5 + vQ.y * 0.4, b = vQ.yz * vec2(1.4, 1.9); float g = (vn(a * 1.6) + vn(b * 1.5) + vn(b * 4.1) * 0.8) / 2.8; vec3 c = vC * mix(1.0, 0.46 + 1.12 * g, k * (1.0 - vQ.w)); c = mix(c, vec3(0.70, 0.68, 0.76), (1.0 - exp(-vFar * vFar / (uMid.w * uMid.w * 26.0 + 900000.0))) * 0.75); o = vec4(enc(c), 1.0); }
"""
        const val BEAM_VS = HEAD + """
uniform vec4 uAt;
out vec2 vB;
void main() { int k = gl_VertexID % 6; vec2 c = vec2((k == 1 || k == 3 || k == 4) ? 1.0 : 0.0, (k == 2 || k == 4 || k == 5) ? 1.0 : 0.0); vB = vec2(c.x * 2.0 - 1.0, c.y); vec2 e = normalize(vec2(uAt.z - uEye.z, uEye.x - uAt.x) + 1e-4); float w = gl_VertexID < 6 ? uAt.w : uAt.w * 0.35; vec3 p = uAt.xyz + vec3(e.x * vB.x * w, c.y * uAt.w * 26.0, e.y * vB.x * w); gl_Position = uVP * vec4(p, 1.0); }
"""
        const val BEAM_FS = HEAD + """
in vec2 vB;
uniform vec4 uTint;
out vec4 o;
void main() { float a = pow(1.0 - abs(vB.x), 1.6) * pow(1.0 - vB.y, 1.5); o = vec4(uTint.rgb * 0.8 + 0.2, a * 0.75 * uTint.a); }
"""
    }
}
