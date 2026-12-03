package com.blindnavai.app.location

import android.content.Context
import com.blindnavai.app.utilities.PermissionHelper

sealed class RoutePlanningResult {
    data class PreviewReady(
        val previewState: RoutePreviewState,
        val capabilities: RouteProviderCapabilities,
        val accuracyWarning: String?
    ) : RoutePlanningResult()

    data class GpsUnavailable(val reason: String) : RoutePlanningResult()
    data class ConfigurationRequired(val message: String) : RoutePlanningResult()
    data class OfflineFallback(val spokenMessage: String) : RoutePlanningResult()
    data class RouteUnavailable(val message: String) : RoutePlanningResult()
}

/**
 * Coordinates [RouteProvider] route computation with live GPS/compass telemetry from
 * [LocationCompassManager], surfacing accurate route previews, GPS accuracy warnings,
 * and compliant scope boundaries without inferring sidewalk/crossing safety.
 */
class RouteAssistant(
    private val appContext: Context,
    val routeProvider: RouteProvider,
    private val locationCompassManager: LocationCompassManager
) {

    fun capabilities(): RouteProviderCapabilities = routeProvider.capabilities

    fun configurationBlocker(): String? = routeProvider.configurationBlocker

    fun refreshLocationAndAccuracy(): LocationSnapshot? {
        if (PermissionHelper.hasLocationPermission(appContext)) {
            locationCompassManager.startCompass()
            locationCompassManager.startLocationUpdates()
            locationCompassManager.refreshAccuracyReport()
        }
        return locationCompassManager.location.value
    }

    suspend fun planWalkingRoute(destination: PlaceSearchResult): RoutePlanningResult {
        val origin = refreshLocationAndAccuracy()
            ?: return RoutePlanningResult.GpsUnavailable(
                locationCompassManager.statusMessage.value.ifBlank {
                    "Current GPS location is unavailable. Wait for a GPS fix or grant location permission."
                }
            )

        val accuracy = locationCompassManager.accuracyReport.value
        val accuracyWarning = when {
            accuracy.quality == LocationAccuracyQuality.POOR ||
                accuracy.quality == LocationAccuracyQuality.APPROXIMATE ||
                accuracy.isStale -> accuracy.detailMessage
            else -> null
        }

        val resolvedDest = if (destination.hasCoordinates) {
            destination
        } else {
            when (val res = routeProvider.resolvePlaceDetails(destination)) {
                is PlaceResolutionOutcome.Resolved -> res.place
                is PlaceResolutionOutcome.ConfigurationRequired ->
                    return RoutePlanningResult.ConfigurationRequired(res.message)
                PlaceResolutionOutcome.OfflineUnavailable ->
                    return RoutePlanningResult.OfflineFallback(
                        "Internet connection lost. Cannot resolve destination coordinates offline."
                    )
                is PlaceResolutionOutcome.Failed ->
                    return RoutePlanningResult.RouteUnavailable(res.message)
            }
        }

        return when (
            val routeOutcome = routeProvider.computeWalkingRoute(
                originLat = origin.latitude,
                originLon = origin.longitude,
                destination = resolvedDest
            )
        ) {
            is RouteFetchOutcome.Success -> {
                val previewState = RoutePreviewController.createState(routeOutcome.route)
                RoutePlanningResult.PreviewReady(
                    previewState = previewState,
                    capabilities = routeProvider.capabilities,
                    accuracyWarning = accuracyWarning
                )
            }

            is RouteFetchOutcome.ConfigurationRequired ->
                RoutePlanningResult.ConfigurationRequired(routeOutcome.message)

            RouteFetchOutcome.OfflineUnavailable -> {
                val destLat = resolvedDest.latitude
                val destLon = resolvedDest.longitude
                val bearingPart = if (destLat != null && destLon != null) {
                    val dist = GeoNavigationMath.haversineDistanceMeters(
                        origin.latitude,
                        origin.longitude,
                        destLat,
                        destLon
                    )
                    val bearing = GeoNavigationMath.initialBearingDegrees(
                        origin.latitude,
                        origin.longitude,
                        destLat,
                        destLon
                    )
                    " Straight-line compass bearing to ${resolvedDest.name} is ${GeoNavigationMath.formatDistance(dist)} ${GeoNavigationMath.cardinalDirection(bearing.toFloat())}."
                } else {
                    ""
                }
                RoutePlanningResult.OfflineFallback(
                    "Internet connection is unavailable. Online walking routes cannot be calculated right now.$bearingPart"
                )
            }

            is RouteFetchOutcome.Failed ->
                RoutePlanningResult.RouteUnavailable(routeOutcome.message)
        }
    }

    fun formatWhereAmISummary(): String {
        val compass = locationCompassManager.compass.value
        val loc = locationCompassManager.location.value
        val accuracy = locationCompassManager.accuracyReport.value
        return buildString {
            if (compass.isAvailable) {
                append("Heading ${compass.cardinalDirection}, ${compass.azimuthDegrees.toInt()} degrees. ")
            } else {
                append("Compass sensor unavailable. ")
            }
            if (loc != null) {
                append(
                    "Current GPS location: Latitude ${"%.5f".format(loc.latitude)}, Longitude ${"%.5f".format(loc.longitude)}. " +
                        accuracy.detailMessage
                )
            } else {
                append(locationCompassManager.statusMessage.value)
            }
        }
    }

    fun formatDistanceToDestinationSummary(
        confirmedDestination: PlaceSearchResult?,
        activePreview: RoutePreviewState?
    ): String {
        val origin = locationCompassManager.location.value
        if (activePreview != null) {
            val route = activePreview.route
            val straightLineNote = if (origin != null) {
                val directMeters = GeoNavigationMath.haversineDistanceMeters(
                    origin.latitude,
                    origin.longitude,
                    route.destinationLat,
                    route.destinationLon
                )
                " Current straight-line GPS distance is ${GeoNavigationMath.formatDistance(directMeters)}."
            } else {
                ""
            }
            val modeNote = if (routeProvider.capabilities.supportsTurnByTurnGuidance) {
                ""
            } else {
                " Note: This is a Google Maps route preview; live turn-by-turn tracking is not active."
            }
            return "Planned walking route to ${route.destinationName} is ${activePreview.formattedTotalDistance}, " +
                "estimated ${activePreview.formattedEstimatedDuration}.$straightLineNote$modeNote"
        }

        if (confirmedDestination != null) {
            val dLat = confirmedDestination.latitude
            val dLon = confirmedDestination.longitude
            return if (origin != null && dLat != null && dLon != null) {
                val dist = GeoNavigationMath.haversineDistanceMeters(
                    origin.latitude,
                    origin.longitude,
                    dLat,
                    dLon
                )
                val bearing = GeoNavigationMath.initialBearingDegrees(
                    origin.latitude,
                    origin.longitude,
                    dLat,
                    dLon
                )
                "Straight-line distance to ${confirmedDestination.name} is ${GeoNavigationMath.formatDistance(dist)} " +
                    "${GeoNavigationMath.cardinalDirection(bearing.toFloat())}."
            } else {
                "Destination ${confirmedDestination.name} is selected, waiting for GPS fix to measure distance."
            }
        }

        return "No active destination is set. Say Route me to followed by a place name."
    }

    fun formatRepeatDirectionsSummary(activePreview: RoutePreviewState?): String {
        if (activePreview == null) {
            return "No active walking route preview. Say Route me to a destination to calculate a route."
        }
        val focused = RoutePreviewController.formatFocusedStepSpeech(activePreview)
        val scope = if (routeProvider.capabilities.supportsTurnByTurnGuidance) {
            ""
        } else {
            " Route preview only; always check crossings and sidewalks independently."
        }
        return "$focused Total route: ${activePreview.formattedTotalDistance}, ${activePreview.formattedEstimatedDuration}.$scope"
    }
}
