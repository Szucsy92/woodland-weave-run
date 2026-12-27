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

import com.woodlandweave.run.diag.LoadLog
import com.woodlandweave.run.world.Pond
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** A cave near the runner, and how far the runner's round of the world is from the cave's own (m). */
class NearCave(val cave: WildCave, val sx: Double, val sz: Double) {
    /** Its rock as the Follow orb goes round it (WildCave.rim), where it lies for him. */
    val rock: List<Tree> by lazy { (cave.rim + cave.banks).mapIndexed { k, r -> Tree(r[0] + sx, r[1] + sz, 1.0, "w${cave.number}:$k", r[2]) } }
    /** The faces at the ends of the hole in its roof, for the orb up on its hill. */
    val pit: List<Tree> by lazy { (cave.pit + cave.brink + cave.banks).mapIndexed { k, r -> Tree(r[0] + sx, r[1] + sz, 1.0, "h${cave.number}:$k", r[2]) } }
}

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

    private const val CHUNKS = 6; private const val LOOKS = 95.0
    /** The next patch is begun when he is this far from the middle of the one he is on, and has to be there at the second distance. */
    private const val BEGIN = 34.0; private const val NEED = 84.0
    /** The next one is made round a place so far (m) before him, the way he goes: it lasts longer, and nothing is made that he only leaves behind. Only when he is this far out is it waited for (its edge would come into sight). */
    private const val LEAD = 38.0; private const val LAST = 118.0
    private val baker by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "wilds").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    private var coming: Future<WildPatch>? = null

    /** Kept ready, so nobody waits for them: the piece the start lies on, and the one he was on before a race. */
    @Volatile private var home: WildPatch? = null; private var before: WildPatch? = null
    /** Reads the world and makes the start's piece; called once off the game's thread while the app opens. */
    fun prepare() { Wilds.wake(); home = bake(0.0, 0.0); Volcano.built }   // (and the volcano's own ground, so nobody waits for it on the way there)

    /** On the course in play. */
    fun course() { if (patch != null) before = patch; terrain = RaceTrack.world.terrain; patch = null; arriving = null; onGpu = false; top = false; at = null; lastY = Double.NaN }

    /** The piece the next run starts on (sim/Starts.kt), kept until there is another next one. */
    @Volatile private var next: WildPatch? = null
    /** ...and the one this run starts on: the next start is chosen in the very frame he starts from this one, and its ground took this one's place (he was made to wait 25 ms for it, 6.0.2). */
    @Volatile private var start: WildPatch? = null
    /** The piece the menu's film is at (sim/Film.kt); and the one the next run starts on. */
    var film: WildPatch? = null
    val atStart: WildPatch? get() = next ?: home
    /** Makes it; not on the game's thread. */
    fun ahead(x: Double, z: Double) = ahead(make(x, z))
    /** The ground round (x, z), worked out on the thread for it; whoever asks waits. */
    fun make(x: Double, z: Double): WildPatch = baker.submit(Callable { bakeAside(x, z) }).get()
    /** ...or it is made already (StartShelf). */
    fun ahead(p: WildPatch) { if (p !== next) { start = next; next = p } }

    /** Pieces ordered in advance: the places a black hole will throw him to. */
    private val ordered = ArrayList<Triple<Double, Double, Future<WildPatch>>>()
    /** Orders the ground at these places (a portal's), so it is there when he is. What was ordered before and not fetched is dropped. */
    fun expect(places: List<PortalStop>) {
        for (o in ordered) o.third.cancel(false); ordered.clear()
        for (q in places) ordered += Triple(q.x, q.z, baker.submit(Callable { bakeAside(q.x, q.z) }))
    }
    /** Whether he could be put to (x, z) now without waiting for its ground. */
    fun ready(x: Double, z: Double): Boolean = patch == null || ordered.all { it.first != x || it.second != z || it.third.isDone }

    /** Whoever looks at a place next stands on its open ground, or in the cave there (the element viewer). */
    fun low() { top = false; at = null; lastY = Double.NaN }

    /** In the wilds round (x, z). */
    fun forest(x: Double, z: Double, wayX: Double = 0.0, wayZ: Double = 0.0) {
        val p = patch; if (ordered.isNotEmpty()) for (o in ordered) if (max(abs(x - o.first), abs(z - o.second)) < 12 && (p == null || max(abs(x - p.x), abs(z - p.z)) > NEED)) {
            ordered.remove(o); coming = null; put(LoadLog.load(LoadLog.Load.WAIT) { o.third.get() }); return
        }
        forestNear(x, z, wayX, wayZ)
    }
    private fun forestNear(x: Double, z: Double, wayX: Double, wayZ: Double) {
        val p = patch; val d = if (p == null) 1e9 else max(abs(x - p.x), abs(z - p.z))
        // (made ahead of him, he comes to its middle first: only when he is past that, and going on, is the next one begun)
        if (d < BEGIN || p != null && d < NEED && coming == null && arriving == null && (x - p.x) * wayX + (z - p.z) * wayZ < 0) return
        if (d > NEED) for (q in arrayOf(film, before, start, next, home)) if (q != null && max(abs(x - q.x), abs(z - q.z)) < BEGIN) { put(q); return }
        val c = coming
        if (c != null && (c.isDone || d > LAST)) {
            coming = null; val n = if (c.isDone) c.get() else LoadLog.load(LoadLog.Load.WAIT) { c.get() }
            if (max(abs(x - n.x), abs(z - n.z)) < NEED) { if (d > LAST) put(n) else { arriving = n; waited = 0 }; return }
        }
        arriving?.let { n -> if (max(abs(x - n.x), abs(z - n.z)) > NEED) { arriving = null; onGpu = false } else { if (onGpu || ++waited > WAIT || d > LAST) put(n); return } }
        if (d > LAST) { put(LoadLog.load(LoadLog.Load.WAIT) { bake(x, z) }); return }
        if (coming == null) { val qx = x + wayX * LEAD; val qz = z + wayZ * LEAD; coming = baker.submit(Callable { bakeAside(qx, qz) }) }
    }
    private fun put(p: WildPatch) { patch = p; terrain = p.terrain; arriving = null; onGpu = false }

    /** The next piece is made; the renderer takes it to the GPU a part a frame and says so ([onGpu]), then he is put on it. (Nobody draws: after [WAIT] frames.) */
    var arriving: WildPatch? = null; private set
    var onGpu = false
    private var waited = 0
    private const val WAIT = 30
    fun none() { terrain = null; patch = null; arriving = null; onGpu = false; top = false; at = null; lastY = Double.NaN; orbTop = false; orbAt = null; orbY = Double.NaN; orbLow.clear() }

    private fun bakeAside(x: Double, z: Double): WildPatch { val t = System.nanoTime(); return bake(x, z).also { LoadLog.aside("ground", System.nanoTime() - t) } }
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
        // which lands: the old wood, and the two others there is most of near him (6.0.3: a third one far off counted as much, and another land's ground lay before his feet)
        val n = t.nx * t.nz; val s = FloatArray(Wilds.LANDS); val all = FloatArray(n * Wilds.LANDS); val sum = DoubleArray(Wilds.LANDS)
        for (k in 0 until n) { Wilds.shares(t.x0 + (k % t.nx) * Terrain.STEP, t.z0 + (k / t.nx) * Terrain.STEP, s); val near = 1 / (1 + (hypot(t.x0 + (k % t.nx) * Terrain.STEP - x, t.z0 + (k / t.nx) * Terrain.STEP - z) / LOOKS).pow(4)); for (q in s.indices) { all[k * Wilds.LANDS + q] = s[q]; sum[q] += s[q] * near } }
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
    /** The land of [p] as it stands, node by node: over a cave its hill, not the cave's floor (for the shadow the hills throw, world/HillShade.kt). Not on the game's thread. */
    fun land(p: WildPatch): FloatArray {
        val t = p.terrain; val out = t.h.copyOf(); val side = DoubleArray(1)
        for (q in p.caves) { val c = q.cave; val r = c.len / 2 + 60; val i0 = ((c.x + q.sx - r - t.x0) / Terrain.STEP).toInt().coerceIn(0, t.nx - 1); val i1 = ((c.x + q.sx + r - t.x0) / Terrain.STEP).toInt().coerceIn(0, t.nx - 1); val j0 = ((c.z + q.sz - r - t.z0) / Terrain.STEP).toInt().coerceIn(0, t.nz - 1); val j1 = ((c.z + q.sz + r - t.z0) / Terrain.STEP).toInt().coerceIn(0, t.nz - 1)
            for (j in j0..j1) for (i in i0..i1) { val x = t.x0 + i * Terrain.STEP - q.sx; val z = t.z0 + j * Terrain.STEP - q.sz; val on = c.place(x, z, WildCave.COVER, side); if (on >= 0 && c.roofed(on)) { val k = j * t.nx + i; out[k] = max(out[k], c.top(on, side[0], x, z).toFloat()) } } }
        return out
    }
    /** How high the vault stands over the floor at (x, z) (m), 8 where there is none. */
    fun roof(x: Double, z: Double): Double { val p = patch ?: return 8.0; for (q in p.caves) { val i = q.cave.place(x - q.sx, z - q.sz, 4.0); if (i >= 0) return q.cave.built.line.roof[i] }; return 8.0 }
    /** Room over the floor at (x, z) (m): in a cave under the vault's own curve there (SolidBuilder.cave); 8 in the open. For the eye behind his orb. */
    fun room(x: Double, z: Double): Double { val p = patch ?: return 8.0; if (top) return 8.0
        for (q in p.caves) { val c = q.cave; val i = c.place(x - q.sx, z - q.sz, 4.0); if (i < 0 || !c.roofed(i)) continue; val l = c.built.line; val u = (abs(c.side) / (l.half[i] + 4.5)).coerceAtMost(1.0); return 3.0 + max(0.0, l.roof[i] - 3.4) * kotlin.math.sqrt(1 - u * u) }
        return 8.0 }
    /** Is (x, z) in the rock beside the cave he is in? (For the eye behind his orb, where it is not on the way he came.) */
    fun rock(x: Double, z: Double): Boolean { val h = inside ?: return false; val i = h.cave.place(x - h.sx, z - h.sz, WildCave.COVER); return i >= 0 && h.cave.roofed(i) && abs(h.cave.side) > h.cave.built.line.half[i] + 3.4 }
    /** How far (m) (x, z) is from a cave's walls when he is in it (9 in the open). */
    fun wallGap(x: Double, z: Double): Double { val h = inside ?: return 9.0; val i = h.cave.place(x - h.sx, z - h.sz, WildCave.COVER); return if (i < 0) 9.0 else h.cave.built.line.half[i] - 1.5 - abs(h.cave.side) }
    /** How dark it is where he is (0 in the open, 1 deep in a cave). */
    fun dark(x: Double, z: Double): Double { val p = patch ?: return 0.0; if (top) return 0.0; for (q in p.caves) { val i = q.cave.place(x - q.sx, z - q.sz, 4.0); if (i >= 0) return q.cave.built.line.dark[i] }; return 0.0 }

    /** After every step of the running modes: is he in a cave or on its hill, and if in it, he (and the Follow orb) stay between the walls. */
    fun track(s: Simulation, dt: Double) {
        val p = patch ?: return
        if (hypot(s.x - lastX, s.z - lastZ) > 12) { at = null; top = false; lastY = Double.NaN }   // he was put somewhere else (a new run): he stands on the open ground there
        else if (!lastY.isNaN()) { val k = slope(s, dt); s.slopeK += (k - s.slopeK) * min(1.0, dt * 3.5) }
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
                val h = hypot(l.tx[i], l.tz[i]); val tx = l.tx[i] / h; val tz = l.tz[i] / h; val out = abs(c.side) - room; val sg = if (c.side > 0) 1 else -1
                // (5.7.0: comes he from the bank or from before the mouth against the rock beside the way, it stops him there and he slides along it to the way; he used to be swept in, up to 15 m in a blink)
                var way = 0; if (out > 1.0 && c.roofed(i)) for (d in 1..3) { if (way == 0 && (i - d < c.built.first || !c.roofed(i - d))) way = -d; if (way == 0 && (i + d > c.built.last || !c.roofed(i + d))) way = d }
                if (way != 0) {
                    val j = (i + way).coerceIn(0, l.n - 1); val on = (s.x - here.sx - l.x[i]) * tx + (s.z - here.sz - l.z[i]) * tz; val edge = (abs(l.s[j] - l.s[i]) - .5 * abs(l.s[j] - l.s[(j - (if (way > 0) 1 else -1)).coerceIn(0, l.n - 1)]) + .1) * (if (way > 0) 1 else -1)
                    val back = (edge - on).coerceIn(-14 * dt, 14 * dt); val slide = min(out, 8.0 * dt) * sg
                    s.x += tx * back + tz * slide; s.z += tz * back - tx * slide
                    // (and his way turns with it, towards the way in: he does not go on running at the rock)
                    val on2 = if (way < 0) 1.0 else -1.0; guide(s, tz * sg * 1.0 + tx * on2 * .5, -tx * sg * 1.0 + tz * on2 * .5, 2.4 * dt)
                } else if (out > 0 && (c.roofed(i) || out < 2.5)) { val over = min(out * min(1.0, dt * 14), 12.0 * dt) * sg; s.x += tz * over; s.z -= tx * over
                    if (out > .1) { val fwd = if (-sin(s.heading) * tx - cos(s.heading) * tz >= 0) 1.0 else -1.0; guide(s, tx * fwd + tz * sg * .25, tz * fwd - tx * sg * .25, 1.6 * dt) } }
            }
            at = here
        } else {
            at = null
            // from outside: does he look at its hill from as high up as the hill, or at its mouth from below?
            var best = 260.0 * 260.0; top = false
            for (q in p.caves) { val l = q.cave.built.line; val y = if (lastY.isNaN()) continue else lastY
                for (k in intArrayOf(q.cave.built.first, q.cave.built.last, (q.cave.built.first + q.cave.built.last) / 2)) { val dx = l.x[k] + q.sx - s.x; val dz = l.z[k] + q.sz - s.z; val d = dx * dx + dz * dz; if (d < best) { best = d; top = y > l.y[k] + l.roof[k] * .8 && d < 60.0 * 60.0 } } }
        }
        val mine = here?.cave?.side ?: 0.0
        if (followOrbUp(s)) orbLevel(s, p, here, i)
        // Follow: he is between the walls and the orb is not (it went on over the hill as he came down through the open roof): behind the rock, where he cannot see it, it goes
        // in after all and is before him in the cave (5.1.0: the run ended there, the orb lost through a wall).
        val h = here
        if (s.mode == GameMode.FOLLOW && !top && h != null && i >= 0 && !s.foIntro && s.foLeapT < 0 && s.phase == Phase.RUNNING) {
            val c = h.cave; val l = c.built.line; val gap = hypot(s.fox - s.x, s.foz - s.z)
            // (or it went another way round and there is rock between them)
            fun hidden(): Boolean { val n = (gap / 2).toInt(); for (e in 1 until n) { val u = e / n.toDouble(); val k = c.place(s.x + (s.fox - s.x) * u - h.sx, s.z + (s.foz - s.z) * u - h.sz, 6.0); if (k >= 0 && c.roofed(k) && abs(c.side) > l.half[k] + 2.0) return true }; return false }
            if (abs(mine) < l.half[i] + (if (gap > 20) 12 else 2) && (c.roofed(i) || gap > 20) && (orbTop || c.place(s.fox - h.sx, s.foz - h.sz, 3.0) < 0) && (orbTop || c.beside(s.fox - h.sx, s.foz - h.sz) || gap > 19 && hidden())) {
                val on = if (-sin(s.heading) * l.tx[i] - cos(s.heading) * l.tz[i] >= 0) 1 else -1
                var k = i; var d = 0.0; while (d < 15.0 && k + on in 0 until l.n) { d += hypot(l.x[k + on] - l.x[k], l.z[k + on] - l.z[k]); k += on }
                orbTop = false
                s.fox = l.x[k] + h.sx; s.foz = l.z[k] + h.sz; s.foh = atan2(-l.tx[k] * on, -l.tz[k] * on); s.foOmega = 0.0; s.foPathN = 0; s.foDrawOn = false
            }
        }
        if (s.mode == GameMode.FOLLOW && !orbTop && s.foLeapT < 0) for (q in p.caves) {
            val c = q.cave; val k = c.place(s.fox - q.sx, s.foz - q.sz, 7.0); if (k < 0 || !c.roofed(k)) continue
            // (it steers clear of the walls itself, see [orbLevel]; if it was pushed against one it comes off it at an easy pace, not in a jerk)
            val l = c.built.line; val room = l.half[k] - .1
            if (abs(c.side) > room) { val over = min((abs(c.side) - room) * min(1.0, dt * 8), 6.0 * dt) * (if (c.side > 0) 1 else -1); val h = hypot(l.tx[k], l.tz[k]); s.fox -= -l.tz[k] / h * over; s.foz -= l.tx[k] / h * over }
        }
        shore(s)
        Harm.track(s, dt)
        if (top != was) level++
        lastX = s.x; lastZ = s.z; lastY = groundHeight(s.x, s.z)
    }

    /**
     * His heading is brought round to the direction (dx, dz), by [most] rad at most: along a wall he ran against. When he steers against it, his steering counts and the wall's does not: the two held each
     * other, and he looked fixedly aside however he tilted the phone (6.0.3).
     */
    private fun guide(s: Simulation, dx: Double, dz: Double, most: Double) {
        if (s.phase != Phase.RUNNING) return
        var d = atan2(-dx, -dz) - s.heading; d = atan2(sin(d), cos(d)); val his = if (d * s.steerNow > 0) 1 - ramp(.08, .35, abs(s.steerNow)) else 1.0; s.heading += d.coerceIn(-most, most) * his
    }

    /**
     * Steep ground (5.9.0); returns how much of his pace it left him. He runs at his pace along the slope, not over the map: up or down a steep bank he gets on slower. And what is as steep as a wall is one: he does not run up it, he goes along
     * it, and his way turns with it. (He used to run up and down the broken banks beside a cave's mouth at full speed, his face in the rock.)
     */
    private fun slope(s: Simulation, dt: Double): Double {
        val mx = s.x - lastX; val mz = s.z - lastZ; val d = hypot(mx, mz); if (d < 1e-4 || s.warp >= 0) return 1.0
        val ux = mx / d; val uz = mz / d
        fun g(x: Double, z: Double) = groundHeight(x, z)
        val px = s.x + ux * .7; val pz = s.z + uz * .7
        val gx = (g(px + .9, pz) - g(px - .9, pz)) / 1.8; val gz = (g(px, pz + .9) - g(px, pz - .9)) / 1.8; val m = hypot(gx, gz); val up = gx * ux + gz * uz
        if (up > 0 && m > WALL_FROM) {
            val k = ramp(WALL_FROM, WALL_FULL, m) * (.56 + .44 * ramp(2.4, 3.4, m));   // (short of a real wall he can still scramble up, slowly: he is never held fast)
            val nx = gx / m; val nz = gz / m; val into = (mx * nx + mz * nz) * k; if (into <= 0) return 1.0
            s.x -= nx * into; s.z -= nz * into
            val fx = -sin(s.heading); val fz = -cos(s.heading); val a = if (-nz * fx + nx * fz >= 0) 1.0 else -1.0
            guide(s, -nz * a - nx * .15, nx * a - nz * .15, 2.0 * k * dt); return (1 - into / d).coerceIn(.4, 1.0)
        }
        val steep = abs(up); if (steep < .45) return 1.0
        val f = max(.42, if (up > 0) 1 / (1 + steep * steep) else 1 / kotlin.math.sqrt(1 + steep * steep));   // (up it he labours, down it his feet keep their pace)
        val less = (1 - f) * ramp(.45, .9, steep); s.x -= mx * less; s.z -= mz * less; return 1 - less
    }
    private const val WALL_FROM = 1.35; private const val WALL_FULL = 1.9

    /** The Follow orb is on the hill over a cave, not in it: it has a level of its own (5.7.0; before, it was as high as the runner, so ahead of him it went through the hill's rock). */
    @Volatile var orbTop = false; private set
    private var orbOpen = false   // (under the open part of its roof)
    private val orbLow = HashMap<Int, Boolean>()
    private var orbAt: NearCave? = null; private var orbY = Double.NaN; private var orbX = 0.0; private var orbZ = 0.0
    private fun followOrbUp(s: Simulation) = s.mode == GameMode.FOLLOW || s.soOn
    /** While the orb leaps (sim/OrbLeap.kt): how high it is then; NaN: it does not. */
    @Volatile var leapY = Double.NaN
    /** The ground under the Follow orb. */
    fun orbGround(x: Double, z: Double): Double { val y = leapY; if (!y.isNaN()) return y; if (orbTop) { val h = hill(x, z); if (!h.isNaN()) return h }; return terrain?.height(x, z) ?: Wilds.floor(x, z) }
    /**
     * Is the orb in a cave or on its hill: as for him, by how high it comes to it. When both are at the same cave it goes by him ([here], he stands at its sample [i]). And what it has to go round
     * there: the walls and the faces beside the mouths of the caves it is low at (on the hill there are none), and the lava's shore.
     */
    private fun orbLevel(s: Simulation, p: WildPatch, here: NearCave?, i: Int) {
        if (s.foLeapT >= 0) { orbTop = false; orbAt = null; orbOpen = false; orbLow.clear(); orbX = s.fox; orbZ = s.foz; orbY = leapY; return }
        if (hypot(s.fox - orbX, s.foz - orbZ) > 12) { orbAt = null; orbY = Double.NaN; orbTop = top; orbLow.clear() }
        var on: NearCave? = null; var k = -1
        for (q in p.caves) { val e = q.cave.place(s.fox - q.sx, s.foz - q.sz, WildCave.COVER); if (e >= 0) { on = q; k = e; break } }
        val y = if (orbY.isNaN()) terrain?.height(s.fox, s.foz) ?: 0.0 else orbY
        if (on == null) orbTop = false
        // (he has gone in below it: over the way it comes in with him; further aside there is rock under it, it stays up there until it is fetched in, see [track])
        else if (on === here && here.cave.roofed(i) && (top || abs(on.cave.side) < on.cave.built.line.half[k] + 1)) orbTop = top
        else { val c = on.cave; if (!c.roofed(k)) orbTop = false else if (orbAt === on && orbOpen) orbTop = orbLow[c.number] == false else if (orbAt !== on) orbTop = abs(y - c.top(k, c.side, s.fox - on.sx, s.foz - on.sz)) < abs(y - c.built.line.y[k]) }
        orbOpen = on != null && !on.cave.roofed(k); orbAt = on; orbX = s.fox; orbZ = s.foz; orbY = orbGround(s.fox, s.foz)
        val now = ArrayList<List<Tree>>()
        for (q in p.caves) {
            val c = q.cave; val dx = s.fox - q.sx - c.x; val dz = s.foz - q.sz - c.z; if (hypot(dx, dz) > c.len / 2 + 70) continue
            val l = c.built.line; val was = orbLow[c.number]
            val low = if (q === on && c.roofed(k)) !orbTop
            // (under the open roof: once it is on the way it is in the cave, and the banks are no way out; until then it is on a bank, and may go back up)
            else if (q === on) was == true || abs(c.side) < l.half[k]
            else {
                // (from outside: is it as high as the mouth before it, or as the rock over that?)
                val e = if (hypot(l.x[c.built.first] - s.fox + q.sx, l.z[c.built.first] - s.foz + q.sz) < hypot(l.x[c.built.last] - s.fox + q.sx, l.z[c.built.last] - s.foz + q.sz)) c.built.first else c.built.last
                val side = (-(s.fox - q.sx - l.x[e]) * l.tz[e] + (s.foz - q.sz - l.z[e]) * l.tx[e]) / hypot(l.tx[e], l.tz[e]); val lim = l.half[e] + WildCave.COVER
                val mid = (l.y[e] + c.top(e, side.coerceIn(-lim, lim), l.x[e], l.z[e])) / 2
                // (once told it stands until it is plainly otherwise, and never turns while it is where the rock would be: it would be thrown out of it)
                if (was == null) orbY < mid else if (was) orbY < mid + 1.5 else orbY < mid - 1.5 && q.rock.none { hypot(it.x - s.fox, it.z - s.foz) < it.wall + 1.0 }
            }
            orbLow[c.number] = low
            if (low) now += q.rock else if (q.pit.isNotEmpty()) now += q.pit
        }
        // (in the middle of a lake their outlines would be a fence round it: it could not get out, 8.0.3. There it makes for the shore, see SightTour.mired)
        val into = Harm.into(s.fox, s.foz); orbSwims = if (orbSwims) into > -2.5 else into > .6
        if (!orbSwims) { if (p.hot) now += lavaRock(s); deepWater(s)?.let { now += it } }
        val had = s.props; if (now.size != had.size || now.indices.any { now[it] !== had[it] }) s.props = now
    }
    /** The Follow orb is in the deep of a water or over lava. */
    @Volatile var orbSwims = false; private set
    private var lava: List<Tree>? = null; private var lavaX = 0.0; private var lavaZ = 0.0
    private fun lavaRock(s: Simulation): List<Tree> {
        val sx = Volcano.shiftX(s.fox); val sz = Volcano.shiftZ(s.foz); lava?.let { if (lavaX == sx && lavaZ == sz) return it }
        lavaX = sx; lavaZ = sz; return Volcano.rim.mapIndexed { k, r -> Tree(r[0] + sx, r[1] + sz, 1.0, "l$k", r[2]) }.also { lava = it }
    }

    private var deeps: List<Tree>? = null; private var deepsOf: Pond? = null; private var deepsX = 0.0; private var deepsZ = 0.0
    /** The deep of the water by the orb: it leads him round it. */
    private fun deepWater(s: Simulation): List<Tree>? {
        val q = Wilds.ponds.firstOrNull { hypot(Wilds.near(it.x - s.fox), Wilds.near(it.z - s.foz)) < it.reach + 50 } ?: return null
        val sx = Wilds.SIZE * Math.rint((s.fox - q.x) / Wilds.SIZE); val sz = Wilds.SIZE * Math.rint((s.foz - q.z) / Wilds.SIZE); deeps?.let { if (deepsOf === q && deepsX == sx && deepsZ == sz) return it }
        deepsOf = q; deepsX = sx; deepsZ = sz; return q.rim.mapIndexed { k, r -> Tree(r[0] + sx, r[1] + sz, 1.0, "d$k", r[2]) }.also { deeps = it }
    }

    private val off = DoubleArray(2)
    /**
     * The lava's shore: the Follow orb does not get into it (the runner does, and is burnt: sim/Harm.kt).
     */
    private fun shore(s: Simulation) {
        if (s.mode != GameMode.FOLLOW) return
        val f = Volcano.gap(s.fox, s.foz); if (f < -4 || f < 0 && Volcano.gap(s.x, s.z) < 0) return   // (out on the lake, or with him in it: it leads him out over it, and is not thrown to the shore)
        // (it goes round the shore like round everything else, see [orbLevel]; this is only for when it was squeezed over it between two trunks: back on the shore at once, before it is a step in)
        var g2 = f; for (e in 0 until 4) { if (g2 >= Volcano.SHORE_ORB) break; Volcano.off(s.fox, s.foz, off); s.fox += off[0] * (Volcano.SHORE_ORB - g2); s.foz += off[1] * (Volcano.SHORE_ORB - g2); g2 = Volcano.gap(s.fox, s.foz) }
        if (s.foDrawOn) { val a = s.foDrawX; val b = s.foDrawZ; val d = Volcano.gap(a, b); if (d < .4) { Volcano.off(a, b, off); s.foDrawRX += off[0] * (.4 - d); s.foDrawRZ += off[1] * (.4 - d) } }
    }

    /** So far (m) from a cave's end its broken banks can reach. */
    private const val BANKS = 70.0
    private fun steep(t: Terrain, x: Double, z: Double) = hypot(t.height(x + 1.5, z) - t.height(x - 1.5, z), t.height(x, z + 1.5) - t.height(x, z - 1.5)) > 3.0

    /**
     * By a cave, on its hill and round its mouths and the openings of its roof (6.7.0): does the land break off under the foot of [t], or a step beside it? There a trunk or a stone would stick out over
     * the edge, half in the air. (On the hill its middle alone was asked for ground until 6.6.1.)
     */
    private fun edge(p: WildPatch, t: Tree): Boolean {
        if (t.rim != 0) return t.rim == 2
        val r = max(t.collisionRadii.first, if (t.stone()) t.outline.first else 0.0) + 1.4; val side = DoubleArray(1); val y = lie(p, t.x, t.z, side); var off = false
        for (k in 0 until 12) { val a = k * PI / 6; for (u in EDGE_AT) if (y - lie(p, t.x + sin(a) * r * u, t.z + cos(a) * r * u, side) > .9 + r * u * .75) off = true }
        if (p.terrain.inside(t.x, t.z)) t.rim = if (off) 2 else 1
        return off
    }
    private val EDGE_AT = doubleArrayOf(.5, 1.0)
    /** The land one walks on in the open: over a cave its hill. */
    private fun lie(p: WildPatch, x: Double, z: Double, side: DoubleArray): Double {
        for (q in p.caves) { val i = q.cave.place(x - q.sx, z - q.sz, WildCave.COVER, side); if (i >= 0 && q.cave.roofed(i)) return max(q.cave.top(i, side[0], x - q.sx, z - q.sz), p.terrain.height(x, z)) }
        return p.terrain.height(x, z)
    }

    /** The trees as they stand in the wilds: [round] him (what he can run into), and [over] him (those on the hill over the cave he is in: only seen). */
    /** So far (m) it is from (x, z) in a cave along (fx, fz) to its wall; 99 where the way leads out of it. */
    fun roomInCave(x: Double, z: Double, fx: Double, fz: Double): Double {
        val q = patch?.caves?.firstOrNull { val i = it.cave.place(x - it.sx, z - it.sz, 0.0, aside); i >= 0 && it.cave.roofed(i) } ?: return 99.0; val c = q.cave; var d = 1.0
        while (d < 60) { val i = c.place(x + fx * d - q.sx, z + fz * d - q.sz, 40.0, aside); if (i < 0 || !c.roofed(i)) return 99.0; if (abs(aside[0]) > c.built.line.half[i] - 1) return d; d += 1.0 }
        return 99.0
    }
    private val aside = DoubleArray(1)
    class Stand(val round: List<Tree>, val over: List<Tree>)
    /** In a cave a trunk's place is a pillar's, or free. */
    fun pillarAt(t: Tree) = hash((t.x * 4).toInt(), (t.z * 4).toInt(), 811) < .34
    /** Sorts [all] trees by the caves: none stands in a mouth, those over a cave stand on its hill, and in the cave itself every third is a pillar of stone (its id begins with 'p'). */
    fun stand(all: List<Tree>): Stand {
        // (none in deep water, none by the lava, few on the volcano's land. Asked of the place alone, never of the patch: until 6.0.2 the volcano's land was thinned out only while the patch he was on reached
        //  the volcano, so along its border some 40 trees came and went with the patches, most of all when he turned back.)
        val p = patch; val trees = all.filter { !it.isSunk && it.offLava && !it.isBare }
        if (p == null || p.caves.isEmpty()) return Stand(trees, emptyList())
        val round = ArrayList<Tree>(trees.size); val over = ArrayList<Tree>(); val side = DoubleArray(1)
        next@ for (t in trees) {
            if (t.clear != 0) { if (t.clear == 1) round += t; continue }
            for (q in p.caves) {
                val c = q.cave; val i = c.place(t.x - q.sx, t.z - q.sz, WildCave.COVER + 2, side)
                if (i < 0) { if (c.beforeMouth(t.x - q.sx, t.z - q.sz) || hypot(t.x - q.sx - c.x, t.z - q.sz - c.z) < c.len / 2 + BANKS && (steep(p.terrain, t.x, t.z) || edge(p, t))) { t.clear = 2; continue@next }; continue }   // (nor on the broken banks of the cutting that leads to it)
                if (c.roofed(i) && !edge(p, t)) (if (top) round else over) += t
                val l = c.built.line; val e = min(i - c.built.first, c.built.last - i)
                if (!top && c.roofed(i) && e > 5 && abs(side[0]) < l.half[i] - 1.0 && pillarAt(t)) round += t.pillar ?: Tree(t.x, t.z, t.scale, "p" + t.id).also { t.pillar = it }
                continue@next
            }
            if (p.terrain.inside(t.x, t.z)) t.clear = 1; round += t   // (beyond the patch's edge its ground is not known yet: asked again)
        }
        return Stand(round, over)
    }
}

/** Whether what stands there is a stone and not a tree (it is run into all the same). */
fun Tree.stone() = standsAsStone
/** A place of the volcano's land where a stone would stand if another did not stand too near: there it is bare (elsewhere a tree grows there). */
fun Tree.bare() = isBare

/** A place in the deep of a water: nothing stands there. */
fun Tree.sunk() = isSunk

/** The ground's height at (x, z): on the very triangles that are drawn (on the hill over a cave when he is on it). */
fun groundHeight(x: Double, z: Double): Double {
    val t = Footing.terrain ?: return Wilds.floor(x, z)
    if (Footing.top) { val h = Footing.hill(x, z); if (!h.isNaN()) return h }
    val y = t.height(x, z)
    if (Footing.patch?.hot == true) { val l = Volcano.level(x, z); if (!l.isNaN() && l - LAVA_SINK > y) return l - LAVA_SINK }   // (on the lava he goes on its crust, a little sunk in)
    return y
}
private const val LAVA_SINK = .35
/** Where a tree stands: over a cave always on its hill. */
fun treeGround(x: Double, z: Double, pillar: Boolean): Double {
    // (beyond the patch's edge: what the world says there. The edge's own height went on out there, and a tree kept it: later it stood in the air or up to its crown in the ground, 6.0.0 to 6.0.2)
    Footing.patch?.let { if (!it.terrain.inside(x, z)) return Wilds.floor(x, z) }
    if (!pillar) { val h = Footing.hill(x, z); if (!h.isNaN()) return h }
    return Footing.terrain?.height(x, z) ?: Wilds.floor(x, z)
}
