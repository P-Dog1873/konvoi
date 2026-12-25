// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Decides how often the map is updated: normally as the rider set it, slower when the phone struggles. */
class UpdatePace {

	/** Smoothed time one update takes in OsmAnd. */
	private var averageDuration = 0.0

	fun onUpdated(durationMillis: Long) {
		averageDuration += (durationMillis - averageDuration) * 0.3
	}

	/**
	 * @param normal pause the rider wants
	 * @param mapVisible null if OsmAnd does not tell
	 * @param heat thermal status of the phone, 0 is cool, 2 and more means it is throttling
	 */
	fun interval(normal: Long, screenOn: Boolean, mapVisible: Boolean?, powerSave: Boolean, heat: Int): Long = when {
		!screenOn -> maxOf(HIDDEN, normal)
		heat >= 2 -> maxOf(MAX, normal)
		mapVisible == false || powerSave || averageDuration > SLOW_UPDATE -> normal * 2
		else -> normal
	}

	companion object {
		/** Seconds to choose from. Multiples of 3, because the GPS delivers every 3 seconds. */
		val CHOICES = listOf(3, 6, 9, 15, 30)
		const val DEFAULT = 3

		private const val MAX = 10_000L
		private const val HIDDEN = 15_000L
		private const val SLOW_UPDATE = 150.0
	}
}
