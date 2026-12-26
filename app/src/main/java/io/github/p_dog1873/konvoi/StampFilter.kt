// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.abs

/**
 * Lets the news of one companion through and drops packets that arrive twice or were recorded and
 * sent again by somebody else. A third phone with the same password is kept out, otherwise its
 * reports would mix with those of the companion and could even end their call for help.
 */
class StampFilter {

	enum class Problem { CLOCK, THIRD_PHONE, OTHER_ROOM }

	/** Set while the companion needs help, then nobody may take their place. */
	var isHeld = false

	private val lastStamps = HashMap<Int, Int>()
	private var companion: Int? = null
	private var companionTime = 0L
	private var wrongClockTime: Long? = null
	private var thirdPhoneTime: Long? = null

	fun isNew(sender: Int, stamp: Int, now: Long): Boolean {
		val last = lastStamps[sender]
		if (last != null && stamp <= last) {
			return false
		}
		if (abs(now / 1000 - stamp) > MAX_CLOCK_DIFFERENCE) {
			wrongClockTime = now
			return false
		}
		lastStamps[sender] = stamp
		if (companion != null && companion != sender && (isHeld || now - companionTime < MAX_SILENCE)) {
			thirdPhoneTime = now
			return false
		}
		companion = sender
		companionTime = now
		wrongClockTime = null
		return true
	}

	/** The companion ended the ride, so the next phone may be another one. */
	fun release() {
		companion = null
	}

	/** Why packets with the right password were dropped lately, null if everything is fine. */
	fun problem(now: Long): Problem? = when {
		thirdPhoneTime.isRecent(now) -> Problem.THIRD_PHONE
		wrongClockTime.isRecent(now) -> Problem.CLOCK
		else -> null
	}

	private fun Long?.isRecent(now: Long) = this != null && now - this < PROBLEM_DURATION

	private companion object {
		const val MAX_CLOCK_DIFFERENCE = 15 * 60
		const val MAX_SILENCE = 10 * 60_000L
		const val PROBLEM_DURATION = 3 * 60_000L
	}
}
