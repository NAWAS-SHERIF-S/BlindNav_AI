package com.blindnavai.app.location

import android.content.Context
import com.blindnavai.app.BuildConfig
import com.blindnavai.app.data.local.db.SavedWaypointEntity
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.RectangularBounds
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed class DestinationSearchOutcome {
    data class Success(val results: List<PlaceSearchResult>) : DestinationSearchOutcome()
    data class OfflineSavedOnly(val savedMatches: List<PlaceSearchResult>) : DestinationSearchOutcome()
    data class ConfigurationRequired(
        val message: String,
        val savedMatches: List<PlaceSearchResult>
    ) : DestinationSearchOutcome()
    data class Error(val message: String, val savedMatches: List<PlaceSearchResult>) : DestinationSearchOutcome()
}

sealed class PlaceResolutionOutcome {
    data class Resolved(val place: PlaceSearchResult) : PlaceResolutionOutcome()
    data class ConfigurationRequired(val message: String) : PlaceResolutionOutcome()
    data object OfflineUnavailable : PlaceResolutionOutcome()
    data class Failed(val message: String) : PlaceResolutionOutcome()
}

sealed class RouteFetchOutcome {
    data class Success(val route: WalkingRoutePreview) : RouteFetchOutcome()
    data class ConfigurationRequired(val message: String) : RouteFetchOutcome()
    data object OfflineUnavailable : RouteFetchOutcome()
    data class Failed(val message: String) : RouteFetchOutcome()
}

/**
 * Integrates Google Places SDK (Autocomplete + Place ID resolution) and Google Routes API v2
 * via a configured minimal server-side proxy ([BuildConfig.ROUTES_PROXY_URL]).
 *
 * Security & Compliance:
 * - Never embeds an unrestricted web-service Routes API key in the Android client.
 * - Reports missing credentials clearly instead of fabricating fake search results or routes.
 */
class GoogleMapsRoutingRepository(private val appContext: Context) {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 10_000
    }

    private var cachedPlacesClient: PlacesClient? = null
    private var currentSessionToken: AutocompleteSessionToken? = null

    fun isMapsSdkConfigured(): Boolean = BuildConfig.IS_MAPS_API_KEY_CONFIGURED

    fun isPlacesSdkConfigured(): Boolean = BuildConfig.IS_PLACES_API_KEY_CONFIGURED

    fun isRoutesProxyConfigured(): Boolean = BuildConfig.IS_ROUTES_PROXY_CONFIGURED

    fun missingCredentialsSummary(): String? {
        val missing = mutableListOf<String>()
        if (!isMapsSdkConfigured()) {
            missing += "MAPS_API_KEY (Android-restricted Maps SDK key)"
        }
        if (!isPlacesSdkConfigured()) {
            missing += "PLACES_API_KEY (Places SDK key)"
        }
        if (!isRoutesProxyConfigured()) {
            missing += "ROUTES_PROXY_URL (minimal server-side Routes API proxy)"
        }
        if (missing.isEmpty()) return null
        return "Google Maps setup required: missing ${missing.joinToString(", ")} in local.properties. See MAPS_API_SETUP.md."
    }

    @Synchronized
    private fun getOrInitPlacesClient(): PlacesClient? {
        if (!isPlacesSdkConfigured()) return null
        cachedPlacesClient?.let { return it }
        return runCatching {
            if (!Places.isInitialized()) {
                Places.initializeWithNewPlacesApiEnabled(appContext, BuildConfig.PLACES_API_KEY)
            }
            Places.createClient(appContext).also { cachedPlacesClient = it }
        }.getOrNull()
    }

    @Synchronized
    private fun getOrCreateSessionToken(): AutocompleteSessionToken {
        val existing = currentSessionToken
        if (existing != null) return existing
        return AutocompleteSessionToken.newInstance().also { currentSessionToken = it }
    }

    @Synchronized
    fun resetAutocompleteSession() {
        currentSessionToken = null
    }

    suspend fun searchAndAutocomplete(
        query: String,
        savedWaypoints: List<SavedWaypointEntity>,
        origin: LocationSnapshot? = null
    ): DestinationSearchOutcome = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        val savedMatches = savedWaypoints
            .filter {
                it.hasCoordinates && (
                    cleaned.isEmpty() ||
                        it.name.contains(cleaned, ignoreCase = true) ||
                        it.addressQuery.contains(cleaned, ignoreCase = true)
                    )
            }
            .map { RoutePreviewController.fromSavedWaypoint(it) }

        if (cleaned.isEmpty()) {
            return@withContext DestinationSearchOutcome.Success(savedMatches)
        }

        if (!ExternalNavigationHelper.isInternetConnected(appContext)) {
            return@withContext DestinationSearchOutcome.OfflineSavedOnly(savedMatches)
        }

        if (!isPlacesSdkConfigured()) {
            return@withContext DestinationSearchOutcome.ConfigurationRequired(
                message = "Google Places API key is not configured in local.properties (MAPS_API_KEY / PLACES_API_KEY). Saved places below remain searchable offline; see MAPS_API_SETUP.md.",
                savedMatches = savedMatches
            )
        }

        val client = getOrInitPlacesClient()
            ?: return@withContext DestinationSearchOutcome.Error(
                message = "Google Places SDK could not initialize. Check your Android key package & SHA-1 restrictions.",
                savedMatches = savedMatches
            )

        return@withContext try {
            val token = getOrCreateSessionToken()
            val reqBuilder = FindAutocompletePredictionsRequest.builder()
                .setSessionToken(token)
                .setQuery(cleaned)

            if (origin != null) {
                val originLatLng = LatLng(origin.latitude, origin.longitude)
                reqBuilder.setOrigin(originLatLng)
                val delta = 0.45
                reqBuilder.setLocationBias(
                    RectangularBounds.newInstance(
                        LatLng((origin.latitude - delta).coerceAtLeast(-85.0), origin.longitude - delta),
                        LatLng((origin.latitude + delta).coerceAtMost(85.0), origin.longitude + delta)
                    )
                )
            }

            val response = client.findAutocompletePredictions(reqBuilder.build()).await()
            val predictions = response.autocompletePredictions.map { pred ->
                PlaceSearchResult(
                    id = pred.placeId,
                    placeId = pred.placeId,
                    name = pred.getPrimaryText(null).toString().ifBlank { pred.getFullText(null).toString() },
                    displayAddress = pred.getFullText(null).toString(),
                    latitude = null,
                    longitude = null,
                    distanceMeters = pred.distanceMeters,
                    source = PlaceSource.GOOGLE_PLACES
                )
            }

            val combined = (savedMatches + predictions)
                .distinctBy { it.placeId ?: it.id }

            DestinationSearchOutcome.Success(combined)
        } catch (t: Throwable) {
            DestinationSearchOutcome.Error(
                message = "Google Places autocomplete failed: ${t.localizedMessage ?: "Check API key restrictions and quota."}",
                savedMatches = savedMatches
            )
        }
    }

    suspend fun resolvePlaceId(candidate: PlaceSearchResult): PlaceResolutionOutcome = withContext(Dispatchers.IO) {
        if (candidate.hasCoordinates) {
            return@withContext PlaceResolutionOutcome.Resolved(candidate)
        }
        val placeId = candidate.placeId?.trim().orEmpty()
        if (placeId.isEmpty()) {
            return@withContext PlaceResolutionOutcome.Failed("Selected destination has no Place ID or coordinates.")
        }
        if (!ExternalNavigationHelper.isInternetConnected(appContext)) {
            return@withContext PlaceResolutionOutcome.OfflineUnavailable
        }
        if (!isPlacesSdkConfigured()) {
            return@withContext PlaceResolutionOutcome.ConfigurationRequired(
                "Google Places API key is not configured in local.properties. See MAPS_API_SETUP.md."
            )
        }
        val client = getOrInitPlacesClient()
            ?: return@withContext PlaceResolutionOutcome.Failed("Google Places SDK is unavailable.")

        return@withContext try {
            val fields = listOf(
                Place.Field.ID,
                Place.Field.DISPLAY_NAME,
                Place.Field.FORMATTED_ADDRESS,
                Place.Field.LOCATION
            )
            val req = FetchPlaceRequest.builder(placeId, fields)
                .setSessionToken(currentSessionToken)
                .build()
            val response = client.fetchPlace(req).await()
            resetAutocompleteSession()

            val place = response.place
            val latLng = place.location
                ?: return@withContext PlaceResolutionOutcome.Failed(
                    "Selected place did not return coordinates from Google Places."
                )

            val resolvedName = place.displayName?.takeIf { it.isNotBlank() } ?: candidate.name
            val resolvedAddress = place.formattedAddress?.takeIf { it.isNotBlank() } ?: candidate.displayAddress
            val attributions = place.attributions.orEmpty()

            PlaceResolutionOutcome.Resolved(
                candidate.copy(
                    id = place.id ?: placeId,
                    placeId = place.id ?: placeId,
                    name = resolvedName,
                    displayAddress = resolvedAddress,
                    latitude = latLng.latitude,
                    longitude = latLng.longitude,
                    attributions = attributions
                )
            )
        } catch (t: Throwable) {
            PlaceResolutionOutcome.Failed(
                "Place ID resolution failed: ${t.localizedMessage ?: "Unable to fetch place details."}"
            )
        }
    }

    suspend fun fetchWalkingRoutePreview(
        originLat: Double,
        originLon: Double,
        destination: PlaceSearchResult
    ): RouteFetchOutcome = withContext(Dispatchers.IO) {
        if (!ExternalNavigationHelper.isInternetConnected(appContext)) {
            return@withContext RouteFetchOutcome.OfflineUnavailable
        }
        if (!isRoutesProxyConfigured()) {
            return@withContext RouteFetchOutcome.ConfigurationRequired(
                "Routes API server proxy URL is not configured. Start routes-proxy/server.mjs and set ROUTES_PROXY_URL in local.properties (see MAPS_API_SETUP.md)."
            )
        }
        if (!destination.hasCoordinates && destination.placeId.isNullOrBlank()) {
            return@withContext RouteFetchOutcome.Failed("Destination coordinates or Place ID missing.")
        }

        val endpoint = BuildConfig.ROUTES_PROXY_URL.trimEnd('/') + "/v1/walking-route"
        return@withContext try {
            val payload = JSONObject().apply {
                put(
                    "origin",
                    JSONObject().apply {
                        put("latitude", originLat)
                        put("longitude", originLon)
                    }
                )
                destination.placeId?.takeIf { it.isNotBlank() }?.let { pid ->
                    put("destinationPlaceId", pid)
                }
                if (destination.latitude != null && destination.longitude != null) {
                    put(
                        "destination",
                        JSONObject().apply {
                            put("latitude", destination.latitude)
                            put("longitude", destination.longitude)
                        }
                    )
                }
                put("languageCode", "en-US")
            }.toString()

            val response = httpPostJson(endpoint, payload)
            if (response.statusCode == 503 &&
                GoogleRoutesParser.parseProxyErrorCode(response.body) == "PROXY_MISCONFIGURED"
            ) {
                return@withContext RouteFetchOutcome.ConfigurationRequired(
                    GoogleRoutesParser.parseProxyErrorMessage(response.body)
                        ?: "Server proxy is missing GOOGLE_ROUTES_API_KEY."
                )
            }
            if (response.statusCode !in 200..299) {
                val msg = GoogleRoutesParser.parseProxyErrorMessage(response.body)
                    ?: "HTTP ${response.statusCode}"
                return@withContext RouteFetchOutcome.Failed("Walking route request failed: $msg")
            }

            val parsed = GoogleRoutesParser.parseComputeRoutesResponse(
                json = response.body,
                originLat = originLat,
                originLon = originLon,
                destination = destination
            )
            if (parsed != null) {
                RouteFetchOutcome.Success(parsed)
            } else {
                RouteFetchOutcome.Failed("No pedestrian walking route returned for ${destination.name}.")
            }
        } catch (io: IOException) {
            RouteFetchOutcome.Failed(
                "Could not reach Routes API proxy (${io.message ?: "connection refused"}). Check ROUTES_PROXY_URL and server status."
            )
        } catch (t: Throwable) {
            RouteFetchOutcome.Failed("Walking route error: ${t.localizedMessage ?: "Unknown error"}")
        }
    }

    private data class HttpResult(val statusCode: Int, val body: String)

    private fun httpPostJson(urlString: String, jsonBody: String): HttpResult {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { out ->
                out.write(jsonBody.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            HttpResult(code, body)
        } finally {
            conn.disconnect()
        }
    }
}
