package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class PlaceSource {
    SAVED_LOCAL,
    GOOGLE_PLACES
}

object PedestrianRouteSafety {
    const val PEDESTRIAN_ROUTE_WARNING =
        "Pedestrian route warning: Walking route data may not contain accurate sidewalks, " +
            "crossings, curb cuts, stairs, or accessible pedestrian infrastructure. " +
            "Always verify street conditions independently with your white cane or guide dog."

    const val PREVIEW_SCOPE_NOTICE =
        "Route planning and preview only. For live turn-by-turn navigation, use the external Google Maps app."
}

data class PlaceSearchResult(
    val id: String,
    val name: String,
    val displayAddress: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val source: PlaceSource,
    val placeId: String? = null,
    val distanceMeters: Int? = null,
    val attributions: List<String> = emptyList()
) {
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null
}

data class GeoPointData(
    val latitude: Double,
    val longitude: Double
)

data class RouteStep(
    val index: Int,
    val instructionText: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val startLat: Double,
    val startLon: Double,
    val endLat: Double,
    val endLon: Double
)

data class WalkingRoutePreview(
    val originLat: Double,
    val originLon: Double,
    val destinationName: String,
    val destinationAddress: String,
    val destinationPlaceId: String?,
    val destinationLat: Double,
    val destinationLon: Double,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val polyline: List<GeoPointData>,
    val steps: List<RouteStep>,
    val apiWarnings: List<String> = emptyList(),
    val placeAttributions: List<String> = emptyList()
)

data class RoutePreviewState(
    val route: WalkingRoutePreview,
    val focusedStepIndex: Int = 0,
    val pedestrianWarningShown: Boolean = true
) {
    val focusedStep: RouteStep?
        get() = route.steps.getOrNull(focusedStepIndex)

    val formattedTotalDistance: String
        get() = GeoNavigationMath.formatDistance(route.totalDistanceMeters)

    val formattedEstimatedDuration: String
        get() {
            val apiMinutes = (route.totalDurationSeconds / 60.0).roundToInt()
            val minutes = max(1, apiMinutes)
            return "$minutes min walk"
        }

    val summarySpeech: String
        get() = buildString {
            append("Walking route preview to ${route.destinationName}. ")
            append("Total distance $formattedTotalDistance, estimated time $formattedEstimatedDuration. ")
            if (route.steps.isNotEmpty()) {
                append("${route.steps.size} planned route steps available for preview. ")
            }
            if (route.apiWarnings.isNotEmpty()) {
                append("Route notice: ${route.apiWarnings.joinToString(". ")}. ")
            }
            append(PedestrianRouteSafety.PEDESTRIAN_ROUTE_WARNING)
        }
}

object RoutePreviewController {

    fun createState(route: WalkingRoutePreview): RoutePreviewState {
        return RoutePreviewState(
            route = route,
            focusedStepIndex = 0,
            pedestrianWarningShown = true
        )
    }

    fun focusNextStep(state: RoutePreviewState): RoutePreviewState {
        if (state.route.steps.isEmpty()) return state
        val nextIdx = (state.focusedStepIndex + 1).coerceAtMost(state.route.steps.lastIndex)
        return state.copy(focusedStepIndex = nextIdx)
    }

    fun focusPreviousStep(state: RoutePreviewState): RoutePreviewState {
        if (state.route.steps.isEmpty()) return state
        val prevIdx = (state.focusedStepIndex - 1).coerceAtLeast(0)
        return state.copy(focusedStepIndex = prevIdx)
    }

    fun formatFocusedStepSpeech(state: RoutePreviewState): String {
        val step = state.focusedStep
            ?: return "${state.route.destinationName}, ${state.formattedTotalDistance}, ${state.formattedEstimatedDuration}."
        val distLabel = if (step.distanceMeters >= 5.0) {
            " for ${GeoNavigationMath.formatDistance(step.distanceMeters)}"
        } else {
            ""
        }
        return "Step ${state.focusedStepIndex + 1} of ${state.route.steps.size}: ${step.instructionText}$distLabel."
    }

    fun fromSavedWaypoint(waypoint: SavedWaypointEntity): PlaceSearchResult {
        return PlaceSearchResult(
            id = "saved_${waypoint.id}",
            name = waypoint.name,
            displayAddress = waypoint.addressQuery.ifBlank {
                if (waypoint.hasCoordinates) {
                    "Saved GPS (${"%.4f".format(Locale.US, waypoint.latitude)}, ${"%.4f".format(Locale.US, waypoint.longitude)})"
                } else {
                    waypoint.name
                }
            },
            latitude = if (waypoint.hasCoordinates) waypoint.latitude else null,
            longitude = if (waypoint.hasCoordinates) waypoint.longitude else null,
            source = PlaceSource.SAVED_LOCAL
        )
    }
}

/**
 * Pure-Kotlin Google Routes API v2 JSON parser and encoded polyline decoder so parsing
 * can be verified deterministically in JVM unit tests without Android JSON stubs.
 */
object GoogleRoutesParser {

    fun decodePolyline(encoded: String): List<GeoPointData> {
        if (encoded.isEmpty()) return emptyList()
        val points = mutableListOf<GeoPointData>()
        var index = 0
        var lat = 0
        var lon = 0

        while (index < encoded.length) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                if (index >= encoded.length) return points
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dLat

            shift = 0
            result = 0
            do {
                if (index >= encoded.length) return points
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLon = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lon += dLon

            points += GeoPointData(
                latitude = lat / 1e5,
                longitude = lon / 1e5
            )
        }
        return points
    }

    fun parseDurationSeconds(raw: Any?): Double {
        return when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().removeSuffix("s").toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
    }

    fun parseProxyErrorCode(json: String): String? {
        val root = JsonScanner(json).parseValue() as? Map<*, *> ?: return null
        return root["error"]?.toString()
    }

    fun parseProxyErrorMessage(json: String): String? {
        val root = JsonScanner(json).parseValue() as? Map<*, *> ?: return null
        return root["message"]?.toString() ?: root["error"]?.toString()
    }

    fun parseComputeRoutesResponse(
        json: String,
        originLat: Double,
        originLon: Double,
        destination: PlaceSearchResult
    ): WalkingRoutePreview? {
        val root = JsonScanner(json).parseValue() as? Map<*, *> ?: return null
        val routes = root["routes"] as? List<*> ?: return null
        val primary = routes.firstOrNull() as? Map<*, *> ?: return null

        val distanceMeters = (primary["distanceMeters"] as? Number)?.toDouble() ?: return null
        val durationSeconds = parseDurationSeconds(primary["duration"])

        val polylineObj = primary["polyline"] as? Map<*, *>
        val encodedPolyline = polylineObj?.get("encodedPolyline")?.toString().orEmpty()
        val decodedPoints = decodePolyline(encodedPolyline)

        val apiWarnings = (primary["warnings"] as? List<*>)
            .orEmpty()
            .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }

        val legs = (primary["legs"] as? List<*>).orEmpty()
        val firstLeg = legs.firstOrNull() as? Map<*, *>
        val rawSteps = (firstLeg?.get("steps") as? List<*>).orEmpty()

        val destLat = destination.latitude ?: decodedPoints.lastOrNull()?.latitude ?: originLat
        val destLon = destination.longitude ?: decodedPoints.lastOrNull()?.longitude ?: originLon

        val steps = rawSteps.mapIndexedNotNull { idx, item ->
            val stepObj = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val navInstruction = stepObj["navigationInstruction"] as? Map<*, *>
            val rawInstruction = navInstruction?.get("instructions")?.toString()?.trim().orEmpty()
            val cleanedInstruction = rawInstruction
                .replace(Regex("<[^>]*>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifEmpty { "Follow the walking path." }

            val stepDist = (stepObj["distanceMeters"] as? Number)?.toDouble() ?: 0.0
            val stepDur = parseDurationSeconds(stepObj["staticDuration"])

            val startLatLng = (stepObj["startLocation"] as? Map<*, *>)?.get("latLng") as? Map<*, *>
            val endLatLng = (stepObj["endLocation"] as? Map<*, *>)?.get("latLng") as? Map<*, *>
            val sLat = (startLatLng?.get("latitude") as? Number)?.toDouble() ?: originLat
            val sLon = (startLatLng?.get("longitude") as? Number)?.toDouble() ?: originLon
            val eLat = (endLatLng?.get("latitude") as? Number)?.toDouble() ?: destLat
            val eLon = (endLatLng?.get("longitude") as? Number)?.toDouble() ?: destLon

            RouteStep(
                index = idx,
                instructionText = cleanedInstruction,
                distanceMeters = stepDist,
                durationSeconds = stepDur,
                startLat = sLat,
                startLon = sLon,
                endLat = eLat,
                endLon = eLon
            )
        }

        return WalkingRoutePreview(
            originLat = originLat,
            originLon = originLon,
            destinationName = destination.name,
            destinationAddress = destination.displayAddress,
            destinationPlaceId = destination.placeId,
            destinationLat = destLat,
            destinationLon = destLon,
            totalDistanceMeters = distanceMeters,
            totalDurationSeconds = durationSeconds,
            polyline = decodedPoints,
            steps = steps,
            apiWarnings = apiWarnings,
            placeAttributions = destination.attributions
        )
    }
}

private class JsonScanner(private val src: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= src.length) return null
        return when (src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> if (src.startsWith("true", pos)) { pos += 4; true } else null
            'f' -> if (src.startsWith("false", pos)) { pos += 5; false } else null
            'n' -> if (src.startsWith("null", pos)) { pos += 4; null } else null
            else -> parseNumber()
        }
    }

    private fun parseObject(): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        pos++
        skipWhitespace()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return map
        }
        while (pos < src.length) {
            skipWhitespace()
            if (pos >= src.length || src[pos] != '"') break
            val key = parseString()
            skipWhitespace()
            if (pos >= src.length || src[pos] != ':') break
            pos++
            val value = parseValue()
            map[key] = value
            skipWhitespace()
            if (pos < src.length && src[pos] == ',') {
                pos++
            } else {
                if (pos < src.length && src[pos] == '}') pos++
                break
            }
        }
        return map
    }

    private fun parseArray(): List<Any?> {
        val list = ArrayList<Any?>()
        pos++
        skipWhitespace()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return list
        }
        while (pos < src.length) {
            list.add(parseValue())
            skipWhitespace()
            if (pos < src.length && src[pos] == ',') {
                pos++
            } else {
                if (pos < src.length && src[pos] == ']') pos++
                break
            }
        }
        return list
    }

    private fun parseString(): String {
        pos++
        val sb = StringBuilder()
        while (pos < src.length) {
            val c = src[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> if (pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= src.length) {
                            val code = src.substring(pos, pos + 4).toIntOrNull(16)
                            if (code != null) sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun parseNumber(): Number? {
        val start = pos
        while (pos < src.length && src[pos] in "-0123456789.eE+") {
            pos++
        }
        val token = src.substring(start, pos)
        if (token.isEmpty()) return null
        return if ('.' in token || 'e' in token || 'E' in token) {
            token.toDoubleOrNull()
        } else {
            token.toLongOrNull() ?: token.toDoubleOrNull()
        }
    }

    private fun skipWhitespace() {
        while (pos < src.length && src[pos].isWhitespace()) {
            pos++
        }
    }
}
