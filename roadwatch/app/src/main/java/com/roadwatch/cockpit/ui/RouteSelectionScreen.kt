package com.roadwatch.cockpit.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.roadwatch.cockpit.bluetooth.BleUiState
import com.roadwatch.cockpit.bluetooth.VehicleConnectionState
import com.roadwatch.cockpit.cloud.CloudHazardUiState
import com.roadwatch.cockpit.hazard.DemoHazardPreset
import com.roadwatch.cockpit.hazard.DemoHazardRepository
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.HazardUiState
import com.roadwatch.cockpit.hazard.MatchedRouteHazard
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.location.LocationAcquisitionStatus
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationReading
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.map.MapConfig
import com.roadwatch.cockpit.routing.AiRouteAnalyzer
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteComparisonSummary
import com.roadwatch.cockpit.routing.RouteFormatting
import com.roadwatch.cockpit.routing.RouteHazardMetrics
import com.roadwatch.cockpit.routing.RouteManeuverStep
import com.roadwatch.cockpit.routing.RouteOriginInfo
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.RoutePossibilityRole
import com.roadwatch.cockpit.routing.RouteStatus
import com.roadwatch.cockpit.routing.RouteUiState
import com.roadwatch.cockpit.routing.TurnDirection
import com.roadwatch.cockpit.search.Destination
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitGreen
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitRed
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import com.roadwatch.cockpit.ui.theme.ROADWATCH20Theme
import com.roadwatch.cockpit.voice.VoiceEngineStatus
import com.roadwatch.cockpit.voice.VoiceUiState
import java.util.Locale

private val SelectedRouteBlue = Color(0xFF2979FF)
private val AlternativeRouteGrey = Color(0xFF8A99AD)
private val DestinationRed = Color(0xFFE53935)

private const val COMBINED_ROUTE_ATTRIBUTION =
    "${MapConfig.ATTRIBUTION_TEXT} • Routing © OSRM (project-osrm.org)"

@Composable
fun RouteSelectionScreen(
    locationUiState: LocationUiState,
    bleUiState: BleUiState,
    routeUiState: RouteUiState,
    hazardUiState: HazardUiState,
    voiceUiState: VoiceUiState,
    requiredLocationPermissions: Array<String>,
    onBackClick: () -> Unit,
    onRetryRouteClick: () -> Unit,
    onSelectRoute: (Int) -> Unit,
    onClearRouteClick: () -> Unit,
    onChangeDestinationClick: () -> Unit,
    onLoadDemoHazardsClick: () -> Unit,
    onLoadSimProximityTestClick: () -> Unit,
    onClearDemoHazardsClick: () -> Unit,
    onSelectHazard: (RoadHazard) -> Unit,
    onDismissHazardDetails: () -> Unit,
    onToggleVoiceMuteClick: () -> Unit,
    onTestVoiceClick: () -> Unit,
    onStartNavigationClick: () -> Unit,
    onStartSimulationClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    onScreenStarted: () -> Unit,
    onScreenStopped: () -> Unit,
    onLocationPermissionResult: (Map<String, Boolean>) -> Unit,
    modifier: Modifier = Modifier,
    cloudUiState: CloudHazardUiState = CloudHazardUiState(),
    onSaveAndSyncCloudClick: (String, String) -> Unit = { _, _ -> },
    onLoadCoimbatoreSampleClick: () -> Unit = {},
    onSimulateSensorPotholeClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnStarted by rememberUpdatedState(onScreenStarted)
    val latestOnStopped by rememberUpdatedState(onScreenStopped)

    val mapController = rememberRoadwatchMapController()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        onLocationPermissionResult(results)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME,
                -> latestOnStarted()
                Lifecycle.Event.ON_STOP -> latestOnStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            latestOnStarted()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestOnStopped()
        }
    }

    val handleRecenterClick: () -> Unit = {
        val reading = locationUiState.currentLocation
        if (reading != null) {
            mapController.recenterTo(reading.latitude, reading.longitude)
        } else if (!locationUiState.hasAnyLocationPermission) {
            permissionLauncher.launch(requiredLocationPermissions)
        } else if (!locationUiState.isLocationEnabled) {
            openRouteLocationSettings(context)
        } else {
            onRefreshLocationClick()
        }
    }

    RouteSelectionScreenContent(
        locationUiState = locationUiState,
        bleUiState = bleUiState,
        routeUiState = routeUiState,
        hazardUiState = hazardUiState,
        voiceUiState = voiceUiState,
        cloudUiState = cloudUiState,
        onBackClick = onBackClick,
        onRetryRouteClick = onRetryRouteClick,
        onSelectRoute = { index ->
            onSelectRoute(index)
            val chosen = routeUiState.routes.getOrNull(index)
            if (chosen != null) {
                mapController.focusRoute(
                    route = chosen,
                    currentLocation = locationUiState.currentLocation,
                    destination = routeUiState.destination,
                )
            }
        },
        onClearRouteClick = onClearRouteClick,
        onChangeDestinationClick = onChangeDestinationClick,
        onLoadDemoHazardsClick = onLoadDemoHazardsClick,
        onLoadSimProximityTestClick = onLoadSimProximityTestClick,
        onClearDemoHazardsClick = onClearDemoHazardsClick,
        onDismissHazardDetails = onDismissHazardDetails,
        onToggleVoiceMuteClick = onToggleVoiceMuteClick,
        onTestVoiceClick = onTestVoiceClick,
        onStartNavigationClick = onStartNavigationClick,
        onStartSimulationClick = onStartSimulationClick,
        onSaveAndSyncCloudClick = onSaveAndSyncCloudClick,
        onLoadCoimbatoreSampleClick = onLoadCoimbatoreSampleClick,
        onSimulateSensorPotholeClick = onSimulateSensorPotholeClick,
        onGrantPermissionClick = { permissionLauncher.launch(requiredLocationPermissions) },
        onEnableLocationClick = { openRouteLocationSettings(context) },
        onOpenAppSettingsClick = { openRouteAppSettings(context) },
        onRefreshLocationClick = onRefreshLocationClick,
        onZoomInClick = { mapController.zoomIn() },
        onZoomOutClick = { mapController.zoomOut() },
        onRecenterClick = handleRecenterClick,
        onFitRouteClick = {
            mapController.focusRoute(
                route = routeUiState.selectedRoute,
                currentLocation = locationUiState.currentLocation,
                destination = routeUiState.destination,
            )
        },
        mapContent = { mapModifier ->
            val previewHazards = (hazardUiState.allHazards.filter { it.source != HazardSource.DEMO } +
                hazardUiState.activeHazardList.filter { it.source == HazardSource.DEMO })
                .distinctBy { it.id }
            MapScreen(
                currentLocation = locationUiState.currentLocation,
                selectedDestination = routeUiState.destination,
                mapController = mapController,
                routes = routeUiState.routes,
                selectedRouteIndex = routeUiState.selectedRouteIndex,
                hazards = previewHazards,
                onHazardClick = onSelectHazard,
                attributionText = COMBINED_ROUTE_ATTRIBUTION,
                modifier = mapModifier,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun RouteSelectionScreenContent(
    locationUiState: LocationUiState,
    bleUiState: BleUiState,
    routeUiState: RouteUiState,
    hazardUiState: HazardUiState,
    voiceUiState: VoiceUiState,
    cloudUiState: CloudHazardUiState,
    onBackClick: () -> Unit,
    onRetryRouteClick: () -> Unit,
    onSelectRoute: (Int) -> Unit,
    onClearRouteClick: () -> Unit,
    onChangeDestinationClick: () -> Unit,
    onLoadDemoHazardsClick: () -> Unit,
    onLoadSimProximityTestClick: () -> Unit,
    onClearDemoHazardsClick: () -> Unit,
    onDismissHazardDetails: () -> Unit,
    onToggleVoiceMuteClick: () -> Unit,
    onTestVoiceClick: () -> Unit,
    onStartNavigationClick: () -> Unit,
    onStartSimulationClick: () -> Unit,
    onSaveAndSyncCloudClick: (String, String) -> Unit,
    onLoadCoimbatoreSampleClick: () -> Unit,
    onSimulateSensorPotholeClick: () -> Unit,
    onGrantPermissionClick: () -> Unit,
    onEnableLocationClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    onZoomInClick: () -> Unit,
    onZoomOutClick: () -> Unit,
    onRecenterClick: () -> Unit,
    onFitRouteClick: () -> Unit,
    mapContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCloudDialog by rememberSaveable { mutableStateOf(false) }

    if (showCloudDialog) {
        AwsCloudConfigDialog(
            cloudUiState = cloudUiState,
            canSimulateSensorAtLocation = locationUiState.currentLocation != null,
            onDismiss = { showCloudDialog = false },
            onSaveAndSync = { s3Url, lambdaUrl ->
                onSaveAndSyncCloudClick(s3Url, lambdaUrl)
            },
            onLoadCoimbatoreSample = onLoadCoimbatoreSampleClick,
            onSimulateSensorPothole = onSimulateSensorPotholeClick,
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitNavy),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RouteTopHeader(
                locationUiState = locationUiState,
                connectionState = bleUiState.connectionState,
                cloudUiState = cloudUiState,
                onCloudChipClick = { showCloudDialog = true },
                onBackClick = onBackClick,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
            )

            OriginDestinationStrip(
                locationUiState = locationUiState,
                routeUiState = routeUiState,
                onChangeDestinationClick = onChangeDestinationClick,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
            )

            // Large interactive MapLibre map showing blue selected route, grey alternatives, GPS dot & destination pin
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            ) {
                mapContent(Modifier.fillMaxSize())

                if (routeUiState.status == RouteStatus.LOADING) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CockpitNavy.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .background(CockpitNavySurface, RoundedCornerShape(16.dp))
                                .border(1.dp, CockpitCyan.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 24.dp, vertical = 18.dp),
                        ) {
                            CircularProgressIndicator(
                                color = CockpitCyan,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Calculating Driving Route...",
                                color = CockpitTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "OSRM • driving",
                                color = CockpitTextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                RouteMapFloatingControls(
                    hasLocation = locationUiState.currentLocation != null,
                    hasRoute = routeUiState.selectedRoute != null,
                    onZoomInClick = onZoomInClick,
                    onZoomOutClick = onZoomOutClick,
                    onRecenterClick = onRecenterClick,
                    onFitRouteClick = onFitRouteClick,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp),
                )

                val selectedHazard = hazardUiState.selectedHazard
                if (selectedHazard != null) {
                    HazardDetailsPanel(
                        hazard = selectedHazard,
                        onDismiss = onDismissHazardDetails,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .widthIn(max = 520.dp)
                            .padding(start = 10.dp, top = 8.dp, end = 68.dp, bottom = 8.dp),
                    )
                }
            }

            // Bottom route summary / selection cards / error panel
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .background(CockpitNavySurface)
                    .border(1.dp, CockpitBorder)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                when (routeUiState.status) {
                    RouteStatus.IDLE,
                    RouteStatus.LOADING,
                    -> {
                        RouteLoadingPanel(
                            onClearRouteClick = onClearRouteClick,
                        )
                    }

                    RouteStatus.ERROR -> {
                        RouteErrorPanel(
                            locationUiState = locationUiState,
                            routeUiState = routeUiState,
                            onRetryRouteClick = onRetryRouteClick,
                            onClearRouteClick = onClearRouteClick,
                            onGrantPermissionClick = onGrantPermissionClick,
                            onEnableLocationClick = onEnableLocationClick,
                            onOpenAppSettingsClick = onOpenAppSettingsClick,
                            onRefreshLocationClick = onRefreshLocationClick,
                        )
                    }

                    RouteStatus.READY -> {
                        RouteReadyPanel(
                            routeUiState = routeUiState,
                            hazardUiState = hazardUiState,
                            voiceUiState = voiceUiState,
                            onSelectRoute = onSelectRoute,
                            onClearRouteClick = onClearRouteClick,
                            onChangeDestinationClick = onChangeDestinationClick,
                            onLoadDemoHazardsClick = onLoadDemoHazardsClick,
                            onLoadSimProximityTestClick = onLoadSimProximityTestClick,
                            onClearDemoHazardsClick = onClearDemoHazardsClick,
                            onToggleVoiceMuteClick = onToggleVoiceMuteClick,
                            onTestVoiceClick = onTestVoiceClick,
                            onStartNavigationClick = onStartNavigationClick,
                            onStartSimulationClick = onStartSimulationClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteTopHeader(
    locationUiState: LocationUiState,
    connectionState: VehicleConnectionState,
    cloudUiState: CloudHazardUiState,
    onCloudChipClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVerifiedVehicle = connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch
    val vehicleColor = when (connectionState) {
        is VehicleConnectionState.ConnectedVerifiedRoadwatch -> CockpitGreen
        is VehicleConnectionState.Connecting,
        is VehicleConnectionState.DiscoveringServices,
        -> CockpitCyan
        is VehicleConnectionState.ConnectedGenericBle,
        is VehicleConnectionState.ConnectionFailed,
        is VehicleConnectionState.Disconnected,
        -> CockpitAmber
    }
    val vehicleText = when (connectionState) {
        is VehicleConnectionState.ConnectedVerifiedRoadwatch -> "ROADWATCH Connected"
        is VehicleConnectionState.ConnectedGenericBle -> "Generic BLE"
        is VehicleConnectionState.Connecting,
        is VehicleConnectionState.DiscoveringServices,
        -> "Connecting..."
        is VehicleConnectionState.ConnectionFailed,
        is VehicleConnectionState.Disconnected,
        -> "Vehicle Disconnected"
    }

    val isFreshFix = (locationUiState.currentLocation?.freshness == LocationFreshness.FRESH) &&
        (locationUiState.acquisitionStatus == LocationAcquisitionStatus.ACQUIRED)
    val gpsColor = when {
        isFreshFix -> CockpitGreen
        locationUiState.acquisitionStatus == LocationAcquisitionStatus.ACQUIRING -> CockpitCyan
        else -> CockpitAmber
    }
    val gpsText = when (locationUiState.acquisitionStatus) {
        LocationAcquisitionStatus.ACQUIRED -> "GPS Live"
        LocationAcquisitionStatus.ACQUIRING -> "GPS Acquiring"
        LocationAcquisitionStatus.STALE_ONLY -> "GPS Cached"
        LocationAcquisitionStatus.TIMED_OUT -> "GPS Timeout"
        LocationAcquisitionStatus.LOCATION_DISABLED -> "GPS Off"
        LocationAcquisitionStatus.PERMISSION_DENIED -> "GPS Denied"
        LocationAcquisitionStatus.UNAVAILABLE -> "GPS Unavailable"
        LocationAcquisitionStatus.IDLE -> "GPS Idle"
    }

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AutomotiveCockpitLogo(modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = CockpitTextPrimary)) {
                            append("ROADWATCH ")
                        }
                        withStyle(SpanStyle(color = CockpitCyan)) {
                            append("2.0")
                        }
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                )
            }

            OutlinedButton(
                onClick = onBackClick,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CockpitBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavySurface,
                    contentColor = CockpitCyan,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 34.dp),
            ) {
                Text(
                    text = "← Back",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AwsCloudStatusChip(
                cloudUiState = cloudUiState,
                onClick = onCloudChipClick,
            )
            RouteHeaderChip(text = gpsText, accentColor = gpsColor)
            RouteHeaderChip(text = vehicleText, accentColor = vehicleColor)
            if (!isVerifiedVehicle) {
                RouteHeaderChip(text = "DEMO MODE", accentColor = CockpitCyan)
            }
        }
    }
}

@Composable
private fun RouteHeaderChip(
    text: String,
    accentColor: Color,
) {
    Surface(
        color = accentColor.copy(alpha = 0.13f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                color = accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OriginDestinationStrip(
    locationUiState: LocationUiState,
    routeUiState: RouteUiState,
    onChangeDestinationClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val origin = routeUiState.origin
    val liveLoc = locationUiState.currentLocation
    val originText = when {
        origin != null -> String.format(
            Locale.US,
            "%.4f°, %.4f°%s",
            origin.latitude,
            origin.longitude,
            if (origin.isStaleReading) " (Cached)" else "",
        )
        liveLoc != null -> String.format(
            Locale.US,
            "%.4f°, %.4f°",
            liveLoc.latitude,
            liveLoc.longitude,
        )
        else -> "Current location unavailable"
    }

    Row(
        modifier = modifier
            .background(CockpitNavySurface, RoundedCornerShape(12.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E88E5)),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "From: $originText",
                    color = CockpitTextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(DestinationRed),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "To: ${routeUiState.destination?.title ?: "No destination"}",
                    color = CockpitTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Surface(
            color = CockpitCyan.copy(alpha = 0.14f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.45f)),
            modifier = Modifier.clickable(onClick = onChangeDestinationClick),
        ) {
            Text(
                text = "Change",
                color = CockpitCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun RouteLoadingPanel(
    onClearRouteClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            color = CockpitCyan,
            trackColor = CockpitNavyElevated,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50)),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Calculating real driving route...",
            color = CockpitTextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Fetching road-based geometry and maneuver steps from OSRM (driving).",
            color = CockpitTextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onClearRouteClick,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.7f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CockpitNavyElevated,
                contentColor = CockpitAmber,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp),
        ) {
            Text(
                text = "Cancel Route Request",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun RouteErrorPanel(
    locationUiState: LocationUiState,
    routeUiState: RouteUiState,
    onRetryRouteClick: () -> Unit,
    onClearRouteClick: () -> Unit,
    onGrantPermissionClick: () -> Unit,
    onEnableLocationClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavyElevated, RoundedCornerShape(12.dp))
            .border(1.dp, CockpitAmber.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            text = "Unable to Calculate Route",
            color = CockpitAmber,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = routeUiState.errorMessage ?: "Unable to calculate driving route.",
            color = CockpitTextPrimary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                !locationUiState.hasAnyLocationPermission -> {
                    Button(
                        onClick = onGrantPermissionClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitAmber,
                            contentColor = CockpitNavy,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                    ) {
                        Text("Grant GPS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (locationUiState.permissionDenied) {
                        OutlinedButton(
                            onClick = onOpenAppSettingsClick,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitAmber),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CockpitAmber),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp),
                        ) {
                            Text("Settings", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                !locationUiState.isLocationEnabled -> {
                    Button(
                        onClick = onEnableLocationClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitAmber,
                            contentColor = CockpitNavy,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                    ) {
                        Text("Enable Location", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                locationUiState.currentLocation == null -> {
                    Button(
                        onClick = onRefreshLocationClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitCyan,
                            contentColor = CockpitNavy,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                    ) {
                        Text("Refresh GPS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                else -> {
                    Button(
                        onClick = onRetryRouteClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitCyan,
                            contentColor = CockpitNavy,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                    ) {
                        Text("Retry Route", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            OutlinedButton(
                onClick = onClearRouteClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavySurface,
                    contentColor = CockpitTextSecondary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp),
            ) {
                Text("Clear Route", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RouteReadyPanel(
    routeUiState: RouteUiState,
    hazardUiState: HazardUiState,
    voiceUiState: VoiceUiState,
    onSelectRoute: (Int) -> Unit,
    onClearRouteClick: () -> Unit,
    onChangeDestinationClick: () -> Unit,
    onLoadDemoHazardsClick: () -> Unit,
    onLoadSimProximityTestClick: () -> Unit,
    onClearDemoHazardsClick: () -> Unit,
    onToggleVoiceMuteClick: () -> Unit,
    onTestVoiceClick: () -> Unit,
    onStartNavigationClick: () -> Unit,
    onStartSimulationClick: () -> Unit,
) {
    val selectedRoute = routeUiState.selectedRoute ?: return
    val baselineMillis = routeUiState.calculatedAtMillis ?: System.currentTimeMillis()
    val distanceText = RouteFormatting.formatDistanceKm(selectedRoute.distanceMeters)
    val durationText = RouteFormatting.formatDuration(selectedRoute.durationSeconds)
    val etaText = RouteFormatting.formatEta(baselineMillis, selectedRoute.durationSeconds)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (routeUiState.isStaleOriginWarning) {
            Surface(
                color = CockpitAmber.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = "Using recent cached GPS location — waiting for fresh GPS update.",
                    color = CockpitAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        // Active selected route headline summary
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${selectedRoute.label} • $distanceText • $durationText",
                    color = CockpitTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "ETA $etaText • ${selectedRoute.steps.size} steps • Static speed estimate (no live traffic)",
                    color = CockpitTextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (routeUiState.isFromCache) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = CockpitCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = "CACHED",
                        color = CockpitCyan,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // On-device AI Multi-Criteria Route Analysis Banner
        val summary = routeUiState.comparisonSummary
        if (summary.aiRecommendationHeadline.isNotBlank()) {
            AiRouteAnalysisCard(
                summary = summary,
                routes = routeUiState.routes,
                selectedRouteIndex = routeUiState.selectedRouteIndex,
                onSelectRoute = onSelectRoute,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Selectable Route Cards showing Minimal Distance, Minimum Potholes, and AI Best
        if (routeUiState.routes.size == 1) {
            RouteOptionCard(
                route = selectedRoute,
                metrics = summary.metricsByRouteId[selectedRoute.id],
                isSelected = true,
                baselineMillis = baselineMillis,
                onClick = { onSelectRoute(0) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(
                    items = routeUiState.routes,
                    key = { index, route -> "${route.id}_$index" },
                ) { index, route ->
                    RouteOptionCard(
                        route = route,
                        metrics = summary.metricsByRouteId[route.id],
                        isSelected = index == routeUiState.selectedRouteIndex,
                        baselineMillis = baselineMillis,
                        onClick = { onSelectRoute(index) },
                        modifier = Modifier.width(236.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        RouteHazardsSection(
            hazardUiState = hazardUiState,
            voiceUiState = voiceUiState,
            hasValidRoute = selectedRoute.geometry.size >= 2,
            supportsSimDistanceTest = selectedRoute.distanceMeters >= DemoHazardRepository.MIN_ROUTE_LENGTH_FOR_SIM_TEST_METERS,
            onLoadDemoHazardsClick = onLoadDemoHazardsClick,
            onLoadSimProximityTestClick = onLoadSimProximityTestClick,
            onClearDemoHazardsClick = onClearDemoHazardsClick,
            onToggleVoiceMuteClick = onToggleVoiceMuteClick,
            onTestVoiceClick = onTestVoiceClick,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onClearRouteClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitAmber,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp),
            ) {
                Text(
                    text = "Clear Route",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            OutlinedButton(
                onClick = onChangeDestinationClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitCyan),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitCyan,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp),
            ) {
                Text(
                    text = "Change Dest.",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onStartNavigationClick,
                enabled = selectedRoute.geometry.size >= 2,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CockpitCyan,
                    contentColor = CockpitNavy,
                    disabledContainerColor = CockpitNavyElevated,
                    disabledContentColor = CockpitTextMuted,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1.15f)
                    .heightIn(min = 42.dp),
            ) {
                Text(
                    text = "Start Navigation",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = onStartSimulationClick,
                enabled = selectedRoute.geometry.size >= 2,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.8f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitAmber,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp),
            ) {
                Text(
                    text = "Simulate Journey",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RouteHazardsSection(
    hazardUiState: HazardUiState,
    voiceUiState: VoiceUiState,
    hasValidRoute: Boolean,
    supportsSimDistanceTest: Boolean,
    onLoadDemoHazardsClick: () -> Unit,
    onLoadSimProximityTestClick: () -> Unit,
    onClearDemoHazardsClick: () -> Unit,
    onToggleVoiceMuteClick: () -> Unit,
    onTestVoiceClick: () -> Unit,
) {
    val count = hazardUiState.matchedCount
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavy, RoundedCornerShape(10.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Known Hazards on Route: $count",
                    color = if (count > 0) CockpitAmber else CockpitTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (hazardUiState.isDemoDataActive) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = CockpitAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = if (hazardUiState.demoPreset == DemoHazardPreset.SIMULATION_TEST_DISTANCES) {
                                "SIM TEST DATA"
                            } else {
                                "DEMO DATA"
                            },
                            color = CockpitAmber,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        HazardLegend()

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onLoadDemoHazardsClick,
                enabled = hasValidRoute,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.8f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitCyan,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 32.dp),
            ) {
                Text(
                    text = "Load Demo Hazards",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = onClearDemoHazardsClick,
                enabled = hazardUiState.isDemoDataActive,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (hazardUiState.isDemoDataActive) {
                        CockpitAmber.copy(alpha = 0.75f)
                    } else {
                        CockpitBorder
                    },
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitAmber,
                    disabledContentColor = CockpitTextMuted,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 32.dp),
            ) {
                Text(
                    text = "Clear Demo Hazards",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        OutlinedButton(
            onClick = onLoadSimProximityTestClick,
            enabled = hasValidRoute && supportsSimDistanceTest,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(
                1.dp,
                if (hasValidRoute && supportsSimDistanceTest) {
                    CockpitAmber.copy(alpha = 0.7f)
                } else {
                    CockpitBorder
                },
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CockpitNavyElevated,
                contentColor = CockpitAmber,
                disabledContentColor = CockpitTextMuted,
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 30.dp),
        ) {
            Text(
                text = if (supportsSimDistanceTest) {
                    "Sim-Only Test: Place Hazards at 300m / 650m / 1000m"
                } else {
                    "Sim-Only 300/650/1000m Preset (Requires Route ≥ 1.1 km)"
                },
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        val isTtsReady = voiceUiState.engineStatus == VoiceEngineStatus.READY
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CockpitNavyElevated, RoundedCornerShape(8.dp))
                .border(1.dp, CockpitBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (voiceUiState.isVoiceEnabled) {
                        "Voice Warnings On"
                    } else {
                        "Voice Warnings Muted"
                    },
                    color = if (voiceUiState.isVoiceEnabled && isTtsReady) {
                        CockpitCyan
                    } else {
                        CockpitAmber
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = voiceUiState.statusMessage,
                    color = CockpitTextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            VoiceControlButton(
                voiceUiState = voiceUiState,
                onToggleMuteClick = onToggleVoiceMuteClick,
            )

            OutlinedButton(
                onClick = onTestVoiceClick,
                enabled = isTtsReady,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (isTtsReady) CockpitCyan.copy(alpha = 0.75f) else CockpitBorder,
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavySurface,
                    contentColor = CockpitCyan,
                    disabledContentColor = CockpitTextMuted,
                ),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 2.dp),
                modifier = Modifier.heightIn(min = 28.dp),
            ) {
                Text(
                    text = if (voiceUiState.isSpeaking) "Speaking..." else "Test Voice",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AiRouteAnalysisCard(
    summary: RouteComparisonSummary,
    routes: List<DrivingRoute>,
    selectedRouteIndex: Int,
    onSelectRoute: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val minPotholeRoute = routes.getOrNull(summary.minPotholesRouteIndex)
    val minDistanceRoute = routes.getOrNull(summary.minDistanceRouteIndex)
    val aiBestRoute = routes.getOrNull(summary.aiRecommendedRouteIndex)

    Column(
        modifier = modifier
            .background(CockpitNavyElevated, RoundedCornerShape(12.dp))
            .border(1.dp, CockpitCyan.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = summary.aiRecommendationHeadline,
                color = CockpitCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                color = CockpitGreen.copy(alpha = 0.16f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, CockpitGreen.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = "AI MODEL",
                    color = CockpitGreen,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = summary.aiRecommendationExplanation,
            color = CockpitTextPrimary,
            fontSize = 11.sp,
            lineHeight = 15.sp,
        )

        if (routes.size > 1) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                minPotholeRoute?.let { r ->
                    val count = summary.metricsByRouteId[r.id]?.potholeCount ?: 0
                    QuickPossibilityChip(
                        label = "Min Potholes: ${r.label} ($count)",
                        accentColor = CockpitGreen,
                        isActive = selectedRouteIndex == summary.minPotholesRouteIndex,
                        onClick = { onSelectRoute(summary.minPotholesRouteIndex) },
                    )
                }
                minDistanceRoute?.let { r ->
                    QuickPossibilityChip(
                        label = "Min Dist: ${r.label} (${RouteFormatting.formatDistanceKm(r.distanceMeters)})",
                        accentColor = CockpitAmber,
                        isActive = selectedRouteIndex == summary.minDistanceRouteIndex,
                        onClick = { onSelectRoute(summary.minDistanceRouteIndex) },
                    )
                }
                aiBestRoute?.let { r ->
                    val score = summary.metricsByRouteId[r.id]?.aiScoreOutOf100 ?: 0
                    QuickPossibilityChip(
                        label = "AI Best: ${r.label} ($score/100)",
                        accentColor = CockpitCyan,
                        isActive = selectedRouteIndex == summary.aiRecommendedRouteIndex,
                        onClick = { onSelectRoute(summary.aiRecommendedRouteIndex) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPossibilityChip(
    label: String,
    accentColor: Color,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (isActive) accentColor.copy(alpha = 0.22f) else CockpitNavy,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (isActive) accentColor else accentColor.copy(alpha = 0.45f)),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = accentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun RouteOptionCard(
    route: DrivingRoute,
    metrics: RouteHazardMetrics?,
    isSelected: Boolean,
    baselineMillis: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (isSelected) CockpitCyan else CockpitBorder
    val containerColor = if (isSelected) CockpitNavyElevated else CockpitNavy
    val lineDotColor = if (isSelected) SelectedRouteBlue else AlternativeRouteGrey
    val potholeCount = metrics?.potholeCount ?: 0
    val potholeColor = when {
        potholeCount == 0 -> CockpitGreen
        (metrics?.severeCount ?: 0) > 0 -> CockpitRed
        else -> CockpitAmber
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(lineDotColor),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = route.label,
                    color = CockpitTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (metrics != null) {
                    Surface(
                        color = potholeColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, potholeColor.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = if (potholeCount == 1) "1 pothole" else "$potholeCount potholes",
                            color = potholeColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Surface(
                    color = if (isSelected) CockpitCyan.copy(alpha = 0.16f) else CockpitNavySurface,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (isSelected) CockpitCyan.copy(alpha = 0.5f) else CockpitBorder),
                ) {
                    Text(
                        text = if (isSelected) "SELECTED" else route.summaryTag.uppercase(Locale.US),
                        color = if (isSelected) CockpitCyan else CockpitTextSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }

        if (metrics != null && metrics.assignedRoles.isNotEmpty()) {
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                for (role in metrics.assignedRoles) {
                    val roleColor = when (role) {
                        RoutePossibilityRole.AI_BEST -> CockpitCyan
                        RoutePossibilityRole.MIN_POTHOLES -> CockpitGreen
                        RoutePossibilityRole.MIN_DISTANCE -> CockpitAmber
                    }
                    Surface(
                        color = roleColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, roleColor.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = role.shortLabel.uppercase(Locale.US),
                            color = roleColor,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = RouteFormatting.formatDuration(route.durationSeconds),
                color = if (isSelected) CockpitCyan else CockpitTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = RouteFormatting.formatDistanceKm(route.distanceMeters),
                color = CockpitTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        val aiScoreSuffix = metrics?.let { " • AI ${it.aiScoreOutOf100}/100" }.orEmpty()
        Text(
            text = "ETA ${RouteFormatting.formatEta(baselineMillis, route.durationSeconds)} • ${route.steps.size} steps$aiScoreSuffix",
            color = CockpitTextMuted,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RouteMapFloatingControls(
    hasLocation: Boolean,
    hasRoute: Boolean,
    onZoomInClick: () -> Unit,
    onZoomOutClick: () -> Unit,
    onRecenterClick: () -> Unit,
    onFitRouteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Surface(
            color = CockpitNavySurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(11.dp),
            border = BorderStroke(1.dp, CockpitBorder),
            shadowElevation = 4.dp,
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = onZoomInClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(text = "+", color = CockpitCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        Surface(
            color = CockpitNavySurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(11.dp),
            border = BorderStroke(1.dp, CockpitBorder),
            shadowElevation = 4.dp,
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = onZoomOutClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(text = "−", color = CockpitCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (hasRoute) {
            Surface(
                color = CockpitNavySurface.copy(alpha = 0.96f),
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.2.dp, SelectedRouteBlue),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onFitRouteClick),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "FIT",
                        color = CockpitCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }

        Surface(
            color = CockpitNavySurface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(11.dp),
            border = BorderStroke(
                width = 1.5.dp,
                color = if (hasLocation) CockpitCyan else CockpitAmber,
            ),
            shadowElevation = 4.dp,
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = onRecenterClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                RouteRecenterIcon(
                    tint = if (hasLocation) CockpitCyan else CockpitAmber,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun RouteRecenterIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)
        drawCircle(color = tint, radius = w * 0.28f, center = center, style = Stroke(width = w * 0.09f))
        drawCircle(color = tint, radius = w * 0.10f, center = center)
        val tick = w * 0.14f
        drawLine(tint, Offset(w * 0.5f, 0f), Offset(w * 0.5f, tick), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.5f, h - tick), Offset(w * 0.5f, h), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, h * 0.5f), Offset(tick, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w - tick, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
    }
}

private fun openRouteLocationSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

private fun openRouteAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    context.startActivity(intent)
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun RouteSelectionScreenPreview() {
    val sampleDestination = Destination(
        id = "dest_1",
        title = "Chennai Central Railway Station",
        fullAddress = "Kannappar Thidal, Periyamet, Chennai, Tamil Nadu, India",
        latitude = 13.08268,
        longitude = 80.27072,
        categoryLabel = "Station",
    )
    val sampleSteps = listOf(
        RouteManeuverStep(
            stepIndex = 0,
            maneuverType = ManeuverType.DEPART,
            rawManeuverType = "depart",
            rawModifier = "straight",
            turnDirection = TurnDirection.DEPART,
            instructionText = "Head north on Anna Salai",
            streetName = "Anna Salai",
            coordinate = RoutePoint(13.0604, 80.2496),
            distanceMeters = 1200.0,
            durationSeconds = 180.0,
            stepGeometry = listOf(RoutePoint(13.0604, 80.2496), RoutePoint(13.0801, 80.2682)),
        ),
        RouteManeuverStep(
            stepIndex = 1,
            maneuverType = ManeuverType.TURN,
            rawManeuverType = "turn",
            rawModifier = "right",
            turnDirection = TurnDirection.RIGHT,
            instructionText = "Turn right onto EVR Periyar Salai",
            streetName = "EVR Periyar Salai",
            coordinate = RoutePoint(13.0801, 80.2682),
            distanceMeters = 450.0,
            durationSeconds = 70.0,
            stepGeometry = listOf(RoutePoint(13.0801, 80.2682), RoutePoint(13.0827, 80.2707)),
        ),
    )

    ROADWATCH20Theme {
        RouteSelectionScreenContent(
            locationUiState = LocationUiState(
                isLocationHardwareAvailable = true,
                isLocationEnabled = true,
                hasFineLocationPermission = true,
                hasCoarseLocationPermission = true,
                acquisitionStatus = LocationAcquisitionStatus.ACQUIRED,
                currentLocation = LocationReading(
                    latitude = 13.06042,
                    longitude = 80.24958,
                    accuracyMeters = 6.5f,
                    provider = "gps",
                    timestampMillis = 1_760_000_000_000L,
                    elapsedRealtimeNanos = 1L,
                    freshness = LocationFreshness.FRESH,
                ),
            ),
            bleUiState = BleUiState(),
            routeUiState = RouteUiState(
                status = RouteStatus.READY,
                origin = RouteOriginInfo(13.06042, 80.24958, false, 6.5f, "gps"),
                destination = sampleDestination,
                calculatedAtMillis = 1_760_000_000_000L,
                selectedRouteIndex = 0,
                routes = listOf(
                    DrivingRoute(
                        id = "route_0",
                        index = 0,
                        label = "Route 1",
                        summaryTag = "Shortest",
                        geometry = listOf(RoutePoint(13.0604, 80.2496), RoutePoint(13.0827, 80.2707)),
                        distanceMeters = 5840.0,
                        durationSeconds = 960.0,
                        steps = sampleSteps,
                    ),
                    DrivingRoute(
                        id = "route_1",
                        index = 1,
                        label = "Route 2",
                        summaryTag = "Alternative",
                        geometry = listOf(RoutePoint(13.0604, 80.2496), RoutePoint(13.0827, 80.2707)),
                        distanceMeters = 6720.0,
                        durationSeconds = 1140.0,
                        steps = sampleSteps,
                    ),
                ),
                comparisonSummary = RouteComparisonSummary(
                    aiRecommendedRouteIndex = 0,
                    minPotholesRouteIndex = 1,
                    minDistanceRouteIndex = 0,
                    aiRecommendationHeadline = "AI Recommendation: Route 1 (91/100)",
                    aiRecommendationExplanation = "Balanced distance and pothole safety.",
                ),
            ),
            hazardUiState = HazardUiState(
                isDemoDataActive = true,
                routeMatchedHazards = listOf(
                    MatchedRouteHazard(
                        hazard = RoadHazard(
                            id = "demo_0",
                            latitude = 13.065,
                            longitude = 80.254,
                            type = HazardType.POTHOLE,
                            severity = HazardSeverity.MINOR,
                            status = HazardStatus.CONFIRMED,
                            detectedAtMillis = 1_760_000_000_000L,
                            source = HazardSource.DEMO,
                            reportCount = 3,
                        ),
                        distanceAlongRouteMeters = 1100.0,
                        crossTrackErrorMeters = 0.0,
                    ),
                    MatchedRouteHazard(
                        hazard = RoadHazard(
                            id = "demo_1",
                            latitude = 13.071,
                            longitude = 80.260,
                            type = HazardType.POTHOLE,
                            severity = HazardSeverity.MODERATE,
                            status = HazardStatus.CONFIRMED,
                            detectedAtMillis = 1_760_000_000_000L,
                            source = HazardSource.DEMO,
                            reportCount = 5,
                        ),
                        distanceAlongRouteMeters = 2900.0,
                        crossTrackErrorMeters = 0.0,
                    ),
                    MatchedRouteHazard(
                        hazard = RoadHazard(
                            id = "demo_2",
                            latitude = 13.078,
                            longitude = 80.266,
                            type = HazardType.POTHOLE,
                            severity = HazardSeverity.SEVERE,
                            status = HazardStatus.SUSPECTED,
                            detectedAtMillis = 1_760_000_000_000L,
                            source = HazardSource.DEMO,
                            reportCount = 8,
                        ),
                        distanceAlongRouteMeters = 4600.0,
                        crossTrackErrorMeters = 0.0,
                    ),
                ),
            ),
            voiceUiState = VoiceUiState(
                engineStatus = VoiceEngineStatus.READY,
                isVoiceEnabled = true,
                activeLocaleTag = "en-IN",
                isOfflineVoiceSelected = true,
                statusMessage = "Voice ready (en-IN • Offline)",
            ),
            cloudUiState = CloudHazardUiState(totalCloudHazards = 10),
            onBackClick = {},
            onRetryRouteClick = {},
            onSelectRoute = {},
            onClearRouteClick = {},
            onChangeDestinationClick = {},
            onLoadDemoHazardsClick = {},
            onLoadSimProximityTestClick = {},
            onClearDemoHazardsClick = {},
            onDismissHazardDetails = {},
            onToggleVoiceMuteClick = {},
            onTestVoiceClick = {},
            onStartNavigationClick = {},
            onStartSimulationClick = {},
            onSaveAndSyncCloudClick = { _, _ -> },
            onLoadCoimbatoreSampleClick = {},
            onSimulateSensorPotholeClick = {},
            onGrantPermissionClick = {},
            onEnableLocationClick = {},
            onOpenAppSettingsClick = {},
            onRefreshLocationClick = {},
            onZoomInClick = {},
            onZoomOutClick = {},
            onRecenterClick = {},
            onFitRouteClick = {},
            mapContent = { mapModifier ->
                Box(
                    modifier = mapModifier.background(Color(0xFF102033)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "MapLibre Route Viewport\n(Blue Selected Route + Grey Alternatives)",
                        color = CockpitTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            },
        )
    }
}
