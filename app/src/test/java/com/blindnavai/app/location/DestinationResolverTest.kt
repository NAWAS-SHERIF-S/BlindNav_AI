package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationResolverTest {

    private class FakeRouteProvider(
        private val searchOutcome: DestinationSearchOutcome,
        private val resolveOutcome: PlaceResolutionOutcome = PlaceResolutionOutcome.Failed("unused")
    ) : RouteProvider {
        override val providerId: String = GoogleRoutePreviewProvider.PROVIDER_ID
        override val providerDisplayName: String = "Fake Google Preview"
        override val capabilities = RouteProviderCapabilities(
            supportsTurnByTurnGuidance = false,
            supportsRerouting = false,
            supportsArrivalDetection = false,
            requiresAttribution = true,
            attributionLabel = "Google Maps"
        )
        override val configurationBlocker: String? = null

        override suspend fun resolveDestinations(
            query: String,
            savedWaypoints: List<SavedWaypointEntity>,
            origin: LocationSnapshot?
        ): DestinationSearchOutcome = searchOutcome

        override suspend fun resolvePlaceDetails(candidate: PlaceSearchResult): PlaceResolutionOutcome =
            resolveOutcome

        override suspend fun computeWalkingRoute(
            originLat: Double,
            originLon: Double,
            destination: PlaceSearchResult
        ): RouteFetchOutcome = RouteFetchOutcome.Failed("not configured in fake")
    }

    @Test
    fun resolveQuery_handlesClarificationConfirmationBlockerAndInvalidDestination() = runTest {
        val cand1 = PlaceSearchResult(
            id = "pid_1",
            placeId = "pid_1",
            name = "Pollachi",
            displayAddress = "Pollachi, Tamil Nadu, India",
            source = PlaceSource.GOOGLE_PLACES
        )
        val cand2 = PlaceSearchResult(
            id = "pid_2",
            placeId = "pid_2",
            name = "Pollachi Junction",
            displayAddress = "Railway Station Road, Pollachi",
            source = PlaceSource.GOOGLE_PLACES
        )

        val multiResolver = DestinationResolver(
            FakeRouteProvider(DestinationSearchOutcome.Success(listOf(cand1, cand2)))
        )
        val multi = multiResolver.resolveQuery("Pollachi", emptyList(), null)
        assertTrue(multi is DestinationResolveResult.ClarificationNeeded)
        assertEquals(2, (multi as DestinationResolveResult.ClarificationNeeded).candidates.size)

        val resolvedCand = cand1.copy(latitude = 10.6588, longitude = 77.0082)
        val singleResolver = DestinationResolver(
            FakeRouteProvider(
                searchOutcome = DestinationSearchOutcome.Success(listOf(cand1)),
                resolveOutcome = PlaceResolutionOutcome.Resolved(resolvedCand)
            )
        )
        val single = singleResolver.resolveQuery("Pollachi", emptyList(), null)
        assertEquals(DestinationResolveResult.SingleCandidate(resolvedCand), single)

        val emptyResolver = DestinationResolver(
            FakeRouteProvider(DestinationSearchOutcome.Success(emptyList()))
        )
        val incorrect = emptyResolver.resolveQuery("zxqnowhere", emptyList(), null)
        assertTrue(incorrect is DestinationResolveResult.IncorrectOrEmptyDestination)

        val blockedResolver = DestinationResolver(
            FakeRouteProvider(DestinationSearchOutcome.ConfigurationRequired("Missing key", emptyList()))
        )
        val blocked = blockedResolver.resolveQuery("Pollachi", emptyList(), null)
        assertTrue(blocked is DestinationResolveResult.ConfigurationBlocked)

        assertTrue(RouteProviderDataIsolation.isCompatibleDestination(GoogleRoutePreviewProvider.PROVIDER_ID, cand1))
        assertFalse(RouteProviderDataIsolation.isCompatibleDestination("other_provider", cand1))
    }
}
