/*
 * Woodland Weave Run - gl/CourseRenderer.kt
 * Draws a course's world (package world) as it is: the baked ground in chunks of four levels of detail, the solids, the sky, the water and the falls, the glass, the
 * marks, the crystals, the far trees. What it holds is static: uploaded once when the course changes, then only culled and drawn, a few dozen draw calls a frame.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.diag.LoadLog
import android.content.Context
import android.opengl.GLES30 as GL
import com.woodlandweave.run.sim.Footing
import com.woodlandweave.run.sim.WildPatch
import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.HillShade
import com.woodlandweave.run.world.LakeSpec
import com.woodlandweave.run.world.MeshMaker
import com.woodlandweave.run.world.Noise
import com.woodlandweave.run.world.Solid
import com.woodlandweave.run.world.Stuff
import com.woodlandweave.run.world.Terrain
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What a frame looks like to every course shader: filled by GameRenderer once a frame. */
class CourseFrame {
    val vp = FloatArray(16); val invVp = FloatArray(16); val planes = FloatArray(20)
    var camX = 0f; var camY = 0f; var camZ = 0f; var time = 0f; var encode = 0f
    var fog = FloatArray(3); var sky = FloatArray(3); var zenith = FloatArray(3); var bounce = FloatArray(3); var sunGlow = FloatArray(3); var sun = FloatArray(3); val sunDir = FloatArray(3)
    var fogNear = 100f; var fogFar = 600f; var hemi = 1f; var night = 0f; var cloud = 1f; var snow = 0f; var pulse = 0f; var lights = 1f
    /** The panorama (gl/Light.kt, AIR): its texture, its numbers, the silhouettes' colours; how much of the sun's own disc is seen. */
    var horizonTex = 0; val air = FloatArray(4); val ridge = FloatArray(9); var disc = 1f
    val lamp = FloatArray(3); var lampCol = Palette.lamp; var lampI = 0f; var lampSoft = 0f
    var localPos = FloatArray(16); var localColor = FloatArray(16)
    var shadowTex = 0; var crownTex = 0; var shadowVp: FloatArray? = null; var shadowTexel = 0f; var shadowMid = FloatArray(3); var crownMid = FloatArray(3); var crownScale = FloatArray(3); var crownShift = FloatArray(3); var shadowK = 0f
    /** The cave coming apart between two stages (sim/StageGlitch.kt): the colours' shift, how far it is apart. */
    var morphHue = 0f; var morphApart = 0f
    /** Between these distances the far trees stand (the near ones thin out where they begin). */
    var treeNear = 78f; var treeFar = 420f
    /** How near the ground's coarser levels of detail begin (1: as designed; less on a device that is eased). */
    var detail = 1f
    /** How deep the eye is in a cave (0..1), and the colour of the air in there. */
    var cave = 0f; var deep = FloatArray(3)
}

/** Numbers of one glow (CourseRenderer.drawGlows). */
const val GLOW = 12

class CourseRenderer(private val context: Context) {
    internal class Prog(val id: Int) {
        private val at = HashMap<String, Int>()
        fun loc(n: String) = at.getOrPut(n) { GL.glGetUniformLocation(id, n) }
        fun f(n: String, v: Float) = GL.glUniform1f(loc(n), v)
        fun v3(n: String, c: FloatArray) = GL.glUniform3f(loc(n), c[0], c[1], c[2])
        fun v2(n: String, a: Float, b: Float) = GL.glUniform2f(loc(n), a, b)
        fun v4(n: String, a: Float, b: Float, c: Float, d: Float) = GL.glUniform4f(loc(n), a, b, c, d)
        fun i(n: String, v: Int) = GL.glUniform1i(loc(n), v)
        fun m(n: String, v: FloatArray) = GL.glUniformMatrix4fv(loc(n), 1, false, v, 0)
    }
    /** A mesh of world positions on the GPU: position, normal, data (9 floats a vertex). */
    internal class Part(val stuff: Stuff, s: Solid) {
        val box = s.box.copyOf(); val count = s.idx.size; private val vao = IntArray(1); private val buf = IntArray(2)
        init {
            val n = s.count; val fb = GlUtil.floatBuffer(n * 9)
            for (i in 0 until n) { fb.put(s.pos, i * 3, 3).put(s.nor, i * 3, 3).put(s.data, i * 4, 3) }
            fb.position(0)
            val ib = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer(); ib.put(s.idx).position(0)
            GL.glGenVertexArrays(1, vao, 0); GL.glGenBuffers(2, buf, 0)
            GL.glBindVertexArray(vao[0])
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[0]); GL.glBufferData(GL.GL_ARRAY_BUFFER, n * 36, fb, GL.GL_STATIC_DRAW); LoadLog.up(n * 36 + count * 4)
            for (a in 0..2) { GL.glEnableVertexAttribArray(a); GL.glVertexAttribPointer(a, 3, GL.GL_FLOAT, false, 36, a * 12) }
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buf[1]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, count * 4, ib, GL.GL_STATIC_DRAW)
            GL.glBindVertexArray(0)
        }
        fun draw() { GL.glBindVertexArray(vao[0]); GL.glDrawElements(GL.GL_TRIANGLES, count, GL.GL_UNSIGNED_INT, 0) }
        fun release() { GL.glDeleteVertexArrays(1, vao, 0); GL.glDeleteBuffers(2, buf, 0) }
    }
    /** A chunk of the ground at one level of detail: every [step]th node, and a skirt. */
    private class Lattice(val step: Int) {
        val vao = IntArray(1); val buf = IntArray(3); val count: Int; val inst: FloatBuffer = GlUtil.floatBuffer(MAX_CHUNKS * 4); var n = 0
        init {
            val m = Terrain.CHUNK / step; val v = ArrayList<Float>(); val ix = ArrayList<Int>()
            for (j in 0..m) for (i in 0..m) { v += i.toFloat(); v += j.toFloat(); v += 0f }
            fun id(i: Int, j: Int) = j * (m + 1) + i
            // the diagonal runs from (1, 0) to (0, 1), as Terrain.height has it
            for (j in 0 until m) for (i in 0 until m) { ix += id(i, j); ix += id(i, j + 1); ix += id(i + 1, j); ix += id(i + 1, j); ix += id(i, j + 1); ix += id(i + 1, j + 1) }
            val edge = (0 until m).map { it to 0 } + (0 until m).map { m to it } + (0 until m).map { m - it to m } + (0 until m).map { 0 to m - it }
            val first = v.size / 3
            for ((i, j) in edge) { v += i.toFloat(); v += j.toFloat(); v += 1f }
            for (k in edge.indices) { val a = edge[k]; val b = edge[(k + 1) % edge.size]; val s = first + k; val t = first + (k + 1) % edge.size; ix += id(a.first, a.second); ix += id(b.first, b.second); ix += s; ix += id(b.first, b.second); ix += t; ix += s }
            count = ix.size
            val fb = GlUtil.floatBuffer(v.size); for (q in v) fb.put(q); fb.position(0)
            val ib = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder()).asShortBuffer(); for (q in ix) ib.put(q.toShort()); ib.position(0)
            GL.glGenVertexArrays(1, vao, 0); GL.glGenBuffers(3, buf, 0); GL.glBindVertexArray(vao[0])
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[0]); GL.glBufferData(GL.GL_ARRAY_BUFFER, v.size * 4, fb, GL.GL_STATIC_DRAW); LoadLog.up(v.size * 4 + count * 2); GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, 12, 0)
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[1]); GL.glBufferData(GL.GL_ARRAY_BUFFER, MAX_CHUNKS * 16, null, GL.GL_STREAM_DRAW); GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 4, GL.GL_FLOAT, false, 16, 0); GL.glVertexAttribDivisor(1, 1)
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buf[2]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, count * 2, ib, GL.GL_STATIC_DRAW)
            GL.glBindVertexArray(0)
        }
        fun draw() {
            if (n == 0) return
            inst.position(0)
            GL.glBindVertexArray(vao[0]); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[1]); GL.glBufferSubData(GL.GL_ARRAY_BUFFER, 0, n * 16, inst); LoadLog.up(n * 16)
            GL.glDrawElementsInstanced(GL.GL_TRIANGLES, count, GL.GL_UNSIGNED_SHORT, 0, n)
        }
    }
    private class Grove(val x0: Float, val y0: Float, val z0: Float, val x1: Float, val y1: Float, val z1: Float, val first: IntArray, val count: IntArray, val handfuls: List<Handful>)
    /** Some trees of one species close together: what the wide shadow map asks for ([throwers]). */
    private class Handful(val x0: Float, val y0: Float, val z0: Float, val x1: Float, val y1: Float, val z1: Float, val first: Int, val count: Int, val species: Int)

    private companion object {
        const val MAX_CHUNKS = 700
        /** From these distances on (m) a chunk is drawn with every 2nd, 4th, 8th node. */
        val DETAIL = floatArrayOf(150f, 320f, 640f)
        const val GROVE = 128.0; const val HANDFUL = 32.0
        const val TREE_FLOATS = 14
        /** This far (m) behind the last whole tree the far ones go over to their coarser shape. */
        const val TREE_LEVEL = 95f
        /** Units nothing else uses: a colour texture left on the unit of a shadow sampler (4, 5) makes GLES drop the draw that has it. */
        const val HEIGHT_UNIT = 10; const val LOOK_UNIT = 11; const val SNOW_UNIT = 16
        fun hex(c: Int) = Palette.linear(c)
    }

    private var ground: Prog? = null; private var bored: Prog? = null; private var solid: Prog? = null; private val viewers = HashMap<Int, Prog>()
    private lateinit var treeWholeP: Prog; private lateinit var skyP: Prog; internal lateinit var waterP: Prog; internal lateinit var fallP: Prog; internal lateinit var lavaP: Prog; private lateinit var glassP: Prog; private lateinit var rimP: Prog; private lateinit var markP: Prog; internal lateinit var crystalP: Prog; private lateinit var treeP: Prog
    private lateinit var lattices: List<Lattice>
    private var emptyVao = 0
    private val soils = HashMap<String, Int>(); private var rockTex = 0
    // the ground on the GPU
    private var shown: Terrain? = null; private val heightT = Staged(HEIGHT_UNIT, GL.GL_R32F, GL.GL_RED, GL.GL_FLOAT); private val lookT = Staged(LOOK_UNIT, GL.GL_RGBA8, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE)
    private var chunkLow = FloatArray(0); private var chunkHigh = FloatArray(0)
    // the course on the GPU
    private var world: CourseWorld? = null
    private var parts: List<Part> = emptyList(); private var marks: Part? = null; private var crystals: Part? = null; private var posts: Part? = null; private val POST = FloatArray(3) { Palette.raceEdge[it] * 1.7f + .03f }; private var falls: List<Part> = emptyList(); private var lava: List<Part> = emptyList(); private var water: List<Part> = emptyList(); private val NO_EDGE = FloatArray(3)
    private var groves: List<Grove> = emptyList(); private val treeVao = IntArray(6); private val treeBuf = IntArray(13); private val treeIdx = IntArray(6)
    private var maskTex = 0; private val maskBox = FloatArray(3); private lateinit var glowP: Prog; private lateinit var rushP: Prog
    private var cSoil = FloatArray(3); private var cGrow = FloatArray(3); private var cPath = FloatArray(3); private var cRock = FloatArray(3); private var cDark = FloatArray(3)
    var crystal = FloatArray(3); private set
    /** The crowns of this course: their own colour, and what the light finds in the leaves. */
    var crown = Palette.crown; private set
    var leaf = floatArrayOf(.14f, .308f, .098f); private set

    /** A new GL context: everything of the old one is gone. */
    fun create() {
        ground = null; bored = null; solid = null; viewers.clear(); soils.clear(); soilsComing.clear(); rockTex = 0; snowTex = 0; shown = null; next = null; heightT.lost(); lookT.lost(); hillT.lost(); hillGoes = -1; world = null; hillVersion = -1
        parts = emptyList(); marks = null; crystals = null; posts = null; falls = emptyList(); lava = emptyList(); water = emptyList(); dryTex = 0; landGround = null; landSolid = null; landsOf = null; felt = null; groves = emptyList(); treeVao.fill(0); shadeVao.fill(0); shadeP = null; maskTex = 0; kit = null; coming = null
        skyP = Prog(GlUtil.program(CourseShaders.SKY_VS, CourseShaders.SKY_FS))
        waterP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.WATER_FS)); fallP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.FALL_FS))
        rimP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.RIM_FS)); glassP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.GLASS_FS)); markP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.MARK_FS))
        lavaP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.LAVA_FS))
        crystalP = Prog(GlUtil.program(CourseShaders.SHEET_VS, CourseShaders.CRYSTAL_FS)); treeP = Prog(GlUtil.program(CourseShaders.FAR_TREE_VS, CourseShaders.farTreeFs(false))); treeWholeP = Prog(GlUtil.program(CourseShaders.FAR_TREE_VS, CourseShaders.farTreeFs(true)))
        glowP = Prog(GlUtil.program(CourseShaders.GLOW_VS, CourseShaders.GLOW_FS)); rushP = Prog(GlUtil.program(CourseShaders.RUSH_VS, CourseShaders.RUSH_FS))
        lattices = listOf(1, 2, 4, 8).map { Lattice(it) }
        val v = IntArray(1); GL.glGenVertexArrays(1, v, 0); emptyVao = v[0]
        rockTex = 0   // (the trees' pictures bring it: GameRenderer.dress)
    }

    /** The ground's shaders for a graphics tier (its defines are the lit shader's). */
    fun tier(defines: String) {
        made = defines; landGround?.let { GL.glDeleteProgram(it.id) }; landSolid?.let { GL.glDeleteProgram(it.id) }; landGround = null; landSolid = null
        ground?.let { GL.glDeleteProgram(it.id) }; bored?.let { GL.glDeleteProgram(it.id) }; solid?.let { GL.glDeleteProgram(it.id) }
        ground = Prog(GlUtil.program(CourseShaders.TERRAIN_VS, CourseShaders.groundFs(defines)))
        bored = Prog(GlUtil.program(CourseShaders.TERRAIN_VS, CourseShaders.groundFs(defines + "#define BORE\n")))
        solid = Prog(GlUtil.program(CourseShaders.SOLID_VS, CourseShaders.groundFs(defines + "#define SOLID\n")))
        viewers.clear()
    }

    // ---- a course through several lands (world/Regions.kt) ----
    private var made = ""; private var landGround: Prog? = null; private var landSolid: Prog? = null
    /** The ground's shaders with all the lands in them; made when such a course is shown for the first time. */
    private fun landShaders() { if (landGround != null) return
        landGround = Prog(GlUtil.program(CourseShaders.TERRAIN_VS, CourseShaders.groundFs(made + "#define LANDS\n"))); landSolid = Prog(GlUtil.program(CourseShaders.SOLID_VS, CourseShaders.groundFs(made + "#define LANDS\n#define SOLID\n"))) }
    /** The patterns of the signs in the stones (GameRenderer loads them), and by land their colour. */
    var signs = 0; private val signC = FloatArray(32)
    private val landC = FloatArray(120); private val landK = FloatArray(32); private var landsOf: CourseWorld? = null; private var landHere = 0; private var landBy = 1
    /** What a program of [landShaders] has to know: every land's colours and snow line, the map of their shares, and the two soils round the eye. */
    private fun lay(p: Prog, w: CourseWorld) {
        val r = w.regions ?: return; val k = kit ?: return
        if (landsOf !== w) { landsOf = w; for (q in 0 until r.n) { val l = r.list[q].look; for ((c, h) in intArrayOf(l.ground, l.growth, l.path, l.rock, l.rockDark).withIndex()) System.arraycopy(hex(h), 0, landC, (q * 5 + c) * 3, 3)
            System.arraycopy(Signs.table, com.woodlandweave.run.world.Waymarks.land(l) * 4, signC, q * 4, 4)
            landK[q * 4] = min(l.snow, com.woodlandweave.run.world.Regions.NO_SNOW).toFloat(); landK[q * 4 + 1] = if (l.soil == "soil_ash") 1f else 0f; landK[q * 4 + 2] = if (l.soil == "soil_neon") 1f else 0f } }
        GL.glUniform3fv(p.loc("uLandC[0]"), 40, landC, 0); GL.glUniform4fv(p.loc("uLandK[0]"), 8, landK, 0); val e = com.woodlandweave.run.world.Regions.CELL
        p.v4("uLandAt", (r.x0 - e / 2).toFloat(), (r.z0 - e / 2).toFloat(), (1 / (r.nx * e)).toFloat(), (1 / (r.nz * e)).toFloat()); p.v2("uHave", landHere.toFloat(), landBy.toFloat())
        p.i("uSigns", 2); if (signs != 0) tex(2, signs); GL.glUniform4fv(p.loc("uSignC[0]"), 8, signC, 0)
        p.i("uSoilB", 7); p.i("uLands0", 8); p.i("uLands1", 9); tex(8, k.lands[0]); tex(9, k.lands[1]); tex(7, soils[r.list[landBy].look.soil] ?: 0); tex(0, soils[r.list[landHere].look.soil] ?: 0)
    }
    /** Once a frame: the eye is [arc] m along the way; the leaves, the rock in the air's dust and the soils at hand are those of the land there. */
    fun feel(w: CourseWorld, arc: Double) {
        // (a stage of Infinity: its passages have both lands' colours in them, each at its place)
        w.passBy(arc).let { q -> if (q !== passing) { passing = q; if (q != null) { val o = q.with; for ((c, h) in intArrayOf(o.ground, o.growth, o.path, o.rock, o.rockDark, 0, o.crystal).withIndex()) System.arraycopy(hex(h), 0, passC, c * 3, 3); caveGlow(hex(o.crystal), hex(o.rock)).copyInto(passC, 15) } } }
        regioned = w.regions
        w.regions?.let { r -> landHere = r.of(arc); landBy = r.beside(arc); val l = w.look(arc); if (l !== felt) { felt = l; wear(l) } }
    }
    private var regioned: com.woodlandweave.run.world.Regions? = null; private val shareAt = DoubleArray(8)
    private var passing: CourseWorld.Pass? = null; private val passC = FloatArray(21)
    private fun caveGlow(crystal: FloatArray, rock: FloatArray) = FloatArray(3) { .15f + .17f * crystal[it] + .10f * rock[it] }
    /** The colour [c] (0..2) of the crystals' light at (x, z). */
    fun crystalAt(x: Double, z: Double, c: Int): Float { regioned?.let { r -> return Signs.table[com.woodlandweave.run.world.Waymarks.land(r.list[r.most(x, z, shareAt)].look) * 4 + c] * .55f }; val q = passing ?: return crystal[c]; val k = q.other(x, z).toFloat(); return crystal[c] + (passC[18 + c] - crystal[c]) * k }
    private var felt: com.woodlandweave.run.world.LookSpec? = null
    /** The colours of a land for all that is drawn in one colour. */
    private fun wear(q: com.woodlandweave.run.world.LookSpec) {
        cSoil = hex(q.ground); cGrow = hex(q.growth); cPath = hex(q.path); cRock = hex(q.rock); cDark = hex(q.rockDark); crystal = hex(q.crystal)
        val lf = hex(q.leaf); leaf = FloatArray(3) { lf[it] * .20f + .62f * (lf[it] * .72f + .28f * (lf[0] * .21f + lf[1] * .72f + lf[2] * .07f)) }; crown = FloatArray(3) { Palette.crown[it] * .5f + lf[it] * .10f }
    }

    // ---- uploads ----

    /** The ground that is on its way to the GPU, and how many of its rows are there. */
    private var next: Terrain? = null; private var nextRow = 0
    private var hb: FloatBuffer? = null; private var lb: ByteBuffer? = null
    /** Sends the ground [t] ahead, a part of it a call; true when all of it is there and [show] will cost nothing. */
    fun ahead(t: Terrain, parts: Int = 8): Boolean {
        if (shown === t) return true
        if (next !== t) { next = t; nextRow = 0; heightT.begin(t.nx, t.nz); lookT.begin(t.nx, t.nz) }
        if (nextRow >= t.nz) return true
        val n = min(t.nz - nextRow, (t.nz + parts - 1) / parts); val m = n * t.nx
        val h = hb?.takeIf { it.capacity() >= m } ?: GlUtil.floatBuffer(m).also { hb = it }; val l = lb?.takeIf { it.capacity() >= m * 4 } ?: ByteBuffer.allocateDirect(m * 4).order(ByteOrder.nativeOrder()).also { lb = it }
        h.clear(); h.put(t.h, nextRow * t.nx, m).flip(); l.clear(); l.put(t.look, nextRow * t.nx * 4, m * 4).flip()
        heightT.rows(nextRow, n, h); lookT.rows(nextRow, n, l); nextRow += n
        if (m > 40000) { hb = null; lb = null }   // (a whole course at once: such big ones are not kept)
        return nextRow >= t.nz
    }

    /** Puts the ground [t] on the GPU (its heights, its look), when it is not there already. */
    fun show(t: Terrain) {
        if (shown === t) return
        while (!ahead(t, 1)) { }
        heightT.swap(); lookT.swap(); shown = t; next = null
        val cx = (t.nx - 1) / Terrain.CHUNK; val cz = (t.nz - 1) / Terrain.CHUNK
        chunkLow = FloatArray(cx * cz); chunkHigh = FloatArray(cx * cz)
        for (j in 0 until cz) for (i in 0 until cx) {
            var lo = 1e9f; var hi = -1e9f
            for (b in 0..Terrain.CHUNK) for (a in 0..Terrain.CHUNK) { val h = t.h[(j * Terrain.CHUNK + b) * t.nx + i * Terrain.CHUNK + a]; if (h < lo) lo = h; if (h > hi) hi = h }
            chunkLow[j * cx + i] = lo; chunkHigh[j * cx + i] = hi
        }
    }
    /** The mask of a course without a pipe: water everywhere. */
    private var dryTex = 0
    private fun dry(): Int { if (dryTex == 0) { val t = IntArray(1); GL.glGenTextures(1, t, 0); dryTex = t[0]; GL.glActiveTexture(GL.GL_TEXTURE1); GL.glBindTexture(GL.GL_TEXTURE_2D, dryTex); val b = ByteBuffer.allocateDirect(4); b.put(byteArrayOf(-1, -1, -1, -1)).position(0)
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, 1, 1, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, b); nearest() }; return dryTex }
    internal fun nearest() {
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
    }

    /**
     * What a course has besides its ground, on its way to the GPU: some hundred small steps (a wall, a stretch of the crystals, the trees' places...), a few a frame ([step]), while the one before it is
     * still in the picture. Until 5.9.3 all of it (five to eight megabytes) went up in the one frame in which the course was changed.
     */
    private inner class Kit(val w: CourseWorld) {
        val parts = ArrayList<Part>(); var marks: Part? = null; var crystals: Part? = null; var posts: Part? = null; val falls = ArrayList<Part>(); val lava = ArrayList<Part>(); val water = ArrayList<Part>()
        var groves: List<Grove> = emptyList(); val vao = IntArray(6); val buf = IntArray(13); val idx = IntArray(6); var mask = 0; val box = FloatArray(3)
        private val places = maker.submit(Callable { places(w) }); private val todo = ArrayDeque<() -> Unit>()
        init {
            for (q in w.solids) todo += { parts += Part(q.stuff, q) }
            todo += { marks = Part(Stuff.RIBBON, w.placed.marks) }; w.placed.crystals?.let { q -> todo += { crystals = Part(Stuff.ROCK, q) } }; w.placed.posts?.let { q -> todo += { posts = Part(Stuff.ROCK, q) } }
            for (q in w.placed.falls) todo += { falls += Part(Stuff.GLASS, q.sheet) }; for (q in w.lava?.solids ?: emptyList()) todo += { lava += Part(Stuff.LAVA, q) }; for (q in w.waters) todo += { water += Part(Stuff.GLASS, disk(q)) }
            w.lakeMask?.let { k -> todo += { mask(k) } }; todo += { soil(w.spec.look.soil) }; w.regions?.let { r -> for (q in r.list) todo += { soil(q.look.soil) }; for (q in 0..1) todo += { shares(r, q) } }; for (k in 0 until 7) todo += { plant(k) }
        }
        val done get() = todo.isEmpty()
        /** One small step. [wait]: also for what another thread still works at (else it is asked again later). */
        fun step(wait: Boolean): Boolean { if (todo.isEmpty()) return false; if (todo.size == 7 && !wait && !places.isDone) return false; todo.removeFirst()(); return true }
        /** The map of the lands' shares (four of them in each of two textures). */
        val lands = IntArray(2)
        private fun shares(r: com.woodlandweave.run.world.Regions, q: Int) {
            GL.glGenTextures(1, lands, q); val b = ByteBuffer.allocateDirect(r.map[q].size).order(ByteOrder.nativeOrder()); b.put(r.map[q]).position(0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, lands[q])
            GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, r.nx, r.nz, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, b); nearest(); LoadLog.up(r.map[q].size)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        }
        private fun mask(k: com.woodlandweave.run.world.LakeMask) {
            val id = IntArray(1); GL.glGenTextures(1, id, 0); mask = id[0]; val b = ByteBuffer.allocateDirect(k.data.size).order(ByteOrder.nativeOrder()); b.put(k.data).position(0)
            GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, mask); GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, 1)
            GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_R8, k.n, k.n, 0, GL.GL_RED, GL.GL_UNSIGNED_BYTE, b); GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, 4); nearest(); LoadLog.up(k.data.size)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            box[0] = (k.x0 - k.step / 2).toFloat(); box[1] = (k.z0 - k.step / 2).toFloat(); box[2] = (1.0 / (k.n * k.step)).toFloat()
        }
        /** The far trees: first where they stand (made on the other thread), then the three species, each at two levels. */
        private fun plant(step: Int) {
            val (at, fb) = places.get(); if (fb == null) return
            if (step == 0) { groves = at; GL.glGenVertexArrays(6, vao, 0); GL.glGenBuffers(13, buf, 0); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[12]); GL.glBufferData(GL.GL_ARRAY_BUFFER, fb.capacity() * 4, fb, GL.GL_STATIC_DRAW); LoadLog.up(fb.capacity() * 4); return }
            val k = step - 1; val (v, ix) = Geo.farTree(k % 3, 1 + k / 3); idx[k] = ix.size
            val vb = GlUtil.floatBuffer(v.size); vb.put(v).position(0)
            val ib = ByteBuffer.allocateDirect(ix.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer(); ib.put(ix).position(0)
            GL.glBindVertexArray(vao[k])
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buf[k * 2]); GL.glBufferData(GL.GL_ARRAY_BUFFER, v.size * 4, vb, GL.GL_STATIC_DRAW); LoadLog.up(v.size * 4 + ix.size * 2)
            GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 4, GL.GL_FLOAT, false, 28, 0); GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 3, GL.GL_FLOAT, false, 28, 16)
            for (a in 2..5) { GL.glEnableVertexAttribArray(a); GL.glVertexAttribDivisor(a, 1) }
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buf[k * 2 + 1]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, ix.size * 2, ib, GL.GL_STATIC_DRAW)
            GL.glBindVertexArray(0)
        }
        fun release() {
            parts.forEach { it.release() }; marks?.release(); crystals?.release(); posts?.release(); falls.forEach { it.release() }; water.forEach { it.release() }; lava.forEach { it.release() }
            if (vao[0] != 0) { GL.glDeleteVertexArrays(6, vao, 0); GL.glDeleteBuffers(13, buf, 0) }; if (mask != 0) GL.glDeleteTextures(1, intArrayOf(mask), 0); if (lands[0] != 0) GL.glDeleteTextures(2, lands, 0)
        }
    }
    private var kit: Kit? = null; private var coming: Kit? = null
    private val maker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "groves").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }

    /** Brings course [w] up aside, for [ns] at most; true when it is all there and [show] will cost nothing. The one in the picture stays until then. */
    fun ahead(w: CourseWorld, ns: Long): Boolean {
        val until = System.nanoTime() + ns
        if (kit?.w !== w) {
            var k = coming; if (k?.w !== w) { k?.release(); k = Kit(w); coming = k }
            while (!k!!.done) { if (!LoadLog.load(LoadLog.Load.COURSE) { k.step(false) }) return false; if (System.nanoTime() > until) return false }
        }
        while (!LoadLog.load(LoadLog.Load.COURSE) { ahead(w.terrain, 48) }) if (System.nanoTime() > until) return false
        return true
    }

    /** Puts a whole course into the picture; the one before it goes. What is not up yet of it is brought up now. */
    fun show(w: CourseWorld) {
        show(w.terrain)
        if (world === w) return
        world = w
        val k = if (kit?.w === w) kit!! else (if (coming?.w === w) coming!! else Kit(w)).also { n -> LoadLog.load(LoadLog.Load.COURSE) { while (n.step(true)) { } }; kit?.release(); kit = n; if (coming === n) coming = null }
        parts = k.parts; marks = k.marks; crystals = k.crystals; posts = k.posts; falls = k.falls; lava = k.lava; water = k.water; groves = k.groves
        System.arraycopy(k.vao, 0, treeVao, 0, 6); System.arraycopy(k.buf, 0, treeBuf, 0, 13); System.arraycopy(k.idx, 0, treeIdx, 0, 6); maskTex = k.mask; System.arraycopy(k.box, 0, maskBox, 0, 3)
        val q = w.spec.look
        felt = null; wear(q); soil(q.soil)
    }
    internal fun disk(l: LakeSpec): Solid {
        val m = MeshMaker(Stuff.GLASS); val r = l.radius + 26.0; val rings = 10; val cols = 48
        for (i in 0..rings) for (c in 0..cols) { val a = 2 * PI * c / cols; val q = r * i / rings; m.v(l.x + cos(a) * q, l.level, l.z + sin(a) * q, 0.0, 0.0, 0.0) }
        m.sheet(0, rings + 1, cols + 1, true); return m.done(false)
    }
    /** All the trees of the course as far trees, sorted into groves that are culled as one, in each the three species one after the other. */
    private fun places(w: CourseWorld): Pair<List<Grove>, FloatBuffer?> {
        val cells = HashMap<Long, ArrayList<Int>>(); val ps = w.placed.plants
        for ((i, p) in ps.withIndex()) cells.getOrPut((Math.floor(p.x / GROVE).toLong() shl 32) xor (Math.floor(p.z / GROVE).toLong() and 0xffffffffL)) { ArrayList() }.add(i)
        if (ps.isEmpty()) return emptyList<Grove>() to null
        val out = ArrayList<Grove>(); val fb = GlUtil.floatBuffer(ps.size * TREE_FLOATS); var at = 0; val m = FloatArray(48); val ground = { x: Double, z: Double -> w.terrain.height(x, z) }
        for (c in cells.values) {
            var x0 = 1e9; var x1 = -1e9; var y0 = 1e9; var y1 = -1e9; var z0 = 1e9; var z1 = -1e9; val first = IntArray(3); val count = IntArray(3); val handfuls = ArrayList<Handful>()
            for (sp in 0..2) {
                first[sp] = at
                // (one corner of the grove after the other)
                for ((_, part) in c.filter { TreeStand.species(ps[it].x, ps[it].z) == sp }.groupBy { (Math.floor(ps[it].x / HANDFUL).toInt() and 3) * 4 + (Math.floor(ps[it].z / HANDFUL).toInt() and 3) }.toSortedMap()) { val q = part.map { ps[it] }; val from = at
                for (i in part) {
                    val p = ps[i]
                    x0 = min(x0, p.x); x1 = max(x1, p.x); y0 = min(y0, p.y); y1 = max(y1, p.y); z0 = min(z0, p.z); z1 = max(z1, p.z)
                    TreeStand.compose(m, 0, p.x, p.z, p.scale, ground)
                    for (r in 0..2) fb.put(m[32 + r]).put(m[36 + r]).put(m[40 + r]).put(m[44 + r])
                    val girth = sqrt((m[0] * m[0] + m[1] * m[1] + m[2] * m[2]) / (m[32] * m[32] + m[33] * m[33] + m[34] * m[34]))
                    fb.put(girth).put(Noise.dice(i, 3, 9).toFloat()); at++
                }
                handfuls += Handful(q.minOf { it.x }.toFloat() - 9, q.minOf { it.y }.toFloat() - 3, q.minOf { it.z }.toFloat() - 9, q.maxOf { it.x }.toFloat() + 9, q.maxOf { it.y }.toFloat() + 28, q.maxOf { it.z }.toFloat() + 9, from, at - from, sp) }
                count[sp] = at - first[sp]
            }
            out += Grove(x0.toFloat() - 9, y0.toFloat() - 3, z0.toFloat() - 9, x1.toFloat() + 9, y1.toFloat() + 28, z1.toFloat() + 9, first, count, handfuls)
        }
        fb.position(0); return out to fb
    }

    // ---- drawing ----

    internal fun use(p: Prog, f: CourseFrame, w: CourseWorld?) {
        GL.glUseProgram(p.id); snow(p)
        p.m("uVP", f.vp); GL.glUniform3f(p.loc("uCam"), f.camX, f.camY, f.camZ)
        p.v3("uFog", f.fog); p.v3("uSky", f.sky); p.v3("uGroundC", f.bounce); p.v3("uMoonDir", f.sunDir); p.v3("uMoon", f.sun); p.v3("uSunGlow", f.sunGlow); p.v3("uSunCol", f.sun)
        p.v3("uLampPos", f.lamp); p.v3("uLampCol", f.lampCol); p.f("uLampI", f.lampI); p.f("uLampSoft", f.lampSoft); p.f("uLights", f.lights)
        p.f("uFogNear", f.fogNear); p.f("uFogFar", f.fogFar); p.f("uHemi", f.hemi); p.f("uTime", f.time); p.f("uEncode", f.encode); p.f("uSnow", f.snow)
        p.v3("uZenith", f.zenith); p.v4("uAir", f.air[0], f.air[1], f.air[2], f.air[3]); GL.glUniform3fv(p.loc("uRidge[0]"), 3, f.ridge, 0); p.i("uHorizon", Light.HORIZON_UNIT)
        p.f("uCave", f.cave); p.v4("uDeep", f.deep[0], f.deep[1], f.deep[2], min(300f, f.fogFar)); if (w == null) p.f("uRoofs", 0f)
        passing.let { q -> if (w != null && q != null) p.v4("uPass", q.x.toFloat(), q.z.toFloat(), q.tx.toFloat(), q.tz.toFloat()) else p.v4("uPass", 0f, 0f, 0f, 0f) }
        if (w != null) p.v4("uMorph", f.morphHue, f.morphApart, f.time, 0f) else p.v4("uMorph", 0f, 0f, 0f, 0f)
        val l = if (w == null) null else if (w.waters.size == 1) w.waters[0] else w.waterBy(f.camX.toDouble(), f.camZ.toDouble(), 900.0); if (l != null) p.v4("uWater", l.x.toFloat(), l.z.toFloat(), (l.radius + 26).toFloat(), l.level.toFloat()) else p.v4("uWater", 0f, 0f, 0f, 0f)
    }
    // ---- the hills' shadow (world/HillShade.kt) ----
    private val hills = HillShade(); private val hillT = Staged(Light.HILL_UNIT, GL.GL_R16F, GL.GL_RED, GL.GL_FLOAT, smooth = true); private var hillVersion = -1; private var hillGoes = -1; private var hillRow = 0; private var hillNext = 0f; private var hillOf: Any? = null; private var hillB: FloatBuffer? = null; private val hillAt = FloatArray(4); private var hillMid = 0f; private var hillK = 0f
    /** Once a frame, before anything of the course [w] is drawn: the shade of the light that comes from [sun], [k] of it. */
    fun shadeOfHills(w: CourseWorld, sun: FloatArray, k: Float, dt: Double) { if (k <= 0f) { hillK = 0f; return }; hills.follow(w, sun, dt); shade(w, w.terrain, k, false) }
    /** The same for the piece [w] of the wilds (6.7.0). The next piece takes over from the one before; [thrown]: he was put somewhere else, the old one says nothing about the ground there. */
    fun shadeOfHills(w: WildPatch, sun: FloatArray, k: Float, dt: Double) {
        if (k <= 0f) { hillK = 0f; return }
        val had = hills.world as? WildPatch; val on = had != null && max(abs(had.x - w.x), abs(had.z - w.z)) < 150
        hills.follow(w, sun, dt, on) { HillShade.over(w.terrain, Footing.land(w), it) }; shade(w, w.terrain, k, on)
    }
    private fun shade(w: Any, t: Terrain, k: Float, on: Boolean) {
        val h = hills.heights
        if (h == null || hills.world !== w) { hillK = if (on && hillOf === hills.world) k * hills.strength else 0f; return }
        if (hillVersion != hills.version || hillT.tex == 0) LoadLog.load(LoadLog.Load.HILLS) {
            val first = hillT.tex == 0 || hillOf !== w && !on
            if (hillGoes != hills.version) { hillGoes = hills.version; hillRow = 0; hillNext = ((t.low + t.high) / 2).toFloat(); hillT.begin(t.nx, t.nz) }
            // (the sun has gone on a little: the new shade goes up in parts, the old one stays until then)
            do {
                val n = min(t.nz - hillRow, if (first) t.nz else (t.nz + 23) / 24); val m = n * t.nx; val b = hillB?.takeIf { it.capacity() >= m } ?: GlUtil.floatBuffer(m).also { hillB = it }
                b.clear(); val o = hillRow * t.nx; for (q in 0 until m) b.put(h[o + q] - hillNext); b.flip(); hillT.rows(hillRow, n, b); hillRow += n
            } while (first && hillRow < t.nz)
            if (hillRow >= t.nz) {
                hillT.swap(); hillVersion = hillGoes; hillMid = hillNext; hillOf = w; if (first) hillB = null
                val e = Terrain.STEP; hillAt[0] = (t.x0 - e / 2).toFloat(); hillAt[1] = (t.z0 - e / 2).toFloat(); hillAt[2] = (1 / (t.nx * e)).toFloat(); hillAt[3] = (1 / (t.nz * e)).toFloat()
            }
        }
        hillK = k * hills.strength
    }
    /** The uniforms of Light.HILL_VS and HILL_FS ([on] false: no hill shades it). */
    fun hill(at: Int, sampler: Int, k: Int, on: Boolean = true) {
        GL.glUniform1i(sampler, Light.HILL_UNIT); GL.glUniform2f(k, hillMid, if (on) hillK else 0f)
        if (on && hillK > 0f) { GL.glUniform4f(at, hillAt[0], hillAt[1], hillAt[2], hillAt[3]); GL.glActiveTexture(GL.GL_TEXTURE0 + Light.HILL_UNIT); GL.glBindTexture(GL.GL_TEXTURE_2D, hillT.tex); GL.glActiveTexture(GL.GL_TEXTURE0) }
    }
    internal fun tex(unit: Int, id: Int) { GL.glActiveTexture(GL.GL_TEXTURE0 + unit); GL.glBindTexture(GL.GL_TEXTURE_2D, id) }
    internal fun grid(p: Prog, t: Terrain) { p.i("uHeight", HEIGHT_UNIT); p.i("uLook", LOOK_UNIT); p.v4("uGrid", t.x0.toFloat(), t.z0.toFloat(), Terrain.STEP.toFloat(), 0f); p.v2("uNodes", t.nx.toFloat(), t.nz.toFloat()); tex(HEIGHT_UNIT, heightT.tex); tex(LOOK_UNIT, lookT.tex) }

    /** For what is not ground: it is as dark as the ground under it. */
    private fun roofs(p: Prog, w: CourseWorld) { p.f("uRoofs", 1f); grid(p, w.terrain); GL.glActiveTexture(GL.GL_TEXTURE0) }

    /** Which chunks are seen, and how finely, from the camera. */
    private var order = LongArray(256)   // (what is drawn, the nearest first: distance, then which it is)
    private fun choose(f: CourseFrame, t: Terrain) {
        for (l in lattices) { l.n = 0; l.inst.clear() }
        val cx = (t.nx - 1) / Terrain.CHUNK; val cz = (t.nz - 1) / Terrain.CHUNK; val size = (Terrain.CHUNK * Terrain.STEP).toFloat()
        // near ones first: what they hide is not shaded
        var m = 0
        for (j in 0 until cz) for (i in 0 until cx) {
            val x = t.x0.toFloat() + i * size; val z = t.z0.toFloat() + j * size; val lo = chunkLow[j * cx + i]; val hi = chunkHigh[j * cx + i]
            val dx = max(max(x - f.camX, f.camX - x - size), 0f); val dz = max(max(z - f.camZ, f.camZ - z - size), 0f); val dy = max(max(lo - f.camY, f.camY - hi), 0f)
            val d = sqrt(dx * dx + dz * dz + dy * dy * 0.25f)
            val lod = if (d < DETAIL[0] * f.detail) 0 else if (d < DETAIL[1] * f.detail) 1 else if (d < DETAIL[2] * f.detail) 2 else 3
            if (d > f.fogFar + 60f || !seen(f, x, lo - 6f, z, x + size, hi + 1f, z + size)) continue
            if (m == order.size) { order = order.copyOf(m * 2) }
            order[m++] = (d * 16).toLong() shl 32 or (lod.toLong() shl 28) or (j.toLong() shl 14) or i.toLong()
        }
        java.util.Arrays.sort(order, 0, m)
        for (k in 0 until m) { val o = order[k]; val l = lattices[(o shr 28 and 3).toInt()]; if (l.n >= MAX_CHUNKS) continue
            l.inst.put(((o and 16383) * Terrain.CHUNK).toFloat()).put(((o shr 14 and 16383) * Terrain.CHUNK).toFloat()).put(l.step.toFloat()).put(0f); l.n++ }
    }
    private fun seen(f: CourseFrame, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Boolean {
        val pl = f.planes
        for (p in 0 until 5) { val a = pl[p * 4]; val b = pl[p * 4 + 1]; val c = pl[p * 4 + 2]; if (a * (if (a >= 0) x1 else x0) + b * (if (b >= 0) y1 else y0) + c * (if (c >= 0) z1 else z0) + pl[p * 4 + 3] < 0f) return false }
        return true
    }
    /** The same for a part that is drawn moved by ([sx], [sz]). */
    /** The lava's glow is seen through the fog, so far (m) beyond its end; there it is gone (LAVA_FS). Until 6.5.0 its sheets ended with the fog, and across the crater the lake was a glowing tent. */
    internal val LAVA_SHINES = 55f
    internal fun near(f: CourseFrame, p: Part, sx: Float, sz: Float, more: Float = 0f): Boolean { val dx = max(max(p.box[0] + sx - f.camX, f.camX - p.box[3] - sx), 0f); val dz = max(max(p.box[2] + sz - f.camZ, f.camZ - p.box[5] - sz), 0f); return dx * dx + dz * dz < (f.fogFar + more) * (f.fogFar + more) && seen(f, p.box[0] + sx, p.box[1], p.box[2] + sz, p.box[3] + sx, p.box[4], p.box[5] + sz) }
    /** A soil's texture (uploaded the first time it is asked for), and the rock's. */
    /** The soil [name]: it is there already ([soilsAhead]); if not yet, what is missing of it is done now. */
    internal fun soil(name: String): Int { soils[name]?.let { return it }; return LoadLog.load(LoadLog.Load.SOIL) { val s = coming(name); while (s.step(512, true) == 0) { }; keep(name, s) } }
    /**
     * The soils of all the lands, unpacked on the other thread and brought up a strip of [rows] a frame. (Until 6.0.0 each was unpacked and sent up, 1 MB and its smaller sizes, in the very frame in which
     * a runner came near its land for the first time: 6.0.1.)
     */
    val soilsThere get() = soils.size >= SOILS.size
    fun soilsAhead(rows: Int) {
        if (soils.size >= SOILS.size) return
        val name = SOILS.first { it !in soils }; val s = coming(name)
        val id = LoadLog.load(LoadLog.Load.SOIL) { s.step(if (photographed) max(rows / 2, 8) else rows, false) }; if (id != 0) keep(name, s)   // (a photograph is twice as wide: as much of it a frame as of a drawn one)
    }
    private val soilsComing = HashMap<String, StagedPicture>()
    private fun coming(name: String): StagedPicture { if (soilsComing.isEmpty() && soils.isEmpty()) for (q in SOILS) soilsComing[q] = StagedPicture(maker, context, picture(q)); return soilsComing.getOrPut(name) { StagedPicture(maker, context, picture(name)) } }
    /** The life-like look (8.7.0): the grounds are photographs. The Dusk's crystal floor stays as it was drawn: there is no such thing to be photographed. */
    private var photographed = false; private fun picture(name: String) = if (photographed && name != "soil_neon") "real/$name.jpg" else "$name.jpg"
    /** The photograph of the snow; 0 without the life-like look. */
    private var snowTex = 0
    /** Its unit is nothing else's (the first of the second sixteen: every ES 3.0 phone has thirty-two for a program; the effects' shadow sampler has 4): a program that has to do with snow is told of it once a frame. */
    internal fun snow(p: Prog) { val at = p.loc("uSnowK"); if (at < 0) return; GL.glUniform1f(at, if (snowTex != 0) 1f else 0f); p.i("uSnowT", SNOW_UNIT); if (snowTex != 0) tex(SNOW_UNIT, snowTex) }
    /** The grounds of the life-like look, or the drawn ones. What is there already is exchanged at once: the picture of before stands over it and dissolves (GameRenderer.dress). */
    internal fun soilsOf(photos: Boolean) {
        if (snowTex != 0) { GL.glDeleteTextures(1, intArrayOf(snowTex), 0); snowTex = 0 }; if (photos) snowTex = GlUtil.assetTexture(context, "real/snow.jpg")
        if (photos == photographed) return
        photographed = photos; val had = soils.keys.toList(); if (had.isNotEmpty()) GL.glDeleteTextures(had.size, soils.values.toIntArray(), 0); soils.clear(); soilsComing.clear(); for (q in had) soil(q)
    }
    private fun keep(name: String, s: StagedPicture): Int { soils[name] = s.id; soilsComing.remove(name); return s.id }
    private val SOILS = CourseCatalog.specs.map { it.look.soil }.distinct()
    internal fun rock() = rockTex
    /** The rock everywhere: which picture. */
    internal fun rockOf(name: String) { if (rockTex != 0) GL.glDeleteTextures(1, intArrayOf(rockTex), 0); rockTex = GlUtil.assetTexture(context, name) }
    private fun near(f: CourseFrame, p: Part): Boolean { val dx = max(max(p.box[0] - f.camX, f.camX - p.box[3]), 0f); val dz = max(max(p.box[2] - f.camZ, f.camZ - p.box[5]), 0f); return dx * dx + dz * dz < f.fogFar * f.fogFar && seen(f, p.box[0], p.box[1], p.box[2], p.box[3], p.box[4], p.box[5]) }

    /** The element viewer's ground: the lit shader's own material over the baked grid; [set] fills its uniforms. */
    fun drawViewerGround(f: CourseFrame, program: Int, t: Terrain) {
        show(t); choose(f, t)
        val p = viewers.getOrPut(program) { Prog(program) }
        grid(p, t); GL.glActiveTexture(GL.GL_TEXTURE0)
        for (l in lattices) l.draw()
        GL.glBindVertexArray(0)
    }

    /** Everything solid: the ground, the rock, the ribbons, the crystals, the far trees, and the sky behind it all. */
    fun drawSolid(f: CourseFrame, w: CourseWorld) {
        val t = w.terrain; val k = w.spec.look
        choose(f, t)
        GL.glEnable(GL.GL_DEPTH_TEST); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_CULL_FACE)
        tex(0, soils[k.soil] ?: 0); tex(1, rockTex)
        if (f.shadowTex != 0) { tex(5, f.shadowTex); tex(Light.CROWN_UNIT, f.crownTex) }
        val fire = if (w.lava != null) 1f else 0f; val many = w.regions != null; if (many) landShaders(); val edge = if (w.spec.wild) NO_EDGE else Palette.raceEdge
        if (ground == null) farTrees(f, w)
        for (pass in 0..1) {
            val p = (if (many) (if (pass == 0) landSolid else landGround) else if (pass == 0) solid else if (byMouth(f, w)) bored else ground) ?: continue
            use(p, f, w); if (p === bored) { GL.glUniform4fv(p.loc("uMouth[0]"), 2, mouth, 0); GL.glUniform3fv(p.loc("uMouthN[0]"), 2, mouthN, 0) }
            p.i("uSoil", 0); p.i("uRock", 1); p.i("uShadow0", 5); p.i("uCrownMap", Light.CROWN_UNIT); hill(p.loc("uHillAt"), p.loc("uHill"), p.loc("uHillK"))
            p.v3("uCSoil", cSoil); p.v3("uCGrow", cGrow); p.v3("uCPath", cPath); p.v3("uCRock", cRock); p.v3("uCDark", cDark); p.v3("uEdge", edge); if (many) lay(p, w)
            p.f("uPulse", f.pulse); p.f("uFire", fire)
            p.v3("uVein", crystal); p.v3("uCaveGlow", caveGlow(crystal, cRock)); if (!many) GL.glUniform3fv(p.loc("uPassC[0]"), 7, passC, 0)
            GL.glUniform4fv(p.loc("uLocalPos[0]"), 4, f.localPos, 0); GL.glUniform4fv(p.loc("uLocalColor[0]"), 4, f.localColor, 0)
            val sv = f.shadowVp
            if (sv != null) { p.m("uLightVP0", sv); p.f("uShadowTexel", f.shadowTexel); p.v3("uShadowMid", f.shadowMid); p.v3("uCrownMid", f.crownMid); p.v3("uCrownScale", f.crownScale); p.v3("uCrownShift", f.crownShift); p.f("uShadowOn", 1f); p.f("uShadowK", f.shadowK) } else { p.f("uShadowOn", 0f); p.f("uShadowK", 0f) }
            fun kind(x: Float) = p.v4("uKind", x, (1.0 / k.soilScale).toFloat(), k.snow.toFloat(), 0.8f)
            if (pass == 0) {
                if (fire > 0f) { grid(p, t); GL.glActiveTexture(GL.GL_TEXTURE0) }
                for (s in arrayOf(Stuff.ROCK, Stuff.LAND, Stuff.RIBBON)) { kind(if (s == Stuff.ROCK) 1f else if (s == Stuff.LAND) 0f else 2f); for (q in parts) if (q.stuff == s && near(f, q)) q.draw() }
            } else { farTrees(f, w); use(p, f, w); tex(0, soils[k.soil] ?: 0); tex(1, rockTex); if (many) lay(p, w); if (f.shadowTex != 0) { tex(5, f.shadowTex); tex(Light.CROWN_UNIT, f.crownTex) }; kind(0f); grid(p, t); GL.glActiveTexture(GL.GL_TEXTURE0); for (l in lattices) l.draw() }
        }
        if (lava.isNotEmpty()) { use(lavaP, f, w); lavaP.i("uRock", 1); lavaP.f("uShine", .35f); tex(1, rockTex); roofs(lavaP, w); for (q in lava) if (near(f, q, 0f, 0f, LAVA_SHINES)) q.draw() }
        if (parts.any { it.stuff == Stuff.RIM && near(f, it) }) { use(rimP, f, w); rimP.v3("uEdge", Palette.raceEdge); for (q in parts) if (q.stuff == Stuff.RIM && near(f, q)) q.draw() }
        crystals?.let { if (near(f, it)) { use(crystalP, f, w); roofs(crystalP, w); crystalP.v3("uCrystal", crystal); GL.glUniform3f(crystalP.loc("uCrystalB"), passC[18], passC[19], passC[20]); it.draw() } }
        posts?.let { use(crystalP, f, w); roofs(crystalP, w); crystalP.v3("uCrystal", POST); crystalP.v3("uCrystalB", POST); it.draw() }
        // the sky, where nothing stands
        drawSky(f, w)
    }

    /** What lies behind everything, where nothing stands: the panorama and the sky over it (the wilds' too, with no [w]). */
    fun drawSky(f: CourseFrame, w: CourseWorld?) {
        use(skyP, f, w); skyP.m("uInvVp", f.invVp); skyP.f("uNight", f.night); skyP.f("uCloud", f.cloud); skyP.i("uRock", 1); tex(1, rockTex); GL.glUniform3f(skyP.loc("uSunCol"), f.sun[0] * f.disc, f.sun[1] * f.disc, f.sun[2] * f.disc)
        GL.glDepthFunc(GL.GL_LEQUAL); GL.glDepthMask(false); GL.glBindVertexArray(emptyVao); GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3); GL.glDepthMask(true); GL.glDepthFunc(GL.GL_LESS)
        GL.glBindVertexArray(0); GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    private fun farTrees(f: CourseFrame, w: CourseWorld) {
        if (treeVao[0] == 0) return
        val tone = FloatArray(3) { Palette.trunk[it] * .30f }
        // The nearest groves first: what they hide is not shaded. And a grove that is whole at its distance, no tree of it coming in or going out, is drawn without the screen of dots
        // (no pixel of it is thrown away then, so the GPU knows at once what lies behind it): the same picture for less (6.2.0).
        var m = 0; val far = f.treeFar + 1f
        for (g in groves.indices) { val q = groves[g]; val dx = max(max(q.x0 - f.camX, f.camX - q.x1), 0f); val dz = max(max(q.z0 - f.camZ, f.camZ - q.z1), 0f); val d2 = dx * dx + dz * dz
            if (d2 > far * far || !seen(f, q.x0, q.y0, q.z0, q.x1, q.y1, q.z1)) continue
            if (m == order.size) order = order.copyOf(m * 2); order[m++] = (sqrt(d2) * 16).toLong() shl 32 or g.toLong() }
        if (m == 0) return
        java.util.Arrays.sort(order, 0, m)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, treeBuf[12])
        val half = min(f.treeNear + 9f + TREE_LEVEL * f.detail, f.treeFar * .8f)
        var on: Prog? = null
        for (level in 0..1) for (whole in 0..1) {
            val x = if (level == 0) f.treeNear else half; val y = if (level == 0) f.treeNear + 9f else half + 12f; val z = if (level == 0) half else f.treeFar * .84f; val q = if (level == 0) half + 12f else f.treeFar
            var ready = false
            for (sp in 0..2) {
                var bound = false
                for (k in 0 until m) { val g = groves[(order[k] and 0xffffffffL).toInt()]
                    if (g.count[sp] == 0) continue
                    val dx = max(max(g.x0 - f.camX, f.camX - g.x1), 0f); val dz = max(max(g.z0 - f.camZ, f.camZ - g.z1), 0f); if (dx * dx + dz * dz > q * q) continue
                    val ex = max(kotlin.math.abs(g.x0 - f.camX), kotlin.math.abs(g.x1 - f.camX)); val ez = max(kotlin.math.abs(g.z0 - f.camZ), kotlin.math.abs(g.z1 - f.camZ)); val ey = max(kotlin.math.abs(g.y0 - f.camY), kotlin.math.abs(g.y1 - f.camY))
                    val most = ex * ex + ez * ez + ey * ey
                    if (most < x * x) continue   // (all of it nearer than this level begins)
                    val all = dx * dx + dz * dz > (y + 1f) * (y + 1f) && most < (z - 1f) * (z - 1f); if (all != (whole == 1)) continue
                    if (!ready) { val p = if (whole == 1) treeWholeP else treeP; ready = true
                        if (on !== p) { on = p; use(p, f, w); p.v3("uCrown", crown); p.v3("uLeafCol", leaf); p.v3("uTrunk", tone); p.f("uSnowLine", (felt ?: w.spec.look).snow.toFloat()); hill(p.loc("uHillAt"), p.loc("uHill"), p.loc("uHillK")) }
                        p.v4("uRange", x, y, z, q) }
                    if (!bound) { bound = true; GL.glBindVertexArray(treeVao[level * 3 + sp]) }
                    val o = g.first[sp] * TREE_FLOATS * 4
                    for (a in 0..2) GL.glVertexAttribPointer(2 + a, 4, GL.GL_FLOAT, false, TREE_FLOATS * 4, o + a * 16)
                    GL.glVertexAttribPointer(5, 2, GL.GL_FLOAT, false, TREE_FLOATS * 4, o + 48)
                    GL.glDrawElementsInstanced(GL.GL_TRIANGLES, treeIdx[level * 3 + sp], GL.GL_UNSIGNED_SHORT, 0, g.count[sp])
                }
            }
        }
        GL.glBindVertexArray(0)
    }

    // ---- the trees' shade ----
    private val shadeVao = IntArray(3); private val shadeIdx = IntArray(3); private var shadeP: Prog? = null
    /** Which trees throw their shade into a map round ([x], [z]) seen by [vp]: handfuls of a species standing together (an index into the places on the GPU, a count, the species), three numbers each. */
    fun throwers(vp: FloatArray, x: Double, z: Double, reach: Float): IntArray {
        val out = ArrayList<Int>()
        for (sp in 0..2) for (g in groves) { if (g.count[sp] == 0 || g.x0 > x + reach || g.x1 < x - reach || g.z0 > z + reach || g.z1 < z - reach) continue
            for (h in g.handfuls) if (h.species == sp) { val dx = max(max(h.x0 - x, x - h.x1), 0.0); val dz = max(max(h.z0 - z, z - h.z1), 0.0); if (dx * dx + dz * dz < reach * reach && throwsInto(vp, h)) { out += h.first; out += h.count; out += h.species } } }
        return out.toIntArray()
    }
    /** Draws [all] of [throwers] from [from] on, until [faces] are drawn or all are; where it stopped. A thousand trees at once would be a hitch. */
    fun castTrees(vp: FloatArray, all: IntArray, from: Int, faces: Int): Int {
        if (treeVao[0] == 0 || from >= all.size) return all.size
        val p = shadeP ?: Prog(GlUtil.program(CourseShaders.TREE_SHADE_VS, Shaders.SHADOW_FS)).also { shadeP = it }
        if (shadeVao[0] == 0) { GL.glGenVertexArrays(3, shadeVao, 0); val b = IntArray(6); GL.glGenBuffers(6, b, 0)
            for (sp in 0..2) { val (v, ix) = Geo.farTree(sp, 3); shadeIdx[sp] = ix.size; val vb = GlUtil.floatBuffer(v.size); vb.put(v).position(0); val ib = ByteBuffer.allocateDirect(ix.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer(); ib.put(ix).position(0)
                GL.glBindVertexArray(shadeVao[sp]); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, b[sp * 2]); GL.glBufferData(GL.GL_ARRAY_BUFFER, v.size * 4, vb, GL.GL_STATIC_DRAW); GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 4, GL.GL_FLOAT, false, 28, 0)
                for (a in 2..5) { GL.glEnableVertexAttribArray(a); GL.glVertexAttribDivisor(a, 1) }
                GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, b[sp * 2 + 1]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, ix.size * 2, ib, GL.GL_STATIC_DRAW) } }
        GL.glUseProgram(p.id); p.m("uLightVP", vp); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, treeBuf[12])
        var k = from; var done = 0; var on = -1
        while (k < all.size && done < faces) { val sp = all[k + 2]; val o = all[k] * TREE_FLOATS * 4; if (sp != on) { on = sp; GL.glBindVertexArray(shadeVao[sp]) }
            for (a in 0..2) GL.glVertexAttribPointer(2 + a, 4, GL.GL_FLOAT, false, TREE_FLOATS * 4, o + a * 16); GL.glVertexAttribPointer(5, 2, GL.GL_FLOAT, false, TREE_FLOATS * 4, o + 48)
            GL.glDrawElementsInstanced(GL.GL_TRIANGLES, shadeIdx[sp], GL.GL_UNSIGNED_SHORT, 0, all[k + 1]); done += shadeIdx[sp] / 3 * all[k + 1]; k += 3 }
        GL.glBindVertexArray(0); return k
    }
    /** Does the box, seen from the light, lie in the map at all? */
    private fun throwsInto(vp: FloatArray, g: Handful): Boolean {
        val x = (g.x0 + g.x1) / 2; val y = (g.y0 + g.y1) / 2; val z = (g.z0 + g.z1) / 2; val a = (g.x1 - g.x0) / 2; val b = (g.y1 - g.y0) / 2; val c = (g.z1 - g.z0) / 2
        for (k in 0..1) if (kotlin.math.abs(vp[k] * x + vp[4 + k] * y + vp[8 + k] * z + vp[12 + k]) > 1 + kotlin.math.abs(vp[k]) * a + kotlin.math.abs(vp[4 + k]) * b + kotlin.math.abs(vp[8 + k]) * c) return false
        return true
    }

    private val mouth = FloatArray(8); private val mouthN = FloatArray(6); private var mouthsOf: CourseWorld? = null
    /** Is a pipe's mouth so near that one sees how the ground meets it? (Only then is the ground drawn with the shader that cuts it off there: elsewhere it costs nothing.) */
    private fun byMouth(f: CourseFrame, w: CourseWorld): Boolean {
        mouths(w); for (e in 0..1) if (mouth[e * 4 + 3] > 0f) { val dx = mouth[e * 4] - f.camX; val dz = mouth[e * 4 + 2] - f.camZ; if (dx * dx + dz * dz < 260f * 260f) return true }
        return false
    }
    /** Where the pipe of the course opens (a course has one at the most), for the glass's shader. */
    private fun mouths(w: CourseWorld) {
        if (mouthsOf === w) return; mouthsOf = w; mouth.fill(0f)
        for (l in w.route.lines) for (r in l.runs(com.woodlandweave.run.world.Way.PIPE)) for (e in 0..1) {
            val i = l.wrap(if (e == 0) r.first else r.last); val s = if (e == 0) -1.0 else 1.0; val h = com.woodlandweave.run.world.PIPE_R
            mouth[e * 4] = (l.x[i] + l.ux[i] * h).toFloat(); mouth[e * 4 + 1] = (l.y[i] + l.uy[i] * h).toFloat(); mouth[e * 4 + 2] = (l.z[i] + l.uz[i] * h).toFloat(); mouth[e * 4 + 3] = h.toFloat() + .2f
            mouthN[e * 3] = (l.tx[i] * s).toFloat(); mouthN[e * 3 + 1] = (l.ty[i] * s).toFloat(); mouthN[e * 3 + 2] = (l.tz[i] * s).toFloat()
        }
    }

    /** What is seen through and stands behind the orbs: the marks, the water, the glass (after everything solid, before the orbs, so none of it ever covers them). */
    /** The white lines and signs painted on the way: while it is only shown (the look before a race, the menu's films) they are not there (8.0.5). */
    var painted = true
    fun drawClear(f: CourseFrame, w: CourseWorld, inside: Boolean) {
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false); GL.glDisable(GL.GL_CULL_FACE)
        if (painted) marks?.let { m -> use(markP, f, w); roofs(markP, w); markP.v3("uEdge", Palette.raceEdge); markP.v3("uHigh", Palette.forkHigh); markP.v3("uLow", Palette.forkLow); markP.v3("uCover", Palette.forkCover); 
            GL.glEnable(GL.GL_POLYGON_OFFSET_FILL); GL.glPolygonOffset(-2f, -4f); m.draw(); GL.glDisable(GL.GL_POLYGON_OFFSET_FILL) }
        fun glass() { var on = false; for (q in parts) if (q.stuff == Stuff.GLASS && near(f, q)) { if (!on) { use(glassP, f, w); glassP.v3("uEdge", Palette.raceEdge); glassP.f("uInside", if (inside) 1f else 0f); mouths(w); GL.glUniform4fv(glassP.loc("uMouth[0]"), 2, mouth, 0); GL.glUniform3fv(glassP.loc("uMouthN[0]"), 2, mouthN, 0); on = true }; q.draw() } }
        fun lake() { for ((q, part) in water.withIndex()) if (near(f, part)) { use(waterP, f, w); val l = w.waters[q]; waterP.v4("uWater", l.x.toFloat(), l.z.toFloat(), (l.radius + 26).toFloat(), l.level.toFloat())
            waterP.i("uSoil", 0); tex(0, rockTex); waterP.i("uMask", 1); tex(1, if (maskTex != 0) maskTex else dry()); waterP.v3("uMaskBox", if (maskTex != 0) maskBox else NO_EDGE); grid(waterP, w.terrain); part.draw() } }
        // The water first, always: the glass itself knows whether there is water before it (6.4.2; it lay over the glass seen in through a mouth, and cut the pipe level with the lake)
        lake(); glass()
        GL.glBindVertexArray(0); GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
    }

    /** The falls: over the orbs behind them, as falling water is. */
    fun drawFalls(f: CourseFrame, w: CourseWorld) {
        if (falls.isEmpty()) return
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false); GL.glDisable(GL.GL_CULL_FACE)
        use(fallP, f, w); roofs(fallP, w); fallP.i("uRock", 1); tex(1, rockTex); for (q in falls) if (near(f, q)) q.draw()
        GL.glBindVertexArray(0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
    }

    /** The glows round the orbs: [n] of them in [d], [GLOW] numbers each: where (3), the ground's up (3), how high over it, the radius, the colour (3), the strength. */
    fun drawGlows(f: CourseFrame, d: FloatArray, n: Int, right: FloatArray, up: FloatArray) {
        if (n == 0) return
        GL.glUseProgram(glowP.id); glowP.m("uVP", f.vp); GL.glUniform3f(glowP.loc("uCam"), f.camX, f.camY, f.camZ); glowP.v3("uRight", right); glowP.v3("uUp", up); glowP.f("uEncode", f.encode)
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE); GL.glDepthMask(false); GL.glDisable(GL.GL_CULL_FACE); GL.glBindVertexArray(emptyVao)
        for (i in 0 until n) {
            val o = i * GLOW
            GL.glUniform3f(glowP.loc("uAt"), d[o], d[o + 1], d[o + 2]); GL.glUniform3f(glowP.loc("uGround"), d[o + 3], d[o + 4], d[o + 5]); glowP.f("uHigh", d[o + 6]); glowP.f("uSize", d[o + 7])
            GL.glUniform3f(glowP.loc("uCol"), d[o + 8], d[o + 9], d[o + 10]); glowP.f("uAlpha", d[o + 11]); GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        }
        GL.glBindVertexArray(0); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
    }

    /** The rush of the air: [k] 0..1 how much of it, going past with ([gx], [gy], [gz]) (the way of the eye, a unit), each mote [long] m long, in the air round [mid]. */
    fun drawRush(f: CourseFrame, gx: Float, gy: Float, gz: Float, mid: FloatArray, long: Float, k: Float, count: Int) {
        if (k <= 0.01f) return
        GL.glUseProgram(rushP.id); rushP.m("uVP", f.vp); GL.glUniform3f(rushP.loc("uCam"), f.camX, f.camY, f.camZ); GL.glUniform3f(rushP.loc("uGo"), gx, gy, gz); rushP.v3("uMid", mid); rushP.f("uLong", long); rushP.f("uK", k)
        rushP.v3("uCol", FloatArray(3) { .16f + (.55f * f.sky[it] * f.hemi + .10f * f.fog[it]) * (1f - .6f * f.cave) }); rushP.f("uEncode", f.encode)
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE); GL.glDepthMask(false); GL.glDisable(GL.GL_CULL_FACE); GL.glBindVertexArray(emptyVao)
        GL.glDrawArraysInstanced(GL.GL_TRIANGLE_STRIP, 0, 4, count)
        GL.glBindVertexArray(0); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
    }

    /** The solids near the orb into the shadow map (their vertices are in the world: the instance matrix is the identity). */
    fun castShadows(x: Double, z: Double, reach: Float) = cast(parts, x, z, reach, 0f, 0f)
    /** [parts] into the shadow map, moved by ([sx], [sz]) (a cave of the wilds, WildsRenderer.castShadows). */
    internal fun cast(parts: List<Part>, x: Double, z: Double, reach: Float, sx: Float, sz: Float) {
        for (a in 0..2) GL.glVertexAttrib4fv(3 + a, UNIT[a], 0); moved[0] = sx; moved[2] = sz; GL.glVertexAttrib4fv(6, moved, 0)
        for (q in parts) if (q.stuff != Stuff.GLASS && q.box[0] + sx < x + reach && q.box[3] + sx > x - reach && q.box[2] + sz < z + reach && q.box[5] + sz > z - reach) q.draw()
        GL.glBindVertexArray(0)
    }
    private val moved = floatArrayOf(0f, 0f, 0f, 1f)
    private val UNIT = Array(4) { r -> FloatArray(4) { if (it == r) 1f else 0f } }
}
