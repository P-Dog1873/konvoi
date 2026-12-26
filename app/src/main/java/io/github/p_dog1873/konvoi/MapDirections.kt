// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Turns compass directions into directions on the screen. The images in OsmAnd do not turn with
 * the map, so arrows have to consider how the map is rotated.
 *
 * @param rotation "rotate_map" setting of OsmAnd, null if OsmAnd does not share it
 * @param ownBearing last known own direction of travel
 * @param isMoving false while standing. OsmAnd may then have turned the map another way than [ownBearing].
 */
class MapDirections(rotation: Int?, private val ownBearing: Float?, private val isMoving: Boolean) {

	/** Compass direction at the top of the map, null if it is unknown. */
	private val top: Float? = when (rotation) {
		ROTATE_NONE -> 0f
		ROTATE_BEARING -> ownBearing
		else -> null // compass or turned by hand
	}

	private val isTopSure = rotation == ROTATE_NONE || isMoving

	/** Direction of the arrow for a companion riding towards [bearing], null if it would only be a guess. */
	fun ridingDirection(bearing: Float?): Float? =
		if (bearing == null || top == null || !isTopSure) null else normalizeDegrees(bearing - top)

	/** Direction from the own place to the companion, as seen on the map or else by the rider. */
	fun directionTo(own: Position, companion: Position): Float? {
		val reference = top ?: ownBearing ?: return null
		return normalizeDegrees(own.bearingTo(companion) - reference)
	}

	private companion object {
		const val ROTATE_NONE = 0
		const val ROTATE_BEARING = 1
	}
}
