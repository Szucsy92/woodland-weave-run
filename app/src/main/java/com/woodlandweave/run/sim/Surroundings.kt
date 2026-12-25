/*
 * Woodland Weave Run - sim/Surroundings.kt
 * What is to be heard of the place where the ear is (7.0.0): the nearest waterfall and the nearest lava, how far and on which side, and whether it is in a glass pipe or under water.
 * On the courses and in the wilds of the running modes alike. Pure Kotlin (SurroundingsTest); audio/Surround.kt makes the sound of it.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.CourseWorld
import com.woodlandweave.run.world.Fall
import com.woodlandweave.run.world.LavaField
import com.woodlandweave.run.world.Terrain
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class Surroundings {
    /** 0 out of hearing .. 1 in it; and -1 (left) .. 1 (right). */
    var fall = 0.0; private set
    var fallSide = 0.0; private set
    var lava = 0.0; private set
    var lavaSide = 0.0; private set
    /** Its water stands over the ear. */
    var under = false; private set
    /** How deep in a cave it is: 0 in the open and at a mouth, 1 well inside. */
    var cave = 0.0; private set
    private val aside = DoubleArray(1)

    /** The lava of one field as points some [STEP] m apart, by cells: the nearest is found quickly. */
    private class Pools(f: LavaField, t: Terrain) {
        val cells = HashMap<Long, ArrayList<FloatArray>>()
        init { val d = max(1, (STEP / Terrain.STEP).toInt())
            for (j in 0 until t.nz step d) for (i in 0 until t.nx step d) { val y = f.level[j * t.nx + i]; if (y > LavaField.NONE + 1) { val x = t.x0 + i * Terrain.STEP; val z = t.z0 + j * Terrain.STEP; cells.getOrPut(key(floor(x / CELL).toInt(), floor(z / CELL).toInt())) { ArrayList() } += floatArrayOf(x.toFloat(), y, z.toFloat()) } } }
        fun key(a: Int, b: Int) = (a.toLong() shl 32) xor (b.toLong() and 0xffffffffL)
    }
    private var course: CourseWorld? = null; private var pools: Pools? = null; private val caves = HashMap<Int, Pools>()
    private var best = 0.0; private var bx = 0.0; private var bz = 0.0

    private fun quiet() { fall = 0.0; fallSide = 0.0; lava = 0.0; lavaSide = 0.0; under = false; cave = 0.0 }

    /** On a course: the ear at ([x], [y], [z]), ([rx], [rz]) to its right. */
    fun course(w: CourseWorld, x: Double, y: Double, z: Double, rx: Double, rz: Double) {
        quiet()
        if (course !== w) { course = w; pools = w.lava?.let { Pools(it, w.terrain) } }
        best = 1e9; for (f in w.placed.falls) water(f, x, y, z, 0.0, 0.0); hearWater(x, z, rx, rz)
        best = 1e9; pools?.let { near(it, x, y, z, 0.0, 0.0) }; hearLava(x, z, rx, rz)
        under = w.waterAt(x, z)?.let { y < it.level - .1 } == true
    }

    /** In the running modes: the same with the caves near, the volcano and the ponds. */
    fun wilds(x: Double, y: Double, z: Double, rx: Double, rz: Double) {
        quiet()
        val at = Footing.patch; val list = at?.caves ?: emptyList()
        for (c in list) if (c.cave.ready) { val i = c.cave.place(x - c.sx, z - c.sz, 1.0, aside); if (i >= 0) { val l = c.cave.built.line; if (y < l.y[i] + l.roof[i] + 2) cave = max(cave, l.dark[i]) } }
        best = 1e9; for (c in list) if (c.cave.ready) for (f in c.cave.built.placed.falls) water(f, x, y, z, c.sx, c.sz); hearWater(x, z, rx, rz)
        best = 1e9; for (c in list) if (c.cave.ready) pool(c.cave)?.let { near(it, x, y, z, c.sx, c.sz) }
        val gap = if (Volcano.near(x, z)) Volcano.gap(x, z) else 99.0
        if (gap < REACH && gap < best) { best = max(0.0, gap); val o = DoubleArray(2); Volcano.off(x, z, o); bx = x - o[0] * max(gap, .5); bz = z - o[1] * max(gap, .5) }
        hearLava(x, z, rx, rz)
        under = Wilds.pondAt(x, z)?.let { y < it.level - .05 && Wilds.deep(x, z) > -2 } == true
    }

    private fun pool(c: WildCave): Pools? { val f = c.built.ground.lava ?: return null; return caves.getOrPut(c.number) { Pools(f, c.built.ground.terrain) } }

    /** The nearest water of a fall: its sheet stands across the way, from its foot to its lip. */
    private fun water(f: Fall, x: Double, y: Double, z: Double, sx: Double, sz: Double) {
        val dx = x - f.x - sx; val dz = z - f.z - sz; val on = dx * f.dx + dz * f.dz; val side = -dx * f.dz + dz * f.dx; val s = side.coerceIn(-f.half, f.half); val h = y.coerceIn(f.y, f.top)
        val d = sqrt(on * on + (side - s) * (side - s) + (y - h) * (y - h)); if (d < best) { best = d; bx = f.x + sx - f.dz * s; bz = f.z + sz + f.dx * s }
    }
    private fun near(p: Pools, x: Double, y: Double, z: Double, sx: Double, sz: Double) {
        val qx = x - sx; val qz = z - sz; val ci = floor(qx / CELL).toInt(); val cj = floor(qz / CELL).toInt()
        for (a in -2..2) for (b in -2..2) { val l = p.cells[p.key(ci + a, cj + b)] ?: continue
            for (k in l.indices) { val q = l[k]; val dx = q[0] - qx; val dz = q[2] - qz; val dy = (q[1] - y) * .7; val d = max(0.0, sqrt(dx * dx + dz * dz + dy * dy) - STEP / 2); if (d < best) { best = d; bx = q[0] + sx; bz = q[2] + sz } } }
    }
    private fun side(x: Double, z: Double, rx: Double, rz: Double): Double { val dx = bx - x; val dz = bz - z; val d = sqrt(dx * dx + dz * dz); return if (d < 1e-3) 0.0 else ((dx * rx + dz * rz) / d * min(1.0, d / 7)).coerceIn(-1.0, 1.0) }
    private fun hearWater(x: Double, z: Double, rx: Double, rz: Double) { if (best < FAR) { val u = 1 - best / FAR; fall = u * u * u * .55 + .45 * max(0.0, 1 - best / 22).let { it * it }; fallSide = side(x, z, rx, rz) } }
    private fun hearLava(x: Double, z: Double, rx: Double, rz: Double) { if (best < REACH) { val u = 1 - best / REACH; lava = Math.pow(u, 1.4); lavaSide = side(x, z, rx, rz) } }

    companion object {
        /** So far (m) a fall is heard, and lava. */
        const val FAR = 130.0; const val REACH = 60.0
        private const val STEP = 8.0; private const val CELL = 32.0
    }
}
