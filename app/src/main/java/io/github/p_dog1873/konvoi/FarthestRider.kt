// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Decides whom of a group the overview shows: whoever is farthest away. Taps go through the others,
 * and a little later it is the farthest one again.
 */
class FarthestRider {

	private var farthest: Int? = null
	private var order = emptyList<Int>()
	private var index = 0
	private var lastTap = 0L

	/**
	 * Number of the rider to show, null if no distance is known.
	 *
	 * @param distances in meters by the number of the rider
	 * @param clock in milliseconds, must not jump
	 */
	fun current(distances: Map<Int, Double>, clock: Long): Int? {
		val picked = if (index > 0 && clock - lastTap < PAUSE) order[index].takeIf { it in distances } else null
		if (picked == null) {
			index = 0
		}
		return picked ?: farthest(distances)
	}

	/** Goes on to the next closer one, after the closest one it starts over. */
	fun next(distances: Map<Int, Double>, clock: Long) {
		current(distances, clock)
		if (index == 0) { // the order stays while tapping, so nobody is skipped or comes twice
			val first = farthest(distances)
			order = listOfNotNull(first) + distances.keys.filter { it != first }.sortedByDescending { distances[it] }
		}
		index = if (order.isEmpty()) 0 else (index + 1) % order.size
		lastTap = clock
	}

	/** Changes only for a clear difference. Otherwise the field would jump between riders next to each other. */
	private fun farthest(distances: Map<Int, Double>): Int? {
		val top = distances.maxByOrNull { it.value }
		val shown = distances[farthest]
		if (top == null || shown == null || top.value > shown + MIN_DIFFERENCE) {
			farthest = top?.key
		}
		return farthest
	}

	companion object {
		/** After the last tap. */
		const val PAUSE = 8_000L
		private const val MIN_DIFFERENCE = 50.0
	}
}
