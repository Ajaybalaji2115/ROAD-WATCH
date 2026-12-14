package com.roadwatch.cockpit.map

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.maplibre.android.MapLibre

/**
 * Central configuration for MapLibre Native and OpenStreetMap-based map styles.
 * Update [DEFAULT_STYLE_URL] here to switch map providers or styles in the future.
 */
object MapConfig {

    // OpenFreeMap (OpenStreetMap vector tiles, free for development and production, no API key required)
    const val STYLE_URL_LIBERTY = "https://tiles.openfreemap.org/styles/liberty"
    const val STYLE_URL_DARK = "https://tiles.openfreemap.org/styles/dark"
    const val STYLE_URL_FIORD = "https://tiles.openfreemap.org/styles/fiord"

    const val DEFAULT_STYLE_URL = STYLE_URL_LIBERTY

    const val PROVIDER_NAME = "OpenFreeMap (OpenStreetMap)"
    const val ATTRIBUTION_TEXT = "© OpenFreeMap • © OpenMapTiles • © OpenStreetMap"

    // Initial overview camera before any real GPS fix is acquired (never treated as user location)
    const val OVERVIEW_LATITUDE = 20.0
    const val OVERVIEW_LONGITUDE = 0.0
    const val OVERVIEW_ZOOM = 1.8

    const val DEFAULT_LOCATION_ZOOM = 16.0
    const val DESTINATION_ZOOM = 15.0
    const val MIN_ZOOM = 2.0
    const val MAX_ZOOM = 20.0

    // GeoJSON source & layer IDs for live location blue dot and accuracy circle
    const val LOCATION_ACCURACY_SOURCE_ID = "roadwatch-location-accuracy-source"
    const val LOCATION_ACCURACY_FILL_LAYER_ID = "roadwatch-location-accuracy-fill"
    const val LOCATION_ACCURACY_OUTLINE_LAYER_ID = "roadwatch-location-accuracy-outline"
    const val LOCATION_DOT_SOURCE_ID = "roadwatch-location-dot-source"
    const val LOCATION_DOT_HALO_LAYER_ID = "roadwatch-location-dot-halo"
    const val LOCATION_DOT_CORE_LAYER_ID = "roadwatch-location-dot-core"

    // GeoJSON source, layer, and image IDs for selected red destination marker
    const val DESTINATION_SOURCE_ID = "roadwatch-destination-source"
    const val DESTINATION_LAYER_ID = "roadwatch-destination-layer"
    const val DESTINATION_PIN_IMAGE_ID = "roadwatch-destination-pin-image"

    // GeoJSON source & layer IDs for selected (blue), travelled (muted), and alternative (grey) routes
    const val ROUTE_ALTERNATIVE_SOURCE_ID = "roadwatch-route-alternative-source"
    const val ROUTE_ALTERNATIVE_LAYER_ID = "roadwatch-route-alternative-layer"
    const val ROUTE_TRAVELLED_SOURCE_ID = "roadwatch-route-travelled-source"
    const val ROUTE_TRAVELLED_LAYER_ID = "roadwatch-route-travelled-layer"
    const val ROUTE_SELECTED_SOURCE_ID = "roadwatch-route-selected-source"
    const val ROUTE_SELECTED_CASING_LAYER_ID = "roadwatch-route-selected-casing-layer"
    const val ROUTE_SELECTED_LAYER_ID = "roadwatch-route-selected-layer"

    // GeoJSON source, layer, and image IDs for active navigation chevron puck
    const val NAVIGATION_ARROW_SOURCE_ID = "roadwatch-nav-arrow-source"
    const val NAVIGATION_ARROW_LAYER_ID = "roadwatch-nav-arrow-layer"
    const val NAVIGATION_ARROW_IMAGE_ID = "roadwatch-nav-arrow-image"

    // GeoJSON source, layer, and severity icon IDs for road hazard / pothole symbols
    const val HAZARD_SOURCE_ID = "roadwatch-hazard-source"
    const val HAZARD_LAYER_ID = "roadwatch-hazard-layer"
    const val HAZARD_NEAREST_SOURCE_ID = "roadwatch-hazard-nearest-source"
    const val HAZARD_NEAREST_LAYER_ID = "roadwatch-hazard-nearest-layer"
    const val HAZARD_NEAREST_ICON_ID = "roadwatch-hazard-nearest-icon"
    const val HAZARD_ICON_MINOR_ID = "roadwatch-hazard-minor"
    const val HAZARD_ICON_MODERATE_ID = "roadwatch-hazard-moderate"
    const val HAZARD_ICON_SEVERE_ID = "roadwatch-hazard-severe"
    const val HAZARD_ICON_UNKNOWN_ID = "roadwatch-hazard-unknown"
    const val HAZARD_ICON_PASSED_ID = "roadwatch-hazard-passed"

    const val ACTIVE_NAVIGATION_ZOOM = 17.2
    const val ACTIVE_NAVIGATION_TILT = 32.0

    const val OFFLINE_DARK_STYLE_JSON =
        """{"version":8,"name":"RoadwatchOffline","sources":{},"layers":[{"id":"background","type":"background","paint":{"background-color":"#0B1421"}}]}"""

    @Volatile
    private var initialized = false

    fun ensureMapLibreInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            MapLibre.getInstance(context.applicationContext)
            initialized = true
        }
    }

    fun isNetworkAvailable(context: Context): Boolean {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
            ?: return false
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
