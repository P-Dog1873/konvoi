// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.abs

/**
 * Lets the news of several phones through, but drops packets that arrive twice or were recorded and
 * sent again by somebody else.
 */
class GroupStampFilter {

	private val lastStamps = HashMap<Int, Int>()
	private var wrongClockTime: Long? = null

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
		return true
	}

	/** Packets were dropped lately because the clocks of the phones differ. */
	fun hasWrongClock(now: Long): Boolean = wrongClockTime?.let { now - it in 0 until PROBLEM_DURATION } ?: false

	private companion object {
		const val MAX_CLOCK_DIFFERENCE = 15 * 60
		const val PROBLEM_DURATION = 60_000L
	}
}
