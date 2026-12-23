/*
 * Woodland Weave Run - sim/Footing.kt
 * Which ground the game stands on. In a race it is the course's own baked terrain. In the running modes it is the wilds (world/Wilds.kt): a patch of 384 m round
 * the runner, baked from the world's formula on the grid that is drawn, so what is seen is what is run on ([groundHeight]); the next patch is made
 * off the game's thread and is exactly the same wherever the two overlap.
 *
 * The runner's simulation is flat (x, z) and stays so: all heights are here. The one place where two heights lie over each other is a cave: whether he is in it or on its
 * hill is kept by [track], which also keeps him between the walls.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Terrain
import com.woodlandweave.run.world.TerrainPatch
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import com.woodlandweave.run.world.mix
import com.woodlandweave.run.world.ramp
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A cave near the runner, and how far the runner's round of the world is from the cave's own (m). */
class NearCave(val cave: WildCave, val sx: Double, val sz: Double)

/**
 * A piece of the wilds as it is stood on and drawn. Its terrain's look bytes: the share of the land [b], the share of the land [c] (the rest is the old wood), snow, and
 * how dark it is (a cave). [hot]: the volcano reaches into it, and the third byte says how warm the ground is by its lava (no snow lies there).
 */
class WildPatch(val x: Double, val z: Double, val terrain: Terrain, val b: Int, val c: Int, val caves: List<NearCave>, val hot: Boolean = false)

object Footing {
    /** The ground of the moment; null: the wilds' formula alone (nothing is drawn yet, or a test). */
    @Volatile var terrain: Terrain? = null
        private set
    /** The piece of the wilds round the runner (null in a race). */
    @Volatile var patch: WildPatch? = null
        private set
    /** The runner is on the hill over a cave, not in it. What lies over a cave counts as the hill's surface then, else as the cave's floor. */
    @Volatile var top = false
        private set
    /** The cave he is in or on right now. */
    private var at: NearCave? = null
    /** The cave he is in, between its walls; null on its hill and in the open. */
    val inside: NearCave? get() = if (top) null else at
    private var lastY = Double.NaN; private var lastX = 0.0; private var lastZ = 0.0
    /** Counts up whenever [top] changes: the trees round him are looked through again then (those of the hill, or the cave's stones). */
    var level = 0; private set

    private const val CHUNKS = 6
    /** The next patch is begun when he is this far from the middle of the one he is on, and has to be there at the second distance. */
    private const val BEGIN = 34.0; private const val NEED = 84.0
    private val baker by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "wilds").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    private var coming: Future<WildPatch>? = null

    /** Kept ready, so nobody waits for them: the piece the start lies on, and the one he was on before a race. */
    @Volatile private var home: WildPatch? = null; private var before: WildPatch? = null
    /** Reads the world and makes the start's piece; called once off the game's thread while the app opens. */
    fun prepare() { Wilds.wake(); home = bake(0.0, 0.0); Volcano.built }   // (and the volcano's own ground, so nobody waits for it on the way there)

    /** On the course in play. */
    fun course() { if (patch != null) before = patch; terrain = RaceTrack.world.terrain; patch = null; top = false; at = null; lastY = Double.NaN }

    /** The piece the next run starts on (sim/Starts.kt), kept until there is another next one. */
    @Volatile private var next: WildPatch? = null
    /** Makes it; not on the game's thread. */
    fun ahead(x: Double, z: Double) { next = baker.submit(Callable { bake(x, z) }).get() }

    /** Pieces ordered in advance: the places a black hole will throw him to. */
    private val ordered = ArrayList<Triple<Double, Double, Future<WildPatch>>>()
    /** Orders the ground at these places (a portal's), so it is there when he is. What was ordered before and not fetched is dropped. */
    fun expect(places: List<PortalStop>) {
        for (o in ordered) o.third.cancel(false); ordered.clear()
        for (q in places) ordered += Triple(q.x, q.z, baker.submit(Callable { bake(q.x, q.z) }))
    }
    /** Whether he could be put to (x, z) now without waiting for its ground. */
    fun ready(x: Double, z: Double): Boolean = patch == null || ordered.all { it.first != x || it.second != z || it.third.isDone }

    /** In the wilds round (x, z). */
    fun forest(x: Double, z: Double) {
        val p = patch; if (ordered.isNotEmpty()) for (o in ordered) if (max(abs(x - o.first), abs(z - o.second)) < 12 && (p == null || max(abs(x - p.x), abs(z - p.z)) > NEED)) {
            ordered.remove(o); coming = null; put(o.third.get()); return
        }
        forestNear(x, z)
    }
    private fun forestNear(x: Double, z: Double) {
        val p = patch; val d = if (p == null) 1e9 else max(abs(x - p.x), abs(z - p.z))
        if (d < BEGIN) return
        if (d > NEED) for (q in arrayOf(before, next, home)) if (q != null && max(abs(x - q.x), abs(z - q.z)) < BEGIN) { put(q); return }
        val c = coming
        if (c != null && (c.isDone || d > NEED)) {
            coming = null; val n = c.get()
            if (max(abs(x - n.x), abs(z - n.z)) < NEED) { put(n); return }
        }
        if (d > NEED) { put(bake(x, z)); return }
        if (coming == null) coming = baker.submit(Callable { bake(x, z) })
    }
    private fun put(p: WildPatch) { patch = p; terrain = p.terrain }
    fun none() { terrain = null; patch = null; top = false; at = null; lastY = Double.NaN }

    /** Makes the patch round (x, z): the world's heights, level spots under the gates, the caves' own ground, and the look. */
    fun bake(x: Double, z: Double): WildPatch {
        val reach = CHUNKS * Terrain.CHUNK * Terrain.STEP / 2 + 40
        class Flat(val x: Double, val z: Double, val y: Double, val r: Double)
        val flats = ArrayList<Flat>(); val seen = HashSet<String>()
        val step = 200.0
        for (i in -1..1) for (j in -1..1) {
            val qx = x + i * step; val qz = z + j * step
            for (g in gatesAround(qx, qz)) if (seen.add(g.id) && abs(g.x - x) < reach && abs(g.z - z) < reach) flats += Flat(g.x, g.z, Wilds.floor(g.x, g.z), 6.0)
            // (whether a day gate keeps clear of a survive gate is only told surely from close by: asked again at its own place, so every patch has the same ones)
            for (g in dayGatesAround(qx, qz)) if (seen.add(g.id) && abs(g.x - x) < reach && abs(g.z - z) < reach && dayGatesAround(g.x, g.z).any { it.id == g.id }) flats += Flat(g.x, g.z, Wilds.floor(g.x, g.z), 7.5)
        }
        val t = TerrainPatch.bake(x, z, CHUNKS) { a, b ->
            var y = Wilds.floor(a, b)
            for (f in flats) { val d = hypot(a - f.x, b - f.z); if (d < f.r * 2.7) y = mix(f.y, y, ramp(f.r, f.r * 2.7, d)) }
            y
        }
        // which lands: the old wood, and the two others there is most of
        val n = t.nx * t.nz; val s = FloatArray(Wilds.LANDS); val all = FloatArray(n * Wilds.LANDS); val sum = DoubleArray(Wilds.LANDS)
        for (k in 0 until n) { Wilds.shares(t.x0 + (k % t.nx) * Terrain.STEP, t.z0 + (k / t.nx) * Terrain.STEP, s); for (q in s.indices) { all[k * Wilds.LANDS + q] = s[q]; sum[q] += s[q] } }
        // near the volcano: how warm the ground is by the lava, instead of the snow
        val hot = Volcano.near(x, z, reach); val fire = if (hot) Volcano.built else null; val fi = if (fire == null) 0 else ((t.x0 - fire.terrain.x0 - Volcano.shiftX(x)) / Terrain.STEP).roundToInt(); val fj = if (fire == null) 0 else ((t.z0 - fire.terrain.z0 - Volcano.shiftZ(z)) / Terrain.STEP).roundToInt()
        fun warm(k: Int): Double { val f = fire ?: return 0.0; val i = k % t.nx + fi; val j = k / t.nx + fj; return if (i < 0 || j < 0 || i >= f.terrain.nx || j >= f.terrain.nz) 0.0 else f.field.heat[j * f.terrain.nx + i].toDouble() }
        sum[Wilds.WOOD] = -1.0; val b = sum.indices.maxByOrNull { sum[it] }!!; val had = sum[b]; sum[b] = -1.0; val c = sum.indices.maxByOrNull { sum[it] }!!
        for (k in 0 until n) {
            val o = k * Wilds.LANDS; for (q in s.indices) s[q] = all[o + q]
            val wood = s[Wilds.WOOD]; val sb = s[b]; val sc = if (had > 0) s[c] else 0f; val rest = max(0f, 1f - wood - sb - sc)
            t.look[k * 4] = ((sb + rest) * 255).roundToInt().coerceIn(0, 255).toByte(); t.look[k * 4 + 1] = (sc * 255).roundToInt().coerceIn(0, 255).toByte()
            t.look[k * 4 + 2] = (if (hot) warm(k) * 255 else Wilds.snow(t.h[k].toDouble(), s, t.x0 + (k % t.nx) * Terrain.STEP, t.z0 + (k / t.nx) * Terrain.STEP) * 255).roundToInt().toByte(); t.look[k * 4 + 3] = 0
        }
        // the caves' ground lies on the same grid (their squares are cut to it)
        val caves = Wilds.cavesNear(x, z, reach * 1.42).map { NearCave(it, it.shiftX(x), it.shiftZ(z)) }
        val before = t.h.copyOf()   // (a gate's level spot on the foot of a cave's hill stays level)
        for (q in caves) {
            val g = q.cave.built.ground.terrain; val i0 = ((g.x0 + q.sx - t.x0) / Terrain.STEP).roundToInt(); val j0 = ((g.z0 + q.sz - t.z0) / Terrain.STEP).roundToInt()
            for (j in max(0, j0)..min(t.nz - 1, j0 + g.nz - 1)) for (i in max(0, i0)..min(t.nx - 1, i0 + g.nx - 1)) { val e = (j - j0) * g.nx + i - i0; val k = j * t.nx + i; val fx = t.x0 + i * Terrain.STEP; val fz = t.z0 + j * Terrain.STEP; t.h[k] = (g.h[e] + (before[k] - Wilds.floor(fx, fz))).toFloat(); t.look[k * 4 + 3] = g.look[e * 4 + 1]; if (hot) q.cave.built.ground.lava?.let { f -> t.look[k * 4 + 2] = max(t.look[k * 4 + 2].toInt() and 255, (f.heat[e] * 255).toInt()).toByte() } }
        }
        t.low = t.h.min().toDouble(); t.high = t.h.max().toDouble()
        return WildPatch(x, z, t, b, c, caves, hot)
    }

    /** The height of the hill's surface over a cave at (x, z), NaN where there is none. */
    fun hill(x: Double, z: Double): Double {
        val p = patch ?: return Double.NaN
        for (q in p.caves) { val px = x - q.sx; val pz = z - q.sz; val i = q.cave.place(px, pz, WildCave.COVER); if (i >= 0 && q.cave.roofed(i)) return max(q.cave.top(i, q.cave.side, px, pz), p.terrain.height(x, z)) }   // (towards its edges the land itself comes up through it)
        return Double.NaN
    }
    /** How high the vault stands over the floor at (x, z) (m), 8 where there is none. */
    fun roof(x: Double, z: Double): Double { val p = patch ?: return 8.0; for (q in p.caves) { val i = q.cave.place(x - q.sx, z - q.sz, 4.0); if (i >= 0) return q.cave.built.line.roof[i] }; return 8.0 }
    /** How far (m) (x, z) is from a cave's walls when he is in it (9 in the open). */
    fun wallGap(x: Double, z: Double): Double { val h = inside ?: return 9.0; val i = h.cave.place(x - h.sx, z - h.sz, WildCave.COVER); return if (i < 0) 9.0 else h.cave.built.line.half[i] - 1.5 - abs(h.cave.side) }
    /** How dark it is where he is (0 in the open, 1 deep in a cave). */
    fun dark(x: Double, z: Double): Double { val p = patch ?: return 0.0; if (top) return 0.0; for (q in p.caves) { val i = q.cave.place(x - q.sx, z - q.sz, 4.0); if (i >= 0) return q.cave.built.line.dark[i] }; return 0.0 }

    /** After every step of the running modes: is he in a cave or on its hill, and if in it, he (and the Follow orb) stay between the walls. */
    fun track(s: Simulation, dt: Double) {
        val p = patch ?: return
        if (hypot(s.x - lastX, s.z - lastZ) > 12) { at = null; top = false; lastY = Double.NaN }   // he was put somewhere else (a new run): he stands on the open ground there
        var here: NearCave? = null; var i = -1
        for (q in p.caves) { val k = q.cave.place(s.x - q.sx, s.z - q.sz, WildCave.COVER); if (k >= 0) { here = q; i = k; break } }
        val was = top
        if (here != null) {
            val c = here.cave; val l = c.built.line
            if (at !== here || !c.roofed(i)) {   // he comes to it now (or is under its open roof): as high as he is
                val y = if (lastY.isNaN()) Double.NaN else lastY; val low = l.y[i]; val high = c.top(i, c.side, s.x - here.sx, s.z - here.sz)
                top = if (!c.roofed(i)) false else !y.isNaN() && abs(y - high) < abs(y - low)
            }
            if (!top) {
                val room = l.half[i] + WildCave.WALL
                // (5.1.0: beside a cave's open roof he may be coming down the bank: only who is between the walls is kept there. He was swept 15 m sideways into the cave.)
                if (abs(c.side) > room && (c.roofed(i) || abs(c.side) < room + 2.5)) { val over = (abs(c.side) - room) * min(1.0, dt * 14) * (if (c.side > 0) 1 else -1); val h = hypot(l.tx[i], l.tz[i]); s.x -= -l.tz[i] / h * over; s.z -= l.tx[i] / h * over }
            }
            at = here
        } else {
            at = null
            // from outside: does he look at its hill from as high up as the hill, or at its mouth from below?
            var best = 260.0 * 260.0; top = false
            for (q in p.caves) { val l = q.cave.built.line; val y = if (lastY.isNaN()) continue else lastY
                for (k in intArrayOf(q.cave.built.first, q.cave.built.last, (q.cave.built.first + q.cave.built.last) / 2)) { val dx = l.x[k] + q.sx - s.x; val dz = l.z[k] + q.sz - s.z; val d = dx * dx + dz * dz; if (d < best) { best = d; top = y > l.y[k] + l.roof[k] * .8 && d < 60.0 * 60.0 } } }
        }
        // Follow: he is between the walls and the orb is not (it went on over the hill as he came down through the open roof): behind the rock, where he cannot see it, it goes
        // in after all and is before him in the cave (5.1.0: the run ended there, the orb lost through a wall).
        val h = here
        if (s.mode == GameMode.FOLLOW && !top && h != null && i >= 0 && !s.foIntro && s.phase == Phase.RUNNING) {
            val c = h.cave; val l = c.built.line; val gap = hypot(s.fox - s.x, s.foz - s.z)
            if (abs(c.side) < l.half[i] + 2 && (c.roofed(i) || gap > 22) && c.beside(s.fox - h.sx, s.foz - h.sz) && c.place(s.fox - h.sx, s.foz - h.sz, 3.0) < 0) {
                val on = if (-sin(s.heading) * l.tx[i] - cos(s.heading) * l.tz[i] >= 0) 1 else -1
                var k = i; var d = 0.0; while (d < 15.0 && k + on in 0 until l.n) { d += hypot(l.x[k + on] - l.x[k], l.z[k + on] - l.z[k]); k += on }
                s.fox = l.x[k] + h.sx; s.foz = l.z[k] + h.sz; s.foh = atan2(-l.tx[k] * on, -l.tz[k] * on); s.foOmega = 0.0; s.foPathN = 0; s.foDrawOn = false
            }
        }
        if (s.mode == GameMode.FOLLOW && !top) for (q in p.caves) {
            val c = q.cave; val k = c.place(s.fox - q.sx, s.foz - q.sz, 7.0); if (k < 0) continue
            val l = c.built.line; val room = l.half[k] - .5
            if (abs(c.side) > room) { val over = (abs(c.side) - room) * min(1.0, dt * 8) * (if (c.side > 0) 1 else -1); val h = hypot(l.tx[k], l.tz[k]); s.fox -= -l.tz[k] / h * over; s.foz -= l.tx[k] / h * over }
        }
        shore(s, dt)
        if (top != was) level++
        lastX = s.x; lastZ = s.z; lastY = groundHeight(s.x, s.z)
    }

    private val off = DoubleArray(2)
    /**
     * The lava's shore: neither he nor the Follow orb gets into it. He is held off it as by a cave's wall and slides along; the orb also turns along it, whichever way it was going, so it
     * comes to the next crust (or round the lake) by itself.
     */
    private fun shore(s: Simulation, dt: Double) {
        val g = Volcano.gap(s.x, s.z)
        if (g < Volcano.SHORE) { Volcano.off(s.x, s.z, off); val k = (Volcano.SHORE - g) * min(1.0, dt * 14); s.x += off[0] * k; s.z += off[1] * k }
        if (s.mode != GameMode.FOLLOW) return
        val f = Volcano.gap(s.fox, s.foz)
        if (f < Volcano.SHORE_ORB + 5) {
            Volcano.off(s.fox, s.foz, off)
            val dx = -sin(s.foh); val dz = -cos(s.foh); val into = -(dx * off[0] + dz * off[1])
            if (into > -.1) { val side = if (dx * -off[1] + dz * off[0] >= 0) 1.0 else -1.0; val tx = -off[1] * side + off[0] * .25; val tz = off[0] * side + off[1] * .25; val turn = atan2(-tx, -tz) - s.foh; s.foh += atan2(sin(turn), cos(turn)) * min(1.0, dt * 3.5) }
            if (f < Volcano.SHORE_ORB) { val k = (Volcano.SHORE_ORB - f) * min(1.0, dt * 14); s.fox += off[0] * k; s.foz += off[1] * k }
        }
    }

    private fun steep(t: Terrain, x: Double, z: Double) = hypot(t.height(x + 1.5, z) - t.height(x - 1.5, z), t.height(x, z + 1.5) - t.height(x, z - 1.5)) > 3.0

    /** The trees as they stand in the wilds: [round] him (what he can run into), and [over] him (those on the hill over the cave he is in: only seen). */
    class Stand(val round: List<Tree>, val over: List<Tree>)
    /** Sorts [all] trees by the caves: none stands in a mouth, those over a cave stand on its hill, and in the cave itself every third is a pillar of stone (its id begins with 'p'). */
    fun stand(all: List<Tree>): Stand {
        val p = patch; val trees = if (p != null && p.hot) all.filter { Volcano.open(it.x, it.z) } else all   // (none by the lava, few on the rim)
        if (p == null || p.caves.isEmpty()) return Stand(trees, emptyList())
        val round = ArrayList<Tree>(trees.size); val over = ArrayList<Tree>()
        next@ for (t in trees) {
            for (q in p.caves) {
                val c = q.cave; val i = c.place(t.x - q.sx, t.z - q.sz, WildCave.COVER + 2)
                if (i < 0) { if (c.beforeMouth(t.x - q.sx, t.z - q.sz) || steep(p.terrain, t.x, t.z)) continue@next; continue }   // (nor on the broken banks of the cutting that leads to it)
                if (c.roofed(i)) (if (top) round else over) += t
                val l = c.built.line; val e = min(i - c.built.first, c.built.last - i)
                if (!top && c.roofed(i) && e > 5 && abs(c.side) < l.half[i] - 1.0 && hash((t.x * 4).toInt(), (t.z * 4).toInt(), 811) < .34) round += Tree(t.x, t.z, t.scale, "p" + t.id)
                continue@next
            }
            round += t
        }
        return Stand(round, over)
    }
}

/** Whether what stands there is a stone and not a tree (it is run into all the same). */
fun Tree.stone() = id[0] == 'p' || id[0] != 'c' && Wilds.stoneAt(x, z)

/** The ground's height at (x, z): on the very triangles that are drawn (on the hill over a cave when he is on it). */
fun groundHeight(x: Double, z: Double): Double {
    val t = Footing.terrain ?: return Wilds.floor(x, z)
    if (Footing.top) { val h = Footing.hill(x, z); if (!h.isNaN()) return h }
    return t.height(x, z)
}
/** Where a tree stands: over a cave always on its hill. */
fun treeGround(x: Double, z: Double, pillar: Boolean): Double {
    if (!pillar) { val h = Footing.hill(x, z); if (!h.isNaN()) return h }
    return Footing.terrain?.height(x, z) ?: Wilds.floor(x, z)
}
