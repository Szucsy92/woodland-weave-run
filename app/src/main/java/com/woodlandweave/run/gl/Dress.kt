/*
 * Woodland Weave Run - gl/Dress.kt
 * One of the two looks of the game (Settings, Graphics: Life-like nature) with all that is its own: the pictures of the trees and of the grounds, and the shapes of the crowns. It is brought up aside (8.8.0): unpacked and
 * worked out on another thread, sent up a little a frame, while the look before it, or as the app opens the menu's film, is still in the picture. Until then all of it came up at once on the thread that draws: the app stood
 * for that long as it opened, and again when he went over from the one look to the other.
 */
package com.woodlandweave.run.gl

import android.content.Context
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask

/** [on]: the thread it is unpacked on. [half]: every picture at half its size, for a phone whose picture is too small to show the rest. [grounds]: the lands' soils, by name. */
internal class Dress(context: Context, on: Executor, val real: Boolean, half: Boolean, grounds: List<String>) {
    private val all = ArrayList<StagedPicture>()
    private val pic = { name: String, kind: Int -> StagedPicture(on, context, name, kind, half).also { all += it } }
    private val d = if (real) "real/" else ""
    val bark = pic(if (real) "real/bark.jpg" else "tree-bark-atlas.jpg", StagedPicture.COLOUR); val barkNormal = pic(if (real) "real/bark-normal.jpg" else "tree-bark-normal-atlas.jpg", StagedPicture.PLAIN); val barkRough = pic(if (real) "real/bark-rough.jpg" else "tree-bark-rough-atlas.jpg", StagedPicture.GRAY)
    val floorNormal = pic(d + "ground-normal.jpg", StagedPicture.PLAIN); val rock = if (real) pic("real/rock.jpg", StagedPicture.PLAIN) else null   // (null: the drawn one, which is there in either look: CourseRenderer.flow)
    /** The plain look alone: the drawn leaves of the crowns (the inside of a life-like one wears its boughs' photograph). */
    val leaves = if (real) null else pic("leaves.jpg", StagedPicture.PLAIN); val needles = if (real) null else pic("needles.jpg", StagedPicture.PLAIN)
    /** The life-like look alone: the photographed boughs, what grows on the floor, the snow. */
    val boughs = if (real) pic("real/boughs.png", StagedPicture.CUT) else null; val herbs = if (real) pic("real/undergrowth.png", StagedPicture.CUT) else null; val snow = if (real) pic("real/snow.jpg", StagedPicture.PLAIN) else null
    private val must = all.toList()
    /** The grounds of the lands (gl/CourseRenderer.kt keeps them): a frame can do without those he is not near. The Dusk's crystal floor stays as it was drawn: there is no such thing to be photographed. */
    val soils: Map<String, StagedPicture> = grounds.associateWith { pic(if (real && it != "soil_neon") "real/$it.jpg" else "$it.jpg", StagedPicture.PLAIN) }

    /** The crowns: the clumps, and the boughs round them (null: the clumps are all there is). */
    class Crowns(val clumps: List<MeshData>, val leafy: List<MeshData>?)
    private val shapes = FutureTask { Crowns(List(3) { Foliage.mesh(it, Foliage.NEAR, if (real) CORE else 1.0) }, if (real) List(3) { Foliage.boughs(it) } else null) }.also { on.execute(it) }
    val crowns: Crowns get() = shapes.get()
    /** The same on the GPU; made by [bring]. */
    var clumps: List<Mesh> = emptyList(); private set; var leafy: List<Mesh>? = null; private set
    private var next = 0; private var whole = false

    /**
     * Brings up some more of it, [bytes] at the most. [wait]: also what is not unpacked yet is waited for; [soils]: with all the grounds (else only what no frame can do without). True when it is all there.
     */
    fun bring(bytes: Int, wait: Boolean, soils: Boolean, trees: Int): Boolean {
        if (whole) return true
        var left = bytes; val list = if (soils) all else must
        while (next < list.size) { if (left <= 0) return false; val p = list[next]; val was = p.sent; if (p.step(left, wait) == 0) { if (p.sent == was) return false; left -= p.sent - was } else { left -= p.sent - was; next++ } }
        if (clumps.isEmpty()) { if (!wait && !shapes.isDone) return false; clumps = crowns.clumps.map { Mesh(it, trees) }; leafy = crowns.leafy?.map { Mesh(it, trees) } }
        whole = true; return true
    }

    /** Everything it has on the GPU goes, but for the grounds: whoever has them ([CourseRenderer.wear]) lets them go. */
    fun release(soils: Boolean) { for (p in must) p.release(); if (soils) for (p in this.soils.values) p.release(); clumps.forEach { it.release() }; leafy?.forEach { it.release() }; clumps = emptyList(); leafy = null }

    companion object {
        /** How much of its size a clump of a crown has when photographed boughs stand round it. */
        const val CORE = .66
    }
}
