// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * @property speed in m/s
 * @property bearing direction of travel in degrees clockwise from north, null while standing
 * @property time when the position was measured, in milliseconds since the epoch
 */
data class Position(
	val latitude: Double,
	val longitude: Double,
	val speed: Float = 0f,
	val bearing: Float? = null,
	val time: Long = 0
) {

	/** Distance in meters. */
	fun distanceTo(other: Position): Double {
		val lat1 = Math.toRadians(latitude)
		val lat2 = Math.toRadians(other.latitude)
		val halfLat = sin((lat2 - lat1) / 2)
		val halfLon = sin(Math.toRadians(other.longitude - longitude) / 2)
		val a = halfLat * halfLat + cos(lat1) * cos(lat2) * halfLon * halfLon
		return 2 * EARTH_RADIUS * asin(sqrt(a.coerceAtMost(1.0)))
	}

	/** Direction to the other position in degrees clockwise from north, 0 until 360. */
	fun bearingTo(other: Position): Float {
		val lat1 = Math.toRadians(latitude)
		val lat2 = Math.toRadians(other.latitude)
		val lon = Math.toRadians(other.longitude - longitude)
		val y = sin(lon) * cos(lat2)
		val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(lon)
		return normalizeDegrees(Math.toDegrees(atan2(y, x)).toFloat())
	}

	/** Position [meters] away in the direction [bearing], accurate enough for a few kilometers. */
	fun movedBy(meters: Double, bearing: Double): Position {
		val north = meters * cos(Math.toRadians(bearing))
		val east = meters * sin(Math.toRadians(bearing))
		return copy(
			latitude = latitude + Math.toDegrees(north / EARTH_RADIUS),
			longitude = longitude + Math.toDegrees(east / EARTH_RADIUS / cos(Math.toRadians(latitude)))
		)
	}

	private companion object {
		const val EARTH_RADIUS = 6_371_000.0
	}
}

fun normalizeDegrees(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f
