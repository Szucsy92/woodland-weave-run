package com.woodlandweave.run

import com.woodlandweave.run.gallery.Gallery
import com.woodlandweave.run.sim.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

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

    @Test fun theTreeSpotGivesTheSpeciesAsked() {
        for ((id, species) in listOf("oak" to 0, "pine" to 1, "ancient" to 2)) {
            val spot = Gallery.locate(id)!!
            val got = minOf(2, floor(hash(floor(spot.x).toInt(), floor(spot.z).toInt(), 200) * 3).toInt())
            assertEquals(id, species, got)
        }
    }

    /** A grove of trunks round the centre: the route is a closed, smooth loop that keeps clear of every one of them. */
    @Test fun followRouteWeavesThroughAGroveAndKeepsClear() {
        val trees = (0 until 11).map { i ->
            val a = i * 2 * PI / 11 + 0.2 * sin(i * 1.7); val r = 6.0 + 4.0 * ((i * 7) % 5) / 4.0
            Tree(100.0 + cos(a) * r, 50.0 + sin(a) * r, 0.9 + 0.1 * (i % 3), "t$i")
        }
        val route = Gallery.buildRoute(trees, 100.0, 50.0)
        assertTrue("too short: ${route.length}", route.length > 25.0)
        val clear = Gallery.routeClearance(route, trees)
        assertTrue("it passes $clear m from a trunk's edge", clear > 0.5)
        val a = DoubleArray(3); val b = DoubleArray(3)
        route.pointAt(0.0, a); route.pointAt(route.length, b)
        assertTrue("not closed", hypot(a[0] - b[0], a[1] - b[1]) < 0.2)
        // smooth: no cusp (the heading turns less than a radian per half metre all the way round)
        var worst = 0.0; var d = 0.0
        route.pointAt(0.0, a)
        while (d < route.length) {
            d += 0.5; route.pointAt(d, b)
            worst = maxOf(worst, abs(wrap(b[2] - a[2]))); System.arraycopy(b, 0, a, 0, 3)
        }
        assertTrue("a sharp turn: $worst rad per 0.5 m", worst < 1.0)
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
