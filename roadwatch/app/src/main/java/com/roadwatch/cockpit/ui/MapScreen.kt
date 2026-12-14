package com.roadwatch.cockpit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.view.Gravity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationReading
import com.roadwatch.cockpit.hazard.HazardMapRenderer
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.map.MapConfig
import com.roadwatch.cockpit.navigation.NavigationMapMarker
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.search.Destination
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.cos
import kotlin.math.sin

@Stable
class RoadwatchMapController {
    internal var mapLibreMap: MapLibreMap? by mutableStateOf(null)
    internal var loadedStyle: Style? by mutableStateOf(null)
    internal var isStyleLoading: Boolean by mutableStateOf(true)
    internal var mapErrorMessage: String? by mutableStateOf(null)
    internal var isOfflineCanvasFallback: Boolean by mutableStateOf(false)

    fun zoomIn() {
        val map = mapLibreMap ?: return
        val nextZoom = (map.cameraPosition.zoom + 1.0).coerceAtMost(MapConfig.MAX_ZOOM)
        map.animateCamera(CameraUpdateFactory.zoomTo(nextZoom))
    }

    fun zoomOut() {
        val map = mapLibreMap ?: return
        val nextZoom = (map.cameraPosition.zoom - 1.0).coerceAtLeast(MapConfig.MIN_ZOOM)
        map.animateCamera(CameraUpdateFactory.zoomTo(nextZoom))
    }

    fun recenterTo(latitude: Double, longitude: Double) {
        val map = mapLibreMap ?: return
        val targetZoom = map.cameraPosition.zoom.coerceAtLeast(MapConfig.DEFAULT_LOCATION_ZOOM)
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(
                LatLng(latitude, longitude),
                targetZoom,
            ),
        )
    }

    fun followNavigationTarget(
        latitude: Double,
        longitude: Double,
        bearingDegrees: Float?,
        useBearing: Boolean,
        forceNavigationZoom: Boolean = false,
    ) {
        val map = mapLibreMap ?: return
        val currentZoom = map.cameraPosition.zoom
        val targetZoom = if (forceNavigationZoom) {
            currentZoom.coerceAtLeast(MapConfig.ACTIVE_NAVIGATION_ZOOM)
        } else {
            currentZoom.coerceAtLeast(MapConfig.DEFAULT_LOCATION_ZOOM)
        }
        val builder = CameraPosition.Builder()
            .target(LatLng(latitude, longitude))
            .zoom(targetZoom)

        if (useBearing && bearingDegrees != null && !bearingDegrees.isNaN()) {
            builder.bearing(bearingDegrees.toDouble())
            builder.tilt(MapConfig.ACTIVE_NAVIGATION_TILT)
        } else {
            builder.bearing(0.0)
            builder.tilt(0.0)
        }
        map.animateCamera(CameraUpdateFactory.newCameraPosition(builder.build()), 450)
    }

    fun focusDestinationAndLocation(
        destination: Destination,
        currentLocation: LocationReading?,
    ) {
        val map = mapLibreMap ?: return
        val destLatLng = LatLng(destination.latitude, destination.longitude)

        if (currentLocation == null) {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(destLatLng, MapConfig.DESTINATION_ZOOM),
            )
            return
        }

        val currentLatLng = LatLng(currentLocation.latitude, currentLocation.longitude)
        val distanceMeters = FloatArray(1)
        Location.distanceBetween(
            currentLocation.latitude,
            currentLocation.longitude,
            destination.latitude,
            destination.longitude,
            distanceMeters,
        )

        if (distanceMeters[0] < 40f) {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(destLatLng, MapConfig.DEFAULT_LOCATION_ZOOM),
            )
            return
        }

        val bounds = LatLngBounds.Builder()
            .include(currentLatLng)
            .include(destLatLng)
            .build()
        map.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds, 140, 180, 140, 180),
        )
    }

    fun focusRoute(
        route: DrivingRoute?,
        currentLocation: LocationReading? = null,
        destination: Destination? = null,
    ) {
        val map = mapLibreMap ?: return
        val points = route?.geometry.orEmpty()
        if (points.size < 2) {
            if (destination != null) {
                focusDestinationAndLocation(destination, currentLocation)
            }
            return
        }

        val builder = LatLngBounds.Builder()
        for (point in points) {
            builder.include(LatLng(point.latitude, point.longitude))
        }
        if (currentLocation != null) {
            builder.include(LatLng(currentLocation.latitude, currentLocation.longitude))
        }
        if (destination != null) {
            builder.include(LatLng(destination.latitude, destination.longitude))
        }

        val bounds = builder.build()
        val spanLat = kotlin.math.abs(bounds.latitudeNorth - bounds.latitudeSouth)
        val spanLon = kotlin.math.abs(bounds.longitudeEast - bounds.longitudeWest)
        if (spanLat < 0.0004 && spanLon < 0.0004) {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(bounds.center, MapConfig.DEFAULT_LOCATION_ZOOM),
            )
            return
        }

        map.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds, 110, 140, 110, 140),
        )
    }

    fun reloadStyle(
        context: Context,
        styleUrl: String = MapConfig.DEFAULT_STYLE_URL,
        allowOfflineCanvasFallback: Boolean = false,
    ) {
        val map = mapLibreMap ?: return
        if (!MapConfig.isNetworkAvailable(context)) {
            if (allowOfflineCanvasFallback) {
                loadOfflineDarkCanvasStyle(context, map)
            } else {
                isStyleLoading = false
                isOfflineCanvasFallback = false
                mapErrorMessage =
                    "No internet connection detected. Connect to Wi-Fi or mobile data and tap Retry."
            }
            return
        }
        isStyleLoading = true
        isOfflineCanvasFallback = false
        mapErrorMessage = null
        loadedStyle = null
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            setupOverlayLayers(context, style)
            loadedStyle = style
            isStyleLoading = false
            isOfflineCanvasFallback = false
            mapErrorMessage = null
        }
    }

    internal fun loadOfflineDarkCanvasStyle(context: Context, map: MapLibreMap) {
        isStyleLoading = true
        loadedStyle = null
        map.setStyle(Style.Builder().fromJson(MapConfig.OFFLINE_DARK_STYLE_JSON)) { style ->
            setupOverlayLayers(context, style)
            loadedStyle = style
            isStyleLoading = false
            isOfflineCanvasFallback = true
            mapErrorMessage = null
        }
    }
}

@Composable
fun rememberRoadwatchMapController(): RoadwatchMapController = remember {
    RoadwatchMapController()
}

@Composable
fun MapScreen(
    currentLocation: LocationReading?,
    selectedDestination: Destination?,
    mapController: RoadwatchMapController,
    modifier: Modifier = Modifier,
    routes: List<DrivingRoute> = emptyList(),
    selectedRouteIndex: Int = 0,
    travelledRouteGeometry: List<RoutePoint> = emptyList(),
    remainingRouteGeometry: List<RoutePoint> = emptyList(),
    navigationMarker: NavigationMapMarker? = null,
    hazards: List<RoadHazard> = emptyList(),
    nearestHazardId: String? = null,
    nearestHazardDistanceText: String? = null,
    passedHazardIds: Set<String> = emptySet(),
    onHazardClick: ((RoadHazard) -> Unit)? = null,
    isAutoFollowEnabled: Boolean = false,
    onUserMapGesture: () -> Unit = {},
    allowOfflineRouteCanvasFallback: Boolean = false,
    attributionText: String = MapConfig.ATTRIBUTION_TEXT,
    styleUrl: String = MapConfig.DEFAULT_STYLE_URL,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnUserMapGesture by rememberUpdatedState(onUserMapGesture)
    val latestAllowOfflineFallback by rememberUpdatedState(allowOfflineRouteCanvasFallback)
    val latestHazards by rememberUpdatedState(hazards)
    val latestOnHazardClick by rememberUpdatedState(onHazardClick)

    var hasAutoCenteredOnFirstFreshFix by rememberSaveable { mutableStateOf(false) }
    var lastFocusedDestinationKey by rememberSaveable { mutableStateOf<String?>(null) }
    var lastFocusedRoutesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var hasInitializedNavigationFollowCamera by rememberSaveable { mutableStateOf(false) }

    // Create MapView once and reuse across recompositions
    val mapView = remember {
        MapConfig.ensureMapLibreInitialized(context)
        MapView(context).apply {
            onCreate(null)
        }
    }

    // Configure MapLibreMap and style loading once for this MapView instance
    DisposableEffect(mapView, styleUrl) {
        var isDestroyed = false

        val failListener = MapView.OnDidFailLoadingMapListener { error ->
            if (!isDestroyed) {
                val map = mapController.mapLibreMap
                if (latestAllowOfflineFallback && map != null) {
                    mapController.loadOfflineDarkCanvasStyle(context, map)
                } else {
                    mapController.isStyleLoading = false
                    mapController.mapErrorMessage = error.ifBlank {
                        "Unable to load map tiles. Please check your internet connection."
                    }
                }
            }
        }
        mapView.addOnDidFailLoadingMapListener(failListener)

        val cameraMoveStartedListener = MapLibreMap.OnCameraMoveStartedListener { reason ->
            if (!isDestroyed && reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                latestOnUserMapGesture()
            }
        }

        val mapClickListener = MapLibreMap.OnMapClickListener { latLng ->
            val map = mapController.mapLibreMap ?: return@OnMapClickListener false
            val clickCallback = latestOnHazardClick ?: return@OnMapClickListener false
            val displayed = latestHazards
            if (displayed.isEmpty()) return@OnMapClickListener false

            val hitRadiusPx = 28f * context.resources.displayMetrics.density
            val tapped = HazardMapRenderer.findTappedHazard(
                map = map,
                tapLatLng = latLng,
                displayedHazards = displayed,
                hitRadiusPx = hitRadiusPx,
            )
            if (tapped != null) {
                clickCallback(tapped)
                true
            } else {
                false
            }
        }

        mapView.getMapAsync { map ->
            if (isDestroyed) return@getMapAsync
            mapController.mapLibreMap = map
            map.addOnCameraMoveStartedListener(cameraMoveStartedListener)
            map.addOnMapClickListener(mapClickListener)

            map.setMinZoomPreference(MapConfig.MIN_ZOOM)
            map.setMaxZoomPreference(MapConfig.MAX_ZOOM)

            map.uiSettings.apply {
                isZoomGesturesEnabled = true
                isScrollGesturesEnabled = true
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isDoubleTapGesturesEnabled = true
                isCompassEnabled = true
                isLogoEnabled = false
                isAttributionEnabled = true
                attributionGravity = Gravity.BOTTOM or Gravity.START
                setAttributionMargins(14, 0, 0, 14)
            }

            // Set initial camera cleanly without claiming any hardcoded GPS position
            val initialLatLng = when {
                navigationMarker != null -> LatLng(navigationMarker.latitude, navigationMarker.longitude)
                selectedDestination != null -> LatLng(selectedDestination.latitude, selectedDestination.longitude)
                currentLocation != null -> LatLng(currentLocation.latitude, currentLocation.longitude)
                else -> LatLng(MapConfig.OVERVIEW_LATITUDE, MapConfig.OVERVIEW_LONGITUDE)
            }
            val initialZoom = when {
                navigationMarker != null -> MapConfig.ACTIVE_NAVIGATION_ZOOM
                selectedDestination != null -> MapConfig.DESTINATION_ZOOM
                currentLocation != null -> MapConfig.DEFAULT_LOCATION_ZOOM
                else -> MapConfig.OVERVIEW_ZOOM
            }
            if (currentLocation?.freshness == LocationFreshness.FRESH) {
                hasAutoCenteredOnFirstFreshFix = true
            }
            map.cameraPosition = CameraPosition.Builder()
                .target(initialLatLng)
                .zoom(initialZoom)
                .build()

            if (!MapConfig.isNetworkAvailable(context)) {
                if (latestAllowOfflineFallback) {
                    mapController.loadOfflineDarkCanvasStyle(context, map)
                } else {
                    mapController.isStyleLoading = false
                    mapController.mapErrorMessage =
                        "No internet connection detected. Connect to Wi-Fi or mobile data and tap Retry."
                }
            } else {
                mapController.isStyleLoading = true
                mapController.isOfflineCanvasFallback = false
                mapController.mapErrorMessage = null
                map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
                    if (!isDestroyed) {
                        setupOverlayLayers(context, style)
                        mapController.loadedStyle = style
                        mapController.isStyleLoading = false
                        mapController.isOfflineCanvasFallback = false
                        mapController.mapErrorMessage = null
                    }
                }
            }
        }

        onDispose {
            isDestroyed = true
            mapView.removeOnDidFailLoadingMapListener(failListener)
            mapController.mapLibreMap?.removeOnCameraMoveStartedListener(cameraMoveStartedListener)
            mapController.mapLibreMap?.removeOnMapClickListener(mapClickListener)
        }
    }

    // Forward Android lifecycle events accurately to MapView
    DisposableEffect(lifecycleOwner, mapView) {
        var started = false
        var resumed = false

        fun moveToStarted() {
            if (!started) {
                mapView.onStart()
                started = true
            }
        }

        fun moveToResumed() {
            moveToStarted()
            if (!resumed) {
                mapView.onResume()
                resumed = true
            }
        }

        fun moveToPaused() {
            if (resumed) {
                mapView.onPause()
                resumed = false
            }
        }

        fun moveToStopped() {
            moveToPaused()
            if (started) {
                mapView.onStop()
                started = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> moveToStarted()
                Lifecycle.Event.ON_RESUME -> moveToResumed()
                Lifecycle.Event.ON_PAUSE -> moveToPaused()
                Lifecycle.Event.ON_STOP -> moveToStopped()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        val currentState = lifecycleOwner.lifecycle.currentState
        if (currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            moveToResumed()
        } else if (currentState.isAtLeast(Lifecycle.State.STARTED)) {
            moveToStarted()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            moveToStopped()
            mapController.loadedStyle = null
            mapController.mapLibreMap = null
            mapView.onDestroy()
        }
    }

    // Update blue dot OR active navigation arrow + accuracy circle + auto-follow camera
    LaunchedEffect(currentLocation, navigationMarker, isAutoFollowEnabled, mapController.loadedStyle) {
        val style = mapController.loadedStyle ?: return@LaunchedEffect
        updatePositionOverlays(
            style = style,
            reading = currentLocation,
            navigationMarker = navigationMarker,
        )

        if (navigationMarker != null && isAutoFollowEnabled) {
            val forceZoom = !hasInitializedNavigationFollowCamera
            hasInitializedNavigationFollowCamera = true
            mapController.followNavigationTarget(
                latitude = navigationMarker.latitude,
                longitude = navigationMarker.longitude,
                bearingDegrees = navigationMarker.bearingDegrees,
                useBearing = navigationMarker.hasReliableBearing,
                forceNavigationZoom = forceZoom,
            )
        } else if (navigationMarker == null &&
            routes.isEmpty() &&
            selectedDestination == null &&
            currentLocation != null &&
            currentLocation.freshness == LocationFreshness.FRESH &&
            !hasAutoCenteredOnFirstFreshFix
        ) {
            hasAutoCenteredOnFirstFreshFix = true
            mapController.recenterTo(currentLocation.latitude, currentLocation.longitude)
        }
    }

    // Update red destination marker and adjust camera when a new destination is selected (without active routes)
    LaunchedEffect(selectedDestination, mapController.loadedStyle) {
        val style = mapController.loadedStyle ?: return@LaunchedEffect
        updateDestinationOverlay(style, selectedDestination)

        if (selectedDestination == null) {
            lastFocusedDestinationKey = null
        } else if (routes.isEmpty() && remainingRouteGeometry.isEmpty() && navigationMarker == null) {
            val key = "${selectedDestination.id}:${selectedDestination.latitude}:${selectedDestination.longitude}"
            if (lastFocusedDestinationKey != key) {
                lastFocusedDestinationKey = key
                mapController.focusDestinationAndLocation(
                    destination = selectedDestination,
                    currentLocation = currentLocation,
                )
            }
        }
    }

    // Update route overlays: either active travelled/remaining split OR multi-route selection
    LaunchedEffect(
        routes,
        selectedRouteIndex,
        travelledRouteGeometry,
        remainingRouteGeometry,
        navigationMarker,
        mapController.loadedStyle,
    ) {
        val style = mapController.loadedStyle ?: return@LaunchedEffect
        val isSplitMode = travelledRouteGeometry.isNotEmpty() || remainingRouteGeometry.isNotEmpty() || navigationMarker != null

        if (isSplitMode) {
            updateSplitNavigationRouteOverlays(
                style = style,
                travelled = travelledRouteGeometry,
                remaining = remainingRouteGeometry,
            )
        } else {
            updateRouteOverlays(style, routes, selectedRouteIndex)

            if (routes.isEmpty()) {
                lastFocusedRoutesKey = null
            } else {
                val selectedRoute = routes.getOrNull(selectedRouteIndex) ?: routes.firstOrNull()
                val routeKey = "${routes.size}:${selectedRoute?.id}:${selectedRoute?.distanceMeters}:${selectedRoute?.geometry?.size}"
                if (lastFocusedRoutesKey != routeKey) {
                    lastFocusedRoutesKey = routeKey
                    mapController.focusRoute(
                        route = selectedRoute,
                        currentLocation = currentLocation,
                        destination = selectedDestination,
                    )
                }
            }
        }
    }

    // Update pothole / road hazard symbols above routes and below vehicle location markers
    LaunchedEffect(
        hazards,
        nearestHazardId,
        nearestHazardDistanceText,
        passedHazardIds,
        mapController.loadedStyle,
    ) {
        val style = mapController.loadedStyle ?: return@LaunchedEffect
        HazardMapRenderer.updateHazardSource(
            context = context,
            style = style,
            hazards = hazards,
            nearestHazardId = nearestHazardId,
            nearestDistanceText = nearestHazardDistanceText,
            passedHazardIds = passedHazardIds,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitNavy),
    ) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
        )

        // Compact non-blocking notice if map tiles are unavailable offline during active route guidance
        if (mapController.isOfflineCanvasFallback && !mapController.isStyleLoading) {
            Surface(
                color = CockpitNavySurface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "Map tiles offline — displaying downloaded route",
                        color = CockpitAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = "Retry",
                        color = CockpitCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            mapController.reloadStyle(
                                context = context,
                                styleUrl = styleUrl,
                                allowOfflineCanvasFallback = allowOfflineRouteCanvasFallback,
                            )
                        },
                    )
                }
            }
        }

        // Visible OpenStreetMap / OpenFreeMap (+ OSRM when routing) attribution pill
        Surface(
            color = CockpitNavy.copy(alpha = 0.88f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, CockpitBorder),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 52.dp, end = 74.dp, bottom = 12.dp),
        ) {
            Text(
                text = attributionText,
                color = CockpitTextSecondary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        if (mapController.isStyleLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CockpitNavy.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .background(CockpitNavySurface, RoundedCornerShape(16.dp))
                        .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                ) {
                    CircularProgressIndicator(
                        color = CockpitCyan,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Loading Live Map...",
                        color = CockpitTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = MapConfig.PROVIDER_NAME,
                        color = CockpitTextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        val error = mapController.mapErrorMessage
        if (!mapController.isStyleLoading && error != null && !mapController.isOfflineCanvasFallback) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CockpitNavy.copy(alpha = 0.86f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CockpitNavySurface, RoundedCornerShape(18.dp))
                        .border(1.dp, CockpitAmber.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                        .padding(20.dp),
                ) {
                    Text(
                        text = "Map Unavailable",
                        color = CockpitAmber,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = error,
                        color = CockpitTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            mapController.reloadStyle(
                                context = context,
                                styleUrl = styleUrl,
                                allowOfflineCanvasFallback = allowOfflineRouteCanvasFallback,
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitCyan,
                            contentColor = CockpitNavy,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                    ) {
                        Text(
                            text = "Retry Map Load",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

private fun setupOverlayLayers(context: Context, style: Style) {
    if (style.getSource(MapConfig.ROUTE_ALTERNATIVE_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.ROUTE_ALTERNATIVE_SOURCE_ID))
    }
    if (style.getSource(MapConfig.ROUTE_TRAVELLED_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.ROUTE_TRAVELLED_SOURCE_ID))
    }
    if (style.getSource(MapConfig.ROUTE_SELECTED_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.ROUTE_SELECTED_SOURCE_ID))
    }
    if (style.getSource(MapConfig.LOCATION_ACCURACY_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.LOCATION_ACCURACY_SOURCE_ID))
    }
    if (style.getSource(MapConfig.LOCATION_DOT_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.LOCATION_DOT_SOURCE_ID))
    }
    if (style.getSource(MapConfig.NAVIGATION_ARROW_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.NAVIGATION_ARROW_SOURCE_ID))
    }
    if (style.getSource(MapConfig.DESTINATION_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(MapConfig.DESTINATION_SOURCE_ID))
    }

    if (style.getImage(MapConfig.DESTINATION_PIN_IMAGE_ID) == null) {
        style.addImage(
            MapConfig.DESTINATION_PIN_IMAGE_ID,
            createRedDestinationPinBitmap(context),
        )
    }
    if (style.getImage(MapConfig.NAVIGATION_ARROW_IMAGE_ID) == null) {
        style.addImage(
            MapConfig.NAVIGATION_ARROW_IMAGE_ID,
            createNavigationPuckBitmap(context),
        )
    }

    // 1. Alternative driving routes (grey) underneath the primary route
    if (style.getLayer(MapConfig.ROUTE_ALTERNATIVE_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(
                MapConfig.ROUTE_ALTERNATIVE_LAYER_ID,
                MapConfig.ROUTE_ALTERNATIVE_SOURCE_ID,
            ).withProperties(
                PropertyFactory.lineColor(AndroidColor.parseColor("#8A99AD")),
                PropertyFactory.lineWidth(5.5f),
                PropertyFactory.lineOpacity(0.82f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    // 2. Travelled portion during active navigation (muted slate)
    if (style.getLayer(MapConfig.ROUTE_TRAVELLED_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(
                MapConfig.ROUTE_TRAVELLED_LAYER_ID,
                MapConfig.ROUTE_TRAVELLED_SOURCE_ID,
            ).withProperties(
                PropertyFactory.lineColor(AndroidColor.parseColor("#607D8B")),
                PropertyFactory.lineWidth(6.0f),
                PropertyFactory.lineOpacity(0.65f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    // 3. Selected / remaining driving route casing + bright blue polyline
    if (style.getLayer(MapConfig.ROUTE_SELECTED_CASING_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(
                MapConfig.ROUTE_SELECTED_CASING_LAYER_ID,
                MapConfig.ROUTE_SELECTED_SOURCE_ID,
            ).withProperties(
                PropertyFactory.lineColor(AndroidColor.parseColor("#0B1421")),
                PropertyFactory.lineWidth(10.5f),
                PropertyFactory.lineOpacity(0.85f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    if (style.getLayer(MapConfig.ROUTE_SELECTED_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(
                MapConfig.ROUTE_SELECTED_LAYER_ID,
                MapConfig.ROUTE_SELECTED_SOURCE_ID,
            ).withProperties(
                PropertyFactory.lineColor(AndroidColor.parseColor("#2979FF")),
                PropertyFactory.lineWidth(7.0f),
                PropertyFactory.lineOpacity(0.98f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    if (style.getLayer(MapConfig.LOCATION_ACCURACY_FILL_LAYER_ID) == null) {
        style.addLayer(
            FillLayer(
                MapConfig.LOCATION_ACCURACY_FILL_LAYER_ID,
                MapConfig.LOCATION_ACCURACY_SOURCE_ID,
            ).withProperties(
                PropertyFactory.fillColor(AndroidColor.parseColor("#39D5ED")),
                PropertyFactory.fillOpacity(0.18f),
            ),
        )
    }

    if (style.getLayer(MapConfig.LOCATION_ACCURACY_OUTLINE_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(
                MapConfig.LOCATION_ACCURACY_OUTLINE_LAYER_ID,
                MapConfig.LOCATION_ACCURACY_SOURCE_ID,
            ).withProperties(
                PropertyFactory.lineColor(AndroidColor.parseColor("#39D5ED")),
                PropertyFactory.lineWidth(1.5f),
                PropertyFactory.lineOpacity(0.65f),
            ),
        )
    }

    // Ensure hazard icons, GeoJSON source, and SymbolLayer exist below location markers and above routes
    HazardMapRenderer.ensureHazardLayerAndImages(context, style)

    if (style.getLayer(MapConfig.LOCATION_DOT_HALO_LAYER_ID) == null) {
        style.addLayer(
            CircleLayer(
                MapConfig.LOCATION_DOT_HALO_LAYER_ID,
                MapConfig.LOCATION_DOT_SOURCE_ID,
            ).withProperties(
                PropertyFactory.circleRadius(9.5f),
                PropertyFactory.circleColor(AndroidColor.WHITE),
                PropertyFactory.circleOpacity(0.95f),
                PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
            ),
        )
    }

    if (style.getLayer(MapConfig.LOCATION_DOT_CORE_LAYER_ID) == null) {
        style.addLayer(
            CircleLayer(
                MapConfig.LOCATION_DOT_CORE_LAYER_ID,
                MapConfig.LOCATION_DOT_SOURCE_ID,
            ).withProperties(
                PropertyFactory.circleRadius(6.5f),
                PropertyFactory.circleColor(AndroidColor.parseColor("#1E88E5")),
                PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
            ),
        )
    }

    if (style.getLayer(MapConfig.NAVIGATION_ARROW_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(
                MapConfig.NAVIGATION_ARROW_LAYER_ID,
                MapConfig.NAVIGATION_ARROW_SOURCE_ID,
            ).withProperties(
                PropertyFactory.iconImage(MapConfig.NAVIGATION_ARROW_IMAGE_ID),
                PropertyFactory.iconRotate(Expression.get("bearing")),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
    }

    if (style.getLayer(MapConfig.DESTINATION_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(
                MapConfig.DESTINATION_LAYER_ID,
                MapConfig.DESTINATION_SOURCE_ID,
            ).withProperties(
                PropertyFactory.iconImage(MapConfig.DESTINATION_PIN_IMAGE_ID),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
    }
}

private fun updateRouteOverlays(
    style: Style,
    routes: List<DrivingRoute>,
    selectedRouteIndex: Int,
) {
    val alternativeSource = style.getSourceAs<GeoJsonSource>(MapConfig.ROUTE_ALTERNATIVE_SOURCE_ID)
    val travelledSource = style.getSourceAs<GeoJsonSource>(MapConfig.ROUTE_TRAVELLED_SOURCE_ID)
    val selectedSource = style.getSourceAs<GeoJsonSource>(MapConfig.ROUTE_SELECTED_SOURCE_ID)

    travelledSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))

    if (routes.isEmpty()) {
        alternativeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        selectedSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        return
    }

    val safeSelectedIndex = selectedRouteIndex.coerceIn(0, routes.lastIndex)
    val alternativeFeatures = mutableListOf<Feature>()
    var selectedFeature: Feature? = null

    routes.forEachIndexed { index, route ->
        if (route.geometry.size >= 2) {
            val points = route.geometry.map { Point.fromLngLat(it.longitude, it.latitude) }
            val feature = Feature.fromGeometry(LineString.fromLngLats(points))
            if (index == safeSelectedIndex) {
                selectedFeature = feature
            } else {
                alternativeFeatures.add(feature)
            }
        }
    }

    alternativeSource?.setGeoJson(FeatureCollection.fromFeatures(alternativeFeatures))
    selectedSource?.setGeoJson(
        selectedFeature?.let { FeatureCollection.fromFeatures(arrayOf(it)) }
            ?: FeatureCollection.fromFeatures(emptyArray()),
    )
}

private fun updateSplitNavigationRouteOverlays(
    style: Style,
    travelled: List<RoutePoint>,
    remaining: List<RoutePoint>,
) {
    val alternativeSource = style.getSourceAs<GeoJsonSource>(MapConfig.ROUTE_ALTERNATIVE_SOURCE_ID)
    val travelledSource = style.getSourceAs<GeoJsonSource>(MapConfig.ROUTE_TRAVELLED_SOURCE_ID)
    val selectedSource = style.getSourceAs<GeoJsonSource>(MapConfig.ROUTE_SELECTED_SOURCE_ID)

    alternativeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))

    if (travelled.size >= 2) {
        val points = travelled.map { Point.fromLngLat(it.longitude, it.latitude) }
        travelledSource?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(points)))
    } else {
        travelledSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
    }

    if (remaining.size >= 2) {
        val points = remaining.map { Point.fromLngLat(it.longitude, it.latitude) }
        selectedSource?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(points)))
    } else {
        selectedSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
    }
}

private fun updatePositionOverlays(
    style: Style,
    reading: LocationReading?,
    navigationMarker: NavigationMapMarker?,
) {
    val dotSource = style.getSourceAs<GeoJsonSource>(MapConfig.LOCATION_DOT_SOURCE_ID)
    val arrowSource = style.getSourceAs<GeoJsonSource>(MapConfig.NAVIGATION_ARROW_SOURCE_ID)
    val accuracySource = style.getSourceAs<GeoJsonSource>(MapConfig.LOCATION_ACCURACY_SOURCE_ID)

    if (navigationMarker != null) {
        dotSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        val point = Point.fromLngLat(navigationMarker.longitude, navigationMarker.latitude)
        val feature = Feature.fromGeometry(point).apply {
            addNumberProperty("bearing", navigationMarker.bearingDegrees)
        }
        arrowSource?.setGeoJson(feature)

        val radiusMeters = if (!navigationMarker.isSimulated) {
            navigationMarker.accuracyMeters?.toDouble()?.coerceAtLeast(3.0)
        } else {
            null
        }
        if (radiusMeters != null) {
            accuracySource?.setGeoJson(
                Feature.fromGeometry(
                    createAccuracyCirclePolygon(
                        latitude = navigationMarker.latitude,
                        longitude = navigationMarker.longitude,
                        radiusMeters = radiusMeters,
                    ),
                ),
            )
        } else {
            accuracySource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        }
        return
    }

    arrowSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))

    if (reading == null) {
        dotSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        accuracySource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        return
    }

    val point = Point.fromLngLat(reading.longitude, reading.latitude)
    dotSource?.setGeoJson(Feature.fromGeometry(point))

    val radiusMeters = reading.accuracyMeters?.toDouble()?.coerceAtLeast(3.0)
    if (radiusMeters != null) {
        val polygon = createAccuracyCirclePolygon(
            latitude = reading.latitude,
            longitude = reading.longitude,
            radiusMeters = radiusMeters,
        )
        accuracySource?.setGeoJson(Feature.fromGeometry(polygon))
    } else {
        accuracySource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
    }
}

private fun updateDestinationOverlay(style: Style, destination: Destination?) {
    val destinationSource = style.getSourceAs<GeoJsonSource>(MapConfig.DESTINATION_SOURCE_ID)
    if (destination == null) {
        destinationSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        return
    }
    val point = Point.fromLngLat(destination.longitude, destination.latitude)
    destinationSource?.setGeoJson(Feature.fromGeometry(point))
}

private fun createNavigationPuckBitmap(context: Context): Bitmap {
    val density = context.resources.displayMetrics.density
    val sizePx = (44f * density).toInt().coerceAtLeast(64)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val w = sizePx.toFloat()
    val cx = w * 0.5f
    val cy = w * 0.5f

    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#0B1421")
        style = Paint.Style.FILL
    }
    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#39D5ED")
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
    }
    val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#39D5ED")
        style = Paint.Style.FILL
    }
    val chevronOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeJoin = Paint.Join.ROUND
    }

    canvas.drawCircle(cx, cy, w * 0.40f, haloPaint)
    canvas.drawCircle(cx, cy, w * 0.40f, ringPaint)

    val chevronPath = Path().apply {
        moveTo(cx, w * 0.20f)
        lineTo(w * 0.72f, w * 0.72f)
        lineTo(cx, w * 0.58f)
        lineTo(w * 0.28f, w * 0.72f)
        close()
    }
    canvas.drawPath(chevronPath, chevronPaint)
    canvas.drawPath(chevronPath, chevronOutlinePaint)

    return bitmap
}

private fun createRedDestinationPinBitmap(context: Context): Bitmap {
    val density = context.resources.displayMetrics.density
    val widthPx = (36f * density).toInt().coerceAtLeast(48)
    val heightPx = (48f * density).toInt().coerceAtLeast(64)

    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val w = widthPx.toFloat()
    val h = heightPx.toFloat()
    val centerX = w * 0.5f
    val circleCenterY = h * 0.36f
    val radius = w * 0.34f

    val pinPath = Path().apply {
        addCircle(centerX, circleCenterY, radius, Path.Direction.CW)
        moveTo(centerX - radius * 0.86f, circleCenterY + radius * 0.42f)
        lineTo(centerX, h * 0.94f)
        lineTo(centerX + radius * 0.86f, circleCenterY + radius * 0.42f)
        close()
    }

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeJoin = Paint.Join.ROUND
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#E53935")
        style = Paint.Style.FILL
    }
    val innerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }

    canvas.drawPath(pinPath, fillPaint)
    canvas.drawPath(pinPath, borderPaint)
    canvas.drawCircle(centerX, circleCenterY, radius * 0.36f, innerDotPaint)

    return bitmap
}

private fun createAccuracyCirclePolygon(
    latitude: Double,
    longitude: Double,
    radiusMeters: Double,
    steps: Int = 48,
): Polygon {
    val earthRadiusMeters = 6_378_137.0
    val latRad = Math.toRadians(latitude)
    val lonRad = Math.toRadians(longitude)
    val angularDistance = radiusMeters / earthRadiusMeters

    val ring = ArrayList<Point>(steps + 1)
    for (i in 0..steps) {
        val bearing = 2.0 * Math.PI * (i % steps) / steps
        val sinLat = sin(latRad) * cos(angularDistance) +
            cos(latRad) * sin(angularDistance) * cos(bearing)
        val pointLat = Math.asin(sinLat.coerceIn(-1.0, 1.0))
        val pointLon = lonRad + Math.atan2(
            sin(bearing) * sin(angularDistance) * cos(latRad),
            cos(angularDistance) - sin(latRad) * sin(pointLat),
        )
        ring.add(Point.fromLngLat(Math.toDegrees(pointLon), Math.toDegrees(pointLat)))
    }
    return Polygon.fromLngLats(listOf(ring))
}
