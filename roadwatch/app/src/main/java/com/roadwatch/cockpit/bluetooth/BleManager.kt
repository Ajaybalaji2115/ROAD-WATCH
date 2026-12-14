package com.roadwatch.cockpit.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

sealed interface VehicleConnectionState {
    data object Disconnected : VehicleConnectionState

    data class Connecting(
        val device: BleDevice,
    ) : VehicleConnectionState

    data class DiscoveringServices(
        val device: BleDevice,
    ) : VehicleConnectionState

    data class ConnectedGenericBle(
        val device: BleDevice,
        val serviceCount: Int,
    ) : VehicleConnectionState

    data class ConnectedVerifiedRoadwatch(
        val device: BleDevice,
        val serviceCount: Int,
        val availableCharacteristicCount: Int,
    ) : VehicleConnectionState

    data class ConnectionFailed(
        val device: BleDevice?,
        val reason: String,
    ) : VehicleConnectionState
}

data class BleUiState(
    val isBleSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasRequiredPermissions: Boolean = false,
    val permissionDenied: Boolean = false,
    val isLocationRequiredAndDisabled: Boolean = false,
    val isScanning: Boolean = false,
    val hasScannedOnce: Boolean = false,
    val discoveredDevices: List<BleDevice> = emptyList(),
    val connectionState: VehicleConnectionState = VehicleConnectionState.Disconnected,
    val statusMessage: String? = null,
)

class BleManager(
    context: Context,
) : DefaultLifecycleObserver {

    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter
    private val locationManager: LocationManager? =
        appContext.getSystemService(LocationManager::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(BleUiState())
    val uiState: StateFlow<BleUiState> = _uiState.asStateFlow()

    private val discoveredDevicesMap = LinkedHashMap<String, BleDevice>()
    private var scanTimeoutJob: Job? = null
    private var connectTimeoutJob: Job? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var activeTargetDevice: BleDevice? = null
    private var isReceiverRegistered = false

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(
                        BluetoothAdapter.EXTRA_STATE,
                        BluetoothAdapter.ERROR,
                    )
                    if (state == BluetoothAdapter.STATE_TURNING_OFF ||
                        state == BluetoothAdapter.STATE_OFF
                    ) {
                        handleBluetoothTurnedOff()
                    } else {
                        refreshEnvironmentState()
                    }
                }

                LocationManager.MODE_CHANGED_ACTION -> {
                    refreshEnvironmentState()
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            scope.launch {
                handleScanResult(result)
            }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            scope.launch {
                results.forEach { handleScanResult(it) }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            scope.launch {
                scanTimeoutJob?.cancel()
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        statusMessage = "BLE scan failed (error code $errorCode).",
                    )
                }
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            scope.launch {
                if (gatt !== bluetoothGatt) {
                    safelyCloseGatt(gatt)
                    return@launch
                }

                val target = activeTargetDevice

                if (status == BluetoothGatt.GATT_SUCCESS &&
                    newState == BluetoothProfile.STATE_CONNECTED
                ) {
                    if (target == null) {
                        closeActiveGatt()
                        return@launch
                    }

                    _uiState.update {
                        it.copy(
                            connectionState = VehicleConnectionState.DiscoveringServices(target),
                            statusMessage = "Connected to ${target.displayName}. Discovering GATT services...",
                        )
                    }

                    val discoveryStarted = try {
                        if (hasConnectPermission()) {
                            gatt.discoverServices()
                        } else {
                            false
                        }
                    } catch (_: SecurityException) {
                        false
                    }

                    if (!discoveryStarted) {
                        connectTimeoutJob?.cancel()
                        closeActiveGatt()
                        _uiState.update {
                            it.copy(
                                connectionState = VehicleConnectionState.ConnectionFailed(
                                    device = target,
                                    reason = "Unable to start GATT service discovery.",
                                ),
                                statusMessage = "Failed to start GATT service discovery.",
                            )
                        }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connectTimeoutJob?.cancel()
                    val wasConnecting =
                        _uiState.value.connectionState is VehicleConnectionState.Connecting ||
                            _uiState.value.connectionState is VehicleConnectionState.DiscoveringServices
                    closeActiveGatt()

                    if (status == BluetoothGatt.GATT_SUCCESS && !wasConnecting) {
                        _uiState.update {
                            it.copy(
                                connectionState = VehicleConnectionState.Disconnected,
                                statusMessage = "Disconnected from ${target?.displayName ?: "device"}.",
                            )
                        }
                    } else {
                        val reason = if (status == BluetoothGatt.GATT_SUCCESS) {
                            "Device disconnected before service discovery completed."
                        } else {
                            "GATT connection error (status $status)."
                        }
                        _uiState.update {
                            it.copy(
                                connectionState = VehicleConnectionState.ConnectionFailed(
                                    device = target,
                                    reason = reason,
                                ),
                                statusMessage = reason,
                            )
                        }
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            scope.launch {
                if (gatt !== bluetoothGatt) {
                    safelyCloseGatt(gatt)
                    return@launch
                }

                connectTimeoutJob?.cancel()
                val target = activeTargetDevice ?: return@launch

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    closeActiveGatt()
                    val reason = "GATT service discovery failed (status $status)."
                    _uiState.update {
                        it.copy(
                            connectionState = VehicleConnectionState.ConnectionFailed(
                                device = target,
                                reason = reason,
                            ),
                            statusMessage = reason,
                        )
                    }
                    return@launch
                }

                val services = gatt.services.orEmpty()
                val roadwatchService = gatt.getService(GattConstants.SERVICE_UUID)

                if (roadwatchService != null) {
                    val availableCharacteristics = GattConstants.EXPECTED_CHARACTERISTIC_UUIDS.count { uuid ->
                        roadwatchService.getCharacteristic(uuid) != null
                    }
                    _uiState.update {
                        it.copy(
                            connectionState = VehicleConnectionState.ConnectedVerifiedRoadwatch(
                                device = target,
                                serviceCount = services.size,
                                availableCharacteristicCount = availableCharacteristics,
                            ),
                            statusMessage = "ROADWATCH vehicle verified (${services.size} GATT service(s), $availableCharacteristics/4 telemetry characteristics).",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            connectionState = VehicleConnectionState.ConnectedGenericBle(
                                device = target,
                                serviceCount = services.size,
                            ),
                            statusMessage = "Connected to generic BLE device (${services.size} service(s)). ROADWATCH service (${GattConstants.SERVICE_UUID_STRING}) not found.",
                        )
                    }
                }
            }
        }
    }

    init {
        refreshEnvironmentState()
    }

    override fun onStart(owner: LifecycleOwner) {
        registerSystemReceiver()
        refreshEnvironmentState()
    }

    override fun onResume(owner: LifecycleOwner) {
        refreshEnvironmentState()
    }

    override fun onStop(owner: LifecycleOwner) {
        stopScan()
        unregisterSystemReceiver()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        release()
    }

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasRequiredPermissions(): Boolean {
        val runtimeGranted = requiredPermissions().all { permission ->
            ContextCompat.checkSelfPermission(appContext, permission) ==
                PackageManager.PERMISSION_GRANTED
        }
        if (!runtimeGranted) return false

        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.BLUETOOTH_ADMIN,
                ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun onPermissionResult(results: Map<String, Boolean>) {
        val granted = hasRequiredPermissions()
        refreshEnvironmentState()
        if (!granted || results.values.any { !it }) {
            _uiState.update {
                it.copy(
                    permissionDenied = true,
                    statusMessage = "Bluetooth permission was denied. Grant permissions to scan and connect.",
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    permissionDenied = false,
                    statusMessage = null,
                )
            }
        }
    }

    fun onBluetoothEnableResult(enabled: Boolean) {
        refreshEnvironmentState()
        if (!enabled) {
            _uiState.update {
                it.copy(
                    statusMessage = "Bluetooth remained disabled. Enable Bluetooth to scan for vehicles.",
                )
            }
        } else {
            _uiState.update {
                it.copy(statusMessage = "Bluetooth enabled. Ready to scan.")
            }
        }
    }

    fun refreshEnvironmentState() {
        val bleFeaturePresent =
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val adapter = bluetoothAdapter
        val bleSupported = bleFeaturePresent && adapter != null
        val bluetoothEnabled = adapter?.isEnabled == true
        val permissionsGranted = hasRequiredPermissions()
        val locationNeededAndOff = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val manager = locationManager
            manager != null && !LocationManagerCompat.isLocationEnabled(manager)
        } else {
            false
        }

        _uiState.update { current ->
            current.copy(
                isBleSupported = bleSupported,
                isBluetoothEnabled = bluetoothEnabled,
                hasRequiredPermissions = permissionsGranted,
                permissionDenied = if (permissionsGranted) false else current.permissionDenied,
                isLocationRequiredAndDisabled = locationNeededAndOff,
            )
        }
    }

    fun startScan(clearExisting: Boolean = false) {
        refreshEnvironmentState()
        val snapshot = _uiState.value

        if (!snapshot.isBleSupported) {
            _uiState.update {
                it.copy(statusMessage = "Bluetooth Low Energy (BLE) is not supported on this device.")
            }
            return
        }

        if (!snapshot.hasRequiredPermissions) {
            _uiState.update {
                it.copy(
                    permissionDenied = true,
                    statusMessage = "Required Bluetooth permissions have not been granted.",
                )
            }
            return
        }

        if (!snapshot.isBluetoothEnabled) {
            _uiState.update {
                it.copy(statusMessage = "Bluetooth is disabled. Enable Bluetooth to scan for devices.")
            }
            return
        }

        if (snapshot.isScanning) {
            if (!clearExisting) return
            stopScan(silent = true)
        }

        if (clearExisting) {
            discoveredDevicesMap.clear()
            _uiState.update { it.copy(discoveredDevices = emptyList()) }
        }

        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            _uiState.update {
                it.copy(statusMessage = "BLE scanner is unavailable right now.")
            }
            return
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (_: SecurityException) {
            _uiState.update {
                it.copy(
                    isScanning = false,
                    permissionDenied = true,
                    statusMessage = "Missing Bluetooth scan permission.",
                )
            }
            return
        } catch (e: IllegalStateException) {
            _uiState.update {
                it.copy(
                    isScanning = false,
                    statusMessage = e.message ?: "Unable to start BLE scan.",
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isScanning = true,
                hasScannedOnce = true,
                statusMessage = "Scanning for nearby BLE devices...",
            )
        }

        scanTimeoutJob?.cancel()
        scanTimeoutJob = scope.launch {
            delay(GattConstants.SCAN_TIMEOUT_MS.milliseconds)
            stopScan(timeoutReached = true)
        }
    }

    fun rescan() {
        startScan(clearExisting = true)
    }

    fun stopScan(
        timeoutReached: Boolean = false,
        silent: Boolean = false,
    ) {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null

        if (!_uiState.value.isScanning) return

        try {
            if (hasScanPermission()) {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
            }
        } catch (_: SecurityException) {
            // Ignored: permission may have been revoked externally
        } catch (_: IllegalStateException) {
            // Ignored: Bluetooth adapter may already be off
        }

        val count = discoveredDevicesMap.size
        val message = when {
            silent -> _uiState.value.statusMessage
            timeoutReached && count == 0 -> "Scan finished: no nearby BLE devices found."
            timeoutReached -> "Scan finished: $count BLE device(s) discovered."
            else -> "Scan stopped ($count device(s) listed)."
        }

        _uiState.update {
            it.copy(
                isScanning = false,
                statusMessage = message,
            )
        }
    }

    fun connect(device: BleDevice) {
        refreshEnvironmentState()
        val snapshot = _uiState.value

        if (!snapshot.isBleSupported || !snapshot.isBluetoothEnabled) {
            _uiState.update {
                it.copy(statusMessage = "Bluetooth must be enabled before connecting.")
            }
            return
        }

        if (!snapshot.hasRequiredPermissions) {
            _uiState.update {
                it.copy(
                    permissionDenied = true,
                    statusMessage = "Bluetooth permission is required to connect.",
                )
            }
            return
        }

        if (snapshot.isScanning) {
            stopScan(silent = true)
        }

        closeActiveGatt()

        val remoteDevice: BluetoothDevice = try {
            bluetoothAdapter?.getRemoteDevice(device.address)
        } catch (_: IllegalArgumentException) {
            null
        } ?: run {
            _uiState.update {
                it.copy(
                    connectionState = VehicleConnectionState.ConnectionFailed(
                        device = device,
                        reason = "Invalid Bluetooth address.",
                    ),
                    statusMessage = "Invalid Bluetooth device address.",
                )
            }
            return
        }

        activeTargetDevice = device
        _uiState.update {
            it.copy(
                connectionState = VehicleConnectionState.Connecting(device),
                statusMessage = "Connecting to ${device.displayName}...",
            )
        }

        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(GattConstants.CONNECT_TIMEOUT_MS.milliseconds)
            val current = _uiState.value.connectionState
            if (current is VehicleConnectionState.Connecting ||
                current is VehicleConnectionState.DiscoveringServices
            ) {
                closeActiveGatt()
                _uiState.update {
                    it.copy(
                        connectionState = VehicleConnectionState.ConnectionFailed(
                            device = device,
                            reason = "Connection timed out.",
                        ),
                        statusMessage = "Connection to ${device.displayName} timed out.",
                    )
                }
            }
        }

        try {
            @Suppress("DEPRECATION")
            bluetoothGatt = remoteDevice.connectGatt(
                appContext,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE,
            )
        } catch (_: SecurityException) {
            connectTimeoutJob?.cancel()
            activeTargetDevice = null
            _uiState.update {
                it.copy(
                    permissionDenied = true,
                    connectionState = VehicleConnectionState.Disconnected,
                    statusMessage = "Bluetooth connect permission denied.",
                )
            }
        }
    }

    fun disconnect() {
        connectTimeoutJob?.cancel()
        val previousName = activeTargetDevice?.displayName
        closeActiveGatt()
        _uiState.update {
            it.copy(
                connectionState = VehicleConnectionState.Disconnected,
                statusMessage = if (previousName != null) {
                    "Disconnected from $previousName."
                } else {
                    "Vehicle disconnected."
                },
            )
        }
    }

    fun release() {
        stopScan(silent = true)
        connectTimeoutJob?.cancel()
        closeActiveGatt()
        unregisterSystemReceiver()
        scope.cancel()
    }

    private fun handleScanResult(result: ScanResult) {
        val address = result.device?.address ?: return
        val advertisedName = safeReadDeviceName(result)
        val existing = discoveredDevicesMap[address]
        val resolvedName = advertisedName ?: existing?.name

        discoveredDevicesMap[address] = BleDevice(
            name = resolvedName,
            address = address,
            rssi = result.rssi,
            lastSeenMillis = System.currentTimeMillis(),
        )

        _uiState.update {
            it.copy(discoveredDevices = discoveredDevicesMap.values.toList())
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeReadDeviceName(result: ScanResult): String? {
        val scanRecordName = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
        if (scanRecordName != null) return scanRecordName

        return try {
            if (hasConnectPermission()) {
                result.device?.name?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: SecurityException) {
            null
        }
    }

    private fun handleBluetoothTurnedOff() {
        stopScan(silent = true)
        connectTimeoutJob?.cancel()
        closeActiveGatt()
        discoveredDevicesMap.clear()
        refreshEnvironmentState()
        _uiState.update {
            it.copy(
                isBluetoothEnabled = false,
                isScanning = false,
                discoveredDevices = emptyList(),
                connectionState = VehicleConnectionState.Disconnected,
                statusMessage = "Bluetooth was turned off.",
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeActiveGatt() {
        val gatt = bluetoothGatt
        bluetoothGatt = null
        activeTargetDevice = null
        if (gatt != null) {
            try {
                if (hasConnectPermission()) {
                    gatt.disconnect()
                }
            } catch (_: SecurityException) {
                // Ignore if permission was revoked
            } catch (_: Exception) {
                // Ignore teardown errors
            }
            safelyCloseGatt(gatt)
        }
    }

    @SuppressLint("MissingPermission")
    private fun safelyCloseGatt(gatt: BluetoothGatt) {
        try {
            if (hasConnectPermission()) {
                gatt.close()
            }
        } catch (_: SecurityException) {
            // Ignore if permission was revoked
        } catch (_: Exception) {
            // Ignore teardown errors
        }
    }

    private fun hasScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_SCAN,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            hasRequiredPermissions()
        }

    private fun hasConnectPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH,
            ) == PackageManager.PERMISSION_GRANTED
        }

    private fun registerSystemReceiver() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                addAction(LocationManager.MODE_CHANGED_ACTION)
            }
        }
        ContextCompat.registerReceiver(
            appContext,
            systemStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        isReceiverRegistered = true
    }

    private fun unregisterSystemReceiver() {
        if (!isReceiverRegistered) return
        try {
            appContext.unregisterReceiver(systemStateReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        isReceiverRegistered = false
    }
}
