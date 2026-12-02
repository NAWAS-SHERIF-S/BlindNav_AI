package com.blindnavai.app.location

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

sealed class ExternalNavigationLaunchResult {
    data class LaunchedInMapsApp(val destinationLabel: String) : ExternalNavigationLaunchResult()
    data class LaunchedInBrowserFallback(val destinationLabel: String) : ExternalNavigationLaunchResult()
    data object NoInternetOffline : ExternalNavigationLaunchResult()
    data object NoMapOrBrowserInstalled : ExternalNavigationLaunchResult()
    data object InvalidDestination : ExternalNavigationLaunchResult()
}

/**
 * Builds properly URL-encoded walking direction URLs and launches Google Maps or a
 * supported browser fallback without requiring paid Google Maps APIs or API secrets.
 */
object ExternalNavigationHelper {

    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

    fun encodeDestinationParam(rawDestination: String): String {
        return URLEncoder.encode(rawDestination.trim(), StandardCharsets.UTF_8.name())
            .replace("+", "%20")
    }

    fun buildGoogleNavigationUriString(destination: String): String {
        val encoded = encodeDestinationParam(destination)
        return "google.navigation:q=$encoded&mode=w"
    }

    fun buildGoogleMapsWalkingUrl(
        destination: String,
        origin: LocationSnapshot? = null
    ): String {
        val encodedDest = encodeDestinationParam(destination)
        val originParam = if (origin != null) {
            val encodedOrigin = encodeDestinationParam("${origin.latitude},${origin.longitude}")
            "&origin=$encodedOrigin"
        } else {
            ""
        }
        return "https://www.google.com/maps/dir/?api=1$originParam&destination=$encodedDest&travelmode=walking"
    }

    fun buildGeoUriString(destination: String): String {
        val encoded = encodeDestinationParam(destination)
        return "geo:0,0?q=$encoded"
    }

    fun isInternetConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun launchWalkingDirections(
        context: Context,
        destination: String,
        origin: LocationSnapshot? = null
    ): ExternalNavigationLaunchResult {
        val trimmed = destination.trim()
        if (trimmed.isEmpty()) {
            return ExternalNavigationLaunchResult.InvalidDestination
        }

        if (!isInternetConnected(context)) {
            return ExternalNavigationLaunchResult.NoInternetOffline
        }

        val pm = context.packageManager

        // 1. Prefer Google Maps app walking turn-by-turn intent if installed
        val mapsIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(buildGoogleNavigationUriString(trimmed))
        ).apply {
            setPackage(GOOGLE_MAPS_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (mapsIntent.resolveActivity(pm) != null) {
            val launched = runCatching { context.startActivity(mapsIntent) }.isSuccess
            if (launched) {
                return ExternalNavigationLaunchResult.LaunchedInMapsApp(trimmed)
            }
        }

        // 2. Supported browser / universal HTTPS Google Maps walking directions URL fallback
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(buildGoogleMapsWalkingUrl(trimmed, origin))
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (webIntent.resolveActivity(pm) != null) {
            val launched = runCatching { context.startActivity(webIntent) }.isSuccess
            if (launched) {
                return ExternalNavigationLaunchResult.LaunchedInBrowserFallback(trimmed)
            }
        }

        // 3. Generic geo: URI fallback for other installed Android map apps
        val geoIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(buildGeoUriString(trimmed))
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (geoIntent.resolveActivity(pm) != null) {
            val launched = runCatching { context.startActivity(geoIntent) }.isSuccess
            if (launched) {
                return ExternalNavigationLaunchResult.LaunchedInMapsApp(trimmed)
            }
        }

        return ExternalNavigationLaunchResult.NoMapOrBrowserInstalled
    }
}
