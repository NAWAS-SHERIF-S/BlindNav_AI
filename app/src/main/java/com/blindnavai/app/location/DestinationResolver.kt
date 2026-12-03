package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity

sealed class DestinationResolveResult {
    data object EmptyQuery : DestinationResolveResult()
    data class SingleCandidate(val candidate: PlaceSearchResult) : DestinationResolveResult()
    data class ClarificationNeeded(
        val query: String,
        val candidates: List<PlaceSearchResult>,
        val clarificationPrompt: String
    ) : DestinationResolveResult()

    data class OfflineSavedCandidates(
        val query: String,
        val savedMatches: List<PlaceSearchResult>
    ) : DestinationResolveResult()

    data class ConfigurationBlocked(
        val message: String,
        val savedMatches: List<PlaceSearchResult>
    ) : DestinationResolveResult()

    data class IncorrectOrEmptyDestination(
        val query: String,
        val message: String
    ) : DestinationResolveResult()

    data class Failed(
        val message: String,
        val savedMatches: List<PlaceSearchResult>
    ) : DestinationResolveResult()
}

/**
 * Dynamically resolves spoken or typed destinations against saved waypoints and the active
 * [RouteProvider] without hardcoding any place names or fabricating fallback coordinates.
 */
class DestinationResolver(
    private val routeProvider: RouteProvider
) {

    suspend fun resolveQuery(
        rawQuery: String,
        savedWaypoints: List<SavedWaypointEntity>,
        origin: LocationSnapshot?
    ): DestinationResolveResult {
        val cleaned = rawQuery.trim()
        if (cleaned.isEmpty()) {
            return DestinationResolveResult.EmptyQuery
        }

        return when (val outcome = routeProvider.resolveDestinations(cleaned, savedWaypoints, origin)) {
            is DestinationSearchOutcome.Success -> {
                val results = outcome.results
                when {
                    results.isEmpty() -> DestinationResolveResult.IncorrectOrEmptyDestination(
                        query = cleaned,
                        message = "No matching destinations were found for \"$cleaned\". Check the name and say Change destination to try again."
                    )

                    results.size == 1 -> {
                        val sole = results.first()
                        val resolved = confirmAndResolvePlace(sole)
                        when (resolved) {
                            is PlaceResolutionOutcome.Resolved ->
                                DestinationResolveResult.SingleCandidate(resolved.place)
                            is PlaceResolutionOutcome.ConfigurationRequired ->
                                DestinationResolveResult.ConfigurationBlocked(resolved.message, emptyList())
                            PlaceResolutionOutcome.OfflineUnavailable ->
                                DestinationResolveResult.OfflineSavedCandidates(cleaned, emptyList())
                            is PlaceResolutionOutcome.Failed ->
                                // Still return candidate for manual confirmation if Place ID details failed transiently
                                DestinationResolveResult.SingleCandidate(sole)
                        }
                    }

                    else -> {
                        val topPreview = results.take(3).mapIndexed { index, place ->
                            "${index + 1}: ${place.name}, ${place.displayAddress}"
                        }.joinToString(". ")
                        val first = results.first()
                        val prompt =
                            "Found ${results.size} matches for $cleaned. Top options: $topPreview. " +
                                "Say Yes to confirm ${first.name}, say Change destination, or select another option on screen."
                        DestinationResolveResult.ClarificationNeeded(
                            query = cleaned,
                            candidates = results,
                            clarificationPrompt = prompt
                        )
                    }
                }
            }

            is DestinationSearchOutcome.OfflineSavedOnly -> {
                if (outcome.savedMatches.isNotEmpty()) {
                    DestinationResolveResult.OfflineSavedCandidates(
                        query = cleaned,
                        savedMatches = outcome.savedMatches
                    )
                } else {
                    DestinationResolveResult.OfflineSavedCandidates(
                        query = cleaned,
                        savedMatches = emptyList()
                    )
                }
            }

            is DestinationSearchOutcome.ConfigurationRequired -> {
                DestinationResolveResult.ConfigurationBlocked(
                    message = outcome.message,
                    savedMatches = outcome.savedMatches
                )
            }

            is DestinationSearchOutcome.Error -> {
                DestinationResolveResult.Failed(
                    message = outcome.message,
                    savedMatches = outcome.savedMatches
                )
            }
        }
    }

    suspend fun confirmAndResolvePlace(candidate: PlaceSearchResult): PlaceResolutionOutcome {
        return routeProvider.resolvePlaceDetails(candidate)
    }
}
