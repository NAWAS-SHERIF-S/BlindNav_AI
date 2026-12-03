package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity

/**
 * Declares legal and technical capabilities of a [RouteProvider].
 * Providers without licensed turn-by-turn navigation (such as the Google Maps Platform
 * academic route-preview configuration) set [supportsTurnByTurnGuidance] to false so the UI
 * and voice assistant only provide route planning, preview steps, and straight-line GPS status
 * without emulating restricted live turn-by-turn navigation.
 */
data class RouteProviderCapabilities(
    val supportsTurnByTurnGuidance: Boolean,
    val supportsRerouting: Boolean,
    val supportsArrivalDetection: Boolean,
    val requiresAttribution: Boolean,
    val attributionLabel: String
)

sealed class TurnByTurnProgressUpdate {
    data class StepAdvanced(val stepIndex: Int, val spokenCue: String) : TurnByTurnProgressUpdate()
    data class RerouteTriggered(val message: String) : TurnByTurnProgressUpdate()
    data class Arrived(val destinationName: String) : TurnByTurnProgressUpdate()
    data object Unavailable : TurnByTurnProgressUpdate()
}

/**
 * Abstraction for map search and walking route backends.
 * A licensed live-navigation backend (such as MapLibre + OpenStreetMap routing) can implement
 * this interface cleanly without mixing tile/place/route data or attributions with Google Maps.
 */
interface RouteProvider {
    val providerId: String
    val providerDisplayName: String
    val capabilities: RouteProviderCapabilities
    val configurationBlocker: String?

    suspend fun resolveDestinations(
        query: String,
        savedWaypoints: List<SavedWaypointEntity>,
        origin: LocationSnapshot?
    ): DestinationSearchOutcome

    suspend fun resolvePlaceDetails(candidate: PlaceSearchResult): PlaceResolutionOutcome

    suspend fun computeWalkingRoute(
        originLat: Double,
        originLon: Double,
        destination: PlaceSearchResult
    ): RouteFetchOutcome

    suspend fun onLocationUpdated(
        route: WalkingRoutePreview,
        location: LocationSnapshot
    ): TurnByTurnProgressUpdate = TurnByTurnProgressUpdate.Unavailable
}

/**
 * Ensures destination candidates from one licensed map provider are never mixed into
 * an incompatible routing backend without explicit re-resolution.
 */
object RouteProviderDataIsolation {
    fun isCompatibleDestination(
        activeProviderId: String,
        destination: PlaceSearchResult
    ): Boolean {
        return when (destination.source) {
            PlaceSource.SAVED_LOCAL -> true
            PlaceSource.GOOGLE_PLACES -> activeProviderId == GoogleRoutePreviewProvider.PROVIDER_ID
        }
    }
}

/**
 * Google Maps Platform academic route-preview implementation of [RouteProvider].
 * Provides Places SDK autocomplete, Place ID lookup, and server-proxied Routes API v2
 * walking route previews without claiming live turn-by-turn navigation, rerouting,
 * or arrival detection.
 */
class GoogleRoutePreviewProvider(
    private val routingRepository: GoogleMapsRoutingRepository
) : RouteProvider {

    companion object {
        const val PROVIDER_ID = "google_route_preview"
    }

    override val providerId: String = PROVIDER_ID
    override val providerDisplayName: String = "Google Maps & Places (Route Preview)"
    override val capabilities: RouteProviderCapabilities = RouteProviderCapabilities(
        supportsTurnByTurnGuidance = false,
        supportsRerouting = false,
        supportsArrivalDetection = false,
        requiresAttribution = true,
        attributionLabel = "Google Maps / Powered by Google"
    )

    override val configurationBlocker: String?
        get() = routingRepository.missingCredentialsSummary()

    override suspend fun resolveDestinations(
        query: String,
        savedWaypoints: List<SavedWaypointEntity>,
        origin: LocationSnapshot?
    ): DestinationSearchOutcome {
        return routingRepository.searchAndAutocomplete(
            query = query,
            savedWaypoints = savedWaypoints,
            origin = origin
        )
    }

    override suspend fun resolvePlaceDetails(candidate: PlaceSearchResult): PlaceResolutionOutcome {
        return routingRepository.resolvePlaceId(candidate)
    }

    override suspend fun computeWalkingRoute(
        originLat: Double,
        originLon: Double,
        destination: PlaceSearchResult
    ): RouteFetchOutcome {
        if (!RouteProviderDataIsolation.isCompatibleDestination(providerId, destination)) {
            return RouteFetchOutcome.Failed(
                "Destination data source (${destination.source}) is incompatible with $providerDisplayName."
            )
        }
        return routingRepository.fetchWalkingRoutePreview(
            originLat = originLat,
            originLon = originLon,
            destination = destination
        )
    }
}
