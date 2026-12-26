// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Tells once when the riders lose each other, and again only after they were close in between. */
class DistanceGuard {

	private var wasClose = false

	/** @param limit in meters, 0 switches the warning off */
	fun isLosing(distance: Double, limit: Int): Boolean {
		if (limit == 0 || distance < limit * CLOSE) {
			wasClose = limit != 0
			return false
		}
		if (wasClose && distance > limit) {
			wasClose = false
			return true
		}
		return false
	}

	/**
	 * Distance from [place] to the nearest of the [others] in meters if it is time to warn, otherwise
	 * null. If one of these two places is outdated, nobody knows how far it is by now.
	 *
	 * @param staleAge older places are outdated
	 */
	fun losingDistance(place: Position, others: List<Position>, now: Long, staleAge: Long, limit: Int): Double? {
		val nearest = others.minByOrNull { place.distanceTo(it) } ?: return null
		if (now - minOf(place.time, nearest.time) > staleAge) {
			return null
		}
		return place.distanceTo(nearest).takeIf { isLosing(it, limit) }
	}

	companion object {
		/** Meters to choose from. */
		val CHOICES = listOf(0, 500, 1_000, 2_000, 3_000, 5_000, 10_000)
		const val DEFAULT = 2_000
		private const val CLOSE = 0.8
	}
}
