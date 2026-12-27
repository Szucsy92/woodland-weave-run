/*
 * Woodland Weave Run - sim/Starts.kt
 * Where a run begins (5.6.0). Until now always at the middle of the world, in the old wood; now where the player puts his orb on the map, or in the land he picks in the menu ([StartPlace]),
 * each time at another place of it. A start is dry, open ground, clear of caves, lava, gates and holes, with no trunk on the first metres of the way, and if one is near he faces one of the world's sights.
 * Not for the Racer: its courses have their grid.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Sight
import com.woodlandweave.run.world.Sights
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** What the menu offers: the map, the middle of the world as it always was, or one land ([land], as Wilds numbers them; -1: none in particular). */
enum class StartPlace(val label: String, val land: Int) {
    /** He picks the place himself, on the map (sim/WorldMap.kt, 7.9.0; instead of "Random" since 7.9.3, which a phone that had it set finds itself on too). */
    MAP("Map", -1), CENTRE("Old wood", Wilds.WOOD), DUNES("Dunes", Wilds.DUNES), GORGE("Red gorge", Wilds.GORGE), CANYON("Canyon", Wilds.CANYON),
    MOUNTAIN("Mountain", Wilds.MOUNTAIN), HIGHLAND("Highland", Wilds.HIGHLAND), DUSK("Dusk land", Wilds.DUSK), VOLCANO("Volcano", Wilds.VOLCANIC);
    /** The next one in the menu's row, [by] 1 or -1, round and round. */
    fun step(by: Int): StartPlace = values()[(ordinal + by).mod(values().size)]
}

/** A start: the place and the way he faces; [land] is the land it lies in. */
class Start(val x: Double, val z: Double, val heading: Double, val land: Int) { companion object { val MIDDLE = Start(0.0, 0.0, 0.0, Wilds.WOOD) } }

object Starts {
    /** No trunk nearer than this to the start, and none this near his way over the first [WAY] m. */
    const val ROOM = 5.0; const val LANE = 2.4; const val WAY = 24.0
    /** A sight within this far (m) is what he faces. */
    private const val VIEW = 420.0

    /** A start in the land [at] asks for; without one ([StartPlace.MAP]: what stands behind the menu of a phone that cannot play its films) in any but the land [last] (the one before). Reads the world: not on the game's thread. */
    fun pick(at: StartPlace, last: Int, r: Random = Random): Start {
        if (at == StartPlace.CENTRE) return Start.MIDDLE
        val land = if (at.land >= 0) at.land else (0 until Wilds.LANDS).filter { it != last }.let { it[r.nextInt(it.size)] }
        // (a land is a tenth of the world or so: most tries fall outside it and cost nothing)
        for (k in 0 until 6000) {
            val x = (r.nextDouble() - .5) * Wilds.SIZE; val z = (r.nextDouble() - .5) * Wilds.SIZE
            if (Wilds.kind(x, z) != land || !fits(x, z, k < 4000)) continue   // (with the developer sliders far up there are gates everywhere: then beside one)
            return Start(x, z, facing(x, z, r) ?: continue, land)
        }
        return Start.MIDDLE
    }

    /** Why one cannot begin somewhere. */
    enum class No(val says: String) { WATER("Too deep to stand there"), LAVA("That is lava"), ROCK("No room to stand there") }
    /**
     * A start where he has put his orb, or as near to it as one can stand ([AROUND] m at most), looking the way [heading] if it is free, else as little aside as it takes. If there is none, [why] is told.
     */
    fun by(x0: Double, z0: Double, heading: Double, why: (No) -> Unit = {}): Start? {
        val x = Wilds.near(x0); val z = Wilds.near(z0); if (Wilds.deep(x, z) > 6.0) { why(No.WATER); return null }; if (Volcano.gap(x, z) < -2) { why(No.LAVA); return null }
        val all = trunks(x, z)
        fun stands(a: Double, b: Double): Boolean {
            if (Wilds.deep(a, b) > -1.0 || Volcano.gap(a, b) < 6 || Wilds.caves.any { hypot(Wilds.near(a - it.x), Wilds.near(b - it.z)) < it.len / 2 + 26 }) return false
            if (abs(Wilds.floor(a + 3, b) - Wilds.floor(a - 3, b)) > 6 || abs(Wilds.floor(a, b + 3) - Wilds.floor(a, b - 3)) > 6) return false
            return all.none { hypot(it.x - a, it.z - b) < it.outline.first + 1.1 }
        }
        var r = 0.0; while (r <= AROUND) { val n = if (r == 0.0) 1 else 10; for (k in 0 until n) { val a = 2 * PI * k / n + r; val px = x + cos(a) * r; val pz = z + sin(a) * r; if (stands(px, pz)) return Start(px, pz, free(px, pz, heading, all), Wilds.kind(px, pz)) }; r += .8 }
        why(No.ROCK); return null
    }
    private const val AROUND = 24.0
    /** The way nearest to [heading] in which no trunk stands before him for the first dozen metres. */
    private fun free(x: Double, z: Double, heading: Double, trees: List<Tree>): Double {
        for (k in 0..24) { val h = heading + (if (k % 2 == 0) 1 else -1) * ((k + 1) / 2) * .13; val dx = -sin(h); val dz = -cos(h)
            if (trees.none { t -> val a = (t.x - x) * dx + (t.z - z) * dz; a in 0.0..13.0 && abs(-(t.x - x) * dz + (t.z - z) * dx) < t.outline.first + .7 }) return atan2(sin(h), cos(h)) }
        return heading
    }

    private fun fits(x: Double, z: Double, alone: Boolean): Boolean {
        if (hypot(x, z) < 12) return false   // (the middle's own clearing: that is the other start)
        if (!Wilds.free(x, z) || abs(Wilds.floor(x + 6, z) - Wilds.floor(x - 6, z)) > 5 || abs(Wilds.floor(x, z + 6) - Wilds.floor(x, z - 6)) > 5) return false
        return !(alone && busy(x, z)) && trunks(x, z).none { hypot(it.x - x, it.z - z) < ROOM }
    }
    private fun busy(x: Double, z: Double) = holesAround(x, z).any { hypot(it.x - x, it.z - z) < 40 } || gatesAround(x, z).any { hypot(it.x - x, it.z - z) < 30 } || dayGatesAround(x, z).any { hypot(it.x - x, it.z - z) < 30 }
    /** The trunks and stones that can stand there, on whichever difficulty (the one with the most of them). */
    private val thick get() = Difficulty.values().maxOf { levelOf(it).treeGap }
    private fun trunks(x: Double, z: Double) = treesAround(floor(x / CELL).toInt(), floor(z / CELL).toInt(), thick, 5)

    /** The way he faces: to the nearest sight if there is one about, else anywhere; with a free lane before him on ground one can run. */
    private fun facing(x: Double, z: Double, r: Random): Double? {
        val q: Sight? = Sights.all.filter { Sights.distance(it, x, z) in 60.0..VIEW }.minByOrNull { Sights.distance(it, x, z) }
        val h0 = if (q == null) r.nextDouble() * 2 * PI else atan2(-Wilds.near(q.x - x), -Wilds.near(q.z - z)); val trees = trunks(x, z)
        // (to it, or a little to one side of it; without a sight any way will do)
        for (k in 0 until (if (q == null) 24 else 9)) { val h = h0 + (if (k % 2 == 0) 1 else -1) * ((k + 1) / 2) * .13 * (if (q == null) 2 else 1); if (lane(x, z, h, trees)) return atan2(sin(h), cos(h)) }
        return null
    }
    private fun lane(x: Double, z: Double, h: Double, trees: List<Tree>): Boolean {
        val dx = -sin(h); val dz = -cos(h)
        for (t in trees) { val a = (t.x - x) * dx + (t.z - z) * dz; if (a in 0.0..WAY && abs(-(t.x - x) * dz + (t.z - z) * dx) < LANE) return false }
        var y = Wilds.floor(x, z)
        for (i in 1..8) { val a = x + dx * i * 6; val b = z + dz * i * 6; val n = Wilds.floor(a, b); if (abs(n - y) > 3.6 || !Wilds.free(a, b) || Volcano.gap(a, b) < 30) return false; y = n }
        return true
    }
}

/**
 * Starts that are ready to be stood on: one in every land, its ground made already (5.9.2). So a land picked in the menu is there in the next frame, whole, and not after its ground has been worked out.
 * Filled in the background while the menu is open; what is taken is replaced.
 */
class StartShelf(private val make: (Double, Double) -> WildPatch = Footing::make) {
    class Ready(val start: Start, val ground: WildPatch)
    private val shelf = HashMap<StartPlace, Ready>(); private var age = 0
    val size: Int @Synchronized get() = shelf.size

    /** The start in the land [at] asks for, if there is one; without a land any but [last]. */
    @Synchronized fun take(at: StartPlace, last: Int, r: Random = Random): Ready? {
        if (at.land >= 0) return shelf.remove(at)
        val k = shelf.keys.filter { it.land != last }; return if (k.isEmpty()) null else shelf.remove(k[r.nextInt(k.size)])
    }
    /** The world has changed (the developer's gates and holes): none of them holds any more. */
    @Synchronized fun clear() { shelf.clear(); age++ }

    /** Puts one into every land that has none, those next to [at] in the menu's row first, as long as [on] says so. Takes a while: not on the game's thread. */
    fun fill(at: StartPlace, on: () -> Boolean) {
        val all = StartPlace.values(); val from = age
        for (k in all.indices.sortedBy { k -> val d = (k - at.ordinal).mod(all.size); minOf(d, all.size - d) }) {
            val p = all[k]; if (p.land < 0 || synchronized(this) { p in shelf }) continue
            if (!on()) return
            val s = Starts.pick(p, -1); val g = make(s.x, s.z)
            synchronized(this) { if (age != from) return; shelf[p] = Ready(s, g) }
        }
    }
}
