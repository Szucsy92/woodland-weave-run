/*
 * Woodland Weave Run - GalleryTest.kt (unit test)
 * Tests: the element viewer (which elements, where the camera stands, which layers draw).
 */
package com.woodlandweave.run

import com.woodlandweave.run.gallery.Gallery
import com.woodlandweave.run.gallery.GalleryGroup
import com.woodlandweave.run.gallery.GalleryView
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.Wilds
import com.woodlandweave.run.sim.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/** The element viewer (developer settings, bottom tab): which elements it has, where it finds them, and the Follow orb's route through a grove. */
class GalleryTest {
    private fun wrap(a: Double): Double { var r = a; while (r > PI) r -= 2 * PI; while (r < -PI) r += 2 * PI; return r }

    @Test fun everythingIsShownOutsideTheViewer() {
        Gallery.item = null
        for (layer in listOf("trees", "orbs", "gates", "relics", "daygates", "holes", "lights", "atmos", "shadows")) assertTrue(layer, Gallery.shows(layer))
    }

    @Test fun anElementShowsOnlyItsOwnLayers() {
        try {
            Gallery.item = Gallery.byId("gate")
            assertTrue(Gallery.shows("gates")); assertTrue(Gallery.shows("trees")); assertTrue(!Gallery.shows("orbs")); assertTrue(!Gallery.shows("holes"))   // (the forest round it stays, as in the GameStudio game view)
            Gallery.item = Gallery.byId("orb-boost")
            assertTrue(Gallery.shows("orbs")); assertTrue(!Gallery.shows("gates"))
        } finally { Gallery.item = null }
    }

    @Test fun everyItemHasAUniqueIdAndAPlaceInTheWorld() {
        assertEquals(Gallery.items.size, Gallery.items.map { it.id }.toSet().size)
        for (item in Gallery.items) assertNotNull("no place for ${item.id}", Gallery.locate(item.id))
    }

    @Test fun everyGroupHasItsElementsAndNoneIsLeftOut() {
        for (g in GalleryGroup.values()) assertTrue("only ${Gallery.of(g).size} in ${g.label}", Gallery.of(g).size >= 5)
        for (item in Gallery.items) assertTrue(item.id, item.dist > 0)
        assertEquals("the row shows them group by group: all of them", Gallery.items.map { it.id }.toSet(), GalleryGroup.values().flatMap { g -> Gallery.of(g).map { it.id } }.toSet())
        for (item in Gallery.items) if (item.course >= 0) { assertTrue(item.id, item.mode.pod && item.course < CourseCatalog.count); if (item.view == GalleryView.RACE) assertTrue(item.id, item.from in 0.0..CourseCatalog.specs[item.course].knots.size.toDouble() && item.secs > 3) } else assertTrue(item.id, !item.mode.pod)
    }

    @Test fun thePlacesAreWhatTheyAreCalled() {
        fun at(id: String) = Gallery.locate(id)!!
        for ((id, land) in listOf("dunes" to Wilds.DUNES, "gorge" to Wilds.GORGE, "canyon" to Wilds.CANYON, "volcano" to Wilds.VOLCANIC)) assertEquals(id, land, Wilds.kind(at(id).x, at(id).z))
        assertTrue("no deep water", Wilds.deep(at("deep").x, at("deep").z) > 8); assertTrue("no lava", Volcano.gap(at("lava").x, at("lava").z) < 6)
        val c = Gallery.caveOf("firecave"); assertEquals(Wilds.VOLCANIC, Wilds.kind(c.x, c.z)); assertTrue(Gallery.caveOf("fall").built.placed.falls.isNotEmpty())
    }

    /** The walks through the lands: long, without a sharp bend or a steep step, clear of trunks and water, and in the land they are called after. */
    @Test fun theWalksGoThroughTheirLands() {
        val walks = Gallery.items.filter { it.view == GalleryView.WALK }; assertEquals(setOf("forest", "xmas", "dunes", "gorge", "canyon"), walks.map { it.id }.toSet())
        for (item in walks) {
            val from = Gallery.locate(item.id)!!; val w = Gallery.walk(from, .57); val kind = Wilds.kind(from.x, from.z); val n = w.x.size; assertTrue("${item.id}: only ${w.length} m", w.length > 200)
            val trees = treesAround(floor(from.x / CELL).toInt(), floor(from.z / CELL).toInt(), .57, 42).filter { !it.isSunk && it.offLava && !it.isBare }; var other = 0; var close = 0
            for (k in 1 until n - 1) {
                val a = kotlin.math.atan2(w.x[k] - w.x[k - 1], w.z[k] - w.z[k - 1]); val b = kotlin.math.atan2(w.x[k + 1] - w.x[k], w.z[k + 1] - w.z[k]); assertTrue("${item.id}: a bend of ${wrap(b - a)} at $k", abs(wrap(b - a)) < .36)
                assertTrue("${item.id}: a step at $k", abs(Wilds.floor(w.x[k + 1], w.z[k + 1]) - Wilds.floor(w.x[k], w.z[k])) < 1.8)
                if (Wilds.kind(w.x[k], w.z[k]) != kind) other++; assertTrue("${item.id}: at $k", Wilds.free(w.x[k], w.z[k]))
                if (trees.any { hypot(it.x - w.x[k], it.z - w.z[k]) < kotlin.math.max(it.collisionRadii.first, if (it.stone()) it.outline.first else 0.0) + .6 }) close++ }
            assertTrue("${item.id}: $other of $n points in another land", other < n / 8); assertTrue("${item.id}: $close of $n points by a trunk", close < n / 12)
        }
    }

    @Test fun theOrbsGetThroughEveryPieceOfTheCourses() {
        for (item in Gallery.items) if (item.view == GalleryView.RACE) {
            val s = Simulation(); s.trackId = item.course; s.raceField = emptyList(); s.reset(Difficulty.NORMAL, GameMode.RACE, Phase.RUNNING); s.race.countdown = 0.0; s.throttle = true
            val l = RaceTrack.line; val i = l.atKnot(item.from); putOnLine(s, 0, i, 0.0, raceTop(Difficulty.NORMAL) * .82); val from = s.race.arc; val had = s.race.resets
            for (k in 0 until (item.secs * 60).toInt()) { s.elapsed += 1.0 / 60; stepRace(s, lineSteer(s, 0.0, 30.0, 1.9).coerceIn(-1.0, 1.0), 1.0 / 60) }
            assertEquals("${item.id}: put back", had, s.race.resets); assertTrue("${item.id}: only ${s.race.arc - from} m", s.race.arc - from > 120)
        }
        RaceTrack.select(0)
    }

    @Test fun theTreeSpotGivesTheSpeciesAsked() {
        for ((id, species) in listOf("oak" to 0, "pine" to 1, "ancient" to 2)) {
            val spot = Gallery.locate(id)!!
            val got = minOf(2, floor(hash(floor(spot.x).toInt(), floor(spot.z).toInt(), 200) * 3).toInt())
            assertEquals(id, species, got)
        }
    }

    @Test fun followRunOffKeepsClearOfTheTrunksAndComesBack() {
        val trees = treesAround(0, 0)
        val c = Gallery.groveCentre(trees, 0.0, 0.0)
        val round = trees.filter { kotlin.math.hypot(it.x - c.first, it.z - c.second) > 5.0 }
        for ((dx, dz) in listOf(1.0 to 0.0, 0.0 to 1.0, -0.7 to 0.7, 0.3 to -1.0)) {
            val f = Gallery.fleePath(round, c.first, c.second, dx, dz)
            val o = DoubleArray(3); var t = 0.0; var worst = Double.MAX_VALUE; var far = 0.0
            while (f.at(t, o)) {
                for (tr in round) worst = minOf(worst, kotlin.math.hypot(o[0] - tr.x, o[1] - tr.z) - 0.45 * tr.scale)
                far = maxOf(far, kotlin.math.hypot(o[0] - c.first, o[1] - c.second)); t += 0.05
            }
            assertTrue("through a trunk ($dx, $dz): $worst", worst > 0.3)
            assertTrue("it did not run off ($dx, $dz): $far", far > 5.0)
            // round a trunk, not an empty circle: a full turn about the trunk it picked
            val tr = f.round
            assertTrue("it ran round no trunk ($dx, $dz)", tr != null)
            var turn = 0.0; var t2 = 0.0; val q = DoubleArray(3); f.at(0.0, q); var a0 = kotlin.math.atan2(q[1] - tr!!.z, q[0] - tr.x)
            while (f.at(t2, q)) { val a1 = kotlin.math.atan2(q[1] - tr.z, q[0] - tr.x); turn += wrap(a1 - a0); a0 = a1; t2 += 0.02 }
            assertTrue("it did not go round the trunk ($dx, $dz): ${"%.2f".format(turn)} rad", kotlin.math.abs(turn) > 5.5)
            assertEquals(c.first, o[0], 1e-9); assertEquals(c.second, o[1], 1e-9)
        }
    }
}
