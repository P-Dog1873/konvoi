// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Decides whom of a group the overview shows: whoever is farthest away. */
class FarthestRider {

	private var farthest: Int? = null

	/**
	 * Number of the rider to show, null if no distance is known. It changes only for a clear
	 * difference, otherwise the field would jump between riders next to each other.
	 *
	 * @param distances in meters by the number of the rider
	 */
	fun current(distances: Map<Int, Double>): Int? {
		val top = distances.maxByOrNull { it.value }
		val shown = distances[farthest]
		if (top == null || shown == null || top.value > shown + MIN_DIFFERENCE) {
			farthest = top?.key
		}
		return farthest
	}

	companion object {
		private const val MIN_DIFFERENCE = 50.0
	}
}
