package com.roadwatch.cockpit.search

/**
 * Represents a real destination returned by the geocoding provider (Nominatim / OpenStreetMap).
 */
data class Destination(
    val id: String,
    val title: String,
    val fullAddress: String,
    val latitude: Double,
    val longitude: Double,
    val categoryLabel: String? = null,
)
