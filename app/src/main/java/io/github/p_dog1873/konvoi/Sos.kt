// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.random.Random

/**
 * Calls for help between both riders. Each rider can end only the own call, but switch off the
 * alarm about the other one.
 *
 * @property own this rider asked for help
 * @property number tells the own calls apart, in case the end of one gets lost
 * @property isReceived the phone of the companion has got the own call
 * @property companion the companion asked for help
 * @property isDismissed this rider switched off the alarm about the current call of the companion
 */
data class Sos(
	val own: Boolean = false,
	val number: Int = Random.nextInt(NUMBERS),
	val isReceived: Boolean = false,
	val companion: Boolean = false,
	val companionNumber: Int = 0,
	val isDismissed: Boolean = false
) {

	/** The call of the companion needs attention. */
	val isAlarm: Boolean
		get() = companion && !isDismissed

	fun called(): Sos = if (own) this else copy(own = true, number = (number + 1) % NUMBERS, isReceived = false)

	fun ended(): Sos = copy(own = false, isReceived = false)

	fun dismissed(): Sos = copy(isDismissed = companion)

	fun after(report: Report): Sos {
		val isSameCall = companion && report.sos && report.sosNumber == companionNumber
		return copy(
			isReceived = own && report.hasSeenSos && (report.seenSosNumber ?: number) == number,
			companion = report.sos,
			companionNumber = report.sosNumber,
			isDismissed = isDismissed && isSameCall
		)
	}

	companion object {
		const val NUMBERS = 8
	}
}
