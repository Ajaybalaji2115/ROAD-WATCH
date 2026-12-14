package com.roadwatch.cockpit.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.roadwatch.cockpit.bluetooth.BleDevice
import com.roadwatch.cockpit.bluetooth.BleUiState
import com.roadwatch.cockpit.bluetooth.VehicleConnectionState
import com.roadwatch.cockpit.cloud.CloudHazardUiState
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.location.LocationAcquisitionStatus
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationReading
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.map.MapConfig
import com.roadwatch.cockpit.routing.RouteStatus
import com.roadwatch.cockpit.routing.RouteUiState
import com.roadwatch.cockpit.routing.RoutingConfig
import com.roadwatch.cockpit.search.Destination
import com.roadwatch.cockpit.search.SearchUiState
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitGreen
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import com.roadwatch.cockpit.ui.theme.ROADWATCH20Theme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NavigationHomeScreen(
    locationUiState: LocationUiState,
    bleUiState: BleUiState,
    searchUiState: SearchUiState,
    routeUiState: RouteUiState,
    requiredLocationPermissions: Array<String>,
    onBackClick: () -> Unit,
    onConnectVehicleClick: () -> Unit,
    onOpenSearchClick: () -> Unit,
    onClearDestinationClick: () -> Unit,
    onGetDirectionsClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    onScreenStarted: () -> Unit,
    onScreenStopped: () -> Unit,
    onLocationPermissionResult: (Map<String, Boolean>) -> Unit,
    modifier: Modifier = Modifier,
    cloudUiState: CloudHazardUiState = CloudHazardUiState(),
    availableHazards: List<RoadHazard> = emptyList(),
    onSaveAndSyncCloudClick: (String, String) -> Unit = { _, _ -> },
    onLoadCoimbatoreSampleClick: () -> Unit = {},
    onSimulateSensorPotholeClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnStarted by rememberUpdatedState(onScreenStarted)
    val latestOnStopped by rememberUpdatedState(onScreenStopped)

    val mapController = rememberRoadwatchMapController()
    var hasAutoPrompted by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        onLocationPermissionResult(results)
    }

    LaunchedEffect(locationUiState.hasAnyLocationPermission, locationUiState.permissionDenied) {
        if (!locationUiState.hasAnyLocationPermission &&
            !locationUiState.permissionDenied &&
            !hasAutoPrompted
        ) {
            hasAutoPrompted = true
            permissionLauncher.launch(requiredLocationPermissions)
        }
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

    val handleRefreshOrPrompt: () -> Unit = {
        when {
            !locationUiState.hasAnyLocationPermission -> {
                permissionLauncher.launch(requiredLocationPermissions)
            }
            !locationUiState.isLocationEnabled -> {
                openPhoneLocationSettings(context)
            }
            else -> onRefreshLocationClick()
        }
    }

    val handleRecenterClick: () -> Unit = {
        val reading = locationUiState.currentLocation
        if (reading != null) {
            mapController.recenterTo(reading.latitude, reading.longitude)
        } else {
            handleRefreshOrPrompt()
        }
    }

    NavigationHomeScreenContent(
        locationUiState = locationUiState,
        bleUiState = bleUiState,
        searchUiState = searchUiState,
        routeUiState = routeUiState,
        cloudUiState = cloudUiState,
        onBackClick = onBackClick,
        onConnectVehicleClick = onConnectVehicleClick,
        onOpenSearchClick = onOpenSearchClick,
        onClearDestinationClick = onClearDestinationClick,
        onGetDirectionsClick = onGetDirectionsClick,
        onSaveAndSyncCloudClick = onSaveAndSyncCloudClick,
        onLoadCoimbatoreSampleClick = onLoadCoimbatoreSampleClick,
        onSimulateSensorPotholeClick = onSimulateSensorPotholeClick,
        onFocusDestinationClick = {
            val destination = searchUiState.selectedDestination
            if (destination != null) {
                mapController.focusDestinationAndLocation(
                    destination = destination,
                    currentLocation = locationUiState.currentLocation,
                )
            }
        },
        onRefreshLocationClick = handleRefreshOrPrompt,
        onGrantPermissionClick = { permissionLauncher.launch(requiredLocationPermissions) },
        onOpenAppSettingsClick = { openNavigationAppSettings(context) },
        onEnableLocationClick = { openPhoneLocationSettings(context) },
        onZoomInClick = { mapController.zoomIn() },
        onZoomOutClick = { mapController.zoomOut() },
        onRecenterClick = handleRecenterClick,
        mapContent = { mapModifier ->
            val showActiveRoutes = routeUiState.status == RouteStatus.READY &&
                routeUiState.destination?.id == searchUiState.selectedDestination?.id
            MapScreen(
                currentLocation = locationUiState.currentLocation,
                selectedDestination = searchUiState.selectedDestination,
                mapController = mapController,
                routes = if (showActiveRoutes) routeUiState.routes else emptyList(),
                selectedRouteIndex = if (showActiveRoutes) routeUiState.selectedRouteIndex else 0,
                hazards = availableHazards,
                attributionText = if (showActiveRoutes) {
                    "${MapConfig.ATTRIBUTION_TEXT} • ${RoutingConfig.ATTRIBUTION_TEXT}"
                } else {
                    MapConfig.ATTRIBUTION_TEXT
                },
                modifier = mapModifier,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun NavigationHomeScreenContent(
    locationUiState: LocationUiState,
    bleUiState: BleUiState,
    searchUiState: SearchUiState,
    routeUiState: RouteUiState,
    cloudUiState: CloudHazardUiState,
    onBackClick: () -> Unit,
    onConnectVehicleClick: () -> Unit,
    onOpenSearchClick: () -> Unit,
    onClearDestinationClick: () -> Unit,
    onGetDirectionsClick: () -> Unit,
    onSaveAndSyncCloudClick: (String, String) -> Unit,
    onLoadCoimbatoreSampleClick: () -> Unit,
    onSimulateSensorPotholeClick: () -> Unit,
    onFocusDestinationClick: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    onGrantPermissionClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onEnableLocationClick: () -> Unit,
    onZoomInClick: () -> Unit,
    onZoomOutClick: () -> Unit,
    onRecenterClick: () -> Unit,
    mapContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isGpsDetailsExpanded by rememberSaveable { mutableStateOf(false) }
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
            // 1. Compact ROADWATCH 2.0 header with Vehicle, AWS S3 Cloud, Demo Mode, and GPS status pills
            MapNavigationHeader(
                locationUiState = locationUiState,
                connectionState = bleUiState.connectionState,
                cloudUiState = cloudUiState,
                onCloudChipClick = { showCloudDialog = true },
                onBackClick = onBackClick,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
            )

            // 2. Interactive destination search bar
            DestinationSearchTopField(
                selectedDestination = searchUiState.selectedDestination,
                onOpenSearchClick = onOpenSearchClick,
                onClearDestinationClick = onClearDestinationClick,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            )

            // 3. Large interactive real map occupying most of the screen
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            ) {
                mapContent(Modifier.fillMaxSize())

                // Compact top-of-map warning overlay when permission or location services need attention
                LocationStatusMapOverlay(
                    locationUiState = locationUiState,
                    onGrantPermissionClick = onGrantPermissionClick,
                    onOpenAppSettingsClick = onOpenAppSettingsClick,
                    onEnableLocationClick = onEnableLocationClick,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )

                // Floating map controls: Zoom In, Zoom Out, Recenter
                MapFloatingControls(
                    hasLocation = locationUiState.currentLocation != null,
                    onZoomInClick = onZoomInClick,
                    onZoomOutClick = onZoomOutClick,
                    onRecenterClick = onRecenterClick,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp),
                )
            }

            // 4. Bottom destination + GPS cockpit stack (bounded height so map never collapses)
            val activeDestination = searchUiState.selectedDestination
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .heightIn(max = 390.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                AnimatedVisibility(visible = activeDestination != null) {
                    if (activeDestination != null) {
                        val hasReadyRouteForDestination = routeUiState.status == RouteStatus.READY &&
                            routeUiState.destination?.id == activeDestination.id
                        SelectedDestinationCard(
                            destination = activeDestination,
                            hasReadyRoute = hasReadyRouteForDestination,
                            onFocusClick = onFocusDestinationClick,
                            onChangeClick = onOpenSearchClick,
                            onClearClick = onClearDestinationClick,
                            onGetDirectionsClick = onGetDirectionsClick,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                BottomCockpitPanel(
                    locationUiState = locationUiState,
                    connectionState = bleUiState.connectionState,
                    isExpanded = isGpsDetailsExpanded,
                    onToggleExpanded = { isGpsDetailsExpanded = !isGpsDetailsExpanded },
                    onRefreshLocationClick = onRefreshLocationClick,
                    onConnectVehicleClick = onConnectVehicleClick,
                    onBackClick = onBackClick,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MapNavigationHeader(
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

    val isFreshFix = locationUiState.currentLocation?.freshness == LocationFreshness.FRESH &&
        locationUiState.acquisitionStatus == LocationAcquisitionStatus.ACQUIRED
    val isAcquiring = locationUiState.acquisitionStatus == LocationAcquisitionStatus.ACQUIRING
    val gpsColor = when {
        isFreshFix -> CockpitGreen
        isAcquiring -> CockpitCyan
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
                AutomotiveCockpitLogo(
                    modifier = Modifier.size(28.dp),
                )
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
            CompactStatusChip(
                text = gpsText,
                accentColor = gpsColor,
            )
            CompactStatusChip(
                text = vehicleText,
                accentColor = vehicleColor,
            )
            if (!isVerifiedVehicle) {
                CompactStatusChip(
                    text = "DEMO MODE",
                    accentColor = CockpitCyan,
                )
            }
        }
    }
}

@Composable
private fun CompactStatusChip(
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
private fun DestinationSearchTopField(
    selectedDestination: Destination?,
    onOpenSearchClick: () -> Unit,
    onClearDestinationClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CockpitNavySurface, RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                color = if (selectedDestination != null) CockpitCyan.copy(alpha = 0.6f) else CockpitBorder,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onOpenSearchClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            SearchLensIcon(modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = selectedDestination?.title ?: "Search destination",
                color = if (selectedDestination != null) CockpitTextPrimary else CockpitTextMuted,
                fontSize = 14.sp,
                fontWeight = if (selectedDestination != null) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (selectedDestination != null) {
            Surface(
                color = CockpitNavyElevated,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, CockpitBorder),
                modifier = Modifier.clickable(onClick = onClearDestinationClick),
            ) {
                Text(
                    text = "✕ Clear",
                    color = CockpitTextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        } else {
            Surface(
                color = CockpitCyan.copy(alpha = 0.14f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = "SEARCH",
                    color = CockpitCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectedDestinationCard(
    destination: Destination,
    hasReadyRoute: Boolean,
    onFocusClick: () -> Unit,
    onChangeClick: () -> Unit,
    onClearClick: () -> Unit,
    onGetDirectionsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val destinationPinRed = Color(0xFFE53935)

    Column(
        modifier = modifier
            .background(CockpitNavySurface)
            .border(1.dp, CockpitCyan.copy(alpha = 0.55f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onFocusClick),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(destinationPinRed),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SELECTED DESTINATION",
                    color = CockpitCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp,
                )
            }

            destination.categoryLabel?.let { label ->
                Surface(
                    color = CockpitCyan.copy(alpha = 0.13f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = label,
                        color = CockpitCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Column(modifier = Modifier.clickable(onClick = onFocusClick)) {
            Text(
                text = destination.title,
                color = CockpitTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = destination.fullAddress,
                color = CockpitTextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = String.format(
                    Locale.US,
                    "Coordinates: %.5f°, %.5f°",
                    destination.latitude,
                    destination.longitude,
                ),
                color = CockpitTextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onChangeClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitCyan),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitCyan,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp),
            ) {
                Text(
                    text = "Change",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            OutlinedButton(
                onClick = onClearClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitAmber,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp),
            ) {
                Text(
                    text = "Clear",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Button(
            onClick = onGetDirectionsClick,
            enabled = true,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CockpitCyan,
                contentColor = CockpitNavy,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp),
        ) {
            Text(
                text = if (hasReadyRoute) "View / Select Route" else "Get Directions",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchLensIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(
            color = CockpitCyan,
            radius = w * 0.30f,
            center = Offset(w * 0.42f, h * 0.42f),
            style = Stroke(width = w * 0.12f),
        )
        drawLine(
            color = CockpitCyan,
            start = Offset(w * 0.64f, h * 0.64f),
            end = Offset(w * 0.88f, h * 0.88f),
            strokeWidth = w * 0.13f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun LocationStatusMapOverlay(
    locationUiState: LocationUiState,
    onGrantPermissionClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onEnableLocationClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showPermissionBanner = locationUiState.isLocationHardwareAvailable &&
        !locationUiState.hasAnyLocationPermission
    val showLocationDisabledBanner = locationUiState.isLocationHardwareAvailable &&
        locationUiState.hasAnyLocationPermission &&
        !locationUiState.isLocationEnabled
    val showApproximateBanner = locationUiState.isLocationHardwareAvailable &&
        locationUiState.isApproximateOnly &&
        locationUiState.isLocationEnabled

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!locationUiState.isLocationHardwareAvailable) {
            CompactMapWarningCard(
                title = "Location Hardware Unavailable",
                message = "No Android location providers are available on this device.",
                actionLabel = null,
                onActionClick = null,
            )
        } else if (showPermissionBanner) {
            CompactMapWarningCard(
                title = if (locationUiState.permissionDenied) {
                    "Location Permission Denied"
                } else {
                    "Location Permission Needed"
                },
                message = "Allow location access to display your live blue dot on the map.",
                actionLabel = "Grant Permission",
                onActionClick = onGrantPermissionClick,
                secondaryActionLabel = if (locationUiState.permissionDenied) "Settings" else null,
                onSecondaryActionClick = if (locationUiState.permissionDenied) {
                    onOpenAppSettingsClick
                } else {
                    null
                },
            )
        } else if (showLocationDisabledBanner) {
            CompactMapWarningCard(
                title = "Location Services Off",
                message = "Enable Android Location / GPS to center the map on your current position.",
                actionLabel = "Enable Location",
                onActionClick = onEnableLocationClick,
            )
        } else if (showApproximateBanner) {
            CompactMapWarningCard(
                title = "Approximate Location Active",
                message = "Only coarse location is granted. Grant Precise location for tighter accuracy.",
                actionLabel = "Grant Precise",
                onActionClick = onGrantPermissionClick,
            )
        }
    }
}

@Composable
private fun CompactMapWarningCard(
    title: String,
    message: String,
    actionLabel: String?,
    onActionClick: (() -> Unit)?,
    secondaryActionLabel: String? = null,
    onSecondaryActionClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavy.copy(alpha = 0.92f), RoundedCornerShape(12.dp))
            .border(1.dp, CockpitAmber.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            text = title,
            color = CockpitAmber,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = message,
            color = CockpitTextPrimary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        if (actionLabel != null && onActionClick != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitAmber,
                        contentColor = CockpitNavy,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 36.dp),
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (secondaryActionLabel != null && onSecondaryActionClick != null) {
                    OutlinedButton(
                        onClick = onSecondaryActionClick,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CockpitAmber),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CockpitAmber),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Text(
                            text = secondaryActionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapFloatingControls(
    hasLocation: Boolean,
    onZoomInClick: () -> Unit,
    onZoomOutClick: () -> Unit,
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
                Text(
                    text = "+",
                    color = CockpitCyan,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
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
                Text(
                    text = "−",
                    color = CockpitCyan,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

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
                RecenterCrosshairIcon(
                    tint = if (hasLocation) CockpitCyan else CockpitAmber,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun RecenterCrosshairIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)
        drawCircle(
            color = tint,
            radius = w * 0.28f,
            center = center,
            style = Stroke(width = w * 0.09f),
        )
        drawCircle(
            color = tint,
            radius = w * 0.10f,
            center = center,
        )
        val tick = w * 0.14f
        drawLine(tint, Offset(w * 0.5f, 0f), Offset(w * 0.5f, tick), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.5f, h - tick), Offset(w * 0.5f, h), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, h * 0.5f), Offset(tick, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w - tick, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
    }
}

@Composable
private fun BottomCockpitPanel(
    locationUiState: LocationUiState,
    connectionState: VehicleConnectionState,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRefreshLocationClick: () -> Unit,
    onConnectVehicleClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reading = locationUiState.currentLocation
    val isAcquiring = locationUiState.acquisitionStatus == LocationAcquisitionStatus.ACQUIRING

    Column(
        modifier = modifier
            .background(CockpitNavySurface)
            .border(1.dp, CockpitBorder)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        // Expandable GPS details header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CockpitNavyElevated)
                .border(1.dp, CockpitBorder, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "GPS Details",
                    color = CockpitTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                val summary = when {
                    reading != null && reading.freshness == LocationFreshness.FRESH ->
                        "${formatCoordinate(reading.latitude)}, ${formatCoordinate(reading.longitude)} • ${reading.accuracyMeters?.let { formatAccuracy(it) } ?: "--"}"
                    reading != null ->
                        "Cached fix • ${reading.accuracyMeters?.let { formatAccuracy(it) } ?: "--"}"
                    isAcquiring -> "Acquiring live GPS coordinates..."
                    else -> locationUiState.statusMessage ?: "Tap to view GPS telemetry"
                }
                Text(
                    text = summary,
                    color = CockpitTextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = if (isExpanded) "▲ Hide" else "▼ Details",
                color = CockpitCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
            ) {
                if (reading != null) {
                    val isStale = reading.freshness == LocationFreshness.STALE_CACHED
                    Text(
                        text = if (isStale) {
                            "STALE CACHED READING (${reading.provider.uppercase(Locale.US)})"
                        } else {
                            "FRESH LIVE READING (${reading.provider.uppercase(Locale.US)})"
                        },
                        color = if (isStale) CockpitAmber else CockpitGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactTelemetryTile(
                        label = "LATITUDE",
                        value = reading?.let { formatCoordinate(it.latitude) } ?: "--",
                        modifier = Modifier.weight(1f),
                    )
                    CompactTelemetryTile(
                        label = "LONGITUDE",
                        value = reading?.let { formatCoordinate(it.longitude) } ?: "--",
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactTelemetryTile(
                        label = "ACCURACY",
                        value = reading?.accuracyMeters?.let { formatAccuracy(it) } ?: "--",
                        modifier = Modifier.weight(1f),
                    )
                    CompactTelemetryTile(
                        label = "TIMESTAMP",
                        value = reading?.let { formatTimestamp(it.timestampMillis) } ?: "--",
                        modifier = Modifier.weight(1f),
                    )
                }

                if (!locationUiState.statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = locationUiState.statusMessage,
                        color = CockpitTextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Navigation & Vehicle controls row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onRefreshLocationClick,
                enabled = locationUiState.isLocationHardwareAvailable,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CockpitCyan,
                    contentColor = CockpitNavy,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
            ) {
                Text(
                    text = if (isAcquiring) "Refreshing..." else "Refresh Location",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = onConnectVehicleClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.5.dp,
                    if (connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch) {
                        CockpitGreen
                    } else {
                        CockpitCyan
                    },
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = if (connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch) {
                        CockpitGreen
                    } else {
                        CockpitCyan
                    },
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
            ) {
                Text(
                    text = if (connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch) {
                        "Vehicle Ready"
                    } else {
                        "Connect Vehicle"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "VISTEON SCHOLAR PROJECT • Version 1.0",
                color = CockpitTextMuted,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
            )
            Text(
                text = "Welcome",
                color = CockpitCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onBackClick),
            )
        }
    }
}

@Composable
private fun CompactTelemetryTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(CockpitNavyElevated, RoundedCornerShape(10.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = CockpitTextMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = CockpitTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatCoordinate(value: Double): String =
    String.format(Locale.US, "%.6f°", value)

private fun formatAccuracy(meters: Float): String =
    String.format(Locale.US, "±%.1f m", meters)

private fun formatTimestamp(timestampMillis: Long): String {
    val formatter = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
    return formatter.format(Date(timestampMillis))
}

private fun openPhoneLocationSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

private fun openNavigationAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    context.startActivity(intent)
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun NavigationHomeScreenPreview() {
    ROADWATCH20Theme {
        NavigationHomeScreenContent(
            locationUiState = LocationUiState(
                isLocationHardwareAvailable = true,
                isLocationEnabled = true,
                hasFineLocationPermission = true,
                hasCoarseLocationPermission = true,
                isUpdating = true,
                acquisitionStatus = LocationAcquisitionStatus.ACQUIRED,
                currentLocation = LocationReading(
                    latitude = 12.971599,
                    longitude = 77.594563,
                    accuracyMeters = 8.4f,
                    provider = "gps",
                    timestampMillis = 1_760_000_000_000L,
                    elapsedRealtimeNanos = 1L,
                    freshness = LocationFreshness.FRESH,
                ),
                statusMessage = "Live location acquired via GPS.",
            ),
            bleUiState = BleUiState(
                connectionState = VehicleConnectionState.ConnectedGenericBle(
                    device = BleDevice(name = "CMF Buds 2a", address = "AA:BB:CC:DD:EE:FF", rssi = -54),
                    serviceCount = 4,
                ),
            ),
            searchUiState = SearchUiState(
                selectedDestination = Destination(
                    id = "1",
                    title = "Chennai Central Railway Station",
                    fullAddress = "Kannappar Thidal, Periyamet, Chennai, Tamil Nadu, 600003, India",
                    latitude = 13.08268,
                    longitude = 80.27072,
                    categoryLabel = "Station",
                ),
            ),
            routeUiState = RouteUiState(),
            cloudUiState = CloudHazardUiState(totalCloudHazards = 10),
            onBackClick = {},
            onConnectVehicleClick = {},
            onOpenSearchClick = {},
            onClearDestinationClick = {},
            onGetDirectionsClick = {},
            onSaveAndSyncCloudClick = { _, _ -> },
            onLoadCoimbatoreSampleClick = {},
            onSimulateSensorPotholeClick = {},
            onFocusDestinationClick = {},
            onRefreshLocationClick = {},
            onGrantPermissionClick = {},
            onOpenAppSettingsClick = {},
            onEnableLocationClick = {},
            onZoomInClick = {},
            onZoomOutClick = {},
            onRecenterClick = {},
            mapContent = { mapModifier ->
                Box(
                    modifier = mapModifier.background(Color(0xFF102033)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "MapLibre Interactive Map Viewport\n(OpenFreeMap / OpenStreetMap)",
                        color = CockpitTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            },
        )
    }
}
