package com.roadwatch.cockpit.search

enum class SearchStatus {
    IDLE,
    SEARCHING,
    RESULTS,
    EMPTY,
    ERROR,
}

data class SearchUiState(
    val query: String = "",
    val status: SearchStatus = SearchStatus.IDLE,
    val results: List<Destination> = emptyList(),
    val selectedDestination: Destination? = null,
    val errorMessage: String? = null,
    val isFromCache: Boolean = false,
)
