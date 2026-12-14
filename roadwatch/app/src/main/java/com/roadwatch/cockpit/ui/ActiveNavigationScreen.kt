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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import com.roadwatch.cockpit.hazard.HazardMonitoringAvailability
import com.roadwatch.cockpit.hazard.HazardNavigationUiState
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.HazardUiState
import com.roadwatch.cockpit.hazard.HazardWarningState
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.map.MapConfig
import com.roadwatch.cockpit.navigation.GpsNavigationHealth
import com.roadwatch.cockpit.navigation.ManeuverIconType
import com.roadwatch.cockpit.navigation.MappedManeuver
import com.roadwatch.cockpit.navigation.NavigationFormatting
import com.roadwatch.cockpit.navigation.NavigationMapMarker
import com.roadwatch.cockpit.navigation.NavigationMode
import com.roadwatch.cockpit.navigation.NavigationStatus
import com.roadwatch.cockpit.navigation.NavigationUiState
import com.roadwatch.cockpit.navigation.SimulationSpeed
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteFormatting
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.RoutingConfig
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ACTIVE_NAV_ATTRIBUTION =
    "${MapConfig.ATTRIBUTION_TEXT} • ${RoutingConfig.ATTRIBUTION_TEXT}"

@Composable
fun ActiveNavigationScreen(
    navigationUiState: NavigationUiState,
    locationUiState: LocationUiState,
    bleUiState: BleUiState,
    hazardUiState: HazardUiState,
    hazardNavState: HazardNavigationUiState,
    voiceUiState: VoiceUiState,
    requiredLocationPermissions: Array<String>,
    onEndNavigationClick: () -> Unit,
    onPauseSimulationClick: () -> Unit,
    onResumeSimulationClick: () -> Unit,
    onSelectSimulationSpeed: (SimulationSpeed) -> Unit,
    onSetAutoFollow: (Boolean) -> Unit,
    onSelectHazard: (RoadHazard) -> Unit,
    onDismissHazardDetails: () -> Unit,
    onToggleVoiceMuteClick: () -> Unit,
    onTestVoiceClick: () -> Unit,
    onRetryRerouteClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    onScreenStarted: () -> Unit,
    onScreenStopped: () -> Unit,
    onLocationPermissionResult: (Map<String, Boolean>) -> Unit,
    modifier: Modifier = Modifier,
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
        onSetAutoFollow(true)
        val marker = navigationUiState.liveMarker
        if (marker != null) {
            mapController.followNavigationTarget(
                latitude = marker.latitude,
                longitude = marker.longitude,
                bearingDegrees = marker.bearingDegrees,
                useBearing = marker.hasReliableBearing,
                forceNavigationZoom = true,
            )
        } else if (navigationUiState.mode == NavigationMode.LIVE) {
            val reading = locationUiState.currentLocation
            if (reading != null) {
                mapController.recenterTo(reading.latitude, reading.longitude)
            } else if (!locationUiState.hasAnyLocationPermission) {
                permissionLauncher.launch(requiredLocationPermissions)
            } else if (!locationUiState.isLocationEnabled) {
                openActiveNavLocationSettings(context)
            } else {
                onRefreshLocationClick()
            }
        }
    }

    val handleFitRouteClick: () -> Unit = {
        onSetAutoFollow(false)
        mapController.focusRoute(
            route = navigationUiState.activeRoute,
            currentLocation = if (navigationUiState.mode == NavigationMode.LIVE) {
                locationUiState.currentLocation
            } else {
                null
            },
            destination = navigationUiState.destination,
        )
    }

    val isSimulated = navigationUiState.mode == NavigationMode.SIMULATED
    val displayedHazards = if (isSimulated) {
        hazardUiState.activeHazardList
    } else {
        // Never display fictional DEMO hazards during real-world live navigation
        hazardUiState.activeHazardList.filter { it.source != HazardSource.DEMO }
    }
    val hasDemoHazards = isSimulated && displayedHazards.any { it.source == HazardSource.DEMO }
    val isStationary = (locationUiState.currentLocation?.speedMetersPerSecond ?: 0f) < 1.5f
    val allowHazardInspection = isSimulated || isStationary
    val visibleSelectedHazard = if (allowHazardInspection) {
        hazardUiState.selectedHazard?.takeIf { selected ->
            displayedHazards.any { it.id == selected.id }
        }
    } else {
        null
    }

    ActiveNavigationScreenContent(
        navigationUiState = navigationUiState,
        locationUiState = locationUiState,
        bleUiState = bleUiState,
        hazardNavState = hazardNavState,
        voiceUiState = voiceUiState,
        displayedHazardCount = displayedHazards.size,
        hasDemoHazards = hasDemoHazards,
        selectedHazard = visibleSelectedHazard,
        onEndNavigationClick = onEndNavigationClick,
        onPauseSimulationClick = onPauseSimulationClick,
        onResumeSimulationClick = onResumeSimulationClick,
        onSelectSimulationSpeed = onSelectSimulationSpeed,
        onDismissHazardDetails = onDismissHazardDetails,
        onToggleVoiceMuteClick = onToggleVoiceMuteClick,
        onTestVoiceClick = onTestVoiceClick,
        onRetryRerouteClick = onRetryRerouteClick,
        onGrantPermissionClick = { permissionLauncher.launch(requiredLocationPermissions) },
        onEnableLocationClick = { openActiveNavLocationSettings(context) },
        onOpenAppSettingsClick = { openActiveNavAppSettings(context) },
        onRefreshLocationClick = onRefreshLocationClick,
        onZoomInClick = { mapController.zoomIn() },
        onZoomOutClick = { mapController.zoomOut() },
        onRecenterClick = handleRecenterClick,
        onFitRouteClick = handleFitRouteClick,
        mapContent = { mapModifier ->
            MapScreen(
                currentLocation = if (navigationUiState.mode == NavigationMode.LIVE) {
                    locationUiState.currentLocation
                } else {
                    null
                },
                selectedDestination = navigationUiState.destination,
                mapController = mapController,
                routes = listOfNotNull(navigationUiState.activeRoute),
                selectedRouteIndex = 0,
                travelledRouteGeometry = navigationUiState.travelledGeometry,
                remainingRouteGeometry = navigationUiState.remainingGeometry,
                navigationMarker = navigationUiState.liveMarker,
                hazards = displayedHazards,
                nearestHazardId = hazardNavState.upcomingHazard?.id,
                nearestHazardDistanceText = hazardNavState.formattedUpcomingDistance,
                passedHazardIds = hazardNavState.passedHazardIds,
                onHazardClick = { tapped ->
                    if (allowHazardInspection) {
                        onSelectHazard(tapped)
                    }
                },
                isAutoFollowEnabled = navigationUiState.isAutoFollowEnabled,
                onUserMapGesture = { onSetAutoFollow(false) },
                allowOfflineRouteCanvasFallback = true,
                attributionText = ACTIVE_NAV_ATTRIBUTION,
                modifier = mapModifier,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun ActiveNavigationScreenContent(
    navigationUiState: NavigationUiState,
    locationUiState: LocationUiState,
    bleUiState: BleUiState,
    hazardNavState: HazardNavigationUiState,
    voiceUiState: VoiceUiState,
    displayedHazardCount: Int,
    hasDemoHazards: Boolean,
    selectedHazard: RoadHazard?,
    onEndNavigationClick: () -> Unit,
    onPauseSimulationClick: () -> Unit,
    onResumeSimulationClick: () -> Unit,
    onSelectSimulationSpeed: (SimulationSpeed) -> Unit,
    onDismissHazardDetails: () -> Unit,
    onToggleVoiceMuteClick: () -> Unit,
    onTestVoiceClick: () -> Unit,
    onRetryRerouteClick: () -> Unit,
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
    val isSimulated = navigationUiState.mode == NavigationMode.SIMULATED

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
            // 1. Top Cockpit Status Header (Logo, Voice Toggle, Vehicle, GPS, Mode, Hazard Count)
            ActiveNavHeader(
                navigationUiState = navigationUiState,
                connectionState = bleUiState.connectionState,
                voiceUiState = voiceUiState,
                displayedHazardCount = displayedHazardCount,
                onToggleVoiceMuteClick = onToggleVoiceMuteClick,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
            )

            // 2. Prominent SIMULATED NAVIGATION banner when in Simulation Mode
            if (isSimulated) {
                SimulatedModeNoticeStrip(
                    isPaused = navigationUiState.isSimulationPaused,
                    hasDemoHazards = hasDemoHazards,
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }

            // 3. Large Upcoming Maneuver Card + GPS / Rerouting Alert Strip
            ManeuverGuidanceCard(
                navigationUiState = navigationUiState,
                locationUiState = locationUiState,
                onRetryRerouteClick = onRetryRerouteClick,
                onGrantPermissionClick = onGrantPermissionClick,
                onEnableLocationClick = onEnableLocationClick,
                onOpenAppSettingsClick = onOpenAppSettingsClick,
                onRefreshLocationClick = onRefreshLocationClick,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )

            // 3b. Compact Hazard Distance Countdown & Proximity Warning Panel
            HazardWarningPanel(
                hazardNavState = hazardNavState,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
            )

            // 4. Interactive Route Map (occupies majority of cockpit screen)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                mapContent(Modifier.fillMaxSize())

                ActiveNavMapControls(
                    isAutoFollowEnabled = navigationUiState.isAutoFollowEnabled,
                    hasMarker = navigationUiState.liveMarker != null,
                    hasRoute = navigationUiState.activeRoute != null,
                    onZoomInClick = onZoomInClick,
                    onZoomOutClick = onZoomOutClick,
                    onFitRouteClick = onFitRouteClick,
                    onRecenterClick = onRecenterClick,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp),
                )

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

            // 5. Bottom Simulation Controls (only when simulated) + Remaining Journey Metrics + End Navigation
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
                    .background(CockpitNavySurface)
                    .border(1.dp, CockpitBorder)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (isSimulated) {
                    val hasImminentHazardWarning = hazardNavState.isJourneyActive &&
                        hazardNavState.availability == HazardMonitoringAvailability.ACTIVE &&
                        (hazardNavState.warningState == HazardWarningState.WARNING ||
                            hazardNavState.warningState == HazardWarningState.CRITICAL)
                    SimulationControlPanel(
                        isPaused = navigationUiState.isSimulationPaused,
                        hasArrived = navigationUiState.status == NavigationStatus.ARRIVED,
                        currentSpeed = navigationUiState.simulationSpeed,
                        voiceUiState = voiceUiState,
                        canTestVoice = voiceUiState.engineStatus == VoiceEngineStatus.READY &&
                            !hasImminentHazardWarning,
                        onPauseClick = onPauseSimulationClick,
                        onResumeClick = onResumeSimulationClick,
                        onStopClick = onEndNavigationClick,
                        onSelectSpeed = onSelectSimulationSpeed,
                        onTestVoiceClick = onTestVoiceClick,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                JourneyBottomMetricsPanel(
                    navigationUiState = navigationUiState,
                    onEndNavigationClick = onEndNavigationClick,
                )
            }
        }
    }
}

@Composable
private fun ActiveNavHeader(
    navigationUiState: NavigationUiState,
    connectionState: VehicleConnectionState,
    voiceUiState: VoiceUiState,
    displayedHazardCount: Int,
    onToggleVoiceMuteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

    val gpsColor = when (navigationUiState.gpsHealth) {
        GpsNavigationHealth.VALID -> CockpitGreen
        GpsNavigationHealth.SIMULATED -> CockpitCyan
        GpsNavigationHealth.SIGNAL_WEAK,
        GpsNavigationHealth.STALE,
        -> CockpitAmber
        GpsNavigationHealth.UNAVAILABLE,
        GpsNavigationHealth.PERMISSION_DENIED,
        GpsNavigationHealth.LOCATION_DISABLED,
        -> CockpitRed
    }

    val isSimulated = navigationUiState.mode == NavigationMode.SIMULATED
    val modeColor = if (isSimulated) CockpitAmber else CockpitGreen
    val modeText = if (isSimulated) "SIMULATED" else "LIVE GPS"

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AutomotiveCockpitLogo(modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = CockpitTextPrimary)) {
                            append("ROADWATCH ")
                        }
                        withStyle(SpanStyle(color = CockpitCyan)) {
                            append("2.0")
                        }
                    },
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp,
                    maxLines = 1,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VoiceControlButton(
                    voiceUiState = voiceUiState,
                    onToggleMuteClick = onToggleVoiceMuteClick,
                )
                ActiveNavStatusChip(
                    text = modeText,
                    accentColor = modeColor,
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActiveNavStatusChip(text = vehicleText, accentColor = vehicleColor)
            ActiveNavStatusChip(text = navigationUiState.gpsStatusText, accentColor = gpsColor)
            if (displayedHazardCount > 0) {
                ActiveNavStatusChip(
                    text = "Hazards: $displayedHazardCount",
                    accentColor = CockpitAmber,
                )
            } else {
                ActiveNavStatusChip(
                    text = "Hazards: 0",
                    accentColor = CockpitTextSecondary,
                )
            }
        }
    }
}

@Composable
private fun ActiveNavStatusChip(
    text: String,
    accentColor: Color,
) {
    Surface(
        color = accentColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
private fun SimulatedModeNoticeStrip(
    isPaused: Boolean,
    hasDemoHazards: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = CockpitAmber.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.65f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isPaused) {
                    "SIMULATED NAVIGATION (PAUSED) • OSRM Route"
                } else {
                    "SIMULATED NAVIGATION • Not Live GPS • BLE Disabled"
                },
                color = CockpitAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (hasDemoHazards) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = CockpitAmber,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = "DEMO HAZARDS",
                        color = CockpitNavy,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ManeuverGuidanceCard(
    navigationUiState: NavigationUiState,
    locationUiState: LocationUiState,
    onRetryRerouteClick: () -> Unit,
    onGrantPermissionClick: () -> Unit,
    onEnableLocationClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = navigationUiState.status
    val maneuver = navigationUiState.upcomingManeuver
    val hasArrived = status == NavigationStatus.ARRIVED
    val isRerouting = status == NavigationStatus.OFF_ROUTE_RECALCULATING
    val isRerouteFailed = status == NavigationStatus.REROUTE_FAILED || !navigationUiState.areInstructionsReliable

    val cardBorderColor = when {
        hasArrived -> CockpitGreen
        isRerouteFailed -> CockpitRed
        isRerouting -> CockpitAmber
        else -> CockpitCyan.copy(alpha = 0.65f)
    }

    Column(
        modifier = modifier
            .background(CockpitNavySurface, RoundedCornerShape(14.dp))
            .border(1.5.dp, cardBorderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (isRerouting) {
            LinearProgressIndicator(
                color = CockpitAmber,
                trackColor = CockpitNavyElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(50)),
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Large directional arrow container
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            hasArrived -> CockpitGreen.copy(alpha = 0.16f)
                            isRerouteFailed -> CockpitRed.copy(alpha = 0.14f)
                            else -> CockpitNavyElevated
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = when {
                            hasArrived -> CockpitGreen.copy(alpha = 0.6f)
                            isRerouteFailed -> CockpitRed.copy(alpha = 0.55f)
                            else -> CockpitCyan.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isRerouteFailed) {
                    Text(
                        text = "!",
                        color = CockpitRed,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                } else {
                    ManeuverDirectionArrow(
                        iconType = maneuver?.iconType ?: ManeuverIconType.UNKNOWN,
                        exitNumber = maneuver?.exitNumber,
                        tint = if (hasArrived) CockpitGreen else CockpitCyan,
                        modifier = Modifier.size(46.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                if (hasArrived) {
                    Text(
                        text = "ARRIVED",
                        color = CockpitGreen,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = maneuver?.instructionText ?: "You have arrived at your destination",
                        color = CockpitTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (isRerouteFailed) {
                    Text(
                        text = "OFF ROUTE • REROUTE FAILED",
                        color = CockpitRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = navigationUiState.statusBannerMessage
                            ?: "Current navigation instructions may no longer be valid.",
                        color = CockpitTextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    val distText = NavigationFormatting.formatManeuverDistance(
                        navigationUiState.distanceToNextManeuverMeters,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = distText,
                            color = CockpitCyan,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = maneuver?.directionTitle ?: "Follow Route",
                            color = CockpitTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }

                    Text(
                        text = maneuver?.instructionText ?: "Continue along the route",
                        color = CockpitTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val roadLabel = maneuver?.roadName ?: navigationUiState.currentRoadName
                    if (!roadLabel.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = roadLabel,
                            color = CockpitCyan.copy(alpha = 0.9f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Actionable alert strip for Reroute Failed, Recalculating, or Live GPS issues
        val banner = navigationUiState.statusBannerMessage
        if (!hasArrived && !banner.isNullOrBlank() && !isRerouteFailed) {
            Spacer(modifier = Modifier.height(8.dp))
            GpsOrRerouteAlertStrip(
                bannerText = banner,
                gpsHealth = navigationUiState.gpsHealth,
                isRerouting = isRerouting,
                permissionDenied = locationUiState.permissionDenied,
                onGrantPermissionClick = onGrantPermissionClick,
                onEnableLocationClick = onEnableLocationClick,
                onOpenAppSettingsClick = onOpenAppSettingsClick,
                onRefreshLocationClick = onRefreshLocationClick,
            )
        } else if (isRerouteFailed) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = onRetryRerouteClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CockpitRed.copy(alpha = 0.8f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CockpitNavyElevated,
                        contentColor = CockpitRed,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                ) {
                    Text(
                        text = "Retry Reroute",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun GpsOrRerouteAlertStrip(
    bannerText: String,
    gpsHealth: GpsNavigationHealth,
    isRerouting: Boolean,
    permissionDenied: Boolean,
    onGrantPermissionClick: () -> Unit,
    onEnableLocationClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
) {
    val isCritical = gpsHealth == GpsNavigationHealth.PERMISSION_DENIED ||
        gpsHealth == GpsNavigationHealth.LOCATION_DISABLED ||
        gpsHealth == GpsNavigationHealth.UNAVAILABLE
    val accent = if (isCritical && !isRerouting) CockpitRed else CockpitAmber

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(accent.copy(alpha = 0.13f), RoundedCornerShape(8.dp))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = bannerText,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp),
        )

        if (!isRerouting) {
            when (gpsHealth) {
                GpsNavigationHealth.PERMISSION_DENIED -> {
                    val label = if (permissionDenied) "Settings" else "Grant"
                    val action = if (permissionDenied) onOpenAppSettingsClick else onGrantPermissionClick
                    CompactBannerAction(label = label, accent = accent, onClick = action)
                }
                GpsNavigationHealth.LOCATION_DISABLED -> {
                    CompactBannerAction(label = "Turn On", accent = accent, onClick = onEnableLocationClick)
                }
                GpsNavigationHealth.UNAVAILABLE,
                GpsNavigationHealth.STALE,
                -> {
                    CompactBannerAction(label = "Refresh", accent = accent, onClick = onRefreshLocationClick)
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun CompactBannerAction(
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        color = accent,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = CockpitNavy,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SimulationControlPanel(
    isPaused: Boolean,
    hasArrived: Boolean,
    currentSpeed: SimulationSpeed,
    voiceUiState: VoiceUiState,
    canTestVoice: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopClick: () -> Unit,
    onSelectSpeed: (SimulationSpeed) -> Unit,
    onTestVoiceClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavyElevated, RoundedCornerShape(10.dp))
            .border(1.dp, CockpitAmber.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SIMULATION CONTROLS",
                color = CockpitAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SimulationSpeed.entries.forEach { speedOption ->
                    val selected = speedOption == currentSpeed
                    Surface(
                        color = if (selected) CockpitCyan else CockpitNavySurface,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) CockpitCyan else CockpitBorder,
                        ),
                        modifier = Modifier.clickable { onSelectSpeed(speedOption) },
                    ) {
                        Text(
                            text = speedOption.label,
                            color = if (selected) CockpitNavy else CockpitTextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = if (isPaused) onResumeClick else onPauseClick,
                enabled = !hasArrived,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (hasArrived) CockpitBorder else CockpitCyan),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavySurface,
                    contentColor = CockpitCyan,
                ),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier
                    .weight(1.05f)
                    .heightIn(min = 34.dp),
            ) {
                Text(
                    text = if (isPaused) "Resume" else "Pause",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }

            OutlinedButton(
                onClick = onStopClick,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.75f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavySurface,
                    contentColor = CockpitAmber,
                ),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier
                    .weight(0.95f)
                    .heightIn(min = 34.dp),
            ) {
                Text(
                    text = "Stop",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }

            OutlinedButton(
                onClick = onTestVoiceClick,
                enabled = canTestVoice,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (canTestVoice) CockpitCyan.copy(alpha = 0.75f) else CockpitBorder,
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavySurface,
                    contentColor = CockpitCyan,
                    disabledContentColor = CockpitTextMuted,
                ),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier
                    .weight(1.1f)
                    .heightIn(min = 34.dp),
            ) {
                Text(
                    text = if (voiceUiState.isSpeaking) "Speaking..." else "Test Voice",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun JourneyBottomMetricsPanel(
    navigationUiState: NavigationUiState,
    onEndNavigationClick: () -> Unit,
) {
    val remainingDistanceText = if (navigationUiState.status == NavigationStatus.ARRIVED) {
        "0.00 km"
    } else {
        RouteFormatting.formatDistanceKm(navigationUiState.remainingRouteDistanceMeters)
    }
    val remainingDurationText = if (navigationUiState.status == NavigationStatus.ARRIVED) {
        "Arrived"
    } else {
        RouteFormatting.formatDuration(navigationUiState.remainingDurationSeconds)
    }
    val etaText = if (navigationUiState.status == NavigationStatus.ARRIVED) {
        "Now"
    } else {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(navigationUiState.etaMillis))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            JourneyMetricColumn(
                label = "REMAINING",
                value = remainingDistanceText,
                accent = CockpitTextPrimary,
                modifier = Modifier.weight(1f),
            )
            JourneyMetricColumn(
                label = "DURATION (EST.)",
                value = remainingDurationText,
                accent = CockpitCyan,
                modifier = Modifier.weight(1f),
            )
            JourneyMetricColumn(
                label = "ETA",
                value = etaText,
                accent = CockpitGreen,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Estimated time based on route progress (no live traffic) • Destination: ${navigationUiState.destination?.title ?: "Selected Route"}",
            color = CockpitTextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = onEndNavigationClick,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CockpitRed,
                contentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp),
        ) {
            Text(
                text = if (navigationUiState.status == NavigationStatus.ARRIVED) {
                    "Finish & Exit Navigation"
                } else {
                    "End Navigation"
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun JourneyMetricColumn(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = CockpitTextMuted,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActiveNavMapControls(
    isAutoFollowEnabled: Boolean,
    hasMarker: Boolean,
    hasRoute: Boolean,
    onZoomInClick: () -> Unit,
    onZoomOutClick: () -> Unit,
    onFitRouteClick: () -> Unit,
    onRecenterClick: () -> Unit,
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
                color = CockpitNavySurface.copy(alpha = 0.95f),
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.dp, CockpitBorder),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onFitRouteClick),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "FIT",
                        color = CockpitTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }

        Surface(
            color = if (!isAutoFollowEnabled) CockpitCyan else CockpitNavySurface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(11.dp),
            border = BorderStroke(
                width = 1.5.dp,
                color = when {
                    !isAutoFollowEnabled -> CockpitCyan
                    hasMarker -> CockpitGreen
                    else -> CockpitAmber
                },
            ),
            shadowElevation = 5.dp,
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clickable(onClick = onRecenterClick),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                ActiveNavRecenterIcon(
                    tint = if (!isAutoFollowEnabled) CockpitNavy else CockpitCyan,
                    modifier = Modifier.size(18.dp),
                )
                if (!isAutoFollowEnabled) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Recenter",
                        color = CockpitNavy,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveNavRecenterIcon(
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

@Composable
fun ManeuverDirectionArrow(
    iconType: ManeuverIconType,
    exitNumber: Int?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val strokePx = w * 0.105f
            val strokeStyle = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )

            fun drawArrowHead(tip: Offset, leftWing: Offset, rightWing: Offset) {
                val headPath = Path().apply {
                    moveTo(leftWing.x, leftWing.y)
                    lineTo(tip.x, tip.y)
                    lineTo(rightWing.x, rightWing.y)
                }
                drawPath(headPath, color = tint, style = strokeStyle)
            }

            when (iconType) {
                ManeuverIconType.STRAIGHT,
                ManeuverIconType.DEPART,
                -> {
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.5f, h * 0.84f),
                        end = Offset(w * 0.5f, h * 0.20f),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawArrowHead(
                        tip = Offset(w * 0.5f, h * 0.18f),
                        leftWing = Offset(w * 0.30f, h * 0.38f),
                        rightWing = Offset(w * 0.70f, h * 0.38f),
                    )
                }

                ManeuverIconType.LEFT -> {
                    val path = Path().apply {
                        moveTo(w * 0.65f, h * 0.84f)
                        lineTo(w * 0.65f, h * 0.42f)
                        lineTo(w * 0.22f, h * 0.42f)
                    }
                    drawPath(path, color = tint, style = strokeStyle)
                    drawArrowHead(
                        tip = Offset(w * 0.20f, h * 0.42f),
                        leftWing = Offset(w * 0.38f, h * 0.24f),
                        rightWing = Offset(w * 0.38f, h * 0.60f),
                    )
                }

                ManeuverIconType.RIGHT -> {
                    val path = Path().apply {
                        moveTo(w * 0.35f, h * 0.84f)
                        lineTo(w * 0.35f, h * 0.42f)
                        lineTo(w * 0.78f, h * 0.42f)
                    }
                    drawPath(path, color = tint, style = strokeStyle)
                    drawArrowHead(
                        tip = Offset(w * 0.80f, h * 0.42f),
                        leftWing = Offset(w * 0.62f, h * 0.24f),
                        rightWing = Offset(w * 0.62f, h * 0.60f),
                    )
                }

                ManeuverIconType.SLIGHT_LEFT,
                ManeuverIconType.FORK_LEFT,
                ManeuverIconType.RAMP_LEFT,
                -> {
                    if (iconType == ManeuverIconType.FORK_LEFT) {
                        drawLine(
                            color = tint.copy(alpha = 0.35f),
                            start = Offset(w * 0.50f, h * 0.56f),
                            end = Offset(w * 0.72f, h * 0.28f),
                            strokeWidth = strokePx * 0.85f,
                            cap = StrokeCap.Round,
                        )
                    }
                    val path = Path().apply {
                        moveTo(w * 0.56f, h * 0.84f)
                        lineTo(w * 0.56f, h * 0.54f)
                        lineTo(w * 0.28f, h * 0.24f)
                    }
                    drawPath(path, color = tint, style = strokeStyle)
                    drawArrowHead(
                        tip = Offset(w * 0.27f, h * 0.22f),
                        leftWing = Offset(w * 0.26f, h * 0.44f),
                        rightWing = Offset(w * 0.48f, h * 0.24f),
                    )
                }

                ManeuverIconType.SLIGHT_RIGHT,
                ManeuverIconType.FORK_RIGHT,
                ManeuverIconType.RAMP_RIGHT,
                -> {
                    if (iconType == ManeuverIconType.FORK_RIGHT) {
                        drawLine(
                            color = tint.copy(alpha = 0.35f),
                            start = Offset(w * 0.50f, h * 0.56f),
                            end = Offset(w * 0.28f, h * 0.28f),
                            strokeWidth = strokePx * 0.85f,
                            cap = StrokeCap.Round,
                        )
                    }
                    val path = Path().apply {
                        moveTo(w * 0.44f, h * 0.84f)
                        lineTo(w * 0.44f, h * 0.54f)
                        lineTo(w * 0.72f, h * 0.24f)
                    }
                    drawPath(path, color = tint, style = strokeStyle)
                    drawArrowHead(
                        tip = Offset(w * 0.73f, h * 0.22f),
                        leftWing = Offset(w * 0.52f, h * 0.24f),
                        rightWing = Offset(w * 0.74f, h * 0.44f),
                    )
                }

                ManeuverIconType.SHARP_LEFT -> {
                    val path = Path().apply {
                        moveTo(w * 0.68f, h * 0.82f)
                        lineTo(w * 0.68f, h * 0.28f)
                        lineTo(w * 0.24f, h * 0.66f)
                    }
                    drawPath(path, color = tint, style = strokeStyle)
                    drawArrowHead(
                        tip = Offset(w * 0.22f, h * 0.68f),
                        leftWing = Offset(w * 0.24f, h * 0.45f),
                        rightWing = Offset(w * 0.45f, h * 0.68f),
                    )
                }

                ManeuverIconType.SHARP_RIGHT -> {
                    val path = Path().apply {
                        moveTo(w * 0.32f, h * 0.82f)
                        lineTo(w * 0.32f, h * 0.28f)
                        lineTo(w * 0.76f, h * 0.66f)
                    }
                    drawPath(path, color = tint, style = strokeStyle)
                    drawArrowHead(
                        tip = Offset(w * 0.78f, h * 0.68f),
                        leftWing = Offset(w * 0.55f, h * 0.68f),
                        rightWing = Offset(w * 0.76f, h * 0.45f),
                    )
                }

                ManeuverIconType.U_TURN -> {
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.68f, h * 0.82f),
                        end = Offset(w * 0.68f, h * 0.40f),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawArc(
                        color = tint,
                        startAngle = 0f,
                        sweepAngle = -180f,
                        useCenter = false,
                        topLeft = Offset(w * 0.30f, h * 0.20f),
                        size = Size(w * 0.38f, h * 0.38f),
                        style = strokeStyle,
                    )
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.30f, h * 0.40f),
                        end = Offset(w * 0.30f, h * 0.72f),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawArrowHead(
                        tip = Offset(w * 0.30f, h * 0.75f),
                        leftWing = Offset(w * 0.17f, h * 0.58f),
                        rightWing = Offset(w * 0.43f, h * 0.58f),
                    )
                }

                ManeuverIconType.ROUNDABOUT -> {
                    drawCircle(
                        color = tint,
                        radius = w * 0.22f,
                        center = Offset(w * 0.50f, h * 0.48f),
                        style = Stroke(width = strokePx * 0.9f),
                    )
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.50f, h * 0.88f),
                        end = Offset(w * 0.50f, h * 0.70f),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.66f, h * 0.32f),
                        end = Offset(w * 0.82f, h * 0.16f),
                        strokeWidth = strokePx * 0.95f,
                        cap = StrokeCap.Round,
                    )
                    drawArrowHead(
                        tip = Offset(w * 0.84f, h * 0.14f),
                        leftWing = Offset(w * 0.67f, h * 0.14f),
                        rightWing = Offset(w * 0.84f, h * 0.31f),
                    )
                }

                ManeuverIconType.MERGE_LEFT,
                ManeuverIconType.MERGE_RIGHT,
                ManeuverIconType.MERGE,
                -> {
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.50f, h * 0.84f),
                        end = Offset(w * 0.50f, h * 0.20f),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawArrowHead(
                        tip = Offset(w * 0.50f, h * 0.18f),
                        leftWing = Offset(w * 0.32f, h * 0.36f),
                        rightWing = Offset(w * 0.68f, h * 0.36f),
                    )
                    val mergeStartX = when (iconType) {
                        ManeuverIconType.MERGE_LEFT -> w * 0.78f
                        ManeuverIconType.MERGE_RIGHT -> w * 0.22f
                        else -> w * 0.78f
                    }
                    drawLine(
                        color = tint.copy(alpha = 0.72f),
                        start = Offset(mergeStartX, h * 0.80f),
                        end = Offset(w * 0.50f, h * 0.46f),
                        strokeWidth = strokePx * 0.85f,
                        cap = StrokeCap.Round,
                    )
                }

                ManeuverIconType.ARRIVE -> {
                    drawCircle(
                        color = tint,
                        radius = w * 0.24f,
                        center = Offset(w * 0.50f, h * 0.38f),
                        style = Stroke(width = strokePx * 0.9f),
                    )
                    drawCircle(
                        color = tint,
                        radius = w * 0.08f,
                        center = Offset(w * 0.50f, h * 0.38f),
                    )
                    val pinBase = Path().apply {
                        moveTo(w * 0.31f, h * 0.50f)
                        lineTo(w * 0.50f, h * 0.84f)
                        lineTo(w * 0.69f, h * 0.50f)
                    }
                    drawPath(pinBase, color = tint, style = strokeStyle)
                }

                ManeuverIconType.UNKNOWN -> {
                    // Safe neutral forward indicator (never fabricates a left/right turn)
                    drawCircle(
                        color = tint.copy(alpha = 0.22f),
                        radius = w * 0.30f,
                        center = Offset(w * 0.50f, h * 0.52f),
                    )
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.50f, h * 0.78f),
                        end = Offset(w * 0.50f, h * 0.24f),
                        strokeWidth = strokePx * 0.95f,
                        cap = StrokeCap.Round,
                    )
                    drawArrowHead(
                        tip = Offset(w * 0.50f, h * 0.22f),
                        leftWing = Offset(w * 0.35f, h * 0.38f),
                        rightWing = Offset(w * 0.65f, h * 0.38f),
                    )
                }
            }
        }

        if (iconType == ManeuverIconType.ROUNDABOUT && exitNumber != null && exitNumber > 0) {
            Text(
                text = exitNumber.toString(),
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

private fun openActiveNavLocationSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

private fun openActiveNavAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    context.startActivity(intent)
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun ActiveNavigationLivePreview() {
    val dest = Destination(
        id = "dest_1",
        title = "Chennai Central Railway Station",
        fullAddress = "Periyamet, Chennai, Tamil Nadu",
        latitude = 13.08268,
        longitude = 80.27072,
    )
    val route = DrivingRoute(
        id = "osrm_0",
        index = 0,
        label = "Route 1",
        summaryTag = "Fastest",
        geometry = listOf(RoutePoint(13.0604, 80.2496), RoutePoint(13.0827, 80.2707)),
        distanceMeters = 5840.0,
        durationSeconds = 960.0,
        steps = emptyList(),
    )

    ROADWATCH20Theme {
        ActiveNavigationScreenContent(
            navigationUiState = NavigationUiState(
                status = NavigationStatus.ACTIVE,
                mode = NavigationMode.LIVE,
                activeRoute = route,
                destination = dest,
                gpsHealth = GpsNavigationHealth.VALID,
                gpsStatusText = "GPS Live (±6 m)",
                upcomingManeuver = MappedManeuver(
                    iconType = ManeuverIconType.ROUNDABOUT,
                    maneuverType = ManeuverType.ROUNDABOUT,
                    turnDirection = TurnDirection.ROUNDABOUT,
                    directionTitle = "Roundabout • Exit 2",
                    instructionText = "Enter roundabout and take the 2nd exit onto EVR Periyar Salai",
                    roadName = "EVR Periyar Salai (NH48)",
                    exitNumber = 2,
                ),
                distanceToNextManeuverMeters = 280.0,
                remainingRouteDistanceMeters = 4120.0,
                remainingDurationSeconds = 680.0,
                etaMillis = 1_760_000_680_000L,
                liveMarker = NavigationMapMarker(13.068, 80.256, 35f, true, 6f, false),
                isAutoFollowEnabled = false,
            ),
            locationUiState = LocationUiState(),
            bleUiState = BleUiState(),
            hazardNavState = HazardNavigationUiState(
                isJourneyActive = true,
                mode = NavigationMode.LIVE,
                availability = HazardMonitoringAvailability.ACTIVE,
                warningState = HazardWarningState.NO_HAZARD,
                totalRouteHazards = 0,
                upcomingHazardsCount = 0,
                passedHazardsCount = 0,
            ),
            voiceUiState = VoiceUiState(
                engineStatus = VoiceEngineStatus.READY,
                isVoiceEnabled = true,
                activeLocaleTag = "en-IN",
                isOfflineVoiceSelected = true,
                statusMessage = "Voice ready (en-IN • Offline)",
            ),
            displayedHazardCount = 0,
            hasDemoHazards = false,
            selectedHazard = null,
            onEndNavigationClick = {},
            onPauseSimulationClick = {},
            onResumeSimulationClick = {},
            onSelectSimulationSpeed = {},
            onDismissHazardDetails = {},
            onToggleVoiceMuteClick = {},
            onTestVoiceClick = {},
            onRetryRerouteClick = {},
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
                        text = "MapLibre Active Navigation Viewport\n(Travelled Slate + Remaining Blue Route)",
                        color = CockpitTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            },
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun ActiveNavigationSimulatedPreview() {
    val dest = Destination(
        id = "dest_1",
        title = "Chennai Central Railway Station",
        fullAddress = "Periyamet, Chennai, Tamil Nadu",
        latitude = 13.08268,
        longitude = 80.27072,
    )
    val route = DrivingRoute(
        id = "osrm_0",
        index = 0,
        label = "Route 1",
        summaryTag = "Fastest",
        geometry = listOf(RoutePoint(13.0604, 80.2496), RoutePoint(13.0827, 80.2707)),
        distanceMeters = 5840.0,
        durationSeconds = 960.0,
        steps = emptyList(),
    )

    ROADWATCH20Theme {
        ActiveNavigationScreenContent(
            navigationUiState = NavigationUiState(
                status = NavigationStatus.ACTIVE,
                mode = NavigationMode.SIMULATED,
                activeRoute = route,
                destination = dest,
                gpsHealth = GpsNavigationHealth.SIMULATED,
                gpsStatusText = "Simulated Route (Indoor Test)",
                upcomingManeuver = MappedManeuver(
                    iconType = ManeuverIconType.LEFT,
                    maneuverType = ManeuverType.TURN,
                    turnDirection = TurnDirection.LEFT,
                    directionTitle = "Turn Left",
                    instructionText = "Turn left onto Anna Salai",
                    roadName = "Anna Salai",
                ),
                distanceToNextManeuverMeters = 150.0,
                remainingRouteDistanceMeters = 2900.0,
                remainingDurationSeconds = 480.0,
                etaMillis = 1_760_000_480_000L,
                simulationSpeed = SimulationSpeed.X2,
                isSimulationPaused = false,
                isAutoFollowEnabled = true,
            ),
            locationUiState = LocationUiState(),
            bleUiState = BleUiState(),
            hazardNavState = HazardNavigationUiState(
                isJourneyActive = true,
                mode = NavigationMode.SIMULATED,
                availability = HazardMonitoringAvailability.ACTIVE,
                warningState = HazardWarningState.WARNING,
                activeHazard = RoadHazard(
                    id = "demo_1",
                    latitude = 13.0715,
                    longitude = 80.2601,
                    type = HazardType.POTHOLE,
                    severity = HazardSeverity.MODERATE,
                    status = HazardStatus.CONFIRMED,
                    detectedAtMillis = 1_760_000_000_000L,
                    source = HazardSource.DEMO,
                    reportCount = 5,
                ),
                distanceToActiveHazardMeters = 140.0,
                formattedDistance = "140 m",
                totalRouteHazards = 3,
                upcomingHazardsCount = 2,
                passedHazardsCount = 1,
                hasDemoHazards = true,
            ),
            voiceUiState = VoiceUiState(
                engineStatus = VoiceEngineStatus.READY,
                isVoiceEnabled = true,
                activeLocaleTag = "en-IN",
                isOfflineVoiceSelected = true,
                statusMessage = "Voice ready (en-IN • Offline)",
            ),
            displayedHazardCount = 3,
            hasDemoHazards = true,
            selectedHazard = RoadHazard(
                id = "demo_1",
                latitude = 13.0715,
                longitude = 80.2601,
                type = HazardType.POTHOLE,
                severity = HazardSeverity.MODERATE,
                status = HazardStatus.CONFIRMED,
                detectedAtMillis = 1_760_000_000_000L,
                source = HazardSource.DEMO,
                reportCount = 5,
            ),
            onEndNavigationClick = {},
            onPauseSimulationClick = {},
            onResumeSimulationClick = {},
            onSelectSimulationSpeed = {},
            onDismissHazardDetails = {},
            onToggleVoiceMuteClick = {},
            onTestVoiceClick = {},
            onRetryRerouteClick = {},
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
                        text = "Simulated Route Viewport",
                        color = CockpitTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            },
        )
    }
}
