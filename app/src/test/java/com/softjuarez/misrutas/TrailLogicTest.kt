package com.softjuarez.misrutas

import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.GpxHelper
import com.softjuarez.misrutas.data.MEXICAN_STATES
import com.softjuarez.misrutas.data.MexicoBounds
import com.softjuarez.misrutas.data.MexicoTrailCatalog
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.network.SummitWeatherForecast
import com.softjuarez.misrutas.offline.MexicoStateRegions
import com.softjuarez.misrutas.offline.OfflineMapFormat
import com.softjuarez.misrutas.offline.OfflineMapManager
import com.softjuarez.misrutas.safety.MexicoRescueDirectory
import com.softjuarez.misrutas.safety.MountainChecklist
import com.softjuarez.misrutas.safety.MountainMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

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

    @Test
    fun kilometerMilestonesInterpolateEvery1Km() {
        // ~3.33 km de norte a sur (~0.03 grados de latitud)
        val pts = listOf(
            TrackPoint(19.0000, -99.1000, altitudeMeters = 2000.0),
            TrackPoint(19.0300, -99.1000, altitudeMeters = 2300.0)
        )
        val milestones = GeoMath.computeKilometerMilestones(pts)
        assertEquals(3, milestones.size)
        assertEquals(1, milestones[0].kmNumber)
        assertEquals(2, milestones[1].kmNumber)
        assertEquals(3, milestones[2].kmNumber)
        assertEquals("Km 1", milestones[0].label)
        assertTrue("Progress must increase", milestones[0].progressFraction < milestones[1].progressFraction)
        assertTrue("Interpolated altitude must be between 2000 and 2300", (milestones[0].altitudeMeters ?: 0.0) in 2050.0..2150.0)
    }

    @Test
    fun shortRouteCreatesSingleFallbackMilestone() {
        val shortPts = listOf(
            TrackPoint(19.0000, -99.1000, altitudeMeters = 2100.0),
            TrackPoint(19.0030, -99.1000, altitudeMeters = 2120.0)
        )
        val milestones = GeoMath.computeKilometerMilestones(shortPts)
        assertEquals(1, milestones.size)
        assertEquals(0, milestones.first().kmNumber)
        assertEquals(1f, milestones.first().progressFraction, 0.001f)
    }

    @Test
    fun utmConversionForMexicoCityIsZone14Q() {
        val utm = MountainMath.latLonToUtm(19.4326, -99.1332)
        assertEquals(14, utm.zoneNumber)
        assertEquals('Q', utm.zoneLetter)
        assertTrue("Easting ~486026, got ${utm.easting}", utm.easting in 484000.0..488000.0)
        assertTrue("Northing ~2148900, got ${utm.northing}", utm.northing in 2147000.0..2151000.0)
    }

    @Test
    fun offlineSolarCalculationProducesValidMexicoDaylightWindow() {
        val tz = TimeZone.getTimeZone("America/Mexico_City")
        val solar = MountainMath.computeSolarInfo(19.4326, -99.1332, timeZone = tz)
        // Amanecer entre 05:30 (330m) y 08:00 (480m), atardecer entre 17:30 (1050m) y 20:30 (1230m)
        assertTrue("Sunrise ${solar.sunriseMinutesOfDay} out of range", solar.sunriseMinutesOfDay in 330..480)
        assertTrue("Sunset ${solar.sunsetMinutesOfDay} out of range", solar.sunsetMinutesOfDay in 1050..1230)
        assertTrue("Civil twilight after sunset", solar.civilTwilightEndMinutesOfDay > solar.sunsetMinutesOfDay)
    }

    @Test
    fun offTrackDistanceAndBearingWorkCorrectly() {
        val trail = listOf(
            TrackPoint(19.3000, -99.3000),
            TrackPoint(19.3100, -99.3000)
        )
        // Usuario desviado ~105 m al Este del sendero
        val prox = MountainMath.distanceToPolylineMeters(19.3050, -99.2990, trail)
        assertNotNull(prox)
        assertTrue("Expected ~105m, got ${prox!!.distanceMeters}", prox.distanceMeters in 90.0..120.0)
        assertEquals("O", MountainMath.cardinalDirectionEs(prox.bearingToTrailDegrees))
    }

    @Test
    fun offlineMapFormatDetectionSupportsMapsforgeAndMbtiles() {
        assertEquals(OfflineMapFormat.MAPSFORGE_VECTOR, OfflineMapManager.detectFormat("mexico_v5.map"))
        assertEquals(OfflineMapFormat.MBTILES_ARCHIVE, OfflineMapManager.detectFormat("izta_popo.mbtiles"))
        assertEquals(OfflineMapFormat.SQLITE_ARCHIVE, OfflineMapManager.detectFormat("nevado.sqlite"))
        assertEquals("360.0 MB", OfflineMapManager.formatBytes(360L * 1024L * 1024L))
    }

    @Test
    fun all32MexicanStatesHaveValidBoundsAndReasonableEstimates() {
        assertEquals(32, MexicoStateRegions.allStates.size)
        MexicoStateRegions.allStates.forEach { state ->
            assertTrue("${state.name} north > south", state.north > state.south)
            assertTrue("${state.name} east > west", state.east > state.west)
            val est = MexicoStateRegions.estimateDownload(state, highDetail = true)
            assertTrue("${state.name} tileCount > 0", est.tileCount > 0)
            assertTrue("${state.name} tileCount <= 1100", est.tileCount <= 1100)
        }
    }

    @Test
    fun mountainTimePlanAccountsForAltitudeAndElevationGain() {
        val izta = MexicoTrailCatalog.featuredTrails.first { it.id == "mx-izta-joya" }
        val tepozteco = MexicoTrailCatalog.featuredTrails.first { it.id == "mx-tepozteco" }
        val iztaPlan = MountainMath.estimateMountainPlan(izta)
        val tepPlan = MountainMath.estimateMountainPlan(tepozteco)
        assertTrue("Izta high altitude should take longer than Tepozteco", iztaPlan.estimatedMinutes > tepPlan.estimatedMinutes)
        assertTrue("Recommended water >= 1.0 L", iztaPlan.recommendedWaterLiters >= 1.0)
        assertEquals("Tormenta eléctrica", SummitWeatherForecast.weatherCodeToSpanish(95))
    }

    @Test
    fun gearChecklistAdaptsToHighAltitudePeaks() {
        val orizaba = MexicoTrailCatalog.featuredTrails.first { it.id == "mx-pico-orizaba" }
        val tepozteco = MexicoTrailCatalog.featuredTrails.first { it.id == "mx-tepozteco" }
        val oriItems = MountainChecklist.itemsForRoute(orizaba, MountainMath.estimateMountainPlan(orizaba))
        val tepItems = MountainChecklist.itemsForRoute(tepozteco, MountainMath.estimateMountainPlan(tepozteco))
        assertTrue("Orizaba includes technical gear", oriItems.any { it.id == "technical_gear" })
        assertTrue("Tepozteco omits technical crampons", tepItems.none { it.id == "technical_gear" })
    }

    @Test
    fun rescueDirectoryFindsNearestMexicanMountain() {
        assertEquals("orizaba", MexicoRescueDirectory.findNearestZone(19.05, -97.27)?.id)
        assertEquals("iztaccihuatl", MexicoRescueDirectory.findNearestZone(19.16, -98.64)?.id)
        assertEquals("nevado_toluca", MexicoRescueDirectory.findNearestZone(19.11, -99.76)?.id)
        assertEquals("malinche", MexicoRescueDirectory.findNearestZone(19.24, -98.03)?.id)
        assertEquals("ajusco", MexicoRescueDirectory.findNearestZone(19.21, -99.26)?.id)
    }
}
