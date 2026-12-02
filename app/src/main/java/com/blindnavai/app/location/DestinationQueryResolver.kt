package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity

sealed class DestinationResolution {
    data class OfflineWaypointGuidance(val waypoint: SavedWaypointEntity) : DestinationResolution()
    data class ExternalWalkingTarget(
        val displayLabel: String,
        val navigationQuery: String
    ) : DestinationResolution()

    data object EmptyQuery : DestinationResolution()
}

object DestinationQueryResolver {
    fun resolve(
        rawQuery: String,
        savedDestinations: List<SavedWaypointEntity>,
        hasLocationFix: Boolean
    ): DestinationResolution {
        val normalized = rawQuery.trim()
        if (normalized.isEmpty()) return DestinationResolution.EmptyQuery

        val match = savedDestinations.firstOrNull {
            it.name.contains(normalized, ignoreCase = true) ||
                it.addressQuery.contains(normalized, ignoreCase = true)
        }

        if (match != null) {
            if (match.hasCoordinates && hasLocationFix) {
                return DestinationResolution.OfflineWaypointGuidance(match)
            }
            val query = when {
                match.hasCoordinates -> "${match.latitude},${match.longitude}"
                match.addressQuery.isNotBlank() -> match.addressQuery
                else -> match.name
            }
            return DestinationResolution.ExternalWalkingTarget(
                displayLabel = match.name,
                navigationQuery = query
            )
        }

        return DestinationResolution.ExternalWalkingTarget(
            displayLabel = normalized,
            navigationQuery = normalized
        )
    }
}
