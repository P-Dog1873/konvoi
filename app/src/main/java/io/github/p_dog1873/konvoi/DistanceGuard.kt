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

	companion object {
		/** Meters to choose from. */
		val CHOICES = listOf(0, 500, 1_000, 2_000, 3_000, 5_000, 10_000)
		const val DEFAULT = 2_000
		private const val CLOSE = 0.8
	}
}
