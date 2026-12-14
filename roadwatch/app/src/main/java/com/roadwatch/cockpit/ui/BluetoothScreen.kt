package com.roadwatch.cockpit.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.bluetooth.BleDevice
import com.roadwatch.cockpit.bluetooth.BleUiState
import com.roadwatch.cockpit.bluetooth.GattConstants
import com.roadwatch.cockpit.bluetooth.VehicleConnectionState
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

private enum class PendingBleAction {
    NONE,
    ENABLE_ONLY,
    SCAN,
}

@Composable
fun BluetoothScreen(
    uiState: BleUiState,
    requiredPermissions: Array<String>,
    onBackClick: () -> Unit,
    onDemoModeClick: () -> Unit,
    onStartScan: () -> Unit,
    onRescan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (BleDevice) -> Unit,
    onDisconnectDevice: () -> Unit,
    onPermissionResult: (Map<String, Boolean>) -> Unit,
    onBluetoothEnableResult: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pendingAction by remember { mutableStateOf(PendingBleAction.NONE) }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val enabled = result.resultCode == Activity.RESULT_OK
        onBluetoothEnableResult(enabled)
        if (enabled && pendingAction == PendingBleAction.SCAN) {
            onStartScan()
        }
        pendingAction = PendingBleAction.NONE
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        onPermissionResult(results)
        val allGranted = results.isNotEmpty() && results.values.all { it }
        if (allGranted) {
            when (pendingAction) {
                PendingBleAction.SCAN -> {
                    if (uiState.isBluetoothEnabled) {
                        pendingAction = PendingBleAction.NONE
                        onStartScan()
                    } else {
                        launchEnableBluetoothDialog(enableBluetoothLauncher)
                    }
                }

                PendingBleAction.ENABLE_ONLY -> {
                    if (!uiState.isBluetoothEnabled) {
                        launchEnableBluetoothDialog(enableBluetoothLauncher)
                    } else {
                        pendingAction = PendingBleAction.NONE
                    }
                }

                PendingBleAction.NONE -> Unit
            }
        } else {
            pendingAction = PendingBleAction.NONE
        }
    }

    val handleScanOrRescan: (Boolean) -> Unit = { isRescan ->
        when {
            !uiState.isBleSupported -> Unit
            !uiState.hasRequiredPermissions -> {
                pendingAction = PendingBleAction.SCAN
                permissionLauncher.launch(requiredPermissions)
            }
            !uiState.isBluetoothEnabled -> {
                pendingAction = PendingBleAction.SCAN
                launchEnableBluetoothDialog(enableBluetoothLauncher)
            }
            isRescan -> onRescan()
            else -> onStartScan()
        }
    }

    val handleEnableBluetooth: () -> Unit = {
        if (!uiState.hasRequiredPermissions) {
            pendingAction = PendingBleAction.ENABLE_ONLY
            permissionLauncher.launch(requiredPermissions)
        } else {
            pendingAction = PendingBleAction.ENABLE_ONLY
            launchEnableBluetoothDialog(enableBluetoothLauncher)
        }
    }

    BluetoothScreenContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onDemoModeClick = onDemoModeClick,
        onScanClick = { handleScanOrRescan(false) },
        onRescanClick = { handleScanOrRescan(true) },
        onStopScanClick = onStopScan,
        onRequestPermissionsClick = {
            pendingAction = PendingBleAction.NONE
            permissionLauncher.launch(requiredPermissions)
        },
        onOpenAppSettingsClick = { openAppSettings(context) },
        onEnableBluetoothClick = handleEnableBluetooth,
        onOpenLocationSettingsClick = { openLocationSettings(context) },
        onConnectDevice = onConnectDevice,
        onDisconnectDevice = onDisconnectDevice,
        modifier = modifier,
    )
}

@Composable
private fun BluetoothScreenContent(
    uiState: BleUiState,
    onBackClick: () -> Unit,
    onDemoModeClick: () -> Unit,
    onScanClick: () -> Unit,
    onRescanClick: () -> Unit,
    onStopScanClick: () -> Unit,
    onRequestPermissionsClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onEnableBluetoothClick: () -> Unit,
    onOpenLocationSettingsClick: () -> Unit,
    onConnectDevice: (BleDevice) -> Unit,
    onDisconnectDevice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isConnected = uiState.connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch ||
        uiState.connectionState is VehicleConnectionState.ConnectedGenericBle
    val isBusyConnecting = uiState.connectionState is VehicleConnectionState.Connecting ||
        uiState.connectionState is VehicleConnectionState.DiscoveringServices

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
            TopBar(
                onBackClick = onBackClick,
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    BluetoothHeroCard(
                        uiState = uiState,
                        onDisconnectClick = onDisconnectDevice,
                    )
                }

                if (!uiState.isBleSupported) {
                    item {
                        WarningBannerCard(
                            title = "BLE Not Supported",
                            message = "This smartphone does not report Bluetooth Low Energy (BLE) hardware support. You can still explore the app using Demo Mode.",
                            primaryActionLabel = null,
                            onPrimaryAction = null,
                        )
                    }
                } else {
                    if (!uiState.hasRequiredPermissions) {
                        item {
                            val title = if (uiState.permissionDenied) {
                                "Bluetooth Permissions Denied"
                            } else {
                                "Bluetooth Permissions Required"
                            }
                            WarningBannerCard(
                                title = title,
                                message = "Grant Bluetooth scan & connect permissions (or Location permission on Android 11 and older) to discover nearby BLE devices.",
                                primaryActionLabel = "Grant Permissions",
                                onPrimaryAction = onRequestPermissionsClick,
                                secondaryActionLabel = if (uiState.permissionDenied) {
                                    "App Settings"
                                } else {
                                    null
                                },
                                onSecondaryAction = if (uiState.permissionDenied) {
                                    onOpenAppSettingsClick
                                } else {
                                    null
                                },
                            )
                        }
                    }

                    if (!uiState.isBluetoothEnabled) {
                        item {
                            WarningBannerCard(
                                title = "Bluetooth Is Disabled",
                                message = "Turn on Bluetooth on your smartphone to scan for nearby BLE devices and connect to the ESP32-S3 vehicle module.",
                                primaryActionLabel = "Enable Bluetooth",
                                onPrimaryAction = onEnableBluetoothClick,
                            )
                        }
                    }

                    if (uiState.isLocationRequiredAndDisabled) {
                        item {
                            WarningBannerCard(
                                title = "Location Services Off",
                                message = "Android 11 and older require system Location services to be enabled for BLE scanning to return nearby devices.",
                                primaryActionLabel = "Location Settings",
                                onPrimaryAction = onOpenLocationSettingsClick,
                            )
                        }
                    }
                }

                item {
                    ScanControlsCard(
                        uiState = uiState,
                        onScanClick = onScanClick,
                        onRescanClick = onRescanClick,
                        onStopScanClick = onStopScanClick,
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "AVAILABLE BLE DEVICES",
                            color = CockpitTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = "${uiState.discoveredDevices.size} found",
                            color = CockpitCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (uiState.discoveredDevices.isEmpty()) {
                    item {
                        EmptyDevicesCard(
                            isScanning = uiState.isScanning,
                            hasScannedOnce = uiState.hasScannedOnce,
                            canScan = uiState.isBleSupported &&
                                uiState.isBluetoothEnabled &&
                                uiState.hasRequiredPermissions,
                        )
                    }
                } else {
                    items(
                        items = uiState.discoveredDevices,
                        key = { it.address },
                    ) { device ->
                        BleDeviceItemCard(
                            device = device,
                            connectionState = uiState.connectionState,
                            disableConnectButtons = isBusyConnecting,
                            onConnectClick = { onConnectDevice(device) },
                            onDisconnectClick = onDisconnectDevice,
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    DemoModeFooterCard(
                        isConnected = isConnected,
                        onDemoModeClick = onDemoModeClick,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        OutlinedButton(
            onClick = onBackClick,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CockpitBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CockpitNavySurface,
                contentColor = CockpitCyan,
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 42.dp),
        ) {
            Text(
                text = "← Back",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "Connect Vehicle",
                color = CockpitTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "BLE GATT • ESP32-S3",
                color = CockpitCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
            )
        }
    }
}

@Composable
private fun BluetoothHeroCard(
    uiState: BleUiState,
    onDisconnectClick: () -> Unit,
) {
    val connectionState = uiState.connectionState
    val statusColor = when (connectionState) {
        is VehicleConnectionState.ConnectedVerifiedRoadwatch -> CockpitGreen
        is VehicleConnectionState.Connecting,
        is VehicleConnectionState.DiscoveringServices,
        -> CockpitCyan
        is VehicleConnectionState.ConnectedGenericBle,
        is VehicleConnectionState.ConnectionFailed,
        is VehicleConnectionState.Disconnected,
        -> CockpitAmber
    }

    val connectionHeadline = when (connectionState) {
        is VehicleConnectionState.Disconnected -> "Vehicle Disconnected"
        is VehicleConnectionState.Connecting -> "Connecting to ${connectionState.device.displayName}..."
        is VehicleConnectionState.DiscoveringServices -> "Discovering GATT Services..."
        is VehicleConnectionState.ConnectedGenericBle -> "Generic BLE Connected (Not ROADWATCH)"
        is VehicleConnectionState.ConnectedVerifiedRoadwatch -> "ROADWATCH Vehicle Connected"
        is VehicleConnectionState.ConnectionFailed -> "Connection Failed"
    }

    val connectionSubtitle = when (connectionState) {
        is VehicleConnectionState.Disconnected ->
            "Select a nearby BLE device below or scan to search for the ESP32-S3 module."
        is VehicleConnectionState.Connecting ->
            "Opening BLE GATT link to ${connectionState.device.address}..."
        is VehicleConnectionState.DiscoveringServices ->
            "Verifying ROADWATCH service UUID (${GattConstants.SERVICE_UUID_STRING})..."
        is VehicleConnectionState.ConnectedGenericBle ->
            "Connected to ${connectionState.device.displayName} (${connectionState.serviceCount} service(s)), but ROADWATCH service UUID was not found."
        is VehicleConnectionState.ConnectedVerifiedRoadwatch ->
            "Verified ${connectionState.device.displayName} (${connectionState.availableCharacteristicCount}/4 ROADWATCH characteristics ready)."
        is VehicleConnectionState.ConnectionFailed ->
            connectionState.reason
    }

    val showDisconnect = connectionState is VehicleConnectionState.ConnectedGenericBle ||
        connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavySurface, RoundedCornerShape(18.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(18.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AutomotiveBluetoothEmblem(
            isScanning = uiState.isScanning,
            isBluetoothEnabled = uiState.isBluetoothEnabled,
            connectionState = connectionState,
            modifier = Modifier.size(96.dp),
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                label = when {
                    !uiState.isBleSupported -> "BLE: Unsupported"
                    uiState.isBluetoothEnabled -> "Bluetooth: Enabled"
                    else -> "Bluetooth: Disabled"
                },
                accentColor = if (uiState.isBleSupported && uiState.isBluetoothEnabled) {
                    CockpitCyan
                } else {
                    CockpitAmber
                },
            )
            StatusPill(
                label = "Protocol: BLE GATT",
                accentColor = CockpitCyan,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = connectionHeadline,
                color = statusColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = connectionSubtitle,
            color = CockpitTextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )

        if (showDisconnect) {
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = onDisconnectClick,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, CockpitAmber),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CockpitNavyElevated,
                    contentColor = CockpitAmber,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Disconnect Vehicle",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    accentColor: Color,
) {
    Surface(
        color = accentColor.copy(alpha = 0.12f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
    ) {
        Text(
            text = label,
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun WarningBannerCard(
    title: String,
    message: String,
    primaryActionLabel: String?,
    onPrimaryAction: (() -> Unit)?,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitAmber.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .border(1.dp, CockpitAmber.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        Text(
            text = title,
            color = CockpitAmber,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            color = CockpitTextPrimary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        if (primaryActionLabel != null && onPrimaryAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onPrimaryAction,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitAmber,
                        contentColor = CockpitNavy,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    Text(
                        text = primaryActionLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = onSecondaryAction,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CockpitAmber),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = CockpitAmber,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = secondaryActionLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanControlsCard(
    uiState: BleUiState,
    onScanClick: () -> Unit,
    onRescanClick: () -> Unit,
    onStopScanClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavySurface, RoundedCornerShape(16.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (uiState.isScanning) {
                OutlinedButton(
                    onClick = onStopScanClick,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, CockpitAmber),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CockpitNavyElevated,
                        contentColor = CockpitAmber,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text(
                        text = "Stop Scan",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Button(
                    onClick = onScanClick,
                    enabled = uiState.isBleSupported,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitCyan,
                        contentColor = CockpitNavy,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                ) {
                    Text(
                        text = "Scan for Devices",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (uiState.hasScannedOnce) {
                    OutlinedButton(
                        onClick = onRescanClick,
                        enabled = uiState.isBleSupported,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, CockpitCyan),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CockpitNavyElevated,
                            contentColor = CockpitCyan,
                        ),
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) {
                        Text(
                            text = "Rescan",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = uiState.isScanning) {
            Column(modifier = Modifier.padding(top = 14.dp)) {
                LinearProgressIndicator(
                    color = CockpitCyan,
                    trackColor = CockpitNavyElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Scanning nearby BLE devices (10s timeout)...",
                    color = CockpitCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        val statusMessage = uiState.statusMessage
        if (!uiState.isScanning && !statusMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = statusMessage,
                color = CockpitTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun EmptyDevicesCard(
    isScanning: Boolean,
    hasScannedOnce: Boolean,
    canScan: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavySurface, RoundedCornerShape(16.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = when {
                isScanning -> "Listening for BLE Advertisements..."
                !hasScannedOnce && canScan -> "Ready to Scan"
                !hasScannedOnce -> "Scan Unavailable Until Ready"
                else -> "No BLE Devices Found"
            },
            color = CockpitTextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                isScanning -> "Nearby Bluetooth Low Energy devices will appear here automatically as they are discovered."
                !hasScannedOnce -> "Tap \"Scan for Devices\" to discover nearby Bluetooth Low Energy peripherals (such as ESP32-S3, wearables, or audio devices)."
                else -> "No nearby BLE devices responded during the scan. Make sure the target device is powered on and advertising, then tap Rescan."
            },
            color = CockpitTextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BleDeviceItemCard(
    device: BleDevice,
    connectionState: VehicleConnectionState,
    disableConnectButtons: Boolean,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
) {
    val isThisConnecting = (connectionState as? VehicleConnectionState.Connecting)
        ?.device?.address == device.address ||
        (connectionState as? VehicleConnectionState.DiscoveringServices)
            ?.device?.address == device.address

    val isThisVerifiedConnected = (connectionState as? VehicleConnectionState.ConnectedVerifiedRoadwatch)
        ?.device?.address == device.address

    val isThisGenericConnected = (connectionState as? VehicleConnectionState.ConnectedGenericBle)
        ?.device?.address == device.address

    val isThisConnected = isThisVerifiedConnected || isThisGenericConnected

    val borderColor = when {
        isThisVerifiedConnected -> CockpitGreen
        isThisGenericConnected -> CockpitAmber
        isThisConnecting -> CockpitCyan
        else -> CockpitBorder
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavySurface, RoundedCornerShape(14.dp))
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = device.displayName,
                color = CockpitTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "MAC: ${device.address}",
                color = CockpitTextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RssiSignalBars(rssi = device.rssi)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "RSSI: ${device.rssi} dBm (${device.signalStrengthLabel})",
                    color = CockpitTextMuted,
                    fontSize = 12.sp,
                )
            }
        }

        when {
            isThisConnected -> {
                OutlinedButton(
                    onClick = onDisconnectClick,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isThisVerifiedConnected) CockpitGreen else CockpitAmber),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (isThisVerifiedConnected) CockpitGreen else CockpitAmber,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 42.dp),
                ) {
                    Text(
                        text = "Disconnect",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            isThisConnecting -> {
                OutlinedButton(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 42.dp),
                ) {
                    Text(
                        text = "Connecting...",
                        color = CockpitCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            else -> {
                Button(
                    onClick = onConnectClick,
                    enabled = !disableConnectButtons,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitCyan,
                        contentColor = CockpitNavy,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 42.dp),
                ) {
                    Text(
                        text = "Connect",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun RssiSignalBars(rssi: Int) {
    val activeBars = when {
        rssi >= -60 -> 4
        rssi >= -72 -> 3
        rssi >= -85 -> 2
        else -> 1
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (bar in 1..4) {
            val isActive = bar <= activeBars
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((4 + bar * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (isActive) CockpitCyan else CockpitBorder),
            )
        }
    }
}

@Composable
private fun DemoModeFooterCard(
    isConnected: Boolean,
    onDemoModeClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavySurface, RoundedCornerShape(16.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (isConnected) {
                "Hardware Unavailable? You can also preview Demo Mode."
            } else {
                "ESP32-S3 hardware not nearby?"
            },
            color = CockpitTextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onDemoModeClick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.5.dp, CockpitCyan),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CockpitNavyElevated,
                contentColor = CockpitCyan,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp),
        ) {
            Text(
                text = if (isConnected) "Open Navigation Home" else "Continue in Demo Mode",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AutomotiveBluetoothEmblem(
    isScanning: Boolean,
    isBluetoothEnabled: Boolean,
    connectionState: VehicleConnectionState,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "BlePulseTransition")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "BlePulseScale",
    )

    val emblemColor = when {
        connectionState is VehicleConnectionState.ConnectedVerifiedRoadwatch -> CockpitGreen
        !isBluetoothEnabled ||
            connectionState is VehicleConnectionState.ConnectedGenericBle ||
            connectionState is VehicleConnectionState.ConnectionFailed -> CockpitAmber
        else -> CockpitCyan
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)

        // Pulsing radar ring while actively scanning
        if (isScanning) {
            val pulseRadius = w * (0.34f + 0.15f * pulseProgress)
            drawCircle(
                color = CockpitCyan.copy(alpha = (1f - pulseProgress) * 0.55f),
                radius = pulseRadius,
                center = center,
                style = Stroke(width = w * 0.025f),
            )
        }

        // Outer automotive HUD dial ring
        drawCircle(
            color = emblemColor.copy(alpha = 0.14f),
            radius = w * 0.42f,
            center = center,
        )
        drawCircle(
            color = emblemColor.copy(alpha = 0.45f),
            radius = w * 0.42f,
            center = center,
            style = Stroke(width = w * 0.022f),
        )
        drawArc(
            color = emblemColor,
            startAngle = -60f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            style = Stroke(width = w * 0.032f, cap = StrokeCap.Round),
        )
        drawArc(
            color = emblemColor,
            startAngle = 120f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            style = Stroke(width = w * 0.032f, cap = StrokeCap.Round),
        )

        // Crisp geometric Bluetooth symbol
        val btPath = Path().apply {
            moveTo(w * 0.40f, h * 0.36f)
            lineTo(w * 0.61f, h * 0.58f)
            lineTo(w * 0.50f, h * 0.69f)
            lineTo(w * 0.50f, h * 0.31f)
            lineTo(w * 0.61f, h * 0.42f)
            lineTo(w * 0.40f, h * 0.64f)
        }
        drawPath(
            path = btPath,
            color = emblemColor,
            style = Stroke(
                width = w * 0.055f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

private fun launchEnableBluetoothDialog(
    launcher: androidx.activity.result.ActivityResultLauncher<Intent>,
) {
    try {
        launcher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    } catch (_: SecurityException) {
        // Ignored if permission was revoked concurrently
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    context.startActivity(intent)
}

private fun openLocationSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun BluetoothScreenPreview() {
    ROADWATCH20Theme {
        BluetoothScreenContent(
            uiState = BleUiState(
                isBleSupported = true,
                isBluetoothEnabled = true,
                hasRequiredPermissions = true,
                isScanning = false,
                hasScannedOnce = true,
                discoveredDevices = listOf(
                    BleDevice(name = "ESP32-S3-Test", address = "AA:BB:CC:11:22:33", rssi = -56),
                    BleDevice(name = null, address = "DE:AD:BE:EF:00:01", rssi = -79),
                ),
                connectionState = VehicleConnectionState.Disconnected,
                statusMessage = "Scan finished: 2 BLE device(s) discovered.",
            ),
            onBackClick = {},
            onDemoModeClick = {},
            onScanClick = {},
            onRescanClick = {},
            onStopScanClick = {},
            onRequestPermissionsClick = {},
            onOpenAppSettingsClick = {},
            onEnableBluetoothClick = {},
            onOpenLocationSettingsClick = {},
            onConnectDevice = {},
            onDisconnectDevice = {},
        )
    }
}
