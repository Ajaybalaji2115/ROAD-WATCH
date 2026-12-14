package com.roadwatch.cockpit

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.roadwatch.cockpit.bluetooth.BleManager
import com.roadwatch.cockpit.cloud.CloudHazardRepository
import com.roadwatch.cockpit.hazard.HazardProximityEngine
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.location.LocationRepository
import com.roadwatch.cockpit.navigation.NavigationEngine
import com.roadwatch.cockpit.navigation.NavigationMode
import com.roadwatch.cockpit.routing.RouteStatus
import com.roadwatch.cockpit.routing.RoutingRepository
import com.roadwatch.cockpit.search.Destination
import com.roadwatch.cockpit.search.GeocodingRepository
import com.roadwatch.cockpit.ui.ActiveNavigationScreen
import com.roadwatch.cockpit.ui.BluetoothScreen
import com.roadwatch.cockpit.ui.DestinationSearchScreen
import com.roadwatch.cockpit.ui.NavigationHomeScreen
import com.roadwatch.cockpit.ui.RouteSelectionScreen
import com.roadwatch.cockpit.ui.SplashScreen
import com.roadwatch.cockpit.ui.WelcomeScreen
import com.roadwatch.cockpit.ui.theme.ROADWATCH20Theme
import com.roadwatch.cockpit.voice.HazardVoiceManager

private enum class AppScreen {
    SPLASH,
    WELCOME,
    CONNECT_VEHICLE,
    NAVIGATION_HOME,
    DESTINATION_SEARCH,
    ROUTE_SELECTION,
    ACTIVE_NAVIGATION,
}

class MainActivity : ComponentActivity() {

    private lateinit var bleManager: BleManager
    private lateinit var locationRepository: LocationRepository
    private lateinit var geocodingRepository: GeocodingRepository
    private lateinit var routingRepository: RoutingRepository
    private lateinit var navigationEngine: NavigationEngine
    private lateinit var hazardRepository: CloudHazardRepository
    private lateinit var hazardProximityEngine: HazardProximityEngine
    private lateinit var hazardVoiceManager: HazardVoiceManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        bleManager = BleManager(applicationContext)
        locationRepository = LocationRepository(applicationContext)
        geocodingRepository = GeocodingRepository(applicationContext)
        routingRepository = RoutingRepository(applicationContext)
        navigationEngine = NavigationEngine(applicationContext)
        hazardRepository = CloudHazardRepository(applicationContext)
        hazardRepository.syncFromAwsS3()
        hazardProximityEngine = HazardProximityEngine()
        hazardVoiceManager = HazardVoiceManager(applicationContext)
        hazardVoiceManager.initialize()
        lifecycle.addObserver(bleManager)
        lifecycle.addObserver(locationRepository)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            ROADWATCH20Theme {
                RoadwatchApp(
                    bleManager = bleManager,
                    locationRepository = locationRepository,
                    geocodingRepository = geocodingRepository,
                    routingRepository = routingRepository,
                    navigationEngine = navigationEngine,
                    hazardRepository = hazardRepository,
                    hazardProximityEngine = hazardProximityEngine,
                    hazardVoiceManager = hazardVoiceManager,
                )
            }
        }
    }

    override fun onDestroy() {
        if (::hazardVoiceManager.isInitialized) {
            hazardVoiceManager.release()
        }
        if (::hazardProximityEngine.isInitialized) {
            hazardProximityEngine.release()
        }
        if (::hazardRepository.isInitialized) {
            hazardRepository.release()
        }
        if (::navigationEngine.isInitialized) {
            navigationEngine.release()
        }
        if (::geocodingRepository.isInitialized) {
            geocodingRepository.release()
        }
        if (::routingRepository.isInitialized) {
            routingRepository.release()
        }
        super.onDestroy()
    }
}

private val destinationSaver = listSaver<Destination?, Any?>(
    save = { destination ->
        if (destination == null) {
            emptyList()
        } else {
            listOf(
                destination.id,
                destination.title,
                destination.fullAddress,
                destination.latitude,
                destination.longitude,
                destination.categoryLabel,
            )
        }
    },
    restore = { list ->
        if (list.isEmpty()) {
            null
        } else {
            Destination(
                id = list[0] as String,
                title = list[1] as String,
                fullAddress = list[2] as String,
                latitude = list[3] as Double,
                longitude = list[4] as Double,
                categoryLabel = list[5] as String?,
            )
        }
    },
)

@Composable
private fun RoadwatchApp(
    bleManager: BleManager,
    locationRepository: LocationRepository,
    geocodingRepository: GeocodingRepository,
    routingRepository: RoutingRepository,
    navigationEngine: NavigationEngine,
    hazardRepository: CloudHazardRepository,
    hazardProximityEngine: HazardProximityEngine,
    hazardVoiceManager: HazardVoiceManager,
) {
    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.SPLASH) }
    var savedDestination by rememberSaveable(stateSaver = destinationSaver) {
        mutableStateOf(null)
    }

    val bleUiState by bleManager.uiState.collectAsState()
    val locationUiState by locationRepository.uiState.collectAsState()
    val searchUiState by geocodingRepository.uiState.collectAsState()
    val routeUiState by routingRepository.uiState.collectAsState()
    val navigationUiState by navigationEngine.uiState.collectAsState()
    val hazardUiState by hazardRepository.uiState.collectAsState()
    val cloudUiState by hazardRepository.cloudUiState.collectAsState()
    val hazardNavState by hazardProximityEngine.uiState.collectAsState()
    val voiceUiState by hazardVoiceManager.uiState.collectAsState()

    LaunchedEffect(Unit) {
        val restored = savedDestination
        if (restored != null && geocodingRepository.uiState.value.selectedDestination == null) {
            geocodingRepository.selectDestination(restored)
        }
    }

    // Keep route AI comparison analyzer updated whenever cloud / sample / sensor hazards change
    LaunchedEffect(hazardUiState.allHazards) {
        routingRepository.updateAvailableHazards(hazardUiState.allHazards)
    }

    // Keep route-matched hazards synchronized whenever the selected route (or rerouted active route) changes
    val effectiveRouteForHazards = if (navigationUiState.isActive) {
        navigationUiState.activeRoute
    } else {
        routeUiState.selectedRoute
    }
    LaunchedEffect(effectiveRouteForHazards) {
        hazardRepository.setActiveRoute(effectiveRouteForHazards)
    }

    // Stream live GPS updates into NavigationEngine only during active LIVE navigation
    LaunchedEffect(locationUiState, navigationUiState.isActive, navigationUiState.mode) {
        if (navigationUiState.isActive && navigationUiState.mode == NavigationMode.LIVE) {
            navigationEngine.onLiveLocationUpdate(locationUiState)
        }
    }

    // Drive real-time hazard proximity countdown and lifecycle from navigation + hazard state
    LaunchedEffect(navigationUiState, locationUiState, hazardUiState.allHazards) {
        hazardProximityEngine.onNavigationStateChanged(
            navigationUiState = navigationUiState,
            locationUiState = if (navigationUiState.mode == NavigationMode.LIVE) locationUiState else null,
            hazards = hazardUiState.allHazards,
        )
    }

    // Trigger native TTS voice warnings cleanly on meaningful hazard warning transitions
    LaunchedEffect(hazardNavState) {
        hazardVoiceManager.onHazardNavigationStateChanged(hazardNavState)
    }

    // If activity was recreated during active navigation and route state was lost, fall back safely
    LaunchedEffect(currentScreen, navigationUiState.isActive) {
        if (currentScreen == AppScreen.ACTIVE_NAVIGATION && !navigationUiState.isActive) {
            hazardProximityEngine.endJourney()
            hazardVoiceManager.endJourney()
            locationRepository.setNavigationUpdateMode(false)
            currentScreen = if (routeUiState.selectedRoute != null) {
                AppScreen.ROUTE_SELECTION
            } else {
                AppScreen.NAVIGATION_HOME
            }
        }
    }

    val exitActiveNavigation: () -> Unit = {
        navigationEngine.endNavigation()
        hazardProximityEngine.endJourney()
        hazardVoiceManager.endJourney()
        hazardRepository.selectHazard(null)
        locationRepository.setNavigationUpdateMode(false)
        currentScreen = AppScreen.ROUTE_SELECTION
    }

    BackHandler(
        enabled = (currentScreen == AppScreen.CONNECT_VEHICLE) ||
            (currentScreen == AppScreen.NAVIGATION_HOME) ||
            (currentScreen == AppScreen.DESTINATION_SEARCH) ||
            (currentScreen == AppScreen.ROUTE_SELECTION) ||
            (currentScreen == AppScreen.ACTIVE_NAVIGATION),
    ) {
        when (currentScreen) {
            AppScreen.ACTIVE_NAVIGATION -> {
                exitActiveNavigation()
            }
            AppScreen.DESTINATION_SEARCH,
            AppScreen.ROUTE_SELECTION,
            -> {
                hazardRepository.selectHazard(null)
                currentScreen = AppScreen.NAVIGATION_HOME
            }
            AppScreen.CONNECT_VEHICLE -> {
                bleManager.stopScan(silent = true)
                currentScreen = AppScreen.WELCOME
            }
            AppScreen.NAVIGATION_HOME -> {
                currentScreen = AppScreen.WELCOME
            }
            else -> Unit
        }
    }

    Crossfade(
        targetState = currentScreen,
        animationSpec = tween(durationMillis = 450),
        label = "AppScreenTransition",
    ) { screen ->
        when (screen) {
            AppScreen.SPLASH -> {
                SplashScreen(
                    onInitializationComplete = {
                        currentScreen = AppScreen.WELCOME
                    },
                )
            }

            AppScreen.WELCOME -> {
                WelcomeScreen(
                    onConnectVehicleClick = {
                        bleManager.refreshEnvironmentState()
                        currentScreen = AppScreen.CONNECT_VEHICLE
                    },
                    onDemoModeClick = {
                        locationRepository.refreshEnvironmentState()
                        currentScreen = AppScreen.NAVIGATION_HOME
                    },
                )
            }

            AppScreen.CONNECT_VEHICLE -> {
                BluetoothScreen(
                    uiState = bleUiState,
                    requiredPermissions = bleManager.requiredPermissions(),
                    onBackClick = {
                        bleManager.stopScan(silent = true)
                        currentScreen = AppScreen.WELCOME
                    },
                    onDemoModeClick = {
                        bleManager.stopScan(silent = true)
                        locationRepository.refreshEnvironmentState()
                        currentScreen = AppScreen.NAVIGATION_HOME
                    },
                    onStartScan = { bleManager.startScan() },
                    onRescan = { bleManager.rescan() },
                    onStopScan = { bleManager.stopScan() },
                    onConnectDevice = { device -> bleManager.connect(device) },
                    onDisconnectDevice = { bleManager.disconnect() },
                    onPermissionResult = { results -> bleManager.onPermissionResult(results) },
                    onBluetoothEnableResult = { enabled -> bleManager.onBluetoothEnableResult(enabled) },
                )
            }

            AppScreen.NAVIGATION_HOME -> {
                NavigationHomeScreen(
                    locationUiState = locationUiState,
                    bleUiState = bleUiState,
                    searchUiState = searchUiState,
                    routeUiState = routeUiState,
                    requiredLocationPermissions = locationRepository.requiredPermissions(),
                    cloudUiState = cloudUiState,
                    availableHazards = hazardUiState.allHazards,
                    onSaveAndSyncCloudClick = { s3Url, lambdaUrl ->
                        hazardRepository.updateCloudUrls(s3Url, lambdaUrl, syncImmediately = true)
                    },
                    onLoadCoimbatoreSampleClick = {
                        hazardRepository.loadCoimbatoreSampleHazards()
                    },
                    onSimulateSensorPotholeClick = {
                        val loc = locationUiState.currentLocation
                        if (loc != null) {
                            hazardRepository.reportSensorPothole(
                                latitude = loc.latitude,
                                longitude = loc.longitude,
                                severity = HazardSeverity.MODERATE,
                            )
                        }
                    },
                    onBackClick = {
                        currentScreen = AppScreen.WELCOME
                    },
                    onConnectVehicleClick = {
                        bleManager.refreshEnvironmentState()
                        currentScreen = AppScreen.CONNECT_VEHICLE
                    },
                    onOpenSearchClick = {
                        currentScreen = AppScreen.DESTINATION_SEARCH
                    },
                    onClearDestinationClick = {
                        savedDestination = null
                        geocodingRepository.clearSelectedDestination()
                        routingRepository.clearRoute()
                        hazardRepository.clearDemoHazards()
                    },
                    onGetDirectionsClick = {
                        val dest = searchUiState.selectedDestination
                        val alreadyReady = (routeUiState.status == RouteStatus.READY) &&
                            (dest != null) &&
                            (routeUiState.destination?.id == dest.id)
                        if (!alreadyReady) {
                            routingRepository.requestDirections(locationUiState, dest)
                        }
                        currentScreen = AppScreen.ROUTE_SELECTION
                    },
                    onRefreshLocationClick = {
                        locationRepository.refreshLocation()
                    },
                    onScreenStarted = {
                        locationRepository.acquireUpdates("navigation_home")
                    },
                    onScreenStopped = {
                        locationRepository.releaseUpdates("navigation_home")
                    },
                    onLocationPermissionResult = { results ->
                        locationRepository.onPermissionResult(results)
                    },
                )
            }

            AppScreen.DESTINATION_SEARCH -> {
                DestinationSearchScreen(
                    searchUiState = searchUiState,
                    onBackClick = {
                        currentScreen = AppScreen.NAVIGATION_HOME
                    },
                    onQueryChanged = { query ->
                        geocodingRepository.onQueryChanged(query)
                    },
                    onClearQuery = {
                        geocodingRepository.clearQuery()
                    },
                    onSubmitSearch = {
                        geocodingRepository.submitSearch()
                    },
                    onSelectDestination = { destination ->
                        savedDestination = destination
                        geocodingRepository.selectDestination(destination)
                        routingRepository.invalidateIfDestinationChanged(destination)
                        currentScreen = AppScreen.NAVIGATION_HOME
                    },
                )
            }

            AppScreen.ROUTE_SELECTION -> {
                RouteSelectionScreen(
                    locationUiState = locationUiState,
                    bleUiState = bleUiState,
                    routeUiState = routeUiState,
                    hazardUiState = hazardUiState,
                    voiceUiState = voiceUiState,
                    requiredLocationPermissions = locationRepository.requiredPermissions(),
                    cloudUiState = cloudUiState,
                    onSaveAndSyncCloudClick = { s3Url, lambdaUrl ->
                        hazardRepository.updateCloudUrls(s3Url, lambdaUrl, syncImmediately = true)
                    },
                    onLoadCoimbatoreSampleClick = {
                        hazardRepository.loadCoimbatoreSampleHazards()
                    },
                    onSimulateSensorPotholeClick = {
                        val loc = locationUiState.currentLocation
                        if (loc != null) {
                            hazardRepository.reportSensorPothole(
                                latitude = loc.latitude,
                                longitude = loc.longitude,
                                severity = HazardSeverity.MODERATE,
                            )
                        }
                    },
                    onBackClick = {
                        hazardRepository.selectHazard(null)
                        currentScreen = AppScreen.NAVIGATION_HOME
                    },
                    onRetryRouteClick = {
                        routingRepository.requestDirections(
                            locationUiState = locationUiState,
                            destination = searchUiState.selectedDestination ?: routeUiState.destination,
                        )
                    },
                    onSelectRoute = { index ->
                        routingRepository.selectRoute(index)
                    },
                    onClearRouteClick = {
                        routingRepository.clearRoute()
                        hazardRepository.clearDemoHazards()
                        currentScreen = AppScreen.NAVIGATION_HOME
                    },
                    onChangeDestinationClick = {
                        hazardRepository.selectHazard(null)
                        currentScreen = AppScreen.DESTINATION_SEARCH
                    },
                    onLoadDemoHazardsClick = {
                        val selectedRoute = routeUiState.selectedRoute
                        if (selectedRoute != null) {
                            hazardRepository.loadDemoHazardsForRoute(selectedRoute)
                        }
                    },
                    onLoadSimProximityTestClick = {
                        val selectedRoute = routeUiState.selectedRoute
                        if (selectedRoute != null) {
                            hazardRepository.loadSimulationProximityTestHazardsForRoute(selectedRoute)
                        }
                    },
                    onClearDemoHazardsClick = {
                        hazardRepository.clearDemoHazards()
                    },
                    onSelectHazard = { hazard ->
                        hazardRepository.selectHazard(hazard)
                    },
                    onDismissHazardDetails = {
                        hazardRepository.selectHazard(null)
                    },
                    onToggleVoiceMuteClick = {
                        hazardVoiceManager.toggleVoiceEnabled()
                    },
                    onTestVoiceClick = {
                        hazardVoiceManager.speakTestVoice()
                    },
                    onStartNavigationClick = {
                        val selectedRoute = routeUiState.selectedRoute
                        if (selectedRoute != null) {
                            hazardRepository.selectHazard(null)
                            locationRepository.setNavigationUpdateMode(true)
                            navigationEngine.startLiveNavigation(
                                route = selectedRoute,
                                destination = routeUiState.destination ?: searchUiState.selectedDestination,
                                initialLocationState = locationUiState,
                            )
                            hazardVoiceManager.startJourney()
                            hazardProximityEngine.startJourney(
                                route = selectedRoute,
                                mode = NavigationMode.LIVE,
                                hazards = hazardRepository.uiState.value.allHazards,
                                gpsAccuracyMeters = locationUiState.currentLocation?.accuracyMeters,
                            )
                            currentScreen = AppScreen.ACTIVE_NAVIGATION
                        }
                    },
                    onStartSimulationClick = {
                        val selectedRoute = routeUiState.selectedRoute
                        if (selectedRoute != null) {
                            hazardRepository.selectHazard(null)
                            locationRepository.setNavigationUpdateMode(false)
                            navigationEngine.startSimulatedNavigation(
                                route = selectedRoute,
                                destination = routeUiState.destination ?: searchUiState.selectedDestination,
                            )
                            hazardVoiceManager.startJourney()
                            hazardProximityEngine.startJourney(
                                route = selectedRoute,
                                mode = NavigationMode.SIMULATED,
                                hazards = hazardRepository.uiState.value.allHazards,
                            )
                            currentScreen = AppScreen.ACTIVE_NAVIGATION
                        }
                    },
                    onRefreshLocationClick = {
                        locationRepository.refreshLocation()
                    },
                    onScreenStarted = {
                        locationRepository.acquireUpdates("route_selection")
                    },
                    onScreenStopped = {
                        locationRepository.releaseUpdates("route_selection")
                    },
                    onLocationPermissionResult = { results ->
                        locationRepository.onPermissionResult(results)
                    },
                )
            }

            AppScreen.ACTIVE_NAVIGATION -> {
                ActiveNavigationScreen(
                    navigationUiState = navigationUiState,
                    locationUiState = locationUiState,
                    bleUiState = bleUiState,
                    hazardUiState = hazardUiState,
                    hazardNavState = hazardNavState,
                    voiceUiState = voiceUiState,
                    requiredLocationPermissions = locationRepository.requiredPermissions(),
                    onEndNavigationClick = exitActiveNavigation,
                    onPauseSimulationClick = { navigationEngine.pauseSimulation() },
                    onResumeSimulationClick = { navigationEngine.resumeSimulation() },
                    onSelectSimulationSpeed = { speed -> navigationEngine.setSimulationSpeed(speed) },
                    onSetAutoFollow = { follow -> navigationEngine.setAutoFollow(follow) },
                    onSelectHazard = { hazard -> hazardRepository.selectHazard(hazard) },
                    onDismissHazardDetails = { hazardRepository.selectHazard(null) },
                    onToggleVoiceMuteClick = { hazardVoiceManager.toggleVoiceEnabled() },
                    onTestVoiceClick = { hazardVoiceManager.speakTestVoice() },
                    onRetryRerouteClick = { navigationEngine.retryReroute(locationUiState) },
                    onRefreshLocationClick = { locationRepository.refreshLocation() },
                    onScreenStarted = {
                        val isLive = navigationUiState.mode == NavigationMode.LIVE
                        locationRepository.acquireUpdates(
                            consumerTag = "active_navigation",
                            navigationMode = isLive,
                        )
                    },
                    onScreenStopped = {
                        locationRepository.releaseUpdates("active_navigation")
                    },
                    onLocationPermissionResult = { results ->
                        locationRepository.onPermissionResult(results)
                    },
                )
            }
        }
    }
}
