/*
 * Woodland Weave Run - gl/WildsRenderer.kt
 * Draws the wilds (world/Wilds.kt) in the running modes' own light: the ground is the forest floor's shader (Shaders.LIT_FS, mode 3: the same lamp, moon, canopy
 * pools, shadows, day gate and fog as ever) with the lands' soils, rock, snow and water's edge laid into it (its WILD part); the caves' vaults and hills are drawn with the very same shader,
 * so nothing shows where the one ends and the other begins. The water, the falls and the crystals are the courses' (CourseShaders).
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.diag.LoadLog
import android.content.Context
import android.opengl.GLES30 as GL
import com.woodlandweave.run.CameraPose
import com.woodlandweave.run.sim.NearCave
import com.woodlandweave.run.sim.WildPatch
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.world.LakeSpec
import com.woodlandweave.run.world.LookSpec
import com.woodlandweave.run.world.Pond
import com.woodlandweave.run.world.Stuff
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot

class WildsRenderer(private val context: Context, private val course: CourseRenderer) {
    /** A cave on the GPU: its vault, its hill, its crystals..., brought up one after the other ([step]). */
    private class CaveParts(near: NearCave) {
        val solids = ArrayList<CourseRenderer.Part>(); var crystals: CourseRenderer.Part? = null; val falls = ArrayList<CourseRenderer.Part>(); val lava = ArrayList<CourseRenderer.Part>()
        val tint = Palette.linear(near.cave.built.spec.look.crystal); val stone = stoneOf(near.cave.built.spec.look); private val todo = ArrayDeque<() -> Unit>()
        init { val b = near.cave.built; for (q in b.solids) todo += { solids += CourseRenderer.Part(q.stuff, q) }; b.placed.crystals?.let { q -> todo += { crystals = CourseRenderer.Part(Stuff.ROCK, q) } }
            for (q in b.placed.falls) todo += { falls += CourseRenderer.Part(Stuff.GLASS, q.sheet) }; for (q in b.ground.lava?.solids ?: emptyList()) todo += { lava += CourseRenderer.Part(Stuff.LAVA, q) } }
        val done get() = todo.isEmpty()
        fun step() { if (todo.isNotEmpty()) todo.removeFirst()() }
        fun release() { solids.forEach { it.release() }; crystals?.release(); lava.forEach { it.release() }; falls.forEach { it.release() } }
    }
    /** From so far (m) before a cave's mouth on it is brought up: it is seen from some 100 m. */
    private val COMES = 175.0
    private var solidProg: CourseRenderer.Prog? = null; private val groundProgs = HashMap<Int, CourseRenderer.Prog>()
    private val caves = LinkedHashMap<Int, CaveParts>()
    private val water = HashMap<Pond, CourseRenderer.Part>(); private var dry = 0
    private var patch: WildPatch? = null
    /** The volcano's lake and rivers, brought up when it is near. */
    private var lava: ArrayList<CourseRenderer.Part>? = null; private var lavaSoon = 0   // (put right before it: more of it a frame)
    /** The water nearest to the runner, moved to his round of the world. */
    private var pond: Pond? = null; private var pondAt: LakeSpec? = null

    /** A new GL context: everything of the old one is gone. */
    fun create() { solidProg = null; groundProgs.clear(); caves.clear(); water.clear(); dry = 0; patch = null; lava = null }

    /** The shader of the vaults and hills, made with the ground's defines (they change with the graphics tier). */
    fun tier(defines: String) { groundProgs.clear(); solidProg?.let { GL.glDeleteProgram(it.id) }; solidProg = GlUtil.programOrNull(CourseShaders.WILD_SOLID_VS, Shaders.litFs(defines + DEFINE + "#define ONLY 3\n#define PLAIN\n")).takeIf { it != 0 }?.let { CourseRenderer.Prog(it) } }

    /** Brings the piece of the wilds the runner is on to the GPU. Its caves come up piece by piece, one piece a frame, the nearest first, and only when he comes near enough to see them soon (6.0.0). */
    fun show(p: WildPatch, x: Double, z: Double) {
        LoadLog.load(LoadLog.Load.GROUND) { course.show(p.terrain) }   // (here, before anything is drawn)
        val far = patch?.let { maxOf(abs(it.x - p.x), abs(it.z - p.z)) > 90 } ?: true   // (thrown somewhere else: all of it at once, nothing of it comes in late)
        if (far) lavaSoon = 30
        if (patch !== p) { patch = p; for (k in caves.keys.filter { k -> p.caves.none { it.cave.number == k } }) caves.remove(k)?.release() }
        if (far) for (c in p.caves) { val q = caves.getOrPut(c.cave.number) { CaveParts(c) }; if (hypot(x - c.sx - c.cave.x, z - c.sz - c.cave.z) < c.cave.len / 2 + COMES) LoadLog.load(LoadLog.Load.CAVE) { while (!q.done) q.step() } }
        else p.caves.filter { caves[it.cave.number]?.done != true }.minByOrNull { hypot(x - it.sx - it.cave.x, z - it.sz - it.cave.z) }?.let { c -> if (hypot(x - c.sx - c.cave.x, z - c.sz - c.cave.z) < c.cave.len / 2 + COMES) LoadLog.load(LoadLog.Load.CAVE) { caves.getOrPut(c.cave.number) { CaveParts(c) }.step() } }
        var best = 150.0; pond = null
        for (q in Wilds.ponds) { val d = hypot(Wilds.near(q.x - x), Wilds.near(q.z - z)) - q.reach; if (d < best) { best = d; pond = q } }
        pondAt = pond?.let { LakeSpec(x + Wilds.near(it.x - x), z + Wilds.near(it.z - z), it.reach, it.level, Wilds.WADE) }
    }

    /** How far (m) the eye is under the surface of the water by it, less than 0 over it. */
    fun over(c: CameraPose): Double { val l = pondAt ?: return -9.0; return if (hypot(c.ex - l.x, c.ez - l.z) < l.radius && Wilds.land(c.ex, c.ez) < l.level) l.level - c.ey else -9.0 }

    // The rock's colour goes over from land to land with the runner, as the leaves' does (GameRenderer.feelLand): it used to be the one of the land the piece of ground had most of, and jumped with
    // every new piece. A cave has its own land's, wherever he stands (5.9.0).
    private val rockNow = FloatArray(9); private var rockSet = false
    /** Once a frame: [share] is how much of each land there is round the runner, [k] how far this frame goes over to it. */
    fun feel(share: FloatArray, k: Float) {
        var sum = 0f; for (q in share.indices) if (q != Wilds.WOOD) sum += share[q]
        val b = patch?.b ?: return; val cut = k >= 1f || !rockSet; if (sum < .02f && !cut) return
        for (i in 0..8) { var v = 0f; if (sum < .02f) v = ROCKS[b][i] else for (q in share.indices) if (q != Wilds.WOOD) v += ROCKS[q][i] * share[q] / sum; rockNow[i] += (v - rockNow[i]) * (if (cut) 1f else k) }
        rockSet = true
    }

    /** The uniforms of the WILD part of the lit shader, for the ground ([rock] 0) or a cave's vault ([rock] 1). */
    private fun lay(p: CourseRenderer.Prog, w: WildPatch, rock: Float, stone: FloatArray = rockNow) {
        val b = CourseCatalog.specs[w.b].look; val c = CourseCatalog.specs[w.c].look
        // (units 3, 7, 8, 9: nothing else of the scene lives there while the ground is drawn)
        course.snow(p); p.i("uSoilB", 7); p.i("uSoilC", 8); p.i("uRockT", 9); course.tex(7, course.soil(b.soil)); course.tex(8, course.soil(c.soil)); course.tex(9, course.rock())
        fun soil(n: String, l: LookSpec) { val g = Palette.linear(l.ground); val r = Palette.linear(l.growth); GL.glUniform3fv(p.loc("$n[0]"), 3, floatArrayOf(g[0], g[1], g[2], r[0], r[1], r[2], (1.0 / l.soilScale).toFloat(), 0f, 0f), 0) }
        soil("uWB", b); soil("uWC", c)
        GL.glUniform3fv(p.loc("uWRock[0]"), 2, stone, 0)
        GL.glUniform3f(p.loc("uVein"), stone[6], stone[7], stone[8]); p.f("uRockAll", rock); p.f("uHot", if (w.hot) 1f else 0f)
        val l = pondAt; if (l != null) p.v4("uWater", l.x.toFloat(), l.z.toFloat(), l.radius.toFloat(), l.level.toFloat()) else p.v4("uWater", 0f, 0f, 0f, 0f)
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    /** The ground, with [program] (Shaders.LIT_FS with WILD) whose own uniforms are set already. */
    fun drawGround(f: CourseFrame, program: Int, w: WildPatch) {
        val p = groundProgs.getOrPut(program) { CourseRenderer.Prog(program) }
        lay(p, w, 0f); course.drawViewerGround(f, program, w.terrain)
    }

    val solid: Int get() = solidProg?.id ?: 0
    fun hasSolid(f: CourseFrame, w: WildPatch) = solidProg != null && w.caves.any { near(f, it) }
    private fun near(f: CourseFrame, c: NearCave) = hypot(f.camX - c.sx - c.cave.x, f.camZ - c.sz - c.cave.z) < c.cave.len / 2 + 60 + f.fogFar
    /** The vaults and the hills' surfaces over them, with [solid], whose own uniforms are set already. */
    fun drawSolid(f: CourseFrame, w: WildPatch) {
        val p = solidProg ?: return
        course.grid(p, w.terrain)
        for (c in w.caves) {
            val q = caves[c.cave.number] ?: continue; if (!near(f, c)) continue
            GL.glUniform3f(p.loc("uShift"), c.sx.toFloat(), 0f, c.sz.toFloat())
            for (s in arrayOf(Stuff.ROCK, Stuff.LAND)) { if (s == Stuff.ROCK) lay(p, w, 1f, q.stone) else lay(p, w, 0f); for (part in q.solids) if (part.stuff == s && course.near(f, part, c.sx.toFloat(), c.sz.toFloat())) part.draw() }
        }
        GL.glBindVertexArray(0)
    }

    /** The caves' vaults and the hills over them, into the shadow map (6.7.0): the sun comes in at the mouths and the openings only, and no tree of the hill throws its shadow through the rock. */
    fun castShadows(w: WildPatch, x: Double, z: Double, reach: Float) { for (c in w.caves) { val q = caves[c.cave.number] ?: continue; if (hypot(x - c.sx - c.cave.x, z - c.sz - c.cave.z) < c.cave.len / 2 + 60 + reach) course.cast(q.solids, x, z, reach, c.sx.toFloat(), c.sz.toFloat()) } }

    /** The volcano's lava: its lake, its rivers, the streams in its caves. */
    fun drawLava(f: CourseFrame, w: WildPatch) {
        if (!w.hot) return
        val from = Volcano.built.field.solids; val all = lava ?: ArrayList<CourseRenderer.Part>(from.size).also { lava = it }
        if (all.size < from.size) LoadLog.load(LoadLog.Load.LAVA) { for (k in 0 until (if (lavaSoon > 0) 12 else 2)) if (all.size < from.size) all += CourseRenderer.Part(Stuff.LAVA, from[all.size]) }   // (a few a frame: all at once was a hitch, 5.9.0)
        if (lavaSoon > 0) lavaSoon--
        val p = course.lavaP; course.use(p, f, null); p.i("uRock", 1); p.f("uShine", .82f); course.tex(1, course.rock()); GL.glDisable(GL.GL_CULL_FACE)   // (the running modes' fog is thick: it glows through it)
        fun draw(parts: List<CourseRenderer.Part>, x: Float, z: Float) { GL.glUniform3f(p.loc("uShift"), x, 0f, z); for (q in parts) if (course.near(f, q, x, z, course.LAVA_SHINES)) q.draw() }
        draw(all, Volcano.shiftX(f.camX.toDouble()).toFloat(), Volcano.shiftZ(f.camZ.toDouble()).toFloat())
        for (c in w.caves) if (near(f, c)) caves[c.cave.number]?.let { if (it.lava.isNotEmpty()) draw(it.lava, c.sx.toFloat(), c.sz.toFloat()) }
        GL.glUniform3f(p.loc("uShift"), 0f, 0f, 0f); GL.glBindVertexArray(0); GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    /** The crystals (solid), then the water and the falls (seen through), after everything solid. */
    fun drawClear(f: CourseFrame, w: WildPatch) {
        val l = pondAt; val q = pond
        for (c in w.caves) { val cr = caves[c.cave.number]?.crystals ?: continue; if (!near(f, c)) continue
            GL.glDisable(GL.GL_CULL_FACE); val p = course.crystalP; course.use(p, f, null); p.v3("uCrystal", caves[c.cave.number]!!.tint); GL.glUniform3f(p.loc("uShift"), c.sx.toFloat(), 0f, c.sz.toFloat()); cr.draw(); GL.glUniform3f(p.loc("uShift"), 0f, 0f, 0f) }
        GL.glEnable(GL.GL_BLEND); GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false); GL.glDisable(GL.GL_CULL_FACE)
        if (l != null && q != null && hypot(l.x - f.camX, l.z - f.camZ) < l.radius + f.fogFar) {
            val part = water.getOrPut(q) { LoadLog.load(LoadLog.Load.LAKE) { CourseRenderer.Part(Stuff.GLASS, course.disk(LakeSpec(q.x, q.z, q.reach - 26, q.level, 0.0))) } }
            if (dry == 0) { val t = IntArray(1); GL.glGenTextures(1, t, 0); dry = t[0]; GL.glBindTexture(GL.GL_TEXTURE_2D, dry); val b = ByteBuffer.allocateDirect(4); b.put(byteArrayOf(-1, -1, -1, -1)).position(0)
                GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, 1, 1, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, b); course.nearest() }
            val p = course.waterP; course.use(p, f, null); p.v4("uWater", l.x.toFloat(), l.z.toFloat(), l.radius.toFloat(), l.level.toFloat()); p.f("uWade", 5f); GL.glUniform3f(p.loc("uShift"), (l.x - q.x).toFloat(), 0f, (l.z - q.z).toFloat())
            p.i("uSoil", 0); course.tex(0, course.rock()); p.i("uMask", 1); course.tex(1, dry); GL.glUniform3f(p.loc("uMaskBox"), 0f, 0f, 0f); course.grid(p, w.terrain); part.draw(); p.f("uWade", 0f); GL.glUniform3f(p.loc("uShift"), 0f, 0f, 0f)
        }
        for (c in w.caves) { val fl = caves[c.cave.number]?.falls ?: continue; if (fl.isEmpty() || !near(f, c)) continue
            val p = course.fallP; course.use(p, f, null); p.i("uRock", 1); course.tex(1, course.rock()); GL.glUniform3f(p.loc("uShift"), c.sx.toFloat(), 0f, c.sz.toFloat()); for (x in fl) x.draw(); GL.glUniform3f(p.loc("uShift"), 0f, 0f, 0f) }
        GL.glBindVertexArray(0); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
    }

    companion object {
        const val DEFINE = "#define HILL\n#define WILD\n"
        /** A land's rock: lit, dark, and its crystals' light. */
        private fun stoneOf(l: LookSpec): FloatArray { val a = Palette.linear(l.rock); val b = Palette.linear(l.rockDark); val c = Palette.linear(l.crystal); return floatArrayOf(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]) }
        private val ROCKS by lazy { Array(Wilds.LANDS) { stoneOf(CourseCatalog.specs[it].look) } }
    }
}
