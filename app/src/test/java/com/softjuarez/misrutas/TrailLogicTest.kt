package com.softjuarez.misrutas

import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.GpxHelper
import com.softjuarez.misrutas.data.MEXICAN_STATES
import com.softjuarez.misrutas.data.MexicoBounds
import com.softjuarez.misrutas.data.MexicoTrailCatalog
import com.softjuarez.misrutas.data.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailLogicTest {

    @Test
    fun mexicanStatesCountIs32() {
        assertEquals(32, MEXICAN_STATES.size)
        assertTrue(MEXICAN_STATES.contains("Ciudad de México"))
        assertTrue(MEXICAN_STATES.contains("Nuevo León"))
        assertTrue(MEXICAN_STATES.contains("Oaxaca"))
    }

    @Test
    fun catalogRoutesAreWithinMexicoBounds() {
        assertTrue(MexicoTrailCatalog.featuredTrails.size >= 10)
        MexicoTrailCatalog.featuredTrails.forEach { route ->
            assertTrue("Route ${route.name} must have >= 2 points", route.points.size >= 2)
            assertTrue("Route ${route.name} distance > 0", route.distanceMeters > 0.0)
            route.points.forEach { pt ->
                assertTrue(
                    "Lat ${pt.latitude} out of Mexico bounds for ${route.name}",
                    pt.latitude in MexicoBounds.SOUTH..MexicoBounds.NORTH
                )
                assertTrue(
                    "Lon ${pt.longitude} out of Mexico bounds for ${route.name}",
                    pt.longitude in MexicoBounds.WEST..MexicoBounds.EAST
                )
            }
        }
    }

    @Test
    fun haversineAndElevationCalculationAreAccurate() {
        // Dos puntos separados aprox ~1.11 km en latitud cerca de CDMX
        val pts = listOf(
            TrackPoint(19.4300, -99.1332, altitudeMeters = 2240.0),
            TrackPoint(19.4400, -99.1332, altitudeMeters = 2300.0),
            TrackPoint(19.4450, -99.1332, altitudeMeters = 2280.0)
        )
        val dist = GeoMath.totalDistanceMeters(pts)
        assertTrue("Expected ~1668 m, got $dist", dist in 1600.0..1750.0)
        assertEquals(60.0, GeoMath.elevationGainMeters(pts), 0.1)
        assertEquals(20.0, GeoMath.elevationLossMeters(pts), 0.1)
    }

    @Test
    fun gpxExportContainsTrackAndWaypoints() {
        val sample = MexicoTrailCatalog.featuredTrails.first()
        val xml = GpxHelper.toGpxXml(sample)
        assertTrue(xml.contains("<gpx version=\"1.1\""))
        assertTrue(xml.contains("<trkpt"))
        assertTrue(xml.contains("<wpt"))
        assertTrue(xml.contains(sample.name))
    }
}
