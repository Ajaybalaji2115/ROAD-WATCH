package com.roadwatch.cockpit.bluetooth

/**
 * Represents a real nearby Bluetooth Low Energy device discovered during scanning.
 */
data class BleDevice(
    val name: String?,
    val address: String,
    val rssi: Int,
    val lastSeenMillis: Long = System.currentTimeMillis(),
) {
    val displayName: String
        get() = name?.takeIf { it.isNotBlank() } ?: "Unnamed BLE Device"

    val signalStrengthLabel: String
        get() = when {
            rssi >= -60 -> "Strong"
            rssi >= -75 -> "Good"
            rssi >= -88 -> "Fair"
            else -> "Weak"
        }
}
