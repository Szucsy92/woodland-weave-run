/*
 * Woodland Weave Run - world/CourseWorld.kt
 * A course built and ready to ride: its lines, its ground, its solids, what stands on it, and the collision over all of it. [CourseWorlds] keeps the built ones
 * (the one in play and the one before), and builds the next off the game's thread.
 */
package com.woodlandweave.run.world

import com.woodlandweave.run.diag.LoadLog

class CourseWorld(val index: Int, val spec: CourseSpec) {
    val route: Route = LineBuilder.route(spec)
    val ground: Ground = TerrainBuilder.build(spec, route)
    val terrain: Terrain get() = ground.terrain
    val placed: Placement
    /** Everything that is drawn as rock, land, ribbon or glass. */
    val solids: List<Solid>
    val collision: Collision
    init {
        val built = SolidBuilder.build(spec, route, ground)
        placed = Placer.place(spec, route, ground, Collision(ground.terrain, built), built)
        solids = built + placed.solids
        collision = Collision(ground.terrain, solids)
    }
    val main: Line get() = route.main
    /** The lava of a volcano (null: none). */
    val lava: LavaField? get() = ground.lava
    /** Where the race ends along the main line: the line itself for laps, the finish for a run. */
    val goal: Double get() = if (spec.closed) main.length else main.length - Placer.FINISH_RUN
    val lake: LakeSpec? get() = spec.lakes.firstOrNull()
    /** Where the lake's surface is open (not inside a pipe through it). */
    val lakeMask: LakeMask? = lake?.let { LakeMask.bake(route, it) }

    /** The lake whose water stands over (x, z), or null. */
    fun waterAt(x: Double, z: Double): LakeSpec? {
        for (l in spec.lakes) { val dx = x - l.x; val dz = z - l.z; val r = l.radius + 26; if (dx * dx + dz * dz < r * r && terrain.height(x, z) < l.level) return l }
        return null
    }
    /** How dark it is at a place: under the rock, away from its openings. */
    fun darkAt(p: Spot): Double { val l = route.lines[p.line]; return if (p.over < l.roof[p.i] + 2) l.dark[p.i] else 0.0 }
}

object CourseWorlds {
    private const val KEEP = 3
    private val kept = LinkedHashMap<Int, CourseWorld>()
    @Volatile private var standing: Map<Int, CourseWorld> = emptyMap()
    private val building = Any()
    /** Whether course [i] stands already; and its world if it does (neither ever waits, not even while another is being built). */
    fun ready(i: Int) = CourseCatalog.norm(i) in standing
    fun standing(i: Int): CourseWorld? = standing[CourseCatalog.norm(i)]?.also { put(it) }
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
            val k = CourseCatalog.norm(i); val t = System.nanoTime(); return CourseWorld(k, CourseCatalog.specs[k]).also { LoadLog.aside("course", System.nanoTime() - t); put(it) }
        }
    }
    private fun put(w: CourseWorld) = synchronized(kept) {
        if (kept.size > 0 && kept.keys.last() == w.index && kept[w.index] === w) return@synchronized
        kept.remove(w.index); kept[w.index] = w; while (kept.size > KEEP) kept.remove(kept.keys.first()); standing = HashMap(kept)
    }
    /** Where the courses are built for the cards: one thread, behind everything that is to be seen. */
    val builder: java.util.concurrent.ExecutorService by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "courses").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 2 } } }
}
