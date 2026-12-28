/*
 * Woodland Weave Run - world/CourseWorld.kt
 * A course built and ready to ride: its lines, its ground, its solids, what stands on it, and the collision over all of it. [CourseWorlds] keeps the built ones
 * (the one in play and the one before), and builds the next off the game's thread.
 */
package com.woodlandweave.run.world

import com.woodlandweave.run.diag.LoadLog
import kotlin.math.hypot
import kotlin.math.min

class CourseWorld(val index: Int, val spec: CourseSpec) {
    val route: Route = LineBuilder.route(spec)
    val ground: Ground = TerrainBuilder.build(spec, route)
    val terrain: Terrain get() = ground.terrain
    /** All the open water: the lakes, and what stands in the ravines one leaps over (the radius is counted as a lake's: 26 m less than it reaches). */
    val waters: List<LakeSpec> = spec.lakes + spec.jumps.filter { it.flood == Flood.WATER }.map { j -> val m = route.main; val a = m.atKnot(j.at); val b = m.at(m.s[a] + j.gap); LakeSpec((m.x[a] + m.x[b]) / 2, (m.z[a] + m.z[b]) / 2, j.reach - 26, min(m.y[a], m.y[b]) - j.depth + j.deep, 0.0) }
    val placed: Placement
    private companion object { const val PASS_SOFT = 75.0 }
    /** Everything that is drawn as rock, land, ribbon or glass. */
    val solids: List<Solid>
    val collision: Collision
    init {
        val built = SolidBuilder.build(spec, route, ground)
        placed = Placer.place(spec, route, ground, Collision(ground.terrain, built), built, waters)
        solids = built + placed.solids
        collision = Collision(ground.terrain, solids)
    }
    val main: Line get() = route.main
    /** The lava of a volcano (null: none). */
    val lava: LavaField? get() = ground.lava
    /** Where the race ends along the main line: the line itself for laps, the finish for a run. */
    val goal: Double get() = if (spec.closed) main.length else if (spec.out != null) outAt else main.length - Placer.FINISH_RUN
    val lake: LakeSpec? get() = spec.lakes.firstOrNull()
    /** The lands it goes through (null: it is one land). */
    val regions: Regions? get() = ground.regions
    /** How it looks [arc] m along the way. */
    fun look(arc: Double): LookSpec = regions?.look(arc) ?: passing(arc) ?: spec.look
    private val inAt = spec.into?.let { route.main.arcOf(it.mid) } ?: -1e9; private val outAt = spec.out?.let { route.main.arcOf(it.mid) } ?: 1e9
    private var mixedAt = Double.NaN; private var mixed: LookSpec? = null
    /** The passages of a stage as they are seen: the middle (x, z), the way out of its own land, and the look of the other. */
    class Pass(val x: Double, val z: Double, val tx: Double, val tz: Double, val at: Double, val with: LookSpec) {
        /** How much of the other land there is at (x, z): it hangs on the place alone, so no light and no stone changes its colour while one rides by (the same sum as CourseShaders.PASS). */
        fun other(px: Double, pz: Double): Double { val a = px - x; val b = pz - z; return ramp(-70.0, 70.0, a * tx + b * tz) * (1 - ramp(118.0, 150.0, hypot(a, b))) }
    }
    val passes: List<Pass> = listOf(spec.into to -1.0, spec.out to 1.0).mapNotNull { (p, s) -> p?.let { val l = route.main; val i = l.atKnot(it.mid); val h = hypot(l.tx[i], l.tz[i]); Pass(l.x[i], l.z[i], s * l.tx[i] / h, s * l.tz[i] / h, l.s[i], it.with) } }
    /** The one that is nearer to [arc] m along the way. */
    fun passBy(arc: Double): Pass? = passes.minByOrNull { kotlin.math.abs(it.at - arc) }
    /** In a passage the one land goes over into the other round its middle, and there it is half of each, from whichever side one comes. */
    private fun passing(arc: Double): LookSpec? {
        val a = arc - inAt; val b = outAt - arc; val by = min(a, b); if (by >= PASS_SOFT) return null; val q = kotlin.math.floor(by / 3) * 3; mixed?.let { if (mixedAt == q + (if (a < b) 0.0 else 1e4)) return it }
        val o = (if (a < b) spec.into else spec.out)!!.with; val w = ramp(-PASS_SOFT, PASS_SOFT, q); return Regions.mixed(spec.look, o, 1 - w, mix(o.hour, spec.look.hour, w)).also { mixed = it; mixedAt = q + (if (a < b) 0.0 else 1e4) }
    }
    /** The water nearest to (x, z) on the map, if there is any within [reach] m of its shore. */
    fun waterBy(x: Double, z: Double, reach: Double): LakeSpec? { var best: LakeSpec? = null; var d = reach; for (l in waters) { val q = hypot(l.x - x, l.z - z) - l.radius - 26; if (q < d) { d = q; best = l } }; return best }
    /** Where the lake's surface is open (not inside a pipe through it). */
    val lakeMask: LakeMask? = lake?.let { LakeMask.bake(route, it) }

    /** The lake whose water stands over (x, z), or null. */
    fun waterAt(x: Double, z: Double): LakeSpec? {
        for (l in waters) { val dx = x - l.x; val dz = z - l.z; val r = l.radius + 26; if (dx * dx + dz * dz < r * r && terrain.height(x, z) < l.level) return l }
        return null
    }
    /** How dark it is at a place: under the rock, away from its openings. */
    fun darkAt(p: Spot): Double { val l = route.lines[p.line]; return if (p.over < l.roof[p.i] + 2) l.dark[p.i] else 0.0 }
}

object CourseWorlds {
    private const val KEEP = 3
    /** The course whose ground is wanted for course [i]: itself, or the first stage of one that is made of others (it has none of its own). */
    fun real(i: Int): Int { if (i >= CourseCatalog.STAGE) return i; val k = CourseCatalog.norm(i); return CourseCatalog.specs[k].legs.firstOrNull() ?: k }
    private val kept = LinkedHashMap<Int, CourseWorld>()
    @Volatile private var standing: Map<Int, CourseWorld> = emptyMap()
    private val building = Any()
    /** Whether course [i] stands already; and its world if it does (neither ever waits, not even while another is being built). */
    fun ready(i: Int) = real(i) in standing
    fun standing(i: Int): CourseWorld? = standing[real(i)]?.also { put(it) }
    /** The world of course [i], built the first time (a moment on a phone); the last [KEEP] are kept. */
    fun get(i: Int): CourseWorld = build(i) { true }!!
    /**
     * The same for a course that may not be wanted any more once its turn comes ([still]): then it is not built, null. One is built at a time, and who asks for one that stands does not wait for another
     * that is on its way. (Until 7.0.0 he did, the game's thread too; and every card that had been looked at for a moment was built, one after the other, before the one he had come to.)
     */
    fun build(i: Int, still: () -> Boolean): CourseWorld? {
        standing(i)?.let { return it }
        synchronized(building) {
            standing(i)?.let { return it }
            if (!still()) return null
            val k = real(i); val t = System.nanoTime(); return CourseWorld(k, CourseCatalog.spec(k)).also { LoadLog.aside("course", System.nanoTime() - t); put(it) }
        }
    }
    private fun put(w: CourseWorld) = synchronized(kept) {
        if (kept.size > 0 && kept.keys.last() == w.index && kept[w.index] === w) return@synchronized
        kept.remove(w.index); kept[w.index] = w; while (kept.size > KEEP) kept.remove(kept.keys.first()); standing = HashMap(kept)
    }
    /** Where the courses are built for the cards: one thread, behind everything that is to be seen. */
    val builder: java.util.concurrent.ExecutorService by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "courses").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 2 } } }
}
