/*
 * Woodland Weave Run - world/Wilds.kt
 * The one world the running modes play in: the landscapes of the eight courses as they were before anything was built on them, joined into a square of
 * 4096 m whose edges fit each other, so it has no end (run on straight and one comes round again). The old wood lies in the middle, where a run starts; the mountain and the high
 * cave country to the north, red gorges, dunes, the canyon and its lake round it.
 *
 * The land itself is baked (tests' WildsBaker, resources/world/wilds.bin: a height every 8 m, which land it is, the waters, where the caves go through); here it is
 * read, rounded by a cubic, and given the forest floor's own small bumps. The caves are built when somebody comes near, by the courses' own systems
 * (LineBuilder, TerrainBuilder, SolidBuilder, Placer) from a small spec: a trench under a vault under the hill's own surface, crystals, stalactites, a fall over the mouth.
 *
 * Nothing in here knows of the game: the runner's side of it is sim/Footing.kt.
 */
package com.woodlandweave.run.world

import java.io.DataInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Standing water. Along its shores one wades through it; its middle is deep (5.8.0): there it closes over one's head. A broad water has shoals through its deeps, so there is a way across.
 * [reach] is how far from the middle its bed may go; the shore is where the land comes up through [level].
 */
class Pond(val x: Double, val z: Double, val reach: Double, val level: Double) {
    private val n = 2 * (reach / GRID).toInt() + 3; private val low = -(n - 1) / 2 * GRID
    /** How far (m) every node is inside the deep (less than 0: outside it). */
    private val field: FloatArray by lazy {
        fun at(k: Int) = low + k * GRID
        val wet = BooleanArray(n * n) { val a = at(it % n); val b = at(it / n); a * a + b * b < reach * reach && Wilds.land(x + a, z + b) < level - .05 }
        val shore = signed(wet)
        val broad = reach > 100
        signed(BooleanArray(n * n) { val a = at(it % n); val b = at(it / n); shore[it] > WADING && (!broad || abs(Noise.fbm((x + a) / 85, (z + b) / 85, 881, 2)) > .13) })
    }
    /** The distance (m) of every node to the edge of [inn], more than 0 inside it. */
    private fun signed(inn: BooleanArray): FloatArray {
        fun far(of: Boolean): FloatArray {
            val src = IntArray(n * n) { if (inn[it] == of) it else -1 }; val d = FloatArray(n * n) { if (src[it] >= 0) 0f else 1e9f }
            fun ask(k: Int, i: Int, j: Int) { if (i < 0 || j < 0 || i >= n || j >= n) return; val s = src[j * n + i]; if (s < 0) return; val a = (k % n - s % n).toFloat(); val b = (k / n - s / n).toFloat(); val q = a * a + b * b; if (q < d[k]) { d[k] = q; src[k] = s } }
            for (turn in 0 until 2) { val down = turn == 0; for (r in 0 until n) { val j = if (down) r else n - 1 - r; val e = if (down) -1 else 1
                for (i in 0 until n) { val k = j * n + i; ask(k, i - 1, j); ask(k, i - 1, j + e); ask(k, i, j + e); ask(k, i + 1, j + e) }
                for (i in n - 1 downTo 0) ask(j * n + i, i + 1, j) } }
            return FloatArray(n * n) { sqrt(min(d[it], 1e6f)) * GRID.toFloat() }
        }
        val a = far(false); val b = far(true); return FloatArray(n * n) { a[it] - b[it] }
    }
    /** How far (m) the place [dx], [dz] from its middle is inside the deep, less than 0 outside it. */
    fun inside(dx: Double, dz: Double): Double {
        val u = ((dx - low) / GRID).coerceIn(0.0, n - 1.001); val v = ((dz - low) / GRID).coerceIn(0.0, n - 1.001); val i = u.toInt(); val j = v.toInt(); val fx = u - i; val fz = v - j; val f = field; val k = j * n + i
        return (f[k] * (1 - fx) + f[k + 1] * fx) * (1 - fz) + (f[k + n] * (1 - fx) + f[k + n + 1] * fx) * fz
    }
    /** How much lower than where one wades its bed lies there (m). */
    fun deep(dx: Double, dz: Double) = DEEP * ramp(-1.0, SLOPE, inside(dx, dz))
    /** The deep as round outlines (x, z, radius), their edge where it begins to go down: for who goes round it (the Follow orb). */
    val rim: List<DoubleArray> by lazy { val out = ArrayList<DoubleArray>(); for (k in field.indices) if (field[k] > 3.0 && field[k] < 9.5) out += doubleArrayOf(x + low + (k % n) * GRID, z + low + (k / n) * GRID, field[k].toDouble() - .5); out }
    companion object {
        const val GRID = 4.0
        /** From the shore on so far (m) one wades; the bed of the deep lies so much lower (m), and goes down over so many metres. */
        const val WADING = 11.0; const val DEEP = 3.7; const val SLOPE = 12.0
    }
}

object Wilds {
    const val N = 512
    const val CELL = 8.0
    const val SIZE = N * CELL
    /** How deep the water stands (m), and how many caves the baker looks for. */
    const val WADE = 0.32
    const val CAVES = 26; const val VOLCANO_CAVES = 4
    /** The lands, by the number of the course each was taken from (CourseCatalog). */
    const val WOOD = 0; const val DUNES = 1; const val GORGE = 2; const val CANYON = 3; const val MOUNTAIN = 4; const val HIGHLAND = 5; const val DUSK = 6; const val VOLCANIC = 7; const val LANDS = 8

    private class Data(val h: FloatArray, val kind: ByteArray, val ponds: List<Pond>, val caves: List<WildCave>)
    private val data: Data by lazy {
        val f = Wilds::class.java.getResourceAsStream("/world/wilds.bin")
        if (f == null) Data(FloatArray(N * N), ByteArray(N * N), emptyList(), emptyList())   // (never in a build: level wood everywhere)
        else DataInputStream(GZIPInputStream(f, 1 shl 16).buffered(1 shl 16)).use { d ->
            require(d.readInt() == N)
            val h = FloatArray(N * N); for (j in 0 until N) { var v = 0; for (i in 0 until N) { v += d.readShort(); h[j * N + i] = v / 50f } }
            val kind = ByteArray(N * N); d.readFully(kind)
            val ponds = List(d.readInt()) { Pond(d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble()) }
            val caves = List(d.readInt()) { WildCave(it, d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble()) }
            Data(h, kind, ponds, caves)
        }
    }
    /** Reads the world now (it takes some tens of milliseconds): called once off the game's thread, before the first step. */
    fun wake() { data }
    val ponds: List<Pond> get() = data.ponds
    val caves: List<WildCave> get() = data.caves

    /** The shortest way from one coordinate to another round the world: -2048 .. 2048. */
    fun near(d: Double) = d - SIZE * Math.rint(d / SIZE)

    /** The land's height without the floor's small bumps. */
    fun land(x: Double, z: Double): Double {
        val u = x / CELL + N / 2; val v = z / CELL + N / 2; val i = floor(u).toInt(); val j = floor(v).toInt(); val fx = u - i; val fz = v - j; val h = data.h
        fun row(b: Int): Double { val r = ((j + b) and (N - 1)) * N
            val a0 = h[r + ((i - 1) and (N - 1))]; val a1 = h[r + (i and (N - 1))]; val a2 = h[r + ((i + 1) and (N - 1))]; val a3 = h[r + ((i + 2) and (N - 1))]
            return a1 + .5 * fx * (a2 - a0 + fx * (2.0 * a0 - 5.0 * a1 + 4.0 * a2 - a3 + fx * (3.0 * (a1 - a2) + a3 - a0))) }
        val a0 = row(-1); val a1 = row(0); val a2 = row(1); val a3 = row(2)
        return a1 + .5 * fz * (a2 - a0 + fz * (2.0 * a0 - 5.0 * a1 + 4.0 * a2 - a3 + fz * (3.0 * (a1 - a2) + a3 - a0)))
    }
    /** The forest floor's bumps: the runner's ground has them everywhere. */
    fun bumps(x: Double, z: Double): Double {
        val w1 = sin(x * 0.11 + sin(z * 0.07) * 2.4) * cos(z * 0.09 + sin(x * 0.05) * 2.1)
        val w2 = sin(z * 0.23 - sin(x * 0.16) * 1.8) * cos(x * 0.19 + sin(z * 0.12) * 1.4)
        val w3 = sin((x + z) * 0.47 + sin(x * 0.3) * 1.2)
        return (w1 * 1.15 + w2 * 0.55 + w3 * 0.35) * 0.3
    }
    /** The ground one runs on (the caves apart: they are cut into it, see [WildCave]). Along a water's shores it lies [WADE] m deep at most, here and there a dry hump; in its middle it goes down ([Pond]). */
    fun floor(x: Double, z: Double): Double {
        if (Volcano.near(x, z)) return Volcano.floor(x, z)
        val y = land(x, z); val b = bumps(x, z)
        val p = pondAt(x, z) ?: return y + b
        val wet = 1 - ramp(p.level - .05, p.level + .7, y)
        return mix(y + b, max(y + b * .30, p.level - WADE * 1.5) - p.deep(near(x - p.x), near(z - p.z)), wet)
    }
    /** The water whose bed (x, z) may be, or null. */
    fun pondAt(x: Double, z: Double): Pond? { for (p in data.ponds) { val dx = near(x - p.x); if (abs(dx) > p.reach) continue; val dz = near(z - p.z); if (dx * dx + dz * dz < p.reach * p.reach) return p }; return null }
    /** Where the deep of a water is: how far (m) one is inside it, less than 0 outside (-99: no water about). */
    fun deep(x: Double, z: Double): Double { val p = pondAt(x, z) ?: return -99.0; return p.inside(near(x - p.x), near(z - p.z)) }
    /** The land at (x, z). */
    fun kind(x: Double, z: Double): Int = data.kind[(floor(z / CELL + N / 2 + .5).toInt() and (N - 1)) * N + (floor(x / CELL + N / 2 + .5).toInt() and (N - 1))].toInt()
    /** How much of each land there is at (x, z) (they run into each other over some 30 m): fills [out], sum 1. */
    fun shares(x: Double, z: Double, out: FloatArray): FloatArray {
        val u = x / CELL + N / 2; val v = z / CELL + N / 2; val i = floor(u).toInt(); val j = floor(v).toInt(); val fx = u - i; val fz = v - j; out.fill(0f); val k = data.kind
        // (all round it is one land nearly everywhere)
        val c = k[(j and (N - 1)) * N + (i and (N - 1))]
        var one = true; for (b in -1..2 step 3) for (a in -1..2 step 3) if (k[((j + b) and (N - 1)) * N + ((i + a) and (N - 1))] != c) one = false
        if (one && k[((j + 1) and (N - 1)) * N + ((i + 1) and (N - 1))] == c) { out[c.toInt()] = 1f; return out }
        var sum = 0f
        for (b in -1..2) for (a in -1..2) { val dx = a - fx; val dz = b - fz; val g = (4.6 - dx * dx - dz * dz).toFloat(); if (g <= 0f) continue; val w = g * g; out[k[((j + b) and (N - 1)) * N + ((i + a) and (N - 1))].toInt()] += w; sum += w }
        for (q in 0 until LANDS) out[q] /= sum
        return out
    }
    /** How much snow lies there (0..1): on the high places of the mountain and the highland. [y]: the ground's height. */
    fun snow(y: Double, s: FloatArray, x: Double, z: Double): Double { val k = s[MOUNTAIN] + s[HIGHLAND]; return if (k <= 0f || y < 80) 0.0 else k * ramp(96.0, 132.0, y + 14 * Noise.value(x / 34, z / 34, 77)) }

    /** Of what would be a tree, how many stand there as a rock instead, by the land. */
    private val STONES = doubleArrayOf(.03, .22, .50, .46, .34, .50, .28, 1.0)
    fun stones(land: Int) = STONES[land]
    /** Whether the wood's tree at (x, z) is a standing stone here (the wood of the start has nearly none). */
    fun stoneAt(x: Double, z: Double): Boolean {
        if (x * x + z * z < 110.0 * 110.0) return false
        val k = kind(x, z); return Noise.dice(floor(x * 3).toInt(), floor(z * 3).toInt(), 91) < STONES[k]
    }

    /** The caves whose hill comes within [r] m of (x, z). */
    fun cavesNear(x: Double, z: Double, r: Double): List<WildCave> = data.caves.filter { hypot(near(x - it.x), near(z - it.z)) < r + it.len / 2 + WildCave.HILL }
    /** Free for a gate, a black hole or a relic: not in a cave or on its hill, not in the water, not by the lava. */
    fun free(x: Double, z: Double): Boolean {
        if (x * x + z * z < 110.0 * 110.0) return true
        if (Volcano.gap(x, z) < 45) return false
        for (c in data.caves) if (hypot(near(x - c.x), near(z - c.z)) < c.len / 2 + 60) return false
        val p = pondAt(x, z); return p == null || land(x, z) > p.level + .4
    }
}

/**
 * A cave of the wilds: it goes through a hill round ([x], [z]) in the direction [a], [len] m from mouth to mouth. What it is made of ([built]) is built the first time it is asked
 * for, and is the same every time. It lies where it lies on the world's own square; who looks at it from another round of the world adds the shift ([shiftX]).
 */
class WildCave(val number: Int, val x: Double, val z: Double, val a: Double, val len: Double) {
    companion object {
        /** How far beyond its mouths and sides its hill may reach (m). */
        const val HILL = 100.0
        private const val STEP = 24.0; private const val LEAD = 3
        /** How wide the hill's own surface lies over the vault, each side of the way's edge (m) (SolidBuilder.cave's top), and how near the wall one comes. */
        const val COVER = 17.0; const val WALL = 1.2
        /** [rim]: how far outside the way's edge the wall counts from, and how big its pieces are (m). */
        const val CLEAR = 1.0; const val RIM = 3.0
        /** How far (m) the glade before a mouth goes. */
        const val GLADE = 66.0
        /** A bank steeper than this (m a metre) is one of [banks]. */
        const val STEEP = 1.25
    }
    private val dx = cos(a); private val dz = sin(a)

    inner class Built {
        val spec: CourseSpec; val route: Route; val ground: Ground; val solids: List<Solid>; val placed: Placement
        val line: Line; val first: Int; val last: Int
        init {
            val hot = Wilds.kind(x, z) == Wilds.VOLCANIC
            val seed = 300 + number; val look = CourseCatalog.specs[Wilds.kind(x, z)].look; val inner = Math.round(len / STEP).toInt()
            val count = inner + 2 * LEAD + 1; val e = len / 2 + LEAD * STEP; val step = 2 * e / (count - 1)
            val bend = (Noise.dice(number, 1, 5) - .5) * 26
            fun px(k: Int): Double { val s = -e + k * step; return x + dx * s - dz * bend * sin(PI * k / (count - 1)) }
            fun pz(k: Int): Double { val s = -e + k * step; return z + dz * s + dx * bend * sin(PI * k / (count - 1)) }
            val y1 = Wilds.land(px(LEAD), pz(LEAD)); val y2 = Wilds.land(px(LEAD + inner), pz(LEAD + inner))
            val knots = List(count) { k -> val y = if (k < LEAD || k > LEAD + inner) Wilds.land(px(k), pz(k)) else mix(y1, y2, (k - LEAD) / inner.toDouble()); Knot(px(k), pz(k), y) }
            val from = LEAD.toDouble(); val to = (LEAD + inner).toDouble()
            spec = CourseSpec("cave$number", "cave", "", closed = false, laps = 1, half = 9.0, knots = knots,
                country = CountrySpec(0.0, 100.0, 0.0, 0.0, 16.0, seed),
                look = LookSpec(look.soil, look.ground, look.growth, look.path, look.rock, look.rockDark, look.sky, look.horizon, 100.0, 600.0, crystal = look.crystal, hour = look.hour, trees = 0.0, boulders = 0.0),
                caves = listOf(CaveSpec(from, to, 9.0, 11.0 + 3 * Noise.dice(number, 2, 5), 0.30, if (len > 120) listOf((from + to) / 2 + .6 * (Noise.dice(number, 3, 5) - .5)) else emptyList(), 12.0)),
                // every other cave has water over one of its mouths
                falls = if (!hot && number % 2 == 0) listOf(from - 0.22) else emptyList(), bank = 0.0,
                // (in the volcano a stream of lava runs down one of its sides)
                lava = if (hot) LavaSpec(emptyList(), streams = listOf(StreamSpec(from + .5, to - .6, if (Noise.dice(number, 4, 5) < .5) -1 else 1, true))) else null)
            route = LineBuilder.route(spec); line = route.main
            ground = TerrainBuilder.build(spec, route, 96.0) { a, b -> Wilds.floor(a, b) }
            val rock = SolidBuilder.build(spec, route, ground)
            placed = Placer.place(spec, route, ground, Collision(ground.terrain, rock), rock)
            solids = rock + placed.solids
            first = (0 until line.n).first { line.roof[it] > 0 }; last = (0 until line.n).last { line.roof[it] > 0 }
        }
    }
    @Volatile var ready = false; private set
    val built: Built by lazy { Built().also { ready = true } }

    /**
     * The rock round the way through it, as a string of round outlines (x, z, radius): along both walls from mouth to mouth (under its open roof too: the banks there are no way out), and beside
     * the mouths, where the rock's face stands across. Their edge is [CLEAR] m outside the way's; the crystals stand out from it. For who must not go through it and wants to see it coming (the
     * Follow orb).
     */
    val rim: List<DoubleArray> by lazy {
        val l = built.line; val out = ArrayList<DoubleArray>(); var last = -9.0
        for (i in built.first..built.last) {
            val edge = i == built.first || i == built.last
            if (edge || l.s[i] - last >= RIM) { last = l.s[i]; for (q in -1..1 step 2) out += round(i, q * (l.half[i] + CLEAR + RIM), RIM) }
            if (edge) { var s = l.half[i] + CLEAR + 2 * RIM; while (s < l.half[i] + COVER) { for (q in -1..1 step 2) out += round(i, q * s, RIM); s += RIM } }
        }
        for (r in built.placed.rocks) if (r.crystal) out += doubleArrayOf(r.x, r.z, r.r)
        out
    }
    /** The same for who is up on its hill, or on the banks of its open roof: the rock's faces across the two ends of that opening. Between them, over the way, one falls in. */
    val pit: List<DoubleArray> by lazy {
        val l = built.line; val out = ArrayList<DoubleArray>()
        for (i in built.first + 1 until built.last) if (!roofed(i) && (roofed(i - 1) || roofed(i + 1))) { var s = l.half[i] + CLEAR + RIM; while (s < l.half[i] + COVER) { for (q in -1..1 step 2) out += round(i, q * s, RIM); s += RIM } }
        out
    }
    /** The steep banks beside its mouths, where the hill breaks off to the cutting (5.9.0): no way up or down for who wants to be followed. */
    val banks: List<DoubleArray> by lazy {
        val t = built.ground.terrain; val out = ArrayList<DoubleArray>(); val e = len / 2
        var b = -e - 60; while (b <= e + 60) { var q = -64.0; while (q <= 64) {
            val px = x + dx * b - dz * q; val pz = z + dz * b + dx * q
            if (abs(b) > e - 26 && px > t.x0 + 4 && pz > t.z0 + 4 && px < t.x0 + (t.nx - 3) * Terrain.STEP && pz < t.z0 + (t.nz - 3) * Terrain.STEP) {
                val k = place(px, pz, COVER)
                if (k < 0 && hypot(t.height(px + 1, pz) - t.height(px - 1, pz), t.height(px, pz + 1) - t.height(px, pz - 1)) / 2 > STEEP) out += doubleArrayOf(px, pz, 2.6)
            }
            q += 4.0 }; b += 4.0 }
        out
    }
    /** The edges over its mouths, for who is up on its hill: it breaks off there. */
    val brink: List<DoubleArray> by lazy {
        val l = built.line; val out = ArrayList<DoubleArray>()
        for (i in intArrayOf(built.first, built.last)) { var s = 0.0; while (s < l.half[i] + COVER) { for (q in -1..1 step 2) if (s > 0 || q > 0) out += round(i, q * s, 4.0); s += 4.0 } }
        out
    }
    private fun round(i: Int, side: Double, r: Double): DoubleArray { val l = built.line; val h = hypot(l.tx[i], l.tz[i]); return doubleArrayOf(l.x[i] - l.tz[i] / h * side, l.z[i] + l.tx[i] / h * side, r) }

    /** Where (x, z) (on the world's own square) is in the cave: the sample of its way, or -1 when it is before or behind it or further than [reach] m from its edge. [side] (m right of the way) is set. */
    fun place(px: Double, pz: Double, reach: Double): Int { val i = place(px, pz, reach, aside); if (!aside[0].isNaN()) side = aside[0]; return i }
    private val aside = DoubleArray(1)
    /** The same for any thread: how far aside of the way it is comes in [out] (NaN: not abreast of any of it). */
    fun place(px: Double, pz: Double, reach: Double, out: DoubleArray): Int {
        out[0] = Double.NaN
        val s = (px - x) * dx + (pz - z) * dz; if (abs(s) > len / 2 + 14 || abs(-(px - x) * dz + (pz - z) * dx) > 80) return -1
        val l = built.line; var i = l.at(l.length / 2 + s); var best = 1e18
        for (k in max(built.first, i - 12)..min(built.last, i + 12)) { val ox = px - l.x[k]; val oz = pz - l.z[k]; val d = ox * ox + oz * oz; if (d < best) { best = d; i = k } }
        if (best > 1e17) return -1
        val h = hypot(l.tx[i], l.tz[i]); val ox = px - l.x[i]; val oz = pz - l.z[i]
        if (abs(ox * l.tx[i] + oz * l.tz[i]) / h > 2.5) return -1      // (past a mouth)
        val side = (-ox * l.tz[i] + oz * l.tx[i]) / h; out[0] = side
        return if (abs(side) <= l.half[i] + reach) i else -1
    }
    var side = 0.0; private set
    /** Abreast of the vault, on whichever side and however far off. */
    fun beside(px: Double, pz: Double) = abs((px - x) * dx + (pz - z) * dz) < len / 2 - 4
    /** On the glade before a mouth, where no tree and no stone may stand: it is as wide as the way at the mouth and opens outwards (5.8.0), so one sees the mouth and can run into it. */
    fun beforeMouth(px: Double, pz: Double): Boolean {
        val s = abs((px - x) * dx + (pz - z) * dz) - len / 2; if (s < -16 || s > GLADE) return false
        val l = built.line; val more = (if (s > 6) (s - 6) * .22 else 0.0) * ramp(GLADE, GLADE - 14, s)
        for (k in 0 until l.n step 2) { if (k in built.first..built.last) continue; val ox = px - l.x[k]; val oz = pz - l.z[k]; val w = l.half[k] - 1.5 + more; if (ox * ox + oz * oz < w * w) return true }
        return false
    }

    /** The height of the hill's surface over the cave at sample [i], [s] m beside the way (as SolidBuilder makes it), at (x, z). */
    fun top(i: Int, s: Double, px: Double, pz: Double): Double { val l = built.line; val t = abs(s) / (l.half[i] + COVER); return max(built.ground.bareHeight(px, pz) - 0.5 * ramp(0.7, 1.0, t), l.y[i] + l.roof[i] + 1.4 - 9 * ramp(0.62, 1.0, t)) }
    fun roofed(i: Int) = built.line.way[i] == Way.CAVE
    fun shiftX(atX: Double) = Wilds.SIZE * Math.rint((atX - x) / Wilds.SIZE)
    fun shiftZ(atZ: Double) = Wilds.SIZE * Math.rint((atZ - z) / Wilds.SIZE)
}
