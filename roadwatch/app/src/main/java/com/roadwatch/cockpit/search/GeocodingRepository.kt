package com.roadwatch.cockpit.search

import android.content.Context
import android.os.SystemClock
import com.roadwatch.cockpit.map.MapConfig
import kotlinx.coroutines.CancellationException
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

class GeocodingRepository(
    context: Context,
    private val service: GeocodingService = GeocodingService(),
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private data class CachedEntry(
        val results: List<Destination>,
        val cachedAtElapsedMs: Long,
    )

    private val searchCache = object : LinkedHashMap<String, CachedEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    private var activeSearchJob: Job? = null
    private var activeSearchToken: Long = 0L

    fun onQueryChanged(newQuery: String) {
        // Explicit search only — do not trigger network requests on keystrokes
        _uiState.update { current ->
            if (newQuery.isBlank() && current.status != SearchStatus.IDLE) {
                activeSearchJob?.cancel()
                activeSearchToken++
                current.copy(
                    query = newQuery,
                    status = SearchStatus.IDLE,
                    results = emptyList(),
                    errorMessage = null,
                    isFromCache = false,
                )
            } else {
                current.copy(query = newQuery)
            }
        }
    }

    fun clearQuery() {
        activeSearchJob?.cancel()
        activeSearchToken++
        _uiState.update {
            it.copy(
                query = "",
                status = SearchStatus.IDLE,
                results = emptyList(),
                errorMessage = null,
                isFromCache = false,
            )
        }
    }

    fun submitSearch(explicitQuery: String = _uiState.value.query) {
        val trimmedQuery = explicitQuery.trim()
        if (trimmedQuery.isEmpty()) {
            activeSearchJob?.cancel()
            activeSearchToken++
            _uiState.update {
                it.copy(
                    query = explicitQuery,
                    status = SearchStatus.ERROR,
                    results = emptyList(),
                    errorMessage = "Please enter a city, street, station, hospital, or landmark to search.",
                    isFromCache = false,
                )
            }
            return
        }

        val normalizedKey = trimmedQuery.lowercase(Locale.US)
        val cached = getValidCachedResults(normalizedKey)
        if (cached != null) {
            activeSearchJob?.cancel()
            activeSearchToken++
            _uiState.update {
                it.copy(
                    query = trimmedQuery,
                    status = if (cached.isEmpty()) SearchStatus.EMPTY else SearchStatus.RESULTS,
                    results = cached,
                    errorMessage = null,
                    isFromCache = true,
                )
            }
            return
        }

        if (!MapConfig.isNetworkAvailable(appContext)) {
            activeSearchJob?.cancel()
            activeSearchToken++
            _uiState.update {
                it.copy(
                    query = trimmedQuery,
                    status = SearchStatus.ERROR,
                    results = emptyList(),
                    errorMessage = "No internet connection. Connect to Wi-Fi or mobile data to search.",
                    isFromCache = false,
                )
            }
            return
        }

        activeSearchJob?.cancel()
        val requestToken = ++activeSearchToken

        _uiState.update {
            it.copy(
                query = trimmedQuery,
                status = SearchStatus.SEARCHING,
                errorMessage = null,
                isFromCache = false,
            )
        }

        activeSearchJob = scope.launch {
            try {
                val results = service.search(trimmedQuery)
                if (requestToken != activeSearchToken) return@launch

                searchCache[normalizedKey] = CachedEntry(
                    results = results,
                    cachedAtElapsedMs = SystemClock.elapsedRealtime(),
                )

                _uiState.update {
                    it.copy(
                        status = if (results.isEmpty()) SearchStatus.EMPTY else SearchStatus.RESULTS,
                        results = results,
                        errorMessage = null,
                        isFromCache = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: GeocodingException) {
                if (requestToken != activeSearchToken) return@launch
                _uiState.update {
                    it.copy(
                        status = SearchStatus.ERROR,
                        results = emptyList(),
                        errorMessage = e.message ?: "Unable to complete destination search.",
                        isFromCache = false,
                    )
                }
            } catch (_: Exception) {
                if (requestToken != activeSearchToken) return@launch
                _uiState.update {
                    it.copy(
                        status = SearchStatus.ERROR,
                        results = emptyList(),
                        errorMessage = "Unexpected error while searching. Please try again.",
                        isFromCache = false,
                    )
                }
            }
        }
    }

    fun selectDestination(destination: Destination) {
        _uiState.update {
            it.copy(selectedDestination = destination)
        }
    }

    fun clearSelectedDestination() {
        _uiState.update {
            it.copy(selectedDestination = null)
        }
    }

    fun release() {
        activeSearchJob?.cancel()
        scope.cancel()
    }

    private fun getValidCachedResults(normalizedKey: String): List<Destination>? {
        val entry = searchCache[normalizedKey] ?: return null
        val ageMs = SystemClock.elapsedRealtime() - entry.cachedAtElapsedMs
        return if (ageMs <= CACHE_TTL_MS) {
            entry.results
        } else {
            searchCache.remove(normalizedKey)
            null
        }
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 50
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
    }
}
