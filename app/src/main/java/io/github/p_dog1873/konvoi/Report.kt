// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.floor

/**
 * Everything one rider tells the other one.
 *
 * @property sos the rider needs help
 * @property hasSeenSos the phone of the rider has got the call for help of the other one
 * @property message see [MessageBox], 0 for none
 * @property seenMessage see [MessageBox.seen], 0 for none
 * @property battery charge of the phone in percent
 * @property sosNumber see [Sos.number]
 * @property name of the rider, null if this packet came without it
 * @property look chosen by the rider, comes together with the name
 * @property knowsName the phone of the rider has got the name of the other one
 * @property isLeaving the rider ends the ride, nothing will follow
 * @property seenSosNumber which call for help of the other one [hasSeenSos] is about, null if that is not transmitted
 * @property hasSeenFarewell the phone of the rider knows that this one ended the ride
 * @property ownMessage text of the [message] if the rider wrote it, null if there is none or this packet came without it
 * @property seen what this phone has got from every rider of a group by their number, empty for two riders
 */
data class Report(
	val position: Position,
	val arrival: Arrival? = null,
	val sos: Boolean = false,
	val hasSeenSos: Boolean = false,
	val message: Int = 0,
	val seenMessage: Int = 0,
	val battery: Int? = null,
	val sosNumber: Int = 0,
	val name: String? = null,
	val knowsName: Boolean = false,
	val isLeaving: Boolean = false,
	val look: Look? = null,
	val seenSosNumber: Int? = null,
	val hasSeenFarewell: Boolean = false,
	val ownMessage: OwnMessage? = null,
	val seen: Map<Int, Seen> = emptyMap()
)

/**
 * What one rider of a group has got from another one.
 *
 * @property message see [MessageBox.seen], 0 for none
 * @property call number of the call for help that is going on, null without one
 * @property hasLeft the end of the ride
 */
data class Seen(val message: Int = 0, val call: Int? = null, val hasLeft: Boolean = false)

/** Remaining riding time to the destination of the active navigation. */
data class Arrival(val secondsLeft: Int, val destination: DestinationMark)

/**
 * Tells whether two riders navigate to the same place without transmitting that place.
 * The marks repeat every 0.5 degrees, which is unambiguous enough for people riding together.
 */
data class DestinationMark(val latitudeCell: Int, val longitudeCell: Int) {

	fun isSamePlace(other: DestinationMark): Boolean =
		isNear(latitudeCell, other.latitudeCell) && isNear(longitudeCell, other.longitudeCell)

	private fun isNear(a: Int, b: Int): Boolean = Math.floorMod(a - b + 1, CELLS) <= 2

	companion object {
		private const val CELLS = 256
		private const val CELLS_PER_DEGREE = 500 // about 220 m each

		fun of(latitude: Double, longitude: Double) = DestinationMark(cell(latitude), cell(longitude))

		private fun cell(degrees: Double) = Math.floorMod(floor(degrees * CELLS_PER_DEGREE).toInt(), CELLS)
	}
}
