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
            assertTrue(Gallery.shows("gates")); assertTrue(!Gallery.shows("trees")); assertTrue(!Gallery.shows("orbs")); assertTrue(!Gallery.shows("holes"))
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
}
