package com.roadwatch.cockpit.cloud

import android.content.Context
import com.roadwatch.cockpit.hazard.DemoHazardPreset
import com.roadwatch.cockpit.hazard.DemoHazardRepository
import com.roadwatch.cockpit.hazard.HazardRepository
import com.roadwatch.cockpit.hazard.HazardRouteMatcher
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.HazardUiState
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.routing.DrivingRoute
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Cloud-backed [HazardRepository] that loads potholes from AWS S3 (`hazard.json`),
 * persists cached S3 JSON locally for offline resilience, and seeds the Coimbatore
 * sample pothole dataset when S3 has not yet synced or is unreachable.
 */
class CloudHazardRepository(
    private val configStore: AwsConfigStore,
    private val cloudService: CloudHazardService = CloudHazardService(),
    private val demoDelegate: DemoHazardRepository = DemoHazardRepository(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : HazardRepository {

    constructor(context: Context) : this(
        configStore = SharedPreferencesAwsConfigStore(context),
    )

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var syncJob: Job? = null
    private var activeRoute: DrivingRoute? = null

    private val _uiState = MutableStateFlow(HazardUiState())
    override val uiState: StateFlow<HazardUiState> = _uiState.asStateFlow()

    private val _cloudUiState = MutableStateFlow(
        CloudHazardUiState(
            s3HazardsUrl = configStore.getS3HazardsUrl(),
            lambdaUploadUrl = configStore.getLambdaUploadUrl(),
            lastSyncedAtMillis = configStore.getLastSyncedAtMillis(),
        ),
    )
    val cloudUiState: StateFlow<CloudHazardUiState> = _cloudUiState.asStateFlow()

    init {
        loadInitialHazards()
    }

    private fun loadInitialHazards() {
        val cachedJson = configStore.getCachedHazardsJson()
        if (!cachedJson.isNullOrBlank()) {
            try {
                val cachedResult = cloudService.parseHazardsJson(cachedJson)
                if (cachedResult.hazards.isNotEmpty()) {
                    applyCloudHazards(
                        hazards = cachedResult.hazards,
                        status = CloudSyncStatus.CACHED_OFFLINE,
                        message = "Loaded ${cachedResult.hazards.size} cached AWS S3 potholes",
                    )
                    return
                }
            } catch (_: Exception) {
                // Fall back to Coimbatore sample data if cached JSON is invalid
            }
        }

        loadCoimbatoreSampleHazards()
    }

    fun loadCoimbatoreSampleHazards() {
        val sampleHazards = CoimbatoreSampleHazards.createDefaultHazards(clock())
        applyCloudHazards(
            hazards = sampleHazards,
            status = CloudSyncStatus.SAMPLE_FALLBACK,
            message = "Loaded ${sampleHazards.size} Coimbatore sample potholes (S3 ready)",
        )
    }

    fun updateCloudUrls(
        s3HazardsUrl: String,
        lambdaUploadUrl: String = _cloudUiState.value.lambdaUploadUrl,
        syncImmediately: Boolean = true,
    ) {
        val cleanS3 = s3HazardsUrl.trim()
        val cleanLambda = lambdaUploadUrl.trim()
        configStore.setS3HazardsUrl(cleanS3)
        configStore.setLambdaUploadUrl(cleanLambda)
        _cloudUiState.update {
            it.copy(
                s3HazardsUrl = cleanS3,
                lambdaUploadUrl = cleanLambda,
            )
        }
        if (syncImmediately && cleanS3.isNotBlank()) {
            syncFromAwsS3(cleanS3)
        }
    }

    fun syncFromAwsS3(overrideUrl: String? = null) {
        val targetUrl = (overrideUrl ?: configStore.getS3HazardsUrl()).trim()
        if (overrideUrl != null) {
            configStore.setS3HazardsUrl(targetUrl)
        }

        if (targetUrl.isBlank()) {
            loadCoimbatoreSampleHazards()
            return
        }

        syncJob?.cancel()
        _cloudUiState.update {
            it.copy(
                s3HazardsUrl = targetUrl,
                syncStatus = CloudSyncStatus.SYNCING,
                statusMessage = "Downloading hazards from AWS S3...",
            )
        }

        syncJob = scope.launch {
            try {
                val result = cloudService.fetchHazardsFromS3(targetUrl)
                val now = clock()
                configStore.setCachedHazardsJson(result.rawJson)
                configStore.setLastSyncedAtMillis(now)

                applyCloudHazards(
                    hazards = result.hazards,
                    status = CloudSyncStatus.S3_CONNECTED,
                    message = "Synced ${result.hazards.size} potholes live from AWS S3",
                    lastSyncedAtMillis = now,
                )
            } catch (e: CloudHazardException) {
                val existingCount = _uiState.value.allHazards.count { it.source != HazardSource.DEMO }
                _cloudUiState.update {
                    it.copy(
                        syncStatus = CloudSyncStatus.ERROR,
                        totalCloudHazards = existingCount,
                        statusMessage = "${e.message ?: "S3 sync failed"} — using local Coimbatore data ($existingCount)",
                    )
                }
            } catch (_: Exception) {
                val existingCount = _uiState.value.allHazards.count { it.source != HazardSource.DEMO }
                _cloudUiState.update {
                    it.copy(
                        syncStatus = CloudSyncStatus.ERROR,
                        totalCloudHazards = existingCount,
                        statusMessage = "AWS S3 unavailable — using local Coimbatore data ($existingCount)",
                    )
                }
            }
        }
    }

    fun reportSensorPothole(
        latitude: Double,
        longitude: Double,
        severity: HazardSeverity = HazardSeverity.MODERATE,
    ) {
        val now = clock()
        val id = String.format(Locale.US, "sensor_%d_%.4f_%.4f", now, latitude, longitude)
        val newHazard = RoadHazard(
            id = id,
            latitude = latitude,
            longitude = longitude,
            type = HazardType.POTHOLE,
            severity = severity,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = now,
            source = HazardSource.SENSOR,
            reportCount = 1,
        )

        val currentNonDemo = _uiState.value.allHazards.filter { it.source != HazardSource.DEMO }
        val updatedCloud = (currentNonDemo + newHazard).distinctBy { it.id }
        val updatedJson = CoimbatoreSampleHazards.toAwsS3JsonString(updatedCloud, now)
        configStore.setCachedHazardsJson(updatedJson)

        val currentDemo = _uiState.value.allHazards.filter { it.source == HazardSource.DEMO }
        updateCombinedHazards(updatedCloud + currentDemo)

        val lambdaUrl = _cloudUiState.value.lambdaUploadUrl.trim()
        if (lambdaUrl.isNotBlank()) {
            _cloudUiState.update {
                it.copy(
                    isUploadingReport = true,
                    totalCloudHazards = updatedCloud.size,
                    statusMessage = "Uploading sensor pothole to AWS S3...",
                )
            }
            scope.launch {
                val uploaded = cloudService.uploadHazardToLambda(lambdaUrl, newHazard)
                _cloudUiState.update {
                    it.copy(
                        isUploadingReport = false,
                        totalCloudHazards = updatedCloud.size,
                        statusMessage = if (uploaded) {
                            "Sensor pothole saved to AWS S3 (${updatedCloud.size} total)"
                        } else {
                            "Saved locally (${updatedCloud.size} total); AWS Lambda upload failed"
                        },
                    )
                }
            }
        } else {
            _cloudUiState.update {
                it.copy(
                    totalCloudHazards = updatedCloud.size,
                    statusMessage = "Sensor pothole recorded locally (${updatedCloud.size} total)",
                )
            }
        }
    }

    override fun setActiveRoute(route: DrivingRoute?) {
        activeRoute = route
        demoDelegate.setActiveRoute(route)
        val demoState = demoDelegate.uiState.value
        val nonDemo = _uiState.value.allHazards.filter { it.source != HazardSource.DEMO }
        val combined = if (route != null) {
            (nonDemo + demoState.allHazards).distinctBy { it.id }
        } else {
            nonDemo
        }
        val matched = HazardRouteMatcher.matchHazardsToRoute(
            route = route,
            hazards = combined,
            includeDemoHazards = true,
        )
        _uiState.update { current ->
            val selectedStillValid = current.selectedHazard?.let { selected ->
                matched.any { it.hazard.id == selected.id }
            } == true
            current.copy(
                allHazards = combined,
                routeMatchedHazards = matched,
                isDemoDataActive = demoState.isDemoDataActive,
                demoPreset = demoState.demoPreset,
                demoRouteId = demoState.demoRouteId,
                selectedHazard = if (selectedStillValid) current.selectedHazard else null,
            )
        }
    }

    override fun loadDemoHazardsForRoute(route: DrivingRoute) {
        activeRoute = route
        demoDelegate.loadDemoHazardsForRoute(route)
        syncFromDelegateState()
    }

    override fun loadSimulationProximityTestHazardsForRoute(route: DrivingRoute): Boolean {
        activeRoute = route
        val ok = demoDelegate.loadSimulationProximityTestHazardsForRoute(route)
        if (ok) {
            syncFromDelegateState()
        }
        return ok
    }

    override fun clearDemoHazards() {
        demoDelegate.clearDemoHazards()
        syncFromDelegateState()
    }

    override fun selectHazard(hazard: RoadHazard?) {
        _uiState.update { it.copy(selectedHazard = hazard) }
    }

    override fun selectHazardById(hazardId: String) {
        val match = _uiState.value.routeMatchedHazards
            .firstOrNull { it.hazard.id == hazardId }
            ?.hazard
            ?: _uiState.value.allHazards.firstOrNull { it.id == hazardId }
        _uiState.update { it.copy(selectedHazard = match) }
    }

    override fun hazardsForNavigationMode(isSimulated: Boolean): List<RoadHazard> {
        val matched = _uiState.value.activeHazardList
        return if (isSimulated) {
            matched
        } else {
            matched.filter { it.source != HazardSource.DEMO }
        }
    }

    override fun release() {
        syncJob?.cancel()
        demoDelegate.release()
        scope.cancel()
    }

    private fun applyCloudHazards(
        hazards: List<RoadHazard>,
        status: CloudSyncStatus,
        message: String,
        lastSyncedAtMillis: Long? = _cloudUiState.value.lastSyncedAtMillis,
    ) {
        val cleanNonDemo = hazards.filter { it.source != HazardSource.DEMO }
        val demoOnly = _uiState.value.allHazards.filter { it.source == HazardSource.DEMO }
        updateCombinedHazards(cleanNonDemo + demoOnly)
        _cloudUiState.update {
            it.copy(
                syncStatus = status,
                totalCloudHazards = cleanNonDemo.size,
                lastSyncedAtMillis = lastSyncedAtMillis,
                statusMessage = message,
            )
        }
    }

    private fun syncFromDelegateState() {
        val demoState = demoDelegate.uiState.value
        val nonDemo = _uiState.value.allHazards.filter { it.source != HazardSource.DEMO }
        val combined = (nonDemo + demoState.allHazards).distinctBy { it.id }
        val matched = HazardRouteMatcher.matchHazardsToRoute(
            route = activeRoute,
            hazards = combined,
            includeDemoHazards = true,
        )
        _uiState.update { current ->
            val selectedStillValid = current.selectedHazard?.let { selected ->
                matched.any { it.hazard.id == selected.id }
            } == true
            current.copy(
                allHazards = combined,
                routeMatchedHazards = matched,
                isDemoDataActive = demoState.isDemoDataActive,
                demoPreset = demoState.demoPreset,
                demoRouteId = demoState.demoRouteId,
                selectedHazard = if (selectedStillValid) current.selectedHazard else null,
            )
        }
    }

    private fun updateCombinedHazards(combined: List<RoadHazard>) {
        val matched = HazardRouteMatcher.matchHazardsToRoute(
            route = activeRoute,
            hazards = combined,
            includeDemoHazards = true,
        )
        _uiState.update { current ->
            val selectedStillValid = current.selectedHazard?.let { selected ->
                matched.any { it.hazard.id == selected.id }
            } == true
            current.copy(
                allHazards = combined,
                routeMatchedHazards = matched,
                selectedHazard = if (selectedStillValid) current.selectedHazard else null,
            )
        }
    }
}
