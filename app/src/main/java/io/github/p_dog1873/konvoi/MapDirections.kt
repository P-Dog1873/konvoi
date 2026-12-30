// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Turns compass directions into directions on the screen. The images in OsmAnd do not turn with
 * the map, so arrows have to consider how the map is rotated.
 *
 * OsmAnd does not tell when somebody turns the map with two fingers although it is set to north or
 * to the direction of travel. The arrows are wrong then until the map is back.
 *
 * @param rotation "rotate_map" setting of OsmAnd, null if OsmAnd does not share it
 * @param ownBearing last known own direction of travel
 * @param gpsBearing last direction of the GPS at any speed, OsmAnd turns the map with it even while standing
 * @param turned what OsmAnd has stored about its map: the direction at the top, negated. If it follows the travel, this is
 *     only as old as the last time OsmAnd was opened, but good enough until the GPS tells a direction
 */
class MapDirections(
	rotation: Int?, private val ownBearing: Float?, gpsBearing: Float? = ownBearing, turned: Float? = null
) {

	/** Compass direction at the top of the map, null if it is unknown. */
	private val top: Float? = when (rotation) {
		ROTATE_NONE -> 0f
		ROTATE_BEARING -> gpsBearing ?: ownBearing ?: turned?.let { -it }
		ROTATE_MANUAL -> turned?.let { -it }
		else -> null // the compass of the phone
	}

	/** Direction from the own place to the companion, as seen on the map or else by the rider. */
	fun directionTo(own: Position, companion: Position): Float? {
		val reference = top ?: ownBearing ?: return null
		return normalizeDegrees(own.bearingTo(companion) - reference)
	}

	companion object {
		private const val ROTATE_NONE = 0
		private const val ROTATE_BEARING = 1
		private const val ROTATE_MANUAL = 3

		/** Setting of OsmAnd that has the angle for a [rotation], null if there is none. */
		fun angleSetting(rotation: Int?): String? = when (rotation) {
			ROTATE_BEARING -> "last_known_map_rotation"
			ROTATE_MANUAL -> "last_known_manually_map_rotation"
			else -> null
		}
	}
}
