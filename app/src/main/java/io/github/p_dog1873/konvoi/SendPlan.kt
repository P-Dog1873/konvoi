// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.random.Random

/**
 * Decides when the next own position goes out. Standing riders send rarely to save airtime.
 * Calls for help and messages go out at once and are repeated, because packets may get lost.
 * The pauses vary a little, so both riders do not talk over each other again and again.
 *
 * @param interval asked every time, so the rider can change it on the way
 * @param longestStandingPause keeps a standing rider from looking lost where airtime does not matter
 */
class SendPlan(
	private val longestStandingPause: Long = Long.MAX_VALUE,
	private val random: () -> Double = { Random.nextDouble() },
	private val interval: () -> Long
) {

	private var lastTime: Long? = null
	private var last: Report? = null
	private var repeats = 0
	private var variation = 1.0

	fun isDue(report: Report, now: Long): Boolean {
		val time = lastTime ?: return true
		val elapsed = now - time
		if (elapsed < 0) {
			return true // somebody corrected the clock
		}
		if (hasNews(report)) {
			return elapsed >= MIN_PAUSE
		}
		val pause = (interval() * variation).toLong()
		if (report.sos || report.message != 0 || repeats > 0) {
			return elapsed >= pause
		}
		val moved = last?.position?.distanceTo(report.position) ?: Double.MAX_VALUE
		val standingPause = (pause * STANDING_FACTOR).coerceAtMost(longestStandingPause).coerceAtLeast(pause)
		return elapsed >= if (moved >= MIN_DISTANCE) pause else standingPause
	}

	/** Something that cannot wait for the next turn: a new call for help, a new message or the farewell. */
	fun isUrgent(report: Report): Boolean =
		report.isLeaving && last?.isLeaving != true
				|| report.sos && (last?.sos != true || report.sosNumber != last?.sosNumber)
				|| report.message != 0 && report.message != last?.message

	fun onSent(report: Report, now: Long) {
		repeats = if (hasNews(report)) REPEATS else maxOf(0, repeats - 1)
		lastTime = now
		last = report
		variation = 1 + MAX_VARIATION * random()
	}

	private fun hasNews(report: Report): Boolean =
		report.isLeaving != (last?.isLeaving ?: false) || report.sos != (last?.sos ?: false) || report.hasSeenSos != (last?.hasSeenSos ?: false)
				|| report.sos && report.sosNumber != last?.sosNumber
				|| report.message != 0 && report.message != last?.message
				|| report.seen != (last?.seen ?: report.seen)
				|| report.seenMessage != 0 && report.seenMessage != last?.seenMessage

	private companion object {
		const val MIN_PAUSE = 1_000L
		const val REPEATS = 3
		const val MIN_DISTANCE = 25.0
		const val STANDING_FACTOR = 4
		const val MAX_VARIATION = 0.15
	}
}
