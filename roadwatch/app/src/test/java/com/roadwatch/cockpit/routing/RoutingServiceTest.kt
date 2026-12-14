package com.roadwatch.cockpit.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingServiceTest {

    private val service = RoutingService()

    @Test
    fun buildRouteRequestUrl_usesLongitudeFirstAndRequiredOsrmParameters() {
        val url = service.buildRouteRequestUrl(
            origin = RoutePoint(latitude = 13.060420, longitude = 80.249580),
            destination = RoutePoint(latitude = 13.082680, longitude = 80.270720),
        )

        assertTrue(url.startsWith("https://router.project-osrm.org/route/v1/driving/"))
        assertTrue(url.contains("80.249580,13.060420;80.270720,13.082680"))
        assertTrue(url.contains("alternatives=3"))
        assertTrue(url.contains("steps=true"))
        assertTrue(url.contains("geometries=geojson"))
        assertTrue(url.contains("overview=full"))
        assertTrue(url.contains("generate_hints=false"))
    }

    @Test
    fun parseOsrmResponse_parsesMultipleRoutesSortsFastestAndPreservesStepDetails() {
        val sampleOsrmJson = """
            {
              "code": "Ok",
              "routes": [
                {
                  "distance": 6720.5,
                  "duration": 1140.0,
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[80.2496, 13.0604], [80.2707, 13.0827]]
                  },
                  "legs": [
                    {
                      "distance": 6720.5,
                      "duration": 1140.0,
                      "steps": [
                        {
                          "distance": 6720.5,
                          "duration": 1140.0,
                          "name": "",
                          "geometry": {
                            "type": "LineString",
                            "coordinates": [[80.2496, 13.0604], [80.2707, 13.0827]]
                          },
                          "maneuver": {
                            "type": "depart",
                            "modifier": "straight",
                            "location": [80.2496, 13.0604],
                            "bearing_before": 0,
                            "bearing_after": 45
                          }
                        }
                      ]
                    }
                  ]
                },
                {
                  "distance": 5840.2,
                  "duration": 960.0,
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [
                      [80.2496, 13.0604],
                      [80.2580, 13.0690],
                      [80.2610, 13.0715],
                      [80.2707, 13.0827]
                    ]
                  },
                  "legs": [
                    {
                      "distance": 5840.2,
                      "duration": 960.0,
                      "steps": [
                        {
                          "distance": 1200.0,
                          "duration": 180.0,
                          "name": "Anna Salai",
                          "ref": "NH48",
                          "geometry": {
                            "type": "LineString",
                            "coordinates": [[80.2496, 13.0604], [80.2580, 13.0690]]
                          },
                          "maneuver": {
                            "type": "depart",
                            "modifier": "straight",
                            "location": [80.2496, 13.0604],
                            "bearing_before": 0,
                            "bearing_after": 10
                          }
                        },
                        {
                          "distance": 350.0,
                          "duration": 60.0,
                          "name": "EVR Periyar Salai",
                          "geometry": {
                            "type": "LineString",
                            "coordinates": [[80.2580, 13.0690], [80.2610, 13.0715]]
                          },
                          "maneuver": {
                            "type": "roundabout",
                            "modifier": "right",
                            "exit": 2,
                            "location": [80.2580, 13.0690],
                            "bearing_before": 10,
                            "bearing_after": 95
                          }
                        },
                        {
                          "distance": 4290.2,
                          "duration": 720.0,
                          "name": "Wallajah Road",
                          "geometry": {
                            "type": "LineString",
                            "coordinates": [[80.2610, 13.0715], [80.2707, 13.0827]]
                          },
                          "maneuver": {
                            "type": "turn",
                            "modifier": "slight left",
                            "location": [80.2610, 13.0715],
                            "bearing_before": 95,
                            "bearing_after": 60
                          }
                        },
                        {
                          "distance": 0.0,
                          "duration": 0.0,
                          "name": "Wallajah Road",
                          "geometry": {
                            "type": "LineString",
                            "coordinates": [[80.2707, 13.0827], [80.2707, 13.0827]]
                          },
                          "maneuver": {
                            "type": "arrive",
                            "location": [80.2707, 13.0827],
                            "bearing_before": 60,
                            "bearing_after": 0
                          }
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = service.parseOsrmResponse(sampleOsrmJson, calculatedAtMillis = 1_760_000_000_000L)

        assertFalse(result.hasLiveTraffic)
        assertEquals(2, result.routes.size)

        // Shortest duration (960s) sorted first as Route 1 / Fastest
        val primary = result.routes[0]
        assertEquals("Route 1", primary.label)
        assertEquals("Fastest", primary.summaryTag)
        assertEquals(5840.2, primary.distanceMeters, 0.01)
        assertEquals(960.0, primary.durationSeconds, 0.01)
        assertEquals(4, primary.geometry.size)
        assertEquals(4, primary.steps.size)

        // Step 0: Depart
        val step0 = primary.steps[0]
        assertEquals(ManeuverType.DEPART, step0.maneuverType)
        assertEquals(TurnDirection.DEPART, step0.turnDirection)
        assertEquals("Anna Salai", step0.streetName)
        assertEquals("NH48", step0.roadRef)
        assertEquals(2, step0.stepGeometry.size)
        assertTrue(step0.instructionText.contains("Anna Salai"))

        // Step 1: Roundabout with exit number 2
        val step1 = primary.steps[1]
        assertEquals(ManeuverType.ROUNDABOUT, step1.maneuverType)
        assertEquals(TurnDirection.ROUNDABOUT, step1.turnDirection)
        assertEquals(2, step1.exitNumber)
        assertEquals("Enter roundabout and take the 2nd exit onto EVR Periyar Salai", step1.instructionText)

        // Step 2: Slight left turn
        val step2 = primary.steps[2]
        assertEquals(ManeuverType.TURN, step2.maneuverType)
        assertEquals(TurnDirection.SLIGHT_LEFT, step2.turnDirection)
        assertEquals("Turn slight left onto Wallajah Road", step2.instructionText)

        // Step 3: Arrive
        val step3 = primary.steps[3]
        assertEquals(ManeuverType.ARRIVE, step3.maneuverType)
        assertEquals(TurnDirection.ARRIVE, step3.turnDirection)
        assertTrue(step3.instructionText.startsWith("Arrive at destination"))

        // Alternative route preserved without fabrication
        val alt = result.routes[1]
        assertEquals("Route 2", alt.label)
        assertEquals("Alternative", alt.summaryTag)
        assertEquals(1140.0, alt.durationSeconds, 0.01)
    }

    @Test
    fun parseOsrmResponse_singleRouteDoesNotFabricateAlternatives() {
        val singleRouteJson = """
            {
              "code": "Ok",
              "routes": [
                {
                  "distance": 950.0,
                  "duration": 140.0,
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[77.5946, 12.9716], [77.6012, 12.9781]]
                  },
                  "legs": []
                }
              ]
            }
        """.trimIndent()

        val result = service.parseOsrmResponse(singleRouteJson, calculatedAtMillis = 1000L)
        assertEquals(1, result.routes.size)
        assertEquals("Route 1", result.routes[0].label)
        assertEquals("Fastest", result.routes[0].summaryTag)
    }

    @Test
    fun parseOsrmResponse_noRouteCodeThrowsNoRouteFound() {
        val noRouteJson = """{"code": "NoRoute", "message": "Impossible route between points"}"""
        try {
            service.parseOsrmResponse(noRouteJson, calculatedAtMillis = 1000L)
            throw AssertionError("Expected RoutingException.NoRouteFound")
        } catch (expected: RoutingException.NoRouteFound) {
            assertTrue(expected.message!!.contains("No drivable road route"))
        }
    }

    @Test
    fun parseHttpError_mapsRateLimitServerBusyAndNoSegment() {
        val rateErr = service.parseHttpError(429, "")
        assertTrue(rateErr is RoutingException.ApiError)
        assertTrue(rateErr.message!!.contains("rate limit", ignoreCase = true))

        val busyErr = service.parseHttpError(504, "")
        assertTrue(busyErr is RoutingException.ApiError)
        assertTrue(busyErr.message!!.contains("504"))

        val noSegmentErr = service.parseHttpError(400, """{"code":"NoSegment","message":"Could not find a matching segment"}""")
        assertTrue(noSegmentErr is RoutingException.NoRouteFound)
    }

    @Test
    fun routeFormatting_formatsDistanceInKilometresAndDuration() {
        assertEquals("0.85 km", RouteFormatting.formatDistanceKm(850.0))
        assertEquals("5.8 km", RouteFormatting.formatDistanceKm(5840.0))
        assertEquals("142 km", RouteFormatting.formatDistanceKm(142_300.0))
        assertEquals("< 1 min", RouteFormatting.formatDuration(25.0))
        assertEquals("16 min", RouteFormatting.formatDuration(960.0))
        assertEquals("1 hr 15 min", RouteFormatting.formatDuration(4500.0))
        assertEquals("2 hr", RouteFormatting.formatDuration(7200.0))
    }
}
